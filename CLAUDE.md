# CLAUDE.md

## Performance

This is an Xposed module that hooks `system_server`. Every code path runs inside a critical system process.

- **Never** add blocking I/O, network calls, or heavy allocations on hook callbacks.
- **Never** hold locks longer than absolutely necessary.
- Keep hook methods as thin as possible — do the minimum work and return.
- Prefer immutable data structures and atomic operations over synchronization.
- Measure before optimising — don't trade readability for speculative gains.
- Changes must not regress launcher responsiveness or system_server memory usage.

## Conventions

- Kotlin, Jetpack Compose, Material 3.
- English-only strings in code; all user-facing text goes in `res/values/strings.xml`.
- Core hooks target libxposed API 101; hot-reload uses API 102.
- Run `./scripts/pack-sepolicy.sh` after editing `sepolicy-module/` — CI enforces zip freshness.
