# Changelog

All notable changes to HFW will be documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/).

## [Unreleased]

### Changed
- Refresh also restarts the launcher, and replaces the separate restart button on the home screen
- The launcher restarts once after an icon pack is applied or removed, or several icons are reset, so the icons appear sooner

### Fixed
- Refresh no longer makes launchers add customized apps to the home screen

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

[Unreleased]: https://github.com/everyoneexe/HFW/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/everyoneexe/HFW/compare/v0.1.0...v0.2.0
