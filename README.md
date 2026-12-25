<div align="center">
  <h1>HFW</h1>
  <p>Rename, restyle and hide any app — without touching its APK.</p>
  <p>An Xposed module for LSPosed / Vector. Hooks <code>system_server</code> to change app names, icons and visibility across all user profiles.</p>
  <p>
    <a href="https://github.com/everyoneexe/HFW/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/everyoneexe/HFW/build.yml?branch=main&label=build&logo=github" alt="Build"></a>
    <a href="https://github.com/everyoneexe/HFW/releases/latest"><img src="https://img.shields.io/github/v/release/everyoneexe/HFW?label=release" alt="Release"></a>
    <a href="https://github.com/everyoneexe/HFW/releases"><img src="https://img.shields.io/github/downloads/everyoneexe/HFW/total?label=downloads" alt="Downloads"></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/everyoneexe/HFW?label=license" alt="License"></a>
  </p>
</div>

---

## Screenshots

<div align="center">
  <img src="docs/screenshots/home.png" alt="Home" width="205" />
  <img src="docs/screenshots/apps.png" alt="Apps" width="205" />
  <img src="docs/screenshots/detail.png" alt="App detail" width="205" />
  <img src="docs/screenshots/settings.png" alt="Personalize" width="205" />
  <br>
  <sub>Home, Apps, App detail and Personalize</sub>
  <br><br>
  <img src="docs/screenshots/setup-welcome.png" alt="Setup wizard: welcome" width="205" />
  <img src="docs/screenshots/setup-look.png" alt="Setup wizard: theme and icon" width="205" />
  <img src="docs/screenshots/setup-status.png" alt="Setup wizard: module status" width="205" />
  <img src="docs/screenshots/setup-hide.png" alt="Setup wizard: what to hide" width="205" />
  <br>
  <sub>The setup wizard on first launch</sub>
</div>

## What it does

HFW sits between the system and the launcher. It never modifies an APK, so app data, signatures and updates stay intact.

| Capability | Android | How it works |
|---|---|---|
| **Rename apps** | 8 + | Hooks `PackageManager` and `LauncherApps` to return custom labels. Global or per-profile. |
| **Change icons** | 8 + | 8 – 13: launcher-process hooks (launcher must be in HFW's scope). 14 +: fabricated resource overlays via `OverlayManagerService` (SELinux module required, per-profile). |
| **Hide apps** | 11 + | Removes apps from up to 9 system surfaces. Per-profile, per-scope. |
| **Icon packs** | 8 + | Bulk apply from Settings. On 14 +: per-app picker with adaptive layers. Supports ADW, Nova, Apex, Go and Lawnchair packs. |
| **Backup & restore** | 8 + | Exports everything (rules, labels, icons) to a single `.zip`. |

Supported profiles: **Main**, **Work**, **Clone** and **Private Space**.

> [!NOTE]
> **HFW is not a detection bypass.** It hides apps from user-facing system surfaces (launcher, share sheet, shortcuts, widgets, notifications). It does **not** hide packages from other apps, banking-app checks, Play Integrity or root detectors.

## Hide scopes

Each app can follow the global defaults or use a custom mask:

| Scope | What it does |
|---|---|
| **Launcher** | Removes the app from launchers and `LauncherApps` queries |
| **Suggestions** | Hides from launcher / system app suggestions |
| **Search** | Hides from Settings search and known search apps. Other ROMs: add the package to `/data/system/hfw/search_callers.txt` |
| **Shortcuts** | Hides pinned and dynamic shortcuts |
| **Shortcut configs** | Hides shortcut-creation screens from the widget / shortcut picker |
| **Intent chooser** | Hides from "Open with" dialogs |
| **Share targets** | Hides from the share sheet |
| **Widgets** | Hides from the widget picker |
| **Notifications** | Suppresses notifications and foreground-service visibility |

## Icons

The icon screen adapts to the Android version:

- **Android 14 +** — Three rows: foreground, background (color or image) and an optional themed-icon silhouette. Adaptive icons keep all three layers. Install the SELinux module first.
- **Android 8 – 13** — Gallery picker and reset. Add the launcher to HFW's module scope and restart it.

On 14 +, the per-app screen has a pack picker with auto-suggestions. On all versions, Settings → Icon packs can bulk-apply to every app at once.

> **Note:** After a bulk apply, it can take about a minute until every icon appears. The launcher restarts once during this time.

HFW's own icon: **25 backgrounds × 3 text styles** = 75 combinations. Works on every Android version, no module needed.

For image sizes, layers and edge cases, see the **[icon guide](docs/ICONS.md)**.

## Privacy & network

- **Network is off by default.** Turn it on in HFW → Settings → "Network access". While off, the app makes zero network requests.
- When on, only **GitHub** (updates) and **Google Play** (app categories) are reachable. All other hosts are blocked.
- Update check: GitHub Releases API, once a day. Downloads are verified by size and SHA-256.
- Category lookups send package names to `play.google.com` when category hiding is on.
- **Nothing about your rules, names or icons is ever sent anywhere.**

## Requirements

| | Requirement |
|---|---|
| **Root** | LSPosed or Vector (libxposed API 101 +) |
| **Icons on 8 – 13** | Launcher selected in HFW's module scope. Target apps do **not** need to be scoped. |
| **Icons on 14 +** | Bundled SELinux module (`hfw_sepolicy.zip`), exportable from the app |

## Installation

1. Install the HFW APK.
2. Enable **HFW** in LSPosed / Vector with scope **System Framework**. Reboot (or hot-reload on API 102).
3. *(Icons on 8 – 13)* Add the launcher to HFW's module scope and restart it. Do **not** scope target apps. Restart the launcher after an HFW update.
4. *(Icons on 14 +)* Open HFW → save the SELinux module zip → install it in KernelSU / Magisk / APatch → reboot.

## Removing HFW

> [!IMPORTANT]
> Do not just uninstall. On Android 14 +, custom icons are system overlays and stay until unregistered.

1. *(Optional)* **Settings → Back up** to keep your rules.
2. **Settings → Remove module.** Everything reverts and module data is deleted. Fully takes effect after reboot.
3. Remove the SELinux module from your root manager, if installed.
4. Disable HFW in LSPosed / Vector, or uninstall the app.
5. Reboot.

## Recovery

| Root manager | How to disable modules |
|---|---|
| **KernelSU** | Press Volume Down 3+ times during boot |
| **Magisk** | Boot into Safe Mode, or create `/data/adb/modules/<id>/disable` |
| **APatch** | Trigger Safe Mode via the power key during boot |

If needed, delete `/data/system/hfw/` to clear hook state.

## Building from source

Requires **JDK 21** and **Android SDK (Platform 37)**.

```bash
# Run tests
./gradlew :app:verifyApi101Core :app:testDebugUnitTest

# Build
./gradlew assembleDebug assembleRelease
```

**SELinux module:** edit `sepolicy-module/`, then run `scripts/pack-sepolicy.sh` to rebuild `app/src/main/assets/hfw_sepolicy.zip`.

**Icon catalog:** edit `BACKGROUNDS` in `scripts/gen_icons.py`, then run `python3 scripts/gen_icons.py`. IDs and alias names are stable; colors can change.

## Translations

Community translations are hosted on [Crowdin](https://crowdin.com/project/everyoneexe-HFW).

## Credits

- App icon letterforms from [Madimi One](https://fonts.google.com/specimen/Madimi+One) (SIL OFL-1.1).
- Icon-picker approach inspired by [Morphe Manager](https://github.com/MorpheApp/morphe-manager) (GPL-3.0). HFW's icons and artwork are original.

## License

[GNU General Public License v3.0](LICENSE)

## Disclaimer

HFW is an independent, community-made project. It is not affiliated with, endorsed by or sponsored by Google, Samsung, the LSPosed project or the makers of any app, launcher or icon pack named or shown here. Android, Google Play and all other names, logos and icons are trademarks of their respective owners and are used only for identification.
