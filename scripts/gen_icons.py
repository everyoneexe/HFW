#!/usr/bin/env python3
"""Generates the launcher icon catalog the way Morphe Manager does: a <color> drawable per background, a mark per text style,
and one adaptive icon plus one activity-alias for every background and mark.

Run from the repo root after editing BACKGROUNDS:  python3 scripts/gen_icons.py
It rewrites the alias block of AndroidManifest.xml (between the GENERATED markers), the background and mark drawables,
mipmap-anydpi-v26/ic_launcher_<id>.xml and data/AppIcons.kt.

An id and its alias name never change once released (the launcher remembers the icon by its alias); a colour may.
"""
import glob, os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
MANIFEST = os.path.join(ROOT, "app/src/main/AndroidManifest.xml")
KT = os.path.join(ROOT, "app/src/main/java/dev/hfw/data/AppIcons.kt")

# the HFW glyph (Madimi One outlines), 108 x 108 viewport, fill only
GLYPH = "M26.2 64.7Q24 64.7 24 62.71V45.29Q24 44.25 24.51 43.77Q25.01 43.3 26.11 43.3Q28.29 43.3 28.29 45.29V48.27Q28.29 51.96 28.08 52.67Q28.85 51.9 29.75 51.6Q30.64 51.31 32.1 51.31H35.02V45.29Q35.02 44.25 35.52 43.77Q36.03 43.3 37.13 43.3Q39.31 43.3 39.31 45.29V62.71Q39.31 63.72 38.81 64.21Q38.32 64.7 37.22 64.7Q35.02 64.7 35.02 62.71V53.9Q34.84 54.43 33.86 54.77Q32.87 55.12 31.56 55.12Q29.69 55.12 28.99 55.88Q28.29 56.64 28.29 58.66V62.71Q28.29 63.72 27.8 64.21Q27.31 64.7 26.2 64.7ZM48.92 62.71Q48.92 64.7 46.84 64.7Q45.83 64.7 45.23 64.2Q44.64 63.69 44.64 62.71V48.33Q44.64 46.09 45.84 44.86Q47.05 43.62 49.22 43.62H55.62Q56.58 43.62 57.14 44.16Q57.71 44.69 57.71 45.62Q57.71 46.48 57.14 47.02Q56.58 47.55 55.62 47.55H50.86Q50 47.55 49.58 47.72Q49.16 47.88 49.04 48.43Q48.92 48.98 48.92 50.14Q48.92 50.95 48.86 51.89Q48.8 52.82 48.66 53.66Q49.82 52.73 52.05 52.73H54.13Q56.19 52.73 56.19 54.73Q56.19 56.72 54.13 56.72H51.81Q50.11 56.72 49.52 57.26Q48.92 57.8 48.92 59.37ZM76.85 64.7Q75.57 64.7 74.65 63.96Q73.73 63.22 73.31 61.43L72.12 56.55Q71.76 57.89 71.29 59.15Q70.81 60.42 70.36 61.4Q69.62 63.16 68.74 63.93Q67.86 64.7 66.73 64.7Q65.45 64.7 64.57 63.84Q63.69 62.98 63.28 61.43L59.34 46.48Q58.87 44.96 59.51 44.13Q60.15 43.3 61.22 43.3Q62.2 43.3 62.75 43.95Q63.31 44.61 63.69 46.18L67.15 60.3L69.2 53.81Q69.8 51.96 69.96 50.87Q70.12 49.79 70.12 49.19Q70.12 48.24 69.93 47.58Q69.74 46.93 69.59 46.36Q69.23 44.81 69.81 44.22Q70.39 43.62 71.32 43.62Q72.27 43.62 72.88 44.2Q73.49 44.78 73.79 46.18L77.03 60.27Q78.46 56.1 79.07 53.54Q79.68 50.98 79.68 49.64Q79.68 48.27 79.56 47.52Q79.44 46.78 79.31 46.29Q79.18 45.8 79.18 45.29Q79.18 44.55 79.73 43.92Q80.28 43.3 81.56 43.3Q82.54 43.3 83.08 44.01Q83.61 44.72 83.81 45.77Q84 46.81 84 47.79Q84 49.19 83.67 51.01Q83.34 52.82 82.82 54.74Q82.3 56.67 81.68 58.42Q81.05 60.18 80.43 61.46Q79.59 63.22 78.76 63.96Q77.93 64.7 76.85 64.7Z"

# Marks: three text styles, like Morphe's colour / white / black marks. "opal" is a pink to lilac to baby blue gradient.
OPAL = ["E06C9A", "9A74E0", "4F9BE6"]
# the first release had a paler opal; it only decides which mark keeps a background's bare id, so ids never change
LEGACY_OPAL = ["F4B6C8", "C9B3F0", "A9D2F5"]
MARKS = ["opal", "black", "white"]

# 25 backgrounds: id, English name, colour. The first one is the default icon (alias .LauncherDefault).
# Every background combines with every mark (25 x 3 = 75 icons); the person judges what looks good.
BACKGROUNDS = [
    # dusty, deeper tones: opal and white read, most also black
    ("default", "Light gray", "EEEEEE"),
    ("kadife", "Velvet", "5E4B6B"),
    ("incir", "Fig", "6E4A66"),
    ("gece_sisi", "Night mist", "3A4560"),
    ("duman_moru", "Smoke violet", "6B5B8C"),
    ("sis_mavisi", "Fog blue", "56708F"),
    ("adacayi", "Sage", "5F7F6E"),
    ("yosun", "Moss", "4F6B57"),
    ("petrol", "Petrol", "4A7A82"),
    ("kuru_gul", "Dried rose", "8A5566"),
    ("kil", "Clay", "9A6A5E"),
    ("cay", "Tea", "6F6A4A"),
    # mid tones: black and white read
    ("pembe_toz", "Dusty pink", "B77B8E"),
    ("wisteria", "Wisteria", "9D86BF"),
    ("yalin_sis", "Slate mist", "8A93A8"),
    ("somon", "Salmon", "C47F72"),
    ("orkide", "Orchid", "A774B0"),
    ("kantaron", "Cornflower", "6B94D1"),
    # light pastels: black reads
    ("toz_gul", "Rose milk", "F6E3E8"),
    ("sut_lila", "Milk lilac", "E7DDF7"),
    ("nane", "Mint", "DDF2E6"),
    ("seftali", "Peach", "FCE3D3"),
    ("bulut", "Cloud", "DCEBFA"),
    ("vanilya", "Vanilla", "FAF2D2"),
    ("lavanta", "Lavender", "ECE6FA"),
]

def lum(h):
    c = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    c = [x / 12.92 if x <= 0.03928 else ((x + 0.055) / 1.055) ** 2.4 for x in c]
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]

def ratio(a, b):
    hi, lo = max(lum(a), lum(b)), min(lum(a), lum(b))
    return (hi + 0.05) / (lo + 0.05)

def reads(bg, mark):
    """Only picks the base mark of a background (the one that keeps the bare id); every mark is offered on every background."""
    if mark == "opal":
        return min(ratio(bg, c) for c in LEGACY_OPAL) >= 2.2
    return ratio(bg, "000000" if mark == "black" else "FFFFFF") >= 3.0

def build_icons():
    """[(id, bg id, name, bg hex, mark)]: the first mark that reads is the base one and keeps the bare id."""
    out = []
    for bid, name, hexv in BACKGROUNDS:
        base = "opal" if bid == "default" else next(m for m in MARKS if reads(hexv, m))
        for m in [base] + [x for x in MARKS if x != base]:
            out.append((bid if m == base else f"{bid}_{m}", bid, name, hexv, m))
    return out

def base_mark(bid, hexv):
    return "opal" if bid == "default" else next(m for m in MARKS if reads(hexv, m))

def alias(i): return ".LauncherDefault" if i == "default" else ".Launcher_" + i

def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)

HEADER = '<?xml version="1.0" encoding="utf-8"?>\n<!-- GENERATED by scripts/gen_icons.py, do not edit -->\n'

def foreground(mark):
    if mark == "opal":
        stops = "".join(
            f'                <item android:offset="{o}" android:color="#FF{c}" />\n'
            for o, c in zip(("0", "0.5", "1"), OPAL))
        return HEADER + f'''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="{GLYPH}">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="linear"
                android:startX="24"
                android:startY="64"
                android:endX="84"
                android:endY="43">
{stops}            </gradient>
        </aapt:attr>
    </path>
</vector>
'''
    col = "000000" if mark == "black" else "FFFFFF"
    return HEADER + f'''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:pathData="{GLYPH}"
        android:fillColor="#FF{col}" />
</vector>
'''

def main():
    icons = build_icons()
    ids = [i[0] for i in icons]
    assert len(ids) == len(set(ids)), "duplicate id"
    assert all(re.fullmatch(r"[a-z0-9_]+", i) for i in ids)
    for f in (glob.glob(RES + "/mipmap-anydpi-v26/ic_launcher*.xml") + glob.glob(RES + "/drawable/ic_launcher_fg_*.xml")
              + glob.glob(RES + "/drawable/ic_launcher_background_*.xml")):
        os.remove(f)
    if os.path.exists(RES + "/values/icon_palette.xml"):
        os.remove(RES + "/values/icon_palette.xml")
    for m in MARKS:
        write(f"{RES}/drawable/ic_launcher_fg_{m}.xml", foreground(m))
    for bid, name, hexv in BACKGROUNDS:
        write(f"{RES}/drawable/ic_launcher_background_{bid}.xml", HEADER + f'''<color xmlns:android="http://schemas.android.com/apk/res/android"
    android:color="#FF{hexv}" />
''')
    names = "\n".join(f'    <string name="icon_bg_{bid}">{name}</string>' for bid, name, hexv in BACKGROUNDS)
    write(RES + "/values/icon_names.xml", """<?xml version="1.0" encoding="utf-8"?>
<!-- GENERATED by scripts/gen_icons.py, do not edit. Translate the names; the template sets their order. -->
<resources>
    <string name="icon_name_with_mark">%1$s \u00b7 %2$s</string>
    <string name="icon_mark_opal">Opal</string>
    <string name="icon_mark_black">Black</string>
    <string name="icon_mark_white">White</string>
""" + names + """
</resources>
""")
    kt = []
    blocks = ["        <!-- GENERATED-ALIASES-BEGIN (scripts/gen_icons.py) -->"]
    for i, bid, name, hexv, mark in icons:
        write(f"{RES}/mipmap-anydpi-v26/ic_launcher_{i}.xml", HEADER + f'''<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background_{bid}" />
    <foreground android:drawable="@drawable/ic_launcher_fg_{mark}" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
''')
        kt.append(f'    AppIcon("{i}", "{alias(i)}", "{name}", 0xFF{hexv}.toInt(), "{mark}", "{bid}"),')
        blocks.append(f'''        <activity-alias
            android:name="{alias(i)}"
            android:enabled="{"true" if i == "default" else "false"}"
            android:exported="true"
            android:icon="@mipmap/ic_launcher_{i}"
            android:roundIcon="@mipmap/ic_launcher_{i}"
            android:label="@string/app_name"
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
    m = re.sub(r"        <!-- GENERATED-ALIASES-BEGIN.*?GENERATED-ALIASES-END -->", lambda _: gen, m, flags=re.S)
    write(MANIFEST, m)
    opal = ", ".join(f"0xFF{c}.toInt()" for c in OPAL)
    bgs = "\n".join(f'        IconBackground("{bid}", R.string.icon_bg_{bid}, 0xFF{hexv}.toInt(), IconMark.{base_mark(bid, hexv).upper()}),'
                    for bid, name, hexv in BACKGROUNDS)
    ics = "\n".join(f'        AppIcon("{i}", "{alias(i)}", byId.getValue("{bid}"), IconMark.{mark.upper()}),'
                    for i, bid, name, hexv, mark in icons)
    opal = ", ".join(f"0xFF{c}.toInt()" for c in OPAL)
    write(KT, '''package dev.hfw.data

// GENERATED by scripts/gen_icons.py, do not edit.

import android.content.Context
import androidx.annotation.StringRes
import dev.hfw.R

/** The three text styles of the launcher icon. */
enum class IconMark(@StringRes val labelRes: Int) { OPAL(R.string.icon_mark_opal), BLACK(R.string.icon_mark_black), WHITE(R.string.icon_mark_white) }

/** A background colour (ARGB). [baseMark] is the mark whose icon keeps the bare id (the name shows no mark for it). */
class IconBackground(val id: String, @StringRes val nameRes: Int, val color: Int, val baseMark: IconMark)

/** One launcher icon: an activity-alias class, a background and the mark drawn over it. */
class AppIcon(val id: String, val aliasClass: String, val background: IconBackground, val mark: IconMark) {
    val bg: Int get() = background.color

    /** "Plum", or "Plum · White" when the mark is not the one the background comes with. */
    fun name(ctx: Context): String =
        if (mark == background.baseMark) ctx.getString(background.nameRes)
        else ctx.getString(R.string.icon_name_with_mark, ctx.getString(background.nameRes), ctx.getString(mark.labelRes))

    /** The colours of the mark: one for black and white, the gradient stops (left to right, bottom to top) for opal. */
    val markColors: List<Int>
        get() = when (mark) {
            IconMark.BLACK -> listOf(0xFF000000.toInt())
            IconMark.WHITE -> listOf(0xFFFFFFFF.toInt())
            IconMark.OPAL -> AppIcons.OPAL
        }
}

object AppIcons {
    val OPAL: List<Int> = listOf(''' + opal + ''')

    /** The first background is the default icon's. Ids and alias names never change once released. */
    val backgrounds: List<IconBackground> = listOf(
''' + bgs + '''
    )

    private val byId: Map<String, IconBackground> = backgrounds.associateBy { it.id }

    /** Every background with every mark. */
    val all: List<AppIcon> = listOf(
''' + ics + '''
    )

    val default: AppIcon get() = all[0]

    fun of(background: IconBackground, mark: IconMark): AppIcon = all.first { it.background === background && it.mark == mark }

    fun byId(id: String?): AppIcon = all.firstOrNull { it.id == id } ?: default
}
''')
    print(len(icons), "icons")

main()
