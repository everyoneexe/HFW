package dev.hfw.app

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Process
import dev.hfw.Identity
import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.OpCodec
import dev.hfw.state.Request
import dev.hfw.state.StateCodec
import dev.hfw.state.StateData
import dev.hfw.state.StateTransfer
import dev.hfw.data.RemoveReport
import org.json.JSONObject
import java.util.UUID

interface HookTransport {
    fun ping(): HookClient.Ping?
    fun status(): JSONObject?
    fun uninstall(): HookClient.RemoveReply?
    fun stateGet(): StateData?
    fun update(req: Request): HookClient.UpdateResult
}

/** Talks to the system_server hook through LauncherApps.getActivityList (the command travels in the package-name argument). */
class HookClient(private val ctx: Context) : HookTransport {
    class Ping(val proto: Int, val schema: Int, val hook: Int, val rev: Long, val hash: String, val health: JSONObject?, val loadedAt: Long = 0L, val removed: Boolean = false)

    sealed interface UpdateResult {
        class Ok(val rev: Long, val hash: String) : UpdateResult
        data object Rejected : UpdateResult
        data object Unreachable : UpdateResult
        /** Temporary upload/protocol failure: keep the local operation for a later retry. */
        data object Retry : UpdateResult
        /** Deterministic local limit violation: do not replace local rules with the remote state. */
        data object TooLarge : UpdateResult
    }

    private fun query(cmd: String): List<LauncherActivityInfo>? = try {
        ctx.getSystemService(LauncherApps::class.java)?.getActivityList(Identity.IPC_PREFIX + cmd, Process.myUserHandle())
    } catch (_: Throwable) {
        null
    }

    private fun reply(cmd: String): String? =
        query(cmd)?.firstOrNull()?.applicationInfo?.metaData?.getString(Identity.REPLY_META_KEY)

    private fun json(cmd: String): JSONObject? = try { reply(cmd)?.let { JSONObject(it) } } catch (_: Throwable) { null }

    override fun ping(): Ping? {
        val o = json("ping") ?: return null
        if (!o.has("hash")) return null
        return Ping(o.optInt("proto"), o.optInt("schema"), o.optInt("hook"), o.optLong("rev"), o.optString("hash"), o.optJSONObject("health"), o.optLong("loadedAt"), o.optBoolean("removed", false))
    }

    override fun status(): JSONObject? = json("status")

    fun defaultLauncher(userId: Int): String? =
        json("home.get:$userId")?.optString("pkg")?.takeIf { it.isNotEmpty() }

    /** Asks the hook to force-stop the default launcher; true when it accepted (the system starts it again at once). */
    fun restartLauncher(userId: Int): Boolean = json("launcher.restart:$userId")?.optBoolean("ok", false) == true

    /** The hook's removal report; null = unreachable (or an older hook), [RemoveReply.Refused] = nothing was changed. */
    override fun uninstall(): RemoveReply? {
        val o = json("uninstall") ?: return null
        if (o.has("error")) return RemoveReply.Refused
        val ov = o.optJSONObject("overlays")
        val fl = o.optJSONObject("files")
        return RemoveReply.Report(
            RemoveReport(
                settled = o.optBoolean("settled", false),
                overlaysRemoved = ov?.optInt("removed", 0) ?: 0,
                overlaysLeft = ov?.optInt("left", 0) ?: 0,
                overlaysListed = ov?.optBoolean("checked", false) ?: false,
                filesDeleted = fl?.optInt("deleted", 0) ?: 0,
                filesLeft = fl?.optInt("left", 0) ?: 0,
            ),
        )
    }

    sealed interface RemoveReply {
        data object Refused : RemoveReply
        data class Report(val report: RemoveReport) : RemoveReply
    }

    fun log(): List<String> = try {
        val a = json("log")?.optJSONArray("lines")
        if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }
    } catch (_: Throwable) {
        emptyList()
    }

    /** The hook's full state, assembled from bounded pages when it exceeds the legacy reply limit. */
    override fun stateGet(): StateData? {
        val text = reply("state.get") ?: return null
        return try {
            val first = JSONObject(text)
            if (first.has("error")) return null
            if (first.has("schema")) return StateCodec.fromJson(first, strict = false)
            var page = StateTransfer.parsePage(first) ?: return null
            val rev = page.rev
            val hash = page.hash
            val total = page.total
            val assembled = StringBuilder(total)
            while (true) {
                if (page.rev != rev || page.hash != hash || page.total != total || page.offset != assembled.length) return null
                assembled.append(page.chunk)
                if (page.next == -1) break
                val next = reply("state.get:${page.next}:$rev:$hash") ?: return null
                page = StateTransfer.parsePage(JSONObject(next)) ?: return null
            }
            if (assembled.length != total) null else StateCodec.decodeText(assembled.toString(), strict = false)
        } catch (_: Throwable) {
            null
        }
    }

    override fun update(req: Request): UpdateResult {
        val replacement = req.ops.singleOrNull() as? Op.Replace
        if (replacement != null && !StateTransfer.rulesWithinLimit(replacement.data)) return UpdateResult.TooLarge
        val payload = OpCodec.encode(req)
        if (payload.length > Limits.MAX_PAYLOAD_CHARS) {
            return if (replacement != null) updateChunked(payload, req.id) else UpdateResult.TooLarge
        }
        val text = reply("state.update:$payload")
        if (text == null) return if (ping() != null) UpdateResult.Retry else UpdateResult.Unreachable
        return parseFinalResponse(text, req.id)
    }

    private fun updateChunked(payload: String, requestId: String): UpdateResult {
        val parts = StateTransfer.requestParts(payload)?.takeIf { it.size > 1 } ?: return UpdateResult.TooLarge
        val session = UUID.randomUUID().toString()
        for ((index, part) in parts.withIndex()) {
            val current = reply("state.update.part:$session:$index:${parts.size}:$part")
            if (current == null) {
                if (index + 1 < parts.size) return UpdateResult.Retry
                return if (ping() != null) UpdateResult.Retry else UpdateResult.Unreachable
            }
            if (index + 1 == parts.size) return parseFinalResponse(current, requestId)
            val o = try { JSONObject(current) } catch (_: Throwable) { return UpdateResult.Retry }
            if (!o.optBoolean("ok") || o.optString("session") != session || o.optInt("part", -1) != index) {
                return UpdateResult.Retry
            }
        }
        return UpdateResult.Retry
    }

    private fun parseFinalResponse(text: String, requestId: String): UpdateResult = parseHookUpdateResponse(text, requestId)


    fun allUsers(): List<LauncherActivityInfo> = query("all_users").orEmpty()
}

/** A lost reply is ambiguous, never proof of rejection. Applied state with failed side effects must also stay queued. */
internal fun parseHookUpdateResponse(text: String, requestId: String): HookClient.UpdateResult = try {
    val o = JSONObject(text)
    when {
        o.optBoolean("ok") && o.optString("id") == requestId.take(64) ->
            HookClient.UpdateResult.Ok(o.optLong("rev"), o.optString("hash"))
        o.optBoolean("stateApplied") && o.optString("error") == "side_effects" -> HookClient.UpdateResult.Retry
        else -> HookClient.UpdateResult.Rejected
    }
} catch (_: Throwable) {
    HookClient.UpdateResult.Retry
}
