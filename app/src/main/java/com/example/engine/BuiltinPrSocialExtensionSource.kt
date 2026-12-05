package com.example.engine

/**
 * Embedded MV3 extension ("pr.social Instagram Auto" v1.4) with unrestricted all-sites support and screen-off background farming.
 */
object BuiltinPrSocialExtensionSource {

    const val EXTENSION_ID = "pr_social_instagram_auto"
    const val VERSION = "1.4"

    val manifestJson: String = """
        {
          "manifest_version": 3,
          "name": "pr.social Instagram Auto",
          "version": "1.4",
          "description": "Automatise les tâches sur pr.social et tout autre site, même écran éteint",
          "permissions": ["tabs", "scripting", "storage", "alarms", "webRequest", "cookies", "downloads"],
          "host_permissions": [
            "<all_urls>"
          ],
          "background": { "service_worker": "background.js" },
          "action": { "default_popup": "popup.html" }
        }
    """.trimIndent()

    val backgroundJs: String = """
        const sleep = (ms) => new Promise(r => setTimeout(r, ms));

        let running = false;
        let prTabId = null;
        let instaTabId = null;
        let keepAlive = null;
        let neverStop = false;
        let screenOffMode = true;
        let resumeFrom = null;
        let behaviour = [];
        let recording = false;

        function setNativeKeepAlive(enabled, label) {
          try {
            if (window.KestrelPanelBridge && window.KestrelPanelBridge.setExtensionKeepAlive) {
              window.KestrelPanelBridge.setExtensionKeepAlive(Boolean(enabled), String(label || 'pr.social Auto • Farm'));
            }
          } catch {}
        }

        function startKeepAlive(label) {
          if (screenOffMode) {
            setNativeKeepAlive(true, label || 'pr.social Auto • Écran éteint actif');
          }
          if (keepAlive) return;
          keepAlive = setInterval(() => {
            try { chrome.runtime.getPlatformInfo(() => {}); } catch {}
            if (screenOffMode && running) {
              setNativeKeepAlive(true, label || 'pr.social Auto • Écran éteint actif');
            }
          }, 15000);
        }
        function stopKeepAlive() {
          if (keepAlive) { clearInterval(keepAlive); keepAlive = null; }
          setNativeKeepAlive(false, '');
        }

        async function inject(tabId, file) {
          try { await chrome.scripting.executeScript({ target: { tabId }, files: [file] }); } catch {}
        }

        function send(tabId, msg) {
          return new Promise((resolve) => {
            chrome.tabs.sendMessage(tabId, msg, (resp) => {
              if (chrome.runtime.lastError) return resolve(null);
              resolve(resp);
            });
          });
        }

        function log(text) {
          chrome.storage.local.get('logs', ({ logs = [] }) => {
            logs.push({ t: Date.now(), text });
            if (logs.length > 300) logs = logs.slice(-300);
            chrome.storage.local.set({ logs });
          });
        }

        // --- capture comportementale (tous sites) ---
        const SKIP = /\.(png|jpg|jpeg|gif|webp|woff2?|ttf|svg|css)(\?|$)/i;

        chrome.webRequest.onBeforeRequest.addListener(
          (d) => {
            if (!recording) return;
            if (SKIP.test(d.url)) return;
            if (!/^https?:\/\//i.test(d.url)) return;
            let body = null;
            if (d.requestBody) {
              if (d.requestBody.raw && d.requestBody.raw[0] && d.requestBody.raw[0].bytes) {
                try { body = new TextDecoder().decode(d.requestBody.raw[0].bytes); } catch {}
              } else if (d.requestBody.formData) {
                body = new URLSearchParams(
                  Object.entries(d.requestBody.formData).flatMap(([k, v]) => v.map(x => [k, x]))
                ).toString();
              }
            }
            behaviour.push({
              t: Date.now(), method: d.method, url: d.url,
              type: d.type, body,
              headers: (d.requestHeaders || []).reduce((a, h) => (a[h.name] = h.value, a), {})
            });
          },
          { urls: ['<all_urls>'] },
          ['requestBody', 'extraHeaders']
        );

        async function dumpBehaviour() {
          const seenDomains = new Set(['pr.social', 'instagram.com']);
          try {
            if (prTabId) {
              const t = await chrome.tabs.get(prTabId);
              if (t && t.url && /^https?:\/\//i.test(t.url)) {
                seenDomains.add(new URL(t.url).hostname);
              }
            }
          } catch {}
          const cookiesByDomain = {};
          for (const dom of seenDomains) {
            try {
              cookiesByDomain[dom] = await chrome.cookies.getAll({ domain: dom });
            } catch {
              cookiesByDomain[dom] = [];
            }
          }
          const payload = {
            generatedAt: new Date().toISOString(),
            userAgent: navigator.userAgent,
            prCookies: cookiesByDomain['pr.social'] || [],
            instaCookies: cookiesByDomain['instagram.com'] || [],
            allCookies: cookiesByDomain,
            requests: behaviour
          };
          const blob = 'data:application/json;charset=utf-8,' + encodeURIComponent(JSON.stringify(payload, null, 2));
          await chrome.downloads.download({ url: blob, filename: 'behaviour.json', saveAs: true });
          log('behaviour.json exporté (' + behaviour.length + ' requêtes)');
        }

        async function ensureTargetTab(tabId) {
          prTabId = tabId;
          const tab = await chrome.tabs.get(prTabId);
          if (!tab || !tab.url || !/^https?:\/\//i.test(tab.url)) {
            await chrome.tabs.update(prTabId, { url: 'https://pr.social/tasks?net=instagram', active: false });
            await sleep(3500);
          }
          await inject(prTabId, 'content-pr.js');
          await sleep(600);
        }

        async function loopOnce() {
          let st = await send(prTabId, { type: 'pr:state' });
          if (!st) {
            await inject(prTabId, 'content-pr.js');
            await sleep(500);
            st = await send(prTabId, { type: 'pr:state' });
          }
          const step = st && st.step;

          // si on reprend à une étape et qu'on y est déjà, on saute l'ouverture
          let start;
          if (resumeFrom && step === resumeFrom) {
            start = { ok: true, step };
          } else {
            start = await send(prTabId, { type: 'pr:startTask', from: resumeFrom });
          }

          let tries = 0;
          while (running && start && !start.ok && start.reason === 'taken' && tries < 15) {
            log('Place prise → suivante');
            await send(prTabId, { type: 'pr:nextTask' });
            await sleep(2000);
            start = await send(prTabId, { type: 'pr:startTask', from: null });
            tries++;
          }

          if (!start || !start.ok) {
            if (start && start.reason === 'taken') { log('Trop de places prises'); return 'retry'; }
            return 'retry';
          }

          if (start.url) log('Tâche : ' + start.url);

          // Si on reprend après "start", on n'ouvre pas d'onglet ni ne refollow
          const needFollow = !resumeFrom || ['start', 'ready'].includes(resumeFrom);
          if (needFollow && start.url && /^https?:\/\//i.test(start.url)) {
            const targetTab = await chrome.tabs.create({ url: start.url, active: false });
            instaTabId = targetTab.id;
            try {
              await sleep(2500);
              await inject(instaTabId, 'content-insta.js');
              const ok = await new Promise((resolve) => {
                const t = setTimeout(() => resolve(false), 30000);
                const l = (m) => {
                  if (m && m.type === 'followed') {
                    clearTimeout(t);
                    chrome.runtime.onMessage.removeListener(l);
                    resolve(true);
                  }
                };
                chrome.runtime.onMessage.addListener(l);
              });
              log(ok ? 'Action OK' : 'Action introuvable');
            } finally {
              try { await chrome.tabs.remove(instaTabId); } catch {}
              await sleep(2000);
            }
          }

          const ver = await send(prTabId, { type: 'pr:verify' });
          log(ver && ver.ok ? 'Vérifié' : 'Vérif ignorée / en attente');

          await sleep(1500);
          const nx = await send(prTabId, { type: 'pr:nextTask' });
          if (!nx || !nx.ok) { log('Cycle terminé / attente suivante'); return 'retry'; }
          await sleep(2000);
          return 'ok';
        }

        async function mainLoop(tabId) {
          await ensureTargetTab(tabId);
          while (running) {
            const r = await loopOnce();
            if (r === 'ok') { resumeFrom = null; continue; }
            if (!neverStop) { log('Boucle terminée (mode normal)'); break; }
            log('Reprise dans 10 s (mode sans fin)');
            await sleep(10000);
            resumeFrom = null;
          }
          running = false;
          stopKeepAlive();
          chrome.storage.local.set({ running: false });
          log('Boucle terminée');
        }

        chrome.alarms.onAlarm.addListener(async (a) => {
          if (a.name === 'startNow') {
            const { pendingStartTab, pendingOpts = {} } = await chrome.storage.local.get(['pendingStartTab', 'pendingOpts']);
            if (pendingStartTab) {
              running = true;
              neverStop = !!pendingOpts.neverStop;
              screenOffMode = pendingOpts.screenOff !== false;
              resumeFrom = pendingOpts.resumeFrom || null;
              recording = true;
              behaviour = [];
              startKeepAlive(pendingOpts.label || 'pr.social Auto • Farm actif');
              log('Démarré sur : ' + (pendingOpts.host || 'onglet actif') + (screenOffMode ? ' (écran éteint actif)' : ''));
              mainLoop(pendingStartTab);
            }
          }
          if (a.name === 'stopNow') { running = false; recording = false; stopKeepAlive(); }
          if (a.name === 'dumpNow') { await dumpBehaviour(); }
        });

        chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
          if (msg.type === 'ping') { sendResponse({ ok: true }); return true; }
          if (msg.type === 'dump') { dumpBehaviour().then(() => sendResponse({ ok: true })); return true; }
          if (msg.type === 'start') {
            running = true; recording = true; behaviour = [];
            neverStop = !!msg.neverStop;
            screenOffMode = msg.screenOff !== false;
            resumeFrom = msg.resumeFrom || null;
            startKeepAlive(msg.label || 'pr.social Auto • Farm actif');
            chrome.storage.local.set({ running: true, logs: [] });
            if (msg.tabId) mainLoop(msg.tabId);
            sendResponse({ ok: true });
          }
          if (msg.type === 'stop') { running = false; recording = false; stopKeepAlive(); chrome.storage.local.set({ running: false }); sendResponse({ ok: true }); }
          return true;
        });
    """.trimIndent()

    val contentPrJs: String = """
        (() => {
          if (window.__prLoaded) return;
          window.__prLoaded = true;

          const sleep = (ms) => new Promise(r => setTimeout(r, ms));
          const isPrSocial = /(^|\.)pr\.social${'$'}/i.test(location.hostname);

          function isVisible(el) {
            if (!el || el.disabled) return false;
            const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            return !!(el.offsetParent || (rect && rect.width > 0 && rect.height > 0));
          }

          function findByRegex(selectors, regex) {
            const nodes = document.querySelectorAll(selectors);
            for (const el of nodes) {
              if (!isVisible(el)) continue;
              const txt = (el.textContent || el.value || el.getAttribute('aria-label') || '').trim();
              if (regex.test(txt)) return el;
            }
            return null;
          }

          const nextBtn = () =>
            document.querySelector('[data-go="next"]') ||
            (!isPrSocial ? findByRegex('button, a, [role="button"], input[type="button"], input[type="submit"]', /^(suivant|next|continue|continuer|skip|passer)$/i) : null);

          const startBtn = () =>
            document.querySelector('[data-go="start"], button.btn-p[data-go="start"]') ||
            [...document.querySelectorAll('button.btn-p')].find(b => /commencer/i.test(b.textContent)) ||
            (!isPrSocial ? findByRegex('button, a, [role="button"], input[type="button"], input[type="submit"]', /(commencer|d[ée]marrer|start|claim|collect|harvest|farm|mine|earn|gagner|reclamer|r[ée]clamer)/i) : null);

          const verifyBtn = () =>
            document.querySelector('[data-go="verify"]') ||
            [...document.querySelectorAll('button.btn-p')].find(b => /v[ée]rifier/i.test(b.textContent)) ||
            (!isPrSocial ? findByRegex('button, a, [role="button"], input[type="button"], input[type="submit"]', /(v[ée]rifier|verify|check|confirm|valider|terminer)/i) : null);

          const openLinkBtn = () =>
            document.querySelector('a.qb[data-go="do-open"]') ||
            (!isPrSocial ? [...document.querySelectorAll('a[href^="http"]')].find(a => isVisible(a) && (a.target === '_blank' || /instagram\.com/i.test(a.href))) : null);

          function isTaken() {
            const b = document.querySelector('.note.warn b');
            if (b && /places sont prises/i.test(b.textContent)) return true;
            const note = document.querySelector('.note.warn');
            if (note && /places sont prises/i.test(note.textContent)) return true;
            return /places sont prises/i.test(document.body ? document.body.textContent : '');
          }

          function currentStep() {
            if (isTaken()) return 'taken';
            if (verifyBtn()) return 'verify';
            if (startBtn()) return 'start';
            if (openLinkBtn()) return 'ready';
            if (nextBtn()) return 'next';
            if (document.querySelector('button.trow')) return 'row';
            return 'idle';
          }

          async function waitFor(fn, timeout = 15000) {
            const s = Date.now();
            while (Date.now() - s < timeout) {
              const el = fn();
              if (el && !el.disabled) return el;
              await sleep(300);
            }
            return null;
          }

          chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
            (async () => {
              if (msg.type === 'pr:state') {
                return sendResponse({ step: currentStep(), url: location.href });
              }

              if (msg.type === 'pr:goto') {
                const target = msg.step;
                if (target === 'next' || target === 'row') {
                  const n = nextBtn();
                  if (n) { n.click(); await sleep(1200); }
                }
                const row = await waitFor(() => document.querySelector('button.trow'), 8000);
                if (!row && target !== 'next') return sendResponse({ ok: false, reason: 'no_row' });
                if (row && target !== 'next') { row.click(); await sleep(1200); }
                return sendResponse({ ok: true, step: currentStep() });
              }

              if (msg.type === 'pr:startTask') {
                const close = document.querySelector('.xbtn, [data-more-close]');
                if (close) close.click();
                await sleep(400);

                if (msg.from && currentStep() === msg.from) {
                  return sendResponse({ ok: true, step: msg.from });
                }

                if (isPrSocial) {
                  if (nextBtn()) { nextBtn().click(); await sleep(1200); }

                  const row = await waitFor(() => document.querySelector('button.trow'), 8000);
                  if (!row) {
                    await sleep(5000);
                    const r2 = document.querySelector('button.trow');
                    if (!r2) return sendResponse({ ok: false, reason: 'no_row', step: currentStep() });
                    r2.click();
                  } else row.click();
                  await sleep(1200);

                  if (isTaken()) {
                    const n = nextBtn();
                    if (n) { n.click(); await sleep(1000); }
                    return sendResponse({ ok: false, reason: 'taken', step: 'taken' });
                  }
                }

                const s = await waitFor(startBtn, isPrSocial ? 13000 : 6000);
                if (!s) {
                  const qbFallback = openLinkBtn();
                  if (!isPrSocial && qbFallback) {
                    return sendResponse({ ok: true, url: qbFallback.href, step: currentStep() });
                  }
                  return sendResponse({ ok: false, reason: 'no_start', step: currentStep() });
                }
                s.click();
                await sleep(1200);

                const qb = openLinkBtn();
                return sendResponse({ ok: true, url: qb ? qb.href : null, step: currentStep() });
              }

              if (msg.type === 'pr:verify') {
                const b = await waitFor(verifyBtn, isPrSocial ? 15000 : 4000);
                if (!b) return sendResponse({ ok: false, step: currentStep() });
                b.click();
                await sleep(3500);
                return sendResponse({ ok: true, step: currentStep() });
              }

              if (msg.type === 'pr:nextTask') {
                const n = await waitFor(nextBtn, isPrSocial ? 10000 : 3000);
                if (!n) return sendResponse({ ok: false, step: currentStep() });
                n.click();
                await sleep(1200);
                return sendResponse({ ok: true, step: currentStep() });
              }
            })();
            return true;
          });
        })();
    """.trimIndent()

    val contentInstaJs: String = """
        (() => {
          const sleep = (ms) => new Promise(r => setTimeout(r, ms));
          const FOLLOW = ['Follow', 'Suivre', 'Subscribe', "S'abonner", 'Like', "J'aime", 'Claim', 'Collect'];
          const DONE = ['Following', 'Abonné', 'Abonné(e)', 'Subscribed', 'Liked', 'Claimed'];

          function scan() {
            for (const el of document.querySelectorAll('button, div[role="button"], div._ap3a, a[role="button"]')) {
              const t = (el.textContent || '').trim();
              if (!el.offsetParent) continue;
              if (FOLLOW.includes(t)) return { el, done: false };
              if (DONE.includes(t)) return { el, done: true };
            }
            return null;
          }

          (async () => {
            const s = Date.now();
            while (Date.now() - s < 30000) {
              const hit = scan();
              if (hit) {
                if (!hit.done) { hit.el.click(); await sleep(700); }
                chrome.runtime.sendMessage({ type: 'followed', already: hit.done });
                return;
              }
              await sleep(600);
            }
            chrome.runtime.sendMessage({ type: 'followed', already: false });
          })();
        })();
    """.trimIndent()

    val popupHtml: String = """
        <!DOCTYPE html>
        <html lang="fr">
        <head>
          <meta charset="utf-8">
          <link rel="stylesheet" href="popup.css">
        </head>
        <body>
          <h1>pr.social Auto (Tous sites)</h1>
          <div id="site-info" class="muted">Site cible : chargement…</div>

          <label>Reprendre à l'étape</label>
          <select id="resume">
            <option value="">Automatique (début)</option>
            <option value="row">Ligne / ouverture</option>
            <option value="start">Après Commencer</option>
            <option value="ready">Après le lien</option>
            <option value="verify">Après vérification</option>
            <option value="next">Avant suivante</option>
          </select>

          <label class="row"><input type="checkbox" id="never"> Ne jamais s'arrêter (réessaie en boucle)</label>
          <label class="row"><input type="checkbox" id="screenOff" checked> Activer même écran éteint (WakeLock + Wi-Fi)</label>

          <div class="btns">
            <button id="go" class="primary">Démarrer</button>
            <button id="stop">Stop</button>
            <button id="dump">Exporter comportement</button>
          </div>

          <pre id="log"></pre>

          <script src="popup.js"></script>
        </body>
        </html>
    """.trimIndent()

    val popupCss: String = """
        body { font: 13px system-ui, sans-serif; width: 320px; padding: 12px; margin: 0; }
        h1 { font-size: 15px; margin: 0 0 6px; }
        .muted { font-size: 11px; opacity: 0.78; margin-bottom: 8px; word-break: break-all; }
        label { display: block; margin: 8px 0 4px; font-weight: 600; }
        label.row { font-weight: 400; display: flex; align-items: center; gap: 6px; }
        select { width: 100%; padding: 4px; }
        .btns { display: flex; gap: 6px; margin: 12px 0; }
        button { flex: 1; padding: 6px; cursor: pointer; }
        button.primary { background: #2d7; color: #000; border: none; font-weight: 700; }
        #log { background: #111; color: #0f0; font: 11px monospace; height: 180px; overflow: auto; padding: 6px; margin: 0; white-space: pre-wrap; }
    """.trimIndent()

    val popupJs: String = """
        const logEl = document.getElementById('log');
        const siteInfoEl = document.getElementById('site-info');

        function renderLogs() {
          chrome.storage.local.get('logs', ({ logs = [] }) => {
            logEl.textContent = logs.map(l => `[${'$'}{new Date(l.t).toLocaleTimeString()}] ${'$'}{l.text}`).join('\n');
            logEl.scrollTop = logEl.scrollHeight;
          });
        }
        renderLogs();
        chrome.storage.onChanged.addListener((ch) => { if (ch.logs) renderLogs(); });

        chrome.tabs.query({ active: true, currentWindow: true }).then(([tab]) => {
          if (siteInfoEl) {
            const url = (tab && tab.url) ? tab.url : 'Aucun site actif';
            siteInfoEl.textContent = 'Site actif : ' + url;
          }
        }).catch(() => {});

        document.getElementById('go').onclick = async () => {
          const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
          if (!tab) { alert("Aucun onglet actif trouvé."); return; }
          const screenOff = document.getElementById('screenOff').checked;
          let host = 'tous sites';
          try { host = new URL(tab.url).hostname || 'pr.social'; } catch {}
          const opts = {
            neverStop: document.getElementById('never').checked,
            screenOff,
            host,
            label: 'pr.social Auto • ' + host,
            resumeFrom: document.getElementById('resume').value || null
          };
          if (screenOff && window.KestrelPanelBridge && window.KestrelPanelBridge.setExtensionKeepAlive) {
            window.KestrelPanelBridge.setExtensionKeepAlive(true, opts.label);
          }
          await chrome.storage.local.set({ pendingStartTab: tab.id, pendingOpts: opts, logs: [], running: true });
          chrome.alarms.create('startNow', { when: Date.now() + 100 });
          try { await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ['content-pr.js'] }); } catch {}
        };

        document.getElementById('stop').onclick = async () => {
          if (window.KestrelPanelBridge && window.KestrelPanelBridge.setExtensionKeepAlive) {
            window.KestrelPanelBridge.setExtensionKeepAlive(false, '');
          }
          await chrome.storage.local.set({ running: false });
          chrome.alarms.create('stopNow', { when: Date.now() + 100 });
        };

        document.getElementById('dump').onclick = async () => {
          chrome.alarms.create('dumpNow', { when: Date.now() + 100 });
        };
    """.trimIndent()

    val readmeMd: String = """
        # pr.social Auto (Tous sites + Écran éteint)

        ## Navigation (extension)
        - Fonctionne sur `pr.social` et sur n'importe quel autre site web actif (`<all_urls>`).
        - Options popup : « Reprendre à », « Ne jamais s'arrêter », et « Activer même écran éteint (WakeLock + Wi-Fi) ».
        - « Exporter comportement » génère behaviour.json (requêtes + cookies).
    """.trimIndent()
}
