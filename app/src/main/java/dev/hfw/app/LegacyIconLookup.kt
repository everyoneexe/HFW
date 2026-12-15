package dev.hfw.app

/** Resolves per-profile icons without allowing an explicit reset or a broken profile PNG to inherit the global icon. */
internal object LegacyIconLookup {
    fun resolve(store: RuleStore, pkg: String, userId: Int?): Pair<ByteArray, Long>? =
        store.iconForProfile(pkg, userId)
}
