#!/usr/bin/env python3
"""Generates the launcher icon catalog: one activity-alias, one adaptive icon and one foreground per entry.

Run from the repo root after editing PALETTE:  python3 scripts/gen_icons.py
It rewrites the alias block of AndroidManifest.xml (between the GENERATED markers), values/icon_palette.xml,
mipmap-anydpi-v26/ic_launcher_<id>.xml, drawable/ic_launcher_fg_<id>.xml and data/AppIcons.kt.

Rules (same as Morphe Manager): an id and its alias name never change once released, a colour may.
The launcher can only show icons the manifest declares, so every colour pair is a real activity-alias.
"""
import glob, os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
MANIFEST = os.path.join(ROOT, "app/src/main/AndroidManifest.xml")
KT = os.path.join(ROOT, "app/src/main/java/dev/hfw/data/AppIcons.kt")

# the HFW glyph (Madimi One outlines), 108 x 108 viewport, fill only
GLYPH = "M26.2 64.7Q24 64.7 24 62.71V45.29Q24 44.25 24.51 43.77Q25.01 43.3 26.11 43.3Q28.29 43.3 28.29 45.29V48.27Q28.29 51.96 28.08 52.67Q28.85 51.9 29.75 51.6Q30.64 51.31 32.1 51.31H35.02V45.29Q35.02 44.25 35.52 43.77Q36.03 43.3 37.13 43.3Q39.31 43.3 39.31 45.29V62.71Q39.31 63.72 38.81 64.21Q38.32 64.7 37.22 64.7Q35.02 64.7 35.02 62.71V53.9Q34.84 54.43 33.86 54.77Q32.87 55.12 31.56 55.12Q29.69 55.12 28.99 55.88Q28.29 56.64 28.29 58.66V62.71Q28.29 63.72 27.8 64.21Q27.31 64.7 26.2 64.7ZM48.92 62.71Q48.92 64.7 46.84 64.7Q45.83 64.7 45.23 64.2Q44.64 63.69 44.64 62.71V48.33Q44.64 46.09 45.84 44.86Q47.05 43.62 49.22 43.62H55.62Q56.58 43.62 57.14 44.16Q57.71 44.69 57.71 45.62Q57.71 46.48 57.14 47.02Q56.58 47.55 55.62 47.55H50.86Q50 47.55 49.58 47.72Q49.16 47.88 49.04 48.43Q48.92 48.98 48.92 50.14Q48.92 50.95 48.86 51.89Q48.8 52.82 48.66 53.66Q49.82 52.73 52.05 52.73H54.13Q56.19 52.73 56.19 54.73Q56.19 56.72 54.13 56.72H51.81Q50.11 56.72 49.52 57.26Q48.92 57.8 48.92 59.37ZM76.85 64.7Q75.57 64.7 74.65 63.96Q73.73 63.22 73.31 61.43L72.12 56.55Q71.76 57.89 71.29 59.15Q70.81 60.42 70.36 61.4Q69.62 63.16 68.74 63.93Q67.86 64.7 66.73 64.7Q65.45 64.7 64.57 63.84Q63.69 62.98 63.28 61.43L59.34 46.48Q58.87 44.96 59.51 44.13Q60.15 43.3 61.22 43.3Q62.2 43.3 62.75 43.95Q63.31 44.61 63.69 46.18L67.15 60.3L69.2 53.81Q69.8 51.96 69.96 50.87Q70.12 49.79 70.12 49.19Q70.12 48.24 69.93 47.58Q69.74 46.93 69.59 46.36Q69.23 44.81 69.81 44.22Q70.39 43.62 71.32 43.62Q72.27 43.62 72.88 44.2Q73.49 44.78 73.79 46.18L77.03 60.27Q78.46 56.1 79.07 53.54Q79.68 50.98 79.68 49.64Q79.68 48.27 79.56 47.52Q79.44 46.78 79.31 46.29Q79.18 45.8 79.18 45.29Q79.18 44.55 79.73 43.92Q80.28 43.3 81.56 43.3Q82.54 43.3 83.08 44.01Q83.61 44.72 83.81 45.77Q84 46.81 84 47.79Q84 49.19 83.67 51.01Q83.34 52.82 82.82 54.74Q82.3 56.67 81.68 58.42Q81.05 60.18 80.43 61.46Q79.59 63.22 78.76 63.96Q77.93 64.7 76.85 64.7Z"

# id, English name, background, text colour. The first entry is the default icon (alias .LauncherDefault).
PALETTE = [
    ("default", "Plum", "2B2535", "F4B6C8"),
    # soft
    ("toz_gul", "Dusty rose", "F6E3E8", "C2577A"),
    ("sut_lila", "Milk lilac", "E7DDF7", "6D4BB5"),
    ("nane", "Mint", "DDF2E6", "2F7A57"),
    ("seftali", "Peach", "FCE3D3", "C4572B"),
    ("bulut", "Cloud", "DCEBFA", "2F62A8"),
    ("vanilya", "Vanilla", "FAF2D2", "8A6A12"),
    ("pudra", "Powder", "FBE8EF", "A33E63"),
    ("lavanta", "Lavender", "ECE6FA", "5B4AA0"),
    ("fistik", "Pistachio", "E6F2D3", "4F7A1E"),
    ("kayisi", "Apricot", "FDE9CF", "B3601A"),
    ("buz", "Ice", "D9F0F5", "1F6F86"),
    ("bugday", "Wheat", "F5EBD5", "7A5A24"),
    ("gelincik", "Poppy", "FBDEDA", "B53A2F"),
    ("leylak", "Lilac", "EBDDF2", "8B3FA8"),
    ("deniz_kopugu", "Sea foam", "D5F0E6", "1D7A63"),
    ("limonata", "Lemonade", "F6F3C6", "7D7A12"),
    ("gul_kurusu", "Dried rose", "EBD5D8", "7A3340"),
    ("sis", "Mist", "E4E7EE", "45506B"),
    ("bal", "Honey", "F7E3B5", "8F5B00"),
    ("orkide_sisi", "Orchid mist", "F1DCEB", "9C3F82"),
    ("yosun", "Moss", "DDE8D0", "476B2E"),
    ("sakiz", "Bubblegum", "FAD4E3", "B8326B"),
    ("gokyuzu", "Sky", "D6E6FB", "245DB0"),
    ("kum", "Sand", "EFE6DA", "6B5844"),
    ("mercan_sutu", "Coral milk", "FBD9D0", "C24A32"),
    ("mor_sis", "Violet haze", "DCD6F0", "4A3F8F"),
    ("turkuaz_sutu", "Aqua milk", "D2F0EE", "177A78"),
    ("incir", "Fig", "E8D9E6", "6E3A66"),
    # vivid
    ("yakut", "Ruby", "B3224F", "FFE1EA"),
    ("orkide", "Orchid", "8E3FD1", "F5E6FF"),
    ("zumrut", "Emerald", "0E8F6A", "E3FFF3"),
    ("mercan", "Coral", "E8452F", "FFF0EC"),
    ("gece_mavisi", "Midnight", "1D2B6B", "BFD0FF"),
    ("fusya", "Fuchsia", "D6247F", "FFE0F0"),
    ("safir", "Sapphire", "1F4FD1", "DCE6FF"),
    ("turuncu", "Tangerine", "D95F00", "FFF1E0"),
    ("misket", "Lime", "7DB600", "1F3300"),
    ("turkuaz", "Turquoise", "008C8C", "E0FFFF"),
    ("mor", "Violet", "5B2CCB", "E9E0FF"),
    ("kiraz", "Cherry", "C0143C", "FFE3E9"),
    ("gul_agaci", "Rose", "E0457B", "FFF0F5"),
    ("petrol", "Petrol", "0B5563", "CFF3F8"),
    ("eflatun", "Periwinkle", "9B6BFF", "FFFFFF"),
    ("mango", "Mango", "FFB020", "3A2300"),
    ("yesil", "Green", "22A447", "E6FFEC"),
    ("lacivert", "Navy", "14213D", "F8D7A6"),
    ("neon_pembe", "Hot pink", "E8328C", "FFF0F8"),
    ("cam_gobegi", "Glacier", "00B8C4", "00343A"),
    ("bordo", "Burgundy", "6D1230", "FFC9D6"),
    ("gunbatimi", "Sunset", "FF7A5C", "3B0F00"),
    ("mavi_gol", "Lake", "2E86DE", "F0F8FF"),
    ("fistik_yesili", "Spring", "3DBE7A", "052B14"),
    ("amber", "Amber", "E8A100", "2B1A00"),
    ("visne", "Sour cherry", "7B1E4B", "FFD6EA"),
    ("gece_yesili", "Forest night", "0F3D2E", "A6F0C6"),
]

def rid(i): return "default" if i == "default" else i
def alias(i): return ".LauncherDefault" if i == "default" else ".Launcher_" + i

def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)

def main():
    ids = [p[0] for p in PALETTE]
    assert len(ids) == len(set(ids)), "duplicate id"
    assert all(re.fullmatch(r"[a-z0-9_]+", i) for i in ids)
    # drop everything generated earlier
    for f in glob.glob(RES + "/mipmap-anydpi-v26/ic_launcher*.xml") + glob.glob(RES + "/drawable/ic_launcher_fg_*.xml"):
        os.remove(f)
    colors = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- GENERATED by scripts/gen_icons.py, do not edit -->", "<resources>"]
    kt = []
    for i, name, bg, fg in PALETTE:
        colors.append(f'    <color name="hfw_ic_bg_{rid(i)}">#FF{bg}</color>')
        write(f"{RES}/drawable/ic_launcher_fg_{rid(i)}.xml", f'''<?xml version="1.0" encoding="utf-8"?>
<!-- GENERATED by scripts/gen_icons.py, do not edit -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:pathData="{GLYPH}"
        android:fillColor="#FF{fg}" />
</vector>
''')
        write(f"{RES}/mipmap-anydpi-v26/ic_launcher_{rid(i)}.xml", f'''<?xml version="1.0" encoding="utf-8"?>
<!-- GENERATED by scripts/gen_icons.py, do not edit -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/hfw_ic_bg_{rid(i)}" />
    <foreground android:drawable="@drawable/ic_launcher_fg_{rid(i)}" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
''')
        kt.append(f'    AppIcon("{i}", "{alias(i)}", "{name}", 0xFF{bg}.toInt(), 0xFF{fg}.toInt()),')
    colors.append("</resources>")
    write(RES + "/values/icon_palette.xml", "\n".join(colors) + "\n")

    blocks = ["        <!-- GENERATED-ALIASES-BEGIN (scripts/gen_icons.py) -->"]
    for i, name, bg, fg in PALETTE:
        en = "true" if i == "default" else "false"
        blocks.append(f'''        <activity-alias
            android:name="{alias(i)}"
            android:enabled="{en}"
            android:exported="true"
            android:icon="@mipmap/ic_launcher_{rid(i)}"
            android:roundIcon="@mipmap/ic_launcher_{rid(i)}"
            android:targetActivity=".MainActivity">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>
''')
    blocks.append("        <!-- GENERATED-ALIASES-END -->")
    m = open(MANIFEST, encoding="utf-8").read()
    gen = "\n".join(blocks)
    if "GENERATED-ALIASES-BEGIN" in m:
        m = re.sub(r"        <!-- GENERATED-ALIASES-BEGIN.*?GENERATED-ALIASES-END -->", lambda _: gen, m, flags=re.S)
    else:
        a = m.index("        <activity-alias")
        b = m.index("        <!-- system_server pulls icon PNGs")
        m = m[:a] + gen + "\n\n" + m[b:]
    m = m.replace('android:icon="@mipmap/ic_launcher"\n        android:roundIcon="@mipmap/ic_launcher"', 'android:icon="@mipmap/ic_launcher_default"\n        android:roundIcon="@mipmap/ic_launcher_default"')
    write(MANIFEST, m)

    write(KT, '''package dev.hfw.data

// GENERATED by scripts/gen_icons.py, do not edit.

/** One launcher icon: an activity-alias class, its name and the two colours it is drawn with (ARGB). */
data class AppIcon(val id: String, val aliasClass: String, val name: String, val bg: Int, val fg: Int)

object AppIcons {
    /** The first entry is the default icon. Ids and alias names never change once released. */
    val all: List<AppIcon> = listOf(
''' + "\n".join(kt) + '''
    )

    val default: AppIcon get() = all[0]

    fun byId(id: String?): AppIcon = all.firstOrNull { it.id == id } ?: default
}
''')
    print(len(PALETTE), "icons")

main()
