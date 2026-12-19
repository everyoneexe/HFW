package dev.hfw.app

import android.content.Context
import java.io.File

/** Process-wide singletons. Created lazily from any entry point (activity, provider, boot receiver). */
class Services private constructor(val ctx: Context) {
    val prefs = Prefs(ctx)
    val store = RuleStore(File(ctx.filesDir, "rules"))
    val client = HookClient(ctx)
    val syncer = Syncer(store, client)
    val catalog = AppCatalog(ctx, client)
    /** True while the setup wizard looks categories up before the person has saved the internet answer. */
    @Volatile var setupNetworkPreview = false

    val playCategories by lazy {
        PlayCategoryBackend(
            cacheFile = File(ctx.filesDir, "play_categories.json"),
            enabled = { prefs.networkAccess },
            previewEnabled = { setupNetworkPreview },
        )
    }

    init {
        LegacyIconHealth.restore(prefs)
    }

    companion object {
        @Volatile private var inst: Services? = null
        fun get(ctx: Context): Services = inst ?: synchronized(this) {
            inst ?: Services(ctx.applicationContext).also { inst = it }
        }
    }
}
