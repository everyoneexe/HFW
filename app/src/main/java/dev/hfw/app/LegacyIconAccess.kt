package dev.hfw.app

/**
 * Reads the OS association through `IUserManager.getProfiles`, not `getProfileIds`: the system_server hook expands the
 * latter for the manager so it can administer every user. A hidden-API or service failure fails closed.
 */
internal fun readLegacyAssociatedProfileIds(userManager: Any, managerUserId: Int): Set<Int> = runCatching {
    val profiles = userManager.javaClass.getMethod("getEnabledProfiles", Integer.TYPE)
        .invoke(userManager, managerUserId) as? List<*> ?: return@runCatching emptySet<Int>()
    profiles.mapTo(HashSet()) { profile ->
        requireNotNull(profile).javaClass.getField("id").getInt(profile)
    }
}.getOrDefault(emptySet())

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
