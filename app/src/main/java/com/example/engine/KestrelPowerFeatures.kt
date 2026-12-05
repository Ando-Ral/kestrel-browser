package com.example.engine

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.util.Xml
import com.example.data.local.UserscriptEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

// ============================================================================
// 1. Biometric & Device Credential Gate Helper
// ============================================================================

object BiometricAuthHelper {

    fun isDeviceAuthenticationAvailable(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val hasDeviceLock = km?.isDeviceSecure == true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bm = context.getSystemService(BiometricManager::class.java)
            val canAuth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bm?.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                bm?.canAuthenticate()
            }
            if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) return true
        }
        return hasDeviceLock
    }

    fun authenticate(
        activity: Activity,
        title: String,
        subtitle: String,
        onLaunchConfirmCredentialIntent: (Intent) -> Unit,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bm = activity.getSystemService(BiometricManager::class.java)
            val status = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bm?.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                bm?.canAuthenticate()
            }
            if (status == BiometricManager.BIOMETRIC_SUCCESS || km?.isDeviceSecure == true) {
                val builder = BiometricPrompt.Builder(activity)
                    .setTitle(title)
                    .setSubtitle(subtitle)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else {
                    @Suppress("DEPRECATION")
                    builder.setDeviceCredentialAllowed(true)
                }
                val prompt = builder.build()
                prompt.authenticate(
                    CancellationSignal(),
                    activity.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            onError(errString?.toString() ?: "Authentification annulée")
                        }

                        override fun onAuthenticationFailed() {
                            // User can retry within system prompt
                        }
                    }
                )
                return
            }
        }

        @Suppress("DEPRECATION")
        val confirmIntent = km?.createConfirmDeviceCredentialIntent(title, subtitle)
        if (confirmIntent != null) {
            onLaunchConfirmCredentialIntent(confirmIntent)
        } else {
            onError("Aucun verrouillage biométrique ou code PIN configuré sur cet appareil.")
        }
    }
}

// ============================================================================
// 2. Userscript Parser & Injector (.user.js)
// ============================================================================

object UserscriptCodec {

    fun parse(rawSource: String, existingId: String? = null): UserscriptEntity {
        var name = "Userscript Kestrel"
        var namespace = "kestrel.local"
        var version = "1.0"
        var description = ""
        var runAt = "document_end"
        val matches = mutableListOf<String>()
        val excludes = mutableListOf<String>()

        val metaBlockRegex = Regex("""//\s*==UserScript==(.*?)//\s*==/UserScript==""", RegexOption.DOT_MATCHES_ALL)
        val metaMatch = metaBlockRegex.find(rawSource)
        if (metaMatch != null) {
            val lines = metaMatch.groupValues[1].lines()
            for (line in lines) {
                val trimmed = line.trim().removePrefix("//").trim()
                if (!trimmed.startsWith("@")) continue
                val parts = trimmed.split(Regex("\\s+"), limit = 2)
                if (parts.size < 2) continue
                val key = parts[0].lowercase()
                val value = parts[1].trim()
                when (key) {
                    "@name" -> if (value.isNotBlank()) name = value
                    "@namespace" -> if (value.isNotBlank()) namespace = value
                    "@version" -> if (value.isNotBlank()) version = value
                    "@description" -> description = value
                    "@match", "@include" -> if (value.isNotBlank()) matches.add(normalizeIncludePattern(value))
                    "@exclude", "@exclude-match" -> if (value.isNotBlank()) excludes.add(normalizeIncludePattern(value))
                    "@run-at" -> runAt = when (value.lowercase()) {
                        "document-start", "document_start" -> "document_start"
                        "document-idle", "document_idle" -> "document_idle"
                        else -> "document_end"
                    }
                }
            }
        }
        if (matches.isEmpty()) {
            matches.add("*://*/*")
        }
        return UserscriptEntity(
            id = existingId ?: "us_${UUID.randomUUID().toString().take(8)}",
            name = name,
            namespace = namespace,
            version = version,
            description = description,
            matchPatternsJson = JSONArray(matches.distinct()).toString(),
            excludePatternsJson = JSONArray(excludes.distinct()).toString(),
            runAt = runAt,
            code = rawSource,
            enabled = true,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun normalizeIncludePattern(raw: String): String {
        val t = raw.trim()
        return if (t == "*") "*://*/*" else t
    }

    fun decodePatterns(json: String): List<String> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i).trim()
                if (v.isNotBlank()) add(v)
            }
        }
    }.getOrDefault(emptyList())

    fun matchesUrl(url: String, script: UserscriptEntity): Boolean {
        val includes = decodePatterns(script.matchPatternsJson).ifEmpty { listOf("*://*/*") }
        val excludes = decodePatterns(script.excludePatternsJson)
        val matched = includes.any { ExtensionManifestParser.matchesWebExtPattern(url, it) }
        val excluded = excludes.any { ExtensionManifestParser.matchesWebExtPattern(url, it) }
        return matched && !excluded
    }

    fun buildInjectionBundle(
        scripts: List<UserscriptEntity>,
        url: String,
        phase: String
    ): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return ""
        val matching = scripts.filter { s ->
            s.enabled &&
                ((phase == "document_start" && s.runAt == "document_start") ||
                    (phase != "document_start" && s.runAt != "document_start")) &&
                matchesUrl(url, s)
        }
        if (matching.isEmpty()) return ""

        val sb = StringBuilder()
        matching.forEach { script ->
            val safeId = JSONObject.quote("kestrel_gm_${script.id}_")
            val infoJson = JSONObject().apply {
                put("script", JSONObject().apply {
                    put("name", script.name)
                    put("version", script.version)
                    put("namespace", script.namespace)
                    put("description", script.description)
                })
                put("scriptHandler", "Kestrel Userscripts")
            }.toString()
            sb.append("(function(){\n")
            sb.append("try {\n")
            sb.append("var __prefix = $safeId;\n")
            sb.append("var GM_info = $infoJson;\n")
            sb.append("var unsafeWindow = window;\n")
            sb.append("function GM_getValue(k, d){ try { var v = localStorage.getItem(__prefix + k); return v === null ? d : JSON.parse(v); } catch(e){ return d; } }\n")
            sb.append("function GM_setValue(k, v){ try { localStorage.setItem(__prefix + k, JSON.stringify(v)); } catch(e){} }\n")
            sb.append("function GM_deleteValue(k){ try { localStorage.removeItem(__prefix + k); } catch(e){} }\n")
            sb.append("function GM_addStyle(css){ try { var st = document.createElement('style'); st.textContent = String(css || ''); (document.head || document.documentElement).appendChild(st); return st; } catch(e){ return null; } }\n")
            sb.append("var GM = { info: GM_info, getValue: function(k, d){ return Promise.resolve(GM_getValue(k, d)); }, setValue: function(k, v){ GM_setValue(k, v); return Promise.resolve(); }, deleteValue: function(k){ GM_deleteValue(k); return Promise.resolve(); }, addStyle: GM_addStyle };\n")
            sb.append(script.code).append('\n')
            sb.append("} catch(err) { console.warn('[KestrelUserscript:${script.name.replace("'", "")}]', err); }\n")
            sb.append("})();\n")
        }
        return sb.toString()
    }
}

// ============================================================================
// 3. Tab Session Codec (Saved Tab Sessions & Auto Archives)
// ============================================================================

data class SavedTabSnapshot(
    val url: String,
    val title: String,
    val isPinned: Boolean = false,
    val groupId: String? = null,
    val groupName: String? = null,
    val groupColorId: String? = null
)

object TabSessionCodec {
    fun encode(tabs: List<BrowserTabState>): String {
        val arr = JSONArray()
        tabs.filter { !it.isPrivate && !it.isBackgroundWorkerTab }.forEach { tab ->
            arr.put(
                JSONObject().apply {
                    put("url", tab.url)
                    put("title", tab.title)
                    put("isPinned", tab.isPinned)
                    tab.groupId?.let { put("groupId", it) }
                    tab.groupName?.let { put("groupName", it) }
                    tab.groupColor?.id?.let { put("groupColorId", it) }
                }
            )
        }
        return arr.toString()
    }

    fun decode(json: String): List<SavedTabSnapshot> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isBlank()) continue
                add(
                    SavedTabSnapshot(
                        url = url,
                        title = obj.optString("title").ifBlank { url },
                        isPinned = obj.optBoolean("isPinned", false),
                        groupId = obj.optString("groupId").ifBlank { null },
                        groupName = obj.optString("groupName").ifBlank { null },
                        groupColorId = obj.optString("groupColorId").ifBlank { null }
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

// ============================================================================
// 4. RSS / Atom Feed Engine
// ============================================================================

data class ParsedRssItem(
    val title: String,
    val link: String,
    val summary: String,
    val publishedLabel: String
)

data class ParsedRssFeed(
    val title: String,
    val siteUrl: String,
    val feedUrl: String,
    val items: List<ParsedRssItem>
)

object RssFeedEngine {
    private val htmlTagRegex = Regex("<[^>]*>")

    suspend fun fetchAndParseFeed(feedUrl: String): Result<ParsedRssFeed> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = feedUrl.trim()
            require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
                "URL de flux RSS/Atom invalide."
            }
            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 12000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
                setRequestProperty("User-Agent", "KestrelBrowser/2.0 (Android; RSS Reader)")
            }
            val xml = try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Erreur serveur RSS (HTTP $code)")
                }
                conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
            } finally {
                conn.disconnect()
            }
            parseXml(xml, cleanUrl)
        }
    }

    fun parseXml(xml: String, feedUrl: String): ParsedRssFeed {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        var feedTitle = Uri.parse(feedUrl).host ?: feedUrl
        var siteUrl = ""
        val items = mutableListOf<ParsedRssItem>()

        var inItem = false
        var currentTag = ""
        var itemTitle = ""
        var itemLink = ""
        var itemSummary = ""
        var itemDate = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.orEmpty().lowercase()
                    currentTag = tag
                    if (tag == "item" || tag == "entry") {
                        inItem = true
                        itemTitle = ""
                        itemLink = ""
                        itemSummary = ""
                        itemDate = ""
                    } else if (tag == "link") {
                        val rel = parser.getAttributeValue(null, "rel")?.lowercase()
                        val href = parser.getAttributeValue(null, "href").orEmpty().trim()
                        if (href.isNotBlank()) {
                            if (inItem) {
                                if (rel == null || rel == "alternate") itemLink = href
                            } else if (siteUrl.isBlank() && (rel == null || rel == "alternate")) {
                                siteUrl = href
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        if (inItem) {
                            when (currentTag) {
                                "title" -> itemTitle += text
                                "link" -> if (itemLink.isBlank()) itemLink = text
                                "description", "summary", "content", "content:encoded" -> {
                                    if (itemSummary.length < 1000) itemSummary += text
                                }
                                "pubdate", "published", "updated", "dc:date" -> {
                                    if (itemDate.isBlank()) itemDate = text.take(24)
                                }
                            }
                        } else {
                            when (currentTag) {
                                "title" -> if (feedTitle == (Uri.parse(feedUrl).host ?: feedUrl)) feedTitle = text
                                "link" -> if (siteUrl.isBlank() && text.startsWith("http")) siteUrl = text
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.orEmpty().lowercase()
                    if (tag == "item" || tag == "entry") {
                        inItem = false
                        val cleanTitle = stripHtml(itemTitle).ifBlank { itemLink }
                        val cleanSummary = stripHtml(itemSummary).take(280)
                        if (itemLink.startsWith("http://") || itemLink.startsWith("https://")) {
                            items.add(
                                ParsedRssItem(
                                    title = cleanTitle,
                                    link = itemLink.trim(),
                                    summary = cleanSummary,
                                    publishedLabel = itemDate
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }

        return ParsedRssFeed(
            title = stripHtml(feedTitle).ifBlank { feedUrl },
            siteUrl = siteUrl,
            feedUrl = feedUrl,
            items = items.take(40)
        )
    }

    private fun stripHtml(raw: String): String =
        raw.replace(htmlTagRegex, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
}

// ============================================================================
// 5. De-AMP Canonical Resolver & Auto-Dismiss Cookie Banners
// ============================================================================

object AmpCanonicalGuard {
    fun unwrapAmpUrl(rawUrl: String): String? {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.path ?: ""

        // Google AMP Viewer: https://www.google.com/amp/s/example.com/article
        if (host.contains("google.") && path.startsWith("/amp/")) {
            val afterAmp = path.removePrefix("/amp/")
            return when {
                afterAmp.startsWith("s/") -> "https://${afterAmp.removePrefix("s/")}"
                afterAmp.isNotBlank() -> "https://$afterAmp"
                else -> null
            }
        }

        // AMP Project CDN: https://example-com.cdn.ampproject.org/c/s/example.com/article
        if (host.endsWith(".cdn.ampproject.org")) {
            val idxS = path.indexOf("/c/s/")
            if (idxS >= 0) return "https://${path.substring(idxS + 5)}"
            val idxC = path.indexOf("/c/")
            if (idxC >= 0) return "http://${path.substring(idxC + 3)}"
        }
        return null
    }

    fun looksLikeAmpPage(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("/amp/") ||
            lower.endsWith("/amp") ||
            lower.contains("?amp=1") ||
            lower.contains("&amp=1") ||
            lower.startsWith("https://amp.")
    }

    val canonicalProbeJs = """
        (function(){
          try {
            var isAmp = document.documentElement.hasAttribute('amp') || document.documentElement.hasAttribute('⚡');
            if (!isAmp) return '';
            var can = document.querySelector('link[rel="canonical"]');
            var href = can && can.href ? can.href : '';
            if (href && href !== location.href && /^https?:\/\//i.test(href)) return href;
          } catch(e) {}
          return '';
        })();
    """.trimIndent()
}

object CookieBannerDismissJs {
    val script = """
        (function(){
          if (window.__kestrelCookieDismissed) return;
          window.__kestrelCookieDismissed = true;
          try {
            var rejectSelectors = [
              '#onetrust-reject-all-handler',
              '#didomi-notice-disagree-button',
              '.didomi-continue-without-agreeing',
              '.fc-cta-do-not-consent',
              '#CybotCookiebotDialogBodyButtonDecline',
              '[data-testid="cookie-policy-dialog-reject-button"]',
              '[aria-label*="Tout refuser" i]',
              '[aria-label*="Continuer sans accepter" i]',
              '[aria-label*="Reject all" i]',
              'button[id*="reject" i]',
              'button[class*="reject" i]',
              '.qc-cmp2-summary-buttons button[mode="secondary"]'
            ];
            for (var i = 0; i < rejectSelectors.length; i++) {
              var btn = document.querySelector(rejectSelectors[i]);
              if (btn && typeof btn.click === 'function') {
                btn.click();
                break;
              }
            }
            var st = document.getElementById('kestrel-cookie-hide-css') || document.createElement('style');
            st.id = 'kestrel-cookie-hide-css';
            st.textContent = '#onetrust-consent-sdk, #didomi-host, .fc-consent-root, #CybotCookiebotDialog, .qc-cmp2-container { display: none !important; } html, body { overflow: auto !important; }';
            (document.head || document.documentElement).appendChild(st);
          } catch(e) {}
        })();
    """.trimIndent()
}
