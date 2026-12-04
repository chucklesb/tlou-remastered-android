// SPDX-License-Identifier: GPL-2.0-or-later
#include "gow3_perf_stats.h"

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdlib>
#include <mutex>
#include <thread>
#include <vector>
#include "common/thread.h"
#include "video_core/renderer_vulkan/vk_instance.h"


namespace Gow3PerfStats {

namespace {

std::mutex mutex;
Sample latest;
std::once_flag started;

// gow3 20 Oct 2026 (idle CPU): once started the thread sampled twice a second for good, the
// overlay hidden or not; its GPU counter query reads the GPU engines of every process (the most
// expensive part). It now samples once a second, and only while Start() was called in the last
// 2 s (each overlay frame showing a CPU, RAM, GPU or VRAM item calls it); otherwise it sleeps
// until the next call. GOW3_PERF_SAMPLER_PAUSE=0: every 500 ms, never paused.
bool PauseWhenHidden() {
    static const bool on = [] {
        const char* env = std::getenv("GOW3_PERF_SAMPLER_PAUSE");
        const bool pause = !(env && env[0] == '0');
        std::printf("Overlay: CPU/RAM/GPU/VRAM sampled %s\n",
                    pause ? "every second while shown (GOW3_PERF_SAMPLER_PAUSE=0: every 500 ms)"
                          : "every 500 ms (GOW3_PERF_SAMPLER_PAUSE=0)");
        return pause;
    }();
    return on;
}
constexpr auto IdleAfter = std::chrono::seconds(2);
std::atomic<int64_t> last_demand_ns{0}; ///< steady_clock time of the last Start()
std::mutex demand_mutex;
std::condition_variable demand_cv;
std::atomic<bool> paused{false}; ///< the thread sleeps on demand_cv (changed under demand_mutex)

int64_t NowNs() {
    return std::chrono::duration_cast<std::chrono::nanoseconds>(
               std::chrono::steady_clock::now().time_since_epoch())
        .count();
}

std::chrono::milliseconds SamplePeriod() {
    return std::chrono::milliseconds(PauseWhenHidden() ? 1000 : 500);
}

/// Sampling thread: sleeps while no overlay item needs the samples. True when it slept (the
/// CPU and GPU use need a new starting sample).
bool WaitWhileHidden() {
    const int64_t idle_ns = std::chrono::nanoseconds(IdleAfter).count();
    if (!PauseWhenHidden() || NowNs() - last_demand_ns.load() < idle_ns) {
        return false;
    }
    std::unique_lock lock{demand_mutex};
    paused = true;
    // Start() stores its time, then reads `paused` (both sequentially consistent): it either
    // sees true here and wakes this thread, or its time is seen by this check.
    if (NowNs() - last_demand_ns.load() < idle_ns) {
        paused = false;
        return false;
    }
    demand_cv.wait(lock, [] { return !paused.load(); });
    return true;
}

void Run(const Vulkan::Instance* instance) {
    while (true) {
        WaitWhileHidden();
        Sample s;
        s.gpu_name = std::string(instance->GetModelName());
        {
            std::scoped_lock lock{mutex};
            latest = std::move(s);
        }
        std::this_thread::sleep_for(SamplePeriod());
    }
}

} // namespace

void Start(const Vulkan::Instance& instance) {
    last_demand_ns.store(NowNs());
    // ponytail: never joined; a thread that ended while the game ran crashed in ntdll
    // (vk_pipeline_serialization.cpp, StopWarmUp). It sleeps between samples, and while the
    // overlay shows no sampled item (gow3 20 Oct 2026, see PauseWhenHidden).
    std::call_once(started, [&] {
        std::thread([&instance] {
            Common::SetCurrentThreadName("gow3:PerfStats");
            Run(&instance);
        }).detach();
    });
    if (paused.load()) {
        {
            std::scoped_lock lock{demand_mutex};
            paused = false;
        }
        demand_cv.notify_one();
    }
}

Sample Latest() {
    std::scoped_lock lock{mutex};
    return latest;
}

} // namespace Gow3PerfStats
