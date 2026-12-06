package com.example.engine

import org.json.JSONObject

/**
 * Provides the built-in MV3 "Capture Vidéo & Iframe" unpacked extension source
 * (DOM + cross-origin iframe + <track> subtitles + HLS/DASH + Audio extraction panel)
 * and the chrome.* / browser.* WebExtension JS polyfill.
 */
object BuiltinMediaExtensionSource {

    const val VERSION = "1.3.0"

    val contentJs: String = """
        (function() {
          'use strict';

          function looksLikeMediaUrl(u) {
            if (!u || typeof u !== 'string') return false;
            var low = u.toLowerCase();
            if (low.indexOf('http') !== 0) return false;
            return /(\.mp4|\.webm|\.m4v|\.mov|\.mkv|\.flv|\.m3u8|\.mpd|\.mp3|\.m4a|\.aac|\.ogg|\.opus|\.wav|\.flac|\.vtt|\.srt)(\?|#|${'$'})/i.test(low) ||
              low.indexOf('/videoplayback') >= 0 ||
              low.indexOf('mime=video') >= 0 ||
              low.indexOf('mime=audio') >= 0 ||
              low.indexOf('mime=video%2f') >= 0 ||
              low.indexOf('mime=audio%2f') >= 0 ||
              low.indexOf('format=mpd') >= 0 ||
              (low.indexOf('/hls/') >= 0 && (low.indexOf('master') >= 0 || low.indexOf('playlist') >= 0));
          }

          function reportCapturedUrl(u, srcTag) {
            try {
              if (!looksLikeMediaUrl(u)) return;
              window.__kestrelCapturedUrls = window.__kestrelCapturedUrls || {};
              if (!window.__kestrelCapturedUrls[u]) {
                window.__kestrelCapturedUrls[u] = { url: u, source: srcTag || 'js-hook', at: Date.now() };
              }
              if (window.KestrelPanelBridge && window.KestrelPanelBridge.reportJsCapturedMedia) {
                window.KestrelPanelBridge.reportJsCapturedMedia(u, location.href || '', srcTag || 'js-hook');
              }
            } catch (e) {}
          }

          // Early document_start hook for ALL sites (fetch, XHR, Media.src)
          if (!window.__kestrelMediaHooksInstalled) {
            window.__kestrelMediaHooksInstalled = true;
            try {
              if (window.fetch) {
                var origFetch = window.fetch;
                window.fetch = function(input) {
                  try {
                    var reqUrl = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                    if (reqUrl) {
                      var abs = new URL(reqUrl, location.href).href;
                      reportCapturedUrl(abs, 'js-fetch');
                    }
                  } catch (e) {}
                  return origFetch.apply(this, arguments);
                };
              }
            } catch (e) {}

            try {
              if (window.XMLHttpRequest) {
                var origOpen = XMLHttpRequest.prototype.open;
                XMLHttpRequest.prototype.open = function(method, url) {
                  try {
                    if (url) {
                      var abs = new URL(String(url), location.href).href;
                      reportCapturedUrl(abs, 'js-xhr');
                    }
                  } catch (e) {}
                  return origOpen.apply(this, arguments);
                };
              }
            } catch (e) {}
          }

          function guessQuality(el, urlStr) {
            const label = el && el.getAttribute ? (el.getAttribute('label') || el.getAttribute('data-quality') || el.getAttribute('size') || '') : '';
            if (label) return label;
            if (el && el.videoHeight) return el.videoHeight + 'p';
            const m = String(urlStr).match(/(2160p|1440p|1080p|720p|480p|360p|240p|hd|sd)/i);
            return m ? m[1].toUpperCase() : '';
          }

          function scanDocumentTree(doc, depth, items, seen) {
            if (!doc || depth > 4) return;
            doc.querySelectorAll('video, audio').forEach(function(mediaEl) {
              const isAudio = mediaEl.tagName.toLowerCase() === 'audio';
              const directSrc = mediaEl.currentSrc || mediaEl.src || '';
              if (directSrc && directSrc.indexOf('http') === 0 && !seen[directSrc]) {
                seen[directSrc] = true;
                reportCapturedUrl(directSrc, depth > 0 ? 'iframe-dom' : 'page-dom');
                const isHls = /\.m3u8(\?|#|${'$'})/i.test(directSrc);
                const isDash = /\.mpd(\?|#|${'$'})/i.test(directSrc);
                items.push({
                  kind: isHls ? 'HLS' : (isDash ? 'DASH' : (isAudio ? 'AUDIO' : 'VIDEO')),
                  url: directSrc,
                  label: mediaEl.getAttribute('title') || document.title || (isAudio ? 'Flux Audio HTML5' : 'Vidéo HTML5'),
                  quality: guessQuality(mediaEl, directSrc),
                  source: depth > 0 ? 'iframe-dom' : 'page-dom'
                });
              } else if (directSrc && directSrc.indexOf('blob:') === 0 && !seen[directSrc]) {
                seen[directSrc] = true;
                items.push({
                  kind: 'STREAM_BLOB',
                  url: directSrc,
                  label: mediaEl.getAttribute('title') || document.title || (isAudio ? 'Audio MSE (blob:)' : 'Vidéo MSE (blob:)'),
                  quality: guessQuality(mediaEl, directSrc),
                  source: depth > 0 ? 'iframe-blob' : 'page-blob'
                });
              }
              mediaEl.querySelectorAll('source[src]').forEach(function(srcEl) {
                const sUrl = srcEl.src || srcEl.getAttribute('src') || '';
                try {
                  const abs = new URL(sUrl, doc.baseURI || location.href).href;
                  if (abs.indexOf('http') === 0 && !seen[abs]) {
                    seen[abs] = true;
                    reportCapturedUrl(abs, depth > 0 ? 'iframe-source' : 'page-source');
                    const isHls = /\.m3u8(\?|#|${'$'})/i.test(abs);
                    const isDash = /\.mpd(\?|#|${'$'})/i.test(abs);
                    items.push({
                      kind: isHls ? 'HLS' : (isDash ? 'DASH' : (isAudio ? 'AUDIO' : 'VIDEO')),
                      url: abs,
                      label: srcEl.getAttribute('type') || (isAudio ? 'Source Audio' : 'Source Vidéo'),
                      quality: guessQuality(srcEl, abs),
                      source: depth > 0 ? 'iframe-source' : 'page-source'
                    });
                  }
                } catch (e) {}
              });
              mediaEl.querySelectorAll('track[src]').forEach(function(trackEl) {
                const tUrl = trackEl.src || trackEl.getAttribute('src') || '';
                try {
                  const abs = new URL(tUrl, doc.baseURI || location.href).href;
                  if (abs.indexOf('http') === 0 && !seen['sub:' + abs]) {
                    seen['sub:' + abs] = true;
                    const lang = trackEl.getAttribute('srclang') || '';
                    const lbl = trackEl.getAttribute('label') || ('Sous-titres ' + lang).trim();
                    items.push({
                      kind: 'SUBTITLE',
                      url: abs,
                      label: lbl || 'Piste sous-titres',
                      quality: lang.toUpperCase(),
                      source: 'track'
                    });
                  }
                } catch (e) {}
              });
            });

            doc.querySelectorAll('a[href]').forEach(function(a) {
              const href = a.href || '';
              if (looksLikeMediaUrl(href) && !seen[href]) {
                seen[href] = true;
                const low = href.toLowerCase();
                const isAud = /(\.mp3|\.m4a|\.aac|\.ogg|\.wav)(\?|#|${'$'})/i.test(low);
                const isSub = /(\.vtt|\.srt)(\?|#|${'$'})/i.test(low);
                const isHls = /\.m3u8(\?|#|${'$'})/i.test(low);
                const isDash = /\.mpd(\?|#|${'$'})/i.test(low);
                items.push({
                  kind: isSub ? 'SUBTITLE' : (isHls ? 'HLS' : (isDash ? 'DASH' : (isAud ? 'AUDIO' : 'VIDEO'))),
                  url: href,
                  label: (a.innerText || '').trim().slice(0, 48) || 'Lien média direct',
                  quality: guessQuality(null, href),
                  source: 'link'
                });
              }
            });

            doc.querySelectorAll('iframe').forEach(function(frame) {
              const fSrc = frame.src || frame.getAttribute('data-src') || '';
              try {
                if (frame.contentDocument) {
                  scanDocumentTree(frame.contentDocument, depth + 1, items, seen);
                }
              } catch (e) {}
              if (fSrc && fSrc.indexOf('http') === 0 && !seen['iframe:' + fSrc]) {
                seen['iframe:' + fSrc] = true;
                const isDirectFile = /(\.mp4|\.webm|\.m3u8|\.mpd|\.mp3|\.m4a|\.ogg)(\?|#|${'$'})/i.test(fSrc);
                items.push({
                  kind: isDirectFile ? 'VIDEO' : 'IFRAME',
                  url: fSrc,
                  label: frame.getAttribute('title') || (isDirectFile ? 'Vidéo Iframe directe' : 'Lecteur <iframe> détecté'),
                  quality: guessQuality(frame, fSrc),
                  source: 'iframe'
                });
              }
            });
          }

          function collectAllMedia() {
            const items = [];
            const seen = {};
            scanDocumentTree(document, 0, items, seen);
            try {
              const hooked = window.__kestrelCapturedUrls || {};
              Object.keys(hooked).forEach(function(u) {
                if (!seen[u] && looksLikeMediaUrl(u)) {
                  seen[u] = true;
                  const low = u.toLowerCase();
                  const isHls = /\.m3u8(\?|#|${'$'})/i.test(low);
                  const isDash = /\.mpd(\?|#|${'$'})/i.test(low);
                  const isSub = /(\.vtt|\.srt)(\?|#|${'$'})/i.test(low);
                  const isAud = /(\.mp3|\.m4a|\.aac|\.ogg|\.opus|\.wav)(\?|#|${'$'})/i.test(low) || low.indexOf('mime=audio') >= 0;
                  items.push({
                    kind: isSub ? 'SUBTITLE' : (isHls ? 'HLS' : (isDash ? 'DASH' : (isAud ? 'AUDIO' : 'VIDEO'))),
                    url: u,
                    label: 'Flux capté en direct',
                    quality: guessQuality(null, u),
                    source: 'js-hook'
                  });
                }
              });
            } catch (e) {}
            try {
              if (window.performance && performance.getEntriesByType) {
                performance.getEntriesByType('resource').forEach(function(res) {
                  const u = res.name || '';
                  if (looksLikeMediaUrl(u) && !seen[u]) {
                    seen[u] = true;
                    reportCapturedUrl(u, 'network-perf');
                    const low = u.toLowerCase();
                    const isAud = /(\.mp3|\.m4a|\.aac|\.ogg|\.wav)(\?|#|${'$'})/i.test(low) || low.indexOf('mime=audio') >= 0;
                    const isSub = /(\.vtt|\.srt)(\?|#|${'$'})/i.test(low);
                    const isHls = /\.m3u8(\?|#|${'$'})/i.test(low);
                    const isDash = /\.mpd(\?|#|${'$'})/i.test(low);
                    items.push({
                      kind: isSub ? 'SUBTITLE' : (isHls ? 'HLS' : (isDash ? 'DASH' : (isAud ? 'AUDIO' : 'VIDEO'))),
                      url: u,
                      label: 'Flux réseau capté',
                      quality: guessQuality(null, u),
                      source: 'network-perf'
                    });
                  }
                });
              }
            } catch (e) {}
            return items.slice(0, 80);
          }

          function findMediaElementForUrl(doc, targetUrl, depth) {
            if (!doc || depth > 4) return null;
            const list = Array.from(doc.querySelectorAll('video, audio'));
            for (let i = 0; i < list.length; i++) {
              const el = list[i];
              const s = el.currentSrc || el.src || '';
              if (targetUrl && s === targetUrl) return el;
            }
            const playing = list.find(function(el) { return !el.paused && (el.currentSrc || el.src); });
            if (playing) return playing;
            if (list.length > 0) return list[0];
            const frames = doc.querySelectorAll('iframe');
            for (let j = 0; j < frames.length; j++) {
              try {
                if (frames[j].contentDocument) {
                  const found = findMediaElementForUrl(frames[j].contentDocument, targetUrl, depth + 1);
                  if (found) return found;
                }
              } catch (e) {}
            }
            return null;
          }

          function handleLiveStreamCapture(targetUrl) {
            try {
              if (window.__kestrelBlobRecorder && window.__kestrelBlobRecorder.state === 'recording') {
                window.__kestrelBlobRecorder.stop();
                return;
              }
              const mediaEl = findMediaElementForUrl(document, targetUrl, 0);
              if (!mediaEl) {
                chrome.storage.local.set({ lastCaptureStatus: 'Aucun lecteur vidéo/audio trouvé dans cette page.' });
                return;
              }
              const captureFn = mediaEl.captureStream || mediaEl.mozCaptureStream || mediaEl.webkitCaptureStream;
              if (!captureFn) {
                chrome.storage.local.set({ lastCaptureStatus: 'captureStream() non supporté : utilisez Scanner flux réseau ci-dessus.' });
                return;
              }
              if (mediaEl.paused) {
                try { mediaEl.play(); } catch (e) {}
              }
              const stream = captureFn.call(mediaEl);
              const chunks = [];
              let totalBytes = 0;
              const mime = MediaRecorder.isTypeSupported('video/webm;codecs=vp8,opus')
                ? 'video/webm;codecs=vp8,opus'
                : (MediaRecorder.isTypeSupported('video/webm') ? 'video/webm' : '');
              const recorder = mime ? new MediaRecorder(stream, { mimeType: mime }) : new MediaRecorder(stream);
              window.__kestrelBlobRecorder = recorder;

              recorder.ondataavailable = function(ev) {
                if (ev.data && ev.data.size > 0) {
                  chunks.push(ev.data);
                  totalBytes += ev.data.size;
                  if (totalBytes > 12 * 1024 * 1024 && recorder.state === 'recording') {
                    recorder.stop();
                  }
                }
              };
              recorder.onstop = function() {
                window.__kestrelBlobRecorder = null;
                chrome.storage.local.set({ recordingActive: false, lastCaptureStatus: 'Préparation du fichier .webm…' });
                const blob = new Blob(chunks, { type: mime || 'video/webm' });
                const reader = new FileReader();
                reader.onloadend = function() {
                  const dataUrl = reader.result;
                  if (dataUrl && window.KestrelPanelBridge && window.KestrelPanelBridge.downloadMediaWithMode) {
                    const safeTitle = (document.title || 'capture_flux').replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 40) || 'capture';
                    window.KestrelPanelBridge.downloadMediaWithMode(dataUrl, safeTitle + '_' + Date.now() + '.webm', 'DIRECT');
                    chrome.storage.local.set({ lastCaptureStatus: 'Capture .webm enregistrée dans Téléchargements.' });
                  }
                };
                reader.readAsDataURL(blob);
              };
              recorder.start(800);
              chrome.storage.local.set({
                recordingActive: true,
                lastCaptureStatus: 'Enregistrement du flux en direct… Appuyez à nouveau sur Arrêter & Sauver pour terminer.'
              });
            } catch (err) {
              window.__kestrelBlobRecorder = null;
              chrome.storage.local.set({
                recordingActive: false,
                lastCaptureStatus: 'Flux protégé (cross-origin) pour captureStream : utilisez « Scanner flux réseau » ou « Écouter écran éteint ».'
              });
            }
          }

          function publishSnapshot() {
            const items = collectAllMedia();
            chrome.storage.local.set({
              lastScanUrl: location.href,
              lastScanTitle: document.title || location.hostname,
              lastScanAt: Date.now(),
              lastMediaItems: items
            });
          }

          if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', publishSnapshot, { once: true });
          } else {
            publishSnapshot();
          }

          if (!window.__kestrelMediaScannerListenerAdded) {
            window.__kestrelMediaScannerListenerAdded = true;
            chrome.runtime.onMessage.addListener(function(msg) {
              if (!msg) return;
              if (msg.type === 'KESTREL_SCAN_MEDIA') {
                publishSnapshot();
              } else if (msg.type === 'KESTREL_CAPTURE_BLOB_STREAM') {
                handleLiveStreamCapture(msg.targetUrl || '');
              }
            });
          }
        })();
    """.trimIndent()

    val panelCss: String = """
        * { box-sizing: border-box; }
        body {
          margin: 0;
          padding: 12px;
          font-family: system-ui, -apple-system, sans-serif;
          background: #edf3fb;
          color: #0f1e36;
        }
        @media (prefers-color-scheme: dark) {
          body { background: #182234; color: #edf3fc; }
          .card { background: #1f2b40 !important; border-color: #2f405e !important; }
          .muted { color: #a8b9d4 !important; }
          .chip { background: #26344d !important; color: #38bdf8 !important; }
          select { background: #182234 !important; color: #edf3fc !important; border-color: #3a4f75 !important; }
        }
        .header {
          display: flex;
          align-items: center;
          justify-content: space-between;
          gap: 8px;
          margin-bottom: 10px;
          flex-wrap: wrap;
        }
        h3 { margin: 0; font-size: 15px; }
        .muted { font-size: 11px; color: #4b5e7a; margin: 2px 0 8px; word-break: break-word; }
        .btn-row { display: flex; gap: 6px; margin-bottom: 8px; flex-wrap: wrap; align-items: center; }
        button {
          border: none;
          border-radius: 999px;
          padding: 7px 11px;
          font-size: 11.5px;
          font-weight: 600;
          cursor: pointer;
          background: #0284c7;
          color: #ffffff;
        }
        button.secondary { background: #d8eefc; color: #0f1e36; }
        button.audio { background: #0f766e; color: #ffffff; }
        button.record { background: #be123c; color: #ffffff; }
        .card {
          background: #f6f9fe;
          border: 1px solid #d9e5f5;
          border-radius: 14px;
          padding: 10px;
          margin-bottom: 8px;
        }
        .top { display: flex; align-items: center; gap: 6px; margin-bottom: 4px; flex-wrap: wrap; }
        .chip {
          font-size: 10px;
          font-weight: 700;
          padding: 2px 7px;
          border-radius: 999px;
          background: #d8eefc;
          color: #0284c7;
        }
        .url { font-size: 11px; font-family: monospace; word-break: break-all; margin: 4px 0 8px; opacity: 0.85; }
        select {
          border-radius: 8px;
          padding: 5px 8px;
          font-size: 11px;
          border: 1px solid #b5cae6;
          background: #ffffff;
          color: #0f1e36;
          margin-bottom: 6px;
          width: 100%;
        }
    """.trimIndent()

    val panelJs: String = """
        (function() {
          const statusEl = document.getElementById('status');
          const listEl = document.getElementById('media-list');
          const filterBtns = document.querySelectorAll('[data-filter]');
          let currentFilter = 'ALL';
          let cachedItems = [];
          let isRecording = false;
          const variantsByIdx = {};

          function esc(s) {
            return String(s || '').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
          }

          function guessFilename(url, kind, extOverride) {
            try {
              const path = new URL(url).pathname.split('/').pop();
              if (path && path.indexOf('.') > 0) {
                if (!extOverride) return path.slice(0, 60);
                return path.replace(/\.[^.]+${'$'}/, '') + extOverride;
              }
            } catch (e) {}
            const ext = extOverride || (kind === 'AUDIO' ? '.m4a' : (kind === 'SUBTITLE' ? '.vtt' : (kind === 'HLS' ? '.ts' : '.mp4')));
            return (kind === 'AUDIO' ? 'audio_' : (kind === 'SUBTITLE' ? 'sub_' : 'video_')) + Date.now() + ext;
          }

          function mergeIntercepted(domItems) {
            const merged = [];
            const seen = {};
            try {
              if (window.KestrelPanelBridge && window.KestrelPanelBridge.getInterceptedMediaJson) {
                const netArr = JSON.parse(window.KestrelPanelBridge.getInterceptedMediaJson() || '[]');
                netArr.forEach(it => {
                  if (it && it.url && !seen[it.url]) {
                    seen[it.url] = true;
                    merged.push(it);
                  }
                });
              }
            } catch (e) {}
            domItems.forEach(it => {
              if (it && it.url && !seen[it.url]) {
                seen[it.url] = true;
                merged.push(it);
              }
            });
            return merged;
          }

          function downloadWithMode(url, filename, mode) {
            if (window.KestrelPanelBridge && window.KestrelPanelBridge.downloadMediaWithMode) {
              window.KestrelPanelBridge.downloadMediaWithMode(url, filename, mode);
            } else {
              chrome.downloads.download({ url: url, filename: filename });
            }
          }

          function copyToClipboard(text) {
            if (navigator.clipboard && navigator.clipboard.writeText) {
              navigator.clipboard.writeText(text).then(function() {
                statusEl.textContent = 'URL copiée dans le presse-papiers.';
              }).catch(function() {
                statusEl.textContent = text;
              });
            } else {
              const ta = document.createElement('textarea');
              ta.value = text;
              document.body.appendChild(ta);
              ta.select();
              try { document.execCommand('copy'); statusEl.textContent = 'URL copiée dans le presse-papiers.'; }
              catch (e) { statusEl.textContent = text; }
              ta.remove();
            }
          }

          function activateBgAudio() {
            if (window.KestrelPanelBridge && window.KestrelPanelBridge.enableBackgroundMediaPlayback) {
              window.KestrelPanelBridge.enableBackgroundMediaPlayback();
              statusEl.textContent = 'Lecture écran éteint / arrière-plan activée !';
            }
          }

          function render() {
            const filtered = cachedItems.filter(it => {
              if (currentFilter === 'ALL') return true;
              if (currentFilter === 'STREAM') return it.kind === 'HLS' || it.kind === 'DASH';
              return it.kind === currentFilter;
            });
            if (filtered.length === 0) {
              listEl.innerHTML =
                '<div class="card"><div class="muted">Aucun média détecté pour ce filtre. Lancez la lecture vidéo sur n\'importe quel site puis touchez « Analyser ».</div>' +
                '<div class="btn-row"><button id="empty-scan">Scanner flux réseau</button><button class="audio" id="empty-bg">Écouter écran éteint</button></div></div>';
              const es = document.getElementById('empty-scan');
              if (es) es.addEventListener('click', triggerScan);
              const eb = document.getElementById('empty-bg');
              if (eb) eb.addEventListener('click', activateBgAudio);
              return;
            }
            listEl.innerHTML = filtered.map((item, idx) => {
              const badge = item.quality ? (item.kind + ' • ' + item.quality) : item.kind;
              const vars = variantsByIdx[item.url] || [];
              const variantSelect = vars.length > 0
                ? '<select data-var-sel="' + idx + '">' + vars.map((v, vi) => '<option value="' + vi + '">' + esc(v.label) + '</option>').join('') + '</select>'
                : '';

              let actions = '';
              if (item.kind === 'STREAM_BLOB') {
                actions =
                  '<button data-rescan="' + idx + '">Scanner flux réseau</button> ' +
                  '<button class="record" data-capture="' + idx + '">' + (isRecording ? 'Arrêter &amp; Sauver (.webm)' : 'Capturer en direct (.webm)') + '</button> ' +
                  '<button class="audio" data-bg="' + idx + '">Écouter écran éteint</button> ' +
                  '<button class="secondary" data-copy="' + idx + '">Copier</button>';
              } else if (item.kind === 'IFRAME') {
                actions =
                  '<button data-open="' + idx + '">Ouvrir &lt;iframe&gt;</button> ' +
                  '<button class="secondary" data-rescan="' + idx + '">Scanner flux réseau</button> ' +
                  '<button class="audio" data-bg="' + idx + '">Écouter écran éteint</button> ' +
                  '<button class="secondary" data-copy="' + idx + '">Copier</button>';
              } else if (item.kind === 'SUBTITLE') {
                actions =
                  '<button data-dl="' + idx + '">Télécharger Sous-titres</button> ' +
                  '<button class="secondary" data-copy="' + idx + '">Copier</button>';
              } else if (item.kind === 'HLS' || item.kind === 'DASH') {
                const isDash = item.kind === 'DASH';
                actions =
                  '<button data-res="' + idx + '" class="secondary">Qualités</button> ' +
                  '<button data-dl-stream="' + idx + '">' + (isDash ? 'Télécharger DASH (.mp4)' : 'Télécharger HLS (.ts)') + '</button> ' +
                  '<button class="audio" data-dl-audio="' + idx + '">Audio (.m4a)</button> ' +
                  '<button class="secondary" data-copy="' + idx + '">Copier</button>';
              } else {
                actions =
                  '<button data-dl="' + idx + '">Télécharger (' + (item.kind === 'AUDIO' ? 'Audio' : 'Vidéo') + ')</button> ' +
                  (item.kind === 'VIDEO' ? '<button class="audio" data-dl-audio="' + idx + '">Audio (.m4a)</button> ' : '') +
                  '<button class="audio" data-bg="' + idx + '">Écouter écran éteint</button> ' +
                  '<button class="secondary" data-open="' + idx + '">Ouvrir</button> ' +
                  '<button class="secondary" data-copy="' + idx + '">Copier</button>';
              }

              return '<div class="card">' +
                '<div class="top"><span class="chip">' + esc(badge) + '</span><strong>' + esc(item.label) + '</strong></div>' +
                '<div class="url">' + esc(item.url) + '</div>' +
                variantSelect +
                '<div class="btn-row">' + actions + '</div>' +
              '</div>';
            }).join('');

            function pickChosenVariant(idx, item) {
              const sel = listEl.querySelector('[data-var-sel="' + idx + '"]');
              const vars = variantsByIdx[item.url];
              if (sel && vars && vars[Number(sel.value)]) {
                return vars[Number(sel.value)];
              }
              return null;
            }

            listEl.querySelectorAll('[data-res]').forEach(btn => {
              btn.addEventListener('click', function() {
                const idx = Number(btn.getAttribute('data-res'));
                const item = filtered[idx];
                if (!item || !window.KestrelPanelBridge || !window.KestrelPanelBridge.inspectM3u8VariantsJson) return;
                statusEl.textContent = 'Recherche des résolutions disponibles…';
                try {
                  const arr = JSON.parse(window.KestrelPanelBridge.inspectM3u8VariantsJson(item.url) || '[]');
                  variantsByIdx[item.url] = arr;
                  statusEl.textContent = arr.length + ' qualité(s) trouvée(s).';
                  render();
                } catch (e) {
                  statusEl.textContent = 'Qualité unique détectée.';
                }
              });
            });

            listEl.querySelectorAll('[data-dl]').forEach(btn => {
              btn.addEventListener('click', function() {
                const idx = Number(btn.getAttribute('data-dl'));
                const item = filtered[idx];
                if (!item) return;
                const chosen = pickChosenVariant(idx, item);
                const chosenUrl = chosen ? chosen.url : item.url;
                downloadWithMode(chosenUrl, guessFilename(chosenUrl, item.kind, null), 'DIRECT');
                statusEl.textContent = 'Téléchargement lancé dans Kestrel.';
              });
            });

            listEl.querySelectorAll('[data-dl-stream]').forEach(btn => {
              btn.addEventListener('click', function() {
                const idx = Number(btn.getAttribute('data-dl-stream'));
                const item = filtered[idx];
                if (!item) return;
                const chosen = pickChosenVariant(idx, item);
                const chosenUrl = chosen ? chosen.url : item.url;
                const mode = (chosen && chosen.kind === 'VIDEO_MP4')
                  ? 'DIRECT'
                  : (chosen && chosen.kind === 'DASH_STREAM' ? 'DASH_STREAM' : (item.kind === 'DASH' ? 'DASH_STREAM' : 'HLS_STREAM'));
                const ext = mode === 'HLS_STREAM' ? '.ts' : '.mp4';
                downloadWithMode(chosenUrl, guessFilename(chosenUrl, item.kind, ext), mode);
                statusEl.textContent = 'Téléchargement du flux lancé dans Kestrel.';
              });
            });

            listEl.querySelectorAll('[data-dl-audio]').forEach(btn => {
              btn.addEventListener('click', function() {
                const idx = Number(btn.getAttribute('data-dl-audio'));
                const item = filtered[idx];
                if (!item) return;
                const chosen = pickChosenVariant(idx, item);
                const chosenUrl = chosen ? chosen.url : item.url;
                downloadWithMode(chosenUrl, guessFilename(chosenUrl, 'AUDIO', '.m4a'), 'AUDIO_EXTRACT');
                statusEl.textContent = 'Extraction audio (.m4a) en cours dans Kestrel.';
              });
            });

            listEl.querySelectorAll('[data-capture]').forEach(btn => {
              btn.addEventListener('click', function() {
                const item = filtered[Number(btn.getAttribute('data-capture'))];
                if (!item) return;
                chrome.tabs.sendMessage(1, { type: 'KESTREL_CAPTURE_BLOB_STREAM', targetUrl: item.url });
                isRecording = !isRecording;
                statusEl.textContent = isRecording
                  ? 'Capture vidéo/audio en direct activée… Appuyez à nouveau pour sauvegarder.'
                  : 'Sauvegarde de la capture dans Téléchargements…';
                setTimeout(loadFromStorage, 500);
              });
            });

            listEl.querySelectorAll('[data-rescan]').forEach(btn => {
              btn.addEventListener('click', triggerScan);
            });

            listEl.querySelectorAll('[data-bg]').forEach(btn => {
              btn.addEventListener('click', activateBgAudio);
            });

            listEl.querySelectorAll('[data-copy]').forEach(btn => {
              btn.addEventListener('click', function() {
                const item = filtered[Number(btn.getAttribute('data-copy'))];
                if (item) copyToClipboard(item.url);
              });
            });

            listEl.querySelectorAll('[data-open]').forEach(btn => {
              btn.addEventListener('click', function() {
                const item = filtered[Number(btn.getAttribute('data-open'))];
                if (item) chrome.tabs.create({ url: item.url });
              });
            });
          }

          function loadFromStorage() {
            chrome.storage.local.get(['lastScanTitle', 'lastScanUrl', 'lastMediaItems', 'recordingActive', 'lastCaptureStatus'], function(res) {
              const domItems = Array.isArray(res.lastMediaItems) ? res.lastMediaItems : [];
              cachedItems = mergeIntercepted(domItems);
              isRecording = Boolean(res.recordingActive);
              const title = res.lastScanTitle || 'Onglet actif';
              statusEl.textContent = res.lastCaptureStatus
                ? (res.lastCaptureStatus + ' (' + cachedItems.length + ' flux)')
                : (title + ' • ' + cachedItems.length + ' flux/élément(s)');
              render();
            });
          }

          function triggerScan() {
            statusEl.textContent = 'Analyse complète (DOM, réseau & iframes)…';
            chrome.scripting.executeScript({ target: { tabId: 1 }, files: ['content.js'] });
            chrome.tabs.sendMessage(1, { type: 'KESTREL_SCAN_MEDIA' });
            setTimeout(loadFromStorage, 350);
          }

          document.getElementById('scan-btn').addEventListener('click', triggerScan);
          const bgHeaderBtn = document.getElementById('bg-audio-btn');
          if (bgHeaderBtn) bgHeaderBtn.addEventListener('click', activateBgAudio);
          filterBtns.forEach(btn => {
            btn.addEventListener('click', function() {
              currentFilter = btn.getAttribute('data-filter');
              render();
            });
          });

          loadFromStorage();
          triggerScan();
        })();
    """.trimIndent()

    val panelHtml: String = """
        <!DOCTYPE html>
        <html lang="fr">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1" />
          <link rel="stylesheet" href="panel.css" />
        </head>
        <body>
          <div class="header">
            <div>
              <h3>Capture Vidéo &amp; Iframe Pro</h3>
              <div id="status" class="muted">Prêt • Tous sites autorisés sans restriction</div>
            </div>
            <div class="btn-row">
              <button class="audio" id="bg-audio-btn">Écouter écran éteint</button>
              <button id="scan-btn">Analyser</button>
            </div>
          </div>
          <div class="btn-row">
            <button class="secondary" data-filter="ALL">Tout</button>
            <button class="secondary" data-filter="VIDEO">Vidéo</button>
            <button class="secondary" data-filter="STREAM">HLS / DASH</button>
            <button class="secondary" data-filter="AUDIO">Audio</button>
            <button class="secondary" data-filter="STREAM_BLOB">Flux blob:</button>
            <button class="secondary" data-filter="SUBTITLE">Sous-titres</button>
            <button class="secondary" data-filter="IFRAME">&lt;iframe&gt;</button>
          </div>
          <div id="media-list"></div>
          <script src="panel.js"></script>
        </body>
        </html>
    """.trimIndent()

    fun buildWebExtPolyfillJs(
        extId: String,
        manifestJson: String,
        initialStorageJson: String,
        isPanelContext: Boolean,
        contextRole: String = if (isPanelContext) "panel" else "tab",
        tabNumericId: Int = 1
    ): String {
        val safeManifest = runCatching { JSONObject(manifestJson).toString() }.getOrDefault("{}")
        val safeStorage = runCatching { JSONObject(initialStorageJson).toString() }.getOrDefault("{}")
        return """
            const __extId = ${JSONObject.quote(extId)};
            const __manifest = $safeManifest;
            const __store = $safeStorage;
            const __isPanel = $isPanelContext;
            const __ctxRole = ${JSONObject.quote(contextRole)};
            const __tabNumId = $tabNumericId;
            const __ctxKey = __ctxRole === 'tab' ? ('tabnum:' + __tabNumId) : (__ctxRole + ':' + __extId);

            window.__kestrelRuntimeListenersByExt = window.__kestrelRuntimeListenersByExt || {};
            window.__kestrelRuntimeListenersByExt[__extId] = window.__kestrelRuntimeListenersByExt[__extId] || [];
            window.__kestrelContextMenuListenersByExt = window.__kestrelContextMenuListenersByExt || {};
            window.__kestrelContextMenuListenersByExt[__extId] = window.__kestrelContextMenuListenersByExt[__extId] || [];
            window.__kestrelStorageListenersByExt = window.__kestrelStorageListenersByExt || {};
            window.__kestrelStorageListenersByExt[__extId] = window.__kestrelStorageListenersByExt[__extId] || [];
            window.__kestrelAlarmListenersByExt = window.__kestrelAlarmListenersByExt || {};
            window.__kestrelAlarmListenersByExt[__extId] = window.__kestrelAlarmListenersByExt[__extId] || [];
            window.__kestrelWebRequestListenersByExt = window.__kestrelWebRequestListenersByExt || {};
            window.__kestrelWebRequestListenersByExt[__extId] = window.__kestrelWebRequestListenersByExt[__extId] || [];
            window.__kestrelPendingCallbacksByExt = window.__kestrelPendingCallbacksByExt || {};
            window.__kestrelPendingCallbacksByExt[__extId] = window.__kestrelPendingCallbacksByExt[__extId] || {};
            window.__kestrelApiByExt = window.__kestrelApiByExt || {};

            if (!window.__kestrelGlobalsInstalled) {
              window.__kestrelGlobalsInstalled = true;

              window.__kestrelMatchesFilterUrl = function(url, patterns) {
                if (!patterns || !patterns.length) return true;
                for (var i = 0; i < patterns.length; i++) {
                  var p = String(patterns[i] || '').trim();
                  if (!p || p === '<all_urls>' || p === '*://*/*') return true;
                  try {
                    var esc = p.replace(/[.+?^{}()|[\]\\]/g, '\\${'$'}&').replace(/\*/g, '.*');
                    if (new RegExp('^' + esc + '${'$'}', 'i').test(url)) return true;
                  } catch(e) {}
                }
                return false;
              };

              window.__kestrelResolveRequest = function(targetExtId, reqId, respJson, errMsg) {
                try {
                  var map = window.__kestrelPendingCallbacksByExt && window.__kestrelPendingCallbacksByExt[targetExtId];
                  var entry = map && map[reqId];
                  if (!entry) return;
                  if (entry.timer) { try { clearTimeout(entry.timer); } catch(_t) {} }
                  delete map[reqId];
                  var apiObj = window.__kestrelApiByExt && window.__kestrelApiByExt[targetExtId];
                  var parsed = null;
                  if (!errMsg && respJson !== undefined && respJson !== null && respJson !== '') {
                    try { parsed = JSON.parse(respJson); } catch(e) { parsed = respJson; }
                  }
                  if (errMsg) {
                    if (apiObj && apiObj.runtime) {
                      apiObj.runtime.lastError = { message: String(errMsg) };
                    }
                    if (typeof entry.cb === 'function') {
                      try { entry.cb(undefined); } catch(e) {}
                    }
                    if (apiObj && apiObj.runtime) {
                      apiObj.runtime.lastError = null;
                    }
                    if (entry.rejectOnError && !entry.cb) {
                      entry.reject(new Error(String(errMsg)));
                    } else {
                      entry.resolve(null);
                    }
                  } else {
                    if (apiObj && apiObj.runtime) {
                      apiObj.runtime.lastError = null;
                    }
                    if (typeof entry.cb === 'function') {
                      try { entry.cb(parsed); } catch(e) {}
                    }
                    entry.resolve(parsed);
                  }
                } catch(e) {}
              };

              window.__kestrelDispatchMessage = function(targetExtId, senderJsonStr, reqId, senderCtxKey, rawJson) {
                try {
                  if (arguments.length === 2) {
                    rawJson = senderJsonStr;
                    senderJsonStr = '{}';
                    reqId = '';
                    senderCtxKey = '';
                  }
                  var payload = typeof rawJson === 'string' ? JSON.parse(rawJson) : rawJson;
                  var sender = {};
                  try { sender = typeof senderJsonStr === 'string' ? JSON.parse(senderJsonStr) : (senderJsonStr || {}); } catch(e) {}
                  if (!sender.id) sender.id = targetExtId;
                  var listeners = (window.__kestrelRuntimeListenersByExt && window.__kestrelRuntimeListenersByExt[targetExtId]) || [];
                  if (listeners.length === 0) {
                    if (reqId && window.KestrelExtBridge && window.KestrelExtBridge.sendMessageResponse) {
                      window.KestrelExtBridge.sendMessageResponse(targetExtId, senderCtxKey || '', reqId, 'null', 'Could not establish connection. Receiving end does not exist.');
                    }
                    return;
                  }
                  var replied = false;
                  var keptAsync = false;
                  var sendResponse = function(resp) {
                    if (replied) return;
                    replied = true;
                    if (reqId && window.KestrelExtBridge && window.KestrelExtBridge.sendMessageResponse) {
                      var out = resp === undefined ? 'null' : JSON.stringify(resp);
                      window.KestrelExtBridge.sendMessageResponse(targetExtId, senderCtxKey || '', reqId, out, '');
                    }
                  };
                  listeners.slice().forEach(function(fn) {
                    try {
                      var ret = fn(payload, sender, sendResponse);
                      if (ret === true) keptAsync = true;
                    } catch(e) {}
                  });
                  if (!replied && !keptAsync && reqId && window.KestrelExtBridge && window.KestrelExtBridge.sendMessageResponse) {
                    replied = true;
                    window.KestrelExtBridge.sendMessageResponse(targetExtId, senderCtxKey || '', reqId, 'null', '');
                  }
                } catch(e) {}
              };

              window.__kestrelDispatchStorageChanged = function(targetExtId, changesJson, areaName) {
                try {
                  var changes = typeof changesJson === 'string' ? JSON.parse(changesJson) : changesJson;
                  var listeners = (window.__kestrelStorageListenersByExt && window.__kestrelStorageListenersByExt[targetExtId]) || [];
                  listeners.slice().forEach(function(fn) {
                    try { fn(changes, areaName || 'local'); } catch(e) {}
                  });
                } catch(e) {}
              };

              window.__kestrelDispatchAlarm = function(targetExtId, alarmJson) {
                try {
                  var alarm = typeof alarmJson === 'string' ? JSON.parse(alarmJson) : alarmJson;
                  var listeners = (window.__kestrelAlarmListenersByExt && window.__kestrelAlarmListenersByExt[targetExtId]) || [];
                  listeners.slice().forEach(function(fn) {
                    try { fn(alarm); } catch(e) {}
                  });
                } catch(e) {}
              };

              window.__kestrelDispatchWebRequest = function(targetExtId, detailsJson) {
                try {
                  var d = typeof detailsJson === 'string' ? JSON.parse(detailsJson) : detailsJson;
                  if (Array.isArray(d.__rawBodyBytes)) {
                    d.requestBody = { raw: [{ bytes: new Uint8Array(d.__rawBodyBytes).buffer }] };
                    delete d.__rawBodyBytes;
                  } else if (d.__formData) {
                    d.requestBody = { formData: d.__formData };
                    delete d.__formData;
                  }
                  var listeners = (window.__kestrelWebRequestListenersByExt && window.__kestrelWebRequestListenersByExt[targetExtId]) || [];
                  listeners.slice().forEach(function(item) {
                    try {
                      if (window.__kestrelMatchesFilterUrl(d.url || '', item.urls)) {
                        item.fn(d);
                      }
                    } catch(e) {}
                  });
                } catch(e) {}
              };

              window.__kestrelDispatchContextMenuClick = function(targetExtId, menuId, pageUrl, selectionText) {
                try {
                  var list = (window.__kestrelContextMenuListenersByExt && window.__kestrelContextMenuListenersByExt[targetExtId]) || [];
                  var info = { menuItemId: menuId, pageUrl: pageUrl || location.href, selectionText: selectionText || '' };
                  var tab = { id: 1, url: pageUrl || location.href, title: document.title || '' };
                  list.slice().forEach(function(fn) {
                    try { fn(info, tab); } catch(e) {}
                  });
                } catch(e) {}
              };
            }

            const __nextReq = (cb, rejectOnError, timeoutMs) => {
              window.__kestrelReqSeq = (window.__kestrelReqSeq || 0) + 1;
              const reqId = 'kr_' + __extId + '_' + window.__kestrelReqSeq + '_' + Date.now();
              let resFn, rejFn;
              const promise = new Promise((res, rej) => { resFn = res; rejFn = rej; });
              const timer = setTimeout(() => {
                if (window.__kestrelResolveRequest) {
                  window.__kestrelResolveRequest(__extId, reqId, 'null', 'Request timeout');
                }
              }, Number(timeoutMs) || 35000);
              window.__kestrelPendingCallbacksByExt[__extId][reqId] = {
                resolve: resFn,
                reject: rejFn,
                cb: typeof cb === 'function' ? cb : null,
                rejectOnError: !!rejectOnError,
                timer: timer
              };
              return { reqId, promise };
            };

            const __parseStored = (raw) => { try { return JSON.parse(raw); } catch(e) { return raw; } };
            const __localStorageApi = {
              get: function(keys, cb) {
                if (typeof keys === 'function') { cb = keys; keys = null; }
                if (window.KestrelExtBridge && window.KestrelExtBridge.storageGetAllJson) {
                  try {
                    const fresh = JSON.parse(window.KestrelExtBridge.storageGetAllJson(__extId) || '{}');
                    Object.keys(__store).forEach(k => { if (!(k in fresh)) delete __store[k]; });
                    Object.keys(fresh).forEach(k => { __store[k] = fresh[k]; });
                  } catch(e) {}
                }
                const res = {};
                if (keys == null) {
                  Object.keys(__store).forEach(k => res[k] = __parseStored(__store[k]));
                } else if (typeof keys === 'string') {
                  if (keys in __store) res[keys] = __parseStored(__store[keys]);
                } else if (Array.isArray(keys)) {
                  keys.forEach(k => { if (k in __store) res[k] = __parseStored(__store[k]); });
                } else if (typeof keys === 'object') {
                  Object.keys(keys).forEach(k => {
                    res[k] = (k in __store) ? __parseStored(__store[k]) : keys[k];
                  });
                }
                if (typeof cb === 'function') cb(res);
                return Promise.resolve(res);
              },
              set: function(items, cb) {
                if (items && typeof items === 'object') {
                  const batch = {};
                  Object.keys(items).forEach(k => {
                    if (items[k] === undefined) return;
                    const encoded = JSON.stringify(items[k]);
                    __store[k] = encoded;
                    batch[k] = encoded;
                  });
                  if (window.KestrelExtBridge && window.KestrelExtBridge.storageSetBatch) {
                    window.KestrelExtBridge.storageSetBatch(__extId, JSON.stringify(batch));
                  } else if (window.KestrelExtBridge && window.KestrelExtBridge.storageSet) {
                    Object.keys(batch).forEach(k => window.KestrelExtBridge.storageSet(__extId, k, batch[k]));
                  }
                }
                if (typeof cb === 'function') cb();
                return Promise.resolve();
              },
              remove: function(keys, cb) {
                const arr = Array.isArray(keys) ? keys : [keys];
                arr.forEach(k => {
                  delete __store[k];
                  if (window.KestrelExtBridge && window.KestrelExtBridge.storageRemove) {
                    window.KestrelExtBridge.storageRemove(__extId, String(k));
                  }
                });
                if (typeof cb === 'function') cb();
                return Promise.resolve();
              },
              clear: function(cb) {
                Object.keys(__store).forEach(k => delete __store[k]);
                if (window.KestrelExtBridge && window.KestrelExtBridge.storageClear) {
                  window.KestrelExtBridge.storageClear(__extId);
                }
                if (typeof cb === 'function') cb();
                return Promise.resolve();
              }
            };

            const __api = {
              runtime: {
                id: __extId,
                lastError: null,
                getManifest: function() { return __manifest; },
                getURL: function(path) { return 'kestrel-ext://' + __extId + '/' + String(path || '').replace(/^\/+/, ''); },
                getPlatformInfo: function(cb) {
                  const info = { os: 'android', arch: 'arm64', nacl_arch: 'arm' };
                  if (typeof cb === 'function') cb(info);
                  return Promise.resolve(info);
                },
                sendMessage: function(message, cb) {
                  const raw = JSON.stringify(message === undefined ? {} : message);
                  if (window.KestrelExtBridge && window.KestrelExtBridge.sendRuntimeMessage) {
                    const req = __nextReq(cb, false);
                    window.KestrelExtBridge.sendRuntimeMessage(__extId, __ctxRole, __tabNumId, __ctxKey, req.reqId, raw);
                    return req.promise;
                  }
                  if (__isPanel && window.KestrelPanelBridge && window.KestrelPanelBridge.sendMessageToActiveTab) {
                    window.KestrelPanelBridge.sendMessageToActiveTab(__extId, raw);
                  } else {
                    window.__kestrelDispatchMessage(__extId, '{}', '', '', raw);
                  }
                  if (typeof cb === 'function') cb({ ok: true });
                  return Promise.resolve({ ok: true });
                },
                onMessage: {
                  addListener: function(fn) {
                    if (typeof fn === 'function') window.__kestrelRuntimeListenersByExt[__extId].push(fn);
                  },
                  removeListener: function(fn) {
                    window.__kestrelRuntimeListenersByExt[__extId] = window.__kestrelRuntimeListenersByExt[__extId].filter(l => l !== fn);
                  },
                  hasListener: function(fn) {
                    return window.__kestrelRuntimeListenersByExt[__extId].indexOf(fn) >= 0;
                  }
                }
              },
              storage: {
                local: __localStorageApi,
                sync: __localStorageApi,
                onChanged: {
                  addListener: function(fn) {
                    if (typeof fn === 'function') window.__kestrelStorageListenersByExt[__extId].push(fn);
                  },
                  removeListener: function(fn) {
                    window.__kestrelStorageListenersByExt[__extId] = window.__kestrelStorageListenersByExt[__extId].filter(l => l !== fn);
                  }
                }
              },
              alarms: {
                create: function(nameOrInfo, alarmInfo) {
                  let name = '';
                  let info = alarmInfo || {};
                  if (typeof nameOrInfo === 'string') {
                    name = nameOrInfo;
                  } else if (nameOrInfo && typeof nameOrInfo === 'object') {
                    info = nameOrInfo;
                  }
                  const now = Date.now();
                  const whenMs = info.when != null ? Number(info.when) : (now + (Number(info.delayInMinutes || 0) * 60000));
                  const periodMs = info.periodInMinutes != null ? Number(info.periodInMinutes) * 60000 : 0;
                  if (window.KestrelExtBridge && window.KestrelExtBridge.alarmCreate) {
                    window.KestrelExtBridge.alarmCreate(__extId, name, Math.round(whenMs), Math.round(periodMs));
                  }
                },
                clear: function(name, cb) {
                  if (typeof name === 'function') { cb = name; name = ''; }
                  let ok = false;
                  if (window.KestrelExtBridge && window.KestrelExtBridge.alarmClear) {
                    ok = !!window.KestrelExtBridge.alarmClear(__extId, String(name || ''));
                  }
                  if (typeof cb === 'function') cb(ok);
                  return Promise.resolve(ok);
                },
                clearAll: function(cb) {
                  if (window.KestrelExtBridge && window.KestrelExtBridge.alarmClearAll) {
                    window.KestrelExtBridge.alarmClearAll(__extId);
                  }
                  if (typeof cb === 'function') cb(true);
                  return Promise.resolve(true);
                },
                get: function(name, cb) {
                  if (typeof name === 'function') { cb = name; name = ''; }
                  let found = undefined;
                  if (window.KestrelExtBridge && window.KestrelExtBridge.alarmGetJson) {
                    try { found = JSON.parse(window.KestrelExtBridge.alarmGetJson(__extId, String(name || '')) || 'null') || undefined; } catch(e) {}
                  }
                  if (typeof cb === 'function') cb(found);
                  return Promise.resolve(found);
                },
                getAll: function(cb) {
                  let list = [];
                  if (window.KestrelExtBridge && window.KestrelExtBridge.alarmGetAllJson) {
                    try { list = JSON.parse(window.KestrelExtBridge.alarmGetAllJson(__extId) || '[]'); } catch(e) {}
                  }
                  if (typeof cb === 'function') cb(list);
                  return Promise.resolve(list);
                },
                onAlarm: {
                  addListener: function(fn) {
                    if (typeof fn === 'function') window.__kestrelAlarmListenersByExt[__extId].push(fn);
                  },
                  removeListener: function(fn) {
                    window.__kestrelAlarmListenersByExt[__extId] = window.__kestrelAlarmListenersByExt[__extId].filter(l => l !== fn);
                  }
                }
              },
              cookies: {
                getAll: function(details, cb) {
                  let list = [];
                  if (window.KestrelExtBridge && window.KestrelExtBridge.cookiesGetAllJson) {
                    try {
                      list = JSON.parse(window.KestrelExtBridge.cookiesGetAllJson(JSON.stringify(details || {})) || '[]');
                    } catch(e) {}
                  }
                  if (typeof cb === 'function') cb(list);
                  return Promise.resolve(list);
                }
              },
              webRequest: {
                onBeforeRequest: {
                  addListener: function(fn, filter, extraInfoSpec) {
                    if (typeof fn !== 'function') return;
                    const urls = (filter && Array.isArray(filter.urls)) ? filter.urls : ['<all_urls>'];
                    window.__kestrelWebRequestListenersByExt[__extId].push({ fn: fn, urls: urls });
                    if (window.KestrelExtBridge && window.KestrelExtBridge.registerWebRequestFilter) {
                      window.KestrelExtBridge.registerWebRequestFilter(__extId, JSON.stringify(urls));
                    }
                  },
                  removeListener: function(fn) {
                    window.__kestrelWebRequestListenersByExt[__extId] = window.__kestrelWebRequestListenersByExt[__extId].filter(item => item.fn !== fn);
                  }
                }
              },
              i18n: { getMessage: function(k) { return k; }, getUILanguage: function() { return navigator.language || 'fr'; } },
              contextMenus: {
                create: function(props, cb) {
                  const menuId = (props && props.id) ? String(props.id) : ('cm_' + Date.now());
                  const title = (props && props.title) ? String(props.title) : menuId;
                  const contexts = (props && Array.isArray(props.contexts)) ? props.contexts.join(',') : 'page';
                  if (window.KestrelExtBridge && window.KestrelExtBridge.registerContextMenu) {
                    window.KestrelExtBridge.registerContextMenu(__extId, menuId, title, contexts);
                  }
                  if (typeof cb === 'function') cb();
                  return menuId;
                },
                remove: function(menuId, cb) {
                  if (window.KestrelExtBridge && window.KestrelExtBridge.removeContextMenu) {
                    window.KestrelExtBridge.removeContextMenu(__extId, String(menuId || ''));
                  }
                  if (typeof cb === 'function') cb();
                  return Promise.resolve();
                },
                removeAll: function(cb) {
                  if (window.KestrelExtBridge && window.KestrelExtBridge.removeContextMenu) {
                    window.KestrelExtBridge.removeContextMenu(__extId, '');
                  }
                  if (typeof cb === 'function') cb();
                  return Promise.resolve();
                },
                onClicked: {
                  addListener: function(fn) {
                    if (typeof fn === 'function') window.__kestrelContextMenuListenersByExt[__extId].push(fn);
                  },
                  removeListener: function(fn) {
                    window.__kestrelContextMenuListenersByExt[__extId] = window.__kestrelContextMenuListenersByExt[__extId].filter(l => l !== fn);
                  }
                }
              },
              declarativeNetRequest: {
                updateDynamicRules: function(options, cb) {
                  if (window.KestrelExtBridge && window.KestrelExtBridge.updateDynamicDnrRules) {
                    const rm = JSON.stringify((options && options.removeRuleIds) || []);
                    const add = JSON.stringify((options && options.addRules) || []);
                    window.KestrelExtBridge.updateDynamicDnrRules(__extId, rm, add);
                  }
                  if (typeof cb === 'function') cb();
                  return Promise.resolve();
                }
              },
              tabs: {
                query: function(q, cb) {
                  let tabs = [{ id: __tabNumId, active: true, url: location.href, title: document.title }];
                  if (window.KestrelPanelBridge && window.KestrelPanelBridge.queryTabsJson) {
                    try {
                      tabs = JSON.parse(window.KestrelPanelBridge.queryTabsJson(JSON.stringify(q || {})) || '[]');
                    } catch(e) {}
                  } else if (__isPanel && window.KestrelPanelBridge && window.KestrelPanelBridge.getActiveTabJson) {
                    try {
                      tabs = [JSON.parse(window.KestrelPanelBridge.getActiveTabJson())];
                    } catch(e) {}
                  }
                  if (typeof cb === 'function') cb(tabs);
                  return Promise.resolve(tabs);
                },
                get: function(tabId, cb) {
                  if (window.KestrelPanelBridge && window.KestrelPanelBridge.getTabByIdJson) {
                    let t = null;
                    try { t = JSON.parse(window.KestrelPanelBridge.getTabByIdJson(Number(tabId) || 0) || 'null'); } catch(e) {}
                    if (t) {
                      if (typeof cb === 'function') cb(t);
                      return Promise.resolve(t);
                    }
                    return Promise.reject(new Error('Tab introuvable: ' + tabId));
                  }
                  const fallback = { id: Number(tabId) || 1, active: true, url: location.href, title: document.title };
                  if (typeof cb === 'function') cb(fallback);
                  return Promise.resolve(fallback);
                },
                update: function(tabId, updateProps, cb) {
                  if (typeof tabId === 'object') { cb = updateProps; updateProps = tabId; tabId = 0; }
                  if (window.KestrelPanelBridge && window.KestrelPanelBridge.tabsUpdate) {
                    const req = __nextReq(cb, true);
                    const props = updateProps || {};
                    const urlStr = props.url != null ? String(props.url) : '';
                    const hasActive = props.active !== undefined;
                    const activeVal = !!props.active;
                    window.KestrelPanelBridge.tabsUpdate(__extId, __ctxKey, req.reqId, Number(tabId) || 0, urlStr, hasActive, activeVal);
                    return req.promise;
                  }
                  const fallback = { id: Number(tabId) || 1, url: (updateProps && updateProps.url) || '' };
                  if (typeof cb === 'function') cb(fallback);
                  return Promise.resolve(fallback);
                },
                sendMessage: function(tabId, message, cb) {
                  const raw = JSON.stringify(message === undefined ? {} : message);
                  if (window.KestrelPanelBridge && window.KestrelPanelBridge.sendMessageToTabId) {
                    const req = __nextReq(cb, false);
                    window.KestrelPanelBridge.sendMessageToTabId(__extId, __ctxKey, req.reqId, Number(tabId) || 0, raw);
                    return req.promise;
                  }
                  if (window.KestrelPanelBridge && window.KestrelPanelBridge.sendMessageToActiveTab) {
                    window.KestrelPanelBridge.sendMessageToActiveTab(__extId, raw);
                  } else {
                    window.__kestrelDispatchMessage(__extId, '{}', '', '', raw);
                  }
                  if (typeof cb === 'function') cb({ ok: true });
                  return Promise.resolve({ ok: true });
                },
                create: function(opts, cb) {
                  const targetUrl = (opts && opts.url) ? String(opts.url) : '';
                  const makeActive = (opts && opts.active !== undefined) ? !!opts.active : true;
                  if (window.KestrelPanelBridge && window.KestrelPanelBridge.tabsCreate) {
                    const req = __nextReq(cb, true);
                    window.KestrelPanelBridge.tabsCreate(__extId, __ctxKey, req.reqId, targetUrl, makeActive);
                    return req.promise;
                  }
                  if (targetUrl && window.KestrelPanelBridge && window.KestrelPanelBridge.openTabUrl) {
                    window.KestrelPanelBridge.openTabUrl(targetUrl);
                  }
                  const created = { id: 2, url: targetUrl, active: makeActive };
                  if (typeof cb === 'function') cb(created);
                  return Promise.resolve(created);
                },
                remove: function(tabIds, cb) {
                  const ids = Array.isArray(tabIds) ? tabIds : [tabIds];
                  if (window.KestrelPanelBridge && window.KestrelPanelBridge.tabsRemove) {
                    const req = __nextReq(cb, true);
                    window.KestrelPanelBridge.tabsRemove(__extId, __ctxKey, req.reqId, JSON.stringify(ids.map(n => Number(n) || 0)));
                    return req.promise;
                  }
                  if (typeof cb === 'function') cb();
                  return Promise.resolve();
                }
              },
              scripting: {
                executeScript: function(injection, cb) {
                  const targetTabId = (injection && injection.target && injection.target.tabId) ? Number(injection.target.tabId) : 0;
                  const filesJson = JSON.stringify((injection && injection.files) || []);
                  if (window.KestrelPanelBridge && window.KestrelPanelBridge.executeFilesInTabId) {
                    const req = __nextReq(cb, true);
                    window.KestrelPanelBridge.executeFilesInTabId(__extId, __ctxKey, req.reqId, targetTabId, filesJson);
                    return req.promise;
                  }
                  if (injection && window.KestrelPanelBridge && window.KestrelPanelBridge.executeFilesInActiveTab) {
                    window.KestrelPanelBridge.executeFilesInActiveTab(__extId, filesJson);
                  }
                  if (typeof cb === 'function') cb([]);
                  return Promise.resolve([]);
                }
              },
              downloads: {
                download: function(options, cb) {
                  const dlUrl = options && options.url ? String(options.url) : '';
                  const dlName = options && options.filename ? String(options.filename) : '';
                  let dlId = -1;
                  if (dlUrl && window.KestrelPanelBridge && window.KestrelPanelBridge.downloadUrl) {
                    window.KestrelPanelBridge.downloadUrl(dlUrl, dlName);
                    dlId = Math.floor(Math.random() * 100000) + 1;
                  }
                  if (typeof cb === 'function') cb(dlId);
                  return Promise.resolve(dlId);
                }
              }
            };
            window.__kestrelApiByExt[__extId] = __api;
            if (__isPanel || __ctxRole === 'bg') {
              window.chrome = __api;
              window.browser = __api;
            }
            const chrome = __api;
            const browser = __api;
        """.trimIndent()
    }
}
