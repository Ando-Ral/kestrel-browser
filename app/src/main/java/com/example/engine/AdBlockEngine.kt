package com.example.engine

import android.content.Context
import android.net.Uri
import com.example.data.local.AdBlockRuleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class DnrRule(
    val id: Int,
    val urlFilter: String,
    val isAllow: Boolean = false
)

data class PhishingWarningResult(
    val isSuspicious: Boolean = false,
    val reasonFr: String = "",
    val severity: String = "NONE" // NONE, MEDIUM, HIGH
)

object PhishingAndIdnGuard {
    private val highRiskTlds = setOf("tk", "ml", "ga", "cf", "gq", "zip", "mov", "xyz", "top", "click")
    private val targetedBrands = listOf(
        "paypal", "google", "microsoft", "apple", "icloud", "amazon", "netflix",
        "facebook", "instagram", "whatsapp", "binance", "coinbase", "metamask",
        "bnp", "credit-agricole", "societegenerale", "orange", "laposte", "impots"
    )
    private val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    fun checkUrl(rawUrl: String): PhishingWarningResult {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return PhishingWarningResult()
        }
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return PhishingWarningResult()
        val host = uri.host?.lowercase() ?: return PhishingWarningResult()
        val pathAndQuery = ((uri.path ?: "") + "?" + (uri.query ?: "")).lowercase()

        // 1. Punycode / IDN Homograph check
        if (host.split('.').any { it.startsWith("xn--") }) {
            return PhishingWarningResult(
                isSuspicious = true,
                reasonFr = "Domaine IDN/Punycode (xn--) détecté : risque d'usurpation visuelle d'adresse.",
                severity = "HIGH"
            )
        }

        // 2. Mixed non-ASCII scripts (Cyrillic/Greek mixed with Latin)
        var hasLatin = false
        var hasCyrillicOrGreek = false
        for (ch in host) {
            if (ch in 'a'..'z') hasLatin = true
            val block = Character.UnicodeBlock.of(ch)
            if (block == Character.UnicodeBlock.CYRILLIC || block == Character.UnicodeBlock.GREEK) {
                hasCyrillicOrGreek = true
            }
        }
        if (hasLatin && hasCyrillicOrGreek) {
            return PhishingWarningResult(
                isSuspicious = true,
                reasonFr = "Caractères mixtes suspects (homographe cyrillique/grec) dans le nom de domaine.",
                severity = "HIGH"
            )
        }

        // 3. Raw IP address serving login/credential keywords over HTTP
        if (ipv4Regex.matches(host) && !host.startsWith("192.168.") && !host.startsWith("10.") && !host.startsWith("127.")) {
            if (trimmed.startsWith("http://") || pathAndQuery.contains("login") || pathAndQuery.contains("signin")) {
                return PhishingWarningResult(
                    isSuspicious = true,
                    reasonFr = "Connexion à une adresse IP directe avec formulaire sensible : méfiance recommandée.",
                    severity = "HIGH"
                )
            }
        }

        // 4. Embedded userinfo (@) trick like https://paypal.com@evil.tld
        if (!uri.userInfo.isNullOrBlank()) {
            return PhishingWarningResult(
                isSuspicious = true,
                reasonFr = "URL trompeuse contenant '@' avant le vrai domaine ($host).",
                severity = "HIGH"
            )
        }

        // 5. Brand impersonation on unrelated domain + credential words
        val labels = host.split('.')
        val tld = labels.lastOrNull().orEmpty()
        val secondLevel = if (labels.size >= 2) "${labels[labels.size - 2]}.$tld" else host
        val matchedBrand = targetedBrands.firstOrNull { brand ->
            host.contains(brand) && !secondLevel.startsWith("$brand.") && secondLevel != "$brand.com" && secondLevel != "$brand.fr"
        }
        if (matchedBrand != null && (
                tld in highRiskTlds ||
                    labels.size >= 4 ||
                    pathAndQuery.contains("login") ||
                    pathAndQuery.contains("verify") ||
                    pathAndQuery.contains("secure") ||
                    pathAndQuery.contains("password")
                )
        ) {
            return PhishingWarningResult(
                isSuspicious = true,
                reasonFr = "Usurpation potentielle de marque ($matchedBrand) détectée sur $host.",
                severity = "MEDIUM"
            )
        }

        return PhishingWarningResult()
    }
}

/**
 * High-speed local AdBlocker, Tracker Shield, Remote Filter List Engine, and MV3 declarativeNetRequest evaluator.
 * Runs synchronously inside shouldInterceptRequest() on Chromium's IO thread.
 */
class AdBlockEngine {

    private val defaultBlockedHosts: Set<String> = hashSetOf(
        "doubleclick.net",
        "adservice.google.com",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "adnxs.com",
        "ads.yahoo.com",
        "advertising.com",
        "amazon-adsystem.com",
        "criteo.com",
        "criteo.net",
        "outbrain.com",
        "taboola.com",
        "scorecardresearch.com",
        "quantserve.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "moatads.com",
        "adsrvr.org",
        "bidswitch.net",
        "smartadserver.com",
        "yieldmo.com",
        "sharethrough.com",
        "teads.tv",
        "hotjar.com",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "heapanalytics.com",
        "fullstory.com",
        "clarity.ms",
        "connect.facebook.net",
        "pixel.facebook.com",
        "an.facebook.com",
        "ads-twitter.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "ads.linkedin.com",
        "snap.licdn.com",
        "bat.bing.com",
        "ads.pinterest.com",
        "ct.pinterest.com",
        "coinhive.com",
        "coin-hive.com",
        "jsecoin.com",
        "cryptoloot.pro",
        "propellerads.com",
        "popads.net",
        "popcash.net",
        "adcash.com",
        "mgid.com",
        "revcontent.com",
        "zedo.com",
        "exponential.com",
        "tribalfusion.com",
        "adform.net",
        "serving-sys.com",
        "flashtalking.com",
        "mediamath.com",
        "turn.com",
        "demdex.net",
        "krxd.net",
        "bluekai.com",
        "exelator.com",
        "agkn.com",
        "rlcdn.com",
        "tapad.com",
        "branch.io",
        "app.link",
        "appsflyer.com",
        "adjust.com",
        "kochava.com",
        "chartboost.com",
        "applovin.com",
        "unityads.unity3d.com",
        "vungle.com",
        "inmobi.com",
        "smaato.net",
        "mopub.com",
        "sentry.io",
        "bugsnag.com",
        "nr-data.net",
        "newrelic.com"
    )

    private val defaultUrlFragments: List<String> = listOf(
        "/pagead/",
        "/aclk?",
        "/ads/ga-audiences",
        "/fbevents.js",
        "/gtag/js",
        "/analytics.js",
        "/adsbygoogle.js",
        "/prebid",
        "/adserver",
        "/adsystem",
        "/tracking-pixel",
        "/telemetry/",
        "doubleclick.net/",
        "googlesyndication.com/"
    )

    @Volatile
    private var customBlockPatterns: List<String> = emptyList()

    @Volatile
    private var customAllowPatterns: List<String> = emptyList()

    @Volatile
    private var remoteBlockedHosts: Set<String> = emptySet()

    @Volatile
    private var remoteUrlFragments: List<String> = emptyList()

    @Volatile
    private var lastRemoteUpdateMs: Long = 0L

    @Volatile
    private var hostAdBlockBypass: Set<String> = emptySet()

    private val dnrExtensionRules = ConcurrentHashMap<String, List<DnrRule>>()
    private val hostMatchCache = ConcurrentHashMap<String, Boolean>()

    fun updateCustomRules(rules: List<AdBlockRuleEntity>) {
        val enabled = rules.filter { it.enabled }
        customBlockPatterns = enabled
            .filter { !it.isAllowlist }
            .map { normalizePattern(it.pattern) }
            .filter { it.isNotBlank() }
        customAllowPatterns = enabled
            .filter { it.isAllowlist }
            .map { normalizePattern(it.pattern) }
            .filter { it.isNotBlank() }
        hostMatchCache.clear()
    }

    fun updateHostAdBlockBypass(bypassedHosts: Set<String>) {
        hostAdBlockBypass = bypassedHosts.map { it.lowercase() }.toSet()
    }

    fun setExtensionDnrRules(extensionId: String, rules: List<DnrRule>) {
        if (rules.isEmpty()) {
            dnrExtensionRules.remove(extensionId)
        } else {
            dnrExtensionRules[extensionId] = rules
        }
        hostMatchCache.clear()
    }

    fun removeExtensionDnrRules(extensionId: String) {
        dnrExtensionRules.remove(extensionId)
        hostMatchCache.clear()
    }

    fun clearAllExtensionDnrRules() {
        dnrExtensionRules.clear()
        hostMatchCache.clear()
    }

    fun loadCachedRemoteFilterLists(context: Context) {
        val cacheFile = File(context.applicationContext.filesDir, REMOTE_CACHE_FILE)
        if (!cacheFile.exists()) return
        runCatching {
            val lines = cacheFile.readLines(Charsets.UTF_8)
            parseEasyListLines(lines)
            lastRemoteUpdateMs = cacheFile.lastModified()
        }
    }

    suspend fun refreshRemoteFilterLists(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val sources = listOf(
                "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&showintro=0&mimetype=plaintext",
                "https://easylist.to/easylist/easyprivacy.txt"
            )
            val collectedLines = mutableListOf<String>()
            for (srcUrl in sources) {
                val body = fetchTextWithTimeout(srcUrl, maxBytes = 2 * 1024 * 1024)
                if (!body.isNullOrBlank()) {
                    collectedLines.addAll(body.lineSequence().take(12000))
                }
            }
            if (collectedLines.isEmpty()) {
                throw IllegalStateException("Impossible de récupérer les listes EasyList distantes.")
            }
            val cacheFile = File(context.applicationContext.filesDir, REMOTE_CACHE_FILE)
            cacheFile.writeText(collectedLines.joinToString("\n"), Charsets.UTF_8)
            val count = parseEasyListLines(collectedLines)
            lastRemoteUpdateMs = System.currentTimeMillis()
            count
        }
    }

    private fun parseEasyListLines(lines: List<String>): Int {
        val hosts = HashSet<String>(8192)
        val frags = ArrayList<String>(512)
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[") || line.contains("##") || line.contains("#@#")) {
                continue
            }
            if (line.startsWith("||")) {
                val cleaned = line.removePrefix("||")
                    .substringBefore("^")
                    .substringBefore("$")
                    .lowercase()
                if (cleaned.isNotBlank() && !cleaned.contains("/") && cleaned.contains(".") && !cleaned.contains("*")) {
                    hosts.add(cleaned)
                } else if (cleaned.length >= 6 && !cleaned.contains("*")) {
                    frags.add(cleaned)
                }
            } else if (!line.startsWith("@@") && line.length in 6..64 && !line.contains("*") && line.contains("/")) {
                if (frags.size < 600) frags.add(line.lowercase())
            }
        }
        remoteBlockedHosts = hosts
        remoteUrlFragments = frags
        hostMatchCache.clear()
        return hosts.size + frags.size
    }

    private fun fetchTextWithTimeout(urlStr: String, maxBytes: Int): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 15000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "KestrelBrowser/2.0 AdBlockFilterUpdater")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val sb = StringBuilder()
                var total = 0
                conn.inputStream.bufferedReader(Charsets.UTF_8).useLines { seq ->
                    for (line in seq) {
                        total += line.length + 1
                        if (total > maxBytes) break
                        sb.appendLine(line)
                    }
                }
                sb.toString()
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun normalizePattern(raw: String): String {
        return raw.trim()
            .removePrefix("@@")
            .removePrefix("||")
            .removeSuffix("^")
            .lowercase()
    }

    fun shouldBlock(requestUrl: String, pageHost: String?): Boolean {
        val lowerUrl = requestUrl.lowercase()
        val parsed = runCatching { Uri.parse(lowerUrl) }.getOrNull() ?: return false
        val scheme = parsed.scheme ?: return false
        if (scheme != "http" && scheme != "https") return false

        val normalizedPageHost = pageHost?.lowercase()
        if (normalizedPageHost != null && normalizedPageHost in hostAdBlockBypass) {
            return false
        }

        val reqHost = parsed.host?.lowercase() ?: return false

        // 0. MV3 declarativeNetRequest allow rules override everything
        for ((_, extRules) in dnrExtensionRules) {
            for (rule in extRules) {
                if (rule.isAllow && matchesDnrFilter(reqHost, lowerUrl, rule.urlFilter)) {
                    return false
                }
            }
        }

        // 1. Check custom allowlist (either for pageHost or requestUrl)
        if (customAllowPatterns.any { allow ->
                (normalizedPageHost != null && matchesHostOrUrl(normalizedPageHost, normalizedPageHost, allow)) ||
                    matchesHostOrUrl(reqHost, lowerUrl, allow)
            }
        ) {
            return false
        }

        // 2. MV3 declarativeNetRequest block rules
        for ((_, extRules) in dnrExtensionRules) {
            for (rule in extRules) {
                if (!rule.isAllow && matchesDnrFilter(reqHost, lowerUrl, rule.urlFilter)) {
                    return true
                }
            }
        }

        // 3. Explicit custom block rules
        if (customBlockPatterns.any { matchesHostOrUrl(reqHost, lowerUrl, it) }) return true

        // 4. Built-in + downloaded EasyList domains (exact or subdomain)
        val blockedByHost = hostMatchCache.getOrPut(reqHost) {
            isHostInBlocklists(reqHost)
        }
        if (blockedByHost) return true

        // 5. URL path / script patterns
        return defaultUrlFragments.any { fragment -> lowerUrl.contains(fragment) } ||
            remoteUrlFragments.any { fragment -> lowerUrl.contains(fragment) }
    }

    private fun matchesDnrFilter(host: String, fullUrl: String, rawFilter: String): Boolean {
        val f = rawFilter.trim().lowercase()
        if (f.isEmpty()) return false
        return if (f.startsWith("||")) {
            val dom = f.removePrefix("||").substringBefore("^").substringBefore("/")
            host == dom || host.endsWith(".$dom") || fullUrl.contains(f.removePrefix("||").removeSuffix("^"))
        } else {
            fullUrl.contains(f.removePrefix("*").removeSuffix("*"))
        }
    }

    private fun isHostInBlocklists(host: String): Boolean {
        if (host in defaultBlockedHosts || host in remoteBlockedHosts) return true
        var idx = host.indexOf('.')
        while (idx != -1) {
            val parent = host.substring(idx + 1)
            if (parent in defaultBlockedHosts || parent in remoteBlockedHosts) return true
            idx = host.indexOf('.', idx + 1)
        }
        return false
    }

    private fun matchesHostOrUrl(host: String, fullUrl: String, pattern: String): Boolean {
        if (pattern.contains('/')) {
            return fullUrl.contains(pattern)
        }
        return host == pattern || host.endsWith(".$pattern")
    }

    fun cosmeticHideCss(): String = """
        ins.adsbygoogle,
        [id^="google_ads_"],
        [id^="div-gpt-ad"],
        [data-ad-slot],
        [data-google-query-id],
        .adsbygoogle,
        .ad-banner,
        .ad-container,
        .sponsored-ad,
        iframe[src*="doubleclick.net"],
        iframe[src*="googlesyndication.com"] {
            display: none !important;
            visibility: hidden !important;
            height: 0 !important;
            min-height: 0 !important;
        }
    """.trimIndent()

    val builtInRuleCount: Int
        get() = defaultBlockedHosts.size + defaultUrlFragments.size

    val remoteRuleCount: Int
        get() = remoteBlockedHosts.size + remoteUrlFragments.size

    val dnrRuleCount: Int
        get() = dnrExtensionRules.values.sumOf { it.size }

    val totalRuleCount: Int
        get() = builtInRuleCount + remoteRuleCount + dnrRuleCount

    val lastFilterUpdateTimestamp: Long
        get() = lastRemoteUpdateMs

    companion object {
        private const val REMOTE_CACHE_FILE = "kestrel_remote_easylist.txt"
    }
}
