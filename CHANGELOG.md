# Changelog

All notable changes to HFW will be documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/).

## [Unreleased]

## [0.2.1] - 2026-12-25

### Changed
- Refresh also restarts the launcher, and replaces the separate restart button on the home screen
- The launcher restarts once after an icon pack is applied or removed, or several icons are reset, so the icons appear sooner
- The app and the README say that a bulk icon change can take about a minute to appear in full
- Backups can be up to 256 MiB instead of 16 MiB
- Unknown apps are scanned for Xposed metadata in the background instead of inside launcher queries
- Overlay results are saved in batches during bulk icon changes

### Fixed
- Refresh no longer makes launchers add customized apps to the home screen
- The automatic restart only restarts the launcher that shows the changed apps
- "Restart launcher automatically" and edits made during a sync are no longer lost
- A restore that is interrupted halfway no longer mixes old and new icons
- Icons of apps with an underscore in their package name no longer clash with those of similarly named apps
- Icons that exist only in a split APK can be changed
- Switching the icon style no longer leaves flat, unmasked icons
- Pending name and icon changes survive a hot reload
- An app that stops being a module after an update appears again
- The status badge no longer uses the CPU while the app is idle
- Selection bar labels are no longer cut off

## [0.2.0] - 2026-12-20

### Added
- First-run setup wizard, which can be run again from Settings
- "What's new" window shown after an update
- Icon packs, adaptive icon overlays, and Play Store category detection
- Launcher icon catalog with 22 additional backgrounds and icon guide
- Legacy launcher icon hooks for pre-API 34 devices
- Search hide scope: hide apps from system settings search
- Category-based auto-hide presets
- Play category metadata backend

### Changed
- Icon notifications now sent in larger, faster groups with fixed gap timing
- No longer waits on launcher answers for overlay icon changes
- App resources read through the public API only
- Hiding group moved above Icons and Icon packs in UI
- Updated stable build and Compose dependencies

### Fixed
- Core hardening, adaptive icon handling, and accessibility improvements
- Large state synchronization support
- English strings polished (grammar, consistency, typography)

[Unreleased]: https://github.com/everyoneexe/HFW/compare/v0.2.1...HEAD
[0.2.1]: https://github.com/everyoneexe/HFW/compare/v0.2.0...v0.2.1
[0.2.0]: https://github.com/everyoneexe/HFW/compare/v0.1.0...v0.2.0
