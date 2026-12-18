package dev.hfw.ui

import androidx.annotation.StringRes
import dev.hfw.R

/** One group of lines in a release note, such as "New" or "Fixed". */
class WhatsNewGroup(@StringRes val title: Int, val items: List<Int>)

/**
 * The notes for one update. [number] only has to grow from release to release: the window opens when the newest number is
 * higher than the one the person has seen, so updates without notes stay quiet and skipped updates show only the newest.
 * The lines are written here by hand, in plain words, and live in strings.xml like everything else.
 */
class WhatsNewRelease(val number: Int, val groups: List<WhatsNewGroup>)

object WhatsNew {
    val releases = listOf(
        WhatsNewRelease(
            number = 1,
            groups = listOf(
                WhatsNewGroup(R.string.whatsnew_group_new, listOf(R.string.whatsnew_setup_welcome, R.string.whatsnew_setup_internet)),
                WhatsNewGroup(R.string.whatsnew_group_improved, listOf(R.string.whatsnew_icon_wait, R.string.whatsnew_opening)),
                WhatsNewGroup(R.string.whatsnew_group_fixed, listOf(R.string.whatsnew_clone_tile)),
            ),
        ),
    )
    val latest: WhatsNewRelease get() = releases.maxBy { it.number }
}
