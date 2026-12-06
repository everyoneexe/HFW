package dev.hfw.state

import dev.hfw.Identity

/** Size limits shared by the manager (which refuses early) and the hook (which refuses for real). */
object Limits {
    const val MAX_PAYLOAD_CHARS = 96 * 1024
    const val MAX_OPS = 100
    const val MAX_LABEL = 100
    const val MAX_PACKAGES = 4096
    const val MAX_STATE_FILE_BYTES = 1024 * 1024
    const val MAX_REPLY_CHARS = 300 * 1024
    /** One icon file: a plain PNG, or a PNG that also carries adaptive layers ([LayeredIcon]). Stays below the ~1 MB Binder limit of the provider reply. */
    const val MAX_ICON_BYTES = 700_000
    /** Size the manager aims for when it builds a layered icon, leaving room for the Bundle around it. */
    const val LAYERED_TARGET_BYTES = 640_000
    const val MAX_ICON_PX = 512
    const val MAX_USER_ID = 99_999
    const val TOMBSTONE_TTL_MS = 3L * 24 * 60 * 60 * 1000
}

object Pkg {
    private val valid = Regex("^[A-Za-z0-9_.]{1,255}$")

    fun isValid(pkg: String): Boolean = valid.matches(pkg) && !pkg.contains("..")

    /** These can never be renamed or re-iconed: the framework itself (not an app a user can see anyway). */
    private val protectedForLook = setOf("android", "system")

    fun isProtectedForLook(pkg: String): Boolean = pkg in protectedForLook
}
