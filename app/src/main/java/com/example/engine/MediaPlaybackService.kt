package com.example.engine

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.widget.KestrelSearchWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BackgroundMediaStatus(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val title: String = "",
    val host: String = "",
    val tabId: String = "",
    val isExtensionKeepAlive: Boolean = false,
    val isBotPanelActive: Boolean = false,
    val botPanelPinned: Boolean = false
)

/**
 * Foreground Service keeping background web playback and headless Ando BOT automation alive
 * when Kestrel is closed or the screen is off, plus serving the live Notification Log & Panel Mode.
 */
class MediaPlaybackService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        when (intent?.action) {
            ACTION_BOT_START -> {
                acquireLocks()
                val prev = _status.value
                _status.value = prev.copy(
                    isExtensionKeepAlive = true,
                    isBotPanelActive = true,
                    botPanelPinned = true,
                    title = if (prev.isActive) prev.title else "Ando BOT • Démarrage…",
                    host = if (prev.isActive) prev.host else "pr.social"
                )
                ensureForegroundStarted()
                KestrelBotRuntime.startBot(applicationContext)
                return START_STICKY
            }

            ACTION_BOT_STOP -> {
                ensureForegroundStarted()
                KestrelBotRuntime.stopBot(applicationContext)
                val keepPinned = KestrelBotRuntime.notifPanelPinned.value &&
                    KestrelBotRuntime.botSnapshot.value.notifModeEnabled
                val prev = _status.value
                if (!keepPinned && !prev.isActive) {
                    _status.value = BackgroundMediaStatus()
                    releaseLocksAndFocus()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                } else {
                    _status.value = prev.copy(
                        isExtensionKeepAlive = false,
                        isBotPanelActive = keepPinned,
                        botPanelPinned = keepPinned
                    )
                    updateNotification()
                    return START_STICKY
                }
            }

            ACTION_BOT_SNAPSHOT -> {
                acquireLocks()
                val prev = _status.value
                _status.value = prev.copy(isBotPanelActive = true)
                ensureForegroundStarted()
                KestrelBotRuntime.captureSnapshot(applicationContext)
                updateNotification()
                return START_STICKY
            }

            ACTION_BOT_TOGGLE_NOTIF -> {
                val snap = KestrelBotRuntime.botSnapshot.value
                val next = !(snap.notifModeEnabled && KestrelBotRuntime.notifPanelPinned.value)
                if (next) {
                    acquireLocks()
                    _status.value = _status.value.copy(isBotPanelActive = true, botPanelPinned = true)
                    ensureForegroundStarted()
                }
                KestrelBotRuntime.setNotifModeEnabled(applicationContext, next)
                if (!next && !snap.isRunning && !_status.value.isActive) {
                    _status.value = BackgroundMediaStatus()
                    releaseLocksAndFocus()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                updateNotification()
                return START_STICKY
            }

            ACTION_BOT_REFRESH_NOTIF -> {
                val snap = KestrelBotRuntime.botSnapshot.value
                val pinned = intent.getBooleanExtra(EXTRA_PINNED, KestrelBotRuntime.notifPanelPinned.value)
                val prev = _status.value
                if (!snap.isRunning && !pinned && !prev.isActive && !prev.isExtensionKeepAlive) {
                    _status.value = BackgroundMediaStatus()
                    releaseLocksAndFocus()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (snap.isRunning || pinned) {
                    acquireLocks()
                }
                _status.value = prev.copy(
                    isBotPanelActive = snap.isRunning || pinned,
                    botPanelPinned = pinned,
                    isExtensionKeepAlive = snap.isRunning || prev.isExtensionKeepAlive,
                    title = if (prev.isActive) prev.title else "Ando BOT • Mode notification",
                    host = if (prev.isActive) prev.host else snap.targetHost
                )
                ensureForegroundStarted()
                updateNotification()
                return START_STICKY
            }

            ACTION_BOT_DISMISS_NOTIF -> {
                val prev = _status.value
                _status.value = prev.copy(isBotPanelActive = false, botPanelPinned = false)
                if (!prev.isActive && !prev.isExtensionKeepAlive) {
                    _status.value = BackgroundMediaStatus()
                    releaseLocksAndFocus()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                ensureForegroundStarted()
                updateNotification()
                return START_STICKY
            }

            ACTION_STOP -> {
                _status.value = BackgroundMediaStatus()
                onCommandFromNotification?.invoke(ACTION_STOP)
                if (KestrelBotRuntime.botSnapshot.value.isRunning) {
                    KestrelBotRuntime.stopBot(applicationContext)
                }
                releaseLocksAndFocus()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_EXTENSION_KEEP_ALIVE -> {
                val label = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Extension active écran éteint" }
                val prev = _status.value
                _status.value = prev.copy(
                    isExtensionKeepAlive = true,
                    title = if (prev.isActive) prev.title else label,
                    host = if (prev.isActive) prev.host else "Tâche en arrière-plan"
                )
                acquireLocks()
                ensureForegroundStarted()
                updateNotification()
                return START_STICKY
            }

            ACTION_STOP_EXTENSION_KEEP_ALIVE -> {
                val prev = _status.value
                if (!prev.isActive && !prev.botPanelPinned) {
                    _status.value = BackgroundMediaStatus()
                    releaseLocksAndFocus()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                } else {
                    _status.value = prev.copy(isExtensionKeepAlive = false)
                    ensureForegroundStarted()
                    updateNotification()
                    return START_STICKY
                }
            }

            ACTION_TOGGLE_PLAY_PAUSE -> {
                val nowPaused = !_status.value.isPaused
                _status.value = _status.value.copy(isPaused = nowPaused)
                if (!nowPaused) {
                    acquireLocks()
                }
                onCommandFromNotification?.invoke(ACTION_TOGGLE_PLAY_PAUSE)
                updateNotification()
                return START_STICKY
            }

            ACTION_UPDATE_METADATA -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Lecture audio/vidéo active" }
                val host = intent.getStringExtra(EXTRA_HOST).orEmpty()
                val tabId = intent.getStringExtra(EXTRA_TAB_ID).orEmpty().ifBlank { _status.value.tabId }
                val isPaused = intent.getBooleanExtra(EXTRA_PAUSED, false)
                _status.value = _status.value.copy(
                    isActive = true,
                    isPaused = isPaused,
                    title = title,
                    host = host,
                    tabId = tabId
                )
                if (!isPaused) {
                    acquireLocks()
                }
                ensureForegroundStarted()
                updateNotification()
                return START_STICKY
            }

            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Lecture vidéo/audio écran éteint" }
                val host = intent?.getStringExtra(EXTRA_HOST).orEmpty()
                val tabId = intent?.getStringExtra(EXTRA_TAB_ID).orEmpty().ifBlank { _status.value.tabId }
                _status.value = _status.value.copy(
                    isActive = true,
                    isPaused = false,
                    title = title,
                    host = host,
                    tabId = tabId
                )
                acquireLocks()
                ensureForegroundStarted()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseLocksAndFocus()
        _status.value = BackgroundMediaStatus()
        super.onDestroy()
    }

    private fun ensureForegroundStarted() {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kestrel:BackgroundMediaWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(8L * 60L * 60L * 1000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(lockMode, "kestrel:BackgroundMediaWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocksAndFocus() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): android.app.Notification {
        val state = _status.value
        val snap = KestrelBotRuntime.botSnapshot.value
        val botPanelMode = snap.isRunning || state.isBotPanelActive || state.botPanelPinned

        if (botPanelMode && !state.isActive) {
            return buildAndoBotPanelNotification(snap, state)
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MediaPlaybackService::class.java).apply { action = ACTION_TOGGLE_PLAY_PAUSE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, MediaPlaybackService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleLabel = if (state.isPaused) "Reprendre" else "Pause"
        val subtitle = when {
            snap.isRunning -> "Lecture + Ando BOT (${snap.done} OK • ${snap.skipped} Prises)"
            state.isExtensionKeepAlive && !state.isActive -> "Extension active même écran éteint (WakeLock + Wi-Fi)"
            state.isExtensionKeepAlive && state.isActive -> "Lecture + Extension écran éteint • ${state.host}"
            state.host.isNotBlank() -> "Lecture écran éteint • ${state.host}"
            else -> "Lecture vidéo/audio en arrière-plan"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ando_bot_notif)
            .setContentTitle(state.title.ifBlank { "Kestrel" })
            .setContentText(subtitle)
            .setContentIntent(openAppIntent)
            .setOngoing(state.isExtensionKeepAlive || !state.isPaused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
        if (state.isActive) {
            builder.addAction(
                if (state.isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                toggleLabel,
                toggleIntent
            )
        }
        if (snap.isRunning) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "■ Stop BOT",
                createBotServicePendingIntent(this, ACTION_BOT_STOP, 202)
            )
        }
        return builder
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Arrêter", stopIntent)
            .build()
    }

    private fun buildAndoBotPanelNotification(
        snap: AndoBotSnapshot,
        state: BackgroundMediaStatus
    ): android.app.Notification {
        val openPanelIntent = PendingIntent.getActivity(
            this,
            210,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(KestrelSearchWidgetProvider.EXTRA_WIDGET_ACTION, KestrelSearchWidgetProvider.ACTION_OPEN_ANDO_BOT)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusTitle = if (snap.isRunning) {
            "Ando BOT • ACTIF (${snap.done} OK • ${snap.skipped} Prises)"
        } else {
            "Ando BOT • Panel prêt (${snap.done} OK • ${snap.bugs} Bugs)"
        }

        val lastLog = snap.recentLogs.lastOrNull()
        val summaryLine = when {
            !lastLog.isNullOrBlank() -> lastLog
            snap.lastBugSummary.isNotBlank() -> "⚠ ${snap.lastBugSummary}"
            else -> "${snap.targetHost} • Sans image & écran éteint"
        }

        val inbox = NotificationCompat.InboxStyle()
            .setBigContentTitle(statusTitle)
            .setSummaryText("Validées: ${snap.done} • Prises: ${snap.skipped} • Bugs: ${snap.bugs}")

        if (snap.lastBugSummary.isNotBlank()) {
            inbox.addLine("⚠ ${snap.lastBugSummary.take(90)}")
        }
        val lines = snap.recentLogs.takeLast(6)
        if (lines.isEmpty()) {
            inbox.addLine("Console prête — appuie sur ▶ Démarrer sans ouvrir Kestrel.")
        } else {
            lines.forEach { line -> inbox.addLine(line.take(105)) }
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ando_bot_notif)
            .setColor(0xFF10B981.toInt())
            .setContentTitle(statusTitle)
            .setContentText(summaryLine)
            .setStyle(inbox)
            .setContentIntent(openPanelIntent)
            .setOngoing(snap.isRunning || state.isExtensionKeepAlive)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (snap.isRunning) {
            builder.addAction(
                android.R.drawable.ic_media_pause,
                "■ Stop",
                createBotServicePendingIntent(this, ACTION_BOT_STOP, 202)
            )
        } else {
            builder.addAction(
                android.R.drawable.ic_media_play,
                "▶ Démarrer",
                createBotServicePendingIntent(this, ACTION_BOT_START, 201)
            )
        }

        builder.addAction(
            android.R.drawable.ic_menu_camera,
            "◎ Capturer",
            createBotServicePendingIntent(this, ACTION_BOT_SNAPSHOT, 203)
        )

        if (snap.isRunning) {
            builder.addAction(
                android.R.drawable.ic_menu_view,
                "⊞ Panel",
                openPanelIntent
            )
        } else {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "✕ Masquer",
                createBotServicePendingIntent(this, ACTION_BOT_DISMISS_NOTIF, 205)
            )
        }

        return builder.build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Ando BOT & Arrière-plan Kestrel",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Logs en direct et panneau de contrôle Ando BOT + lecture en arrière-plan"
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "kestrel_media_playback"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.action.MEDIA_START"
        const val ACTION_START_EXTENSION_KEEP_ALIVE = "com.example.action.EXT_KEEP_ALIVE_START"
        const val ACTION_STOP_EXTENSION_KEEP_ALIVE = "com.example.action.EXT_KEEP_ALIVE_STOP"
        const val ACTION_UPDATE_METADATA = "com.example.action.MEDIA_UPDATE_METADATA"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.action.MEDIA_TOGGLE"
        const val ACTION_PAUSE_FROM_FOCUS = "com.example.action.MEDIA_PAUSE_FOCUS"
        const val ACTION_RESUME_FROM_FOCUS = "com.example.action.MEDIA_RESUME_FOCUS"
        const val ACTION_STOP = "com.example.action.MEDIA_STOP"

        const val ACTION_BOT_START = "com.example.action.ANDO_BOT_START"
        const val ACTION_BOT_STOP = "com.example.action.ANDO_BOT_STOP"
        const val ACTION_BOT_SNAPSHOT = "com.example.action.ANDO_BOT_SNAPSHOT"
        const val ACTION_BOT_TOGGLE_NOTIF = "com.example.action.ANDO_BOT_TOGGLE_NOTIF"
        const val ACTION_BOT_REFRESH_NOTIF = "com.example.action.ANDO_BOT_REFRESH_NOTIF"
        const val ACTION_BOT_DISMISS_NOTIF = "com.example.action.ANDO_BOT_DISMISS_NOTIF"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_HOST = "extra_host"
        const val EXTRA_TAB_ID = "extra_tab_id"
        const val EXTRA_PAUSED = "extra_paused"
        const val EXTRA_PINNED = "extra_pinned"

        private val _status = MutableStateFlow(BackgroundMediaStatus())
        val status: StateFlow<BackgroundMediaStatus> = _status.asStateFlow()

        @Volatile
        var onCommandFromNotification: ((String) -> Unit)? = null

        fun createBotServicePendingIntent(
            context: Context,
            actionName: String,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, MediaPlaybackService::class.java).apply {
                action = actionName
            }
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getService(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
        }

        fun syncAndoBotNotification(context: Context, snap: AndoBotSnapshot, pinned: Boolean) {
            val prev = _status.value
            val active = snap.isRunning || pinned
            _status.value = prev.copy(
                isBotPanelActive = active,
                botPanelPinned = pinned,
                isExtensionKeepAlive = snap.isRunning || prev.isExtensionKeepAlive,
                title = if (prev.isActive) prev.title else "Ando BOT • Mode notification",
                host = if (prev.isActive) prev.host else snap.targetHost
            )
            runCatching {
                val intent = Intent(context, MediaPlaybackService::class.java).apply {
                    action = ACTION_BOT_REFRESH_NOTIF
                    putExtra(EXTRA_PINNED, pinned)
                }
                if (active && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun dismissAndoBotNotification(context: Context) {
            val prev = _status.value
            _status.value = prev.copy(isBotPanelActive = false, botPanelPinned = false)
            if (!prev.isActive && !prev.isExtensionKeepAlive) {
                runCatching {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.cancel(NOTIFICATION_ID)
                }
            }
            runCatching {
                val intent = Intent(context, MediaPlaybackService::class.java).apply {
                    action = ACTION_BOT_DISMISS_NOTIF
                }
                context.startService(intent)
            }
        }

        fun start(context: Context, title: String, host: String, tabId: String = "") {
            runCatching {
                val intent = Intent(context, MediaPlaybackService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_HOST, host)
                    putExtra(EXTRA_TAB_ID, tabId)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun updateState(context: Context, title: String, host: String, tabId: String, isPaused: Boolean) {
            runCatching {
                val intent = Intent(context, MediaPlaybackService::class.java).apply {
                    action = ACTION_UPDATE_METADATA
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_HOST, host)
                    putExtra(EXTRA_TAB_ID, tabId)
                    putExtra(EXTRA_PAUSED, isPaused)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, MediaPlaybackService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }
        }

        fun setExtensionKeepAlive(context: Context, enabled: Boolean, label: String = "Extension active écran éteint") {
            val prev = _status.value
            _status.value = if (enabled) {
                prev.copy(
                    isExtensionKeepAlive = true,
                    title = if (prev.isActive) prev.title else label,
                    host = if (prev.isActive) prev.host else "Tâche en arrière-plan"
                )
            } else {
                if (prev.isActive || prev.botPanelPinned) prev.copy(isExtensionKeepAlive = false)
                else BackgroundMediaStatus()
            }
            runCatching {
                val intent = Intent(context, MediaPlaybackService::class.java).apply {
                    action = if (enabled) ACTION_START_EXTENSION_KEEP_ALIVE else ACTION_STOP_EXTENSION_KEEP_ALIVE
                    putExtra(EXTRA_TITLE, label)
                }
                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }
}
