package com.example.engine

import android.os.Bundle
import java.util.UUID

enum class TabGroupColor(val id: String, val labelFr: String, val argb: Long) {
    CYAN("cyan", "Cyan", 0xFF06B6D4L),
    EMERALD("emerald", "Émeraude", 0xFF10B981L),
    AMBER("amber", "Ambre", 0xFFF59E0BL),
    ROSE("rose", "Rose", 0xFFF43F5EL),
    VIOLET("violet", "Violet", 0xFF8B5CF6L);

    companion object {
        fun fromId(id: String?): TabGroupColor? = entries.firstOrNull { it.id == id }
    }
}

data class BrowserTabState(
    val id: String = "tab_${UUID.randomUUID().toString().take(8)}",
    val url: String = "kestrel://start",
    val title: String = "Nouvel onglet",
    val isPrivate: Boolean = false,
    val isPinned: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isMuted: Boolean = false,
    val textZoomPercent: Int = 100,
    val isDesignMode: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecureHttps: Boolean = false,
    val adsBlockedInTab: Int = 0,
    val isHibernated: Boolean = false,
    val lastActiveAt: Long = System.currentTimeMillis(),
    val savedWebState: Bundle? = null,
    val offlineHtmlOverride: String? = null,
    val thumbnailPath: String? = null,
    val faviconHost: String? = null,
    val isTranslatedToFrench: Boolean = false,
    val phishingWarning: PhishingWarningResult? = null,
    val isBackgroundWorkerTab: Boolean = false,
    val groupId: String? = null,
    val groupName: String? = null,
    val groupColor: TabGroupColor? = null,
    val discoveredRssFeedUrl: String? = null,
    val themeColorArgb: Int? = null
)

data class SystemResourceSnapshot(
    val activeWebViewsInMemory: Int,
    val hibernatedTabsCount: Int,
    val totalTabsCount: Int,
    val appUsedMemoryMb: Long,
    val systemAvailableMemoryMb: Long,
    val maxActiveTabsLimit: Int
)
