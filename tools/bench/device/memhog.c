// memhog: holds N MiB of touched, locked anonymous memory until killed. Used by bench.py to bring
// MemAvailable down to an 8 GB-device level (approximation: zram size and kernel thresholds differ).
// Build (inside `nix develop` in the repo root): see tools/bench/bench.py build-memhog.
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>

int main(int argc, char** argv) {
    if (argc != 2) {
        fprintf(stderr, "usage: memhog <MiB>\n");
        return 2;
    }
    const size_t want = strtoull(argv[1], NULL, 10);
    const size_t chunk = 64ull << 20;
    size_t held = 0, locked = 0;
    while (held < want) {
        const size_t size = (want - held) * (1ull << 20) < chunk ? (want - held) << 20 : chunk;
        void* p = mmap(NULL, size, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
        if (p == MAP_FAILED) {
            break;
        }
        memset(p, 0xA5, size); // touch every page so it is really resident
        if (mlock(p, size) == 0) {
            locked += size >> 20;
        }
        held += size >> 20;
    }
    printf("held %zu MiB (%zu MiB locked)\n", held, locked);
    fflush(stdout);
    for (;;) {
        pause();
    }
}
