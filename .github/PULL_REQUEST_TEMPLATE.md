## What does this PR do?

<!-- Briefly describe the change. -->

## Why?

<!-- What problem does it solve or what feature does it add? -->

## Checklist

- [ ] Core check and unit tests pass (`./gradlew :app:verifyApi101Core :app:testDebugUnitTest`)
- [ ] Builds without errors (`./gradlew assembleDebug`)
- [ ] SELinux zip is up to date (ran `./scripts/pack-sepolicy.sh` if needed)
- [ ] New user-facing strings added to `res/values/strings.xml` (launcher icon names, including mark labels, are generated into `res/values/icon_names.xml` by `scripts/gen_icons.py`)
- [ ] `CHANGELOG.md` updated (and `ui/WhatsNew.kt` if the change is user-visible)
- [ ] No performance regressions in hook code paths
