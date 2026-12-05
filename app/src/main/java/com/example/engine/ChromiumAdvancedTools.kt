package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.WebView
import java.io.File
import java.io.FileOutputStream

/**
 * Modular helpers for advanced Chromium DOM translation (#40), visual element picker (#52),
 * interactive node inspector (#61), full-page screenshot (#67), viewport eyedropper (#68),
 * Core Web Vitals (#69), and smart cache inspection (#80).
 */
object ChromiumAdvancedTools {

    fun buildInPageTranslateJs(): String = """
        (function() {
          if (window.__kestrelOrigNodes && window.__kestrelTranslated) return;
          window.__kestrelOrigNodes = window.__kestrelOrigNodes || [];
          window.__kestrelTranslated = true;
          const walker = document.createTreeWalker(document.body || document.documentElement, NodeFilter.SHOW_TEXT, null, false);
          const nodes = [];
          let n;
          while ((n = walker.nextNode())) {
            const p = n.parentElement;
            if (!p) continue;
            const tag = p.tagName;
            if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT' || tag === 'CODE' || tag === 'PRE') continue;
            const txt = (n.nodeValue || '').trim();
            if (txt.length >= 2 && nodes.length < 320) {
              nodes.push(n);
              if (!n.__kestrelOrigText) n.__kestrelOrigText = n.nodeValue;
            }
          }
          window.__kestrelOrigNodes = nodes;
          const batchSize = 25;
          async function translateBatch(slice) {
            const joined = slice.map(x => x.nodeValue.trim()).join('\n|||\n');
            try {
              const url = 'https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=fr&dt=t&q=' + encodeURIComponent(joined);
              const resp = await fetch(url);
              const data = await resp.json();
              const translatedFull = (data && data[0] ? data[0].map(p => p[0]).join('') : '');
              const parts = translatedFull.split(/\s*\|\|\|\s*/);
              slice.forEach((node, idx) => {
                if (parts[idx] && parts[idx].trim()) node.nodeValue = parts[idx].trim();
              });
            } catch (e) {}
          }
          (async function() {
            for (let i = 0; i < nodes.length; i += batchSize) {
              await translateBatch(nodes.slice(i, i + batchSize));
            }
          })();
        })();
    """.trimIndent()

    fun buildRestoreTranslationJs(): String = """
        (function() {
          window.__kestrelTranslated = false;
          if (Array.isArray(window.__kestrelOrigNodes)) {
            window.__kestrelOrigNodes.forEach(function(n) {
              if (n && n.__kestrelOrigText) n.nodeValue = n.__kestrelOrigText;
            });
          }
        })();
    """.trimIndent()

    fun buildStartElementPickerJs(): String = """
        (function() {
          if (window.__kestrelPickerActive) return;
          window.__kestrelPickerActive = true;
          function computeSelector(el) {
            if (!el || el.nodeType !== 1) return '';
            if (el.id) return '#' + CSS.escape(el.id);
            const parts = [];
            let cur = el;
            while (cur && cur.nodeType === 1 && cur !== document.body && parts.length < 4) {
              let seg = cur.tagName.toLowerCase();
              const cls = Array.from(cur.classList || []).filter(c => c && !c.startsWith('kestrel-')).slice(0, 2);
              if (cls.length) seg += '.' + cls.map(c => CSS.escape(c)).join('.');
              parts.unshift(seg);
              cur = cur.parentElement;
            }
            return parts.join(' > ');
          }
          window.__kestrelPickerHandler = function(ev) {
            ev.preventDefault();
            ev.stopPropagation();
            const el = ev.target;
            if (!el) return;
            const sel = computeSelector(el);
            window.__kestrelPickerActive = false;
            document.removeEventListener('click', window.__kestrelPickerHandler, true);
            if (sel) {
              el.style.display = 'none';
              if (window.KestrelExtBridge && window.KestrelExtBridge.onElementPicked) {
                window.KestrelExtBridge.onElementPicked(location.hostname, sel);
              }
            }
          };
          document.addEventListener('click', window.__kestrelPickerHandler, true);
        })();
    """.trimIndent()

    fun buildStartNodeInspectorJs(): String = """
        (function() {
          window.__kestrelInspectTap = true;
          function computeSelector(el) {
            if (!el || el.nodeType !== 1) return '';
            if (el.id) return '#' + CSS.escape(el.id);
            const parts = [];
            let cur = el;
            while (cur && cur.nodeType === 1 && cur !== document.body && parts.length < 4) {
              let seg = cur.tagName.toLowerCase();
              const cls = Array.from(cur.classList || []).slice(0, 2);
              if (cls.length) seg += '.' + cls.map(c => CSS.escape(c)).join('.');
              parts.unshift(seg);
              cur = cur.parentElement;
            }
            return parts.join(' > ');
          }
          const handler = function(ev) {
            if (!window.__kestrelInspectTap) return;
            ev.preventDefault();
            ev.stopPropagation();
            window.__kestrelInspectTap = false;
            document.removeEventListener('click', handler, true);
            const el = ev.target;
            window.__kestrelInspectedEl = el;
            el.style.outline = '2px solid #0284c7';
            const st = getComputedStyle(el);
            const payload = JSON.stringify({
              selector: computeSelector(el),
              tagName: el.tagName.toLowerCase(),
              idAttr: el.id || '',
              classList: Array.from(el.classList || []).join(' '),
              innerText: (el.innerText || '').trim().slice(0, 200),
              computedColor: st.color || '',
              computedBg: st.backgroundColor || '',
              fontSize: st.fontSize || '',
              display: st.display || ''
            });
            if (window.KestrelExtBridge && window.KestrelExtBridge.onDomNodeInspected) {
              window.KestrelExtBridge.onDomNodeInspected(payload);
            }
          };
          document.addEventListener('click', handler, true);
        })();
    """.trimIndent()

    fun buildWebVitalsJs(): String = """
        (function() {
          try {
            const nav = performance.getEntriesByType ? performance.getEntriesByType('navigation')[0] : null;
            const paints = performance.getEntriesByType ? performance.getEntriesByType('paint') : [];
            const fcp = paints.find(p => p.name === 'first-contentful-paint');
            const res = performance.getEntriesByType ? performance.getEntriesByType('resource') : [];
            let bytes = nav && nav.transferSize ? nav.transferSize : 0;
            res.forEach(r => { if (r.transferSize) bytes += r.transferSize; });
            return JSON.stringify({
              ttfbMs: nav ? Math.max(0, Math.round(nav.responseStart - nav.requestStart)) : 0,
              fcpMs: fcp ? Math.round(fcp.startTime) : 0,
              lcpMs: nav ? Math.round(nav.loadEventEnd || nav.domContentLoadedEventEnd) : 0,
              domInteractiveMs: nav ? Math.round(nav.domInteractive) : 0,
              requestCount: res.length + 1,
              transferKb: Math.round(bytes / 1024)
            });
          } catch (e) { return '{}'; }
        })();
    """.trimIndent()

    fun captureFullPagePng(
        context: Context,
        webView: WebView,
        pageTitle: String
    ): Result<String> = runCatching {
        val width = webView.width.coerceAtLeast(1)
        @Suppress("DEPRECATION")
        val contentHeightPx = (webView.contentHeight * webView.scale).toInt().coerceIn(width / 2, 12000)
        val bitmap = Bitmap.createBitmap(width, contentHeightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val prevScrollX = webView.scrollX
        val prevScrollY = webView.scrollY
        webView.scrollTo(0, 0)
        webView.draw(canvas)
        webView.scrollTo(prevScrollX, prevScrollY)

        val safeTitle = pageTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40).ifBlank { "kestrel_page" }
        val fileName = "${safeTitle}_${System.currentTimeMillis()}.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Kestrel")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore indisponible.")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            bitmap.recycle()
            "Images/Kestrel/$fileName"
        } else {
            val outDir = File(context.filesDir, "kestrel_downloads").apply { mkdirs() }
            val outFile = File(outDir, fileName)
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            bitmap.recycle()
            outFile.absolutePath
        }
    }

    fun captureViewportBitmap(webView: WebView): Bitmap? {
        if (webView.width <= 0 || webView.height <= 0) return null
        return runCatching {
            val bmp = Bitmap.createBitmap(webView.width, webView.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            webView.draw(canvas)
            bmp
        }.getOrNull()
    }

    fun computeAppCacheBytes(context: Context): Long {
        fun dirSize(dir: File?): Long {
            if (dir == null || !dir.exists()) return 0L
            return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        return dirSize(context.cacheDir)
    }

    fun trimOldCaches(context: Context, keepFaviconsAndThumbs: Boolean = true): Long {
        var freed = 0L
        context.cacheDir.listFiles()?.forEach { child ->
            if (keepFaviconsAndThumbs && (child.name == "favicons" || child.name == "tab_thumbs")) {
                // Only remove thumbnails older than 3 days
                val cutoff = System.currentTimeMillis() - 3L * 24 * 3600 * 1000
                child.listFiles()?.forEach { f ->
                    if (f.lastModified() < cutoff) {
                        freed += f.length()
                        f.delete()
                    }
                }
            } else {
                freed += child.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                child.deleteRecursively()
            }
        }
        return freed
    }
}
