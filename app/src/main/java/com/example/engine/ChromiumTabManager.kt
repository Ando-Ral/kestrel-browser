package com.example.engine

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.local.BrowserSettings
import com.example.data.local.DomainFirewallRuleEntity
import com.example.data.local.SitePermissionEntity
import com.example.data.local.UserscriptEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.concurrent.ConcurrentHashMap

data class DownloadRequestInfo(
    val url: String,
    val userAgent: String,
    val contentDisposition: String,
    val mimeType: String,
    val contentLength: Long
)

class ChromiumTabManager(
    private val context: Context,
    private val adBlockEngine: AdBlockEngine,
    private val extensionManager: ExtensionManager,
    private val scope: CoroutineScope,
    private val onTabUpdated: (String, (BrowserTabState) -> BrowserTabState) -> Unit,
    private val onPageVisited: (url: String, title: String, isPrivate: Boolean) -> Unit,
    private val onAdBlocked: (tabId: String) -> Unit,
    private val onNetworkRequestLogged: (NetworkLogEntry) -> Unit,
    private val onConsoleLogged: (ConsoleLogEntry) -> Unit,
    private val onCredentialsDetected: (PendingCredentialSave) -> Unit,
    private val onDownloadRequested: (DownloadRequestInfo) -> Unit,
    private val onFindMatchesUpdated: (activeOrdinal: Int, numberOfMatches: Int) -> Unit,
    private val onFullscreenVideoChanged: (View?, WebChromeClient.CustomViewCallback?) -> Unit,
    private val faviconService: FaviconAndSearchService? = null,
    private val onElementPicked: (host: String, cssSelector: String) -> Unit = { _, _ -> },
    private val onDomNodeInspected: (SelectedDomNode) -> Unit = {},
    private val onDataSaverBlockedImage: () -> Unit = {},
    private val onMediaPlaybackChanged: (tabId: String, isPlaying: Boolean, title: String, host: String) -> Unit = { _, _, _, _ -> }
) {
    private val activeWebViews = ConcurrentHashMap<String, WebView>()
    private val tabMetadata = ConcurrentHashMap<String, BrowserTabState>()
    private val playingMediaTabs = ConcurrentHashMap.newKeySet<String>()
    private val resumedWebViewIds = ConcurrentHashMap.newKeySet<String>()
    private val lastAppliedSettingsSig = ConcurrentHashMap<String, String>()
    private val pendingInjections = ConcurrentHashMap<String, MutableList<Pair<String, (() -> Unit)?>>>()
    private val pendingNavigationTabs = ConcurrentHashMap<String, Boolean>()
    private val sitePermissionsMap = ConcurrentHashMap<String, SitePermissionEntity>()
    private val hiddenSelectorsByHost = ConcurrentHashMap<String, List<String>>()
    private val domainFirewallMap = ConcurrentHashMap<String, String>()
    @Volatile
    private var userscriptsCache: List<UserscriptEntity> = emptyList()
    private val thumbsDir = File(context.applicationContext.cacheDir, "tab_thumbs").apply { mkdirs() }
    private val defaultUserAgentCache: String by lazy { WebSettings.getDefaultUserAgent(context) }

    @Volatile
    var currentSettings: BrowserSettings = BrowserSettings()

    @Volatile
    var activeTabId: String? = null

    @Volatile
    var networkThrottleProfile: NetworkThrottleProfile = NetworkThrottleProfile.NORMAL

    fun updateSitePermissions(list: List<SitePermissionEntity>) {
        sitePermissionsMap.clear()
        list.forEach { perm ->
            sitePermissionsMap[perm.host.lowercase()] = perm
        }
        val bypassedHosts = list.filter { !it.allowAdBlock }.map { it.host.lowercase() }.toSet()
        adBlockEngine.updateHostAdBlockBypass(bypassedHosts)
        lastAppliedSettingsSig.clear()
    }

    fun updateDomainFirewallRules(rules: List<DomainFirewallRuleEntity>) {
        domainFirewallMap.clear()
        rules.forEach { rule ->
            val key = "${rule.scopeHost.lowercase()}|${rule.host.lowercase()}"
            domainFirewallMap[key] = rule.action.uppercase()
        }
    }

    fun updateUserscripts(scripts: List<UserscriptEntity>) {
        userscriptsCache = scripts
    }

    private fun resolveFirewallAction(host: String, pageHost: String?): String? {
        val h = host.lowercase()
        if (h.isBlank()) return null
        val p = pageHost?.lowercase().orEmpty()
        if (p.isNotBlank()) {
            domainFirewallMap["$p|$h"]?.let { return it }
        }
        domainFirewallMap["*|$h"]?.let { return it }
        val parts = h.split('.')
        if (parts.size > 2) {
            for (i in 1 until parts.size - 1) {
                val parent = parts.subList(i, parts.size).joinToString(".")
                if (p.isNotBlank()) {
                    domainFirewallMap["$p|$parent"]?.let { return it }
                }
                domainFirewallMap["*|$parent"]?.let { return it }
            }
        }
        return null
    }

    fun updateHiddenSelectorsForHost(host: String, selectors: List<String>) {
        val cleanHost = host.lowercase()
        if (selectors.isEmpty()) {
            hiddenSelectorsByHost.remove(cleanHost)
        } else {
            hiddenSelectorsByHost[cleanHost] = selectors
        }
    }

    fun getOrCreateWebView(tab: BrowserTabState): WebView {
        tabMetadata[tab.id] = tab
        extensionManager.getOrAssignNumericTabId(tab.id)
        activeWebViews[tab.id]?.let { existing ->
            if (resumedWebViewIds.add(tab.id)) {
                existing.onResume()
                existing.resumeTimers()
            }
            applySettingsIfChanged(existing, tab, currentSettings)
            return existing
        }

        val webView = createHardenedWebView(tab)
        if (tab.isBackgroundWorkerTab) {
            ensureHeadlessLayout(webView)
        }
        activeWebViews[tab.id] = webView
        resumedWebViewIds.add(tab.id)
        if (tab.savedWebState != null) {
            webView.restoreState(tab.savedWebState)
        } else if (tab.offlineHtmlOverride != null) {
            webView.loadDataWithBaseURL(
                "https://offline.kestrel.local/",
                tab.offlineHtmlOverride,
                "text/html",
                "UTF-8",
                tab.url
            )
        } else if (tab.url != "kestrel://start" && isValidNavigableUrl(tab.url)) {
            pendingNavigationTabs[tab.id] = true
            webView.loadUrl(tab.url)
        }
        return webView
    }

    fun ensureHeadlessLayout(webView: WebView) {
        if (webView.parent == null && (webView.width <= 0 || webView.height <= 0)) {
            runCatching {
                val wSpec = View.MeasureSpec.makeMeasureSpec(412, View.MeasureSpec.EXACTLY)
                val hSpec = View.MeasureSpec.makeMeasureSpec(892, View.MeasureSpec.EXACTLY)
                webView.measure(wSpec, hSpec)
                webView.layout(0, 0, 412, 892)
            }
        }
    }

    fun loadUrlInTab(tabId: String, url: String) {
        val wv = activeWebViews[tabId] ?: return
        pendingNavigationTabs[tabId] = true
        wv.post { wv.loadUrl(url) }
    }

    fun getWebViewIfAlive(tabId: String): WebView? = activeWebViews[tabId]

    fun onTabMetadataUpdated(tab: BrowserTabState) {
        tabMetadata[tab.id] = tab
        activeWebViews[tab.id]?.post {
            applySettingsIfChanged(activeWebViews[tab.id] ?: return@post, tab, currentSettings)
        }
    }

    fun onSettingsChanged(newSettings: BrowserSettings) {
        val oldForceDark = currentSettings.forceDarkWeb
        val oldBypass = currentSettings.darkWebBypassHostsCsv
        val oldDataSaver = currentSettings.dataSaverNoImages
        val oldUa = currentSettings.userAgentPreset
        val oldCustomUa = currentSettings.customUserAgent
        val oldBgAudio = currentSettings.backgroundAudioEnabled
        currentSettings = newSettings
        lastAppliedSettingsSig.clear()

        activeWebViews.forEach { (tabId, webView) ->
            webView.post {
                val tab = tabMetadata[tabId] ?: BrowserTabState(id = tabId, isPrivate = tabId.startsWith("priv_"))
                val pageHost = runCatching { Uri.parse(tab.url).host?.lowercase() }.getOrNull()
                applySettingsIfChanged(webView, tab, newSettings)
                if (oldBgAudio != newSettings.backgroundAudioEnabled) {
                    injectBackgroundMediaUnlocker(webView, newSettings.backgroundAudioEnabled)
                }
                if (oldForceDark != newSettings.forceDarkWeb || oldBypass != newSettings.darkWebBypassHostsCsv) {
                    applyForceDarkCssFallback(webView, isForceDarkEffectiveForHost(newSettings, pageHost))
                }
                if (oldDataSaver != newSettings.dataSaverNoImages ||
                    oldUa != newSettings.userAgentPreset ||
                    oldCustomUa != newSettings.customUserAgent
                ) {
                    webView.reload()
                }
            }
        }
    }

    fun isTabPlayingMedia(tabId: String): Boolean = playingMediaTabs.contains(tabId)

    fun enforceMemoryBudget(tabs: List<BrowserTabState>, currentActiveId: String) {
        activeTabId = currentActiveId
        tabs.forEach { tabMetadata[it.id] = it }
        val limit = currentSettings.maxActiveTabsInMemory.coerceIn(2, 6)
        val serviceTabId = MediaPlaybackService.status.value.takeIf { it.isActive }?.tabId
        val extKeepAlive = MediaPlaybackService.status.value.isExtensionKeepAlive

        activeWebViews.forEach { (id, wv) ->
            val isBgWorker = tabMetadata[id]?.isBackgroundWorkerTab == true
            val isKeepAliveMedia = currentSettings.backgroundAudioEnabled &&
                (playingMediaTabs.contains(id) || id == serviceTabId || id == currentActiveId)
            if (id == currentActiveId || isBgWorker || isKeepAliveMedia || extKeepAlive) {
                if (resumedWebViewIds.add(id)) {
                    wv.onResume()
                    wv.resumeTimers()
                }
            } else {
                if (resumedWebViewIds.remove(id)) {
                    wv.onPause()
                }
            }
        }

        if (activeWebViews.size <= limit || extKeepAlive) return

        val candidates = tabs
            .filter {
                it.id != currentActiveId &&
                    !it.isPinned &&
                    !it.isBackgroundWorkerTab &&
                    !playingMediaTabs.contains(it.id) &&
                    it.id != serviceTabId &&
                    activeWebViews.containsKey(it.id)
            }
            .sortedBy { it.lastActiveAt }

        val toHibernate = activeWebViews.size - limit
        for (tab in candidates.take(toHibernate)) {
            hibernateTab(tab.id)
        }
    }

    fun applyExtensionKeepAliveToAllWebViews(enabled: Boolean) {
        activeWebViews.forEach { (id, wv) ->
            wv.post {
                val keepUnlock = enabled ||
                    currentSettings.backgroundAudioEnabled ||
                    (tabMetadata[id]?.isBackgroundWorkerTab == true)
                injectBackgroundMediaUnlocker(wv, keepUnlock)
                if (enabled || id == activeTabId || tabMetadata[id]?.isBackgroundWorkerTab == true) {
                    if (resumedWebViewIds.add(id)) {
                        wv.onResume()
                        wv.resumeTimers()
                    }
                }
            }
        }
    }

    fun hibernateTab(tabId: String) {
        if (tabMetadata[tabId]?.isBackgroundWorkerTab == true) return
        if (currentSettings.backgroundAudioEnabled && playingMediaTabs.contains(tabId)) return
        val wv = activeWebViews.remove(tabId) ?: return
        resumedWebViewIds.remove(tabId)
        lastAppliedSettingsSig.remove(tabId)
        val bundle = Bundle()
        wv.saveState(bundle)
        wv.stopLoading()
        wv.onPause()
        wv.removeAllViews()
        wv.destroy()
        onTabUpdated(tabId) {
            it.copy(isHibernated = true, isLoading = false, savedWebState = bundle)
        }
    }

    fun destroyTab(tabId: String, isPrivate: Boolean) {
        playingMediaTabs.remove(tabId)
        tabMetadata.remove(tabId)
        pendingNavigationTabs.remove(tabId)
        pendingInjections.remove(tabId)
        resumedWebViewIds.remove(tabId)
        lastAppliedSettingsSig.remove(tabId)
        extensionManager.unregisterNumericTabId(tabId)
        val wv = activeWebViews.remove(tabId) ?: return
        (wv as? KestrelWebView)?.markDestroyed()
        wv.stopLoading()
        if (isPrivate) {
            wv.clearCache(true)
            wv.clearHistory()
            wv.clearFormData()
        }
        wv.removeAllViews()
        wv.destroy()
    }

    fun destroyAll() {
        activeWebViews.keys.toList().forEach { id ->
            extensionManager.unregisterNumericTabId(id)
            activeWebViews.remove(id)?.let { wv ->
                wv.stopLoading()
                wv.removeAllViews()
                wv.destroy()
            }
        }
        resumedWebViewIds.clear()
        lastAppliedSettingsSig.clear()
        pendingInjections.clear()
        pendingNavigationTabs.clear()
        tabMetadata.clear()
    }

    // --- Page & Engine Actions (Find, Zoom, Mute, Scroll, PDF, DesignMode, CSS, SSL, Reader, SEO) ---

    fun findInPage(tabId: String, query: String) {
        val wv = activeWebViews[tabId] ?: return
        wv.post {
            if (query.isBlank()) {
                wv.clearMatches()
                onFindMatchesUpdated(0, 0)
            } else {
                wv.findAllAsync(query)
            }
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        activeWebViews[tabId]?.let { wv -> wv.post { wv.findNext(forward) } }
    }

    fun clearFindInPage(tabId: String) {
        activeWebViews[tabId]?.let { wv -> wv.post { wv.clearMatches() } }
        onFindMatchesUpdated(0, 0)
    }

    fun setTabDesktopMode(tab: BrowserTabState, enabled: Boolean) {
        tabMetadata[tab.id] = tab
        val wv = activeWebViews[tab.id] ?: return
        wv.post {
            applySettingsToWebView(wv, tab, currentSettings)
            wv.reload()
        }
    }

    fun setTabTextZoom(tabId: String, zoomPercent: Int) {
        val wv = activeWebViews[tabId] ?: return
        wv.post { wv.settings.textZoom = zoomPercent.coerceIn(50, 200) }
    }

    fun seekActiveVideo(tabId: String, deltaSeconds: Int) {
        val wv = activeWebViews[tabId] ?: return
        val js = """
            (function(d) {
              document.querySelectorAll('video, audio').forEach(function(m) {
                if (!isNaN(m.duration)) {
                  m.currentTime = Math.max(0, Math.min(m.duration, m.currentTime + d));
                }
              });
            })($deltaSeconds);
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun toggleMediaPlayPauseInTab(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        val js = """
            (function() {
              const medias = Array.from(document.querySelectorAll('video, audio'));
              const active = medias.find(m => !m.paused) || medias[0];
              if (!active) return;
              window.__kestrelAllowManualPause = true;
              setTimeout(function() { window.__kestrelAllowManualPause = false; }, 1200);
              if (active.paused) active.play(); else active.pause();
            })();
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun pauseAllMediaInTab(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        val js = """
            (function() {
              window.__kestrelAllowManualPause = true;
              setTimeout(function() { window.__kestrelAllowManualPause = false; }, 1500);
              document.querySelectorAll('video, audio').forEach(function(m) {
                try { if (!m.paused) m.pause(); } catch(e) {}
              });
            })();
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun resumeAllMediaInTab(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        val js = """
            (function() {
              document.querySelectorAll('video, audio').forEach(function(m) {
                try { if (m.paused && (m.currentSrc || m.src)) m.play(); } catch(e) {}
              });
            })();
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun translatePageInPlace(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        wv.post { wv.evaluateJavascript(ChromiumAdvancedTools.buildInPageTranslateJs(), null) }
        onTabUpdated(tabId) { it.copy(isTranslatedToFrench = true) }
    }

    fun restorePageTranslation(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        wv.post { wv.evaluateJavascript(ChromiumAdvancedTools.buildRestoreTranslationJs(), null) }
        onTabUpdated(tabId) { it.copy(isTranslatedToFrench = false) }
    }

    fun startElementPicker(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        wv.post { wv.evaluateJavascript(ChromiumAdvancedTools.buildStartElementPickerJs(), null) }
    }

    fun startNodeInspector(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        wv.post { wv.evaluateJavascript(ChromiumAdvancedTools.buildStartNodeInspectorJs(), null) }
    }

    fun mutateInspectedNode(tabId: String, cssText: String?, newText: String?, remove: Boolean) {
        val wv = activeWebViews[tabId] ?: return
        val qCss = JSONObject.quote(cssText ?: "")
        val qText = JSONObject.quote(newText ?: "")
        val js = """
            (function(css, txt, rem) {
              const el = window.__kestrelInspectedEl;
              if (!el) return;
              if (rem) { el.remove(); window.__kestrelInspectedEl = null; return; }
              if (css) el.style.cssText += ';' + css;
              if (txt) el.innerText = txt;
            })($qCss, $qText, $remove);
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun setOrUpdateCookie(tabId: String, url: String, name: String, value: String, onDone: () -> Unit = {}) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            onDone()
            return
        }
        runCatching {
            val uri = Uri.parse(url)
            val origin = if (uri.scheme != null && uri.host != null) "${uri.scheme}://${uri.host}" else url
            val cm = CookieManager.getInstance()
            cm.setCookie(origin, "$cleanName=${value.trim()}; path=/")
            cm.flush()
        }
        onDone()
    }

    fun captureFullPageScreenshot(tabId: String, pageTitle: String, onResult: (Result<String>) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            onResult(Result.failure(IllegalStateException("Onglet Web inactif.")))
            return
        }
        wv.post {
            onResult(ChromiumAdvancedTools.captureFullPagePng(context, wv, pageTitle))
        }
    }

    fun captureViewportBitmap(tabId: String, onResult: (Bitmap?) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            onResult(null)
            return
        }
        wv.post {
            onResult(ChromiumAdvancedTools.captureViewportBitmap(wv))
        }
    }

    fun inspectWebVitals(tabId: String, onResult: (WebVitalsReport) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            onResult(WebVitalsReport())
            return
        }
        wv.post {
            wv.evaluateJavascript(ChromiumAdvancedTools.buildWebVitalsJs()) { raw ->
                val obj = runCatching { JSONObject(unquoteJsResult(raw) ?: "{}") }.getOrDefault(JSONObject())
                onResult(
                    WebVitalsReport(
                        ttfbMs = obj.optLong("ttfbMs"),
                        fcpMs = obj.optLong("fcpMs"),
                        lcpMs = obj.optLong("lcpMs"),
                        domInteractiveMs = obj.optLong("domInteractiveMs"),
                        requestCount = obj.optInt("requestCount"),
                        transferKb = obj.optLong("transferKb")
                    )
                )
            }
        }
    }

    fun saveWebArchive(tabId: String, destFile: File, onResult: (Boolean) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            onResult(false)
            return
        }
        wv.post {
            wv.saveWebArchive(destFile.absolutePath, false) { savedPath ->
                onResult(!savedPath.isNullOrBlank())
            }
        }
    }

    fun captureTabThumbnail(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        wv.post {
            if (wv.width <= 0 || wv.height <= 0) return@post
            runCatching {
                val targetW = 320
                val targetH = ((wv.height.toFloat() / wv.width.toFloat()) * targetW).toInt().coerceIn(180, 480)
                val full = Bitmap.createBitmap(wv.width, wv.height, Bitmap.Config.RGB_565)
                val c = android.graphics.Canvas(full)
                wv.draw(c)
                val scaled = Bitmap.createScaledBitmap(full, targetW, targetH, true)
                full.recycle()
                val outFile = File(thumbsDir, "$tabId.jpg")
                FileOutputStream(outFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
                }
                scaled.recycle()
                onTabUpdated(tabId) { it.copy(thumbnailPath = outFile.absolutePath) }
            }
        }
    }

    fun dispatchContextMenuToActiveTab(extId: String, menuId: String, pageUrl: String) {
        val wv = activeTabId?.let { activeWebViews[it] } ?: return
        val js = "window.__kestrelDispatchContextMenuClick && window.__kestrelDispatchContextMenuClick(${JSONObject.quote(extId)}, ${JSONObject.quote(menuId)}, ${JSONObject.quote(pageUrl)}, '');"
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun applyMediaMute(tabId: String, muted: Boolean) {
        val wv = activeWebViews[tabId] ?: return
        val js = """
            (function(mute) {
              window.__kestrelMuted = mute;
              function applyAll() {
                document.querySelectorAll('video, audio').forEach(function(m) {
                  m.muted = mute;
                  if (mute) m.volume = 0; else if (m.volume === 0) m.volume = 1;
                });
              }
              applyAll();
              if (mute && !window.__kestrelMuteObserver) {
                window.__kestrelMuteObserver = new MutationObserver(function() {
                  if (window.__kestrelMuted) applyAll();
                });
                if (document.body) window.__kestrelMuteObserver.observe(document.body, { childList: true, subtree: true });
              }
            })($muted);
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun setDesignMode(tabId: String, enabled: Boolean) {
        val wv = activeWebViews[tabId] ?: return
        val mode = if (enabled) "on" else "off"
        wv.post { wv.evaluateJavascript("document.designMode = '$mode';", null) }
    }

    fun scrollPageTop(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        wv.post {
            wv.evaluateJavascript("window.scrollTo({ top: 0, behavior: 'smooth' });", null)
        }
    }

    fun scrollPageBottom(tabId: String) {
        val wv = activeWebViews[tabId] ?: return
        wv.post {
            wv.evaluateJavascript("window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'smooth' });", null)
        }
    }

    fun injectCustomCss(tabId: String, cssCode: String) {
        val wv = activeWebViews[tabId] ?: return
        val quoted = JSONObject.quote(cssCode)
        val js = """
            (function(css) {
              var st = document.getElementById('kestrel-custom-css');
              if (!css) { if (st) st.remove(); return; }
              if (!st) {
                st = document.createElement('style');
                st.id = 'kestrel-custom-css';
                (document.head || document.documentElement).appendChild(st);
              }
              st.textContent = css;
            })($quoted);
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun highlightAccessibilityIssues(tabId: String, callback: (Int) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback(0)
            return
        }
        val js = """
            (function() {
              try {
                var count = 0;
                document.querySelectorAll('img').forEach(function(img) {
                  var alt = img.getAttribute('alt');
                  if (alt === null || alt.trim() === '') {
                    img.style.outline = '3px dashed #F43F5E';
                    count++;
                  }
                });
                document.querySelectorAll('a, button').forEach(function(el) {
                  var txt = (el.innerText || el.getAttribute('aria-label') || el.getAttribute('title') || '').trim();
                  if (!txt && el.querySelectorAll('img[alt]:not([alt=""])').length === 0) {
                    el.style.outline = '2px dotted #F59E0B';
                    count++;
                  }
                });
                return String(count);
              } catch(e) { return '0'; }
            })();
        """.trimIndent()
        wv.post {
            wv.evaluateJavascript(js) { raw ->
                callback(unquoteJsResult(raw)?.toIntOrNull() ?: 0)
            }
        }
    }

    fun exportCurrentPagePdf(activity: Activity, tabId: String, pageTitle: String): Boolean {
        val wv = activeWebViews[tabId] ?: return false
        val pm = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val safeTitle = pageTitle.ifBlank { "Page Kestrel" }.take(60)
        val adapter = wv.createPrintDocumentAdapter(safeTitle)
        pm.print(safeTitle, adapter, PrintAttributes.Builder().build())
        return true
    }

    fun inspectSslCertificate(tabId: String, tabUrl: String, trackerInfo: String): SslCertInspectionResult {
        val wv = activeWebViews[tabId]
        val cert = wv?.certificate
        val df = DateFormat.getDateInstance(DateFormat.MEDIUM)
        return if (cert != null) {
            SslCertInspectionResult(
                url = tabUrl,
                isHttps = tabUrl.startsWith("https://"),
                issuedToCn = cert.issuedTo?.cName.orEmpty(),
                issuedToOrg = cert.issuedTo?.oName.orEmpty(),
                issuedByCn = cert.issuedBy?.cName.orEmpty(),
                issuedByOrg = cert.issuedBy?.oName.orEmpty(),
                validFrom = cert.validNotBeforeDate?.let { df.format(it) }.orEmpty(),
                validUntil = cert.validNotAfterDate?.let { df.format(it) }.orEmpty(),
                trackerParamsStrippedInfo = trackerInfo
            )
        } else {
            SslCertInspectionResult(
                url = tabUrl,
                isHttps = tabUrl.startsWith("https://"),
                issuedToCn = Uri.parse(tabUrl).host.orEmpty(),
                issuedByCn = if (tabUrl.startsWith("https://")) "TLS système vérifié" else "Connexion non chiffrée",
                trackerParamsStrippedInfo = trackerInfo
            )
        }
    }

    fun extractReaderArticle(tabId: String, callback: (ReaderArticleResult) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback(ReaderArticleResult())
            return
        }
        val js = """
            (function() {
              try {
                var root = document.querySelector('article, main, [role="main"], .post-content, .article-content') || document.body;
                var authorMeta = document.querySelector('meta[name="author"]');
                var paras = [];
                root.querySelectorAll('h1, h2, h3, p, blockquote, li').forEach(function(el) {
                  var tag = el.tagName.toLowerCase();
                  if (el.closest('nav, footer, aside, header')) return;
                  var t = (el.innerText || '').trim().replace(/\s+/g, ' ');
                  if (t.length >= (tag === 'p' ? 28 : 12) && paras.length < 180) {
                    if (tag === 'h1' || tag === 'h2' || tag === 'h3') paras.push('• ' + t);
                    else paras.push(t);
                  }
                });
                if (paras.length === 0 && document.body) {
                  (document.body.innerText || '').split('\n').forEach(function(line) {
                    var clean = line.trim();
                    if (clean.length > 25 && paras.length < 120) paras.push(clean);
                  });
                }
                var fullText = paras.join(' ');
                var words = fullText.trim() ? fullText.trim().split(/\s+/).length : 0;
                return JSON.stringify({
                  title: document.title || '',
                  url: location.href || '',
                  byline: authorMeta ? (authorMeta.content || '') : '',
                  paragraphs: paras,
                  wordCount: words,
                  readingMinutes: Math.max(1, Math.round(words / 210))
                });
              } catch(e) { return '{}'; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val obj = runCatching { JSONObject(unquoteJsResult(raw) ?: "{}") }.getOrDefault(JSONObject())
            callback(
                ReaderArticleResult(
                    title = obj.optString("title"),
                    url = obj.optString("url"),
                    byline = obj.optString("byline"),
                    paragraphs = obj.optJSONArray("paragraphs").toStringList(),
                    wordCount = obj.optInt("wordCount"),
                    readingMinutes = obj.optInt("readingMinutes", 1)
                )
            )
        }
    }

    fun runSeoAudit(tabId: String, callback: (SeoAuditResult) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback(SeoAuditResult())
            return
        }
        val js = """
            (function() {
              try {
                var title = document.title || '';
                var descEl = document.querySelector('meta[name="description"]');
                var desc = descEl ? (descEl.content || '') : '';
                var canonEl = document.querySelector('link[rel="canonical"]');
                var vpEl = document.querySelector('meta[name="viewport"]');
                var ogEl = document.querySelector('meta[property="og:title"]');
                var h1Count = document.querySelectorAll('h1').length;
                var h2Count = document.querySelectorAll('h2').length;
                var txt = document.body ? (document.body.innerText || '').trim() : '';
                var words = txt ? txt.split(/\s+/).length : 0;
                var missingAlt = 0;
                document.querySelectorAll('img').forEach(function(img) {
                  var a = img.getAttribute('alt');
                  if (a === null || a.trim() === '') missingAlt++;
                });
                var emptyLinks = 0;
                document.querySelectorAll('a').forEach(function(a) {
                  if (!(a.innerText || a.getAttribute('aria-label') || '').trim()) emptyLinks++;
                });
                return JSON.stringify({
                  title: title,
                  titleLength: title.length,
                  metaDescription: desc,
                  metaDescLength: desc.length,
                  canonicalUrl: canonEl ? (canonEl.href || '') : '',
                  viewportMeta: vpEl ? (vpEl.content || '') : '',
                  ogTitle: ogEl ? (ogEl.content || '') : '',
                  h1Count: h1Count,
                  h2Count: h2Count,
                  wordCount: words,
                  readingMinutes: Math.max(1, Math.round(words / 210)),
                  imagesMissingAltCount: missingAlt,
                  emptyLinksCount: emptyLinks,
                  langAttribute: document.documentElement.getAttribute('lang') || ''
                });
              } catch(e) { return '{}'; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val obj = runCatching { JSONObject(unquoteJsResult(raw) ?: "{}") }.getOrDefault(JSONObject())
            val tLen = obj.optInt("titleLength")
            val dLen = obj.optInt("metaDescLength")
            val h1 = obj.optInt("h1Count")
            val vp = obj.optString("viewportMeta")
            val canon = obj.optString("canonicalUrl")
            val lang = obj.optString("langAttribute")
            val missAlt = obj.optInt("imagesMissingAltCount")
            var score = 20
            if (tLen in 10..70) score += 20 else if (tLen > 0) score += 10
            if (dLen in 40..170) score += 20 else if (dLen > 0) score += 10
            if (h1 == 1) score += 15 else if (h1 > 1) score += 8
            if (vp.isNotBlank()) score += 10
            if (canon.isNotBlank()) score += 5
            if (lang.isNotBlank()) score += 5
            if (missAlt == 0) score += 5
            callback(
                SeoAuditResult(
                    title = obj.optString("title"),
                    titleLength = tLen,
                    metaDescription = obj.optString("metaDescription"),
                    metaDescLength = dLen,
                    canonicalUrl = canon,
                    viewportMeta = vp,
                    ogTitle = obj.optString("ogTitle"),
                    h1Count = h1,
                    h2Count = obj.optInt("h2Count"),
                    wordCount = obj.optInt("wordCount"),
                    readingMinutes = obj.optInt("readingMinutes", 1),
                    imagesMissingAltCount = missAlt,
                    emptyLinksCount = obj.optInt("emptyLinksCount"),
                    langAttribute = lang,
                    scorePercent = score.coerceIn(0, 100)
                )
            )
        }
    }

    fun extractLinksAndMedia(tabId: String, callback: (PageLinksMediaResult) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback(PageLinksMediaResult())
            return
        }
        val js = """
            (function() {
              try {
                var links = [];
                var seenL = {};
                document.querySelectorAll('a[href]').forEach(function(a) {
                  var href = a.href || '';
                  if ((href.indexOf('http://') === 0 || href.indexOf('https://') === 0) && !seenL[href] && links.length < 60) {
                    seenL[href] = true;
                    links.push([ (a.innerText || href).trim().slice(0, 80), href ]);
                  }
                });
                var media = [];
                var seenM = {};
                document.querySelectorAll('img[src], video[src], video source[src], audio[src]').forEach(function(el) {
                  var src = el.src || '';
                  if (src && !seenM[src] && media.length < 40) {
                    seenM[src] = true;
                    var tag = el.tagName.toLowerCase();
                    var kind = (tag === 'img') ? 'IMG' : (tag === 'audio' ? 'AUDIO' : 'VIDEO');
                    media.push([ kind, src, (el.getAttribute('alt') || '').slice(0, 60) ]);
                  }
                });
                return JSON.stringify({ links: links, media: media });
              } catch(e) { return '{}'; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val obj = runCatching { JSONObject(unquoteJsResult(raw) ?: "{}") }.getOrDefault(JSONObject())
            val linksArr = obj.optJSONArray("links") ?: JSONArray()
            val mediaArr = obj.optJSONArray("media") ?: JSONArray()
            val links = buildList {
                for (i in 0 until linksArr.length()) {
                    val p = linksArr.optJSONArray(i) ?: continue
                    add(LinkExtractItem(p.optString(0), p.optString(1)))
                }
            }
            val media = buildList {
                for (i in 0 until mediaArr.length()) {
                    val p = mediaArr.optJSONArray(i) ?: continue
                    add(MediaExtractItem(p.optString(0), p.optString(1), p.optString(2)))
                }
            }
            callback(PageLinksMediaResult(links = links, media = media))
        }
    }

    fun removeWebStorageKey(tabId: String, kind: String, key: String, onDone: () -> Unit) {
        val wv = activeWebViews[tabId] ?: return
        val qKey = JSONObject.quote(key)
        val js = when (kind) {
            "localStorage" -> "localStorage.removeItem($qKey);"
            "sessionStorage" -> "sessionStorage.removeItem($qKey);"
            else -> "document.cookie = $qKey + '=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';"
        }
        wv.post {
            wv.evaluateJavascript(js) { onDone() }
        }
    }

    fun clearCurrentDomainSiteData(tabId: String, url: String) {
        val wv = activeWebViews[tabId] ?: return
        val js = "try{localStorage.clear();sessionStorage.clear();}catch(e){}"
        wv.post { wv.evaluateJavascript(js, null) }
        val origin = runCatching {
            val u = Uri.parse(url)
            if (u.scheme != null && u.host != null) "${u.scheme}://${u.host}" else null
        }.getOrNull()
        if (origin != null) {
            val cm = CookieManager.getInstance()
            val existing = cm.getCookie(origin)
            existing?.split(";")?.forEach { pair ->
                val name = pair.substringBefore("=").trim()
                if (name.isNotBlank()) {
                    cm.setCookie(origin, "$name=; Max-Age=0")
                }
            }
            cm.flush()
        }
    }

    fun evaluateSnapshotHtml(tabId: String, callback: (String?) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback(null)
            return
        }
        wv.evaluateJavascript(
            """
            (function() {
              try {
                return '<!DOCTYPE html>\n' + document.documentElement.outerHTML;
              } catch(e) { return ''; }
            })();
            """.trimIndent()
        ) { raw ->
            callback(unquoteJsResult(raw)?.takeIf { it.isNotBlank() })
        }
    }

    fun relayExtensionMessageToTab(tabId: String, extensionId: String, payloadJson: String) {
        val wv = activeWebViews[tabId] ?: return
        val js = "window.__kestrelDispatchMessage && window.__kestrelDispatchMessage(${JSONObject.quote(extensionId)}, ${JSONObject.quote(payloadJson)});"
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun executeScriptInTab(tabId: String, jsCode: String, onDone: (() -> Unit)? = null) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            onDone?.invoke()
            return
        }
        if (jsCode.isBlank()) {
            onDone?.invoke()
            return
        }
        wv.post {
            val curUrl = wv.url.orEmpty()
            val waitingNav = pendingNavigationTabs[tabId] == true
            if (waitingNav || curUrl.isBlank() || curUrl == "about:blank") {
                val queue = pendingInjections.getOrPut(tabId) {
                    java.util.Collections.synchronizedList(mutableListOf())
                }
                queue.add(jsCode to onDone)
            } else {
                wv.evaluateJavascript("try { $jsCode } catch(e) { console.error(e); }") {
                    onDone?.invoke()
                }
            }
        }
    }

    fun autofillCredentials(tabId: String, username: String, password: String) {
        val wv = activeWebViews[tabId] ?: return
        val js = """
            (function(u, p) {
              function setNativeValue(el, val) {
                var desc = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                if (desc && desc.set) desc.set.call(el, val); else el.value = val;
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
              }
              var pwFields = Array.from(document.querySelectorAll('input[type="password"]'));
              pwFields.forEach(function(pf) { setNativeValue(pf, p); });
              var userFields = Array.from(document.querySelectorAll('input[type="email"], input[type="text"], input[name*="user" i], input[name*="mail" i], input[autocomplete="username"]'));
              var targetUser = userFields.find(function(el) { return el.offsetParent !== null; }) || userFields[0];
              if (targetUser && u) setNativeValue(targetUser, u);
            })(${JSONObject.quote(username)}, ${JSONObject.quote(password)});
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun autofillEmailOnly(tabId: String, email: String) {
        val wv = activeWebViews[tabId] ?: return
        val js = """
            (function(em) {
              function setNativeValue(el, val) {
                var desc = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                if (desc && desc.set) desc.set.call(el, val); else el.value = val;
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
              }
              var fields = Array.from(document.querySelectorAll('input[type="email"], input#identifierId, input[name="identifier"], input[autocomplete="username"], input[autocomplete="email"]'));
              var target = fields.find(function(el) { return el.offsetParent !== null; }) || fields[0];
              if (target) {
                target.focus();
                setNativeValue(target, em);
              }
            })(${JSONObject.quote(email)});
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun inspectDomStructure(tabId: String, callback: (DomInspectionResult) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback(DomInspectionResult())
            return
        }
        val js = """
            (function() {
              try {
                var metas = [];
                document.querySelectorAll('meta').forEach(function(m) {
                  var k = m.getAttribute('name') || m.getAttribute('property') || m.getAttribute('http-equiv');
                  var v = m.getAttribute('content');
                  if (k && v && metas.length < 24) metas.push([k, v]);
                });
                var rawHtml = '<!DOCTYPE html>\n' + (document.documentElement ? document.documentElement.outerHTML : '');
                return JSON.stringify({
                  title: document.title || '',
                  url: location.href || '',
                  doctype: document.doctype ? document.doctype.name : 'html',
                  elementCount: document.querySelectorAll('*').length,
                  scriptsCount: document.scripts ? document.scripts.length : 0,
                  stylesheetsCount: document.styleSheets ? document.styleSheets.length : 0,
                  imagesCount: document.images ? document.images.length : 0,
                  formsCount: document.forms ? document.forms.length : 0,
                  linksCount: document.links ? document.links.length : 0,
                  htmlSnippet: rawHtml.slice(0, 12000),
                  metaTags: metas,
                  outlinesActive: !!window.__kestrelDomOutlineOn
                });
              } catch(e) { return '{}'; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val jsonStr = unquoteJsResult(raw) ?: "{}"
            val obj = runCatching { JSONObject(jsonStr) }.getOrDefault(JSONObject())
            val metaArr = obj.optJSONArray("metaTags") ?: JSONArray()
            val metas = buildList {
                for (i in 0 until metaArr.length()) {
                    val pair = metaArr.optJSONArray(i) ?: continue
                    add(pair.optString(0) to pair.optString(1))
                }
            }
            callback(
                DomInspectionResult(
                    title = obj.optString("title"),
                    url = obj.optString("url"),
                    doctype = obj.optString("doctype", "html"),
                    elementCount = obj.optInt("elementCount"),
                    scriptsCount = obj.optInt("scriptsCount"),
                    stylesheetsCount = obj.optInt("stylesheetsCount"),
                    imagesCount = obj.optInt("imagesCount"),
                    formsCount = obj.optInt("formsCount"),
                    linksCount = obj.optInt("linksCount"),
                    htmlSnippet = obj.optString("htmlSnippet"),
                    metaTags = metas,
                    outlinesActive = obj.optBoolean("outlinesActive", false)
                )
            )
        }
    }

    fun inspectCssAndTheme(tabId: String, callback: (CssThemeAnalysis) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback(CssThemeAnalysis())
            return
        }
        val js = """
            (function() {
              try {
                function rgbToHex(rgb) {
                  if (!rgb) return '';
                  var m = rgb.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/);
                  if (!m) return rgb;
                  return '#' + [m[1], m[2], m[3]].map(function(x) {
                    var h = parseInt(x, 10).toString(16);
                    return h.length === 1 ? '0' + h : h;
                  }).join('').toUpperCase();
                }
                var bodyStyle = getComputedStyle(document.body || document.documentElement);
                var h1 = document.querySelector('h1, h2, h3');
                var h1Font = h1 ? getComputedStyle(h1).fontFamily : bodyStyle.fontFamily;
                var themeMeta = document.querySelector('meta[name="theme-color"]');
                var colorSchemeMeta = document.querySelector('meta[name="color-scheme"]');
                var colors = new Set();
                var fonts = new Set();
                var sampleEls = document.querySelectorAll('body, header, nav, main, footer, h1, h2, a, button, .card, section');
                for (var i = 0; i < Math.min(sampleEls.length, 80); i++) {
                  var st = getComputedStyle(sampleEls[i]);
                  if (st.backgroundColor && st.backgroundColor !== 'rgba(0, 0, 0, 0)' && st.backgroundColor !== 'transparent') {
                    colors.add(rgbToHex(st.backgroundColor));
                  }
                  if (st.color) colors.add(rgbToHex(st.color));
                  if (st.fontFamily) fonts.add(st.fontFamily.split(',')[0].replace(/["']/g, '').trim());
                }
                var cssVars = [];
                var rootStyle = getComputedStyle(document.documentElement);
                for (var j = 0; j < rootStyle.length; j++) {
                  var prop = rootStyle[j];
                  if (prop && prop.indexOf('--') === 0) {
                    var val = rootStyle.getPropertyValue(prop).trim();
                    if (val && cssVars.length < 25) cssVars.push([prop, val]);
                  }
                }
                var hints = [];
                if (document.querySelector('[data-reactroot], #__next')) hints.push('React / Next.js');
                if (document.querySelector('[data-v-app], #app[data-v-app]')) hints.push('Vue.js');
                if (document.querySelector('[ng-version]')) hints.push('Angular');
                if (document.querySelector('style[id*="tailwind"], [class*="bg-"], [class*="flex "]')) hints.push('Utility CSS / Tailwind');
                if (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches) hints.push('Dark Mode Pref');

                return JSON.stringify({
                  colorScheme: (colorSchemeMeta && colorSchemeMeta.content) || bodyStyle.colorScheme || 'normal',
                  themeColorMeta: (themeMeta && themeMeta.content) || '',
                  bodyBgColor: rgbToHex(bodyStyle.backgroundColor),
                  bodyTextColor: rgbToHex(bodyStyle.color),
                  primaryHeadingFont: (h1Font || '').split(',')[0].replace(/["']/g, '').trim(),
                  bodyFont: (bodyStyle.fontFamily || '').split(',')[0].replace(/["']/g, '').trim(),
                  fonts: Array.from(fonts).slice(0, 10),
                  dominantColors: Array.from(colors).filter(Boolean).slice(0, 14),
                  stylesheetsCount: document.styleSheets ? document.styleSheets.length : 0,
                  inlineStylesCount: document.querySelectorAll('style').length,
                  cssVariablesCount: cssVars.length,
                  cssVariableSamples: cssVars,
                  frameworkHints: hints
                });
              } catch(e) { return '{}'; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val jsonStr = unquoteJsResult(raw) ?: "{}"
            val obj = runCatching { JSONObject(jsonStr) }.getOrDefault(JSONObject())
            val varsArr = obj.optJSONArray("cssVariableSamples") ?: JSONArray()
            val cssVars = buildList {
                for (i in 0 until varsArr.length()) {
                    val p = varsArr.optJSONArray(i) ?: continue
                    add(p.optString(0) to p.optString(1))
                }
            }
            callback(
                CssThemeAnalysis(
                    colorScheme = obj.optString("colorScheme", "normal"),
                    themeColorMeta = obj.optString("themeColorMeta"),
                    bodyBgColor = obj.optString("bodyBgColor"),
                    bodyTextColor = obj.optString("bodyTextColor"),
                    primaryHeadingFont = obj.optString("primaryHeadingFont"),
                    bodyFont = obj.optString("bodyFont"),
                    fonts = obj.optJSONArray("fonts").toStringList(),
                    dominantColors = obj.optJSONArray("dominantColors").toStringList(),
                    stylesheetsCount = obj.optInt("stylesheetsCount"),
                    inlineStylesCount = obj.optInt("inlineStylesCount"),
                    cssVariablesCount = obj.optInt("cssVariablesCount"),
                    cssVariableSamples = cssVars,
                    frameworkHints = obj.optJSONArray("frameworkHints").toStringList()
                )
            )
        }
    }

    fun inspectStorageAndPerf(tabId: String, callback: (StorageInspectionResult) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback(StorageInspectionResult())
            return
        }
        val js = """
            (function() {
              try {
                var ls = [];
                for (var i = 0; i < Math.min(localStorage.length, 30); i++) {
                  var k = localStorage.key(i);
                  ls.push([k, String(localStorage.getItem(k)).slice(0, 180)]);
                }
                var ss = [];
                for (var j = 0; j < Math.min(sessionStorage.length, 30); j++) {
                  var sk = sessionStorage.key(j);
                  ss.push([sk, String(sessionStorage.getItem(sk)).slice(0, 180)]);
                }
                var ck = (document.cookie || '').split(';').filter(Boolean).slice(0, 30).map(function(c) {
                  var idx = c.indexOf('=');
                  if (idx < 0) return [c.trim(), ''];
                  return [c.slice(0, idx).trim(), c.slice(idx + 1).trim()];
                });
                var nav = performance && performance.getEntriesByType ? performance.getEntriesByType('navigation')[0] : null;
                return JSON.stringify({
                  localStorageItems: ls,
                  sessionStorageItems: ss,
                  cookiesList: ck,
                  loadTimeMs: nav ? Math.round(nav.loadEventEnd) : 0,
                  domInteractiveMs: nav ? Math.round(nav.domInteractive) : 0
                });
              } catch(e) { return '{}'; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val jsonStr = unquoteJsResult(raw) ?: "{}"
            val obj = runCatching { JSONObject(jsonStr) }.getOrDefault(JSONObject())
            fun JSONArray?.toPairList(): List<Pair<String, String>> = buildList {
                if (this@toPairList == null) return@buildList
                for (i in 0 until length()) {
                    val p = optJSONArray(i) ?: continue
                    add(p.optString(0) to p.optString(1))
                }
            }
            callback(
                StorageInspectionResult(
                    localStorageItems = obj.optJSONArray("localStorageItems").toPairList(),
                    sessionStorageItems = obj.optJSONArray("sessionStorageItems").toPairList(),
                    cookiesList = obj.optJSONArray("cookiesList").toPairList(),
                    loadTimeMs = obj.optLong("loadTimeMs"),
                    domInteractiveMs = obj.optLong("domInteractiveMs")
                )
            )
        }
    }

    fun evaluateConsoleJs(tabId: String, code: String, callback: (String) -> Unit) {
        val wv = activeWebViews[tabId]
        if (wv == null) {
            callback("Aucun onglet Web actif.")
            return
        }
        val wrapped = """
            (function() {
              try {
                var __res = (function() { return ($code); })();
                if (__res === undefined) return 'undefined';
                if (typeof __res === 'object') return JSON.stringify(__res, null, 2);
                return String(__res);
              } catch(err1) {
                try {
                  eval(${JSONObject.quote(code)});
                  return '✓ Exécuté';
                } catch(err2) {
                  return 'Erreur : ' + err2.message;
                }
              }
            })();
        """.trimIndent()
        wv.evaluateJavascript(wrapped) { raw ->
            callback(unquoteJsResult(raw) ?: (raw ?: "null"))
        }
    }

    fun toggleDomOutlines(tabId: String, enable: Boolean) {
        val wv = activeWebViews[tabId] ?: return
        val js = if (enable) {
            """
            (function() {
              window.__kestrelDomOutlineOn = true;
              var st = document.getElementById('kestrel-devtools-outline') || document.createElement('style');
              st.id = 'kestrel-devtools-outline';
              st.textContent = '* { outline: 1px solid rgba(56, 189, 248, 0.6) !important; }';
              (document.head || document.documentElement).appendChild(st);
            })();
            """.trimIndent()
        } else {
            """
            (function() {
              window.__kestrelDomOutlineOn = false;
              var st = document.getElementById('kestrel-devtools-outline');
              if (st) st.remove();
            })();
            """.trimIndent()
        }
        wv.post { wv.evaluateJavascript(js, null) }
    }

    fun readMemorySnapshot(tabs: List<BrowserTabState>): SystemResourceSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val runtime = Runtime.getRuntime()
        val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)
        val availMb = memInfo.availMem / (1024L * 1024L)
        return SystemResourceSnapshot(
            activeWebViewsInMemory = activeWebViews.size,
            hibernatedTabsCount = tabs.count { it.isHibernated },
            totalTabsCount = tabs.size,
            appUsedMemoryMb = usedMb,
            systemAvailableMemoryMb = availMb,
            maxActiveTabsLimit = currentSettings.maxActiveTabsInMemory
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createHardenedWebView(tab: BrowserTabState): WebView {
        val webView = KestrelWebView(context) {
            (tabMetadata[tab.id]?.isBackgroundWorkerTab == true) ||
                MediaPlaybackService.status.value.isExtensionKeepAlive ||
                (currentSettings.backgroundAudioEnabled &&
                    (playingMediaTabs.contains(tab.id) || MediaPlaybackService.status.value.isActive || tab.id == activeTabId))
        }
        applySettingsIfChanged(webView, tab, currentSettings)

        webView.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            if (isDoneCounting) {
                onFindMatchesUpdated(activeMatchOrdinal, numberOfMatches)
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
            if (!url.isNullOrBlank()) {
                onDownloadRequested(
                    DownloadRequestInfo(
                        url = url,
                        userAgent = userAgent.orEmpty(),
                        contentDisposition = contentDisposition.orEmpty(),
                        mimeType = mimetype.orEmpty(),
                        contentLength = contentLength
                    )
                )
            }
        }

        webView.addJavascriptInterface(
            extensionManager.createExtJsBridge(
                scope = scope,
                onElementPickedCallback = onElementPicked,
                onDomNodeInspectedCallback = onDomNodeInspected
            ),
            "KestrelExtBridge"
        )
        webView.addJavascriptInterface(
            extensionManager.createPanelJsBridge(
                getTabIdOverride = { tab.id }
            ),
            "KestrelPanelBridge"
        )
        webView.addJavascriptInterface(
            KestrelAuthBridge { pending ->
                val latestTab = tabMetadata[tab.id] ?: tab
                if (!latestTab.isPrivate && currentSettings.autoSavePasswords) {
                    onCredentialsDetected(pending)
                }
            },
            "KestrelAuthBridge"
        )
        webView.addJavascriptInterface(
            KestrelMediaBridge { isPlaying, mediaTitle, mediaHost ->
                if (isPlaying) {
                    playingMediaTabs.add(tab.id)
                } else {
                    playingMediaTabs.remove(tab.id)
                }
                val latest = tabMetadata[tab.id] ?: tab
                val resolvedTitle = mediaTitle.ifBlank { latest.title.ifBlank { "Vidéo Web" } }
                val resolvedHost = mediaHost.ifBlank { runCatching { Uri.parse(latest.url).host.orEmpty() }.getOrDefault("") }
                onMediaPlaybackChanged(tab.id, isPlaying, resolvedTitle, resolvedHost)
            },
            "KestrelMediaBridge"
        )

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: return true

                if (scheme == "javascript" || scheme == "file" || scheme == "content" || scheme == "data") {
                    return true
                }

                if (scheme == "http" || scheme == "https" || scheme == "about") {
                    if (scheme == "http" && currentSettings.httpsOnlyEnabled && request.isForMainFrame) {
                        val upgraded = uri.buildUpon().scheme("https").build().toString()
                        view?.loadUrl(upgraded)
                        return true
                    }
                    if (currentSettings.stripTrackingParams && request.isForMainFrame && (scheme == "http" || scheme == "https")) {
                        val (cleaned, stripped) = TrackingUrlCleaner.cleanUrl(uri.toString())
                        if (stripped > 0 && cleaned != uri.toString()) {
                            view?.loadUrl(cleaned)
                            return true
                        }
                    }
                    if (currentSettings.autoRedirectAmpToCanonical && request.isForMainFrame) {
                        val unwrapped = AmpCanonicalGuard.unwrapAmpUrl(uri.toString())
                        if (!unwrapped.isNullOrBlank() && unwrapped != uri.toString()) {
                            view?.loadUrl(unwrapped)
                            return true
                        }
                    }
                    return false
                }

                if (scheme == "mailto" || scheme == "tel") {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                }
                return true
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                val scheme = request.url.scheme?.lowercase() ?: return null

                if (scheme != "http" && scheme != "https") {
                    return super.shouldInterceptRequest(view, request)
                }

                val host = request.url.host ?: ""
                if (host == "offline.kestrel.local") {
                    return super.shouldInterceptRequest(view, request)
                }

                val resourceType = guessResourceType(reqUrl, request.isForMainFrame)

                if (currentSettings.offlineStrictMode || networkThrottleProfile == NetworkThrottleProfile.OFFLINE) {
                    onNetworkRequestLogged(
                        NetworkLogEntry(
                            tabId = tab.id,
                            method = request.method ?: "GET",
                            url = reqUrl,
                            host = host,
                            resourceType = resourceType,
                            status = NetworkRequestStatus.BLOCKED_OFFLINE
                        )
                    )
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }

                if (networkThrottleProfile == NetworkThrottleProfile.SLOW_3G) {
                    runCatching { Thread.sleep(networkThrottleProfile.latencyMs) }
                }

                val isBgWorkerTab = tabMetadata[tab.id]?.isBackgroundWorkerTab ?: tab.isBackgroundWorkerTab
                val acceptHeader = request.requestHeaders?.get("Accept") ?: request.requestHeaders?.get("accept") ?: ""
                val isImageRequest = resourceType == "IMG" ||
                    (!request.isForMainFrame && acceptHeader.trimStart().startsWith("image/", ignoreCase = true))
                if ((currentSettings.dataSaverNoImages && resourceType == "IMG") || (isBgWorkerTab && isImageRequest)) {
                    onDataSaverBlockedImage()
                    if (isBgWorkerTab) {
                        return WebResourceResponse("image/png", "binary", ByteArrayInputStream(ByteArray(0)))
                    }
                }

                // #17: Feed ALL media/manifest/subtitle/CDN streams from cross-origin iframes and main page (zero site restriction)
                val referer = request.requestHeaders?.get("Referer")
                    ?: request.requestHeaders?.get("referer")
                    ?: tabMetadata[tab.id]?.url.orEmpty()
                extensionManager.recordInterceptedMediaUrl(tab.id, reqUrl, referer)

                if (extensionManager.hasAnyWebRequestWatchers() && extensionManager.matchesAnyWebRequestWatcher(reqUrl)) {
                    extensionManager.dispatchWebRequestEvent(
                        method = request.method ?: "GET",
                        url = reqUrl,
                        resourceType = resourceType,
                        rawBody = null,
                        headersMap = request.requestHeaders,
                        fromJsHook = false
                    )
                }

                val pageHost = runCatching { Uri.parse(tabMetadata[tab.id]?.url ?: "").host }.getOrNull()
                val firewallAction = if (!request.isForMainFrame) resolveFirewallAction(host, pageHost) else null
                if (firewallAction == "BLOCK") {
                    onAdBlocked(tab.id)
                    onNetworkRequestLogged(
                        NetworkLogEntry(
                            tabId = tab.id,
                            method = request.method ?: "GET",
                            url = reqUrl,
                            host = host,
                            resourceType = resourceType,
                            status = NetworkRequestStatus.BLOCKED_FIREWALL
                        )
                    )
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }

                if (firewallAction != "ALLOW" && currentSettings.adBlockEnabled && !request.isForMainFrame) {
                    if (adBlockEngine.shouldBlock(reqUrl, pageHost)) {
                        onAdBlocked(tab.id)
                        onNetworkRequestLogged(
                            NetworkLogEntry(
                                tabId = tab.id,
                                method = request.method ?: "GET",
                                url = reqUrl,
                                host = host,
                                resourceType = resourceType,
                                status = NetworkRequestStatus.BLOCKED_AD
                            )
                        )
                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                }

                onNetworkRequestLogged(
                    NetworkLogEntry(
                        tabId = tab.id,
                        method = request.method ?: "GET",
                        url = reqUrl,
                        host = host,
                        resourceType = resourceType,
                        status = NetworkRequestStatus.ALLOWED
                    )
                )

                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val safeUrl = url ?: return
                val host = runCatching { Uri.parse(safeUrl).host.orEmpty() }.getOrDefault("")
                val phishing = if (currentSettings.antiPhishingEnabled) {
                    PhishingAndIdnGuard.checkUrl(safeUrl).takeIf { it.isSuspicious }
                } else null
                onTabUpdated(tab.id) {
                    it.copy(
                        url = safeUrl,
                        isLoading = true,
                        progress = 10,
                        isHibernated = false,
                        isDesignMode = false,
                        isTranslatedToFrench = false,
                        isSecureHttps = safeUrl.startsWith("https://"),
                        faviconHost = host.ifBlank { it.faviconHost },
                        phishingWarning = phishing,
                        canGoBack = view?.canGoBack() ?: false,
                        canGoForward = view?.canGoForward() ?: false,
                        offlineHtmlOverride = null,
                        discoveredRssFeedUrl = null,
                        themeColorArgb = null
                    )
                }
                if (currentSettings.javaScriptEnabled && view != null) {
                    val keepUnlock = currentSettings.backgroundAudioEnabled ||
                        (tabMetadata[tab.id]?.isBackgroundWorkerTab == true) ||
                        MediaPlaybackService.status.value.isExtensionKeepAlive
                    injectBackgroundMediaUnlocker(view, keepUnlock)
                    if (currentSettings.antiFingerprintEnabled) {
                        injectAntiFingerprintShield(view)
                    }
                    if (extensionManager.hasAnyWebRequestWatchers()) {
                        injectWebRequestCaptureHook(view)
                    }
                    injectExtensions(view, tab.id, safeUrl, "document_start")
                    injectUserscripts(view, safeUrl, "document_start")
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val safeUrl = url ?: return
                pendingNavigationTabs.remove(tab.id)
                val latestTab = tabMetadata[tab.id] ?: tab
                val pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: safeUrl
                val host = runCatching { Uri.parse(safeUrl).host?.lowercase().orEmpty() }.getOrDefault("")
                onTabUpdated(tab.id) {
                    it.copy(
                        url = safeUrl,
                        title = pageTitle,
                        isLoading = false,
                        progress = 100,
                        isSecureHttps = safeUrl.startsWith("https://"),
                        faviconHost = host.ifBlank { it.faviconHost },
                        canGoBack = view?.canGoBack() ?: false,
                        canGoForward = view?.canGoForward() ?: false
                    )
                }
                if (safeUrl.startsWith("http://") || safeUrl.startsWith("https://")) {
                    onPageVisited(safeUrl, pageTitle, latestTab.isPrivate)
                }
                if (!latestTab.isPrivate) {
                    CookieManager.getInstance().flush()
                }
                if (view != null) {
                    if (currentSettings.adBlockEnabled) {
                        injectCosmeticAdHide(view, host)
                    }
                    if (isForceDarkEffectiveForHost(currentSettings, host)) {
                        applyForceDarkCssFallback(view, true)
                    }
                    if (latestTab.isMuted) {
                        applyMediaMute(tab.id, true)
                    }
                    if (currentSettings.javaScriptEnabled) {
                        val keepUnlock = currentSettings.backgroundAudioEnabled ||
                            latestTab.isBackgroundWorkerTab ||
                            MediaPlaybackService.status.value.isExtensionKeepAlive
                        injectBackgroundMediaUnlocker(view, keepUnlock)
                        injectExtensions(view, tab.id, safeUrl, "document_end")
                        injectUserscripts(view, safeUrl, "document_end")
                        if (currentSettings.autoDismissCookieBanners) {
                            view.evaluateJavascript(CookieBannerDismissJs.script, null)
                        }
                        if (currentSettings.autoRedirectAmpToCanonical && AmpCanonicalGuard.looksLikeAmpPage(safeUrl)) {
                            view.evaluateJavascript(AmpCanonicalGuard.canonicalProbeJs) { raw ->
                                val canonical = unquoteJsResult(raw)?.trim().orEmpty()
                                if (canonical.startsWith("http://") || canonical.startsWith("https://")) {
                                    if (canonical != safeUrl && !AmpCanonicalGuard.looksLikeAmpPage(canonical)) {
                                        view.loadUrl(canonical)
                                    }
                                }
                            }
                        }
                        probeRssFeedLink(view, tab.id, safeUrl)
                        if (currentSettings.dynamicSiteTintEnabled && !latestTab.isPrivate) {
                            probeThemeColorMeta(view, tab.id, safeUrl)
                        }
                        drainPendingInjections(view, tab.id)
                        if (!latestTab.isPrivate && currentSettings.autoSavePasswords) {
                            injectCredentialObserver(view)
                        }
                    } else {
                        drainPendingInjections(view, tab.id)
                    }
                    if (!latestTab.isPrivate && !latestTab.isBackgroundWorkerTab && tab.id == activeTabId) {
                        captureTabThumbnail(tab.id)
                    }
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    pendingNavigationTabs.remove(tab.id)
                    onTabUpdated(tab.id) { it.copy(isLoading = false) }
                    if (view != null) drainPendingInjections(view, tab.id)
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                pendingNavigationTabs.remove(tab.id)
                val stale = pendingInjections.remove(tab.id)
                stale?.forEach { (_, onDone) -> onDone?.invoke() }
                val removed = activeWebViews.remove(tab.id)
                removed?.removeAllViews()
                removed?.destroy()
                onTabUpdated(tab.id) { it.copy(isLoading = false) }
                return true
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onTabUpdated(tab.id) {
                    it.copy(progress = newProgress, isLoading = newProgress < 100)
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    onTabUpdated(tab.id) { it.copy(title = title) }
                }
            }

            override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                val host = runCatching { Uri.parse(view?.url ?: "").host?.lowercase().orEmpty() }.getOrDefault("")
                if (icon != null && host.isNotBlank()) {
                    faviconService?.cacheFavicon(host, icon)
                    onTabUpdated(tab.id) { it.copy(faviconHost = host) }
                }
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val host = request.origin?.host?.lowercase().orEmpty()
                val perm = sitePermissionsMap[host]
                val grantedResources = request.resources.filter { res ->
                    when (res) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> perm?.allowCamera == true
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> perm?.allowMic == true
                        else -> false
                    }
                }.toTypedArray()
                if (grantedResources.isNotEmpty()) {
                    request.grant(grantedResources)
                } else {
                    request.deny()
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                onFullscreenVideoChanged(view, callback)
            }

            override fun onHideCustomView() {
                onFullscreenVideoChanged(null, null)
            }

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                val msg = consoleMessage ?: return super.onConsoleMessage(null)
                val level = when (msg.messageLevel()) {
                    ConsoleMessage.MessageLevel.ERROR -> ConsoleLogLevel.ERROR
                    ConsoleMessage.MessageLevel.WARNING -> ConsoleLogLevel.WARN
                    ConsoleMessage.MessageLevel.LOG -> ConsoleLogLevel.LOG
                    else -> ConsoleLogLevel.INFO
                }
                onConsoleLogged(
                    ConsoleLogEntry(
                        level = level,
                        message = msg.message() ?: "",
                        source = "${msg.sourceId()}:${msg.lineNumber()}"
                    )
                )
                return super.onConsoleMessage(consoleMessage)
            }
        }

        return webView
    }

    private fun applySettingsIfChanged(
        webView: WebView,
        tab: BrowserTabState,
        settings: BrowserSettings
    ) {
        val pageHost = runCatching { Uri.parse(tab.url).host?.lowercase() }.getOrNull().orEmpty()
        val sitePerm = pageHost.takeIf { it.isNotBlank() }?.let { sitePermissionsMap[it] }
        val isBgWorker = tabMetadata[tab.id]?.isBackgroundWorkerTab ?: tab.isBackgroundWorkerTab
        val sig = buildString {
            append(settings.javaScriptEnabled).append('|')
            append(tab.isPrivate).append('|')
            append(settings.blockPopupsEnabled).append('|')
            append(tab.textZoomPercent).append('|')
            append(settings.dataSaverNoImages).append('|')
            append(isBgWorker).append('|')
            append(tab.isDesktopMode).append('|')
            append(settings.userAgentPreset.name).append('|')
            append(settings.customUserAgent).append('|')
            append(settings.offlineStrictMode).append('|')
            append(isForceDarkEffectiveForHost(settings, pageHost)).append('|')
            append(sitePerm?.allowJs).append('|')
            append(sitePerm?.allowPopups)
        }
        if (lastAppliedSettingsSig[tab.id] == sig) return
        lastAppliedSettingsSig[tab.id] = sig
        applySettingsToWebView(webView, tab, settings)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun applySettingsToWebView(
        webView: WebView,
        tab: BrowserTabState,
        settings: BrowserSettings
    ) {
        val pageHost = runCatching { Uri.parse(tab.url).host?.lowercase() }.getOrNull()
        val sitePerm = pageHost?.let { sitePermissionsMap[it] }
        webView.settings.apply {
            javaScriptEnabled = sitePerm?.allowJs ?: settings.javaScriptEnabled
            domStorageEnabled = !tab.isPrivate
            databaseEnabled = !tab.isPrivate
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            mediaPlaybackRequiresUserGesture = false
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            val allowPopups = !settings.blockPopupsEnabled || (sitePerm?.allowPopups == true)
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = allowPopups
            textZoom = tab.textZoomPercent.coerceIn(50, 200)
            val blockImages = settings.dataSaverNoImages ||
                (tabMetadata[tab.id]?.isBackgroundWorkerTab ?: tab.isBackgroundWorkerTab)
            loadsImagesAutomatically = !blockImages
            blockNetworkImage = blockImages

            val uaOverride = when {
                tab.isDesktopMode -> UserAgentPreset.DESKTOP_CHROME.userAgentString
                settings.customUserAgent.isNotBlank() -> settings.customUserAgent.trim()
                else -> settings.userAgentPreset.userAgentString
            }
            userAgentString = uaOverride ?: defaultUserAgentCache

            cacheMode = if (settings.offlineStrictMode) {
                WebSettings.LOAD_CACHE_ONLY
            } else {
                WebSettings.LOAD_DEFAULT
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                isAlgorithmicDarkeningAllowed = isForceDarkEffectiveForHost(settings, pageHost)
            }
        }
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(!tab.isPrivate)
        cm.setAcceptThirdPartyCookies(webView, !tab.isPrivate)
    }

    /**
     * Prevents websites (YouTube, Twitch, Dailymotion, Vimeo, etc.) from auto-pausing
     * HTML5 <video>/<audio> when the phone screen turns off or the app is minimized,
     * and notifies KestrelMediaBridge so background WakeLock + ForegroundService start automatically.
     */
    private fun injectBackgroundMediaUnlocker(webView: WebView, enabled: Boolean) {
        val js = """
            (function() {
              window.__kestrelBgMediaUnlock = ${if (enabled) "true" else "false"};
              if (window.__kestrelBgMediaHooked) return;
              window.__kestrelBgMediaHooked = true;
              window.__kestrelLastUserTouch = 0;

              function markUserTouch() { window.__kestrelLastUserTouch = Date.now(); }
              try {
                window.addEventListener('pointerdown', markUserTouch, true);
                window.addEventListener('touchstart', markUserTouch, true);
                window.addEventListener('keydown', markUserTouch, true);
              } catch(e) {}

              function installVisibilitySpoof() {
                var origHiddenDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden') ||
                                     Object.getOwnPropertyDescriptor(document, 'hidden');
                var origVisDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState') ||
                                  Object.getOwnPropertyDescriptor(document, 'visibilityState');
                var origHasFocus = document.hasFocus ? document.hasFocus.bind(document) : function() { return true; };

                try {
                  Object.defineProperty(document, 'hidden', {
                    configurable: true,
                    get: function() {
                      if (window.__kestrelBgMediaUnlock) return false;
                      return origHiddenDesc && origHiddenDesc.get ? origHiddenDesc.get.call(document) : false;
                    }
                  });
                } catch(e) {}
                try {
                  Object.defineProperty(document, 'webkitHidden', {
                    configurable: true,
                    get: function() {
                      if (window.__kestrelBgMediaUnlock) return false;
                      return origHiddenDesc && origHiddenDesc.get ? origHiddenDesc.get.call(document) : false;
                    }
                  });
                } catch(e) {}
                try {
                  Object.defineProperty(document, 'visibilityState', {
                    configurable: true,
                    get: function() {
                      if (window.__kestrelBgMediaUnlock) return 'visible';
                      return origVisDesc && origVisDesc.get ? origVisDesc.get.call(document) : 'visible';
                    }
                  });
                } catch(e) {}
                try {
                  Object.defineProperty(document, 'webkitVisibilityState', {
                    configurable: true,
                    get: function() {
                      if (window.__kestrelBgMediaUnlock) return 'visible';
                      return origVisDesc && origVisDesc.get ? origVisDesc.get.call(document) : 'visible';
                    }
                  });
                } catch(e) {}
                try {
                  document.hasFocus = function() {
                    return window.__kestrelBgMediaUnlock ? true : origHasFocus();
                  };
                } catch(e) {}
              }
              installVisibilitySpoof();

              ['visibilitychange', 'webkitvisibilitychange', 'mozvisibilitychange', 'pagehide', 'freeze'].forEach(function(evtName) {
                try {
                  document.addEventListener(evtName, function(ev) {
                    if (window.__kestrelBgMediaUnlock) {
                      ev.stopImmediatePropagation();
                    }
                  }, true);
                  window.addEventListener(evtName, function(ev) {
                    if (window.__kestrelBgMediaUnlock) {
                      ev.stopImmediatePropagation();
                    }
                  }, true);
                } catch(e) {}
              });

              var origPause = HTMLMediaElement.prototype.pause;
              HTMLMediaElement.prototype.pause = function() {
                try {
                  var userInitiated = (Date.now() - (window.__kestrelLastUserTouch || 0)) < 1500;
                  if (window.__kestrelBgMediaUnlock &&
                      !window.__kestrelAllowManualPause &&
                      !userInitiated &&
                      !this.ended &&
                      this.currentTime > 0 &&
                      document.wasDiscarded !== true &&
                      window.__kestrelRecentlyHidden) {
                    return;
                  }
                } catch(e) {}
                return origPause.apply(this, arguments);
              };

              window.addEventListener('blur', function() {
                window.__kestrelRecentlyHidden = true;
                setTimeout(function() { window.__kestrelRecentlyHidden = false; }, 2500);
              }, true);

              var reportPauseTimer = null;
              var lastReportedPlaying = null;
              function reportState(playing) {
                try {
                  if (playing && reportPauseTimer) {
                    clearTimeout(reportPauseTimer);
                    reportPauseTimer = null;
                  }
                  if (lastReportedPlaying === playing) return;
                  lastReportedPlaying = playing;
                  if (window.KestrelMediaBridge && window.KestrelMediaBridge.onMediaState) {
                    window.KestrelMediaBridge.onMediaState(
                      Boolean(playing),
                      String(document.title || ''),
                      String(location.hostname || '')
                    );
                  }
                } catch(e) {}
              }

              function anyMediaPlaying() {
                var list = document.querySelectorAll('video, audio');
                for (var i = 0; i < list.length; i++) {
                  if (!list[i].paused && !list[i].ended) return true;
                }
                return false;
              }

              document.addEventListener('play', function(ev) {
                var t = ev && ev.target;
                if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                  reportState(true);
                }
              }, true);

              document.addEventListener('playing', function(ev) {
                var t = ev && ev.target;
                if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                  reportState(true);
                }
              }, true);

              document.addEventListener('pause', function(ev) {
                if (reportPauseTimer) clearTimeout(reportPauseTimer);
                reportPauseTimer = setTimeout(function() {
                  reportPauseTimer = null;
                  reportState(anyMediaPlaying());
                }, 1100);
              }, true);

              document.addEventListener('ended', function() {
                if (reportPauseTimer) clearTimeout(reportPauseTimer);
                reportPauseTimer = setTimeout(function() {
                  reportPauseTimer = null;
                  reportState(anyMediaPlaying());
                }, 400);
              }, true);

              // Auto-dismiss YouTube "Video paused. Continue watching?" prompt when background keep-alive is on
              if (/(^|\.)youtube\.com$/i.test(location.hostname || '')) {
                setInterval(function() {
                  if (!window.__kestrelBgMediaUnlock) return;
                  try {
                    var dialogs = document.querySelectorAll('ytm-confirm-dialog-renderer, tp-yt-paper-dialog, [role="dialog"]');
                    for (var i = 0; i < dialogs.length; i++) {
                      var dlg = dialogs[i];
                      var txt = (dlg.textContent || '').toLowerCase();
                      if (/continue watching|continuer à regarder|vidéo en pause|video paused/.test(txt)) {
                        var btn = dlg.querySelector('button, [role="button"], tp-yt-paper-button');
                        if (btn) btn.click();
                      }
                    }
                  } catch(e) {}
                }, 4000);
              }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun applyForceDarkCssFallback(webView: WebView, enable: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        val js = if (enable) {
            """
            (function() {
              if (document.getElementById('kestrel-force-dark')) return;
              var st = document.createElement('style');
              st.id = 'kestrel-force-dark';
              st.textContent = 'html { filter: invert(0.92) hue-rotate(180deg) !important; background: #111 !important; } img, video, picture, svg { filter: invert(1) hue-rotate(180deg) !important; }';
              (document.head || document.documentElement).appendChild(st);
            })();
            """.trimIndent()
        } else {
            "(function(){ var s = document.getElementById('kestrel-force-dark'); if (s) s.remove(); })();"
        }
        webView.evaluateJavascript(js, null)
    }

    private fun injectAntiFingerprintShield(webView: WebView) {
        val js = """
            (function(){
              if (window.__kestrelFpShield) return;
              window.__kestrelFpShield = true;
              try {
                var origGetData = CanvasRenderingContext2D.prototype.getImageData;
                CanvasRenderingContext2D.prototype.getImageData = function(x, y, w, h) {
                  var res = origGetData.apply(this, arguments);
                  if (res && res.data && res.data.length >= 4) {
                    res.data[0] = res.data[0] ^ 1;
                  }
                  return res;
                };
              } catch(e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun injectCosmeticAdHide(webView: WebView, host: String = "") {
        val perSiteRules = hiddenSelectorsByHost[host.lowercase()].orEmpty()
        val extraCss = if (perSiteRules.isNotEmpty()) {
            "\n" + perSiteRules.joinToString(", ") + " { display: none !important; visibility: hidden !important; }"
        } else ""
        val css = JSONObject.quote(adBlockEngine.cosmeticHideCss() + extraCss)
        val js = """
            (function(){
              try {
                if (document.getElementById('kestrel-adblock-css')) return;
                var s = document.createElement('style');
                s.id = 'kestrel-adblock-css';
                s.textContent = $css;
                (document.head || document.documentElement).appendChild(s);
              } catch(e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun injectCredentialObserver(webView: WebView) {
        val js = """
            (function(){
              if (window.__kestrelAuthObserverInstalled) return;
              window.__kestrelAuthObserverInstalled = true;
              var lastSent = '';
              var cachedUser = '';
              var cachedPw = '';

              function isSearchInput(el) {
                var t = (el.type || '').toLowerCase();
                var meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                return t === 'search' || meta.indexOf('search') >= 0 || meta.indexOf('recherch') >= 0;
              }

              function findPasswordInput(root) {
                var scope = (root && root.querySelectorAll) ? root : document;
                var candidates = Array.from(scope.querySelectorAll('input[type="password"], input[data-kestrel-pw="1"], input[autocomplete="current-password"], input[autocomplete="new-password"]'));
                if (candidates.length === 0 && scope !== document) {
                  candidates = Array.from(document.querySelectorAll('input[type="password"], input[data-kestrel-pw="1"], input[autocomplete="current-password"], input[autocomplete="new-password"]'));
                }
                for (var i = 0; i < candidates.length; i++) {
                  if ((candidates[i].value || '').length >= 2) return candidates[i];
                }
                return candidates[0] || null;
              }

              function findUsernameNear(pwInput) {
                var container = (pwInput && (pwInput.form || pwInput.closest('form, section, main, article, div'))) || document;
                var inputs = Array.from(container.querySelectorAll('input'));
                if (inputs.length < 2) inputs = Array.from(document.querySelectorAll('input'));
                var pwIdx = inputs.indexOf(pwInput);
                var best = null;
                var bestScore = -1;
                for (var i = 0; i < inputs.length; i++) {
                  var el = inputs[i];
                  if (el === pwInput) continue;
                  var t = (el.type || 'text').toLowerCase();
                  if (t === 'password' || t === 'hidden' || t === 'submit' || t === 'button' || t === 'checkbox' || t === 'radio' || t === 'file') continue;
                  if (isSearchInput(el)) continue;
                  var val = (el.value || '').trim();
                  if (!val) continue;
                  var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                  var meta = ((el.name || '') + ' ' + (el.id || '') + ' ' + (el.placeholder || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                  var score = 1;
                  if (t === 'email' || ac === 'username' || ac === 'email') score += 5;
                  if (/user|mail|login|ident|pseudo|phone|tel|account|compte|nom/.test(meta)) score += 4;
                  if (pwIdx >= 0 && i < pwIdx) score += 2;
                  if (score > bestScore) {
                    bestScore = score;
                    best = el;
                  }
                }
                return best ? (best.value || '').trim() : '';
              }

              function snapshotInputs(root) {
                try {
                  var pwInput = findPasswordInput(root);
                  if (pwInput) {
                    pwInput.setAttribute('data-kestrel-pw', '1');
                    var pw = pwInput.value || '';
                    if (pw.length >= 2) {
                      cachedPw = pw;
                      var u = findUsernameNear(pwInput);
                      if (u) cachedUser = u;
                      return { user: u || cachedUser, pw: pw };
                    }
                  }
                } catch(e) {}
                return cachedPw.length >= 2 ? { user: cachedUser, pw: cachedPw } : null;
              }

              function emitCredentials(root) {
                try {
                  var snap = snapshotInputs(root);
                  if (!snap || !snap.pw || snap.pw.length < 2) return;
                  var uname = (snap.user || '').trim();
                  var sig = location.hostname + '|' + uname + '|' + snap.pw;
                  if (sig !== lastSent && window.KestrelAuthBridge) {
                    lastSent = sig;
                    window.KestrelAuthBridge.onLoginSubmitted(location.origin, location.hostname, uname, snap.pw);
                  }
                } catch(e) {}
              }

              document.addEventListener('input', function(ev) {
                var t = ev.target;
                if (t && t.tagName === 'INPUT') {
                  if ((t.type || '').toLowerCase() === 'password') {
                    t.setAttribute('data-kestrel-pw', '1');
                  }
                  snapshotInputs(t.form || document);
                }
              }, true);

              document.addEventListener('submit', function(ev) {
                emitCredentials(ev.target);
              }, true);

              document.addEventListener('pointerdown', function(ev) {
                var btn = ev.target && ev.target.closest ? ev.target.closest('button, input[type="submit"], input[type="button"], [role="button"], a') : null;
                if (btn) {
                  snapshotInputs(btn.form || btn.closest('form, div, section, main') || document);
                }
              }, true);

              document.addEventListener('click', function(ev) {
                var btn = ev.target && ev.target.closest ? ev.target.closest('button, input[type="submit"], input[type="button"], [role="button"], a') : null;
                if (!btn) return;
                var scope = btn.form || btn.closest('form, section, main') || document;
                var hasPwField = !!findPasswordInput(scope) || cachedPw.length >= 2;
                if (hasPwField) {
                  emitCredentials(scope);
                }
              }, true);

              document.addEventListener('keydown', function(ev) {
                if (ev.key === 'Enter') {
                  var scope = (ev.target && ev.target.form) || document;
                  if (findPasswordInput(scope) || cachedPw.length >= 2) {
                    emitCredentials(scope);
                  }
                }
              }, true);

              window.addEventListener('pagehide', function() { emitCredentials(document); }, true);
              window.addEventListener('beforeunload', function() { emitCredentials(document); }, true);
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun drainPendingInjections(webView: WebView, tabId: String) {
        val list = pendingInjections.remove(tabId) ?: return
        val copy = synchronized(list) { list.toList() }
        copy.forEach { (code, onDone) ->
            webView.post {
                webView.evaluateJavascript("try { $code } catch(e) { console.error(e); }") {
                    onDone?.invoke()
                }
            }
        }
    }

    private fun injectWebRequestCaptureHook(webView: WebView) {
        val js = """
            (function(){
              if (window.__kestrelWebReqHookInstalled) return;
              window.__kestrelWebReqHookInstalled = true;
              function emitReq(method, url, body, headers) {
                try {
                  if (!window.KestrelExtBridge || !window.KestrelExtBridge.notifyWebRequestCaptured) return;
                  var absUrl = new URL(String(url || ''), location.href).href;
                  var bodyStr = '';
                  if (typeof body === 'string') {
                    bodyStr = body.slice(0, 65536);
                  } else if (body instanceof URLSearchParams) {
                    bodyStr = body.toString().slice(0, 65536);
                  } else if (body instanceof FormData) {
                    var pairs = [];
                    body.forEach(function(v, k) { pairs.push(encodeURIComponent(k) + '=' + encodeURIComponent(String(v))); });
                    bodyStr = pairs.join('&').slice(0, 65536);
                  }
                  window.KestrelExtBridge.notifyWebRequestCaptured(JSON.stringify({
                    method: String(method || 'GET').toUpperCase(),
                    url: absUrl,
                    body: bodyStr || null,
                    headers: headers || {}
                  }));
                } catch(e) {}
              }
              if (window.fetch) {
                var origFetch = window.fetch;
                window.fetch = function(input, init) {
                  try {
                    var reqUrl = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                    var method = (init && init.method) || (input && input.method) || 'GET';
                    var body = (init && init.body) || null;
                    var hdrs = {};
                    if (init && init.headers) {
                      if (init.headers instanceof Headers) {
                        init.headers.forEach(function(v, k) { hdrs[k] = v; });
                      } else if (typeof init.headers === 'object') {
                        Object.keys(init.headers).forEach(function(k) { hdrs[k] = String(init.headers[k]); });
                      }
                    }
                    emitReq(method, reqUrl, body, hdrs);
                  } catch(e) {}
                  return origFetch.apply(this, arguments);
                };
              }
              if (window.XMLHttpRequest) {
                var origOpen = XMLHttpRequest.prototype.open;
                var origSetHdr = XMLHttpRequest.prototype.setRequestHeader;
                var origSend = XMLHttpRequest.prototype.send;
                XMLHttpRequest.prototype.open = function(method, url) {
                  this.__kMethod = method || 'GET';
                  this.__kUrl = url || '';
                  this.__kHeaders = {};
                  return origOpen.apply(this, arguments);
                };
                XMLHttpRequest.prototype.setRequestHeader = function(name, value) {
                  try {
                    if (!this.__kHeaders) this.__kHeaders = {};
                    this.__kHeaders[String(name)] = String(value);
                  } catch(e) {}
                  return origSetHdr.apply(this, arguments);
                };
                XMLHttpRequest.prototype.send = function(body) {
                  try {
                    emitReq(this.__kMethod || 'GET', this.__kUrl || '', body, this.__kHeaders || {});
                  } catch(e) {}
                  return origSend.apply(this, arguments);
                };
              }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun injectExtensions(webView: WebView, tabId: String, url: String, phase: String) {
        val tabNumId = extensionManager.getOrAssignNumericTabId(tabId)
        scope.launch(Dispatchers.Main) {
            val script = extensionManager.buildInjectionScript(url, phase, tabNumId)
            if (script.isNotBlank()) {
                webView.evaluateJavascript(script, null)
            }
        }
    }

    private fun injectUserscripts(webView: WebView, url: String, phase: String) {
        val scripts = userscriptsCache
        if (scripts.isEmpty()) return
        val bundle = UserscriptCodec.buildInjectionBundle(scripts, url, phase)
        if (bundle.isNotBlank()) {
            webView.evaluateJavascript(bundle, null)
        }
    }

    private fun probeRssFeedLink(webView: WebView, tabId: String, pageUrl: String) {
        if (!pageUrl.startsWith("http://") && !pageUrl.startsWith("https://")) return
        val js = """
            (function(){
              try {
                var link = document.querySelector('link[rel~="alternate"][type*="rss"], link[rel~="alternate"][type*="atom"]');
                return link && link.href ? link.href : '';
              } catch(e) { return ''; }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js) { raw ->
            val feedUrl = unquoteJsResult(raw)?.trim().orEmpty()
            if (feedUrl.startsWith("http://") || feedUrl.startsWith("https://")) {
                onTabUpdated(tabId) { it.copy(discoveredRssFeedUrl = feedUrl) }
            }
        }
    }

    private fun isForceDarkEffectiveForHost(settings: BrowserSettings, host: String?): Boolean {
        if (!settings.forceDarkWeb) return false
        val cleanHost = host?.trim()?.lowercase().orEmpty()
        if (cleanHost.isBlank()) return true
        val bypass = settings.darkWebBypassHostsCsv
            .split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
        return !bypass.any { b -> cleanHost == b || cleanHost.endsWith(".$b") }
    }

    private fun probeThemeColorMeta(webView: WebView, tabId: String, pageUrl: String) {
        if (!pageUrl.startsWith("http://") && !pageUrl.startsWith("https://")) return
        val js = """
            (function(){
              try {
                var m = document.querySelector('meta[name="theme-color"]');
                return m && m.content ? String(m.content).trim() : '';
              } catch(e) { return ''; }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js) { raw ->
            val colorStr = unquoteJsResult(raw)?.trim().orEmpty()
            val parsed = parseCssColorToArgb(colorStr)
            onTabUpdated(tabId) { it.copy(themeColorArgb = parsed) }
        }
    }

    private fun parseCssColorToArgb(raw: String): Int? {
        if (raw.isBlank()) return null
        val trimmed = raw.trim().lowercase()
        if (trimmed.startsWith("#")) {
            val expanded = if (trimmed.length == 4) {
                val r = trimmed[1]
                val g = trimmed[2]
                val b = trimmed[3]
                "#$r$r$g$g$b$b"
            } else {
                trimmed
            }
            return runCatching { android.graphics.Color.parseColor(expanded) }.getOrNull()
        }
        val rgbMatch = Regex("rgba?\\(\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})").find(trimmed)
        if (rgbMatch != null) {
            val r = rgbMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: return null
            val g = rgbMatch.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: return null
            val b = rgbMatch.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: return null
            return android.graphics.Color.rgb(r, g, b)
        }
        return runCatching { android.graphics.Color.parseColor(trimmed) }.getOrNull()
    }

    private fun guessResourceType(url: String, isMainFrame: Boolean): String {
        if (isMainFrame) return "DOC"
        val clean = url.substringBefore('?').lowercase()
        return when {
            clean.endsWith(".js") || clean.endsWith(".mjs") -> "JS"
            clean.endsWith(".css") -> "CSS"
            clean.endsWith(".png") || clean.endsWith(".jpg") || clean.endsWith(".jpeg") ||
                clean.endsWith(".webp") || clean.endsWith(".svg") || clean.endsWith(".gif") -> "IMG"
            clean.endsWith(".woff2") || clean.endsWith(".woff") || clean.endsWith(".ttf") -> "FONT"
            clean.contains("/api/") || clean.contains("graphql") || clean.endsWith(".json") -> "XHR"
            else -> "RES"
        }
    }

    private fun unquoteJsResult(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val s = optString(i)
                if (s.isNotBlank()) add(s)
            }
        }
    }

    private fun isValidNavigableUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}

private class KestrelWebView(
    context: Context,
    private val keepMediaAlivePredicate: () -> Boolean
) : WebView(context) {
    @Volatile
    private var destroyed = false

    fun markDestroyed() {
        destroyed = true
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        val effective = if (!destroyed && visibility != View.VISIBLE && keepMediaAlivePredicate()) {
            View.VISIBLE
        } else {
            visibility
        }
        super.onWindowVisibilityChanged(effective)
    }
}

private class KestrelMediaBridge(
    private val onState: (isPlaying: Boolean, title: String, host: String) -> Unit
) {
    @JavascriptInterface
    fun onMediaState(isPlaying: Boolean, title: String, host: String) {
        onState(isPlaying, title.trim(), host.trim())
    }
}

private class KestrelAuthBridge(
    private val onLoginSubmittedCallback: (PendingCredentialSave) -> Unit
) {
    @JavascriptInterface
    fun onLoginSubmitted(origin: String, host: String, username: String, password: String) {
        if (host.isBlank() || password.isBlank() || password.length > 256) return
        onLoginSubmittedCallback(
            PendingCredentialSave(
                host = host.trim().lowercase(),
                origin = origin.trim(),
                username = username.trim().ifBlank { "Compte" },
                password = password
            )
        )
    }
}
