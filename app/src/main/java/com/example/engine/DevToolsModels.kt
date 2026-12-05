package com.example.engine

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

enum class NetworkRequestStatus {
    ALLOWED,
    BLOCKED_AD,
    BLOCKED_OFFLINE,
    BLOCKED_FIREWALL
}

enum class NetworkThrottleProfile(val id: String, val labelFr: String, val latencyMs: Long) {
    NORMAL("normal", "Normal", 0L),
    SLOW_3G("slow_3g", "3G Lente (Simulée)", 450L),
    OFFLINE("offline", "Hors-ligne", 0L)
}

data class NetworkLogEntry(
    val id: String = UUID.randomUUID().toString().take(8),
    val tabId: String,
    val method: String,
    val url: String,
    val host: String,
    val resourceType: String,
    val status: NetworkRequestStatus,
    val timestamp: Long = System.currentTimeMillis()
)

enum class ConsoleLogLevel {
    LOG,
    INFO,
    WARN,
    ERROR,
    COMMAND,
    RESULT
}

data class ConsoleLogEntry(
    val id: String = UUID.randomUUID().toString().take(8),
    val level: ConsoleLogLevel,
    val message: String,
    val source: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class DomInspectionResult(
    val title: String = "",
    val url: String = "",
    val doctype: String = "html",
    val elementCount: Int = 0,
    val scriptsCount: Int = 0,
    val stylesheetsCount: Int = 0,
    val imagesCount: Int = 0,
    val formsCount: Int = 0,
    val linksCount: Int = 0,
    val htmlSnippet: String = "",
    val metaTags: List<Pair<String, String>> = emptyList(),
    val outlinesActive: Boolean = false
)

data class SelectedDomNode(
    val selector: String = "",
    val tagName: String = "",
    val idAttr: String = "",
    val classList: String = "",
    val innerText: String = "",
    val computedColor: String = "",
    val computedBg: String = "",
    val fontSize: String = "",
    val display: String = ""
)

data class WebVitalsReport(
    val ttfbMs: Long = 0L,
    val fcpMs: Long = 0L,
    val lcpMs: Long = 0L,
    val domInteractiveMs: Long = 0L,
    val requestCount: Int = 0,
    val transferKb: Long = 0L
)

data class CssThemeAnalysis(
    val colorScheme: String = "light",
    val themeColorMeta: String = "",
    val bodyBgColor: String = "",
    val bodyTextColor: String = "",
    val primaryHeadingFont: String = "",
    val bodyFont: String = "",
    val fonts: List<String> = emptyList(),
    val dominantColors: List<String> = emptyList(),
    val stylesheetsCount: Int = 0,
    val inlineStylesCount: Int = 0,
    val cssVariablesCount: Int = 0,
    val cssVariableSamples: List<Pair<String, String>> = emptyList(),
    val frameworkHints: List<String> = emptyList()
)

data class StorageInspectionResult(
    val localStorageItems: List<Pair<String, String>> = emptyList(),
    val sessionStorageItems: List<Pair<String, String>> = emptyList(),
    val cookiesList: List<Pair<String, String>> = emptyList(),
    val loadTimeMs: Long = 0L,
    val domInteractiveMs: Long = 0L
)

data class PendingCredentialSave(
    val host: String,
    val origin: String,
    val username: String,
    val password: String
)

object HarExporter {
    fun buildHarJson(tabTitle: String, tabUrl: String, entries: List<NetworkLogEntry>): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val entriesArr = JSONArray()
        entries.forEach { e ->
            val statusCode = when (e.status) {
                NetworkRequestStatus.ALLOWED -> 200
                NetworkRequestStatus.BLOCKED_AD,
                NetworkRequestStatus.BLOCKED_OFFLINE,
                NetworkRequestStatus.BLOCKED_FIREWALL -> 0
            }
            entriesArr.put(
                JSONObject().apply {
                    put("startedDateTime", iso.format(Date(e.timestamp)))
                    put("time", 12)
                    put(
                        "request",
                        JSONObject().apply {
                            put("method", e.method)
                            put("url", e.url)
                            put("httpVersion", "HTTP/2.0")
                        }
                    )
                    put(
                        "response",
                        JSONObject().apply {
                            put("status", statusCode)
                            put("statusText", e.status.name)
                            put("content", JSONObject().apply { put("mimeType", e.resourceType) })
                        }
                    )
                }
            )
        }
        return JSONObject().apply {
            put(
                "log",
                JSONObject().apply {
                    put("version", "1.2")
                    put("creator", JSONObject().apply {
                        put("name", "Kestrel Browser")
                        put("version", "2.0")
                    })
                    put(
                        "pages",
                        JSONArray().put(
                            JSONObject().apply {
                                put("id", "page_1")
                                put("title", tabTitle)
                                put("url", tabUrl)
                            }
                        )
                    )
                    put("entries", entriesArr)
                }
            )
        }.toString(2)
    }
}
