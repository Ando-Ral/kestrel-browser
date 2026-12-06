package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.engine.AndoBotSnapshot
import com.example.engine.KestrelBotRuntime
import com.example.engine.MediaPlaybackService

/**
 * Home screen widget for Ando BOT: displays live automation status, KPIs, and console logs,
 * and launches Start/Stop/Snapshot/Notification Panel commands headlessly via MediaPlaybackService.
 */
class AndoBotWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        KestrelBotRuntime.ensureInitialized(context)
        val snap = KestrelBotRuntime.botSnapshot.value
        for (appWidgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context, snap))
        }
    }

    companion object {
        fun updateAllWidgets(context: Context, snap: AndoBotSnapshot = KestrelBotRuntime.botSnapshot.value) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(context) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(context, AndoBotWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = buildRemoteViews(context, snap)
                mgr.updateAppWidget(ids, views)
            }
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val mgr = AppWidgetManager.getInstance(context) ?: return false
            if (!mgr.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, AndoBotWidgetProvider::class.java)
            val callback = PendingIntent.getBroadcast(
                context,
                320,
                Intent(context, AndoBotWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return runCatching { mgr.requestPinAppWidget(provider, null, callback) }.getOrDefault(false)
        }

        private fun buildRemoteViews(context: Context, snap: AndoBotSnapshot): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.ando_bot_widget)

            views.setTextViewText(R.id.ando_widget_host, "${snap.targetHost} • Sans image & écran éteint")
            views.setTextViewText(R.id.ando_widget_kpi_done, snap.done.toString())
            views.setTextViewText(R.id.ando_widget_kpi_skip, snap.skipped.toString())
            views.setTextViewText(R.id.ando_widget_kpi_bugs, snap.bugs.toString())

            if (snap.isRunning) {
                views.setTextViewText(R.id.ando_widget_status_pill, "ACTIF")
                views.setTextColor(R.id.ando_widget_status_pill, 0xFF34D399.toInt())
                views.setInt(R.id.ando_widget_status_pill, "setBackgroundResource", R.drawable.bg_ando_widget_pill_on)

                views.setTextViewText(R.id.ando_widget_btn_toggle, "■ Stop")
                views.setTextColor(R.id.ando_widget_btn_toggle, 0xFFFFFFFF.toInt())
                views.setInt(R.id.ando_widget_btn_toggle, "setBackgroundResource", R.drawable.bg_ando_widget_btn_red)
                views.setOnClickPendingIntent(
                    R.id.ando_widget_btn_toggle,
                    MediaPlaybackService.createBotServicePendingIntent(
                        context,
                        MediaPlaybackService.ACTION_BOT_STOP,
                        302
                    )
                )
            } else {
                views.setTextViewText(R.id.ando_widget_status_pill, "ARRÊTÉ")
                views.setTextColor(R.id.ando_widget_status_pill, 0xFF9CA3AF.toInt())
                views.setInt(R.id.ando_widget_status_pill, "setBackgroundResource", R.drawable.bg_ando_widget_pill_off)

                views.setTextViewText(R.id.ando_widget_btn_toggle, "▶ Démarrer")
                views.setTextColor(R.id.ando_widget_btn_toggle, 0xFF022C22.toInt())
                views.setInt(R.id.ando_widget_btn_toggle, "setBackgroundResource", R.drawable.bg_ando_widget_btn_green)
                views.setOnClickPendingIntent(
                    R.id.ando_widget_btn_toggle,
                    MediaPlaybackService.createBotServicePendingIntent(
                        context,
                        MediaPlaybackService.ACTION_BOT_START,
                        301
                    )
                )
            }

            val logText = buildString {
                if (snap.lastBugSummary.isNotBlank()) {
                    append("⚠ ").append(snap.lastBugSummary.take(72))
                    if (snap.recentLogs.isNotEmpty()) append('\n')
                }
                val lines = snap.recentLogs.takeLast(if (snap.lastBugSummary.isNotBlank()) 3 else 4)
                if (lines.isEmpty()) {
                    append("Journal prêt — appuie sur ▶ Démarrer sans ouvrir l'app.")
                } else {
                    append(lines.joinToString("\n"))
                }
            }
            views.setTextViewText(R.id.ando_widget_logs, logText)

            val notifLabel = if (snap.notifModeEnabled && KestrelBotRuntime.notifPanelPinned.value) {
                "🔔 On"
            } else {
                "🔔 Notif"
            }
            views.setTextViewText(R.id.ando_widget_btn_notif, notifLabel)
            views.setTextColor(
                R.id.ando_widget_btn_notif,
                if (snap.notifModeEnabled && KestrelBotRuntime.notifPanelPinned.value) 0xFF34D399.toInt() else 0xFFCBD5E1.toInt()
            )

            views.setOnClickPendingIntent(
                R.id.ando_widget_btn_snap,
                MediaPlaybackService.createBotServicePendingIntent(
                    context,
                    MediaPlaybackService.ACTION_BOT_SNAPSHOT,
                    303
                )
            )
            views.setOnClickPendingIntent(
                R.id.ando_widget_btn_notif,
                MediaPlaybackService.createBotServicePendingIntent(
                    context,
                    MediaPlaybackService.ACTION_BOT_TOGGLE_NOTIF,
                    304
                )
            )

            val openPanelPi = PendingIntent.getActivity(
                context,
                305,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(
                        KestrelSearchWidgetProvider.EXTRA_WIDGET_ACTION,
                        KestrelSearchWidgetProvider.ACTION_OPEN_ANDO_BOT
                    )
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.ando_widget_btn_panel, openPanelPi)
            views.setOnClickPendingIntent(R.id.ando_widget_logs, openPanelPi)

            return views
        }
    }
}
