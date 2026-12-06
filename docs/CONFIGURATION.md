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

## Sparse bind diagnostics

These are off by default. They are for a rooted device when a driver reports GPU faults or a
lost context.

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `GOW3_SPARSE_BIND_LOG` | `0`, `1` | `0` | Write every sparse bind/unbind to `files/tlou/sparse-binds.log`, with the GPU address range of each sparse buffer and each arena merge. |
| `GOW3_SPARSE_VALIDATE` | `0`, `1` | `0` | Check each bind against a shadow map of the current bindings; anomalies go to the game log. |
| `GOW3_SPARSE_BIND_SYNC` | `0`, `1` | `0` | Idle the graphics and sparse queues before each bind batch. This changes timing and can amplify a latent GPU fault; use it for diagnosis only. |

## Profiling

| Setting | Values | Default | Description |
| --- | --- | --- | --- |
| `TLOU_FRAME_SUMMARY` | `0`, `1` | launcher sets `1` | Print the windowed flip summary, frame-pacing percentiles and process/arena memory lines. The bench kit parses these. |
| `GOW3_FRAME_STATS` | `0`, `1` | `0` | Add per-frame stall diagnostics (waits and compile kinds) to the summary. |
