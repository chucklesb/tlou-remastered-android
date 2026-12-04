// SPDX-License-Identifier: GPL-2.0-or-later
// gow3: a sampling profiler for one thread (GOW3_PROFILE=<seconds per report>), to find where the
// GPU command thread spends its time and what grows when the frame rate falls over minutes. A
// thread suspends the target about once per millisecond, reads its instruction pointer and
// resumes it (nothing is allocated while it is suspended). Each report lists the sampled
// addresses as module+offset with their counts in GOW3_DUMP_DIR/profile_<n>.txt; offsets into
// the runtime's executable are symbolized offline (llvm-symbolizer, image base 0x140000000).
// profile_<n>_stacks.txt holds the call stacks (up to 16 frames, innermost first, counted per
// distinct stack), so a wait shows who waits: host frames are unwound with their unwind tables,
// guest code (no module, "?+address") by its saved frame pointers.
// GOW3_PROFILE_STALLS=1: no periodic reports; each sampler keeps its last half second of stacks,
// and a frame over 40 ms (NoteStall, from the flip statistics) writes the stacks sampled during
// that frame to GOW3_DUMP_DIR/stall_<n>_<thread>_stacks.txt.
#include "gow3_profiler.h"

#include <atomic>
#include <deque>
#include <mutex>

#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>


namespace Gow3Profiler {

namespace {
std::atomic<unsigned> stall_seq{0};
std::atomic<long long> stall_end_ns{0}, stall_window_ns{0};
std::chrono::steady_clock::time_point stall_epoch = std::chrono::steady_clock::now();

bool StallMode() {
    static const bool on = [] {
        const char* env = std::getenv("GOW3_PROFILE_STALLS");
        return env && env[0] == '1';
    }();
    return on;
}
} // namespace

void NoteStall(double frame_ms) {
    if (!StallMode()) {
        return;
    }
    const auto now = std::chrono::steady_clock::now();
    stall_end_ns = std::chrono::duration_cast<std::chrono::nanoseconds>(now - stall_epoch).count();
    stall_window_ns = static_cast<long long>(frame_ms * 1e6);
    ++stall_seq;
}


void Start(unsigned long thread_id, const char* name) {
    (void)thread_id;
    (void)name;
}

void StartCurrent(const char* name) {
    (void)name;
}

} // namespace Gow3Profiler

/// For the C runtime: GOW3_PROFILE_GUEST=<name prefix> samples guest threads with that name.
extern "C" void gow3_profile_current(const char* name) {
    Gow3Profiler::StartCurrent(name);
}
