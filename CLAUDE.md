# CLAUDE.md

## Performance

This is an Xposed module that hooks `system_server`. Every code path runs inside a critical system process.

- **Never** add blocking I/O, network calls, or heavy allocations on hook callbacks.
- **Never** hold locks longer than absolutely necessary.
- Keep hook methods as thin as possible: do the minimum work and return.
- Hooks must fail safe and fall back to the original behavior. An uncaught exception can crash the whole OS.
- Restore the calling identity in a `finally` block after `Binder.clearCallingIdentity`.
- Prefer immutable data structures and atomic operations over synchronization.
- Measure before optimising. Don't trade readability for speculative gains.
- Changes must not regress launcher responsiveness or system_server memory usage.

## Shared state

- Publish immutable snapshots through a single `@Volatile` reference. No partial or multi-field updates.
- A single IPC request must not exceed `Limits.MAX_PAYLOAD_CHARS`. Large transfers use bounded chunks and atomic assembly.
- Files under `/data/system` are written through `DurableFiles` (fsync + atomic rename).
- Protected and risky package classification comes from `state/Limits.kt` (`Pkg`). Do not duplicate it in UI code.
- Rules are keyed by package name only. Changing HFW's own name, icon or visibility must never touch its data.

## Layout

- `app/src/main`: UI, state and the shared module core. Hook-facing code must compile against libxposed API 101 only.
- `app/src/api101`, `app/src/api102`: the API-specific module entry points. 102 adds hot reload.
- `:app:verifyApi101Core` compiles `core/`, `state/`, `Identity.kt`, `DurableFiles.kt` and `src/api101` against API 101 only. It does not cover `ui/` or the rest of `main`, so do not import API 102 classes from any `main` source outside the API-gated entry points.
- `sepolicy-module/` is bundled as `app/src/main/assets/hfw_sepolicy.zip`.

## Conventions

- Kotlin, Jetpack Compose, Material 3.
- Everything in the repository is in English: code, comments, commit messages and documentation. No emojis.
- User-facing text goes in `res/values/strings.xml`. The launcher icon names (backgrounds and mark labels) are the generated exception in `res/values/icon_names.xml` (owned by `scripts/gen_icons.py`); Crowdin reads both files and translations are managed there.
- `res/values/private_strings.xml` is intentionally outside `strings.xml`. Leave its strings where they are.
- Run `./scripts/pack-sepolicy.sh` after editing `sepolicy-module/`. CI enforces zip freshness.
- Run `python3 scripts/gen_icons.py` after editing `BACKGROUNDS` in that script.
- When preparing a release, bump `versionName`, add its `## [x.y.z]` section to `CHANGELOG.md` and its notes to `ui/WhatsNew.kt` (keyed by the same version). `WhatsNewTest` fails if either is missing.

## Checks before a PR

```bash
./gradlew :app:verifyApi101Core :app:testDebugUnitTest
./gradlew assembleDebug
```
