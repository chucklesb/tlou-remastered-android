# Configuration

Renderer and runtime settings are environment variables read at startup. On Android the launcher sets the values it needs; a rooted device can override any `GOW3_*`, `TU_*`, `FD_*` or `MESA_*` key in `files/tlou/gpu-env.txt` (owner = app uid, mode 600). The file is read before the Vulkan driver loads and its values replace the launcher's. Each line is `KEY=VALUE`; `#` starts a comment.

The tables below describe the switches the port reads. **Internal** entries are diagnostics or test hooks: they are documented so a log or an experiment can be understood, not because they are supported settings. Changing them can change image correctness, memory use or stability. Values are strings; booleans accept `0` and `1` (a few code paths also accept `y`/`t`). The default column is the value used by the shipping Android launch; where the code's own fallback differs, the description says so. The **Diagnostics, captures and dumps** and **Test hooks** sections are entirely internal; an entry described as "Diagnostic" or "Test hook" elsewhere is internal too.

The old `gow3.ini` file (`GOW3_CONFIG`) is a host-port compatibility path; the Android launcher does not create it. Launcher settings such as resolution, effects, HUD, controls and frame limit are described in [USING](USING.md).

## Launcher and process integration

These are set by the Android launcher for every game run. They describe the process boundaries and are not user settings; a rooted device can still override them through `gpu-env.txt`, and the values are listed here so a launch can be reproduced by hand.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_ANDROID_PORT` | 0, 1 | 1 | Marks a run under the Android port. Set by `GameActivity`. |
| `GOW3_ANDROID_INPUT` | 0, 1 | 1 | Enables the Android pad-state file input path. |
| `GOW3_PAD_FILE` | path | `files/tlou/controller.state` | Pad state written atomically by `PadBridge`; the runtime samples it every 20 ms. |
| `GOW3_AUDIO_FIFO` | path | `files/tlou/audio.fifo` | PCM FIFO played by `AudioBridge` (16-bit stereo, 48 kHz). |
| `GOW3_PRESENT_SOCKET` | path | `files/tlou/present.sock` | Unix socket over which the game sends `AHardwareBuffer` frames to `libgow3present.so`. |
| `GOW3_SCREEN_W` | pixels | launcher value; 1920 fallback | Presentation width. The launcher fixes the Android output at 1280×720 when the display is at least 720p and lets SurfaceControl scale it. |
| `GOW3_SCREEN_H` | pixels | launcher value; 1080 fallback | Presentation height; see `GOW3_SCREEN_W`. |
| `GOW3_DISPLAY_HZ` | Hz | 60 | Physical display refresh rate reported by Android; used for pacing and the default frame cap. |
| `GOW3_GPU_USER_DIR` | path | `files/tlou` | Directory holding `gpu-env.txt`, caches, captures and dumps. |
| `GOW3_VULKAN_DRIVER` | path | system driver | Absolute path to the selected Vulkan driver library. Empty or unset loads the system Vulkan loader. |
| `GOW3_MOVIE_SIZE` | WxH | native | Movie plane size for the scaled resolutions, set by the launcher when the internal resolution is 720p/540p/360p. |
| `GOW3_VSYNC` | 0, 1 | 1 (launcher) | Requests a paced swapchain. The launcher sets 0 for the 120 FPS limit; the present client treats an unset value as off. |
| `GOW3_FPS_LIMIT` | 0, 30, 60, 120 | 60 (launcher) | Present-thread frame cap, in FPS. 0 means no explicit cap; when unset the code uses the display rate capped at 120. The ADPF helper also reads it. |
| `GOW3_VBLANK_HZ` | Hz | 60 (launcher) | Virtual vblank frequency. 0 selects 480 Hz for an uncapped presentation; explicit values are used as given. |
| `GOW3_DMEM_REPORT_MB` | MiB | 4608 (launcher); pool size when unset | Direct-memory size reported to the guest. The launcher reports retail 4608 MiB without shrinking the actual pool. |
| `GOW3_ASYNC_SHADERS` | 0, 1 | 1 (launcher) | Allows shader compilation to overlap with GPU work. Set by the launcher. |
| `GOW3_FRAMES_AHEAD` | frames | 0 (launcher); 1 in the host settings | Frames the guest may run ahead of the GPU command thread. Set by the launcher. |

## Memory and buffer arenas

These control how guest buffer ranges are backed by Vulkan memory. The defaults are the shipping Android policy; the launcher changes some of them for 8 GB devices and Adreno 6xx (see [DEVICES](DEVICES.md)).

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_ARENA_LIMIT_MB` | MiB, at least 128 | 768 | Cap on dense arena memory. Only used when dense arenas are active. |
| `GOW3_ARENA_PAGE_MB` | 512, 1024, 2048 | driver limit | Cap on the arena page size. Smaller pages allow the buffers to be created on a memory-constrained device. |
| `GOW3_ARENA_RECLAIM` | 0, 1 | 1 | Return idle dense-arena pages to the allocator. `0` keeps them for the session. |
| `GOW3_ARENA_RECLAIM_AGE_S` | 8–60 seconds | 20 | Idle age before a dense-arena page is reclaimed. |
| `GOW3_CONSTANT_RING_MIB` | 32, 64, 128 | auto | Emergency override for the constant-ring size. Invalid values are ignored. |
| `GOW3_DENSE_ARENAS` | 0, 1 | 0 | Force VMA-backed dense arenas even when sparse residency is available. Manual escape hatch, not a tuning knob. |
| `GOW3_DENSE_ARENA_PAGE_MB` | 16, 32, 64 | 64 | Dense arena page size. The 8 GB policy uses 16 MiB. |
| `GOW3_DMEM_MB` | MiB, 5056–16384 | 5056 | Size of the emulated PS4 direct-memory pool. The guest contract depends on this; do not shrink it to reclaim RAM. |
| `GOW3_GC_A6XX_EARLY` | 0, 1 | 0 | Legacy alias for `GOW3_GC_LOW_RAM_EARLY`. Kept for upgraded installations. |
| `GOW3_GC_BUDGET_CACHE` | 0, 1 | 1 | Cache the texture-cache memory budget for 100 ms instead of reading it on every call. |
| `GOW3_GC_BUDGET_MB` | MiB | 0 (auto) | Force the texture-cache budget. 0 lets the driver's budget decide. |
| `GOW3_GC_HEADROOM_MB` | MiB, at most 1024 | 0 | Leave this much of the reported Vulkan budget unused. Used by the 8 GB policy. |
| `GOW3_GC_LOW_RAM_EARLY` | 0, 1 | 0 | Collect texture-cache garbage earlier. The 8 GB policy enables it. |
| `GOW3_GC_STARTUP_RULE` | 0, 1 | 0 | Re-enable the startup budget rule on discrete GPUs. |
| `GOW3_HOST_ARENAS` | 0, 1 | 1 | Back guest buffers in host-visible arenas when the driver has them. |
| `GOW3_IGPU_ARENAS` | `host`, `local` | `host` | Placement for integrated GPUs. `local` uses device-local arenas. |
| `GOW3_IMAGE_REAPER` | 0, 1 | 0 | Enable the image reaper. Diagnostic; normally the cache evicts images itself. |
| `GOW3_IMAGE_RECYCLE` | 0, 1 | 1 | Recycle image allocations of the same shape instead of destroying them. |
| `GOW3_KEEP_FREED_IMAGES` | 0, 1 | 0 | Never destroy freed images. Diagnostic for use-after-free checks. |
| `GOW3_RESIDENCY_CHUNKS` | 0, 1 | 1 | Use the sparse residency pool for arena chunks. The A6xx and 8 GB policies disable it. |
| `GOW3_SPARE_IMAGE_BLOCK` | 0, 1 | 1 | Keep one spare image-memory block to absorb allocation spikes. |
| `GOW3_STAGING_IDLE_FRAMES` | frames, 16–3000 | 3000 | Idle frames before a low-memory staging block is released. |
| `GOW3_STAGING_IDLE_LIMIT_MB` | MiB, at most 2048 | unlimited | Only release idle staging blocks above this total. The 8 GB policy sets 32 MiB. |
| `GOW3_STAGING_KEEP_MB` | MiB | 512 | Idle host staging memory kept for reuse. The 8 GB policy sets 32 MiB. |
| `GOW3_STAGING_KEEP_VRAM_MB` | MiB | 32 | Idle device-local staging memory kept. The 8 GB policy sets 0. |
| `GOW3_STAGING_LARGE_MB` | MiB | 128 | Size of the preallocated large staging block. 0 disables it; the 8 GB policy sets 0. |
| `GOW3_STAGING_PREWARM_BLOCKS` | blocks | auto | Number of staging blocks preallocated at startup. The 8 GB policy sets 1. |
| `GOW3_STREAM_MB` | MiB, 64–2048 | 512 | Stream-buffer ring size. The 8 GB policy sets 128 MiB. |
| `GOW3_STREAM_MEMORY` | `cached`, `device`, `host` | `cached` | Memory placement for the stream ring. |
| `GOW3_STREAM_REUSE` | 0, 1 | 0 | Reuse stream ranges between uploads. Off because the lookups cost more than they saved. |
| `GOW3_SPARSE_BLOCK_KB` | power of two, at least 16 | 2048 | Smallest sparse bind, in KiB. Testing override; `16` restores the faulting behaviour on Turnip/Adreno 7xx. Ignored with dense arenas. |
| `GOW3_SPARSE_BIND_LOG` | 0, 1 | 0 | Log every sparse bind/unbind with the GPU address range to `files/tlou/sparse-binds.log`. |
| `GOW3_SPARSE_VALIDATE` | 0, 1 | 0 | Check each sparse bind against a shadow map; anomalies go to the game log. |
| `GOW3_SPARSE_BIND_SYNC` | 0, 1 | 0 | Idle the graphics and sparse queues before each bind batch. Diagnostic only; it changes timing. |
| `GOW3_DEDICATED_IMAGES` | 0, 1 | 0 | Let VMA decide whether an image gets a dedicated allocation. 1 restores the old behaviour. |
| `GOW3_TINY_IMAGE_READBACK` | 0, 1 | 0 | Process tiny image readbacks through the small-copy path. |
| `GOW3_DEPTH_LAYER_CAPACITY` | 0, 1 | 1 | Account for the full depth-layer capacity when sizing depth images. |
| `GOW3_DIRECT_MEMORY_ACCESS` | 0, 1 | 0 | Map guest memory directly instead of staging it through the buffer cache. |
| `GOW3_PAGEABLE_MEMORY` | 0, 1 | 1 | Use pageable device-local memory when the driver supports it. 0 requests non-pageable allocations. |

## Copies, readback and synchronization

The port keeps one precise readback level: readbacks stay enabled, and only the explicit end-of-pipe/physics results are page-protected. These switches are for diagnosis and A/B tests; changing them can change image correctness, not just speed.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_ASYNC_FENCES` | 0, 1 | 0 | Signal fences asynchronously. A/B switch for fence-wait cost. |
| `GOW3_ASYNC_READBACK` | 0, 1 | 0 | Page-protect async readbacks. Off by default; the old global-protect path. |
| `GOW3_DEFERRED_READBACK` | 0, 1 | 1 in code; launcher sets 0 | Defer readback processing. The Android launcher disables it for the shipping path. |
| `GOW3_STALE_READBACK` | 0, 1 | 1 in code; launcher sets 0 | Allow a readback to return the previous value while a newer one is pending. |
| `GOW3_READBACKS` | 0, 1, 2 | 1 (relaxed) | Readback level: 0 disabled, 1 relaxed, 2 precise. Precise mode is not used because it caused artifacts. |
| `GOW3_FRAMES_IN_FLIGHT` | frames | 0 | Frames the command processor may have in flight. Copied command buffers force 0. |
| `GOW3_COPY64_EOP_READBACK` | 0, 1 | 0 | Use the small-copy path for 64-bit end-of-pipe readbacks. |
| `GOW3_COPY_GPU_BUFFERS` | 0, 1 | 0 | Copy command buffers to GPU memory instead of recording in place. |
| `GOW3_COPY_MERGE_KB` | KiB | 64 | Merge neighbouring copies within this distance into one operation. |
| `GOW3_COPY_SPLIT_KB` | KiB | 0 | Split copy batches at this size. 0 disables splitting. |
| `GOW3_COPY_THREADS` | 0–16 | available threads / 4, clamped 1–4 | Number of host-copy worker threads. 0 disables the pool. |
| `GOW3_COPY_WAIT_BLOCK` | 0, 1 | 1 | Copy workers spin briefly and then sleep; 0 uses yield loops. |
| `GOW3_DMA_EOP_READBACK` | 0, 1 | 0 | Land small DMA copies with the next end-of-pipe readback. Requires `GOW3_SHARE_UNFINISHED_WRITES=1`. |
| `GOW3_DMA_SYNC` | list | empty | Comma-separated DMA addresses to synchronize (hex). Diagnostic. |
| `GOW3_DMA_TRIGGER` | path | empty | Create this file to force an end-of-pipe readback of pending DMA ranges. Diagnostic. |
| `GOW3_EOP_READBACK` | 0, 1, 2 | 1 | End-of-pipe readback mode. 1 is the shipping selective path; 2 is precise mode and is not used. |
| `GOW3_EOP_READBACK_SHADERS` | hash:binding,... | two built-in cloth shaders | Override the shader/binding pairs that need an end-of-pipe readback. |
| `GOW3_EOP_RANGE_TRACE` | hex,hex,hex | empty | Print end-of-pipe activity for three guest address ranges. Diagnostic. |
| `GOW3_EXACT_STRIDED_RANGES` | 0, 1 | 1 | Use exact strided range sizes instead of the conservative extent. 0 restores the old path. |
| `GOW3_FAULT_TIMES` | 0, 1 | 0 | Print time spent in write-fault handling. |
| `GOW3_FAULT_WINDOW` | KiB, 4–1024 | 256 | Window extended around a write fault so neighbouring writes share one fault. |
| `GOW3_FETCH_BATCH_KB` | KiB, 8–1024 | 256 | Fetch the finished pages of a fault window in one copy. Values below 8 disable batching. |
| `GOW3_FETCH_BATCH_MAPPED` | 0, 1 | 1 | Use batched fetches for write faults in host-mappable arenas. |
| `GOW3_FETCH_NO_BLOCK` | 0, 1 | 0 in code; launcher sets 1 | Let write faults wait for unfinished GPU writes on the faulting thread instead of submitting a wait. |
| `GOW3_FEWER_DRAINS` | 0, 1 | 0 | Drain less often when nested command buffers are submitted. |
| `GOW3_FRAME_DUMP_TRIGGER` | path | empty | Create this file to dump up to 12 frames, one second apart. Diagnostic. |
| `GOW3_FULL_BARRIERS` | 0, 1 | 0 | Use full pipeline barriers instead of the tracked subset. |
| `GOW3_LAND_ON_GUEST` | 0, 1 | 0 in code; launcher sets 1 | Land readback results on the guest thread instead of the GPU command thread. |
| `GOW3_LAZY_WRITES` | 0, 1 | 0 | Defer write tracking. Incompatible with precise readbacks. |
| `GOW3_OPEN_RAYCAST_READBACKS` | 0, 1 | 0 | Keep raycast readbacks open until the fence instead of closing them eagerly. |
| `GOW3_PENDING_GRANULE_WORDS` | 0, 1 | 1 | Mark pending writes per granule word. 0 restores the original path. |
| `GOW3_PENDING_WRITE_INDEX` | 0, 1 | 1 | Use the indexed pending-write lookup. 0 restores the original algorithm. |
| `GOW3_PIPE_VERIFY` | interval | 0 | Verify the draw pipe every N operations. 0 disables verification. |
| `GOW3_PIPE_WRITE_END` | 0, 1 | 1 | Publish pipe writes at the end of the batch instead of one by one. |
| `GOW3_RAYCAST_FLUSH` | `batch`, `immediate` | `batch` | Batch raycast readback flushes. `immediate` restores the old flush. |
| `GOW3_READBACK_GUARD` | 0, 1 | 1 | Guard readback ranges against invalid guest addresses. |
| `GOW3_READBACK_LATENCY` | 0, 1 | 0 | Measure readback latency. |
| `GOW3_READBACK_LINEAR` | 0, 1 | 0 | Use linear images for readbacks instead of tiled images. |
| `GOW3_READBACK_POOL` | 0, 1 | 1 | Reuse readback buffers from a pool. |
| `GOW3_READBACK_SKIP` | hex hash | 0 | Skip CPU readbacks for this compute shader hash. Diagnostic. |
| `GOW3_READBACK_STATS` | 0, 1 | 0 | Print readback statistics. |
| `GOW3_READBACK_TRIGGER` | path | empty | Create this file to dump pending readbacks. Diagnostic. |
| `GOW3_READBACK_WAKE` | 0, 1 | 0 in code; launcher sets 1 | Wake the GPU command thread when a pending readback finishes instead of polling every 1 ms. |
| `GOW3_READ_SOURCES` | 0, 1 | 0 | Track which guest writes feed readbacks. Requires `GOW3_FAULT_STATS=1`. |
| `GOW3_SHARED_FINISHED_WRITES` | 0, 1 | 0 | Allow CPU writes beside finished GPU writes. |
| `GOW3_SHARED_WRITES` | 0, 1 | 1 | Allow CPU and GPU to share a page; GPU bytes stay GPU-owned. |
| `GOW3_SHARE_CHECK` | 0, 1 | 0 | Verify shared-page bookkeeping. |
| `GOW3_SHARE_UNFINISHED_WRITES` | 0, 1 | 0 | Allow CPU writes beside GPU writes that are still running. |
| `GOW3_SMALL_READBACK_ALIGN` | power of two, at least 64 | 256 | Alignment granule for small readbacks, in bytes. |
| `GOW3_STATIC_BUFFERS` | 0, 1 | 1 | Back static guest buffers with arena memory instead of copying them on every bind. |
| `GOW3_STATIC_MIN_BYTES` | bytes | 1024 in code; launcher sets 512 | Minimum size for a static buffer to use the arena. |
| `GOW3_STATIC_TRACK_KB` | KiB | 64 | Track static ranges within this granularity. 0 uses exact tracking. |
| `GOW3_URGENT_COPIES` | 0, 1 | 1 | Run copies needed by the current submission before lower-priority work. |
| `GOW3_WAIT_PAGE_READ` | 0, 1 | 1 | Wait for a page read instead of downloading it when the data is host-mapped. |
| `GOW3_WAIT_SERVICES_FAULTS` | 0, 1 | 0 | Service guest page faults while the command thread waits. |
| `GOW3_WAIT_TRACE` | 0, 1 | 0 | Trace end-of-pipe and memory waits by address window. |
| `GOW3_WORK_RETIRED` | 0, 1 | 1 | Count a submission as idle once the GPU has retired its work, not only when the submit count reaches zero. |
| `GOW3_DEFERRED_WAITS` | `land`, unset | enabled | Defer readback waits to the draw thread. `land` disables the pass. |
| `GOW3_DEFER_RAYCAST_FENCES` | 0, 1 | 1 | Defer raycast fences until the frame ends. |
| `GOW3_SYNC_GPU_CONSTANTS` | 0, 1 | 0 | Synchronize guest-written constant buffers before dispatch. |
| `GOW3_SYNC_SUBMIT` | 0, 1 | 0 | Make submission wait for the previous frame's GPU work. Fixes a cloth flicker at a frame-rate cost. |
| `GOW3_ORDERED_SUBMIT` | 0, 1 | 1 | Keep draw-pipe submissions ordered. 0 drains here instead. |

## Pipelines, shaders and descriptors

Pipeline and shader behaviour. The defaults are the shipping configuration; the `TLOU`-prefixed entries are TLOU-specific fast paths that exist only in this port.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_AIM_FOCUS_FIX` | 0, 1 | 1 | Correct the aim/focus region for scaled internal resolutions. 0 disables the correction. |
| `GOW3_BACKGROUND_WARMUP` | 0, 1 | 1 | Warm the pipeline cache on background threads before the first frame. 0 waits for on-demand compilation. |
| `GOW3_BARRIER_STATS` | 0, 1 | 0 | Print barrier statistics. |
| `GOW3_CLAMP_LEGACY_MATH` | 0, 1 | 0 | Clamp legacy shader math results. |
| `GOW3_COMPUTE_CACHED_HIT` | 0, 1 | 1 | Serve repeated compute-pipeline lookups from the cache-hit path. 0 preserves the old path. |
| `GOW3_COMPUTE_PRECOMPILE` | 0, 1 | 1 | Precompile compute pipelines at dispatch setup. 0 disables the hook. |
| `GOW3_COMPUTE_WAIT_DRAIN` | `all`, unset | targeted | Drain all unmet compute waits instead of only the targeted set. |
| `GOW3_COMPUTE_WAIT_STATS` | 0, 1 | 0 | Print compute-wait drain statistics. |
| `GOW3_CPU_TRIMS` | 0, 1 | 0 in code; launcher sets 1 | Trim per-packet CPU bookkeeping in the draw-preparation path. |
| `GOW3_DEPTH_FEEDBACK_GENERAL` | 0, 1 | 0 | Sample depth feedback in the general layout. |
| `GOW3_DRAW_PIPE` | 0, 1 | auto | Force the pipelined draw recorder on or off. Unset chooses by core count and GPU. |
| `GOW3_EFFECT_SHARP_FILTER` | 0, 1 | 1 | Filter garbage effect-buffer ranges before a shader reads them. |
| `GOW3_EXTENT_DEBUG` | any | unset | Print extent details for one known shader hash. Diagnostic. |
| `GOW3_GPU_CLOCK` | `100mhz`, `tsc`, unset | unset | Clock source for GPU timestamps. Unset uses nanoseconds. |
| `GOW3_GPU_ID` | integer | -1 | Override the reported GPU id. -1 keeps the emulated value. |
| `GOW3_GPU_PROFILE` | 0, 1 | 0 | Capture the SPIR-V of two known compute shaders. Diagnostic. |
| `GOW3_GPU_RANGE_CACHE` | 0, 1 | 1 | Cache GPU range lookups. 0 disables the cache. |
| `GOW3_GPU_THREAD_CORE` | CPU index, 0–63 | unset | Pin the GPU command thread to one CPU. Diagnostic; the normal policy uses a mask. |
| `GOW3_GPU_CHECKPOINTS` | 0, 1, 2 | 0 | Enable GPU checkpoints; 2 also records callers. Requires driver support. |
| `GOW3_HOT_PAGES` | 0, 1 | 0 | Keep recently written pages mapped instead of re-protecting them. |
| `GOW3_HOT_WINDOW_TTL` | seconds | 3 | How long a hot page stays hot. |
| `GOW3_INTERP_INT_FIX` | 0, 1 | auto | Force the integer-interpolation fix. Unset enables it when the driver lacks barycentrics. |
| `GOW3_INVARIANT_POSITION` | 0, 1 | 0 | Compute vertex positions invariantly. Diagnostic for position cracks. |
| `GOW3_LATE_CONSTANTS` | 0, 1, r | 0 | Read constants late; `r` also enables the register path. |
| `GOW3_LATE_CONSTANTS_DEFER` | 0, 1 | 1 | Defer late-constant reads to the last possible point. |
| `GOW3_LATE_CONSTANTS_VERIFY` | 0, 1 | 0 | Verify late constants against the eager value. |
| `GOW3_LDS_BARRIERS_MULTIWAVE` | hash,... | two cloth shaders | Shaders that receive multiwave LDS barriers. |
| `GOW3_LDS_BARRIER_REGIONS` | hash,... | two cloth shaders | Shaders that receive region-based LDS barriers. |
| `GOW3_LDS_BARRIER_SITES` | first-last,... | empty | Instruction-site ranges for LDS barriers. |
| `GOW3_LOG_LDS` | 0, 1 | 0 | Log shared-memory barrier insertion. |
| `GOW3_NO_MOTION_BLUR` | 0, 1 | 0 | Skip the motion-blur computes and reuse their last image. |
| `GOW3_ON_DEMAND_PIPELINES` | 0, 1 | 0 | Start pipeline compilation on demand instead of warming the cache. |
| `GOW3_PARALLEL_PIPELINES` | 0, 1 | 0 in code; launcher sets 1 | Build new graphics pipelines on compiler threads. |
| `GOW3_PARALLEL_WARMUP` | thread count | 0 | Pipeline warm-up worker count. 0 keeps warm-up single-threaded. |
| `GOW3_PIPE_SPIN_US` | microseconds | 200 on 12+ cores, 50 otherwise | How long the draw pipe spins before sleeping. |
| `GOW3_PIPELINE_BINARIES` | 0, 1 | 1 | Use the Vulkan pipeline-binary cache. Also requires `GOW3_PIPELINE_CACHE=1`. |
| `GOW3_PIPELINE_BINARY_ISOLATED` | 0, 1 | 0 | Run in pipeline-binary capture mode. Used with `GOW3_PIPELINE_CAPTURE_ONLY`. |
| `GOW3_PIPELINE_CAPTURE_ONLY` | 0, 1 | 0 | Capture pipelines without using them for rendering. |
| `GOW3_PIPELINE_CACHE` | 0, 1 | 1 | Enable the in-memory pipeline cache. 0 disables it and the pipeline-binary cache. |
| `GOW3_PREFETCH_PIPELINES` | 0, 1 | 0 in code; launcher sets 1 | Prefetch pipelines used by upcoming draws. |
| `GOW3_PREP_POOL` | 0, 1 | 0 in code; launcher sets 1 | Reuse draw-preparation chunks from a pool. |
| `GOW3_PREP_WORKERS` | 0–16 | auto in code; launcher sets 0 | Draw-preparation worker threads. The launcher sets 0 because workers did not raise FPS. |
| `GOW3_QUALCOMM_COMPUTE_RETRY` | 0, 1 | 1 on Qualcomm | Retry a failed compute pipeline with the Qualcomm compatibility variant. Only applies to the proprietary Qualcomm driver. |
| `GOW3_QUALCOMM_FLOAT_CONTROLS_RETRY` | 0, 1 | 1 on Qualcomm | Retry with the float-controls variant after a Qualcomm pipeline failure. |
| `GOW3_QUALCOMM_IMAGE1D_RETRY` | 0, 1 | 1 on Qualcomm | Retry with the narrow image1D variant after a Qualcomm pipeline failure. |
| `GOW3_SHADER_LOOP_LIMIT` | iterations | 0 | Guard shader loops with this iteration limit. 0 inserts no guard. |
| `GOW3_SKIP_COMPUTE_REBIND` | 0, 1 | 1 | Reuse compute descriptors when the binding set did not change. |
| `GOW3_SKIP_IB_DRAIN` | 0, 1 | 0 | Do not drain the draw pipe before nested compute command buffers. |
| `GOW3_SQUARE_PASS` | 0, 1 | 1 | Use the square-pass pipeline for full-screen passes. 0 forces the generic path. |
| `GOW3_SRT_CHECK` | 0, 1 | 0 | Verify SRT (shader resource table) ranges before use. |
| `GOW3_SRT_CHECK_LINES` | lines | 16 | Maximum SRT mismatch lines printed per report. |
| `GOW3_SRT_NATIVE` | 0, 1 | 1 on ARM64 | Use the native ARM64 SRT flattening path. 0 uses the portable path. |
| `GOW3_SRT_PENDING_DRAIN` | mode | 1 | How pending SRT writes are drained before a read. |
| `GOW3_SRT_SYNC` | 0, 1 | 1 | Synchronize SRT updates with the draw pipe. |
| `GOW3_SRT_WATCH` | 0, 1 | 0 | Watch the first late-changed SRT source for the guest write that changes it. |
| `GOW3_TEXTURE_HELPER` | 0, 1 | auto | Run a spinning texture-binding helper. Unset chooses by available cores. |
| `GOW3_TLOU_BUFFER_SPEC_FAST` | 0, 1 | 1 on Android | Use the fast buffer-specialization path for TLOU. 0 disables it. |
| `GOW3_TLOU_BUFFER_SPEC_VERIFY` | 0, 1 | 0 | Verify the fast buffer specialization against the full build. |
| `GOW3_TLOU_COMPUTE_MEMO` | 0, 1 | 0 | Memoize compute-pipeline specialization. The launcher keeps it off. |
| `GOW3_TLOU_COMPUTE_MEMO_VERIFY` | 0, 1 | 0 | Verify the compute memo against a fresh specialization. |
| `GOW3_TLOU_GFX_SPEC_FAST` | 0, 1 | 1 on Android | Use the fast graphics-specialization path. 0 disables it. |
| `GOW3_TLOU_GFX_SPEC_VERIFY` | 0, 1 | 0 | Verify the fast graphics specialization. |
| `GOW3_TLOU_HOST_COPY_BATCH` | 0, 1 | 0 | Batch consecutive host copies into one chunk command. The launcher keeps it off. |
| `GOW3_TLOU_PACKET_FLATBUF` | 0, 1 | 1 | Use the flat-buffer packet path. 0 restores the prior path. |
| `GOW3_TLOU_PENDING_WORD_HIT` | 0, 1 | 1 | Use the word-level pending-write hit test. |
| `GOW3_TLOU_PIPE_PARK` | 0, 1 | 1 on Android | Park the draw pipe while it waits. 0 restores the busy path. |
| `GOW3_TRACKER_CAP` | entries | 0 | Trim the barrier tracker above this many entries. 0 disables trimming. |
| `GOW3_TRACKER_MERGE_GAP` | bytes | 64 | Merge barrier-tracker ranges that are this close. 0 disables merging. |
| `GOW3_VK_RECORD_THREAD` | 0, 1 | 1 | Record command buffers on a separate thread. 0 records on the calling thread. |
| `GOW3_WARMUP_READERS` | threads | 0 (auto) | Pipeline warm-up reader threads. 0 uses half the warm-up threads. |
| `GOW3_WAVE64_ALL_BALLOTS` | 0, 1 | 0 | Treat every wave64 ballot as active instead of deriving the mask from unpack operations. |
| `GOW3_WAVE_BUFFER_BARRIERS` | 0, 1 | 0 | Insert buffer barriers for wave64 shared-memory operations. |

## Presentation and frame pacing

How completed frames reach Android and how the guest is paced. The launcher sets the frame limit and VSync from the in-game settings; the rest are diagnostic or emergency overrides.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_ADPF` | 0, 1 | 0 | Use Android's Dynamic Performance Framework to request a performance level. The launcher sets it from the ADPF setting. |
| `GOW3_DEFER_FLIPS` | 0, 1 | 1 | Queue deferred flips at the end of the frame. 0 queues them immediately. |
| `GOW3_FINISH_AT_FLIP` | 0, 1 | 0 | Wait for the GPU at each flip instead of at submission. |
| `GOW3_FEEDBACK_LOOP_LAYOUT` | 0, 1 | 1 | Sample render targets in the feedback-loop layout when available. 0 uses the general layout. |
| `GOW3_FRAME_LOG` | path | empty | Write frame events to this file. Diagnostic. |
| `GOW3_FRAME_STATS` | 0, 1 | 0 | Collect per-frame stall diagnostics (waits and compile kinds). The bench kit uses the frame summary instead. |
| `GOW3_GFX_START_DELAY_US` | microseconds | 0 | Delay each graphics submission. Diagnostic for synchronization bugs. |
| `GOW3_GFX_WAIT_SUBMIT_DONE_MS` | milliseconds | 0 | Wait this long for the previous graphics submission before starting the next. Diagnostic. |
| `GOW3_HR_SLEEP` | 0, 1 | 1 | Use high-resolution sleeps. 0 uses a plain timer per sleep. |
| `GOW3_HR_VBLANK` | 0, 1 | 1 | Use high-resolution vblank waits. Windows-only setting; kept for completeness. |
| `GOW3_PERF_DIAG` | 0, 1 | 0 | Enable driver-wait diagnostics. `TLOU_DRIVER_WAIT_PROFILE=1` also enables them. |
| `GOW3_PERF_SAMPLER_PAUSE` | 0, 1 | 1 | Sample CPU/RAM/GPU/VRAM once a second while the overlay is shown; 0 samples every 500 ms. |
| `GOW3_POLL_ON_COMPLETION` | 0, 1 | 1 | Use completion-driven polling for readbacks. 0 uses 0.25 ms polls. |
| `GOW3_POLL_WHILE_WAITING` | 0, 1 | 1 | Poll while waiting for presentation. 0 waits plainly. |
| `GOW3_PRESENT_BUFFERS` | 2–8 | 3 | Number of swapchain buffers: one shown, one pending, one rendered. |
| `GOW3_PRESENT_MODE` | Vulkan present mode | `Mailbox` | Requested Vulkan present mode. |
| `GOW3_PRESENT_QUEUE` | 0, 1 | 1 | Use a separate present queue when the device has one. |
| `GOW3_PRESENT_SKIP_CLEAR` | 0, 1 | 0 | Skip the clear when the blit covers the whole image. |
| `GOW3_PRESENT_THREAD` | 0, 1 | 1 | Run a separate swap/present thread. 0 presents on the caller. |
| `GOW3_ASYNC_IRQ` | 0, 1 | 0 | Signal guest interrupts asynchronously. |
| `GOW3_EQUEUE_ALWAYS_NOTIFY` | 0, 1 | 0 | Notify the event queue on every trigger instead of only when a waiter is present. |
| `GOW3_EQUEUE_SPIN_US` | microseconds, at most 2000 | 0 | Spin this long before sleeping in the event queue. |
| `GOW3_EQUEUE_STATS` | 0, 1 | 0 | Print event-queue trigger and wakeup statistics. |
| `GOW3_IRQ_WAIT_SPIN` | microseconds, at most 2000 | 0 | Spin this long waiting for a GPU interrupt before sleeping. |
| `GOW3_SUBMIT_NO_WAIT` | 0, 1 | 0 | Do not wait for the previous submission at `sceGnmSubmitDone`. |
| `GOW3_SUBMIT_STATS` | 0, 1 | 0 | Print command-buffer submission statistics. |
| `GOW3_SUBMIT_WAIT_STATS` | 0, 1 | 0 | Print statistics for the wait after `sceGnmSubmitDone`. |
| `GOW3_TIMESTAMP_STATS` | 0, 1 | 0 | Trace GPU timestamp writes. |
| `GOW3_VBLANK_PRIORITY` | 0, 1 | 1 | Raise the vblank thread priority. 0 keeps normal priority. |
| `GOW3_VK_MARKERS` | 0, 1 | 0 | Enable Vulkan guest and host debug markers. |
| `GOW3_VK_VALIDATION` | 0, 1 | 0 | Enable Vulkan validation layers. |
| `GOW3_VK_VALIDATION_SYNC` | 0, 1 | 0 | Synchronize validation-layer output. |

## Audio

The Android audio path writes 16-bit stereo 48 kHz PCM into a FIFO. The launcher starts the bridge and the game writes into it; if the bridge is unavailable the game runs with `GOW3_AUDIO=none` and no sound.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_AUDIO` | `none`, unset | FIFO | `none` disables audio output and uses a timer for pacing. The launcher sets it when the audio bridge is unavailable. |
| `GOW3_AUDIO_DUMP` | path prefix | empty | Write the converted PCM of each port to `<prefix>.port<N>.<channels>.<format>`. |
| `GOW3_AUDIO_STATS` | 0, 1 | 0 | Print audio timing statistics. |
| `GOW3_AUDIO_TRACE` | 0, 1 | 0 | Trace audio jobs and instance configuration. |

## Input, prompts and host controls

The Android launcher uses the pad-state file and the touch overlay. The keyboard/mouse and `gow3.ini` control maps are inherited from the desktop port; they do not receive input on Android in this version.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_PAD_MAP` | map string | built-in | Host gamepad mapping from `gow3.ini`. |
| `GOW3_PAD_QUIET` | 0, 1 | 0 | Suppress the periodic pad-file diagnostic print. Input updates are never skipped. |
| `GOW3_PAD_REPLAY` | path | empty | Replay a recorded pad sample file. Diagnostic. |
| `GOW3_KEY_MAP` | map string | built-in | Host keyboard mapping. Not connected on Android. |
| `GOW3_MOUSE` | 0, 1 | 1 | Enable the host mouse path. Not connected on Android. |
| `GOW3_MOUSE_AIM_SENS` | 0.1–10 | 1.0 | Mouse sensitivity while aiming, multiplied by `GOW3_MOUSE_SENS`. |
| `GOW3_MOUSE_INVERT` | 0, 1 | 0 | Invert the mouse Y axis. |
| `GOW3_MOUSE_INVERT_X` | 0, 1 | 0 | Invert the mouse X axis. |
| `GOW3_MOUSE_LOOK` | 0, 1 | 1 | Enable the camera-speed hooks. 0 disables the mouse and controller camera hooks. |
| `GOW3_MOUSE_MAP` | map string | built-in | Host mouse button mapping. |
| `GOW3_MOUSE_SENS` | 0.1–10 | 1.0 | Mouse look sensitivity. |
| `GOW3_MOUSE_VERTICAL` | 0.1–10 | 1.0 | Vertical mouse speed relative to horizontal. |
| `GOW3_STICK_SPEED` | 0.25–4.0 | 1.0 | Controller stick speed multiplier. |
| `GOW3_PROMPTS` | `auto`, `keyboard`, `playstation`, `xbox`, `controller`, `1`, `0` | `auto` | Button-prompt style. The Android build keeps the game's own prompts. |
| `GOW3_PROMPTS_LOG` | 0, 1 | 0 | Log prompt texture identification. |
| `GOW3_PROMPTS_TEST_HASH` | kind,hash,button | empty | Register a test prompt texture. Diagnostic. |

## Host renderer settings

These come from the shadPS4 settings layer. The Android build uses the defaults; the names remain available because they are read by the same code and can appear in a captured environment.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_HDR` | 0, 1 | 0 | Allow HDR output. The Android presenter is SDR in this build. |
| `GOW3_NULL_GPU` | 0, 1 | 0 | Run without a GPU. Diagnostic; the game does not render. |
| `GOW3_ENGINE_FPS` | 30, 60, 120 | 120 | Engine frame-rate preset used by the host settings file. The Android launcher drives the limit through `GOW3_FPS_LIMIT`. |
| `GOW3_INTERNAL_WIDTH` | pixels | 1920 | Reported internal screen width. |
| `GOW3_INTERNAL_HEIGHT` | pixels | 1080 | Reported internal screen height. |

## Runtime services, files and guest identity

The native runtime's process-level settings. The launcher sets the ones it needs; the rest are diagnostics or host compatibility.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_CONFIG` | path | `gow3.ini` | Host settings file. The Android launcher does not create it; its keys are overridden by the environment. |
| `GOW3_CLOCK_TRACE` | 0, 1 | 0 | Trace guest clock reads by id. |
| `GOW3_FILE_TRACE` | substring | empty | Print opens whose guest path contains this substring. |
| `GOW3_IME_TEXT` | text | empty | Return this text immediately for the game's text-input dialog. Diagnostic. |
| `GOW3_LANGUAGE` | integer | 1 | System language id reported to the guest. The app language is separate. |
| `GOW3_LOADEXEC_FILE` | path | empty | Write a handoff request when the game asks to switch executable. Without it the runtime stops with a clear message. |
| `GOW3_MODS_DIR` | path | empty | Root of a mod overlay directory. |
| `GOW3_MOD_TRACE` | 0, 1 | 0 | Trace files served from `GOW3_MODS_DIR`. |
| `GOW3_NEO_MODE` | 0, 1 | 0 | Report a PS4 Pro instead of the base PS4. |
| `GOW3_RESTART_COMMAND` | command | empty | Command used when the guest requests a runtime restart. |
| `GOW3_TIME_SCALE` | float above 1.0 | 1.0 | Scale guest clock time. Diagnostic; values at or below 1.0 reset to 1.0. |
| `GOW3_USER_NAME` | text | `Hunter` | Player name reported by the system service. |
| `GOW3_TRACE_SEMA` | 0, 1 | 0 | Print blocking semaphore waits for deadlock diagnosis. |
| `GOW3_TRACE_MAPS` | 0, 1 | 0 | Print guest unmaps and direct-memory releases. |
| `GOW3_FAULT_STATS` | 0, 1 | 0 | Collect guest page-protection fault statistics. |
| `GOW3_TOGGLE_FILE` | path | empty | Watch this file for runtime toggle changes. Development only. |

## Diagnostics, captures and dumps

These switches print or write extra information. Most allocate memory or add work to hot paths; use them for a single diagnostic run, not for normal play.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_BONE_TRACE` | 0, 1, 2 | 0 | Trace skinning/bone data. 2 prints more detail. |
| `GOW3_BUFFER_STATS` | 0, 1 | 0 | Print buffer-cache statistics. |
| `GOW3_CAPTURE_ALL_BUFFERS` | 0, 1 | 0 | Capture every buffer in frame capture mode. |
| `GOW3_CAPTURE_DIR` | path | `<user>/captures` | Directory for frame captures. |
| `GOW3_CAPTURE_PASSES` | count | 0 | Limit captured passes. 0 uses the runtime trigger. |
| `GOW3_CAPTURE_TRIGGER` | path | empty | Create this file to start a frame capture. |
| `GOW3_CLOTH_CHECK` | 0, 1 | 0 | Check two known cloth shaders' buffer bounds. |
| `GOW3_CLOTH_PEEK` | 0, 1 | 0 | Peek at cloth buffer contents. Also enabled by `GOW3_CLOTH_TRACE=1`. |
| `GOW3_CLOTH_TRACE` | 0, 1 | 0 | Trace the cloth solver. |
| `GOW3_DCB_COPY_ON_SIGNAL` | 0, 1 | 1 | Copy a command buffer when it is signalled. 0 reads guest memory throughout. |
| `GOW3_DCB_SNAPSHOT` | 0, 1 | 0 | Keep a copy of each top-level command buffer for invalid-packet diagnosis. |
| `GOW3_DCB_STATS` | 0, 1 | 0 | Print command-buffer statistics. |
| `GOW3_DEPTH_PROBE_FILE` | path | empty | Write depth-comparison probes for shader pairs to this file. |
| `GOW3_DUMP_CS_CONST` | hex hash | 0 | Dump the constant buffers of this compute shader, up to 2000 lines. |
| `GOW3_DUMP_DIR` | path | `out/dump` | Directory for raw image/buffer dumps. |
| `GOW3_DUMP_SHADERS` | 0, 1 | 0 | Dump translated shaders. |
| `GOW3_GPU_LOG` | `trace`, `debug`, `info`, `warning`, `error`, `critical` | `warning` | Renderer log threshold. |
| `GOW3_GPU_CACHE_DIR` | path | app cache directory | Move the shader and pipeline caches to another directory. |
| `GOW3_MESH_DUMP` | hex address | 0 | Dump the draw whose index buffer starts at this address. |
| `GOW3_MESH_DUMP_ALL` | 0, 1 | 0 | Dump every draw of the `GOW3_MESH_DUMP` mesh for 2 seconds every 15 seconds. |
| `GOW3_PROFILE` | 0, 1 | 0 | Enable the frame profiler. `TLOU_DRIVER_WAIT_PROFILE=1` also enables it. |
| `GOW3_PROFILE_STALLS` | 0, 1 | 0 | Profile only operations that stall. |
| `GOW3_RECORDER_TRACE` | 0, 1 | 0 | Trace direct command recording. |
| `GOW3_RETEXTURE_FILE` | path | empty | Create this file to re-read every CPU-sourced texture. Diagnostic. |
| `GOW3_RING_STATS` | 0, 1 | 0 | Print constant-ring statistics. |
| `GOW3_SKIP_FILE` | path | empty | Skip the shaders listed in this file. Diagnostic. |
| `GOW3_STREAM_STATS` | 0, 1 | 0 | Print stream-buffer statistics. |
| `GOW3_TRACE_BIND_RANGE` | hex,hex | empty | Trace binds overlapping this guest range. |
| `GOW3_TRACE_DISPATCH` | hash,... | empty | Trace these compute shader hashes. |
| `GOW3_TRACE_FIND_IMAGE` | hex,hex | empty | Trace image lookups within this range. |
| `GOW3_TRACE_IMAGE` | hex address | 0 | Trace layout transitions of this image. |
| `GOW3_TRACE_NULL_WRITES` | 0, 1 | 0 | Trace writes to null/invalid guest ranges. |
| `GOW3_TRACE_PS` | hash,... | empty | Trace these pixel shader hashes. |
| `GOW3_TRACE_SUBRESOURCES` | 0, 1 | 0 | Trace missing subresource chains. |
| `GOW3_TRACE_WATCH_NODE` | n,offset | empty | Watch a barrier-tracker node for a specific word write. |
| `GOW3_TRACE_WRITERS` | hex,hex | empty | Trace writers within this guest range. |
| `GOW3_WARN_META_TEXTURE` | 0, 1 | 0 | Warn when a shader reads an image's metadata. |
| `GOW3_WATCH_RANGE` | hex:size,... | empty | Watch guest ranges for reads and writes. |
| `GOW3_WRITE_LOG` | 0, 1, 2 | 0 | Log GPU write tracking. Higher values are more verbose. |
| `GOW3_UPLOAD_BACKING` | 0, 1 | 1 | Upload through the guest backing store. 0 uses the old guest-view path. |
| `GOW3_UPLOAD_CHECK` | 0, 1 | 0 | Check uploads against the guest backing store. |
| `GOW3_RING_BATCH_FLUSH` | 0, 1 | 1 | Flush the constant ring in batches. 0 flushes per buffer. |
| `GOW3_RING_CLAMP_CAP` | 0, 1 | 1 | Clamp the reported ring size to the available range. |
| `GOW3_DIRTY_PACKET_DIRECT` | 0, 1 | 1 | Encode dirty register packets directly. 0 restores the legacy encoder. |
| `GOW3_SCALAR_COPY64_CPU` | 0, 1 | 0 | Handle 64-bit scalar copies on the CPU. 0 keeps them on the GPU. |
| `GOW3_SCALAR_COPY_CHECK` | 0, 1 | 0 | Check scalar-copy results against the GPU path. |
| `GOW3_SCALAR_COPY_GPU` | 0, 1 | auto | Force scalar copies on the GPU (`1`) or CPU (`0`); unset chooses per operation. |

## Test hooks

These deliberately inject failures or delays. They are for the test suite and crash-handling work and must not be enabled for normal play.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_TEST_CHOICE` | integer | -1 | Preselect a choice in the game's choice dialog. Test hook. |
| `GOW3_TEST_CP_STALL` | ms:seconds | 0 | Stall the command processor for this many milliseconds every N seconds. |
| `GOW3_TEST_GARBAGE_TSHARP` | delay[,count] | 0 | Corrupt a texture descriptor after a delay. Test hook. |
| `GOW3_TEST_GPU_THROW` | submission number | 0 | Throw from this GPU submission. Test hook. |
| `GOW3_TEST_LATE_IRQ` | ms:seconds | 0 | Delay end-of-pipe interrupts. Test hook. |
| `GOW3_TEST_LATE_TIMESTAMP` | ms:seconds | 0 | Delay a 64-bit end-of-pipe timestamp. Test hook. |
| `GOW3_TEST_MAX_GROUPS_X` | count | 0 | Lower the reported maximum compute workgroup count in X. |
| `GOW3_TEST_OVERTAKE_LOG` | 0, 1 | 0 | Log when the guest overtakes deferred GPU work. |
| `GOW3_TEST_PIPELINE_FAIL` | count | 0 | Refuse this graphics pipeline. Test hook. |
| `GOW3_TEST_PIPE_DELAY_NS` | nanoseconds | 0 | Delay the draw pipe. Test hook. |
| `GOW3_TEST_READBACK_HOLD` | ms:seconds | 0 | Hold readbacks for this long every N seconds. Test hook. |
| `GOW3_TEST_READBACK_LAG` | milliseconds | 0 | Land readbacks this many milliseconds after they are queued. Test hook. |
| `GOW3_TEST_VRAM_HOG_MB` | MiB | 0 | Allocate this much VRAM to simulate a smaller card. Test hook. |
| `GOW3_UFFD` | 0, 1 | 0 | Use userfaultfd for page tracking. Experimental. |

## TLOU runtime switches

The runtime and launcher also use `TLOU_`-prefixed switches. The launcher sets the shipping values; the others are diagnostics or A/B candidates. The AOT compiler's `TLOU_AOT_*` switches are documented in [AOT](AOT.md).

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `TLOU_A6XX_EOP_COMPACT` | 0, 1 | 1 on Adreno 6xx | Use compact end-of-pipe readbacks on Adreno 6xx. Set by the device policy. |
| `TLOU_A6XX_GC_WALL_AGE` | 0, 1 | 1 on 8 GB Adreno 6xx | Use wall-clock age for texture-cache collection on Adreno 6xx. |
| `TLOU_ADRENOTOOLS_HOOK_DIR` | path | app native library directory | Directory containing the libadrenotools hook libraries. Set by the launcher for an imported Qualcomm driver. |
| `TLOU_AOT_CORTEX_RENDER` | 0, 1 | 1 on Adreno 6xx/7xx | Let the AOT critical threads share the fast cores on Cortex devices. Requires `BB_AOT`. |
| `TLOU_AOT_GENERIC_SWITCHES` | 0, 1 | 1 | Run the generic rel32 switch recovery pass. Documented in [AOT](AOT.md). |
| `TLOU_AOT_SPLIT_PRIME` | 0, 1 | 1 on Oryon | Place AOT critical threads on the two prime cores. Requires `BB_AOT`. |
| `TLOU_AUTO_SMALL_CS_READBACK` | 0, 1, 2 | 2 | Automatic small compute readback policy. The launcher sets 2 (full geometry coverage with exact EOP results). |
| `TLOU_BACKING_TWO_SPAN` | 0, 1 | 1 | Allow a guest allocation to span two backing spans. 0 disables the optimization. |
| `TLOU_BASE_CPU_SET` | cpu list | set by runtime | The launch affinity mask saved before any critical-thread placement. |
| `TLOU_COMPUTE_WAIT_DEFER` | 0, 1 | 1 on Android | Defer targeted compute waits. 0 restores the immediate path. |
| `TLOU_CPU_PHASE_SAMPLES` | 0, 1 | 0 | Sample CPU phases and print the summary. |
| `TLOU_DESCRIPTOR_BULK` | 0, 1 | 0 | Write descriptor sets in bulk. The launcher keeps it off. |
| `TLOU_DRAW_COUNTER_TRIM` | 0, 1 | 1 | Skip per-packet CPU-counter reads. The launcher enables it. |
| `TLOU_DRIVER_WAIT_PROFILE` | 0, 1 | 1 | Profile driver waits at a light level. The launcher enables it. |
| `TLOU_EXPECT_HOST_SCENE` | WxH | native | Expected host scene size for the scaled resolutions. |
| `TLOU_EXPECT_SCENE_SIZE` | WxH | 1920x1080 | Expected guest scene size. The launcher sets 1280x720/960x540/640x360 for scaled presets. |
| `TLOU_EXTERNAL_QUALCOMM_DRIVER` | 0, 1 | auto | Treat the imported driver as a Qualcomm driver and load it through the vendor namespace. Set by the launcher. |
| `TLOU_FAST_CPU_SET` | cpu list | set by runtime | The fast-core mask chosen by the runtime's CPU policy. |
| `TLOU_FAST_RENDER_CORES` | 0, 1 | 0 | Restrict critical render threads to the fast cores. The launcher disables it. |
| `TLOU_FRAME_SUMMARY` | 0, 1 | 1 | Print the windowed flip summary and frame-pacing percentiles. The bench kit parses these. |
| `TLOU_HOIST_SHARP_FLAT` | 0, 1 | 1 | Hoist flat user data out of the sharp stage. 0 disables it. |
| `TLOU_INLINE_SINGLE_COPY` | 0, 1 | 1 | Inline single-copy uploads. The launcher enables it. |
| `TLOU_MAIN_CPU_CLOCK` | clock id | set by runtime | The main thread's CPU clock id, published for the frame summary. |
| `TLOU_MAPPED_FAULT_READBACKS` | 0, 1 | 1 | Use mapped fault readbacks. The launcher enables it. |
| `TLOU_MAPPED_READBACKS` | 0, 1 | 1 | Use mapped readbacks. The launcher enables it. |
| `TLOU_MEMORY_WALK_ONCE` | 0, 1 | 1 | Walk the guest memory map once at startup instead of repeatedly. The launcher sets it; the Android startup path currently does not call the configuration function. |
| `TLOU_MOVIE_111_LAYOUT` | 0, 1 | 0 | Legacy alias for `TLOU_MOVIE_NV12_LAYOUT`. |
| `TLOU_MOVIE_NV12_LAYOUT` | 0, 1 | 1 for scaled movies | Remap 64-row-aligned NV12 movie planes. The launcher enables it for scaled resolutions. |
| `TLOU_NATIVE_PID_FILE` | path | unset | Path where the native runtime publishes its PID. The launcher sets it for the HUD and process sampler. |
| `TLOU_NO_BACKGROUND_WARMUP` | 0, 1 | 1 on A750/A840 V39 | Compile pipelines on demand instead of background warm-up on those driver combinations. |
| `TLOU_NO_SAMPLER_PUSH` | 0, 1 | 1 on A840 V39 | Use pooled descriptor sets for sampler pipelines on that driver combination. |
| `TLOU_ORDERED_EOS` | 0, 1 | 1 on Android | Keep ordered publication of guest-visible writes. 0 relaxes it. |
| `TLOU_PHYSICS_COVERAGE` | 0, 1 | 0 | Trace physics readback coverage. Diagnostic. |
| `TLOU_PHYSICS_SHAPE_READBACK` | 0, 1 | 1 | Use the selective physics shape readback. 0 disables it. |
| `TLOU_PREP_HIT_STATS` | 0, 1 | 0 | Print draw-preparation hit statistics. |
| `TLOU_PREP_NORMAL_PRIORITY` | 0, 1 | 0 | Run preparation helpers at normal priority on the full CPU mask. |
| `TLOU_RING_BINDING_CURSOR` | 0, 1 | 1 | Use the constant-ring binding cursor. The launcher enables it. |
| `TLOU_SAFE_COMPUTE_IB` | 0, 1 | 1 on Android | Use the safe nested-compute command-buffer path. |
| `TLOU_SCALAR_INLINE_UPDATE` | 0, 1 | 1 | Inline small scalar buffer updates. |
| `TLOU_SHADER_SCAN_PROFILE` | 0, 1 | 0 | Profile the shader scanner. The launcher removes it in normal play. |
| `TLOU_SHADER_SCAN_SCALAR` | 0, 1 | 0 | Force the scalar shader scanner instead of NEON. |
| `TLOU_SPLIT_CS64` | 0, 1 | 1 | Split 64-thread compute groups. The launcher enables it. |
| `TLOU_SRT_COMPLETED_PREFETCH` | 0, 1 | 0 | Prefetch completed SRT pages. A/B candidate; the launcher keeps it off. |
| `TLOU_SRT_DEP_BATCH` | 0, 1 | 0 | Batch dependent SRT reads. A/B candidate; the launcher keeps it off. |
| `TLOU_SRT_HOT_READBACKS` | 0, 1 | 1 | Keep recently read SRT pages hot. The launcher enables it. |
| `TLOU_SRT_PAGE_AHEAD` | 0, 1 | 0 | Read SRT pages ahead. Diagnostic candidate. |
| `TLOU_STACK_MAPPED_READBACK` | 0, 1 | 1 | Use the stack-mapped small readback path. The launcher enables it. |
| `TLOU_UNIFIED_GUEST_UI` | 0, 1 | 1 for scaled presets | Scale the game's scene and UI as one domain. The launcher sets it for 720p/540p/360p. |
| `TLOU_WARMUP_LIMITED` | 0, 1 | 1 on Adreno 6xx/7xx | Limit pipeline warm-up concurrency on those GPUs. |
