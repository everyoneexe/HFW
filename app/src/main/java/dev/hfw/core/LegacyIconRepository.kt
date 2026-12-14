package dev.hfw.core

import android.app.Application
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import dev.hfw.Identity
import dev.hfw.state.Limits

/** Bounded per-process icon cache. Provider I/O happens only on a miss/expiry or after a store change. */
internal object LegacyIconRepository {
    private data class Entry(val bitmap: Bitmap?, val layers: LegacyAdaptiveIcon.Layers?, val loadedAt: Long)

    private val provider = Uri.parse("content://${Identity.LEGACY_PROVIDER_AUTHORITY}")
    private val observerUri = Uri.parse(Identity.LEGACY_PROVIDER_URI)
    private val cache = LruCache<String, Entry>(64)
    private val heartbeatHandler by lazy { Handler(Looper.getMainLooper()) }
    private val heartbeatLock = Any()
    private var heartbeatStarted = false
    private val heartbeat = object : Runnable {
        override fun run() {
            val app = currentApplication()
            if (app != null) {
                try {
                    app.contentResolver.call(provider, Identity.LEGACY_PROVIDER_PING, "", null)
                } catch (_: Throwable) {
                }
            }
            heartbeatHandler.postDelayed(this, 60_000L)
        }
    }

    private val observerLock = Any()
    @Volatile
    private var settingsProcess = false
    private var observerRegistered = false
    private val observer = object : ContentObserver(heartbeatHandler) {
        override fun onChange(selfChange: Boolean) {
            cache.evictAll()
            if (settingsProcess) LegacySettingsRefresh.markDirty()
        }
    }

    @Volatile
    private var application: Application? = null

    fun icon(pkg: String, userId: Int, density: Int, original: () -> Drawable? = { null }): Drawable? {
        val app = currentApplication() ?: return null
        ensureHeartbeat()
        ensureObserver(app)
        val effectiveDensity = if (density > 0) density else app.resources.displayMetrics.densityDpi
        val key = "$userId:$pkg@$effectiveDensity"
        val now = SystemClock.uptimeMillis()
        cache.get(key)?.let { entry ->
            if (LegacyIconCachePolicy.isFresh(entry.loadedAt, now, entry.bitmap == null)) {
                return iconForEntry(app, entry.bitmap, entry.layers, effectiveDensity, original)
            }
            cache.remove(key)
        }

        val response = runCatching {
            app.contentResolver.call(provider, Identity.PROVIDER_METHOD_ICON, "$userId:$pkg", null)
        }.getOrNull() ?: return null
        val png = response.getByteArray(Identity.PROVIDER_EXTRA_PNG)
        if (png == null) {
            cache.put(key, Entry(null, null, now))
            return null
        }
        val rev = response.getLong(Identity.PROVIDER_EXTRA_REV, 0L)
        if (rev <= 0L || png.isEmpty() || png.size > Limits.MAX_ICON_BYTES) {
            cache.put(key, Entry(null, null, now))
            return null
        }
        val bitmap = decodeBounded(png) ?: return null
        val layers = LegacyAdaptiveIcon.read(png)
        cache.put(key, Entry(bitmap, layers, now))
        return iconForEntry(app, bitmap, layers, effectiveDensity, original)
    }

    private fun iconForEntry(
        app: Application,
        bitmap: Bitmap?,
        layers: LegacyAdaptiveIcon.Layers?,
        density: Int,
        original: () -> Drawable?,
    ): Drawable? {
        bitmap ?: return null
        val originalDrawable = if (layers != null) original() else null
        val adaptive = originalDrawable as? AdaptiveIconDrawable
        val plan = LegacyAdaptiveIcon.select(
            layers = layers,
            originalIsAdaptive = adaptive != null,
            monochromeSupported = Build.VERSION.SDK_INT >= 33,
        )
        if (plan != null && adaptive != null) {
            val foreground = when (val bytes = plan.foreground.png) {
                null -> adaptive.foreground ?: ColorDrawable(Color.TRANSPARENT)
                else -> decodeBounded(bytes)?.let { drawable(app, it, density) } ?: return null
            }
            val background = when {
                plan.background.png != null -> {
                    decodeBounded(plan.background.png)?.let { drawable(app, it, density) } ?: return null
                }
                plan.background.color != null -> ColorDrawable(plan.background.color)
                else -> adaptive.background ?: ColorDrawable(Color.TRANSPARENT)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                val source = plan.monochrome
                val mono = when {
                    source == null -> null
                    source.png != null -> decodeBounded(source.png)?.let { drawable(app, it, density) } ?: return null
                    source.useOriginal -> adaptive.monochrome
                    else -> null
                }
                return if (mono != null) AdaptiveIconDrawable(background, foreground, mono) else {
                    AdaptiveIconDrawable(background, foreground)
                }
            }
            return AdaptiveIconDrawable(background, foreground)
        }
        // Ordinary PNGs and non-adaptive icon slots use the flat fallback carried by the same file.
        return drawable(app, bitmap, density)
    }

    private fun drawable(app: Application, bitmap: Bitmap, density: Int): BitmapDrawable {
        bitmap.density = density
        return BitmapDrawable(app.resources, bitmap)
    }

    private fun decodeBounded(png: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outWidth > Limits.MAX_ICON_PX || bounds.outHeight > Limits.MAX_ICON_PX
        ) {
            null
        } else {
            BitmapFactory.decodeByteArray(png, 0, png.size)
        }
    }.getOrNull()

    private fun ensureObserver(app: Application) {
        settingsProcess = app.packageName == "com.android.settings"
        if (observerRegistered) return
        synchronized(observerLock) {
            if (observerRegistered) return
            observerRegistered = runCatching {
                app.contentResolver.registerContentObserver(observerUri, true, observer)
                true
            }.getOrDefault(false)
        }
    }

    private fun ensureHeartbeat() {
        if (heartbeatStarted) return
        synchronized(heartbeatLock) {
            if (heartbeatStarted) return
            heartbeatStarted = true
            heartbeatHandler.post(heartbeat)
        }
    }

    private fun currentApplication(): Application? {
        application?.let { return it }
        return runCatching {
            Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Application
        }.getOrNull()?.also { application = it }
    }
}
