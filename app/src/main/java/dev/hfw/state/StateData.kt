package dev.hfw.state

import dev.hfw.Identity

object Overlay {
    const val NONE = 0
    const val OK = 1
    const val FAILED = 2
    /** SELinux refused the overlay (idmap2d may not read system_server's file descriptors). */
    const val BLOCKED = 3
    const val UNSUPPORTED = 4
}

/** Global look for one package. Per-user labels and icons live in StateData.labels and StateData.icons. */
data class AppRule(
    val label: String? = null,
    /** Desired icon revision; 0 = original icon. The PNG itself lives in the manager (provider) and in `icons/`. */
    val iconRev: Long = 0L,
    /** Last change time (ms). A rule that was reset keeps this as a short-lived tombstone so launchers drop cached entries. */
    val changedAt: Long = 0L,
    /** Revision of the overlay that is registered right now; 0 = none. */
    val overlayRev: Long = 0L,
    val overlayStatus: Int = Overlay.NONE,
) {
    val isActive: Boolean get() = label != null || iconRev > 0L
    val isTombstone: Boolean get() = !isActive && overlayRev == 0L
}

/**
 * The single published unit of state. Immutable: readers on Binder threads take the reference once and never lock.
 * [hide] is a nested map by user id: package -> explicit choice (true = hidden, false = shown). No entry means the
 * default applies (Xposed modules are auto-hidden when [autoHide] is on).
 */
object HideScope {
    const val LAUNCHER = 1 shl 0
    const val SUGGESTIONS = 1 shl 1
    const val SHORTCUT_CONFIGS = 1 shl 2
    const val SHORTCUTS = 1 shl 3
    const val INTENT_CHOOSER = 1 shl 4
    const val SHARE_TARGETS = 1 shl 5
    const val WIDGETS = 1 shl 6
    const val NOTIFICATIONS = 1 shl 7
    /** The system settings search and the launcher search apps (not the launcher's own app list). */
    const val SEARCH = 1 shl 8
    const val ALL = LAUNCHER or SUGGESTIONS or SHORTCUT_CONFIGS or SHORTCUTS or INTENT_CHOOSER or SHARE_TARGETS or WIDGETS or NOTIFICATIONS or SEARCH
}

/**
 * Built-in Android `ApplicationInfo.category` bitmask for auto-hiding entire app categories.
 * Numeric constants match `android.content.pm.ApplicationInfo.CATEGORY_*` (API 26+) so this stays pure Kotlin.
 */
object HideCategory {
    const val GAME = 1 shl 0
    const val SOCIAL = 1 shl 1
    const val PRODUCTIVITY = 1 shl 2
    const val AUDIO = 1 shl 3
    const val VIDEO = 1 shl 4
    const val IMAGE = 1 shl 5
    const val MAPS = 1 shl 6
    const val NEWS = 1 shl 7
    const val CATEGORIES = GAME or SOCIAL or PRODUCTIVITY or AUDIO or VIDEO or IMAGE or MAPS or NEWS
    /** Set on an app's own mask when it is a built-in system app (not an updated one). Never part of the stored setting. */
    const val SYSTEM_APP = 1 shl 8
    /** Part of the stored setting: category hiding also applies to built-in system apps. Follows "Show system apps". */
    const val INCLUDE_SYSTEM = 1 shl 9
    /** Every bit the stored setting may carry. */
    const val ALL = CATEGORIES or INCLUDE_SYSTEM

    private const val FLAG_IS_GAME = 0x02000000
    private const val FLAG_SYSTEM = 1
    private const val FLAG_UPDATED_SYSTEM_APP = 1 shl 7

    fun of(category: Int, flags: Int): Int {
        val system = (flags and FLAG_SYSTEM) != 0 && (flags and FLAG_UPDATED_SYSTEM_APP) == 0
        val marker = if (system) SYSTEM_APP else 0
        if (category == 0 || (flags and FLAG_IS_GAME) != 0) return GAME or marker
        return marker or when (category) {
            1 -> AUDIO
            2 -> VIDEO
            3 -> IMAGE
            4 -> SOCIAL
            5 -> NEWS
            6 -> MAPS
            7 -> PRODUCTIVITY
            else -> 0
        }
    }

    /** True when at least one category is switched on in the stored setting. */
    fun active(enabled: Int): Boolean = (enabled and CATEGORIES) != 0

    /** Does an app with [appMask] (from [of]) fall under the stored setting [enabled]? System apps only when [INCLUDE_SYSTEM] is on. */
    fun matches(appMask: Int, enabled: Int): Boolean {
        if ((appMask and enabled and CATEGORIES) == 0) return false
        return (appMask and SYSTEM_APP) == 0 || (enabled and INCLUDE_SYSTEM) != 0
    }
}

/** What a removed module leaves behind: every feature off, no rules. Nothing is hidden, renamed or re-iconed. */
fun neutralState() = StateData(
    autoHide = false,
    autoHideClone = false,
    hideIntentChooser = false,
    hideShortcuts = false,
    hideShortcutConfigs = false,
    hideShareTargets = false,
    hideWidgets = false,
    hideNotifications = false,
    hideLauncher = false,
    hideSuggestions = false,
    hideSearch = false,
    autoHideCategories = 0,
    autoRestartLauncher = false,
)

data class StateData(
    val rev: Long = 0L,
    val autoHide: Boolean = true,
    val autoHideClone: Boolean = true,
    val hideIntentChooser: Boolean = false,
    val hideShortcuts: Boolean = true,
    val hideShortcutConfigs: Boolean = true,
    val hideShareTargets: Boolean = false,
    val hideWidgets: Boolean = true,
    val hideNotifications: Boolean = false,
    val hideLauncher: Boolean = true,
    val hideSuggestions: Boolean = true,
    val hideSearch: Boolean = true,
    val autoHideCategories: Int = 0,
    /** When true the hook force-stops the default launcher after delivering hide/show signals triggered by a user change. */
    val autoRestartLauncher: Boolean = false,
    val hide: Map<Int, Map<String, Boolean>> = emptyMap(),
    val hideScopes: Map<Int, Map<String, Int>> = emptyMap(),
    val apps: Map<String, AppRule> = emptyMap(),
    val labels: Map<Int, Map<String, String>> = emptyMap(),
    val icons: Map<Int, Map<String, AppRule>> = emptyMap(),
) {
    fun shouldHide(pkg: String, userId: Int, isModule: Boolean, categoryMask: Int = 0): Boolean {
        val explicit = hide[userId]?.get(pkg)
        if (explicit != null) return explicit
        if (pkg == Identity.PACKAGE) return false // the manager is never auto-hidden
        val profileAllowed = userId == 0 || autoHideClone
        val byModule = isModule && autoHide && profileAllowed
        val byCategory = HideCategory.matches(categoryMask, autoHideCategories) && profileAllowed
        return byModule || byCategory
    }

    fun defaultHideMask(): Int {
        var mask = 0
        if (hideLauncher) mask = mask or HideScope.LAUNCHER
        if (hideSuggestions) mask = mask or HideScope.SUGGESTIONS
        if (hideSearch) mask = mask or HideScope.SEARCH
        if (hideShortcutConfigs) mask = mask or HideScope.SHORTCUT_CONFIGS
        if (hideShortcuts) mask = mask or HideScope.SHORTCUTS
        if (hideIntentChooser) mask = mask or HideScope.INTENT_CHOOSER
        if (hideShareTargets) mask = mask or HideScope.SHARE_TARGETS
        if (hideWidgets) mask = mask or HideScope.WIDGETS
        if (hideNotifications) mask = mask or HideScope.NOTIFICATIONS
        return mask
    }

    fun effectiveHideMask(pkg: String, userId: Int, isModule: Boolean, categoryMask: Int = 0): Int {
        hideScopes[userId]?.get(pkg)?.let { return it }
        return if (shouldHide(pkg, userId, isModule, categoryMask)) defaultHideMask() else 0
    }

    fun shouldHideScope(pkg: String, userId: Int, isModule: Boolean, scope: Int, categoryMask: Int = 0): Boolean {
        val explicitMask = hideScopes[userId]?.get(pkg)
        if (explicitMask != null) return (explicitMask and scope) != 0
        val globalAllowed = when (scope) {
            HideScope.LAUNCHER -> hideLauncher
            HideScope.SUGGESTIONS -> hideSuggestions
            HideScope.SEARCH -> hideSearch
            HideScope.INTENT_CHOOSER -> hideIntentChooser
            HideScope.SHORTCUTS -> hideShortcuts
            HideScope.SHORTCUT_CONFIGS -> hideShortcutConfigs
            HideScope.SHARE_TARGETS -> hideShareTargets
            HideScope.WIDGETS -> hideWidgets
            HideScope.NOTIFICATIONS -> hideNotifications
            else -> true
        }
        return globalAllowed && shouldHide(pkg, userId, isModule, categoryMask)
    }

    /** Evaluates [shouldHideScope] and invokes [isAutoMatch] only when the outcome depends on module or category rules. */
    fun shouldHideScope(pkg: String, userId: Int, scope: Int, isAutoMatch: () -> Boolean): Boolean {
        if (shouldHideScope(pkg, userId, false, scope, 0)) return true
        if (!shouldHideScope(pkg, userId, true, scope, HideCategory.ALL)) return false
        return isAutoMatch()
    }

    /** Packages hidden from the launcher for [userId], given the modules and category-matched packages detected so far. */
    fun hiddenFor(userId: Int, detectedModules: Set<String>, categoryPackages: Set<String> = emptySet()): List<String> {
        val out = LinkedHashSet<String>()
        val scoped = hideScopes[userId].orEmpty()
        for ((pkg, mask) in scoped) if ((mask and HideScope.LAUNCHER) != 0) out.add(pkg)
        val explicit = hide[userId].orEmpty()
        for ((pkg, h) in explicit) if (h && pkg !in scoped) out.add(pkg)
        for (pkg in detectedModules) if (pkg !in scoped && pkg !in explicit && shouldHide(pkg, userId, true)) out.add(pkg)
        if (HideCategory.active(autoHideCategories) && (userId == 0 || autoHideClone)) {
            for (pkg in categoryPackages) if (pkg !in scoped && pkg !in explicit && pkg != Identity.PACKAGE) out.add(pkg)
        }
        return out.toList()
    }

    fun iconRuleOf(pkg: String, userId: Int): AppRule? = icons[userId]?.get(pkg) ?: apps[pkg]
    fun labelOf(pkg: String): String? = apps[pkg]?.label
    fun labelOf(pkg: String, userId: Int): String? = labels[userId]?.get(pkg) ?: apps[pkg]?.label

    val explicitHideCount: Int get() = hide.values.sumOf { it.size } + hideScopes.values.sumOf { it.size }
}
