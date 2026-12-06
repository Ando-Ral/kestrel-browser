package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

/**
 * #93: Home screen quick search widget launching Kestrel into Omnibox, Voice Search,
 * Private Mode, or Bookmarks.
 */
class KestrelSearchWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.kestrel_search_widget)
            views.setOnClickPendingIntent(
                R.id.widget_search_btn,
                createActionPendingIntent(context, ACTION_SEARCH, 101)
            )
            views.setOnClickPendingIntent(
                R.id.widget_voice_btn,
                createActionPendingIntent(context, ACTION_VOICE, 102)
            )
            views.setOnClickPendingIntent(
                R.id.widget_private_btn,
                createActionPendingIntent(context, ACTION_PRIVATE, 103)
            )
            views.setOnClickPendingIntent(
                R.id.widget_bookmarks_btn,
                createActionPendingIntent(context, ACTION_BOOKMARKS, 104)
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun createActionPendingIntent(
        context: Context,
        actionName: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WIDGET_ACTION, actionName)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val EXTRA_WIDGET_ACTION = "kestrel_widget_action"
        const val ACTION_SEARCH = "search"
        const val ACTION_VOICE = "voice"
        const val ACTION_PRIVATE = "private"
        const val ACTION_BOOKMARKS = "bookmarks"
        const val ACTION_OPEN_ANDO_BOT = "open_ando_bot"
    }
}
