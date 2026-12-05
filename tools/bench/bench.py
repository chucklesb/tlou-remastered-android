#!/usr/bin/env python3
"""Sparse vs dense arena A/B benchmark for TLOU Android on a rooted device (see README.md).

Subcommands:
  prepare        push device scripts, snapshot the saves (device + PC copy)
  calibrate      show MemAvailable and the memhog size for a matrix's 8 GB target
  run            run a matrix; saves, gpu-env.txt and the stay-awake setting are always restored
  analyze        per-run and per-variant metrics for a results directory
  analyze-logs   whole-log frame statistics for older runtime.log files (parser check)
  build-memhog   compile device/memhog.c with the NDK (inside the repo's Nix shell)
"""
import argparse
import csv
import json
import random
import re
import shlex
import statistics
import subprocess
import sys
import time
import tomllib
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]                              # repo root
DEV = "/data/local/tmp/tlou_bench"
DEVICE_FILES = ["ops.sh", "sampler.sh", "workload.sh"]
WORLD_MARKER = r"Switching world: from core to"   # logged when the level LOAD starts
# Gameplay itself: physics results only flow once the world runs (none during the loading screen).
GAMEPLAY_MARKER = r"Physics result readbacks \(5 s\): [1-9]"
GAMEPLAY_SETTLE_S = 10


def log(msg):
    print(f"[{datetime.now():%H:%M:%S}] {msg}", flush=True)


def local_env():
    """Machine-specific settings from tools/local.env (git-ignored); empty dict if absent."""
    env = {}
    path = ROOT / "tools" / "local.env"
    if path.is_file():
        for line in path.read_text().splitlines():
            line = line.split("#", 1)[0].strip()
            line = line.removeprefix("export ").strip()
            if "=" in line:
                k, _, v = line.partition("=")
                env[k.strip()] = v.strip().strip('"').strip("'")
    return env


def winpath(path):
    """Windows path for a WSL path (the adb executable is Windows' adb.exe; the adb wrapper
    passes Windows paths through unchanged)."""
    return subprocess.run(["wslpath", "-w", str(path)], capture_output=True, text=True,
                          check=True).stdout.strip()


def default_adb():
    """`adb` as the other bench scripts resolve it: the repo's wrapper on WSL, else PATH's."""
    helper = ROOT / "tools" / "dev" / "prefer-wsl-adb.sh"
    r = subprocess.run(["bash", "-c", '. "$1"; command -v adb', "bash", str(helper)],
                       capture_output=True, text=True)
    return r.stdout.strip() or "adb"


class Device:
    def __init__(self, cfg):
        env = local_env()
        # On WSL the wrapper keeps the one-adb-server rule (a matrix may override).
        self.exe = cfg.get("adb_exe") or default_adb()
        self.serial = cfg.get("serial") or env.get("ANDROID_SERIAL") or None
        self.package = cfg.get("package") or env.get("TLOU_PACKAGE") \
            or "com.daedalus.tlou.remastered.aotnative2"

    def adb(self, *args, check=True, timeout=180):
        cmd = [self.exe] + (["-s", self.serial] if self.serial else []) + [str(a) for a in args]
        # stdin=DEVNULL: `adb shell` reads stdin and would consume a script piped into the caller.
        r = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, stdin=subprocess.DEVNULL)
        out = (r.stdout or "").replace("\r", "")
        if check and r.returncode != 0:
            raise RuntimeError(f"adb {' '.join(map(str, args))} failed: {out}{r.stderr}")
        return out

    def ops(self, *args, check=True, timeout=180):
        inner = "sh " + DEV + "/ops.sh " + " ".join(shlex.quote(str(a)) for a in args)
        env = f"TLOU_PKG={shlex.quote(self.package)} "
        return self.adb("shell", "su -c " + shlex.quote(env + inner), check=check,
                        timeout=timeout).strip()

    def push(self, local, remote):
        self.adb("push", winpath(local), remote)

    def pull(self, remote, local):
        self.adb("pull", remote, winpath(local))


def load_matrix(path):
    with open(path, "rb") as f:
        return tomllib.load(f)


# ----------------------------------------------------------------------------------------------
# prepare / calibrate / build-memhog

def cmd_prepare(a):
    cfg = load_matrix(a.matrix)
    dev = Device(cfg["device"])
    dev.adb("shell", f"mkdir -p {DEV}/out")
    for name in DEVICE_FILES:
        dev.push(HERE / "device" / name, f"{DEV}/{name}")
    memhog = HERE / "device" / "memhog"
    if memhog.exists():
        dev.push(memhog, f"{DEV}/memhog")
        dev.adb("shell", f"chmod 755 {DEV}/memhog")
    log("device scripts pushed")
    log(dev.ops("info"))
    if dev.ops("pid", check=False):
        sys.exit("the game is running; quit it before taking the save snapshot")
    log(dev.ops("snapshot", *(["force"] if a.force else [])))
    snap_dir = HERE / "snapshots" / datetime.now().strftime("%Y%m%d-%H%M%S")
    snap_dir.mkdir(parents=True)
    dev.pull(f"{DEV}/user-snapshot.tar", snap_dir / "user-snapshot.tar")
    dev.pull(f"{DEV}/user-snapshot.sha256", snap_dir / "user-snapshot.sha256")
    log(f"PC copy of the save snapshot: {snap_dir}")


def cmd_calibrate(a):
    cfg = load_matrix(a.matrix)
    dev = Device(cfg["device"])
    avail = int(dev.ops("memavail"))
    target = cfg.get("memhog", {}).get("target_available_mb")
    log(f"MemAvailable now: {avail} MiB (game running: {'yes' if dev.ops('pid', check=False) else 'no'})")
    if target:
        log(f"target {target} MiB -> memhog would hold {max(0, avail - target)} MiB")


def cmd_build_memhog(a):
    script = ("$TLOU_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android30-clang "
              "-O2 -static -o tools/bench/device/memhog tools/bench/device/memhog.c "
              "&& file tools/bench/device/memhog")
    subprocess.run(["bash", "-lc", f"cd {shlex.quote(str(ROOT))} && nix develop --command bash -c "
                    + shlex.quote(script)], check=True)


# ----------------------------------------------------------------------------------------------
# run

def wait_until(pred, timeout, step=2.0, what=""):
    end = time.time() + timeout
    while time.time() < end:
        if pred():
            return True
        time.sleep(step)
    log(f"timed out waiting for {what}")
    return False


def cooldown(dev, t):
    start = time.time()
    time.sleep(t["cooldown_min_s"])
    while time.time() - start < t["cooldown_max_s"]:
        temp = int(dev.ops("temp")) / 1000.0
        if temp <= t["cooldown_temp_c"]:
            log(f"GPU {temp:.1f} C after {time.time() - start:.0f} s cooldown")
            return temp
        time.sleep(15)
    temp = int(dev.ops("temp")) / 1000.0
    log(f"cooldown limit reached at {temp:.1f} C")
    return temp


def write_env(path, env, label):
    lines = [f"# bench.py run: {label}"] + [f"{k}={v}" for k, v in env.items()]
    path.write_text("\n".join(lines) + "\n")


def run_one(dev, cfg, mode, fps, rep, outdir, node, discard=False):
    t = cfg["timing"]
    rid = f"{mode['name']}-{fps['name']}-r{rep}" + ("-warmup" if discard else "")
    rdir = outdir / rid
    rdir.mkdir(parents=True)
    meta = {"id": rid, "mode": mode["name"], "fps": fps["name"], "rep": rep, "discard": discard,
            "status": "started", "started": datetime.now().isoformat(timespec="seconds"),
            "app_uid": getattr(dev, "app_uid", None)}
    env = {**cfg.get("common_env", {}), **mode.get("env", {}), **fps.get("env", {})}
    meta["env"] = env
    logcat = None
    hog = False
    try:
        log(f"== run {rid}")
        log(dev.ops("stop"))
        meta["start_temp_c"] = cooldown(dev, t)
        out = dev.ops("restore")
        if "restored" not in out:
            raise RuntimeError(f"save restore failed: {out}")
        write_env(rdir / "gpu-env.txt", env, rid)
        dev.push(rdir / "gpu-env.txt", f"{DEV}/env.txt")
        log(dev.ops("setenv", f"{DEV}/env.txt"))
        target = cfg.get("memhog", {}).get("target_available_mb")
        if target:
            avail = int(dev.ops("memavail"))
            hold = avail - int(target)
            meta["memavail_before_hog_mb"] = avail
            if hold > 256:
                log(f"memhog: holding {hold} MiB ({avail} available, target {target})")
                meta["memhog"] = dev.ops("hog_start", hold, timeout=300)
                hog = True
            meta["memavail_at_launch_mb"] = int(dev.ops("memavail"))
        # System log from launch on, so low-memory kills during boot/loading are captured too.
        logcat = subprocess.Popen([dev.exe] + (["-s", dev.serial] if dev.serial else []) +
                                  ["logcat", "-b", "main,system,events", "-v", "threadtime", "-T", "1"],
                                  stdout=open(rdir / "logcat.txt", "w"), stderr=subprocess.DEVNULL,
                                  stdin=subprocess.DEVNULL)
        log(dev.ops("launch"))
        if not wait_until(lambda: dev.ops("pid", check=False), t["boot_timeout_s"], what="game process"):
            meta["status"] = "boot-timeout"
            return meta
        if not wait_until(lambda: dev.ops("count", "Present: connected", check=False) not in ("", "0"),
                          t["boot_timeout_s"], what="game window"):
            meta["status"] = "boot-timeout"
            return meta
        time.sleep(t["title_wait_s"])
        nav = cfg["navigation"]

        def press(code):
            # Only press while the game is on screen (checked on the device right before the
            # press). Seen 2026-12-03: a press reached the frontend and launched Dolphin, which
            # then stayed resident through later runs.
            out = dev.ops("safe_press", node, code, check=False)
            if "pressed" not in out:
                meta["status"] = "not-foreground"
                log(f"run {rid}: game not on screen ({out or 'no answer'}); no press sent, run stopped")
                return False
            return True

        for code, wait_s in nav["steps"]:
            if not press(code):
                return meta
            time.sleep(wait_s)
        # A press that lands while a menu is still animating in is ignored (seen 2026-12-02: the
        # Continue press after 4 s did nothing). Re-press until the level load starts; no presses
        # are sent once it has, so none reach gameplay.
        loading = lambda: dev.ops("count", WORLD_MARKER, check=False) not in ("", "0")
        alive = lambda: bool(dev.ops("pid", check=False))
        # The game can die before gameplay (seen: sparse device lost at the title menu); stop
        # waiting instead of pressing buttons into a dead game for minutes.
        died = lambda: not alive()
        meta["nav_retries"] = 0
        while not loading() and meta["nav_retries"] < nav.get("retries", 6):
            if died():
                meta["status"] = "crashed-before-gameplay"
                log(f"run {rid}: game died before gameplay")
                return meta
            meta["nav_retries"] += 1
            log(f"level load not started; pressing {nav.get('retry_key', 304)} again "
                f"({meta['nav_retries']}/{nav.get('retries', 6)})")
            if not press(nav.get("retry_key", 304)):
                return meta
            time.sleep(nav.get("retry_every_s", 8))
        if not wait_until(lambda: loading() or died(), t["load_timeout_s"], what="level load (world switch)") \
                or died():
            meta["status"] = "crashed-before-gameplay" if died() else "load-timeout"
            log(f"run {rid}: {meta['status']}")
            return meta
        if not wait_until(lambda: dev.ops("count", GAMEPLAY_MARKER, check=False) not in ("", "0") or died(),
                          t["load_timeout_s"], what="gameplay (physics results)") or died():
            meta["status"] = "crashed-before-gameplay" if died() else "load-timeout"
            log(f"run {rid}: {meta['status']}")
            return meta
        time.sleep(GAMEPLAY_SETTLE_S)
        pid = dev.ops("pid", check=False)
        if not pid:
            # The game died while loading (seen: low-memory kill under the 8 GB simulation).
            meta["status"] = "crashed-loading"
            log(f"run {rid}: game died while loading")
            return meta
        meta["pid"] = pid
        dev.ops("sampler_start", pid, f"{DEV}/out/sampler-{rid}.csv")
        dev.ops("workload_start", node, cfg["workload"]["half_sweep_s"], cfg["workload"]["idle_s"])
        time.sleep(t["warmup_s"])
        meta["measure_start"] = {"line": int(dev.ops("lines")), "uptime": float(dev.ops("uptime")),
                                 "kclock": float(dev.ops("kclock"))}
        end = time.time() + t["measure_s"]
        crashed = False
        while time.time() < end:
            time.sleep(5)
            if not dev.ops("pid", check=False):
                crashed = True
                break
        meta["measure_end"] = {"line": int(dev.ops("lines")), "uptime": float(dev.ops("uptime")),
                               "kclock": float(dev.ops("kclock"))}
        meta["status"] = "crashed" if crashed else "ok"
        log(f"run {rid}: {meta['status']}")
        return meta
    except Exception as e:  # keep going with the next run; record why this one failed
        meta["status"] = f"error: {e}"
        log(f"run {rid} failed: {e}")
        return meta
    finally:
        try:
            dev.ops("workload_stop", node, check=False)
            dev.ops("sampler_stop", check=False)
            if logcat:
                logcat.terminate()
            dev.ops("stop", check=False)
            if hog:
                dev.ops("hog_stop", check=False)
            dev.ops("collect", rid, check=False)
            for name in ("runtime.log", "dmesg.txt", "aot-misses-111.log", "sparse-binds.log"):
                dev.adb("pull", f"{DEV}/out/{rid}/{name}", winpath(rdir / name), check=False)
            dev.adb("pull", f"{DEV}/out/sampler-{rid}.csv", winpath(rdir / "sampler.csv"), check=False)
        finally:
            meta["finished"] = datetime.now().isoformat(timespec="seconds")
            (rdir / "run.json").write_text(json.dumps(meta, indent=2))


def cmd_run(a):
    cfg = load_matrix(a.matrix)
    if a.measure_s:
        cfg["timing"]["measure_s"] = a.measure_s
    if a.warmup_s is not None:
        cfg["timing"]["warmup_s"] = a.warmup_s
    reps = a.reps or cfg["run"]["reps"]
    dev = Device(cfg["device"])
    info = dict(line.split("=", 1) for line in dev.ops("info").splitlines() if "=" in line)
    dev.app_uid = info.get("owner", "").split(":")[0] or None   # for lmk_game_kills
    node = dev.ops("controller", cfg["device"]["controller"])
    if not node.startswith("/dev/input/"):
        sys.exit(f"controller '{cfg['device']['controller']}' not found (is it on and connected?)")
    # Every run restores the snapshot, and so does the end of the benchmark: refuse if the live saves
    # have changed since the snapshot (newer progress would be replaced).
    if dev.ops("pid", check=False):
        sys.exit("the game is running; quit it first")
    if dev.ops("verify") != "match":
        sys.exit("current saves differ from the snapshot (played since `prepare`?); "
                 "run `bench.py prepare --force` to snapshot them first")
    modes = [m for m in cfg["mode"] if not a.only or any(m["name"] == o.split(":")[0] for o in a.only)]
    fpss = [f for f in cfg["fps"] if not a.only or any(":" not in o or f["name"] == o.split(":")[1]
                                                       for o in a.only)]
    rng = random.Random(cfg["run"].get("seed", 0))
    plan = []
    for rep in range(1, reps + 1):
        block = [(m, f) for m in modes for f in fpss]
        rng.shuffle(block)
        plan += [(m, f, rep) for m, f in block]
    outdir = HERE / "results" / (datetime.now().strftime("%Y%m%d-%H%M%S") + "-" + Path(a.matrix).stem)
    outdir.mkdir(parents=True)
    (outdir / "matrix.toml").write_text(Path(a.matrix).read_text())
    log(f"{len(plan)} runs -> {outdir}")
    stayon = dev.ops("stayon_get")
    log(dev.ops("saveenv"))
    results = []
    try:
        dev.ops("stayon_set", 7)
        if a.warmup_launch:
            m, f, _ = plan[0]
            results.append(run_one(dev, cfg, m, f, 0, outdir, node, discard=True))
        for m, f, rep in plan:
            results.append(run_one(dev, cfg, m, f, rep, outdir, node))
    finally:
        log("restoring saves, gpu-env.txt and stay-awake setting")
        dev.ops("stop", check=False)
        log(dev.ops("restore", check=False))
        log("saves vs snapshot: " + dev.ops("verify", check=False))
        log(dev.ops("restoreenv", check=False))
        dev.ops("stayon_set", stayon if stayon and stayon != "null" else 0, check=False)
        (outdir / "runs.json").write_text(json.dumps(results, indent=2))
    log("done; analyze with: bench.py analyze " + str(outdir))


# ----------------------------------------------------------------------------------------------
# analysis

RE_SUMMARY = re.compile(r"TLOU frame summary: ([\d.]+) flips/s worst=([\d.]+)ms compiles=(\d+)")
RE_PACING = re.compile(r"TLOU frame pacing: frames=(\d+) p50=([\d.]+)ms p95=([\d.]+)ms p99=([\d.]+)ms "
                       r"low1%=([\d.]+)fps over50=(\d+) over100=(\d+)")
RE_MEMORY = re.compile(r"TLOU memory: rss=(-?\d+)MiB swap=(-?\d+)MiB arenas=(\d+)MiB "
                       r"arenas-in-use=(\d+)MiB arenas-released=(\d+)MiB")
RE_CPU = re.compile(r"TLOU CPU critical: main=([-\d.]+)% command=([-\d.]+)% draw=([-\d.]+)% "
                    r"recorder=([-\d.]+)%")
RE_ANSI = re.compile(r"\x1b\[[0-9;]*m")


def med(values):
    values = [v for v in values if v is not None]
    return statistics.median(values) if values else None


def mean(values):
    values = [v for v in values if v is not None]
    return statistics.fmean(values) if values else None


def parse_log_lines(lines):
    out = {"windows": [], "pacing": [], "memory": [], "cpu": []}
    for line in lines:
        if m := RE_SUMMARY.search(line):
            out["windows"].append((float(m[1]), float(m[2]), int(m[3])))
        elif m := RE_PACING.search(line):
            out["pacing"].append(tuple(float(x) for x in m.groups()))
        elif m := RE_MEMORY.search(line):
            out["memory"].append(tuple(int(x) for x in m.groups()))
        elif m := RE_CPU.search(line):
            out["cpu"].append(tuple(float(x) for x in m.groups()))
    return out


RE_SPARSE_BUF = re.compile(r"GPU: sparse buffer gpu=0x([0-9a-f]+)\.\.0x([0-9a-f]+)")
RE_FAULT = re.compile(r"\[\s*([\d.]+)\] kgsl kgsl-3d0: tlou-probe\[(\d+)\]: ctx .*? ib1 ([0-9A-Fa-f]+)/\S* "
                      r"ib2 ([0-9A-Fa-f]+)/")
NEAR_BYTES = 64 << 20


def fault_correlation(rdir, meta, r):
    """Sparse-fault investigation: where the faulting command buffers (kgsl ib1/ib2) sit relative to
    the sparse arenas' GPU ranges, and which binds preceded each fault (sparse-binds.log)."""
    pid = meta.get("pid")
    if not pid or not (rdir / "dmesg.txt").exists():
        return
    text = (rdir / "runtime.log").read_text(errors="replace")
    arenas = sorted({(int(a, 16), int(b, 16)) for a, b in RE_SPARSE_BUF.findall(text)})
    r["sparse_arenas"] = len(arenas)
    r["validator_anomalies"] = text.count("GPU sparse anomaly:")
    faults, seen = [], set()
    for line in (rdir / "dmesg.txt").read_text(errors="replace").splitlines():
        line = RE_ANSI.sub("", line)
        m = RE_FAULT.search(line)
        if m and m[2] == pid and line not in seen:   # dmesg re-dumps duplicate lines
            seen.add(line)
            faults.append((float(m[1]), int(m[3], 16), int(m[4], 16)))
    binds = []
    bl = rdir / "sparse-binds.log"
    if bl.exists():
        for row in csv.DictReader(bl.open(errors="replace")):
            try:
                base, off, size = int(row["arena_gpu"], 16), int(row["offset"], 16), int(row["size"], 16)
                binds.append((float(row["monotonic_s"]), base + off, base + off + size, row["op"]))
            except (KeyError, ValueError):
                continue
        if len(binds) > 1:
            span = binds[-1][0] - binds[0][0]
            r["binds_per_s"] = len(binds) / span if span > 0 else None
        r["bind_log_mib"] = bl.stat().st_size / 2**20

    def where(addr):
        if not arenas:
            return "no-arenas", None
        best = None
        for a, b in arenas:
            if a <= addr < b:
                return "inside", 0.0
            d = a - addr if addr < a else addr - b + 1
            best = d if best is None or d < best else best
        return ("near" if best <= NEAR_BYTES else "outside"), best / 2**20

    rows = []
    for t, ib1, ib2 in faults:
        w1, d1 = where(ib1)
        w2, d2 = where(ib2)
        recent = [b for b in binds if t - 2.0 <= b[0] <= t]
        near = sum(1 for b in recent for ib in (ib1, ib2) if b[1] - NEAR_BYTES <= ib < b[2] + NEAR_BYTES)
        rows.append({"kernel_s": t, "ib1": f"0x{ib1:x}", "ib1_where": w1, "ib1_dist_mib": d1,
                     "ib2": f"0x{ib2:x}", "ib2_where": w2, "ib2_dist_mib": d2,
                     "binds_2s": sum(1 for b in recent if b[3] == "bind"),
                     "unbinds_2s": sum(1 for b in recent if b[3] == "unbind"),
                     "binds_near_ib_2s": near})
    if rows:
        with (rdir / "faults.csv").open("w", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(rows[0]))
            w.writeheader()
            w.writerows(rows)
    r["faults_total"] = len(rows)
    r["faults_ib_inside"] = sum(1 for x in rows if "inside" in (x["ib1_where"], x["ib2_where"]))
    r["faults_ib_near"] = sum(1 for x in rows if "near" in (x["ib1_where"], x["ib2_where"]))


def analyze_run(rdir):
    meta = json.loads((rdir / "run.json").read_text())
    r = {"id": meta["id"], "mode": meta["mode"], "fps": meta["fps"], "rep": meta["rep"],
         "status": meta["status"], "discard": meta.get("discard", False)}
    if "measure_start" not in meta or not (rdir / "runtime.log").exists():
        return r
    s, e = meta["measure_start"], meta["measure_end"]
    lines = (rdir / "runtime.log").read_text(errors="replace").splitlines()[s["line"]:e["line"]]
    p = parse_log_lines(lines)
    minutes = max((e["uptime"] - s["uptime"]) / 60.0, 1e-6)
    r["minutes"] = round(minutes, 2)
    r["fps_mean"] = mean(w[0] for w in p["windows"])
    r["compile_windows"] = sum(1 for w in p["windows"] if w[2] > 0)
    if p["pacing"]:
        r["p50_ms"] = med(x[1] for x in p["pacing"])
        r["p95_ms"] = med(x[2] for x in p["pacing"])
        r["p99_ms"] = med(x[3] for x in p["pacing"])
        r["p99_worst_ms"] = max(x[3] for x in p["pacing"])
        r["low1_fps"] = med(x[4] for x in p["pacing"])
        r["hitch50_per_min"] = sum(x[5] for x in p["pacing"]) / minutes
        r["hitch100_per_min"] = sum(x[6] for x in p["pacing"]) / minutes
    if p["cpu"]:
        r["cpu_command_pct"] = mean(x[1] for x in p["cpu"])
        r["cpu_recorder_pct"] = mean(x[3] for x in p["cpu"])
    if p["memory"]:
        r["rss_max_mib"] = max(x[0] for x in p["memory"])
        r["rss_mean_mib"] = mean(x[0] for x in p["memory"])
        r["swap_max_mib"] = max(x[1] for x in p["memory"])
        r["arenas_max_mib"] = max(x[2] for x in p["memory"])
        r["arenas_in_use_max_mib"] = max(x[3] for x in p["memory"])
    samp = rdir / "sampler.csv"
    if samp.exists():
        rows = [row for row in csv.DictReader(samp.open())
                if row.get("uptime") and s["uptime"] <= float(row["uptime"]) <= e["uptime"]]
        num = lambda row, k: float(row[k]) if row.get(k) not in (None, "") else None
        if rows:
            r["gpu_busy_pct"] = mean(num(x, "gpu_busy_pct") for x in rows)
            r["gpuclk_mhz"] = mean((num(x, "gpuclk_hz") or 0) / 1e6 for x in rows)
            r["gpu_temp_max_c"] = max((num(x, "gpu_temp_mc") or 0) for x in rows) / 1000.0
            r["gpumem_max_mib"] = max((num(x, "gpumem_mapped_b") or 0) for x in rows) / 2**20
            r["memavail_min_mib"] = min((num(x, "memavail_kb") or 0) for x in rows) / 1024.0
            first, last = rows[0], rows[-1]
            r["swapout_pages"] = (num(last, "pswpout") or 0) - (num(first, "pswpout") or 0)
    dm = rdir / "dmesg.txt"
    if dm.exists() and meta.get("pid"):
        pid = meta["pid"]
        faults = thresholds = 0
        for line in dm.read_text(errors="replace").splitlines():
            line = RE_ANSI.sub("", line)
            m = re.match(r"\[\s*([\d.]+)\]", line)
            if not m or not (s["kclock"] <= float(m[1]) <= e["kclock"] + 5):
                continue
            faults += f"tlou-probe[{pid}]: ctx" in line
            thresholds += f"tlou-probe[{pid}]: gpu fault threshold" in line
        r["gpu_faults"] = faults
        r["gpu_faults_per_min"] = faults / minutes
        r["fault_threshold_kills"] = thresholds
    lc = rdir / "logcat.txt"
    if lc.exists():
        # lmkd logs one "killinfo: [pid,uid,oom_score_adj,..." event per kill.
        kills = [m for line in lc.open(errors="replace")
                 if (m := re.search(r"killinfo: \[(\d+),(\d+),(-?\d+),", line))]
        r["lmk_kills"] = len(kills)
        uid = meta.get("app_uid")
        r["lmk_game_kills"] = sum(1 for m in kills if uid and m[2] == str(uid))
    fault_correlation(rdir, meta, r)
    return r


METRICS = ["fps_mean", "low1_fps", "p50_ms", "p95_ms", "p99_ms", "hitch50_per_min", "hitch100_per_min",
           "gpu_busy_pct", "gpuclk_mhz", "gpu_temp_max_c", "cpu_command_pct", "rss_max_mib",
           "arenas_max_mib", "gpumem_max_mib", "memavail_min_mib", "swapout_pages", "gpu_faults_per_min",
           "fault_threshold_kills", "lmk_kills", "lmk_game_kills", "faults_total", "faults_ib_inside",
           "faults_ib_near", "validator_anomalies", "binds_per_s", "bind_log_mib"]


def fmt(v, digits=1):
    return "-" if v is None else (f"{v:.{digits}f}" if isinstance(v, float) else str(v))


def cmd_analyze(a):
    outdir = Path(a.results)
    runs = [analyze_run(d) for d in sorted(outdir.iterdir()) if (d / "run.json").exists()]
    keys = ["id", "mode", "fps", "rep", "status", "minutes"] + METRICS
    with (outdir / "runs.csv").open("w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=keys, extrasaction="ignore")
        w.writeheader()
        for r in runs:
            w.writerow({k: (round(v, 3) if isinstance(v, float) else v) for k, v in r.items()})
    groups = {}
    for r in runs:
        if not r["discard"]:
            groups.setdefault((r["fps"], r["mode"]), []).append(r)
    md = [f"# Arena benchmark: {outdir.name}", "",
          "Median across repetitions, with the range in brackets. A cell is marked ** when its range "
          "does not overlap the dense64 range for the same frame-rate setting.", ""]
    for fps in sorted({k[0] for k in groups}):
        md += [f"## {fps}", "", "| metric | " + " | ".join(m for (f, m) in sorted(groups) if f == fps) + " |",
               "|---|" + "---|" * sum(1 for (f, _) in groups if f == fps)]
        base = groups.get((fps, "dense64"), [])
        for metric in ["status"] + METRICS:
            cells = []
            for (f, m) in sorted(groups):
                if f != fps:
                    continue
                rs = groups[(f, m)]
                if metric == "status":
                    cells.append(", ".join(sorted(r["status"] for r in rs)))
                    continue
                vals = [r.get(metric) for r in rs if r.get(metric) is not None]
                if not vals:
                    cells.append("-")
                    continue
                lo, hi, mid = min(vals), max(vals), statistics.median(vals)
                bvals = [r.get(metric) for r in base if r.get(metric) is not None]
                flag = "**" if m != "dense64" and bvals and (hi < min(bvals) or lo > max(bvals)) else ""
                cells.append(f"{flag}{fmt(float(mid))} [{fmt(float(lo))}-{fmt(float(hi))}]{flag}")
            md.append(f"| {metric} | " + " | ".join(cells) + " |")
        md.append("")
    (outdir / "summary.md").write_text("\n".join(md))
    print("\n".join(md))
    log(f"wrote {outdir / 'runs.csv'} and {outdir / 'summary.md'}")


def cmd_analyze_logs(a):
    """Whole-log statistics from frame summary lines (works on logs without pacing lines)."""
    for item in a.logs:
        label, _, path = item.partition("=")
        p = parse_log_lines(Path(path).read_text(errors="replace").splitlines())
        steady = [w for w in p["windows"] if w[2] == 0]
        worst = sorted(w[1] for w in steady) or [0.0]
        q = lambda v, f: v[min(len(v) - 1, int(f * len(v)))]
        print(f"{label}: windows={len(p['windows'])} steady={len(steady)} "
              f"fps={fmt(mean(w[0] for w in steady), 2)} worst median={q(worst, .5):.1f} "
              f"p90={q(worst, .9):.1f} max={worst[-1]:.1f} ms >50ms windows={sum(x > 50 for x in worst)} "
              f"cmd-cpu={fmt(mean(c[1] for c in p['cpu']), 0)}% pacing-lines={len(p['pacing'])} "
              f"memory-lines={len(p['memory'])}")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("prepare")
    s.add_argument("--matrix", default=str(HERE / "matrix.toml"))
    s.add_argument("--force", action="store_true", help="replace an existing save snapshot")
    s.set_defaults(fn=cmd_prepare)
    s = sub.add_parser("calibrate")
    s.add_argument("--matrix", default=str(HERE / "matrix-8gb.toml"))
    s.set_defaults(fn=cmd_calibrate)
    s = sub.add_parser("run")
    s.add_argument("--matrix", default=str(HERE / "matrix.toml"))
    s.add_argument("--reps", type=int)
    s.add_argument("--measure-s", type=int)
    s.add_argument("--warmup-s", type=int)
    s.add_argument("--only", nargs="*", help="mode or mode:fps names, e.g. dense64 sparse:cap30")
    s.add_argument("--warmup-launch", action="store_true", help="one discarded run first (shader cache)")
    s.set_defaults(fn=cmd_run)
    s = sub.add_parser("analyze")
    s.add_argument("results")
    s.set_defaults(fn=cmd_analyze)
    s = sub.add_parser("analyze-logs")
    s.add_argument("logs", nargs="+", help="label=path/to/runtime.log")
    s.set_defaults(fn=cmd_analyze_logs)
    s = sub.add_parser("build-memhog")
    s.set_defaults(fn=cmd_build_memhog)
    a = ap.parse_args()
    a.fn(a)


if __name__ == "__main__":
    main()
