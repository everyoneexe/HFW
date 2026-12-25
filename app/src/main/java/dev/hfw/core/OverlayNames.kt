package dev.hfw.core

import java.security.MessageDigest

/**
 * Names of the fabricated icon overlays. Overlays persist across reboots, so a name must never change for a package that
 * already has an unambiguous one.
 *
 * The legacy scheme maps '.' to '_', which makes `com.foo.bar` and `com.foo_bar` collide. Only packages containing '_'
 * get a different name now: the legacy stem plus "__" and a hash of the package name. A name of a package without '_'
 * never contains "__" (package names have no empty segments), so the two forms cannot meet.
 */
internal object OverlayNames {
    /** Android rejects longer overlay names than 223 characters and also derives a file name from them. */
    private const val MAX_SUFFIXED_LENGTH = 200
    private const val HASH_BYTES = 8

    fun current(pkg: String, scopedUserId: Int? = null): String {
        if (!hasSeparateLegacy(pkg)) return legacy(pkg, scopedUserId)
        val suffix = "__" + hash(pkg)
        return legacy(pkg, scopedUserId).take(MAX_SUFFIXED_LENGTH - suffix.length) + suffix
    }

    /** The name used by earlier versions, possibly shared with a dotted sibling of [pkg]. */
    fun legacy(pkg: String, scopedUserId: Int? = null): String =
        (if (scopedUserId != null) "hfw_u${scopedUserId}_" else "hfw_") + pkg.replace('.', '_')

    /** Whether an overlay of [pkg] may still be registered under a name other than [current]. */
    fun hasSeparateLegacy(pkg: String): Boolean = '_' in pkg

    /** Whether a user still sees the legacy overlay, given what is enabled for them (null: unknown, so assume the worst). */
    fun legacyInUse(legacyEnabled: Boolean?, currentEnabled: Boolean?): Boolean =
        legacyEnabled != false && currentEnabled != true

    /** Every name under which an overlay of [pkg] may be registered. */
    fun all(pkg: String, scopedUserId: Int? = null): List<String> =
        if (hasSeparateLegacy(pkg)) listOf(current(pkg, scopedUserId), legacy(pkg, scopedUserId))
        else listOf(current(pkg, scopedUserId))

    /** How many [targets] (package and user scope) still have an overlay among [found]. A target with two names counts once. */
    fun stillRegistered(targets: Collection<Pair<String, Int?>>, found: Set<String>): Int =
        targets.count { (pkg, scopedUserId) -> all(pkg, scopedUserId).any { it in found } }

    private fun hash(pkg: String): String =
        MessageDigest.getInstance("SHA-256").digest(pkg.toByteArray(Charsets.UTF_8))
            .take(HASH_BYTES).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
