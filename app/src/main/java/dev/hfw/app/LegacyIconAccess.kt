package dev.hfw.app

/** Package-level policy for the read-only legacy icon endpoint. */
internal object LegacyIconAccess {
    private val systemConsumers = setOf(
        "android",
        "com.android.settings",
        "com.android.systemui",
    )

    fun isLauncher(callerPackages: Collection<String>, launcherPackages: Collection<String>): Boolean =
        callerPackages.any { it in launcherPackages }

    fun isAllowed(callerPackages: Collection<String>, launcherPackages: Collection<String>): Boolean =
        isLauncher(callerPackages, launcherPackages) || callerPackages.any { it in systemConsumers }

    fun canReadProfile(
        isSystem: Boolean,
        isDefaultLauncher: Boolean,
        callerUser: Int,
        requestedUser: Int,
        associatedProfiles: Set<Int>,
    ): Boolean =
        isSystem || callerUser == requestedUser || (isDefaultLauncher && requestedUser in associatedProfiles)
}
