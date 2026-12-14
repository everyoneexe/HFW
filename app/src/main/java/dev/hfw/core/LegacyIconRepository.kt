package dev.hfw.core

import android.app.Application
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
import android.util.LruCache
import dev.hfw.Identity
import dev.hfw.state.Limits
import java.security.MessageDigest

/** Bounded per-process decode cache. The provider is consulted every time, so a missed observer cannot leave a stale icon. */
internal object LegacyIconRepository {
    private data class Entry(
        val bitmap: Bitmap,
        val rev: Long,
        val contentHash: ByteArray,
        val layers: LegacyAdaptiveIcon.Layers?,
    )

    private val provider = Uri.parse("content://${Identity.LEGACY_PROVIDER_AUTHORITY}")
    private val cache = LruCache<String, Entry>(24)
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

    fun icon(pkg: String, userId: Int, density: Int, original: () -> Drawable? = { null }): Drawable? {
        val app = currentApplication() ?: return null
        ensureHeartbeat()
        val effectiveDensity = if (density > 0) density else app.resources.displayMetrics.densityDpi
        val key = "$userId:$pkg@$effectiveDensity"
        val response = runCatching {
            app.contentResolver.call(provider, Identity.PROVIDER_METHOD_ICON, "$userId:$pkg", null)
        }.getOrNull() ?: return null
        val png = response.getByteArray(Identity.PROVIDER_EXTRA_PNG) ?: return null
        val rev = response.getLong(Identity.PROVIDER_EXTRA_REV, 0L)
        if (rev <= 0L || png.isEmpty() || png.size > Limits.MAX_ICON_BYTES) return null
        val contentHash = MessageDigest.getInstance("SHA-256").digest(png)
        cache.get(key)?.let {
            if (it.rev == rev && it.contentHash.contentEquals(contentHash)) {
                return iconForEntry(app, it.bitmap, it.layers, effectiveDensity, original)
            }
        }
        val bitmap = decodeBounded(png) ?: return null
        val layers = LegacyAdaptiveIcon.read(png)
        cache.put(key, Entry(bitmap, rev, contentHash, layers))
        return iconForEntry(app, bitmap, layers, effectiveDensity, original)
    }

    private fun iconForEntry(
        app: Application,
        bitmap: Bitmap,
        layers: LegacyAdaptiveIcon.Layers?,
        density: Int,
        original: () -> Drawable?,
    ): Drawable? {
        val fgBytes = layers?.fg
        if (fgBytes != null) {
            val originalDrawable = original()
            if (originalDrawable is AdaptiveIconDrawable) {
                val foreground = decodeBounded(fgBytes)?.let { drawable(app, it, density) } ?: return null
                val background = when {
                    layers.bg != null -> decodeBounded(layers.bg)?.let { drawable(app, it, density) } ?: return null
                    layers.bgColor != null -> ColorDrawable(layers.bgColor)
                    else -> originalDrawable.background ?: ColorDrawable(Color.TRANSPARENT)
                }
                val adaptive = if (Build.VERSION.SDK_INT >= 33 && layers.mono != null) {
                    val mono = decodeBounded(layers.mono)?.let { drawable(app, it, density) } ?: return null
                    AdaptiveIconDrawable(background, foreground, mono)
                } else {
                    AdaptiveIconDrawable(background, foreground)
                }
                return adaptive
            }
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

    private fun ensureHeartbeat() {
        if (heartbeatStarted) return
        synchronized(heartbeatLock) {
            if (heartbeatStarted) return
            heartbeatStarted = true
            heartbeatHandler.post(heartbeat)
        }
    }

    private fun currentApplication(): Application? = runCatching {
        Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Application
    }.getOrNull()
}
