package dev.hfw.ui

import androidx.annotation.StringRes
import dev.hfw.R

/** One group of lines in a release note, such as "New" or "Fixed". */
class WhatsNewGroup(@StringRes val title: Int, val items: List<Int>)

/**
 * The notes for one update, written by hand from CHANGELOG.md in plain words (added = New, changed = Improved, fixed =
 * Fixed; internal work such as reviews, lint and dependency updates is left out). [number] only has to grow from release
 * to release: the window opens when the newest number is higher than the one the person has seen, so updates without
 * notes stay quiet and skipped updates show only the newest. The lines live in strings.xml like everything else.
 */
class WhatsNewRelease(val number: Int, val groups: List<WhatsNewGroup>)

object WhatsNew {
    val releases = listOf(
        WhatsNewRelease(
            number = 1,
            groups = listOf(
                WhatsNewGroup(
                    R.string.whatsnew_group_new,
                    listOf(
                        R.string.whatsnew_setup,
                        R.string.whatsnew_icon_packs,
                        R.string.whatsnew_backgrounds,
                        R.string.whatsnew_search,
                        R.string.whatsnew_categories,
                        R.string.whatsnew_legacy,
                    ),
                ),
                WhatsNewGroup(
                    R.string.whatsnew_group_improved,
                    listOf(R.string.whatsnew_faster, R.string.whatsnew_hiding_first, R.string.whatsnew_icon_wait),
                ),
                WhatsNewGroup(
                    R.string.whatsnew_group_fixed,
                    listOf(R.string.whatsnew_sync, R.string.whatsnew_stability, R.string.whatsnew_wording),
                ),
            ),
        ),
    )
    val latest: WhatsNewRelease get() = releases.maxBy { it.number }
}
