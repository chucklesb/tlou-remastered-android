// SPDX-License-Identifier: GPL-2.0-or-later
// gow3: helper thread sizing. Counts follow the hardware threads this process may run on
// (the affinity mask, so `taskset` can emulate a Steam Deck), and speculative helpers run as
// SCHED_IDLE: they use cores the game leaves idle and never take time from its threads.

#pragma once

#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <thread>
#ifdef __ANDROID__
#include "../../src/android_cpu_policy.h"
#endif
#include <sched.h>
#include <sys/resource.h>
#include <unistd.h>

namespace Gow3Threads {

/// Hardware threads available to the process.
inline unsigned Available() {
    cpu_set_t set;
#ifdef __ANDROID__
    // Helper sizing must use the launch mask, not a critical thread's subset.
    if ((tlou_cpu_policy_enabled() || tlou_aot_cortex_render_enabled()) &&
        tlou_cpu_parse_mask(std::getenv("TLOU_BASE_CPU_SET"), &set))
        return std::max(1, CPU_COUNT(&set));
#endif
    CPU_ZERO(&set);
    if (sched_getaffinity(0, sizeof(set), &set) == 0) {
        return std::max(1, CPU_COUNT(&set));
    }
    return std::max(1u, std::thread::hardware_concurrency());
}

/// The calling thread only runs on otherwise idle cores (falls back to the lowest nice level).
inline void MakeBackground() {
#ifdef __ANDROID__
    tlou_cpu_policy_apply(nullptr,0);
#endif
    sched_param param{};
    if (sched_setscheduler(0, SCHED_IDLE, &param) != 0) {
        setpriority(PRIO_PROCESS, static_cast<id_t>(gettid()), 19);
    }
}

} // namespace Gow3Threads
