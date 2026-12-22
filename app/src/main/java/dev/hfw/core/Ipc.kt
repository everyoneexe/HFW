package dev.hfw.core

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Binder
import android.os.Build
import android.os.UserHandle
import dev.hfw.BuildConfig
import dev.hfw.Identity
import dev.hfw.state.Canonical
import dev.hfw.state.Diff
import dev.hfw.state.HideCategory
import dev.hfw.state.HideScope as Scope
import dev.hfw.state.Limits
import dev.hfw.state.Op
import dev.hfw.state.OpCodec
import dev.hfw.state.StateCodec
import dev.hfw.state.StateTransfer
import dev.hfw.state.neutralState
import org.json.JSONObject

/**
 * Manager -> system_server commands. One prefix, carried in the package-name argument of getLauncherActivities:
 *
 *   ping | status | log | reload | state.get[:offset:rev:hash] | state.update:<json>
 *   state.update.part:<session>:<index>:<total>:<json chunk> | uninstall | all_users
 *
 * Every command except all_users answers with the manager's own launcher activity whose ApplicationInfo.metaData
 * holds the JSON reply. An empty list means "rejected or unreachable". Protocol changes are additive only.
 */
internal object Ipc {
    const val EXTRA_REPLY = "hfw_reply"
    const val EXTRA_ALL_USERS = "hfw_all_users"

    private const val CMD_UPDATE = "state.update:"

    // Cached launcher resolution — avoids PM queries on the synchronous hook path.
    private val launcherCache = java.util.concurrent.ConcurrentHashMap<Int, Pair<Long, String?>>()
    private const val LAUNCHER_CACHE_TTL_MS = 30_000L
    private const val CMD_UPDATE_PART = "state.update.part:"
    private const val CMD_STATE_GET = "state.get:"
    private val requestAssembler = RequestAssembler()

    private data class PagedState(val rev: Long, val hash: String, val text: String)

    @Volatile
    private var pagedState: PagedState? = null

    /** Runs in the hook's `before`: verifies the caller, executes the command and prepares the rewritten query. */
    fun before(param: HookParam, callingPackage: String?, target: String, user: UserHandle?) {
        val impl = param.thisObject
        // Strictly reject commands from anything but the verified manager
        if (callingPackage != Identity.PACKAGE || !Callers.isSelf(Binder.getCallingUid(), impl)) {
            reject(param)
            return
        }
        val cmd = target.removePrefix(Identity.IPC_PREFIX)
        when {
            cmd == "ping" -> reply(param, ping())
            cmd == "status" -> reply(param, status())
            cmd == "log" -> reply(param, JSONObject().put("lines", HealthLog.logJson(120)).toString())
            cmd.startsWith("home.get:") -> {
                val uid = cmd.removePrefix("home.get:").toIntOrNull()
                if (uid == null || uid < 0 || uid > Limits.MAX_USER_ID) {
                    reject(param)
                } else {
                    // Return cached result to avoid PM queries on the synchronous hook path.
                    val now = android.os.SystemClock.elapsedRealtime()
                    val cached = launcherCache[uid]
                    val pkg = if (cached != null && now - cached.first < LAUNCHER_CACHE_TTL_MS) {
                        cached.second
                    } else {
                        val resolved = resolveLauncher(param.thisObject, uid)
                        launcherCache[uid] = now to resolved
                        resolved
                    }
                    reply(param, JSONObject().put("pkg", pkg ?: "").toString())
                }
            }
            cmd.startsWith("launcher.restart:") -> {
                val uid = cmd.removePrefix("launcher.restart:").toIntOrNull()
                if (uid == null || uid < 0 || uid > Limits.MAX_USER_ID) reject(param) else reply(param, restartLauncher(impl, uid))
            }
            cmd == "reload" -> {
                synchronized(Coordinator.stateMutationLock) {
                    StateStore.load()
                    reply(param, ping())
                }
            }
            cmd == "uninstall" -> {
                try {
                    reply(param, Coordinator.wipeAll(impl, user).toString())
                } finally {
                    resetTransient()
                }
            }
            cmd == "state.get" -> reply(param, stateReply())
            cmd.startsWith(CMD_STATE_GET) -> pagedStateReply(param, cmd.removePrefix(CMD_STATE_GET))
            cmd == "all_users" -> {
                param.setObjectExtra(EXTRA_ALL_USERS, true)
                param.args[1] = null
            }
            cmd.startsWith(CMD_UPDATE_PART) -> updatePart(param, cmd.removePrefix(CMD_UPDATE_PART), user)
            cmd.startsWith(CMD_UPDATE) -> update(param, cmd.removePrefix(CMD_UPDATE), user)
            else -> reject(param)
        }
    }

    fun resetTransient() {
        pagedState = null
        requestAssembler.clear()
    }

    private fun stateReply(): String {
        val snapshot = StateStore.snapshot
        val text = StateCodec.encodeText(snapshot)
        if (text.length <= Limits.MAX_REPLY_CHARS) return text
        val paged = PagedState(snapshot.rev, Canonical.hash(snapshot), text)
        pagedState = paged
        return StateTransfer.statePage(paged.text, paged.rev, paged.hash, 0).toString()
    }

    private fun pagedStateReply(param: HookParam, command: String) {
        if (StateStore.wiped) {
            reject(param)
            return
        }
        val fields = command.split(':', limit = 3)
        val offset = fields.getOrNull(0)?.toIntOrNull()
        val rev = fields.getOrNull(1)?.toLongOrNull()
        val hash = fields.getOrNull(2)
        if (fields.size != 3 || offset == null || rev == null || hash.isNullOrEmpty()) {
            reject(param)
            return
        }
        val cached = pagedState
        val paged = if (cached != null && cached.rev == rev && cached.hash == hash) {
            cached
        } else {
            val snapshot = StateStore.snapshot
            val currentHash = Canonical.hash(snapshot)
            if (snapshot.rev != rev || currentHash != hash) {
                reply(param, JSONObject().put("error", "stale_state").toString())
                return
            }
            PagedState(rev, currentHash, StateCodec.encodeText(snapshot)).also { pagedState = it }
        }
        if (offset !in 0..paged.text.length) {
            reply(param, JSONObject().put("error", "invalid_offset").toString())
            return
        }
        reply(param, StateTransfer.statePage(paged.text, paged.rev, paged.hash, offset).toString())
    }

    private fun updatePart(param: HookParam, payload: String, user: UserHandle?) {
        val fields = payload.split(':', limit = 4)
        if (fields.size != 4) {
            reject(param)
            return
        }
        val session = fields[0]
        val index = fields[1].toIntOrNull() ?: return reject(param)
        val total = fields[2].toIntOrNull() ?: return reject(param)
        val result = requestAssembler.add(Binder.getCallingUid(), session, index, total, fields[3])
        when (result.status) {
            RequestAssembler.Status.PART -> {
                reply(param, JSONObject().put("ok", true).put("session", session).put("part", index).toString())
                Work.schedule(RequestAssembler.STALE_UPLOAD_MS) { requestAssembler.pruneExpired() }
            }
            RequestAssembler.Status.COMPLETE -> update(param, result.payload ?: "", user, Limits.MAX_CHUNKED_PAYLOAD_CHARS)
            RequestAssembler.Status.REJECTED -> reject(param)
        }
    }

    internal fun replaySideEffectsIfUnchanged(u: StateStore.Update, ops: List<Op>): StateStore.Update {
        if (!u.diff.isEmpty || u.refresh.isNotEmpty()) return u
        val after = u.after
        val globalRemovals = u.overlayRemove + after.apps.filterValues { it.iconRev == 0L && it.overlayRev > 0L }.keys
        val userRemovals = u.overlayRemoveUsers + after.icons.flatMap { (uid, rules) ->
            rules.mapNotNull { (pkg, rule) -> if (rule.iconRev == 0L && rule.overlayRev > 0L) uid to pkg else null }
        }
        fun replay(before: dev.hfw.state.StateData, refresh: Set<String> = emptySet(), force: Boolean = false): StateStore.Update =
            StateStore.Update(before, after, Diff.between(before, after), refresh, force, globalRemovals, userRemovals)

        if (ops.any { it is Op.Replace }) return replay(neutralState(), force = true)
        val hasAuto = ops.any { it is Op.Auto }
        var before = if (hasAuto) {
            // Invert only the flags Op.Auto actually changed, so unchanged flags do not
            // create phantom visibility transitions on retry.
            val autoOps = ops.filterIsInstance<Op.Auto>()
            val changedHide = autoOps.any { it.autoHide != null }
            val changedClone = autoOps.any { it.autoHideClone != null }
            val changedCat = autoOps.any { it.autoHideCategories != null }
            after.copy(
                autoHide = if (changedHide) !after.autoHide else after.autoHide,
                autoHideClone = if (changedClone) !after.autoHideClone else after.autoHideClone,
                autoHideCategories = if (changedCat) {
                    if (after.autoHideCategories == 0) HideCategory.ALL else 0
                } else after.autoHideCategories,
            )
        } else {
            u.before
        }
        for (op in ops) {
            val (userId, pkg) = when (op) {
                is Op.Hide -> op.user to op.pkg
                is Op.HideScope -> op.user to op.pkg
                else -> continue
            }
            if (!after.shouldHideScope(pkg, userId, false, Scope.LAUNCHER, 0)) {
                // Recreate the hidden baseline as well: onPackageChanged cannot re-add an unavailable launcher entry.
                val scopes = LinkedHashMap(before.hideScopes[userId].orEmpty())
                scopes[pkg] = Scope.ALL
                before = before.copy(hideScopes = before.hideScopes + (userId to scopes))
            }
        }
        val pkgs = ops.mapNotNull { op ->
            when (op) {
                is Op.Hide -> op.pkg
                is Op.HideScope -> op.pkg
                is Op.Name -> op.pkg
                is Op.Icon -> op.pkg
                is Op.Forget -> op.pkg
                else -> null
            }
        }.toSet()
        return when {
            pkgs.isNotEmpty() -> replay(before, pkgs, force = true)
            hasAuto -> replay(before)
            else -> u
        }
    }

    private fun update(param: HookParam, payload: String, user: UserHandle?, maxChars: Int = Limits.MAX_PAYLOAD_CHARS) {
        synchronized(Coordinator.stateMutationLock) {
            if (!Runtime.canAcceptStateUpdate(StateStore.wiped)) {
                val reason = when {
                    StateStore.wiped -> "module removed"
                    Runtime.retired -> "hook retired"
                    Runtime.acceptingReload -> "hot-reload in progress"
                    else -> "unknown"
                }
                HealthLog.event("update rejected: $reason")
                reject(param)
                return
            }
            val req = OpCodec.decode(payload, maxChars)
            val validChunk = maxChars == Limits.MAX_PAYLOAD_CHARS || req?.ops?.singleOrNull() is Op.Replace
            val validRules = req?.ops?.all { it !is Op.Replace || StateTransfer.rulesWithinLimit(it.data) } == true
            if (req == null || !validChunk || !validRules) {
                HealthLog.event("update rejected: invalid or oversized payload")
                reject(param)
                return
            }
            val u = StateStore.update(req.ops)?.let { replaySideEffectsIfUnchanged(it, req.ops) }
            if (u == null) {
                HealthLog.event("update rejected: limits exceeded or state could not be persisted")
                reject(param)
                return
            }
            val dispatched = Coordinator.afterUpdateAsync(u, param.thisObject, user)
            if (!dispatched) {
                HealthLog.event("update state persisted but side effects could not be queued (rev ${u.after.rev})")
                reply(
                    param,
                    JSONObject()
                        .put("ok", false)
                        .put("error", "side_effects")
                        .put("stateApplied", true)
                        .put("id", req.id)
                        .put("rev", u.after.rev)
                        .put("hash", StateStore.hash())
                        .toString(),
                )
            } else {
                reply(param, JSONObject().put("ok", true).put("id", req.id).put("rev", u.after.rev).put("hash", StateStore.hash()).toString())
            }
        }
    }

    private fun reply(param: HookParam, json: String) {
        param.setObjectExtra(EXTRA_REPLY, json)
        param.args[1] = Identity.PACKAGE // the query now answers with the manager's own launcher entry
    }

    /** A package name that cannot exist: the client gets an empty list, reports failure and reverts. */
    private fun reject(param: HookParam) {
        param.args[1] = Identity.IPC_REJECTED_PACKAGE
    }

    /** Resolves the default launcher for [uid]. Runs PM queries under system identity — call off hot paths. */
    private fun resolveLauncher(impl: Any?, uid: Int): String? = resolveHome(impl, uid)?.packageName

    private fun resolveHome(impl: Any?, uid: Int): ActivityInfo? {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val pm = Runtime.contextOf(impl)?.packageManager ?: return null
        val identity = Binder.clearCallingIdentity()
        return try {
            val resolved = runCatching {
                Runtime.be().callMethod(pm, "resolveActivityAsUser", home, 0, uid) as? android.content.pm.ResolveInfo
            }.getOrNull()
            resolved?.activityInfo ?: runCatching {
                val infos = Runtime.be().callMethod(pm, "queryIntentActivitiesAsUser", home, 0, uid) as? List<*>
                infos?.firstOrNull()?.let {
                    (it as? android.content.pm.ResolveInfo)?.activityInfo
                }
            }.getOrNull()
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    /**
     * Force-stops the default launcher that shows the apps of [requesterId] (the parent's, for a profile). The launcher keeps its own copy of the app list and rebuilds it from the
     * live queries when it starts again, which repairs a list that missed a hide/show signal. The system starts the home
     * app again right away. Runs off the caller's binder transaction so the system identity applies.
     *
     * Not rate limited: only the manager can send this command, and the user expects every tap to work. The limit of one
     * restart per minute applies to the automatic restart.
     */
    private fun restartLauncher(impl: Any?, requesterId: Int): String {
        val uid = LauncherRestart.launcherUserOf(requesterId) { id -> impl?.let { Notifier.profileParentOf(it, id) } }
        val info = resolveHome(impl, uid)
        val pkg = info?.packageName
        val reply = JSONObject().put("pkg", pkg ?: "")
        if (pkg == null || !LauncherRestart.mayForceStop(pkg, info.name)) return reply.put("ok", false).toString()
        val ctx = Runtime.contextOf(impl) ?: return reply.put("ok", false).toString()
        HealthLog.event("restarting launcher $pkg (user $uid)")
        Work.execute {
            runCatching {
                val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE)
                if (am != null) Runtime.be().callMethod(am, "forceStopPackageAsUser", pkg, uid)
            }.onFailure { HealthLog.event("launcher restart failed: ${it.javaClass.simpleName}: ${it.message}") }
            launcherCache.remove(uid)
            launcherCache.remove(requesterId)
        }
        Notifier.clearStale()
        return reply.put("ok", true).toString()
    }

    fun ping(): String = JSONObject().apply {
        put("proto", Identity.PROTOCOL)
        put("schema", Identity.SCHEMA)
        put("hook", BuildConfig.VERSION_CODE)
        put("rev", StateStore.snapshot.rev)
        put("hash", StateStore.hash())
        put("health", HealthLog.hooksJson())
        put("loadedAt", HealthLog.loadedAt)
        put("removed", StateStore.wiped)
    }.toString()

    private fun status(): String = JSONObject(ping()).apply {
        put("sdk", Build.VERSION.SDK_INT)
        put("api", Runtime.apiVersion)
        put("reload", LauncherHook.reloadState())
        put("state", StateStore.loadedFrom)
        put("overlaySupported", Coordinator.overlaysSupported)
        put("overlayBlocked", Coordinator.overlaysBlocked)
        put("overlayLast", Coordinator.overlayLast)
        val (mPresent, mVer, mPending) = Coordinator.moduleStatus()
        put(
            "sepolicy",
            JSONObject()
                .put("present", mPresent)
                .put("version", mVer)
                .put("pendingVersion", mPending),
        )
        Coordinator.lastProbe?.let { p ->
            put(
                "iconProbe",
                JSONObject()
                    .put("state", p.state)
                    .put("cause", p.cause)
                    .put("ts", p.ts)
                    .put("boot", p.boot)
                    .put("enforcing", p.enforcing)
                    .put("detail", p.detail)
                    .put("marker", p.markerPresent)
                    .put("markerVersion", p.markerVersion),
            )
        }
        put("events", HealthLog.eventCount)
        put("explicitHides", StateStore.snapshot.explicitHideCount)
        put("modules", ModuleCache.getDetectedModulePackages().size)
        put("moduleWarmupRejections", ModuleCache.asyncWarmupRejectionCount())
        put("launcherSync", Notifier.launcherSyncJson())
    }.toString()
}
