# Icons in HFW

HFW can change the icon of any app, and it has an icon of its own that you can restyle. This guide explains both, and which image sizes work best.

## Changing another app's icon

Open an app in HFW and tap its icon. HFW shows one **Change icon** screen. Pick an image, and HFW looks at it and decides what kind it is. You can switch the guess with the **Picture** and **Icon or logo** chips.

### A picture

A picture is a photo or any image that fills its whole frame (no transparent areas).

- **Fill the icon** uses the picture as the entire icon. This is the default.
- **Fit inside** shrinks the picture to about 70% of the icon and puts a background around it. Choosing a background color or image switches to this on its own.
- Only the **Background** can be set. The other layers are not used.

Good size: a square image, at least 512 x 512 px, ideally 1024 x 1024 px. Other shapes are cropped to a square from the middle.

### An icon or logo

An icon or logo has transparent room around the subject. HFW then opens three layers, and each one is optional. Whatever you leave as **App's own** stays as the app made it, so you can change only the foreground, or only the background.

| Layer | What to pick | Best size |
|---|---|---|
| **Foreground** | The subject, on a transparent background. | 432 x 432 px PNG or WebP |
| **Background** | A solid color or a square image. | 432 x 432 px image, or just pick a color |
| **Monochrome** (optional) | A one-color silhouette on a transparent background. Used by themed icons. | 432 x 432 px PNG or WebP |

- **Keep the subject in the middle.** A layer is a 108 dp square, but your launcher's shape only shows the middle two thirds. At 432 x 432 px that means the subject should stay inside the middle 288 x 288 px. Anything outside is cut off.
- **Monochrome is optional.** If you skip it, HFW makes a clean one-color shape from your foreground.
- Very large or very detailed images are shrunk automatically.

### What each app allows

Under each layer, HFW tells you what that app allows:

- Whether the app's icon is layered at all.
- Whether it has a monochrome layer for themed icons, and whether that layer is the very same file as the foreground.
- Whether its background is a system color that cannot be replaced alone.

When something cannot work, HFW says why and asks for a foreground as well. The rules behind this:

- A layer on its own (no foreground) needs something to replace. It does not work for an icon that is not layered, for a background the app takes from the system, or for a monochrome layer the app does not have.
- When one file serves as both foreground and monochrome, the foreground wins and the themed icon uses its shape. For such apps give the foreground a transparent background and keep **App's own** for the background.
- If an app's icon is not made of replaceable layers, HFW uses a flat version of your icon instead. This only happens when you picked a foreground.

### Themed icons

The monochrome layer only shows when your launcher supports themed icons and **Themed icons** is turned on. The preview in HFW shows both the normal and the themed look. Launchers draw themed icons differently, so a thin shape can look smaller than it does in the preview.

### Apps that let you pick their own icon

Some apps (BitChord, for example) ship several icons and switch between them in their own settings. HFW changes the icon the launcher is showing right now. Pick the icon you want inside the app first, then change it in HFW. If you switch the icon in the app afterwards, apply the change again in HFW.

### Not supported yet

- Apps whose icon changes by itself (a calendar that shows the date, a clock).
- XML or vector layers. HFW reads PNG and WebP images, not icon packs or APKs.
- On Android 14 and newer, custom icons need the bundled SELinux module (see the main README).

## HFW's own icon

HFW's own launcher icon is built from two separate choices:

- **Background:** 25 colors, from a light gray (the default) to soft pastels and dusty deeper tones.
- **Text:** the letters in an opal gradient, black or white.

Every background works with every text style, so there are 75 icons. You decide what looks good.

The icon is changed by switching which launcher entry of HFW is on, so it works on every Android version and needs no module. Changing it restarts HFW once. Some launchers keep the old icon for a moment, and a launcher restart fixes that.

## Questions

**The icon did not change.** On Android 14 and newer, install the SELinux module first. Then check that the app is not one that switches its own icon (see above).

**My themed icon looks small or like a plain square.** The launcher draws the monochrome layer. Give it a bold one-color shape that fills the middle area, and it will look larger.

**I picked a picture and the background does not show.** The picture fills the whole icon. Choose **Fit inside** to see the background around it.

**How do I go back?** Open the app in HFW, tap its icon and choose **Restore original icon**.
