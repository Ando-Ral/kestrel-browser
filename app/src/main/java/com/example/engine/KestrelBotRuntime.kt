package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.webkit.URLUtil
import com.example.data.local.BrowserDao
import com.example.data.local.BrowserDatabase
import com.example.data.local.BrowserSettings
import com.example.data.local.SettingsDataStore
import com.example.widget.AndoBotWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AndoBotSnapshot(
    val isRunning: Boolean = false,
    val notifModeEnabled: Boolean = true,
    val neverStop: Boolean = true,
    val screenOff: Boolean = true,
    val done: Int = 0,
    val skipped: Int = 0,
    val errors: Int = 0,
    val bugs: Int = 0,
    val lastAction: String = "",
    val targetHost: String = "pr.social",
    val activeTaskUrl: String = "",
    val lastBugSummary: String = "",
    val recentLogs: List<String> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Process-wide singleton holding Kestrel's extension engine, headless tab runtime,
 * and live Ando BOT telemetry so the bot can be started, monitored in the notification
 * log/panel, and controlled from the Home Screen Widget without MainActivity being open.
 */
object KestrelBotRuntime {

    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var daoInstance: BrowserDao? = null

    @Volatile
    private var settingsStoreInstance: SettingsDataStore? = null

    @Volatile
    private var downloadEngineInstance: KestrelDownloadEngine? = null

    @Volatile
    private var extensionManagerInstance: ExtensionManager? = null

    val adBlockEngine: AdBlockEngine by lazy { AdBlockEngine() }

    @Volatile
    private var uiRuntimeHost: ExtensionRuntimeHost? = null

    @Volatile
    private var headlessHost: HeadlessBotRuntimeHost? = null

    @Volatile
    private var initializedSnapshot = false

    private var widgetSyncJob: Job? = null
    private var guardrailWatchdogJob: Job? = null
    private var safetyPauseNotice: String = ""
    @Volatile
    private var hourWindowStartMs: Long = 0L
    @Volatile
    private var hourBaselineDoneCount: Int = 0

    private val _botSnapshot = MutableStateFlow(AndoBotSnapshot())
    val botSnapshot: StateFlow<AndoBotSnapshot> = _botSnapshot.asStateFlow()

    private val _notifPanelPinned = MutableStateFlow(false)
    val notifPanelPinned: StateFlow<Boolean> = _notifPanelPinned.asStateFlow()

    fun appContextOrNull(): Context? = appContext

    fun ensureInitialized(context: Context) {
        val appCtx = context.applicationContext
        if (appContext == null) {
            appContext = appCtx
        }
        val mgr = extensionManager(appCtx)
        if (!initializedSnapshot) {
            initializedSnapshot = true
            runtimeScope.launch(Dispatchers.IO) {
                refreshSnapshotFromStorage(appCtx, mgr)
            }
        }
    }

    fun dao(context: Context): BrowserDao {
        val appCtx = context.applicationContext
        appContext = appCtx
        return daoInstance ?: synchronized(this) {
            daoInstance ?: BrowserDatabase.getInstance(appCtx).browserDao().also { daoInstance = it }
        }
    }

    fun settingsStore(context: Context): SettingsDataStore {
        val appCtx = context.applicationContext
        appContext = appCtx
        return settingsStoreInstance ?: synchronized(this) {
            settingsStoreInstance ?: SettingsDataStore(appCtx).also { settingsStoreInstance = it }
        }
    }

    fun downloadEngine(context: Context): KestrelDownloadEngine {
        val appCtx = context.applicationContext
        appContext = appCtx
        return downloadEngineInstance ?: synchronized(this) {
            downloadEngineInstance ?: KestrelDownloadEngine(
                appCtx,
                dao(appCtx),
                CoroutineScope(SupervisorJob() + Dispatchers.IO)
            ).also { downloadEngineInstance = it }
        }
    }

    fun extensionManager(context: Context): ExtensionManager {
        val appCtx = context.applicationContext
        appContext = appCtx
        return extensionManagerInstance ?: synchronized(this) {
            extensionManagerInstance ?: ExtensionManager(appCtx, dao(appCtx), adBlockEngine).apply {
                onExtensionStorageChanged = { extId ->
                    if (extId == BuiltinPrSocialExtensionSource.EXTENSION_ID) {
                        val ctx = appContext ?: appCtx
                        runtimeScope.launch {
                            refreshSnapshotFromStorage(ctx, this@apply)
                        }
                    }
                }
            }.also { extensionManagerInstance = it }
        }
    }

    fun attachUiHost(context: Context, host: ExtensionRuntimeHost) {
        ensureInitialized(context)
        uiRuntimeHost = host
        extensionManager(context).setRuntimeHost(host)
    }

    fun detachUiHost(context: Context, host: ExtensionRuntimeHost) {
        if (uiRuntimeHost !== host) return
        uiRuntimeHost = null
        val mgr = extensionManager(context)
        if (shouldSurviveActivityClose()) {
            val hl = getOrCreateHeadlessHost(context.applicationContext)
            mgr.setRuntimeHost(hl)
        } else {
            mgr.setRuntimeHost(null)
        }
    }

    fun shouldSurviveActivityClose(): Boolean {
        val snap = _botSnapshot.value
        return snap.isRunning ||
            (_notifPanelPinned.value && snap.notifModeEnabled) ||
            MediaPlaybackService.status.value.isExtensionKeepAlive
    }

    private fun getOrCreateHeadlessHost(context: Context): HeadlessBotRuntimeHost {
        val appCtx = context.applicationContext
        return headlessHost ?: synchronized(this) {
            headlessHost ?: HeadlessBotRuntimeHost(
                appContext = appCtx,
                adBlockEngine = adBlockEngine,
                extensionManager = extensionManager(appCtx),
                downloadEngine = downloadEngine(appCtx),
                settingsStore = settingsStore(appCtx),
                scope = runtimeScope
            ).also { headlessHost = it }
        }
    }

    fun refreshSnapshotFromStorage(context: Context, mgr: ExtensionManager = extensionManager(context)) {
        val raw = runCatching {
            mgr.getStorageSnapshotJson(BuiltinPrSocialExtensionSource.EXTENSION_ID)
        }.getOrDefault("{}")
        var snap = parseSnapshotFromStorageJson(raw, _botSnapshot.value.notifModeEnabled)
        if (!snap.isRunning && safetyPauseNotice.isNotBlank()) {
            snap = snap.copy(
                lastAction = safetyPauseNotice,
                recentLogs = (snap.recentLogs + "[Sécurité] $safetyPauseNotice").takeLast(8)
            )
        } else if (snap.isRunning) {
            safetyPauseNotice = ""
        }
        _botSnapshot.value = snap
        if (snap.isRunning && snap.notifModeEnabled) {
            _notifPanelPinned.value = true
        }
        if (snap.isRunning) {
            ensureGuardrailWatchdog(context.applicationContext)
        } else {
            guardrailWatchdogJob?.cancel()
            guardrailWatchdogJob = null
        }
        scheduleExternalSync(context.applicationContext, snap)
    }

    private fun ensureGuardrailWatchdog(appCtx: Context) {
        if (guardrailWatchdogJob?.isActive == true) return
        guardrailWatchdogJob = runtimeScope.launch {
            while (_botSnapshot.value.isRunning) {
                val s = runCatching { settingsStore(appCtx).settingsFlow.first() }.getOrDefault(BrowserSettings())
                val reason = checkSafetyGuardrailsReason(appCtx, s, _botSnapshot.value)
                if (reason != null) {
                    stopBotWithSafetyReason(appCtx, reason)
                    break
                }
                delay(15_000L)
            }
        }
    }

    private suspend fun checkSafetyGuardrailsReason(
        appCtx: Context,
        settings: BrowserSettings,
        snap: AndoBotSnapshot
    ): String? {
        if (settings.botMinBatteryPercent > 0) {
            val battIntent = runCatching {
                appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            if (battIntent != null) {
                val level = battIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = battIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val plugged = battIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val pct = if (level >= 0) (level * 100) / scale else 100
                if (plugged == 0 && pct < settings.botMinBatteryPercent) {
                    return "Pause sécurité : batterie $pct% < ${settings.botMinBatteryPercent}%"
                }
            }
        }

        if (settings.botWifiOnly) {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            val hasWifiOrEth = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
            if (!hasWifiOrEth) {
                return "Pause sécurité : Wi-Fi requis (données mobiles actives)"
            }
        }

        val now = System.currentTimeMillis()
        if (hourWindowStartMs == 0L || (now - hourWindowStartMs) >= 3_600_000L) {
            hourWindowStartMs = now
            hourBaselineDoneCount = snap.done
        }
        if (settings.botHourlyLimit > 0) {
            val doneThisHour = (snap.done - hourBaselineDoneCount).coerceAtLeast(0)
            if (doneThisHour >= settings.botHourlyLimit) {
                return "Pause sécurité : quota horaire atteint ($doneThisHour/${settings.botHourlyLimit} tâches)"
            }
        }

        return null
    }

    private suspend fun stopBotWithSafetyReason(appCtx: Context, reason: String) {
        val mgr = extensionManager(appCtx)
        safetyPauseNotice = reason
        mgr.evaluateInBackgroundWorker(
            BuiltinPrSocialExtensionSource.EXTENSION_ID,
            "window.__andoBotNativeCmd && window.__andoBotNativeCmd('stop', {});"
        )
        mgr.setStorageValueSync(BuiltinPrSocialExtensionSource.EXTENSION_ID, "running", "false")
        val updated = _botSnapshot.value.copy(
            isRunning = false,
            lastAction = reason,
            recentLogs = (_botSnapshot.value.recentLogs + "[Sécurité] $reason").takeLast(8),
            updatedAt = System.currentTimeMillis()
        )
        _botSnapshot.value = updated
        guardrailWatchdogJob?.cancel()
        guardrailWatchdogJob = null
        AndoBotWidgetProvider.updateAllWidgets(appCtx, updated)
        if (!_notifPanelPinned.value || !updated.notifModeEnabled) {
            MediaPlaybackService.setExtensionKeepAlive(appCtx, false)
        } else {
            MediaPlaybackService.syncAndoBotNotification(appCtx, updated, true)
        }
    }

    private fun scheduleExternalSync(context: Context, snap: AndoBotSnapshot) {
        widgetSyncJob?.cancel()
        widgetSyncJob = runtimeScope.launch {
            delay(120L)
            AndoBotWidgetProvider.updateAllWidgets(context, snap)
            val svcStatus = MediaPlaybackService.status.value
            if (snap.isRunning || (_notifPanelPinned.value && snap.notifModeEnabled) || svcStatus.isBotPanelActive) {
                MediaPlaybackService.syncAndoBotNotification(context, snap, _notifPanelPinned.value)
            }
        }
    }

    fun startBot(context: Context) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val mgr = extensionManager(appCtx)
        runtimeScope.launch {
            val s = runCatching { settingsStore(appCtx).settingsFlow.first() }.getOrDefault(BrowserSettings())
            val now = System.currentTimeMillis()
            if (hourWindowStartMs == 0L || (now - hourWindowStartMs) >= 3_600_000L) {
                hourWindowStartMs = now
                hourBaselineDoneCount = _botSnapshot.value.done
            }
            val blockedReason = checkSafetyGuardrailsReason(appCtx, s, _botSnapshot.value)
            if (blockedReason != null) {
                _notifPanelPinned.value = true
                stopBotWithSafetyReason(appCtx, blockedReason)
                return@launch
            }
            safetyPauseNotice = ""
            val installed = mgr.installBuiltinPrSocialExtension()
            if (installed is ExtensionImportResult.Success) {
                if (uiRuntimeHost == null) {
                    val hl = getOrCreateHeadlessHost(appCtx)
                    mgr.setRuntimeHost(hl)
                } else {
                    mgr.setRuntimeHost(uiRuntimeHost)
                }
                mgr.syncBackgroundWorkers()
                // Wait up to 2.5s for background WebView worker registration
                var waited = 0
                while (!mgr.hasBackgroundWorker(BuiltinPrSocialExtensionSource.EXTENSION_ID) && waited < 25) {
                    delay(100L)
                    waited++
                }
                delay(280L)
                _notifPanelPinned.value = true
                MediaPlaybackService.setExtensionKeepAlive(appCtx, true, "Ando BOT • Mode arrière-plan")
                val optsObj = JSONObject().apply {
                    put("neverStop", _botSnapshot.value.neverStop)
                    put("screenOff", true)
                    put("notifMode", _botSnapshot.value.notifModeEnabled)
                    put("headless", uiRuntimeHost == null)
                }
                mgr.evaluateInBackgroundWorker(
                    BuiltinPrSocialExtensionSource.EXTENSION_ID,
                    "window.__andoBotNativeCmd && window.__andoBotNativeCmd('start', ${optsObj});"
                )
                refreshSnapshotFromStorage(appCtx, mgr)
                ensureGuardrailWatchdog(appCtx)
            }
        }
    }

    fun stopBot(context: Context) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val mgr = extensionManager(appCtx)
        runtimeScope.launch {
            mgr.evaluateInBackgroundWorker(
                BuiltinPrSocialExtensionSource.EXTENSION_ID,
                "window.__andoBotNativeCmd && window.__andoBotNativeCmd('stop', {});"
            )
            mgr.setStorageValueSync(BuiltinPrSocialExtensionSource.EXTENSION_ID, "running", "false")
            refreshSnapshotFromStorage(appCtx, mgr)
            if (!_notifPanelPinned.value || !_botSnapshot.value.notifModeEnabled) {
                MediaPlaybackService.setExtensionKeepAlive(appCtx, false)
            } else {
                MediaPlaybackService.syncAndoBotNotification(appCtx, _botSnapshot.value, true)
            }
        }
    }

    fun captureSnapshot(context: Context) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val mgr = extensionManager(appCtx)
        runtimeScope.launch {
            if (mgr.hasBackgroundWorker(BuiltinPrSocialExtensionSource.EXTENSION_ID)) {
                mgr.evaluateInBackgroundWorker(
                    BuiltinPrSocialExtensionSource.EXTENSION_ID,
                    "window.__andoBotNativeCmd && window.__andoBotNativeCmd('snapshot', {});"
                )
            }
        }
    }

    fun setNotifModeEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val mgr = extensionManager(appCtx)
        _notifPanelPinned.value = enabled
        _botSnapshot.value = _botSnapshot.value.copy(notifModeEnabled = enabled)
        mgr.evaluateInBackgroundWorker(
            BuiltinPrSocialExtensionSource.EXTENSION_ID,
            "window.__andoBotNativeCmd && window.__andoBotNativeCmd('setNotifMode', { enabled: $enabled });"
        )
        runCatching {
            val rawOpts = JSONObject(mgr.getStorageSnapshotJson(BuiltinPrSocialExtensionSource.EXTENSION_ID))
                .optString("pendingOpts")
            val opts = if (rawOpts.isNotBlank()) JSONObject(rawOpts) else JSONObject()
            opts.put("notifMode", enabled)
            mgr.setStorageValueSync(BuiltinPrSocialExtensionSource.EXTENSION_ID, "pendingOpts", opts.toString())
        }
        val snap = _botSnapshot.value
        AndoBotWidgetProvider.updateAllWidgets(appCtx, snap)
        if (enabled) {
            MediaPlaybackService.syncAndoBotNotification(appCtx, snap, pinned = true)
        } else if (!snap.isRunning) {
            MediaPlaybackService.dismissAndoBotNotification(appCtx)
        } else {
            MediaPlaybackService.syncAndoBotNotification(appCtx, snap, pinned = false)
        }
    }

    fun dismissNotifPanel(context: Context) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        _notifPanelPinned.value = false
        if (_botSnapshot.value.isRunning) {
            stopBot(appCtx)
        }
        MediaPlaybackService.dismissAndoBotNotification(appCtx)
        AndoBotWidgetProvider.updateAllWidgets(appCtx, _botSnapshot.value)
    }

    private fun parseSnapshotFromStorageJson(rawStorageJson: String, fallbackNotifMode: Boolean): AndoBotSnapshot {
        val root = runCatching { JSONObject(rawStorageJson) }.getOrDefault(JSONObject())
        val isRunning = parseBooleanJson(root.opt("running")) ?: false

        val statsObj = parseJsonObjectField(root.opt("stats")) ?: JSONObject()
        val done = statsObj.optInt("done", 0)
        val skipped = statsObj.optInt("skipped", 0)
        val errors = statsObj.optInt("errors", 0)
        val lastAction = statsObj.optString("lastAction", "")

        val bugReportsArr = parseJsonArrayField(root.opt("bugReports")) ?: JSONArray()
        val bugs = maxOf(statsObj.optInt("bugs", 0), bugReportsArr.length())

        val summaryObj = parseJsonObjectField(root.opt("bugSummary"))
        val lastBugObj = summaryObj?.optJSONObject("lastBug")
            ?: if (bugReportsArr.length() > 0) bugReportsArr.optJSONObject(bugReportsArr.length() - 1) else null
        val lastBugSummary = if (lastBugObj != null) {
            val code = lastBugObj.optString("code", "bug")
            val notes = lastBugObj.optJSONArray("pageNotes")
            val firstNote = if (notes != null && notes.length() > 0) notes.optString(0) else ""
            if (firstNote.isNotBlank()) "$code : ${firstNote.take(80)}"
            else "$code : ${lastBugObj.optString("message", "").take(80)}"
        } else ""

        val optsObj = parseJsonObjectField(root.opt("pendingOpts"))
        val neverStop = optsObj?.optBoolean("neverStop", true) ?: true
        val screenOff = optsObj?.optBoolean("screenOff", true) ?: true
        val notifMode = optsObj?.optBoolean("notifMode", fallbackNotifMode) ?: fallbackNotifMode
        val host = optsObj?.optString("host").orEmpty().ifBlank { "pr.social" }

        val activeTaskObj = parseJsonObjectField(root.opt("activeTask"))
        val activeTaskUrl = activeTaskObj?.optString("url").orEmpty()

        val logsArr = parseJsonArrayField(root.opt("logs")) ?: JSONArray()
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val formattedLogs = buildList {
            val startIdx = (logsArr.length() - 8).coerceAtLeast(0)
            for (i in startIdx until logsArr.length()) {
                val item = logsArr.optJSONObject(i) ?: continue
                val ts = item.optLong("t", 0L)
                val msg = item.optString("text", "").trim()
                if (msg.isBlank()) continue
                val timeStr = if (ts > 0L) sdf.format(Date(ts)) else "--:--:--"
                add("[$timeStr] $msg")
            }
        }

        return AndoBotSnapshot(
            isRunning = isRunning,
            notifModeEnabled = notifMode,
            neverStop = neverStop,
            screenOff = screenOff,
            done = done,
            skipped = skipped,
            errors = errors,
            bugs = bugs,
            lastAction = lastAction,
            targetHost = host,
            activeTaskUrl = activeTaskUrl,
            lastBugSummary = lastBugSummary,
            recentLogs = formattedLogs,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun parseBooleanJson(value: Any?): Boolean? {
        return when (value) {
            is Boolean -> value
            is String -> when (value.trim().lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            }
            else -> null
        }
    }

    private fun parseJsonObjectField(value: Any?): JSONObject? {
        return when (value) {
            is JSONObject -> value
            is String -> runCatching { JSONObject(value) }.getOrNull()
            else -> null
        }
    }

    private fun parseJsonArrayField(value: Any?): JSONArray? {
        return when (value) {
            is JSONArray -> value
            is String -> runCatching { JSONArray(value) }.getOrNull()
            else -> null
        }
    }

    /**
     * Headless ExtensionRuntimeHost used whenever MainActivity is closed/destroyed
     * while Ando BOT continues operating inside MediaPlaybackService.
     */
    private class HeadlessBotRuntimeHost(
        private val appContext: Context,
        private val adBlockEngine: AdBlockEngine,
        private val extensionManager: ExtensionManager,
        private val downloadEngine: KestrelDownloadEngine,
        private val settingsStore: SettingsDataStore,
        private val scope: CoroutineScope
    ) : ExtensionRuntimeHost {

        private val headlessTabs = ConcurrentHashMap<String, BrowserTabState>()
        @Volatile
        private var currentHeadlessActiveId: String? = null

        private val tabManager = ChromiumTabManager(
            context = appContext,
            adBlockEngine = adBlockEngine,
            extensionManager = extensionManager,
            scope = scope,
            onTabUpdated = { tabId, reducer ->
                headlessTabs[tabId]?.let { cur ->
                    headlessTabs[tabId] = reducer(cur)
                }
            },
            onPageVisited = { _, _, _ -> },
            onAdBlocked = {},
            onNetworkRequestLogged = {},
            onConsoleLogged = {},
            onCredentialsDetected = {},
            onDownloadRequested = { info ->
                val fileName = URLUtil.guessFileName(info.url, info.contentDisposition, info.mimeType)
                scope.launch {
                    val s = runCatching { settingsStore.settingsFlow.first() }.getOrDefault(BrowserSettings())
                    downloadEngine.startDownload(
                        url = info.url,
                        requestedFileName = fileName,
                        mimeType = info.mimeType,
                        mode = DownloadMode.DIRECT,
                        safTreeUri = s.downloadSafFolderUri,
                        speedLimitKbps = s.downloadSpeedLimitKbps
                    )
                }
            },
            onFindMatchesUpdated = { _, _ -> },
            onFullscreenVideoChanged = { _, _ -> },
            onDataSaverBlockedImage = {
                scope.launch { settingsStore.incrementDataSaverBytes(95_000L) }
            }
        ).apply {
            scope.launch {
                val s = runCatching { settingsStore.settingsFlow.first() }.getOrDefault(BrowserSettings())
                onSettingsChanged(s)
            }
        }

        private fun BrowserTabState.toSnapshot(): TabSnapshotInfo = TabSnapshotInfo(
            stringId = id,
            numericId = extensionManager.getOrAssignNumericTabId(id),
            url = url,
            title = title,
            active = id == currentHeadlessActiveId
        )

        override fun getActiveTabInfo(): TabSnapshotInfo? {
            val active = currentHeadlessActiveId?.let { headlessTabs[it] } ?: headlessTabs.values.firstOrNull()
            return active?.toSnapshot()
        }

        override fun getAllTabsInfo(): List<TabSnapshotInfo> =
            headlessTabs.values.map { it.toSnapshot() }

        override fun getTabInfoByNumericId(numericId: Int): TabSnapshotInfo? {
            val strId = extensionManager.resolveTabStringId(numericId) ?: return null
            return headlessTabs[strId]?.toSnapshot()
        }

        override fun createTabForExtension(url: String, active: Boolean, onCreated: (TabSnapshotInfo?) -> Unit) {
            scope.launch(Dispatchers.Main.immediate) {
                val safeUrl = url.ifBlank { "https://pr.social/tasks?net=instagram" }
                val newTab = BrowserTabState(
                    url = safeUrl,
                    title = Uri.parse(safeUrl).host ?: "Ando BOT",
                    isBackgroundWorkerTab = true
                )
                headlessTabs[newTab.id] = newTab
                if (active || currentHeadlessActiveId == null) {
                    currentHeadlessActiveId = newTab.id
                }
                extensionManager.getOrAssignNumericTabId(newTab.id)
                val wv = tabManager.getOrCreateWebView(newTab)
                tabManager.ensureHeadlessLayout(wv)
                wv.onResume()
                wv.resumeTimers()
                onCreated(newTab.toSnapshot())
            }
        }

        override fun updateTabForExtension(
            numericTabId: Int,
            url: String?,
            active: Boolean?,
            onUpdated: (TabSnapshotInfo?, String?) -> Unit
        ) {
            scope.launch(Dispatchers.Main.immediate) {
                val strId = extensionManager.resolveTabStringId(numericTabId)
                val target = headlessTabs[strId]
                if (target == null) {
                    onUpdated(null, "Onglet introuvable ($numericTabId)")
                    return@launch
                }
                var updated = target
                val cleanUrl = url?.trim()?.takeIf { it.isNotBlank() }
                if (cleanUrl != null) {
                    updated = updated.copy(url = cleanUrl, isLoading = true, isBackgroundWorkerTab = true)
                    headlessTabs[target.id] = updated
                    if (tabManager.getWebViewIfAlive(target.id) != null) {
                        tabManager.loadUrlInTab(target.id, cleanUrl)
                    } else {
                        val wv = tabManager.getOrCreateWebView(updated)
                        tabManager.ensureHeadlessLayout(wv)
                    }
                }
                if (active == true) {
                    currentHeadlessActiveId = target.id
                }
                onUpdated(updated.toSnapshot(), null)
            }
        }

        override fun removeTabForExtension(numericTabIds: List<Int>, onDone: (String?) -> Unit) {
            scope.launch(Dispatchers.Main.immediate) {
                numericTabIds.forEach { numId ->
                    val strId = extensionManager.resolveTabStringId(numId)
                    if (strId != null) {
                        headlessTabs.remove(strId)
                        tabManager.destroyTab(strId, isPrivate = false)
                        if (currentHeadlessActiveId == strId) {
                            currentHeadlessActiveId = headlessTabs.keys.firstOrNull()
                        }
                    }
                }
                onDone(null)
            }
        }

        override fun evaluateJsInTab(tabId: String, jsCode: String, onDone: ((String?) -> Unit)?) {
            tabManager.executeScriptInTab(tabId, jsCode) {
                onDone?.invoke(null)
            }
        }

        override fun startDownloadFromExtension(url: String, filename: String, mode: String, refererUrl: String) {
            scope.launch {
                val s = runCatching { settingsStore.settingsFlow.first() }.getOrDefault(BrowserSettings())
                val safeName = filename.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    .ifBlank { "export_${System.currentTimeMillis()}.json" }
                downloadEngine.startDownload(
                    url = url,
                    requestedFileName = safeName,
                    mimeType = "",
                    mode = DownloadMode.DIRECT,
                    safTreeUri = s.downloadSafFolderUri,
                    speedLimitKbps = s.downloadSpeedLimitKbps,
                    refererUrl = refererUrl
                )
            }
        }

        override fun inspectM3u8VariantsJson(m3u8Url: String, refererUrl: String): String = "[]"

        override fun enableBackgroundMediaPlayback(): Boolean = true

        override fun setExtensionKeepAlive(enabled: Boolean, label: String): Boolean {
            MediaPlaybackService.setExtensionKeepAlive(appContext, enabled, label)
            tabManager.applyExtensionKeepAliveToAllWebViews(enabled)
            return true
        }
    }
}
