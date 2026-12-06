# Configuration

Renderer and runtime settings are environment variables read at startup. On a rooted device the
renderer reads `files/tlou/gpu-env.txt` (owner = app uid, mode 600) before the Vulkan driver
loads; put one `KEY=VALUE` per line. See
[DEVELOPMENT.md](DEVELOPMENT.md#renderer-settings-gpu-envtxt) for the device workflow.

## Arena memory

Sparse arenas are the default wherever the Vulkan driver supports sparse residency. Their binds
use 2 MiB blocks, which is what keeps Turnip/Adreno 7xx free of the GPU command-processor faults
that smaller binds raised.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_SPARSE_BLOCK_KB` | power of two, at least 16 | `2048` | Smallest sparse bind, in KiB. Testing override for the bind granule; `16` restores the faulting behaviour on Turnip/Adreno 7xx. Ignored when dense arenas are in use. |
| `GOW3_DENSE_ARENAS` | `0`, `1` | `0` | Force VMA-backed dense arenas even when sparse residency is available. Manual escape hatch, not a tuning knob. |
| `GOW3_DENSE_ARENA_PAGE_MB` | `16`, `32`, `64` | `64` | Page size of dense arenas, in MiB. Ignored when sparse arenas are in use. |
| `GOW3_ARENA_PAGE_MB` | `512`, `1024`, `2048` | driver limit | Cap on the arena page size, in MiB. Smaller pages let a memory-constrained device create the arena buffers. |
