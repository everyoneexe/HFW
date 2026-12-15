<div align="center">
  <h1>HFW</h1>
  <p>An LSPosed/Vector module to rename apps, change icons, and hide apps across user profiles.</p>
  <p>
    <a href="https://github.com/everyoneexe/HFW/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/everyoneexe/HFW/build.yml?branch=main&label=Build&logo=github" alt="Build"></a>
    <a href="https://github.com/everyoneexe/HFW/releases/latest"><img src="https://img.shields.io/github/v/release/everyoneexe/HFW?label=Release" alt="Release"></a>
    <a href="https://github.com/everyoneexe/HFW/releases"><img src="https://img.shields.io/github/downloads/everyoneexe/HFW/total?label=Downloads" alt="Downloads"></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/everyoneexe/HFW?label=License" alt="License"></a>
  </p>
</div>

---

## Screenshots

<div align="center">
  <img src="docs/screenshots/home.png" alt="Home" width="205" />
  <img src="docs/screenshots/apps.png" alt="Apps" width="205" />
  <img src="docs/screenshots/detail.png" alt="App Detail" width="205" />
  <img src="docs/screenshots/settings.png" alt="Settings" width="205" />
</div>

## Features

HFW hooks `system_server` and, for legacy icons, explicitly scoped launcher processes rather than modifying target APKs, so app data, signatures, and updates stay intact.

| Feature | Android | Scope |
|---|---|---|
| Rename apps | 8+ (8-10 untested) | Global and per-profile |
| Hide apps and Xposed modules | 11+ | Per-profile (8 configurable scopes) |
| Change app icons | 8+ | 8-13: scoped launcher hooks; 14+: global and per-profile overlays (SELinux module required) |
| Backup and restore | 8+ | Full `.zip` export and import of rules, labels, and icons |

- Supports Main, Work, Clone, and Private Space profiles.
- Detects Xposed modules automatically (classic and modern APIs), with per-app and bulk controls.
- Network access is off by default (System screen, "Network access"). While it is off the app makes no request at all. When it is on, the app can reach only GitHub (update check and download) and Google Play (app categories); every other host is blocked by the network security config. Nothing about rules, names or icons is ever sent.
- The optional update check asks the GitHub releases API once a day (or on "Check now"). Tapping an available update downloads the release APK from this repository, verifies its size and, when GitHub lists one for the file, its SHA-256 and hands it to the system installer. Google Play categories send the package names of installed apps to play.google.com when category hiding is on.

> **Not an HMA-OSS / Hide My Applist alternative:** HFW hides apps from user-facing system surfaces (launcher, shortcuts, widgets, share sheet, "Open with", notifications). It does **not** hide installed packages from other apps, banking/Play Integrity checks, or root/applist detectors.

### Where Apps Can Be Hidden (Hide Scopes)

Each app can use the global defaults from Settings or its own custom hide mask:

- [x] **Launcher & App Drawer** — removes the app from launchers and `LauncherApps` queries.
- [x] **Suggestions** — hides the app from launcher/system app suggestions.
- [x] **Search** — hides the app from the system settings search and the launcher search apps (Settings Intelligence, Nothing, Samsung Finder, Xiaomi, OPPO/realme/OnePlus, Google). The Settings app's own app lists and the app info page are not affected. Other ROMs: put the search app's package name, one per line, into `/data/system/hfw/search_callers.txt`; unmatched system callers of the app list are named once in the HFW log.
- [x] **Shortcuts** — hides pinned and dynamic app shortcuts.
- [x] **Shortcut Configs** — hides shortcut-creation screens from the widget and shortcut pickers.
- [x] **Intent Chooser** — hides the app from "Open with" disambiguation dialogs.
- [x] **Share Targets** — hides the app from the system share sheet.
- [x] **Widgets** — hides the app's widgets from the widget picker.
- [x] **Notifications** — suppresses the app's notifications (and foreground-service listener visibility).
- [ ] **More places?** — not sure what else needs to be hidden yet; open an issue if something is missing.

### Customizing Names and Icons

Names and icons work like hiding: set them globally or per profile, and reset them at any time.

- [x] **Rename** — give any app a new name; the original name is always shown inside HFW.
- [x] **Icons** — HFW resizes, crops and encodes the images for you. System apps are supported too. On Android 14+, install the bundled SELinux module; the icon screen has three rows (the icon, a background and an optional themed layer), and layered adaptive icons keep their adaptive foreground, background and themed layers. On Android 8-13, add your launcher to HFW's module scope and restart it; there you pick one image from the gallery (or reset it), and adaptive icons use that image as a flat icon unless they already carry layers.
- [x] **Profiles** — change one profile only, or apply the name and icon to all profiles at once.
- [x] **HFW's own icon** — build the icon from 25 soft background colors and a text style (opal gradient, black or white); every background takes every text style. The choice switches the launcher entry, so it works on every Android version without a module or SELinux.

For image sizes, layers, themed icons, apps that switch their own icon and HFW's 75 own icons, read the **[icon guide](docs/ICONS.md)**. The question mark on the icon screen opens a short version of it.

## Requirements

- Root with **LSPosed** or **Vector** (libxposed API 101 or newer).
- For custom icons on Android 8-13: the launcher must be selected in HFW's module scope. Target apps do not need to be scoped.
- For custom icons on Android 14+: the bundled SELinux module (`hfw_sepolicy.zip`), exportable directly from the app.
- Vector's modern `scope.list` is not API-qualified, so its recommended legacy launchers and Settings can also appear in the manager on Android 14+. They are unused there: process hooks are installed only on Android 8-13. The legacy manifest scope remains API-qualified through `values-v34`.

## Installation

1. Install the HFW APK.
2. Enable **HFW** in LSPosed/Vector with scope set to **System Framework**, then reboot (or hot-reload on API 102).
3. *(Optional, for icon changes on Android 8-13)* Add your launcher to HFW's module scope and restart the launcher. Do not scope the apps whose icons you want to change. Launcher-process hooks are not hot-reloaded; restart the launcher after an HFW update.
4. *(Optional, for icon changes on Android 14+)* Open HFW, save the SELinux module zip, install it in your root manager (KernelSU / Magisk / APatch), and reboot.

## Notes

- System apps are hidden from the list by default and can be toggled in the sort menu.
- If you hide HFW itself from the launcher, open it again via **LSPosed/Vector → Modules → HFW**.
- Clearing HFW's app data removes the local icon previews (active overlays keep working until reset), so export a `.zip` backup first.

## Recovery (Boot Loop)

| Root Manager | Action |
|---|---|
| KernelSU | Press Volume Down 3+ times during boot to disable modules |
| Magisk | Boot into Safe Mode, or create `/data/adb/modules/<id>/disable` |
| APatch | Trigger Safe Mode via the power key during boot |

If needed, remove `/data/system/hfw/` to clear hook state.

## Removing HFW

Do not just uninstall: on Android 14+, custom icons are system overlays and stay on the phone until they are unregistered.

1. Optional: **Settings → Back up**, to keep your rules.
2. **Settings → Remove module**. Icons, names and hidden apps go back to normal and the module's data in `/data/system/hfw/` is deleted. The module stays loaded but inert until the next boot.
3. Remove the SELinux rule module in your root manager, if you installed it.
4. Disable HFW in LSPosed/Vector, or uninstall the app.
5. Reboot.

## Build from Source

Requires **JDK 21** and **Android SDK (Platform 37)**.

```bash
./gradlew :app:verifyApi101Core :app:testDebugUnitTest
./gradlew assembleDebug assembleRelease
```

If you edit `sepolicy-module/`, rebuild `app/src/main/assets/hfw_sepolicy.zip` with `scripts/pack-sepolicy.sh`.

The launcher icon catalog is generated: edit `BACKGROUNDS` in `scripts/gen_icons.py` and run `python3 scripts/gen_icons.py` to rewrite the manifest aliases, adaptive icons and `AppIcons.kt`. Ids and alias names must never change once released; colors may.

## Credits

- App icon letterforms are derived from the H, F, and W glyphs of [Madimi One](https://fonts.google.com/specimen/Madimi+One) by Taurai Valerie Mtake and Mirko Velimirovic (The Madimi One Project Authors), licensed under SIL OFL-1.1. The glyphs were converted to vector paths and adapted for the app icon.
- The launcher icon picker follows the approach of [Morphe Manager](https://github.com/MorpheApp/morphe-manager) (GPL-3.0): one adaptive icon and one `activity-alias` per icon, switched by enabling one alias and disabling the rest. HFW's icons and artwork are its own; Morphe's branding is not used.

## Translations

Community translations are hosted on [Crowdin](https://crowdin.com/project/everyoneexe-HFW).

## Disclaimer

Provided for personal device customization and educational purposes; use at your own risk.

## License

Licensed under the [GNU General Public License v3.0](LICENSE).
