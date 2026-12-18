# Changelog

All notable changes to HFW will be documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/).

## [Unreleased]

### Added
- Icon packs, adaptive icon overlays, and Play Store category detection
- Launcher icon catalog with 22 additional backgrounds and icon guide
- Legacy launcher icon hooks for pre-API 34 devices
- Search hide scope: hide apps from system settings search
- Hide apps from settings search under Suggestions scope
- Category-based auto-hide presets
- Play category metadata backend

### Changed
- Icon notifications now sent in larger, faster groups with fixed gap timing
- No longer waits on launcher answers for overlay icon changes
- App resources read through the public API only
- Hiding group moved above Icons and Icon packs in UI
- Updated stable build and Compose dependencies

### Fixed
- Deep code review: 14 findings across core, state, and UI layers
- Core hardening, adaptive icon handling, and accessibility improvements
- Large state synchronization support
- Android lint errors resolved
- English strings polished (grammar, consistency, typography)
- Fixed quotes in `module_open_failed` string

[Unreleased]: https://github.com/everyoneexe/HFW/compare/v0.1.0...HEAD
