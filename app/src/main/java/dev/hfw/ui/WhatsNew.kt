package dev.hfw.ui

import androidx.annotation.StringRes
import dev.hfw.BuildConfig
import dev.hfw.R

/** One group of lines in a release note, such as "New" or "Fixed". */
class WhatsNewGroup(@StringRes val title: Int, val items: List<Int>)

/**
 * The notes for one update, written by hand from CHANGELOG.md in plain words (added = New, changed = Improved, fixed =
 * Fixed; internal work such as reviews, lint and dependency updates is left out). [version] is the versionName the notes
 * belong to: the window opens once when the installed version has notes the person has not seen, so updates without
 * notes stay quiet and skipped updates show only the notes of the installed version. WhatsNewTest fails when the current
 * versionName has no notes or no CHANGELOG.md section. The lines live in strings.xml like everything else.
 */
class WhatsNewRelease(val version: String, val groups: List<WhatsNewGroup>)

object WhatsNew {
    val releases = listOf(
        WhatsNewRelease(
            version = "0.2.1",
            groups = listOf(
                WhatsNewGroup(
                    R.string.whatsnew_group_improved,
                    listOf(
                        R.string.whatsnew_refresh,
                        R.string.whatsnew_bulk_icons,
                        R.string.whatsnew_backup_size,
                    ),
                ),
                WhatsNewGroup(
                    R.string.whatsnew_group_fixed,
                    listOf(
                        R.string.whatsnew_home_screen,
                        R.string.whatsnew_lost_edits,
                        R.string.whatsnew_restore,
                        R.string.whatsnew_more_icons,
                        R.string.whatsnew_battery,
                    ),
                ),
            ),
        ),
        WhatsNewRelease(
            version = "0.2.0",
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
    /** The notes for the installed version, or null when this version has none. */
    val current: WhatsNewRelease? get() = releases.firstOrNull { it.version == BuildConfig.VERSION_NAME }
    /** What the window shows: the installed version's notes (the newest ones in demo mode, where there may be none). */
    val shown: WhatsNewRelease get() = current ?: releases.first()
}
