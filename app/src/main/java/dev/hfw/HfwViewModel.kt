package dev.hfw

import dev.hfw.ui.WhatsNew

import android.app.Application
import android.content.Intent
import android.net.Uri
import dev.hfw.state.LayeredIcon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.hfw.app.AppCatalog
import dev.hfw.data.RemoveState
import dev.hfw.app.BackupManager
import dev.hfw.app.ExportFailure
import dev.hfw.app.ExportResult
import dev.hfw.app.ImportFailure
import dev.hfw.app.ImportResult
import dev.hfw.app.Services
import dev.hfw.app.Syncer
import android.os.Build
import dev.hfw.app.GlyphColor
import dev.hfw.app.IconCodec
import dev.hfw.app.LegacyIconHealth
import dev.hfw.app.PackIconStyler
import dev.hfw.app.PackStyle
import dev.hfw.app.TilePolicy
import dev.hfw.app.IconPackInfo
import dev.hfw.app.IconPlan
import dev.hfw.app.PackApp
import dev.hfw.app.PackMatch
import dev.hfw.app.PackMatcher
import dev.hfw.app.PackPlan
import dev.hfw.data.ActivityEntry
import dev.hfw.data.ActivityKind
import dev.hfw.data.AppFilter
import dev.hfw.data.AppIcon
import dev.hfw.data.AppIcons
import dev.hfw.data.AppItem
import dev.hfw.data.AppProfile
import dev.hfw.data.AppSort
import dev.hfw.data.BulkAction
import dev.hfw.data.Caps
import dev.hfw.data.IconHealth
import dev.hfw.data.IconHealthResolver
import dev.hfw.data.IconProbeInfo
import dev.hfw.data.IconSize
import dev.hfw.data.ThemeMode
import dev.hfw.data.UpdateState
import dev.hfw.data.supported
import dev.hfw.ui.launcherUsersToQuery
import dev.hfw.ui.legacyHookReadyFor
import dev.hfw.state.AppRule
import dev.hfw.state.Op
import dev.hfw.state.Overlay
import dev.hfw.state.Pkg
import dev.hfw.state.StateData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** UI state on top of the real stores: catalog (what is installed), RuleStore (what the user chose), Syncer (what the hook says). */
class HfwViewModel(application: Application) : AndroidViewModel(application) {
    private val sv = Services.get(application)
    private val store = sv.store
    private val syncer = sv.syncer
    private val prefs = sv.prefs

    @Volatile private var entries: List<AppCatalog.Entry> = emptyList()
    @Volatile private var profilesComplete = false
    var apps by mutableStateOf<List<AppItem>>(emptyList()); private set
    var activity by mutableStateOf(prefs.loadActivity()); private set
    var loaded by mutableStateOf(false); private set

    var query by mutableStateOf("")
    var filters by mutableStateOf(setOf<AppFilter>())
    /** Profile chips on the Apps screen (union among themselves, combined with the other filters). */
    var profileFilters by mutableStateOf<Set<AppProfile>>(emptySet()); private set
    /** Profiles that actually have apps on this device, in a stable order. */
    val availableProfiles: List<AppProfile> get() = AppProfile.entries.filter { p -> apps.any { it.profile == p } }
    var refreshing by mutableStateOf(false)

    // A channel, not a shared flow: a message sent before the UI starts collecting (e.g. a failed first load) waits for it instead of being dropped.
    data class Message(val res: Int, val args: Array<out Any> = emptyArray())
    private val _messages = Channel<Message>(Channel.BUFFERED)
    /** String resource ids to show once (snackbar). */
    val messages: Flow<Message> get() = _messages.receiveAsFlow()
    private fun msg(res: Int, vararg args: Any) { _messages.trySend(Message(res, args)) }

    // ---- live status ---------------------------------------------------------------
    var link by mutableStateOf(Syncer.Link.UNKNOWN); private set
    var hookVersion by mutableStateOf(0); private set
    var hookApi by mutableStateOf(0); private set
    var reloadState by mutableStateOf(""); private set
    /** The launcher missed the last hide/show change: its own app list is out of date until it is restarted. */
    var launcherStale by mutableStateOf(false); private set
    var hooksOk by mutableStateOf(0); private set
    /** Epoch ms when the module's hooks were installed in this boot's system_server; 0 when unknown or unreachable. */
    var hookLoadedAt by mutableStateOf(0L); private set
    /** The module was removed from here: the hook is still loaded but inert until the next boot. */
    var hookRemoved by mutableStateOf(false); private set
    var removeState by mutableStateOf<RemoveState>(RemoveState.Idle); private set
    var hooksProblems by mutableStateOf(0); private set
    var overlayBlocked by mutableStateOf(false); private set
    private var overlayLast = 0
    var pending by mutableStateOf(0); private set
    var iconHealth by mutableStateOf(if (Caps.icon) IconHealth.UNKNOWN else IconHealth.UNSUPPORTED); private set
    /** True only while a scoped launcher is reporting through the legacy provider. */
    var legacyIconsActive by mutableStateOf(false); private set
    /** True when the own user's launcher has evidence of an active hook scope, regardless of custom icons. */
    var legacyLauncherScoped by mutableStateOf(false); private set
    /** Launcher health per profile: true while that profile's HOME launcher is reporting through the legacy provider. */
    private var legacyLauncherHealth by mutableStateOf<Map<Int, Boolean>>(emptyMap())
    fun legacyLauncherActive(userId: Int): Boolean = legacyLauncherHealth[userId] == true
    @Volatile private var legacyHeartbeat = LegacyIconHealth.heartbeats.value
    private val legacyHealthMutex = Mutex()
    private var launcherCacheAt = 0L
    private val launcherByUser = mutableMapOf<Int, String?>()
    var iconProbe by mutableStateOf<IconProbeInfo?>(null); private set
    private var sepolicyVersion by mutableStateOf(0)
    private var sepolicyPendingVersion by mutableStateOf(0)
    val activeSepolicyVersion: Int
        get() = sepolicyVersion.takeIf { it > 0 } ?: iconProbe?.takeIf { it.markerPresent }?.markerVersion ?: 0
    /** The SELinux module is known to be installed (running this boot, or installed and waiting for a reboot). Always false below Android 14. */
    val selinuxModuleInstalled: Boolean
        get() = Caps.iconOverlay && (activeSepolicyVersion > 0 || sepolicyPendingVersion > 0)
    val moduleUpdateAvailable: Boolean
        get() = Caps.iconOverlay && link == Syncer.Link.ONLINE &&
            activeSepolicyVersion in 1 until BuildConfig.BUNDLED_MODULE_VERSION &&
            sepolicyPendingVersion < BuildConfig.BUNDLED_MODULE_VERSION
    var updateState by mutableStateOf(UpdateState.UNKNOWN); private set
    private var mismatchSinceMs = 0L
    private var mismatchTimeoutJob: Job? = null

    /** The module needs a reboot (either hot reload failed on API 102 or the device runs API 101 without hot reload). */
    val restartNeeded: Boolean get() = updateState == UpdateState.FAILED || updateState == UpdateState.RESTART_NEEDED

    // ---- settings (persisted) -------------------------------------------------------
    private var _theme by mutableStateOf(prefs.themeMode)
    var themeMode: ThemeMode get() = _theme; set(v) { _theme = v; prefs.themeMode = v }
    private var _dynamic by mutableStateOf(prefs.dynamicColor)
    var dynamicColor: Boolean get() = _dynamic; set(v) { _dynamic = v; prefs.dynamicColor = v }
    private var _amoled by mutableStateOf(prefs.amoled)
    var amoled: Boolean get() = _amoled; set(v) { _amoled = v; prefs.amoled = v }
    private var _palette by mutableStateOf(prefs.palette)
    var palette: Int get() = _palette; set(v) { _palette = v; prefs.palette = v }
    private var _customColor by mutableStateOf(prefs.customColor)
    var customColor: Int get() = _customColor; set(v) { _customColor = v; prefs.customColor = v }
    /** The icon the launcher shows. The package manager's enabled alias is the one truth, nothing is saved beside it. */
    private var _appIcon by mutableStateOf(readCurrentIcon())
    val appIcon: AppIcon get() = _appIcon
    /** The icon picked in the wizard; it is switched on when the app is left, so the wizard's ending is not cut short by a restart. */
    private var _pendingIcon by mutableStateOf(prefs.pendingIcon.let { id -> AppIcons.all.firstOrNull { it.id == id && it.id != _appIcon.id } })
    /** What the person chose: the waiting icon if there is one, otherwise the one the launcher shows. */
    val shownIcon: AppIcon get() = _pendingIcon ?: _appIcon
    private val iconMutex = Mutex()
    private var _reduce by mutableStateOf(prefs.reduceMotion)
    private var _fullNameUnlocked by mutableStateOf(prefs.fullNameUnlocked)
    private var _fullNameOn by mutableStateOf(prefs.fullNameUnlocked && prefs.fullNameOn)
    /** Only until the app is left: the name shows although the switch is off. Never saved. */
    private var fullNameSession by mutableStateOf(false)
    /** The hidden "show full name" setting exists (the title was tapped enough times once). */
    val fullNameUnlocked: Boolean get() = _fullNameUnlocked
    /** The switch: the home title shows the full name, handwritten, every time. */
    var fullNameOn: Boolean
        get() = _fullNameOn
        set(v) {
            _fullNameOn = v
            prefs.fullNameOn = v
            if (!v) fullNameSession = false
        }
    /** What the home title shows right now: the switch, or the one-time reveal of this visit. */
    val fullNameShown: Boolean get() = _fullNameOn || fullNameSession
    /** The title was tapped enough: the setting appears and the name shows for this visit only (the switch stays off). */
    fun revealFullName() {
        if (!_fullNameUnlocked) { _fullNameUnlocked = true; prefs.fullNameUnlocked = true }
        fullNameSession = true
    }
    /** Called when the app is left: a reveal that was not kept with the switch ends here. */
    fun endFullNameSession() { fullNameSession = false }
    var reduceMotion: Boolean get() = _reduce; set(v) { _reduce = v; prefs.reduceMotion = v }
    private var _navStyle by mutableStateOf(prefs.navStyle)
    var navStyle: Int get() = _navStyle; set(v) { _navStyle = v; prefs.navStyle = v }
    private var _scale by mutableStateOf(prefs.uiScale)
    var uiScale: Float get() = _scale; set(v) { _scale = v; prefs.uiScale = v }
    private var _lang by mutableStateOf(prefs.languageTag)
    var languageTag: String get() = _lang; set(v) { _lang = v; prefs.languageTag = v }
    private var _iconSize by mutableStateOf(prefs.iconSize)
    var iconSize: IconSize get() = _iconSize; set(v) { _iconSize = v; prefs.iconSize = v }
    private var _sort by mutableStateOf(prefs.sort)
    var sort: AppSort get() = _sort; set(v) { _sort = v; prefs.sort = v }

    private var _showSystem by mutableStateOf(prefs.showSystemApps)
    /** System apps are not listed unless this is on (the switch in the sort menu). */
    var showSystemApps: Boolean get() = _showSystem; set(v) { _showSystem = v; prefs.showSystemApps = v; syncSystemCategories(); scanCategories() }
    private var _sysWarn by mutableStateOf(prefs.systemWarningAccepted)
    /** True once the user confirmed the risk warning of that switch; cancelling leaves it false, so it is shown again. */
    var systemWarningAccepted: Boolean get() = _sysWarn; set(v) { _sysWarn = v; prefs.systemWarningAccepted = v }

    private var _hideSelfWarning by mutableStateOf(prefs.hideSelfWarning)
    /** "Don't show again" for the warnings about changing or hiding HFW itself. */
    var hideSelfWarning: Boolean get() = _hideSelfWarning; set(v) { _hideSelfWarning = v; prefs.hideSelfWarning = v }

    var autoHideModules: Boolean
        get() { changes; return store.state.autoHide }
        set(v) { apply(listOf(Op.Auto(v, null))) }
    var autoHideClones: Boolean
        get() { changes; return store.state.autoHideClone }
        set(v) { apply(listOf(Op.Auto(null, v))) }
    var hideIntentChooser: Boolean
        get() { changes; return store.state.hideIntentChooser }
        set(v) { apply(listOf(Op.Auto(null, null, hideIntentChooser = v))) }
    var hideShortcuts: Boolean
        get() { changes; return store.state.hideShortcuts }
        set(v) { apply(listOf(Op.Auto(null, null, hideShortcuts = v))) }
    var hideShortcutConfigs: Boolean
        get() { changes; return store.state.hideShortcutConfigs }
        set(v) { apply(listOf(Op.Auto(null, null, hideShortcutConfigs = v))) }
    var hideShareTargets: Boolean
        get() { changes; return store.state.hideShareTargets }
        set(v) { apply(listOf(Op.Auto(null, null, hideShareTargets = v))) }
    var hideWidgets: Boolean
        get() { changes; return store.state.hideWidgets }
        set(v) { apply(listOf(Op.Auto(null, null, hideWidgets = v))) }
    var hideNotifications: Boolean
        get() { changes; return store.state.hideNotifications }
        set(v) { apply(listOf(Op.Auto(null, null, hideNotifications = v))) }
    var hideLauncher: Boolean
        get() { changes; return store.state.hideLauncher }
        set(v) { apply(listOf(Op.Auto(null, null, hideLauncher = v))) }
    var hideSuggestions: Boolean
        get() { changes; return store.state.hideSuggestions }
        set(v) { apply(listOf(Op.Auto(null, null, hideSuggestions = v))) }
    var hideSearch: Boolean
        get() { changes; return store.state.hideSearch }
        set(v) { apply(listOf(Op.Auto(null, null, hideSearch = v))) }
    var autoHideCategories: Int
        get() { changes; return store.state.autoHideCategories }
        set(v) { apply(listOf(Op.Auto(null, null, autoHideCategories = withSystemBit(v)))); scanCategories() }
    var autoRestartLauncher: Boolean
        get() { changes; return store.state.autoRestartLauncher }
        set(v) { apply(listOf(Op.Auto(null, null, autoRestartLauncher = v))) }
    /** True after a hide/show change when auto-restart is off; cleared by manual restart or the next refresh. */
    var launcherNeedsRestart by mutableStateOf(false); private set

    /** Category hiding reaches built-in system apps only while "Show system apps" is on; the hook reads that from this bit. */
    private fun withSystemBit(v: Int): Int = when {
        !dev.hfw.state.HideCategory.active(v) -> 0
        _showSystem -> v or dev.hfw.state.HideCategory.INCLUDE_SYSTEM
        else -> v and dev.hfw.state.HideCategory.INCLUDE_SYSTEM.inv()
    }

    private fun syncSystemCategories() {
        val cur = store.state.autoHideCategories
        val want = withSystemBit(cur)
        if (want != cur) apply(listOf(Op.Auto(null, null, autoHideCategories = want)))
    }

    /** done / total while apps are being sorted into categories through Google Play, otherwise null. */
    var categoryScan by mutableStateOf<Pair<Int, Int>?>(null); private set
    var categoryScanFailed by mutableStateOf(false); private set
    private var scanJob: Job? = null

    /**
     * Sorts apps into categories with Google Play's data (when network access is on) and turns the result into hide or show
     * rules the hook already understands. The hook only knows Android's own category, so where Play disagrees with it the app
     * writes an explicit rule and remembers it ([Prefs.playHides]) to take it back when the choice changes. A rule the person
     * made themselves is never touched.
     */
    private var scanGen = 0

    fun scanCategories() {
        scanJob?.cancel()
        val gen = ++scanGen
        scanJob = viewModelScope.launch {
            try {
                val enabled = store.state.autoHideCategories
                val items = entries.filter { it.pkg != Identity.PACKAGE }
                val play = HashMap<String, Int>()
                categoryScanFailed = false
                if (dev.hfw.state.HideCategory.active(enabled)) {
                    val pkgs = items.map { it.pkg }.distinct()
                    val online = prefs.networkAccess
                    if (online) categoryScan = 0 to pkgs.size
                    try {
                        var done = 0
                        for (chunk in pkgs.chunked(30)) {
                            play.putAll(withContext(Dispatchers.IO) { sv.playCategories.categories(chunk) })
                            done += chunk.size
                            if (online) categoryScan = done to pkgs.size
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        categoryScanFailed = true
                    }
                    // A failed lookup confirms nothing: leave every rule as it is instead of undoing them for lack of data.
                    if (categoryScanFailed) return@launch
                }
                val s = store.state
                val auto = StateData(autoHide = s.autoHide, autoHideClone = s.autoHideClone, autoHideCategories = enabled)
                val tracked = prefs.playHides
                val ops = ArrayList<Op>()
                val next = HashMap<String, Boolean>()
                val observed = HashSet<String>()
                for (e in items) {
                    val key = "${e.userId}:${e.pkg}"
                    observed += key
                    val explicit = s.hide[e.userId]?.get(e.pkg)
                    val owned = explicit != null && explicit == tracked[key]
                    if (explicit != null && !owned) continue // the person's own choice always wins
                    val system = e.categoryMask and dev.hfw.state.HideCategory.SYSTEM_APP
                    // The same decision the hook makes without an explicit rule, so module and profile rules are respected.
                    val local = auto.shouldHide(e.pkg, e.userId, e.isModule, e.categoryMask)
                    val want = auto.shouldHide(e.pkg, e.userId, e.isModule, play[e.pkg]?.let { it or system } ?: e.categoryMask)
                    if (want != local) {
                        if (explicit != want) ops += Op.Hide(e.userId, e.pkg, want)
                        next[key] = want
                    } else if (owned) {
                        ops += Op.Hide(e.userId, e.pkg, null)
                    }
                }
                // Rules of apps this scan did not see (another profile, an incomplete list) keep their owner while they still exist.
                for ((key, hidden) in tracked) {
                    if (key in observed) continue
                    val user = key.substringBefore(':').toIntOrNull() ?: continue
                    if (s.hide[user]?.get(key.substringAfter(':')) == hidden) next[key] = hidden
                }
                if (ops.isEmpty() || apply(ops, fromScan = true)) prefs.playHides = next
            } finally {
                if (gen == scanGen) categoryScan = null
            }
        }
    }

    fun toggleAutoHideCategory(flag: Int) {
        autoHideCategories = store.state.autoHideCategories xor flag
    }

    /** Reading this inside a getter makes Compose recompose when the store changes. */
    private var changes by mutableStateOf(0L)

    init {
        updateLegacyIconHealth()
        viewModelScope.launch(Dispatchers.IO) {
            iconMutex.withLock {
                ensureLauncherAlias()
                resetOwnIconColors() // drop the colour overlay older builds put on the app's own icon
            }
        }
        viewModelScope.launch {
            store.changes.collect {
                changes = it
                scheduleRebuild()
                pending = store.pendingCount
                updateLegacyIconHealth()
                syncSystemCategories()
            }
        }
        viewModelScope.launch { syncer.link.collect { link = it; updateUpdateState(); updateIconHealth() } }
        viewModelScope.launch {
            syncer.ping.collect { p ->
                hookVersion = p?.hook ?: 0
                hooksOk = p?.health?.optInt("ok") ?: 0
                hookLoadedAt = p?.loadedAt ?: 0L
                hookRemoved = p?.removed ?: false
                hooksProblems = p?.health?.optInt("failed") ?: 0 // "missing" optional hooks simply do not exist on this Android version
                updateUpdateState()
            }
        }
        viewModelScope.launch { syncer.hookApi.collect { hookApi = it; updateUpdateState() } }
        viewModelScope.launch { syncer.reload.collect { reloadState = it; updateUpdateState() } }
        viewModelScope.launch { syncer.launcherStale.collect { launcherStale = it } }
        viewModelScope.launch { syncer.hookApps.collect { scheduleRebuild(); updateIconHealth() } }
        viewModelScope.launch { syncer.hookUserApps.collect { scheduleRebuild(); updateIconHealth() } }
        viewModelScope.launch { syncer.overlayBlocked.collect { overlayBlocked = it; updateIconHealth() } }
        viewModelScope.launch { syncer.overlayLast.collect { overlayLast = it; updateIconHealth() } }
        viewModelScope.launch { syncer.iconProbe.collect { iconProbe = it; updateIconHealth() } }
        viewModelScope.launch { syncer.sepolicyVersion.collect { sepolicyVersion = it; updateIconHealth() } }
        viewModelScope.launch { syncer.sepolicyPendingVersion.collect { sepolicyPendingVersion = it; updateIconHealth() } }
        viewModelScope.launch { LegacyIconHealth.heartbeats.collect { legacyHeartbeat = it; updateLegacyIconHealth() } }
        viewModelScope.launch { while (true) { delay(15_000L); updateLegacyIconHealth() } }
        viewModelScope.launch { syncer.reverted.collect { if (it > 0) msg(R.string.msg_reverted) } }
        refresh()
    }

    /** An installed module update waits for a reboot. A first install that is still blocked has its own state, [IconHealth.REBOOT_NEEDED]. */
    val moduleRebootPending: Boolean
        get() = Caps.iconOverlay && link == Syncer.Link.ONLINE && iconHealth != IconHealth.REBOOT_NEEDED &&
            IconHealthResolver.moduleRebootPending(sepolicyPendingVersion, activeSepolicyVersion)

    /** Actual current-launcher evidence for the profile(s) an icon picker would change, even before their first icon. */
    fun legacyHookActiveFor(userIds: Set<Int>): Boolean =
        Caps.legacyIconHooks && legacyHookReadyFor(userIds, legacyLauncherHealth)

    /** HOME resolution is binder IPC and PackageManager work: compute off the main thread, publish on it. */
    private fun updateLegacyIconHealth() {
        if (!Caps.legacyIconHooks) {
            legacyIconsActive = false
            legacyLauncherScoped = false
            legacyLauncherHealth = emptyMap()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            legacyHealthMutex.withLock {
                val (aggregate, perUser) = computeLegacyIconHealth()
                val ownUser = android.os.Process.myUid() / 100_000
                val scoped = perUser[ownUser] == true
                withContext(Dispatchers.Main) {
                    legacyIconsActive = aggregate
                    legacyLauncherScoped = scoped
                    legacyLauncherHealth = perUser
                }
            }
        }
    }

    private fun computeLegacyIconHealth(): Pair<Boolean, Map<Int, Boolean>> {
        val now = android.os.SystemClock.elapsedRealtime()
        val ownUser = android.os.Process.myUid() / 100_000
        val heartbeats = legacyHeartbeat
        val current = entries
        val users = current.map { it.userId }.toSet() + ownUser
        val cacheExpired = launcherCacheAt == 0L || now - launcherCacheAt >= 30_000L
        val queryUsers = LegacyIconHealth.requiredLauncherQueries(users, launcherByUser.keys, cacheExpired)
        for (uid in queryUsers) {
            launcherByUser[uid] = sv.client.defaultLauncher(uid)
        }
        if (cacheExpired) launcherCacheAt = now
        val currentLauncher = launcherByUser[ownUser] ?: runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            getApplication<Application>().packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()
        val perUser = LinkedHashMap<Int, Boolean>()
        for (uid in users) {
            perUser[uid] = if (uid == ownUser) {
                LegacyIconHealth.isLauncherActive(heartbeats, currentLauncher, ownUser, now)
            } else {
                LegacyIconHealth.isProfileIconActive(
                    heartbeats = heartbeats,
                    profileUser = uid,
                    profileLauncher = launcherByUser[uid],
                    parentUser = ownUser,
                    parentLauncher = currentLauncher,
                    now = now,
                )
            }
        }
        val ownNeedsIcons = current.any { item ->
            item.userId == ownUser && (store.state.iconRuleOf(item.pkg, ownUser)?.iconRev ?: 0L) > 0L
        }
        val mainActive = !ownNeedsIcons || perUser[ownUser] == true
        val secondaryReady = current.filter { it.userId != ownUser }.all { item ->
            (store.state.iconRuleOf(item.pkg, item.userId)?.iconRev ?: 0L) <= 0L || perUser[item.userId] == true
        }
        return (mainActive && secondaryReady) to perUser
    }

    private fun updateIconHealth() {
        iconHealth = if (Caps.legacyIconHooks) {
            // The launcher is outside system_server, so the overlay probe cannot prove whether its scope is active.
            IconHealth.UNKNOWN
        } else {
            IconHealthResolver.resolve(
                supported = Caps.iconOverlay,
                online = link == Syncer.Link.ONLINE,
                probe = iconProbe,
                installedThisBoot = sepolicyPendingVersion > 0,
            )
        }
    }

    private fun updateUpdateState() {
        val next = when {
            link != Syncer.Link.ONLINE || hookVersion == 0 -> {
                mismatchSinceMs = 0L
                UpdateState.UNKNOWN
            }
            hookVersion == BuildConfig.VERSION_CODE && reloadState != "failed" -> {
                mismatchSinceMs = 0L
                UpdateState.CURRENT
            }
            reloadState == "reloading" -> {
                mismatchSinceMs = 0L
                UpdateState.APPLYING
            }
            reloadState == "failed" -> {
                mismatchSinceMs = 0L
                UpdateState.FAILED
            }
            hookApi in 1..101 && reloadState != "ok" -> {
                mismatchSinceMs = 0L
                UpdateState.RESTART_NEEDED
            }
            else -> {
                val now = android.os.SystemClock.elapsedRealtime()
                if (mismatchSinceMs == 0L) mismatchSinceMs = now
                if (now - mismatchSinceMs < 10_000L) UpdateState.APPLYING else UpdateState.FAILED
            }
        }
        updateState = next
        val shouldPoll = next == UpdateState.APPLYING || (reloadState == "reloading" && link != Syncer.Link.ONLINE)
        if (shouldPoll) {
            if (mismatchTimeoutJob?.isActive != true) {
                mismatchTimeoutJob = viewModelScope.launch {
                    val startedAt = android.os.SystemClock.elapsedRealtime()
                    while (updateState == UpdateState.APPLYING || (reloadState == "reloading" && link != Syncer.Link.ONLINE)) {
                        if (android.os.SystemClock.elapsedRealtime() - startedAt > 20_000L && updateState != UpdateState.APPLYING) break
                        delay(1_500L)
                        syncer.syncAsync()
                        updateUpdateState()
                    }
                }
            }
        } else {
            mismatchTimeoutJob?.cancel()
            mismatchTimeoutJob = null
        }
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    coroutineScope {
                        val syncJob = async { syncer.sync() }
                        val r = sv.catalog.load()
                        syncJob.await()
                        entries = r.entries
                        profilesComplete = r.profilesComplete
                        forgetStale(r)
                    }
                }
                rebuild()
                updateLegacyIconHealth()
                loaded = true
                scanCategories()
            } catch (_: Throwable) {
                // Keep the UI responsive and say so: without this the first load would stay on the loading state for good.
                msg(R.string.msg_refresh_failed)
                loaded = true
            } finally {
                refreshing = false
            }
        }
    }

    /** Rules of packages that are gone everywhere: the hook already forgot them, so the local copy must too. */
    private fun forgetStale(r: AppCatalog.Result) {
        if (!r.inventoryOk || !r.profilesComplete) return
        val ownUser = android.os.Process.myUid() / 100_000
        val present = r.entries.map { it.pkg }.toSet()
        val s = store.state
        // Secondary-profile headless packages are invisible to AppCatalog/isInstalledHere; keep packages with secondary-profile rules.
        // Also keep packages that exist only in a secondary profile's catalog entry (even with only a global rule).
        val secondaryProfilePkgs = HashSet<String>().apply {
            // Packages that have entries in secondary profiles' catalog
            for (e in r.entries) if (e.userId != ownUser) add(e.pkg)
            for ((uid, m) in s.labels) if (uid != ownUser) addAll(m.keys)
            for ((uid, m) in s.icons) {
                if (uid != ownUser) {
                    addAll(m.filter { (pkg, rule) ->
                        rule.iconRev > 0L || (rule.changedAt > 0L && (s.apps[pkg]?.iconRev ?: 0L) > 0L)
                    }.keys)
                }
            }
            for ((uid, m) in s.hide) if (uid != ownUser) addAll(m.keys)
            for ((uid, m) in s.hideScopes) if (uid != ownUser) addAll(m.keys)
        }
        val known = s.apps.keys +
            s.labels[ownUser]?.keys.orEmpty() +
            s.icons[ownUser]?.keys.orEmpty() +
            s.hide[ownUser]?.keys.orEmpty() +
            s.hideScopes[ownUser]?.keys.orEmpty()
        val stale = known.filter { it !in present && it !in secondaryProfilePkgs && !sv.catalog.isInstalledHere(it) }
        if (stale.isNotEmpty()) store.apply(stale.map { Op.Forget(it) })
    }

    private var rebuildJob: Job? = null

    /** Coalesces rapid-fire flow emissions into a single rebuild, avoiding redundant list allocations. */
    private fun scheduleRebuild() {
        rebuildJob?.cancel()
        rebuildJob = viewModelScope.launch {
            delay(50)
            rebuild()
        }
    }

    private fun rebuild() {
        val s: StateData = store.state
        val hook = syncer.hookApps.value
        val hookUsers = syncer.hookUserApps.value
        inventoryGen++
        apps = entries.map { e ->
            val rule: AppRule? = s.iconRuleOf(e.pkg, e.userId)
            val customLabel = s.labelOf(e.pkg, e.userId)
            val want = rule?.iconRev ?: 0L
            val h = hookUsers[e.userId]?.get(e.pkg) ?: hook[e.pkg]
            val isHidden = Caps.hide && s.effectiveHideMask(e.pkg, e.userId, e.isModule, e.categoryMask) != 0
            AppItem(
                userId = e.userId, pkg = e.pkg, label = e.label, sizeMb = e.sizeMb,
                installedAt = e.installedAt, updatedAt = e.updatedAt, version = e.version,
                profile = e.profile, isSystem = e.isSystem, isModule = e.isModule, categoryMask = e.categoryMask,
                customLabel = customLabel,
                iconRev = if (Caps.icon) want else 0L,
                iconStatus = when {
                    !Caps.iconOverlay -> Overlay.NONE
                    h != null && (h.overlayStatus == Overlay.FAILED || h.overlayStatus == Overlay.BLOCKED) -> h.overlayStatus
                    want > 0 && h != null && h.overlayRev == want -> h.overlayStatus
                    want > 0 && h != null && h.overlayStatus != Overlay.OK -> h.overlayStatus
                    else -> Overlay.NONE
                },
                hidden = isHidden,
                lookProtected = Pkg.isProtectedForLook(e.pkg),
                modified = customLabel != null || (Caps.icon && want > 0) || isHidden ||
                    (Caps.hide && (s.hide[e.userId]?.containsKey(e.pkg) == true || s.hideScopes[e.userId]?.containsKey(e.pkg) == true)),
                iconToken = (if (Caps.icon) want else 0L) * 31 + (h?.overlayRev ?: 0L) * 7 + (h?.overlayStatus ?: 0),
            )
        }
    }

    // ---- derived lists ---------------------------------------------------------------
    fun filteredApps(): List<AppItem> {
        val q = query.trim()
        var list: List<AppItem> = if (showSystemApps) apps else apps.filter { !it.isSystem }
        if (q.isNotEmpty()) {
            list = list.filter {
                it.label.contains(q, ignoreCase = true) || it.pkg.contains(q, ignoreCase = true) ||
                    (it.customLabel?.contains(q, ignoreCase = true) == true)
            }
        }
        val f = filters
        if (f.isNotEmpty()) {
            list = list.filter { a ->
                (AppFilter.ICON_CHANGED in f && a.iconChanged) || (AppFilter.RENAMED in f && a.renamed) || (AppFilter.HIDDEN in f && a.hidden)
            }
        }
        val pf = profileFilters
        if (pf.isNotEmpty()) list = list.filter { it.profile in pf }
        val byName = compareBy<AppItem, String>(String.CASE_INSENSITIVE_ORDER) { it.displayLabel }
        return when (sort) {
            AppSort.CHANGED_FIRST -> list.sortedWith(compareByDescending<AppItem> { it.modified }.then(byName))
            AppSort.NAME_ASC -> list.sortedWith(byName)
            AppSort.NAME_DESC -> list.sortedWith(byName).reversed()
            AppSort.SIZE_ASC -> list.sortedBy { it.sizeMb }
            AppSort.SIZE_DESC -> list.sortedByDescending { it.sizeMb }
            AppSort.INSTALLED_NEWEST -> list.sortedByDescending { it.installedAt }
            AppSort.UPDATED_NEWEST -> list.sortedByDescending { it.updatedAt }
        }
    }

    fun find(key: String): AppItem? = apps.firstOrNull { it.key == key }

    fun visibleActivity(): List<ActivityEntry> = activity.filter {
        when (it.kind) {
            ActivityKind.HIDDEN, ActivityKind.UNHIDDEN -> Caps.hide
            ActivityKind.ICON_CHANGED -> Caps.icon
            else -> true
        }
    }

    // counts for the Home tiles (one number per package for name/icon, per profile entry for hidden)
    val hiddenCount: Int get() = apps.count { it.hidden }
    val renamedCount: Int get() = apps.count { it.renamed }
    val iconCount: Int get() = apps.count { it.iconChanged }

    // ---- multi-select (Apps tab) ------------------------------------------------------
    /** Item keys (user:package) of the selected apps. Not empty = selection mode. */
    var selection by mutableStateOf<Set<String>>(emptySet()); private set
    /** Keys of the apps currently listed in the Apps tab (what "select all" selects); set by that screen. */
    var selectableKeys by mutableStateOf<List<String>>(emptyList())
    val selecting: Boolean get() = selection.isNotEmpty()
    fun toggleSelect(key: String) { selection = if (key in selection) selection - key else selection + key }
    fun selectAll(keys: Collection<String>) { selection = keys.toSet() }
    fun clearSelection() { selection = emptySet() }

    /**
     * Ends a bulk icon change: launchers pick up many new icons much faster after a restart. The hook runs it after the
     * icon work queued before it. A change to a single app never restarts the launcher.
     */
    private fun restartOp(users: Set<Int>) = Op.Refresh(emptyList(), force = false, restart = true, restartUsers = users)

    /** [changed]: "user:package" keys of the icons that were changed. */
    private fun restartAfterBulkIcons(changed: Collection<String>) {
        if (changed.size <= 1) return
        val users = changed.mapNotNullTo(LinkedHashSet()) { it.substringBefore(':').toIntOrNull() }
        if (apply(listOf(restartOp(users)))) launcherNeedsRestart = false
    }

    /** Applies [action] to every selected app (each in its own profile) as ONE batch, then leaves selection mode. */
    fun bulk(action: BulkAction) {
        val items = selection.mapNotNull { find(it) }
        val s = store.state
        val auto = StateData(autoHide = s.autoHide, autoHideClone = s.autoHideClone, autoHideCategories = s.autoHideCategories)
        val ops = ArrayList<Op>()
        val extraIcons = ArrayList<Pair<String, ByteArray>>()
        val touched = ArrayList<Pair<ActivityKind, AppItem>>()
        val resetNamePkgs = HashSet<String>()
        val resetIconPkgs = HashSet<String>()
        val usersByPkg = items.groupBy { it.pkg }.mapValues { (_, list) -> list.map { it.userId }.toSet() }
        for (it in items) {
            val before = ops.size
            when (action) {
                BulkAction.RESET_ALL -> {
                    if (Caps.hide) { ops += Op.Hide(it.userId, it.pkg, null); ops += Op.HideScope(it.userId, it.pkg, null) }
                    if (!it.lookProtected) {
                        if (it.renamed && resetNamePkgs.add(it.pkg)) addNameResetOps(it.pkg, usersByPkg[it.pkg].orEmpty(), ops)
                        if (Caps.icon && it.iconChanged && resetIconPkgs.add(it.pkg)) addIconResetOps(it.pkg, usersByPkg[it.pkg].orEmpty(), ops, extraIcons)
                    }
                }
                BulkAction.RESET_NAME -> if (!it.lookProtected && it.renamed && resetNamePkgs.add(it.pkg)) {
                    addNameResetOps(it.pkg, usersByPkg[it.pkg].orEmpty(), ops)
                }
                BulkAction.RESET_ICON -> if (Caps.icon && !it.lookProtected && it.iconChanged && resetIconPkgs.add(it.pkg)) {
                    addIconResetOps(it.pkg, usersByPkg[it.pkg].orEmpty(), ops, extraIcons)
                }
                BulkAction.HIDE, BulkAction.SHOW -> if (Caps.hide && it.pkg != Identity.PACKAGE) {
                    val hide = action == BulkAction.HIDE
                    ops += Op.Hide(it.userId, it.pkg, if (hide == auto.shouldHide(it.pkg, it.userId, it.isModule, it.categoryMask)) null else hide)
                    ops += Op.HideScope(it.userId, it.pkg, null)
                }
            }
            if (ops.size > before) {
                touched += when (action) {
                    BulkAction.HIDE -> ActivityKind.HIDDEN
                    BulkAction.SHOW -> ActivityKind.UNHIDDEN
                    else -> ActivityKind.RESET
                } to it
            }
        }
        val changes = ops.distinct()
        clearSelection()
        if (changes.isEmpty()) { msg(R.string.msg_bulk_nothing); return }
        val restart = resetIconPkgs.size > 1
        val batch = if (restart) changes + restartOp(resetIconPkgs.flatMapTo(LinkedHashSet()) { usersByPkg[it].orEmpty() }) else changes
        if (apply(batch, extraIcons = extraIcons)) {
            if (action == BulkAction.RESET_ICON || action == BulkAction.RESET_ALL) untagPackIcons(items)
            touched.take(5).forEach { (kind, item) -> log(kind, item) }
            if (restart) launcherNeedsRestart = false
            if ((action == BulkAction.HIDE || action == BulkAction.SHOW) && !store.state.autoRestartLauncher) launcherNeedsRestart = true
            msg(R.string.msg_bulk_done)
        }
    }

    /** Other profiles of the same package, this one included (used by the detail screen's profile switcher). */
    fun siblings(item: AppItem): List<AppItem> = apps.filter { it.pkg == item.pkg }.sortedBy { it.userId }

    // ---- actions ---------------------------------------------------------------------
    fun toggleFilter(filter: AppFilter) {
        filters = if (filter in filters) filters - filter else filters + filter
        filters = filters.filter { it.supported() }.toSet()
    }

    fun toggleProfileFilter(profile: AppProfile) {
        profileFilters = if (profile in profileFilters) profileFilters - profile else profileFilters + profile
    }

    fun clearFilters() { filters = emptySet(); profileFilters = emptySet() }

    private fun log(kind: ActivityKind, item: AppItem) {
        activity = (listOf(ActivityEntry(kind, item.pkg, item.displayLabel, System.currentTimeMillis(), item.key)) + activity).take(20)
        prefs.saveActivity(activity)
    }

    private fun apply(
        ops: List<Op>,
        icon: Pair<String, ByteArray>? = null,
        extraIcons: List<Pair<String, ByteArray>> = emptyList(),
        fromScan: Boolean = false,
    ): Boolean {
        val ok = store.apply(ops, icon, extraIcons)
        if (!ok) msg(R.string.msg_save_failed) else syncer.syncAsync()
        if (ok && !fromScan) {
            // A hide or show the person asks for is theirs from now on, even where it matches what a category scan wrote.
            val own = prefs.playHides
            if (own.isNotEmpty()) {
                val mine = ops.filterIsInstance<Op.Hide>().map { "${it.user}:${it.pkg}" }.filter { it in own }
                if (mine.isNotEmpty()) prefs.playHides = own - mine.toSet()
            }
        }
        return ok
    }

    fun setHidden(item: AppItem, hidden: Boolean) {
        val s = store.state
        val default = StateData(autoHide = s.autoHide, autoHideClone = s.autoHideClone, autoHideCategories = s.autoHideCategories)
            .shouldHide(item.pkg, item.userId, item.isModule, item.categoryMask)
        if (apply(listOf(Op.Hide(item.userId, item.pkg, if (hidden == default) null else hidden), Op.HideScope(item.userId, item.pkg, null)))) {
            log(if (hidden) ActivityKind.HIDDEN else ActivityKind.UNHIDDEN, item)
            if (!store.state.autoRestartLauncher) launcherNeedsRestart = true
        }
    }

    fun hideScopeOf(item: AppItem): Int {
        changes
        return store.state.effectiveHideMask(item.pkg, item.userId, item.isModule, item.categoryMask)
    }

    fun hasCustomHideScope(item: AppItem): Boolean {
        changes
        return store.state.hideScopes[item.userId]?.containsKey(item.pkg) == true
    }

    fun setHideScope(item: AppItem, mask: Int?) {
        if (apply(listOf(Op.HideScope(item.userId, item.pkg, mask)))) {
            if (!store.state.autoRestartLauncher) launcherNeedsRestart = true
        }
    }

    fun toggleHideScope(item: AppItem, flag: Int) {
        val current = store.state.effectiveHideMask(item.pkg, item.userId, item.isModule, item.categoryMask)
        setHideScope(item, current xor flag)
    }

    private fun addNameResetOps(pkg: String, targetUsers: Set<Int>, ops: MutableList<Op>) {
        val s = store.state
        for (uid in targetUsers) ops.add(Op.Name(pkg, null, uid))
        val legacyLabel = s.apps[pkg]?.label ?: return
        for (otherUser in entries.asSequence().filter { it.pkg == pkg && it.userId !in targetUsers }.map { it.userId }.distinct()) {
            if (s.labels[otherUser]?.containsKey(pkg) != true) {
                ops.add(Op.Name(pkg, legacyLabel, otherUser))
            }
        }
        ops.add(Op.Name(pkg, null, null))
    }

    private fun addIconResetOps(
        pkg: String,
        targetUsers: Set<Int>,
        ops: MutableList<Op>,
        extraIcons: MutableList<Pair<String, ByteArray>>,
    ) {
        val s = store.state
        for (uid in targetUsers) ops.add(Op.Icon(pkg, 0L, uid))
        val hasLegacyIcon = (s.apps[pkg]?.iconRev ?: 0L) > 0L
        if (!hasLegacyIcon || !profilesComplete) return
        val otherUsers = entries.asSequence()
            .filter { it.pkg == pkg && it.userId !in targetUsers }
            .map { it.userId }
            .distinct()
            // Missing rules and removal-only ledgers inherit the legacy global icon; timestamped resets do not.
            .filter {
                val rule = s.icons[it]?.get(pkg)
                rule == null || (rule.iconRev <= 0L && rule.changedAt <= 0L)
            }
            .toList()
        if (otherUsers.isNotEmpty()) {
            // If the legacy file is gone there is nothing to hand to the other profiles, but the legacy rule must still be cleared below.
            val legacyBytes = store.iconBytes(pkg)?.first
            if (legacyBytes != null) {
                for (otherUser in otherUsers) {
                    val rev = store.nextIconRev(pkg, otherUser)
                    ops.add(Op.Icon(pkg, rev, otherUser))
                    extraIcons.add("$otherUser:$pkg" to legacyBytes)
                }
            }
        }
        ops.add(Op.Icon(pkg, 0L, null))
    }

    private fun targets(item: AppItem, allProfiles: Boolean): List<AppItem> = if (allProfiles) siblings(item) else listOf(item)

    fun setCustomLabel(item: AppItem, label: String?, allProfiles: Boolean = false) {
        val clean = label?.trim()?.takeIf { it.isNotEmpty() }
        val ops = ArrayList<Op>(4)
        val list = targets(item, allProfiles)
        if (clean == null) {
            addNameResetOps(item.pkg, list.map { it.userId }.toSet(), ops)
        } else {
            for (t in list) ops.add(Op.Name(t.pkg, clean, t.userId))
        }
        if (apply(ops.distinct())) log(if (clean == null) ActivityKind.RESET else ActivityKind.RENAMED, item)
    }

    fun setIconFromUri(item: AppItem, uri: Uri, allProfiles: Boolean = false) {
        val list = targets(item, allProfiles)
        viewModelScope.launch {
            // Decoding, writing the icon files and persisting the rules are all disk work: keep them off the main thread.
            // true = applied, false = refused (apply reported it), null = the image could not be read.
            val applied = withContext(Dispatchers.IO) {
                val bmp = IconCodec.decodeSampled({ getApplication<Application>().contentResolver.openInputStream(uri) })
                val png = bmp?.let { IconCodec.encodePng(it, prefs.iconSize.px) } ?: return@withContext null
                // One batch for every profile: either all of them change or none does (and the hook is told once).
                val ops = ArrayList<Op>()
                val icons = ArrayList<Pair<String, ByteArray>>()
                for (t in list) {
                    ops.add(Op.Icon(t.pkg, store.nextIconRev(t.pkg, t.userId), t.userId))
                    icons.add("${t.userId}:${t.pkg}" to png)
                }
                apply(ops, extraIcons = icons)
            }
            when (applied) {
                null -> msg(R.string.msg_icon_unreadable)
                true -> {
                    untagPackIcons(list)
                    log(ActivityKind.ICON_CHANGED, item)
                    watchOverlay()
                }
                false -> Unit
            }
        }
    }

    /** Reads icon packs for the Change icon sheet. */
    val iconPackRepo = dev.hfw.app.IconPackRepo(application)

    /** The icon an app wears now, split into the sheet's rows, so changing one row does not start from nothing. */
    class CurrentIcon(val flat: Uri, val layered: Boolean, val fg: Uri?, val bg: Uri?, val bgColor: Int?, val mono: Uri?)

    /** The icon a pack would give an app, split into the sheet's rows, for an app that has no icon of its own change yet. */
    suspend fun packIconFor(pack: String, drawable: String): CurrentIcon? = withContext(Dispatchers.IO) {
        try {
            val f = iconPackRepo.export(pack, drawable) ?: return@withContext null
            val flat = f.flat ?: f.foreground ?: return@withContext null
            CurrentIcon(flat, f.flat == null, f.foreground, f.background, f.backgroundColor, f.monochrome)
        } catch (_: Throwable) { null }
    }

    suspend fun currentIcon(item: AppItem): CurrentIcon? = withContext(Dispatchers.IO) {
        try {
            val bytes = (store.iconBytes(item.pkg, item.userId) ?: store.iconBytes(item.pkg))?.first ?: return@withContext null
            val dir = java.io.File(getApplication<Application>().cacheDir, "iconcur").apply { mkdirs() }
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 10 * 60_000L }?.forEach { it.delete() }
            val stamp = System.nanoTime()
            fun save(b: ByteArray?, part: String): Uri? {
                b ?: return null
                val f = java.io.File(dir, "${stamp}_$part.png")
                f.writeBytes(b)
                return Uri.fromFile(f)
            }
            val layers = LayeredIcon.read(bytes)
            CurrentIcon(
                flat = save(bytes, "flat") ?: return@withContext null,
                layered = layers != null,
                fg = save(layers?.fg, "fg"),
                bg = if (layers?.bgColor == null) save(layers?.bg, "bg") else null,
                bgColor = layers?.bgColor,
                mono = save(layers?.mono, "mono"),
            )
        } catch (_: Throwable) { null }
    }

    // ---- icon packs: default pack, fallbacks, bulk apply --------------------------------------------------------

    var defaultPack by mutableStateOf(prefs.defaultPack); private set
    var fallbackPacks by mutableStateOf(prefs.fallbackPacks); private set
    var manualPacks by mutableStateOf(prefs.manualPacks); private set
    init { iconPackRepo.manualPacks = manualPacks }
    var packStyle by mutableStateOf(prefs.packStyle); private set
    var packStyleColor by mutableStateOf(prefs.packStyleColor); private set

    var packTilePolicy by mutableStateOf(prefs.packTilePolicy); private set
    fun choosePackTilePolicy(p: TilePolicy) { packTilePolicy = p; prefs.packTilePolicy = p }

    fun choosePackStyle(style: PackStyle) { packStyle = style; prefs.packStyle = style }
    fun choosePackStyleColor(color: Int) { packStyleColor = color; prefs.packStyleColor = color }

    private val packEncoder = dev.hfw.app.PackIconEncoder(application, iconPackRepo)

    /** Where the "is there a newer release?" check stands. */
    sealed interface AppUpdate {
        data object Idle : AppUpdate
        data object Checking : AppUpdate
        data object UpToDate : AppUpdate
        data object Failed : AppUpdate
        class Downloading(val percent: Int) : AppUpdate
        class Available(val tag: String, val url: String) : AppUpdate
    }

    /** Master switch for everything that talks to the internet. Off until the person turns it on. */
    var networkAccess by mutableStateOf(prefs.networkAccess); private set
    fun chooseNetworkAccess(on: Boolean) {
        networkAccess = on
        prefs.networkAccess = on
        if (!on) stopNetworkWork()
        if (on && updateCheck) checkForUpdate(auto = true)
        scanCategories()
    }

    private fun stopNetworkWork() {
        // Turning access off stops what is already running: a download, an update lookup and a category lookup.
        updateJob?.cancel()
        scanJob?.cancel()
        categoryScan = null
        if (appUpdate is AppUpdate.Checking || appUpdate is AppUpdate.Downloading) appUpdate = AppUpdate.Idle
    }

    var updateCheck by mutableStateOf(prefs.updateCheck); private set
    var appUpdate by mutableStateOf<AppUpdate>(
        prefs.updateFound.split('\t').takeIf { it.size == 2 && dev.hfw.app.Versions.parse(it[0])?.let { t -> dev.hfw.app.Versions.parse(BuildConfig.VERSION_NAME)?.let { c -> dev.hfw.app.Versions.isNewer(t, c) } } == true }
            ?.let { AppUpdate.Available(it[0], it[1]) } ?: AppUpdate.Idle,
    ); private set

    fun chooseUpdateCheck(on: Boolean) {
        updateCheck = on
        prefs.updateCheck = on
        if (on) checkForUpdate()
    }

    /** True on a fresh install until the setup wizard is finished or skipped. Installs that already have rules never see it. */
    var setupPending by mutableStateOf(SETUP_DEMO || (!prefs.setupDone && store.isPristine())); private set

    /** True when the app's own package is hidden by an explicit choice. */
    val selfHidden: Boolean
        get() = store.state.hide[android.os.Process.myUid() / 100_000]?.get(Identity.PACKAGE) == true

    /** The "What's new" window: after an update, once. Never while the wizard is due (it marks the release as seen). */
    var whatsNewOpen by mutableStateOf(!setupPending && (WHATS_NEW_DEMO || (WhatsNew.current != null && prefs.whatsNewSeenVersion != BuildConfig.VERSION_NAME))); private set

    fun dismissWhatsNew() {
        whatsNewOpen = false
        markWhatsNewSeen()
    }

    private fun markWhatsNewSeen() {
        // The write is synchronous (commit), so it runs off the UI thread.
        if (!WHATS_NEW_DEMO) viewModelScope.launch(Dispatchers.IO) { prefs.whatsNewSeenVersion = BuildConfig.VERSION_NAME }
    }

    /** True while the wizard runs again from Settings: it starts from the current settings and the Internet page keeps the current answer. */
    var setupReplay by mutableStateOf(false); private set

    /** Settings entry: plays the wizard again. Not in demo mode, where the wizard already runs on every launch. */
    fun replaySetup() {
        if (SETUP_DEMO) return
        setupReplay = true
        setupPending = true
    }

    // Demo only: the wizard shows theme choices without saving them.
    private var demoThemeMode by mutableStateOf<ThemeMode?>(if (SETUP_DEMO) ThemeMode.SYSTEM else null)
    private var demoDynamicColor by mutableStateOf<Boolean?>(if (SETUP_DEMO) true else null)
    val shownThemeMode: ThemeMode get() = demoThemeMode ?: themeMode
    val shownDynamicColor: Boolean get() = demoDynamicColor ?: dynamicColor
    fun chooseSetupTheme(mode: ThemeMode) { if (SETUP_DEMO) demoThemeMode = mode else themeMode = mode }
    fun chooseSetupDynamic(on: Boolean) { if (SETUP_DEMO) demoDynamicColor = on else dynamicColor = on }
    private var demoPalette by mutableStateOf<Int?>(if (SETUP_DEMO) 0 else null)
    private var demoCustomColor by mutableStateOf<Int?>(if (SETUP_DEMO) 0xFF4F7CAC.toInt() else null)
    private var demoAmoled by mutableStateOf<Boolean?>(if (SETUP_DEMO) true else null)
    val shownPalette: Int get() = demoPalette ?: palette
    val shownCustomColor: Int get() = demoCustomColor ?: customColor
    val shownAmoled: Boolean get() = demoAmoled ?: amoled
    /** Like the Settings palette row: picking a palette turns the system colours off. */
    fun chooseSetupPalette(index: Int) {
        if (SETUP_DEMO) { demoPalette = index; demoDynamicColor = false } else { palette = index; dynamicColor = false }
    }
    fun chooseSetupCustom(color: Int) {
        val custom = dev.hfw.ui.theme.Palettes.CUSTOM
        if (SETUP_DEMO) { demoCustomColor = color; demoPalette = custom; demoDynamicColor = false }
        else { customColor = color; palette = custom; dynamicColor = false }
    }
    fun chooseSetupAmoled(on: Boolean) { if (SETUP_DEMO) demoAmoled = on else amoled = on }
    private fun endSetupDemo() {
        endSetupPlay()
        demoThemeMode = null
        demoDynamicColor = null
        demoPalette = null
        demoCustomColor = null
        demoAmoled = null
        setupPending = false
    }

    /** Leaves the wizard without applying anything that was not already applied live (theme). */
    fun skipSetup() {
        if (SETUP_DEMO) { endSetupDemo(); return }
        // Skip and Finish share one guard: only the first of the two runs, so Skip cannot close the wizard while Finish
        // goes on saving the choices Skip was meant to discard (or the other way round).
        if (completing) return
        completing = true
        viewModelScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) { prefs.saveSetupDone(true) }
                if (!saved) {
                    msg(R.string.msg_save_failed)
                    setupSaveFailed = true
                    return@launch
                }
                endSetupPlay()
                markWhatsNewSeen()
                setupPending = false
                setupReplay = false
                if (Caps.hide) scanCategories()
            } finally {
                completing = false
            }
        }
    }

    /** How many apps these auto-hide choices would hide, from Android's own categories (Google Play data refines it later). */
    fun previewHideCount(modules: Boolean, clones: Boolean, categories: Int): Int {
        // The same policy completion applies (the "show system apps" switch decides whether system apps count).
        val auto = StateData(autoHide = modules, autoHideClone = clones, autoHideCategories = withSystemBit(categories))
        val play = setupPlay
        return entries.count {
            val mask = play[it.pkg]?.let { m -> m or (it.categoryMask and dev.hfw.state.HideCategory.SYSTEM_APP) } ?: it.categoryMask
            it.pkg != Identity.PACKAGE && auto.shouldHide(it.pkg, it.userId, it.isModule, mask)
        }
    }

    /** Counts up whenever the app inventory is rebuilt, so previews that depend on it can refresh themselves. */
    var inventoryGen by mutableIntStateOf(0); private set

    /** Set when finishing could not save the hide choices; the wizard goes back to its last page so the person can try again. */
    var setupSaveFailed by mutableStateOf(false); private set
    fun clearSetupSaveFailed() { setupSaveFailed = false }
    private var completing = false

    /** Google Play categories found while the wizard is open (package -> mask). A preview only: no rule is written, nothing is saved. */
    var setupPlay by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    var setupPlayProgress by mutableStateOf<Pair<Int, Int>?>(null); private set
    var setupPlayFailed by mutableStateOf(false); private set
    private var setupPlayJob: Job? = null
    private var setupPlayGen = 0

    /**
     * Looks the categories up while the person is still choosing what to hide, so the counts are exact. It runs only while
     * the answer in the wizard is "allow" (the answer itself is saved at the end); preview results stay in memory and are
     * never written to the cache the real scan trusts.
     */
    fun setupPlayLookup(on: Boolean) {
        setupPlayJob?.cancel()
        val gen = ++setupPlayGen
        setupPlayFailed = false
        setupPlayProgress = null
        if (!on || !Caps.hide) {
            sv.setupNetworkPreview = false
            setupPlay = emptyMap()
            return
        }
        sv.setupNetworkPreview = true
        setupPlayJob = viewModelScope.launch {
            try {
                // The app list may still be loading.
                var tries = 0
                while (entries.isEmpty() && tries++ < 20) delay(500)
                val pkgs = entries.filter { it.pkg != Identity.PACKAGE }.map { it.pkg }.distinct()
                val found = HashMap<String, Int>()
                var done = 0
                setupPlayProgress = 0 to pkgs.size
                for (chunk in pkgs.chunked(30)) {
                    found.putAll(withContext(Dispatchers.IO) { sv.playCategories.categories(chunk, preview = true) })
                    done += chunk.size
                    setupPlay = HashMap(found)
                    setupPlayProgress = done to pkgs.size
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (gen == setupPlayGen) setupPlayFailed = true
            } finally {
                if (gen == setupPlayGen) setupPlayProgress = null
            }
        }
    }

    fun endSetupPreview() = endSetupPlay()

    private fun endSetupPlay() {
        setupPlayJob?.cancel()
        setupPlayGen++
        sv.setupNetworkPreview = false
        setupPlayProgress = null
        setupPlay = emptyMap()
        setupPlayFailed = false
    }

    /**
     * Applies the wizard's choices in one go. "Setup done" and the network answer are written together only after the
     * hide rules were saved, so a failed save leaves a wizard that can be finished again. The launcher icon is queued
     * after all choices are persisted and only waits to be switched on.
     */
    fun completeSetup(c: SetupChoices) {
        if (SETUP_DEMO) { endSetupDemo(); return }
        if (completing) return
        completing = true
        viewModelScope.launch {
            try {
                var hideSaved = false
                if (Caps.hide) {
                    val ownUser = android.os.Process.myUid() / 100_000
                    val ops = ArrayList<Op>()
                    ops.add(Op.Auto(c.hideModules, c.hideClones, autoHideCategories = withSystemBit(c.categories)))
                    // Only touch the app's own rule when the choice differs from what is set now (the wizard starts from it).
                    if (c.hideSelf != selfHidden) ops.add(Op.Hide(ownUser, Identity.PACKAGE, if (c.hideSelf) true else null))
                    val saved = withContext(Dispatchers.IO) { apply(ops) }
                    if (!saved) {
                        // Nothing is marked as done: the wizard stays open and finishing can be tried again.
                        setupSaveFailed = true
                        return@launch
                    }
                    hideSaved = true
                }
                val persisted = withContext(Dispatchers.IO) { prefs.saveSetupCompletion(c.network) }
                if (!persisted) {
                    // The hide rules may already be saved: reconcile them even though the marker did not persist.
                    if (hideSaved) scanCategories()
                    msg(R.string.msg_save_failed)
                    setupSaveFailed = true
                    return@launch
                }
                endSetupPlay()
                val networkChanged = c.network != networkAccess
                if (networkChanged) {
                    networkAccess = c.network
                    if (!c.network) stopNetworkWork()
                    if (c.network && updateCheck) checkForUpdate(auto = true)
                }
                c.icon?.let { queueAppIcon(it) }
                markWhatsNewSeen()
                setupPending = false
                setupReplay = false
                if (Caps.hide || networkChanged) scanCategories()
            } finally {
                completing = false
            }
        }
    }

    /** One request to GitHub; from the button it runs whenever asked, on its own only when allowed and not more than once a day. */
    fun checkForUpdate(auto: Boolean = false) {
        if (!prefs.networkAccess) return
        if (appUpdate is AppUpdate.Checking || appUpdate is AppUpdate.Downloading) return
        if (auto && (!prefs.updateCheck || System.currentTimeMillis() - prefs.updateCheckedAt < 24 * 3_600_000L)) return
        appUpdate = AppUpdate.Checking
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { dev.hfw.app.UpdateChecker.check(BuildConfig.VERSION_NAME) }
            if (r !is dev.hfw.app.UpdateResult.Failed) prefs.updateCheckedAt = System.currentTimeMillis()
            appUpdate = when (r) {
                is dev.hfw.app.UpdateResult.Available -> { prefs.updateFound = "${r.tag}\t${r.url}"; AppUpdate.Available(r.tag, r.url) }
                dev.hfw.app.UpdateResult.UpToDate -> { prefs.updateFound = ""; AppUpdate.UpToDate }
                dev.hfw.app.UpdateResult.Failed -> AppUpdate.Failed
            }
        }
    }

    /** Downloads the newest release APK from this project's GitHub page and hands it to the system installer. */
    private var updateJob: Job? = null

    fun installUpdate() {
        if (!prefs.networkAccess || appUpdate is AppUpdate.Downloading || appUpdate is AppUpdate.Checking) return
        val ctx = getApplication<Application>()
        if (!dev.hfw.app.UpdateInstaller.mayInstall(ctx)) {
            dev.hfw.app.UpdateInstaller.openInstallPermission(ctx)
            msg(R.string.update_allow_install)
            return
        }
        updateJob = viewModelScope.launch {
            appUpdate = AppUpdate.Checking
            val found = withContext(Dispatchers.IO) { dev.hfw.app.UpdateChecker.check(BuildConfig.VERSION_NAME) }
            if (!prefs.networkAccess) { appUpdate = AppUpdate.Idle; return@launch }
            if (found !is dev.hfw.app.UpdateResult.Available) {
                appUpdate = if (found is dev.hfw.app.UpdateResult.UpToDate) AppUpdate.UpToDate else AppUpdate.Failed
                return@launch
            }
            val available = AppUpdate.Available(found.tag, found.url)
            val asset = found.apk
            if (asset == null) {
                appUpdate = available
                msg(R.string.update_no_apk)
                return@launch
            }
            if (asset.sha256 == null) {
                // The release has an APK but no verifiable digest: offer the release page instead of downloading unverified bytes.
                appUpdate = available
                msg(R.string.update_no_digest)
                return@launch
            }
            appUpdate = AppUpdate.Downloading(0)
            val file = withContext(Dispatchers.IO) {
                dev.hfw.app.UpdateInstaller.download(ctx, asset, keepGoing = { isActive && prefs.networkAccess }) { p ->
                    if (appUpdate is AppUpdate.Downloading) appUpdate = AppUpdate.Downloading(p)
                }
            }
            if (!prefs.networkAccess) { appUpdate = AppUpdate.Idle; return@launch }
            appUpdate = if (file == null) AppUpdate.Failed else available
            if (file != null) dev.hfw.app.UpdateInstaller.install(ctx, file)
        }
    }

    // Declared after the state it touches: initializers run in order, so this must stay below `appUpdate` and `updateCheck`.
    init { checkForUpdate(auto = true) }

    /** Small pictures of what a few of the planned icons look like in [style], for the style sheet. */
    suspend fun packStylePreview(style: PackStyle, color: Int, tiles: TilePolicy): List<android.graphics.Bitmap> = withContext(Dispatchers.IO) {
        val plan = packPlan ?: return@withContext emptyList()
        val every = maxOf(1, plan.matches.size / 6)
        plan.matches.filterIndexed { i, _ -> i % every == 0 }.take(6).mapNotNull { m ->
            encodePackIcon(m.pack, m.drawable, 128, style, color, tiles)?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
        }
    }
    var packPlan by mutableStateOf<PackPlan?>(null); private set
    var packExcluded by mutableStateOf(prefs.packExcluded); private set
    var packPlanning by mutableStateOf(false); private set
    /** done / total while a bulk apply runs, otherwise null. */
    var packProgress by mutableStateOf<Pair<Int, Int>?>(null); private set
    val packIconCount: Int get() = packTags.size
    private var packTags by mutableStateOf(prefs.packIcons)

    /** A hand-made icon or a reset ends the pack icon on those apps. */
    private fun untagPackIcons(items: List<AppItem>) {
        val keys = items.map { "${it.userId}:${it.pkg}" }.toSet()
        if (keys.none { it in packTags }) return
        packTags = packTags - keys
        prefs.packIcons = packTags
    }

    suspend fun installedPacks(): List<IconPackInfo> = withContext(Dispatchers.IO) { iconPackRepo.installedPacks(manualPacks) }

    suspend fun installedAppsForPackPicker(): List<IconPackInfo> = withContext(Dispatchers.IO) { iconPackRepo.installedApps() }

    fun packLabel(pkg: String?): String? = pkg?.let {
        try { getApplication<Application>().packageManager.getApplicationInfo(it, 0).loadLabel(getApplication<Application>().packageManager).toString() } catch (_: Throwable) { null }
    }

    /** Moves a fallback pack one place up (-1) or down (+1) in the order the fallbacks are asked. */
    fun moveFallbackPack(pkg: String, by: Int) {
        val list = fallbackPacks.toMutableList()
        val at = list.indexOf(pkg)
        val to = at + by
        if (at < 0 || to !in list.indices) return
        list.add(to, list.removeAt(at))
        chooseFallbackPacks(list)
    }

    fun chooseDefaultPack(pkg: String?) {
        defaultPack = pkg
        prefs.defaultPack = pkg
        chooseFallbackPacks(fallbackPacks)
        packPlan = null
    }

    fun chooseFallbackPacks(list: List<String>) {
        val clean = PackMatcher.cleanFallbacks(defaultPack, list)
        fallbackPacks = clean
        prefs.fallbackPacks = clean
        packPlan = null
    }

    /** Adds an installed app as an icon pack. False when it holds no readable icon list. */
    suspend fun addManualPack(pkg: String): Boolean {
        val readable = withContext(Dispatchers.IO) { iconPackRepo.isReadablePack(pkg) }
        if (!readable) return false
        manualPacks = manualPacks + pkg
        prefs.manualPacks = manualPacks
        iconPackRepo.manualPacks = manualPacks
        return true
    }

    fun removeManualPack(pkg: String) {
        manualPacks = manualPacks - pkg
        prefs.manualPacks = manualPacks
        iconPackRepo.manualPacks = manualPacks
        if (defaultPack == pkg) chooseDefaultPack(null)
        chooseFallbackPacks(fallbackPacks - pkg)
    }

    private var planJob: kotlinx.coroutines.Job? = null

    /** Works out, without changing anything, which apps the packs would give an icon to. A newer call replaces a running one. */
    fun computePackPlan() {
        val order = listOfNotNull(defaultPack) + fallbackPacks
        planJob?.cancel()
        if (order.isEmpty()) { packPlanning = false; return }
        packPlanning = true
        planJob = viewModelScope.launch {
            try {
                val tags = packTags
                val excludedNow = packExcluded
                val items = apps.filter { Caps.icon && !it.lookProtected }
                val plan = withContext(Dispatchers.IO) {
                    PackMatcher.plan(
                        items.map { PackApp("${it.userId}:${it.pkg}", it.pkg) },
                        order,
                        { pack, pkg -> iconPackRepo.suggestion(pack, pkg) },
                        { key -> items.any { "${it.userId}:${it.pkg}" == key && it.iconChanged } && key !in tags },
                        { key -> key in excludedNow },
                    )
                }
                // the choice of packs may have changed while this ran; that call has started its own run
                if (!isActive) return@launch
                packPlan = plan
            } finally {
                if (planJob === coroutineContext[Job]) packPlanning = false
            }
        }
    }

    /** Switches one app on or off in the pack list. The open plan is patched in place, so the list does not reload. */
    fun togglePackExcluded(key: String) {
        val plan = packPlan
        val off = key !in packExcluded
        packExcluded = if (off) packExcluded + key else packExcluded - key
        prefs.packExcluded = packExcluded
        if (plan == null) return
        val perPack = LinkedHashMap(plan.perPack)
        if (off) {
            val m = plan.matches.firstOrNull { it.key == key } ?: return
            perPack[m.pack] = ((perPack[m.pack] ?: 1) - 1).coerceAtLeast(0)
            packPlan = PackPlan(plan.matches - m, plan.unmatched, plan.skipped, perPack, plan.excluded + m)
        } else {
            val m = plan.excluded.firstOrNull { it.key == key } ?: return
            perPack[m.pack] = (perPack[m.pack] ?: 0) + 1
            packPlan = PackPlan(plan.matches + m, plan.unmatched, plan.skipped, perPack, plan.excluded - m)
        }
    }

    private fun encodePackIcon(pack: String, drawable: String, px: Int, style: PackStyle = packStyle, fixed: Int = packStyleColor, tiles: TilePolicy = packTilePolicy): ByteArray? =
        packEncoder.encode(pack, drawable, px, style, fixed, tiles, pack in packSquare)

    /** Packs whose icons sit on a rounded square tile; set per pack in the Icon style sheet. */
    var packSquare by mutableStateOf(prefs.packSquare); private set
    fun choosePackSquare(pack: String, on: Boolean) {
        packSquare = if (on) packSquare + pack else packSquare - pack
        prefs.packSquare = packSquare
    }

    /**
     * Applies the planned icons in batches. Icons the pack no longer supplies (a changed default pack, a pack that dropped an
     * app) go back to the app's own. Hand-picked icons are never in the plan.
     */
    fun applyPackPlan() {
        val plan = packPlan ?: return
        if (packProgress != null) return
        val total = plan.matches.size
        packProgress = 0 to total
        viewModelScope.launch {
            val tags = HashMap(packTags)
            val px = prefs.iconSize.px
            var done = 0
            var failed = 0
            val changed = ArrayList<String>()
            // Apps switched off in the list are left exactly as they are, so they are neither planned nor taken back.
            val stale = tags.keys - plan.matches.map { it.key }.toSet() - plan.excluded.map { it.key }.toSet()
            // The plan may be old: an icon chosen by hand since then must not be overwritten.
            // Read the store directly instead of the debounced `apps` list so a recent hand-pick is not missed.
            val currentState = store.state
            val handPicked = entries.filter { e ->
                val rev = currentState.iconRuleOf(e.pkg, e.userId)?.iconRev ?: 0L
                rev > 0L && "${e.userId}:${e.pkg}" !in tags
            }.mapTo(HashSet()) { "${it.userId}:${it.pkg}" }
            for (chunk in plan.matches.filter { it.key !in handPicked }.chunked(PACK_BATCH)) {
                val ops = ArrayList<Op>()
                val icons = ArrayList<Pair<String, ByteArray>>()
                val taken = ArrayList<PackMatch>()
                withContext(Dispatchers.IO) {
                    for (m in chunk) {
                        val user = m.key.substringBefore(':').toIntOrNull() ?: continue
                        val png = encodePackIcon(m.pack, m.drawable, px)
                        if (png == null) { failed++; continue }
                        ops.add(Op.Icon(m.pkg, store.nextIconRev(m.pkg, user), user))
                        icons.add(m.key to png)
                        taken.add(m)
                    }
                }
                if (ops.isNotEmpty()) {
                    if (apply(ops, extraIcons = icons)) {
                        taken.forEach { tags[it.key] = it.pack }
                        taken.mapTo(changed) { it.key }
                        prefs.packIcons = tags // saved with each batch, so an interruption keeps what was applied
                    } else {
                        failed += taken.size
                    }
                }
                done += chunk.size
                packProgress = done to total
            }
            for (chunk in stale.chunked(PACK_BATCH)) {
                val ops = ArrayList<Op>()
                val icons = ArrayList<Pair<String, ByteArray>>()
                for (key in chunk) {
                    val user = key.substringBefore(':').toIntOrNull() ?: continue
                    addIconResetOps(key.substringAfter(':'), setOf(user), ops, icons)
                }
                if (ops.isNotEmpty()) {
                    if (apply(ops.distinct(), extraIcons = icons)) {
                        chunk.forEach { tags.remove(it) }
                        changed += chunk
                        prefs.packIcons = tags
                    } else {
                        failed += chunk.size
                    }
                }
            }
            packTags = tags
            prefs.packIcons = tags
            packProgress = null
            packPlan = null
            restartAfterBulkIcons(changed)
            watchOverlay()
            msg(if (failed == 0) R.string.msg_pack_done else R.string.msg_pack_partial)
        }
    }

    /** Takes back every icon a pack supplied. Icons chosen by hand stay. */
    fun removePackIcons() {
        if (packProgress != null) return
        val keys = packTags.keys.toList()
        if (keys.isEmpty()) return
        packProgress = 0 to keys.size
        viewModelScope.launch {
            val tags = HashMap(packTags)
            var done = 0
            var failed = 0
            val changed = ArrayList<String>()
            for (chunk in keys.chunked(PACK_BATCH)) {
                val ops = ArrayList<Op>()
                val icons = ArrayList<Pair<String, ByteArray>>()
                for (key in chunk) {
                    val user = key.substringBefore(':').toIntOrNull() ?: continue
                    addIconResetOps(key.substringAfter(':'), setOf(user), ops, icons)
                }
                if (ops.isNotEmpty()) {
                    if (apply(ops.distinct(), extraIcons = icons)) {
                        chunk.forEach { tags.remove(it) }
                        changed += chunk
                        prefs.packIcons = tags
                    } else {
                        failed += chunk.size
                    }
                }
                done += chunk.size
                packProgress = done to keys.size
            }
            packTags = tags
            prefs.packIcons = tags
            packProgress = null
            packPlan = null
            restartAfterBulkIcons(changed)
            msg(if (failed == 0) R.string.msg_pack_removed else R.string.msg_pack_partial)
        }
    }

    /**
     * The one entry point of the Change icon sheet. Looks at the chosen icon file and picks the encoding ([IconPlan]); the
     * person only chose files, a background and "shrink to fit".
     */
    fun setIcon(item: AppItem, fg: Uri?, bg: Uri?, bgColor: Int?, mono: Uri?, fit: Boolean, allProfiles: Boolean = false) {
        viewModelScope.launch {
            val opaque = if (fg == null) false else withContext(Dispatchers.IO) {
                val cr = getApplication<Application>().contentResolver
                val bmp = IconCodec.decodeSampled({ cr.openInputStream(fg) }, 128)
                try { bmp != null && IconCodec.looksLikePicture(bmp) } finally { bmp?.recycle() }
            }
            when (IconPlan.decide(opaque, fit, bg != null || bgColor != null, mono != null, fg != null)) {
                IconPlan.Kind.FLAT -> setIconFromUri(item, fg!!, allProfiles)
                IconPlan.Kind.LAYERED -> setLayeredIcon(item, fg, bg, bgColor, mono, allProfiles, fitPicture = fit)
            }
        }
    }

    /**
     * Applies an adaptive custom icon built from the user's own layer files. [bgColor] replaces [bg] when the background is
     * one solid colour; a missing [mono] makes the hook derive the themed-icon layer from the foreground. [fitPicture] shrinks
     * the foreground to [IconCodec.FIT_FRACTION] of the visible window, for a plain picture that should show whole with a background around it.
     */
    fun setLayeredIcon(item: AppItem, fg: Uri?, bg: Uri?, bgColor: Int?, mono: Uri?, allProfiles: Boolean = false, fitPicture: Boolean = false) {
        viewModelScope.launch { iconMutex.withLock {
            val png = withContext(Dispatchers.IO) {
                val cr = getApplication<Application>().contentResolver
                fun load(u: Uri) = IconCodec.decodeSampled({ cr.openInputStream(u) }, IconCodec.LAYER_PX)
                val loaded = if (fg != null) load(fg) else null
                // a picture that must show whole is drawn smaller inside the foreground layer
                val fgBmp = if (fitPicture && loaded != null) IconCodec.inset(loaded, IconCodec.FIT_FRACTION).also { loaded.recycle() } else loaded
                val bgBmp = if (bg != null) load(bg) else null
                val monoBmp = if (mono != null) load(mono) else null
                try {
                    val readable = (fg == null || fgBmp != null) && (bg == null || bgBmp != null) && (mono == null || monoBmp != null)
                    if (!readable) null
                    else IconCodec.encodeLayered(fgBmp, bgBmp, if (bg == null) bgColor else null, monoBmp, prefs.iconSize.px)
                } finally {
                    fgBmp?.recycle(); bgBmp?.recycle(); monoBmp?.recycle()
                }
            }
            if (png == null) { msg(R.string.msg_icon_unreadable); return@withLock }
            // One batch for every profile, like setIconFromUri: either all of them change or none does.
            val ops = ArrayList<Op>()
            val icons = ArrayList<Pair<String, ByteArray>>()
            for (t in targets(item, allProfiles)) {
                ops.add(Op.Icon(t.pkg, store.nextIconRev(t.pkg, t.userId), t.userId))
                icons.add("${t.userId}:${t.pkg}" to png)
            }
            if (apply(ops, extraIcons = icons)) {
                untagPackIcons(targets(item, allProfiles))
                log(ActivityKind.ICON_CHANGED, item)
                watchOverlay()
            }
        } }
    }

    fun resetIcon(item: AppItem, allProfiles: Boolean = false) {
        val list = targets(item, allProfiles)
        viewModelScope.launch {
            // Serialize with other icon-edit entrypoints to prevent overlapping resets from
            // preparing stale global-icon copies that undo each other.
            val applied = iconMutex.withLock {
                withContext(Dispatchers.IO) {
                    val ops = ArrayList<Op>(2)
                    val extraIcons = ArrayList<Pair<String, ByteArray>>()
                    addIconResetOps(item.pkg, list.map { it.userId }.toSet(), ops, extraIcons)
                    apply(ops.distinct(), extraIcons = extraIcons)
                }
            }
            if (applied) {
                untagPackIcons(list)
                log(ActivityKind.RESET, item)
            }
        }
    }

    /** Resets name, icon, and hide state for [item] (single profile or all profiles via [Op.Forget]). */
    fun resetApp(item: AppItem, allProfiles: Boolean = false) {
        val extraIcons = ArrayList<Pair<String, ByteArray>>()
        val ops = if (allProfiles) {
            listOf(Op.Forget(item.pkg))
        } else {
            buildList<Op> {
                add(Op.Hide(item.userId, item.pkg, null))
                add(Op.HideScope(item.userId, item.pkg, null))
                addNameResetOps(item.pkg, setOf(item.userId), this)
                addIconResetOps(item.pkg, setOf(item.userId), this, extraIcons)
            }
        }
        if (apply(ops, extraIcons = extraIcons)) {
            log(ActivityKind.RESET, item)
        }
    }

    /**
     * The launcher icon is whichever activity-alias is enabled (see scripts/gen_icons.py), so switching works on every
     * Android version without overlays. Same order as Morphe Manager: disable the others without killing the app, then
     * enable the new one with flag 0 so the system restarts the process cleanly instead of leaving it half-switched.
     */
    fun setAppIcon(icon: AppIcon) {
        // A direct choice replaces any queued one; the queued record is cleared only after the switch succeeds.
        _pendingIcon = null
        prefs.pendingIcon = ""
        switchAppIcon(icon, expectedPendingId = null)
    }

    /** Remembers an icon to switch on later; nothing visible changes now. Picking the current icon clears the wait. */
    fun queueAppIcon(icon: AppIcon) {
        _pendingIcon = icon.takeIf { it.id != _appIcon.id }
        prefs.pendingIcon = _pendingIcon?.id ?: ""
    }

    /** Switches on the waiting icon. Called when the app is left, where the restart it causes cannot be seen. */
    fun applyPendingIcon() {
        val icon = _pendingIcon ?: return
        switchAppIcon(icon, expectedPendingId = icon.id)
    }

    private fun switchAppIcon(icon: AppIcon, expectedPendingId: String?) {
        viewModelScope.launch {
            iconMutex.withLock {
                if (expectedPendingId != null && _pendingIcon?.id != expectedPendingId) return@withLock
                val switched = withContext(Dispatchers.IO) {
                    runCatching { switchLauncherAlias(icon, restart = true) }.isSuccess.also { ok ->
                        // Acknowledge only the selection this switch consumed; a newer choice keeps its record.
                        if (ok && expectedPendingId != null && prefs.pendingIcon == expectedPendingId) prefs.pendingIcon = ""
                    }
                }
                if (switched) {
                    _appIcon = icon
                    if (expectedPendingId != null && _pendingIcon?.id == expectedPendingId) _pendingIcon = null
                }
            }
        }
    }

    private fun readCurrentIcon(): AppIcon {
        val ctx = getApplication<Application>()
        val pm = ctx.packageManager
        return AppIcons.all.firstOrNull {
            pm.getComponentEnabledSetting(aliasComponent(ctx.packageName, it)) ==
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } ?: AppIcons.default
    }

    /**
     * An update that removes the alias the user had enabled, or an interrupted switch, would leave the app without any
     * launcher entry. If none is enabled the default one is switched on, without restarting anything.
     */
    private fun ensureLauncherAlias() {
        val ctx = getApplication<Application>()
        val pm = ctx.packageManager
        if (AppIcons.all.any { isAliasEnabled(pm, ctx.packageName, it) }) return
        runCatching { switchLauncherAlias(AppIcons.default, restart = false) }
    }

    /**
     * Alias class names in the manifest start with a dot, which the build resolves against the namespace (dev.hfw), not the
     * application id. Building the name from the application id throws "Component class does not exist".
     */
    private fun aliasComponent(pkg: String, icon: AppIcon) =
        android.content.ComponentName(pkg, MainActivity::class.java.name.substringBeforeLast('.') + icon.aliasClass)

    private fun isAliasEnabled(pm: android.content.pm.PackageManager, pkg: String, icon: AppIcon): Boolean =
        when (pm.getComponentEnabledSetting(aliasComponent(pkg, icon))) {
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon.id == AppIcons.default.id
            else -> false
        }

    private fun switchLauncherAlias(target: AppIcon, restart: Boolean) {
        val ctx = getApplication<Application>()
        val pm = ctx.packageManager
        val pkg = ctx.packageName
        fun cn(i: AppIcon) = aliasComponent(pkg, i)
        for (other in AppIcons.all) {
            if (other.id == target.id || !isAliasEnabled(pm, pkg, other)) continue
            pm.setComponentEnabledSetting(cn(other), android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP)
        }
        pm.setComponentEnabledSetting(
            cn(target),
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            if (restart) 0 else android.content.pm.PackageManager.DONT_KILL_APP,
        )
    }

    private fun resetOwnIconColors(): Boolean {
        val ownUser = android.os.Process.myUid() / 100_000
        // Only Android 14+ ever put a colour overlay on the app's own icon; on 8-13 any stored icon is a deliberate choice.
        if (!Caps.iconOverlay || (store.state.iconRuleOf(Identity.PACKAGE, ownUser)?.iconRev ?: 0L) <= 0L) return true
        val ops = ArrayList<Op>(2)
        val extraIcons = ArrayList<Pair<String, ByteArray>>()
        addIconResetOps(Identity.PACKAGE, setOf(ownUser), ops, extraIcons)
        return apply(ops.distinct(), extraIcons = extraIcons)
    }

    /** Reads the hook's status again, for the hint on the launcher card. */
    fun pollLauncherStatus() = syncer.refreshStatusAsync()

    /** Re-applies and re-announces every customized app, then restarts the launcher so it reads everything fresh. */
    fun refreshLaunchers() {
        val pkgs = (store.state.apps.keys.toList() +
            store.state.hide.values.flatMap { it.keys } +
            store.state.hideScopes.values.flatMap { it.keys } +
            store.state.labels.values.flatMap { it.keys } +
            store.state.icons.values.flatMap { it.keys }).distinct()
        if (apply(listOf(Op.Refresh(pkgs, true, restart = true, restartUsers = setOf(android.os.Process.myUid() / 100_000))))) {
            launcherNeedsRestart = false
            msg(R.string.msg_refresh_sent)
            watchOverlay()
        }
    }

    /** Overlay building happens asynchronously in system_server: poll its ledger for a few seconds. */
    private var overlayWatchJob: Job? = null
    private fun watchOverlay() {
        if (!Caps.iconOverlay) return
        // Cancel any previous watcher so rapid icon changes don't stack unbounded polling coroutines.
        overlayWatchJob?.cancel()
        overlayWatchJob = viewModelScope.launch { repeat(6) { delay(1500); syncer.refreshOverlays() } }
    }

    fun requestSync() = syncer.syncAsync()

    /** Settings -> Remove module. The result is shown by the UI as a written list of what is left to do by hand. */
    fun removeModule() {
        if (removeState == RemoveState.Running) return
        removeState = RemoveState.Running
        viewModelScope.launch {
            removeState = withContext(Dispatchers.IO) { syncer.removeModule() }
        }
    }

    fun dismissRemoveResult() {
        if (removeState != RemoveState.Running) removeState = RemoveState.Idle
    }

    fun exportBackup(uri: Uri, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                // The picked document can vanish or lose its permission: treat that as a failed export, not a crash.
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use {
                        BackupManager.exportZip(store, it, BuildConfig.VERSION_NAME)
                    } ?: ExportResult(ExportFailure.IO)
                }.getOrDefault(ExportResult(ExportFailure.IO))
            }
            msg(
                when (result.failure) {
                    null -> R.string.msg_backup_exported
                    ExportFailure.TOO_MANY_ENTRIES -> R.string.msg_backup_export_too_many
                    ExportFailure.TOO_LARGE -> R.string.msg_backup_export_too_large
                    ExportFailure.ICON_TOO_LARGE -> R.string.msg_backup_export_icon
                    ExportFailure.IO -> R.string.msg_backup_export_failed
                },
            )
            onDone(result.ok)
        }
    }

    fun importBackup(uri: Uri, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                        BackupManager.importZip(store, it)
                    } ?: ImportResult(ImportFailure.NOT_A_BACKUP)
                }.getOrDefault(ImportResult(ImportFailure.NOT_A_BACKUP))
            }
            if (result.ok) refresh()
            msg(
                when (result.failure) {
                    null -> if (result.droppedIcons > 0) R.string.msg_backup_imported_partial else R.string.msg_backup_imported
                    ImportFailure.NOT_A_BACKUP -> R.string.msg_backup_import_failed
                    ImportFailure.NEWER_VERSION -> R.string.msg_backup_import_newer
                    ImportFailure.TOO_LARGE -> R.string.msg_backup_import_large
                    ImportFailure.WRITE_FAILED -> R.string.msg_backup_import_write
                },
            )
            onDone(result.ok)
        }
    }

    // ---- diagnostics -----------------------------------------------------------------
    var logLines by mutableStateOf<List<String>>(emptyList()); private set
    var logLoading by mutableStateOf(false); private set

    /** Pulls the hook's event log plus a status summary (the same data a bug report needs). */
    fun loadLog() {
        viewModelScope.launch {
            logLoading = true
            val lines = withContext(Dispatchers.IO) {
                val head = ArrayList<String>()
                head.add("app ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), android ${android.os.Build.VERSION.SDK_INT}, ${android.os.Build.MODEL}")
                head.add("link=${syncer.link.value} pending=${store.pendingCount} synced=${store.everSynced}")
                sv.client.status()?.let { head.add("status: $it") } ?: head.add("status: hook not reachable")
                head + sv.client.log()
            }
            logLines = lines
            logLoading = false
        }
    }
}

private const val PACK_BATCH = 20

/** What the setup wizard collected. [icon] is null when the launcher icon stays as it is. */
class SetupChoices(
    val network: Boolean,
    val hideModules: Boolean,
    val hideClones: Boolean,
    val categories: Int,
    val hideSelf: Boolean,
    val icon: dev.hfw.data.AppIcon?,
)

/**
 * Demo mode of the setup wizard, while it is being designed: it opens on every launch, starts from first-install
 * defaults and writes nothing (no settings, no hide rules, no icon switch, no "done" flag). Set to false to ship.
 */
const val SETUP_DEMO = false

/** Shows the "What's new" window on every launch and never saves it as seen. Off for real use. */
const val WHATS_NEW_DEMO = false
