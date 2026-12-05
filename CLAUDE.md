# Claude-specific notes

@AGENTS.md

- Internal docs live in `docs/internal/` (git-ignored). The task list is `TASKS.md`: read it
  before starting work and keep it current when behaviour changes.
- Work happens in small, numbered steps planned in `TASKS.md`, one step at a time.
- The repo is private and Actions are disabled; nothing is pushed without asking, and CI
  changes are asked for separately.
- Machine-specific settings (device serial, adb path, WSL paths) go in `CLAUDE.local.md`
  (git-ignored; created with the build-tooling step).
