# Icons in HFW

HFW can change the icon of any app, and it has an icon of its own that you can restyle. This guide explains both, and which image sizes work best.

## Changing another app's icon

Open an app in HFW and tap its icon. On Android 14 and newer, HFW shows one **Change icon** screen with three rows, always the same. On Android 8 to 13 the screen offers a gallery picker and a reset instead: pick one image, and the launcher must be in HFW's module scope. The background and themed rows below apply to Android 14 and newer only.

| Row | What to pick | Best size |
|---|---|---|
| **Icon** | The picture or logo that becomes the icon. | Square PNG or WebP, 432 x 432 px |
| **Background** | A solid color, an image, or leave it as the app's own. | 432 x 432 px image, or just pick a color |
| **Themed icon** (optional) | A one-color silhouette for themed icons. | 432 x 432 px PNG or WebP, transparent background |

Nothing switches by itself. You choose files and a background, and HFW prepares the pixels: it crops to a square, resizes, builds the themed silhouette when you skip that row, and picks the encoding that fits what you chose. The preview shows the normal and the themed look before you apply.

- **A picture that fills its frame** (a photo, or any image with no transparent areas) becomes the whole icon.
- **Shrink to fit** (a switch in the Icon row) shrinks the picture to about 70% and shows the background around it. Turn it on when you want a background to be visible behind a picture.
- **An image with a transparent background** works as a layer on top of the background you chose.
- **Leave a row as the app's own** to keep what the app made. You can change only the background, for example.

Good sizes:
- Use square images. Other shapes are cropped to a square from the middle.
- Keep the subject inside the middle 288 x 288 px of a 432 x 432 px layer. A launcher's shape only shows the middle two thirds, so anything outside is cut off.
- A plain picture can be larger, ideally 1024 x 1024 px. Very large or very detailed images are shrunk automatically.

### Icons from an icon pack

Tap the **Icon** row and choose **Choose from an icon pack**. HFW lists the packs installed on your device (ADW, Nova, Apex, Go and Lawnchair style packs), suggests the icon the pack made for this app first, and shows the rest in a searchable grid. For a calendar app, the suggestion is the icon for today's date.

- If the pack's icon is an **adaptive icon**, its foreground, background and themed layer fill the three rows. If it is a plain picture, only the Icon row is filled.
- Every row stays editable afterwards, so you can keep the pack's icon and change only the background.
- HFW only reads the pack's pictures and its icon list. It never runs the pack's code.
- A pack with no readable icon list (no `appfilter.xml`) shows a short note instead of icons.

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
- Standalone XML or vector files and APKs. HFW reads PNG and WebP images and installed icon packs.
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

**I picked a picture and the background does not show.** The picture fills the whole icon. Turn on **Shrink to fit** to see the background around it.

**How do I go back?** Open the app in HFW, tap its icon and choose **Restore original icon**.

## Default and fallback icon packs

Open the **Personalize** tab, then **Icon packs**, and choose the default pack and the fallback packs there. Go back to **Personalize** and open **Apply pack icons**.

- **Default icon pack:** every app this pack has an icon for gets it.
- **Fallback packs:** up to five more packs, asked in order for apps the default pack does not cover.
- **Apply pack icons:** shows how many apps each pack covers, then applies them in small batches with a progress bar.
- **Per-app panel:** tap an app in the list to open its Change icon panel and pick its icon yourself before the pack runs. That app is then left alone.
- **Per-app switches:** the apply sheet lists every app with its pack, or why it has none. Switch an app off to keep its icon; it stays off on later applies.
- **Remove pack icons:** takes back only the icons a pack gave. Icons you chose yourself are never touched, in either direction.
- **Can't find your pack?** In any pack list, choose "Add it manually" and pick the app. HFW checks that it has a readable icon list.

Theme, scope, diagnostics, backup and remove live behind the gear button at the top right of every tab.

A flat pack icon becomes an adaptive icon either way: a glyph on transparent room is put on the pack's usual background colour, and its own shape is the themed layer. A pack icon that is a filled tile (a rounded square or circle with a glyph) is applied as a real adaptive icon: the tile fills the icon and its colour fills the rest, so the launcher does not shrink it onto a white plate.

Opening **Change icon** on an app that already has a custom icon shows that icon in the rows, so you can change just one row (for example the background colour).
