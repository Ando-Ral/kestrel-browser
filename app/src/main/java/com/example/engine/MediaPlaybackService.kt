package com.example.engine

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BackgroundMediaStatus(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val title: String = "",
    val host: String = "",
    val tabId: String = "",
    val isExtensionKeepAlive: Boolean = false
)

/**
 * #19: Foreground Service keeping background web video/audio alive when Kestrel is minimized
 * or the screen is turned off ("écran veillé"), holding Partial WakeLock + WifiLock + AudioFocus.
 */
class MediaPlaybackService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (_status.value.isActive && !_status.value.isPaused) {
                    _status.value = _status.value.copy(isPaused = true)
                    onCommandFromNotification?.invoke(ACTION_PAUSE_FROM_FOCUS)
                    updateNotification()
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (_status.value.isActive && _status.value.isPaused) {
                    _status.value = _status.value.copy(isPaused = false)
                    acquireLocks()
                    onCommandFromNotification?.invoke(ACTION_RESUME_FROM_FOCUS)
                    updateNotification()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        when (intent?.action) {
            ACTION_STOP -> {
                _status.value = BackgroundMediaStatus(isActive = false, isExtensionKeepAlive = false)
                onCommandFromNotification?.invoke(ACTION_STOP)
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
                if (!prev.isActive) {
                    _status.value = BackgroundMediaStatus(isActive = false, isExtensionKeepAlive = false)
                    releaseLocksAndFocus()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                } else {
                    _status.value = prev.copy(isExtensionKeepAlive = false)
                    updateNotification()
                    return START_STICKY
                }
            }
            ACTION_TOGGLE_PLAY_PAUSE -> {
                val nowPaused = !_status.value.isPaused
                _status.value = _status.value.copy(isPaused = nowPaused)
                if (!nowPaused) {
                    acquireLocks()
                    requestAudioFocus()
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
                    requestAudioFocus()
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
                requestAudioFocus()
                ensureForegroundStarted()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseLocksAndFocus()
        _status.value = BackgroundMediaStatus(isActive = false)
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
                // Max 8h safety cap so CPU remains awake across long videos/podcasts when screen is off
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

    private fun requestAudioFocus() {
        runCatching {
            val am = audioManager ?: (getSystemService(Context.AUDIO_SERVICE) as? AudioManager).also {
                audioManager = it
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(audioFocusListener)
                    .build()
                    .also { audioFocusRequest = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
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
        runCatching {
            val am = audioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusListener)
            }
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): android.app.Notification {
        val state = _status.value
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
            state.isExtensionKeepAlive && !state.isActive -> "Extension active même écran éteint (WakeLock + Wi-Fi)"
            state.isExtensionKeepAlive && state.isActive -> "Lecture + Extension écran éteint • ${state.host}"
            state.host.isNotBlank() -> "Lecture écran éteint • ${state.host}"
            else -> "Lecture vidéo/audio en arrière-plan"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(state.title)
            .setContentText(subtitle)
            .setContentIntent(openAppIntent)
            .setOngoing(state.isExtensionKeepAlive || !state.isPaused)
            .setSilent(true)
        if (state.isActive) {
            builder.addAction(
                if (state.isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                toggleLabel,
                toggleIntent
            )
        }
        return builder
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Arrêter", stopIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Lecture Vidéo/Audio écran éteint",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Maintient le son des vidéos même lorsque l'écran est verrouillé ou l'application minimisée"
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
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_HOST = "extra_host"
        const val EXTRA_TAB_ID = "extra_tab_id"
        const val EXTRA_PAUSED = "extra_paused"

        private val _status = MutableStateFlow(BackgroundMediaStatus())
        val status: StateFlow<BackgroundMediaStatus> = _status.asStateFlow()

        @Volatile
        var onCommandFromNotification: ((String) -> Unit)? = null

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
