package com.example.engine

/**
 * Embedded MV3 extension ("Ando BOT" v1.9) with full blocker diagnostics & page-note capture,
 * JSON/TXT bug report export, professional dark console UI, active-task lock, strict Verify gating,
 * no-image background tabs, Notification Log+Panel Mode, Home Screen Widget support, and screen-off keep-alive.
 */
object BuiltinPrSocialExtensionSource {

    const val EXTENSION_ID = "pr_social_instagram_auto"
    const val VERSION = "1.9"

    val manifestJson: String = """
        {
          "manifest_version": 3,
          "name": "Ando BOT",
          "version": "1.9",
          "description": "Bot pro Ando BOT : mode notification logs+panel, widget écran, analyse des blocages, export JSON/TXT, anti-saut & sans image",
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
        const humanPause = (minMs = 900, maxMs = 2100) =>
          sleep(minMs + Math.floor(Math.random() * Math.max(100, maxMs - minMs)));

        let running = false;
        let activeRunId = 0;
        let prTabId = null;
        let instaTabId = null;
        let keepAlive = null;
        let neverStop = false;
        let screenOffMode = true;
        let notifMode = true;
        let resumeFrom = null;
        let behaviour = [];
        let recording = false;
        let activeTask = null;
        let stats = { done: 0, skipped: 0, errors: 0, bugs: 0, lastAction: '' };

        function setNativeKeepAlive(enabled, label) {
          try {
            if (window.KestrelPanelBridge && window.KestrelPanelBridge.setExtensionKeepAlive) {
              window.KestrelPanelBridge.setExtensionKeepAlive(Boolean(enabled), String(label || 'Ando BOT • Farm'));
            }
          } catch {}
        }

        function setNativeNotifMode(enabled) {
          try {
            if (window.KestrelPanelBridge && window.KestrelPanelBridge.setAndoBotNotifMode) {
              window.KestrelPanelBridge.setAndoBotNotifMode(Boolean(enabled));
            }
          } catch {}
        }

        function startKeepAlive(label) {
          if (screenOffMode) {
            setNativeKeepAlive(true, label || 'Ando BOT • Écran éteint actif');
          }
          if (keepAlive) return;
          keepAlive = setInterval(() => {
            try { chrome.runtime.getPlatformInfo(() => {}); } catch {}
            if (screenOffMode && running) {
              setNativeKeepAlive(true, label || 'Ando BOT • Écran éteint actif');
            }
          }, 12000);
        }

        function stopKeepAlive() {
          if (keepAlive) { clearInterval(keepAlive); keepAlive = null; }
          setNativeKeepAlive(false, '');
        }

        function setActiveTask(task) {
          activeTask = task || null;
          try {
            if (activeTask) {
              chrome.storage.local.set({ activeTask });
            } else {
              chrome.storage.local.remove('activeTask');
            }
          } catch {}
        }

        async function loadSavedActiveTask() {
          try {
            const data = await chrome.storage.local.get('activeTask');
            if (data && data.activeTask && data.activeTask.url) {
              if (Date.now() - (data.activeTask.startedAt || 0) < 30 * 60 * 1000) {
                activeTask = data.activeTask;
                return activeTask;
              }
            }
          } catch {}
          return null;
        }

        function saveStats(lastAction) {
          if (lastAction) stats.lastAction = lastAction;
          try { chrome.storage.local.set({ stats: Object.assign({}, stats) }); } catch {}
        }

        function log(text) {
          try {
            chrome.storage.local.get('logs', (res) => {
              let logs = (res && Array.isArray(res.logs)) ? res.logs : [];
              logs.push({ t: Date.now(), text: String(text) });
              if (logs.length > 300) logs = logs.slice(-300);
              chrome.storage.local.set({ logs });
            });
          } catch {}
        }

        function buildDiagnosisHint(code, pageNotes, instaDiag) {
          const notesJoined = (pageNotes || []).join(' | ').toLowerCase();
          switch (code) {
            case 'pending_blocked':
              return 'pr.social bloque car une tâche commencée reste non validée. Vérifier les notes de page et le sélecteur de reprise.';
            case 'taken':
              return 'Place déjà prise par un autre utilisateur avant le clic Commencer.';
            case 'not_confirmed':
              return 'Le bouton cible (Follow/Suivre/Like) n’a pas basculé vers un état confirmé. Vérifier buttonsSeen dans le rapport.';
            case 'login_required':
              return 'Session Instagram déconnectée ou page de connexion détectée.';
            case 'ig_blocked':
              return 'Restriction temporaire Instagram détectée (Action bloquée / Try again later). Faire une pause.';
            case 'ig_unavailable':
              return 'Page ou profil cible supprimé/indisponible sur Instagram.';
            case 'timeout':
              return 'Délai dépassé lors du chargement ou de l’attente de réponse de la page.';
            case 'verify_timeout':
              return 'Bouton Vérifier cliqué mais pr.social n’a pas validé la tâche à temps (voir pageNotes).';
            case 'no_row':
              return 'Aucune ligne button.trow visible (file vide ou sélecteur modifié).';
            case 'no_start':
              return 'Bouton Commencer [data-go="start"] introuvable après ouverture (voir buttonsVisible).';
            case 'rate_limited':
              return 'Trop de requêtes détecté par le site.';
            case 'task_still_open':
              return 'Protection anti-saut : Suivant bloqué car une tâche est toujours ouverte.';
            case 'manual_snapshot':
              return notesJoined ? 'Capture manuelle avec notes de page enregistrées.' : 'Capture manuelle de l’état DOM actuel.';
            default:
              return (instaDiag && instaDiag.pageNotes && instaDiag.pageNotes.length)
                ? 'Anomalie Instagram détectée : ' + instaDiag.pageNotes[0]
                : 'Anomalie capturée pour diagnostic.';
          }
        }

        function analyzeDiagnostics(reports) {
          const list = Array.isArray(reports) ? reports : [];
          const byCode = {};
          const noteFreq = {};
          for (const item of list) {
            const c = item.code || 'unknown';
            byCode[c] = (byCode[c] || 0) + 1;
            const allNotes = []
              .concat(Array.isArray(item.pageNotes) ? item.pageNotes : [])
              .concat(item.instaDiag && Array.isArray(item.instaDiag.pageNotes) ? item.instaDiag.pageNotes : []);
            for (const n of allNotes) {
              const clean = String(n || '').trim();
              if (!clean) continue;
              noteFreq[clean] = (noteFreq[clean] || 0) + 1;
            }
          }
          const topCauses = Object.entries(byCode)
            .sort((a, b) => b[1] - a[1])
            .slice(0, 6)
            .map(([code, count]) => ({ code, count }));
          const topNotes = Object.entries(noteFreq)
            .sort((a, b) => b[1] - a[1])
            .slice(0, 10)
            .map(([note, count]) => ({ note, count }));
          const lastBug = list.length ? list[list.length - 1] : null;
          return {
            total: list.length,
            byCode,
            topCauses,
            topNotes,
            lastBug
          };
        }

        function recordBug(info) {
          try {
            const now = Date.now();
            const diag = info.diag || {};
            const instaDiag = info.instaDiag || null;
            const pageNotes = Array.isArray(diag.pageNotes) ? diag.pageNotes : [];
            const code = String(info.code || 'unknown');
            const entry = {
              id: 'bug_' + now + '_' + Math.floor(Math.random() * 1000),
              ts: now,
              iso: new Date(now).toISOString(),
              time: new Date(now).toLocaleTimeString(),
              phase: String(info.phase || 'runtime'),
              code,
              message: String(info.message || ''),
              taskUrl: info.taskUrl || (activeTask && activeTask.url) || null,
              pageUrl: diag.pageUrl || (instaDiag && instaDiag.finalUrl) || '',
              pageTitle: diag.pageTitle || (instaDiag && instaDiag.pageTitle) || '',
              stepDetected: diag.stepDetected || null,
              pageNotes,
              buttonsVisible: Array.isArray(diag.buttonsVisible) ? diag.buttonsVisible : [],
              trowCount: typeof diag.trowCount === 'number' ? diag.trowCount : null,
              instaDiag,
              hint: buildDiagnosisHint(code, pageNotes, instaDiag)
            };

            chrome.storage.local.get('bugReports', (res) => {
              let reports = (res && Array.isArray(res.bugReports)) ? res.bugReports : [];
              reports.push(entry);
              if (reports.length > 150) reports = reports.slice(-150);
              const bugSummary = analyzeDiagnostics(reports);
              stats.bugs = reports.length;
              chrome.storage.local.set({
                bugReports: reports,
                bugSummary,
                stats: Object.assign({}, stats)
              });
            });
          } catch {}
        }

        async function exportBugsReport(format) {
          const fmt = String(format || 'json').toLowerCase() === 'txt' ? 'txt' : 'json';
          const data = await chrome.storage.local.get([
            'bugReports', 'bugSummary', 'logs', 'stats', 'activeTask', 'pendingOpts'
          ]);
          const reports = Array.isArray(data.bugReports) ? data.bugReports : [];
          const summary = data.bugSummary || analyzeDiagnostics(reports);
          const logs = Array.isArray(data.logs) ? data.logs : [];
          const curStats = data.stats || stats;
          const now = new Date();
          const pad = (n) => String(n).padStart(2, '0');
          const stamp = `${'$'}{now.getFullYear()}${'$'}{pad(now.getMonth() + 1)}${'$'}{pad(now.getDate())}-${'$'}{pad(now.getHours())}${'$'}{pad(now.getMinutes())}`;
          const filename = `ando-bot-bugs-${'$'}{stamp}.${'$'}{fmt}`;

          let content = '';
          let mime = 'application/json';
          if (fmt === 'json') {
            const payload = {
              tool: 'Ando BOT',
              version: '1.9',
              exportedAt: now.toISOString(),
              userAgent: navigator.userAgent,
              stats: curStats,
              activeTask: data.activeTask || null,
              options: data.pendingOpts || null,
              analysisSummary: summary,
              bugReports: reports,
              recentLogs: logs.slice(-150)
            };
            content = JSON.stringify(payload, null, 2);
            mime = 'application/json';
          } else {
            mime = 'text/plain';
            const lines = [];
            lines.push('====================================================');
            lines.push('        RAPPORT DIAGNOSTIC ANDO BOT v1.9');
            lines.push('====================================================');
            lines.push('Exporté le : ' + now.toISOString());
            lines.push('Stats      : Validées=' + (curStats.done || 0) + ' | Prises=' + (curStats.skipped || 0) + ' | Attentes=' + (curStats.errors || 0) + ' | Bugs=' + reports.length);
            if (data.activeTask && data.activeTask.url) {
              lines.push('Tâche active verrouillée : ' + data.activeTask.url);
            }
            lines.push('');
            lines.push('--- ANALYSE AUTOMATIQUE DES BLOCAGES ---');
            if (summary.topCauses && summary.topCauses.length) {
              summary.topCauses.forEach((c) => {
                lines.push(' • ' + c.code + ' : ' + c.count + ' fois');
              });
            } else {
              lines.push(' • Aucun blocage enregistré.');
            }
            lines.push('');
            lines.push('--- NOTES DE PAGE LES PLUS FRÉQUENTES ---');
            if (summary.topNotes && summary.topNotes.length) {
              summary.topNotes.forEach((n) => {
                lines.push(' • [' + n.count + 'x] ' + n.note);
              });
            } else {
              lines.push(' • Aucune note de page capturée.');
            }
            lines.push('');
            lines.push('--- DÉTAIL DES BUGS & CAPTURES DOM (' + reports.length + ') ---');
            reports.forEach((b, idx) => {
              lines.push('');
              lines.push('#' + (idx + 1) + ' [' + (b.iso || b.time) + '] ' + b.phase + ' -> ' + b.code);
              if (b.message) lines.push('  Message      : ' + b.message);
              if (b.hint)    lines.push('  Diagnostic   : ' + b.hint);
              if (b.pageUrl) lines.push('  URL page     : ' + b.pageUrl);
              if (b.taskUrl) lines.push('  URL tâche    : ' + b.taskUrl);
              if (b.stepDetected) lines.push('  Étape DOM    : ' + b.stepDetected + (b.trowCount != null ? ' (trow=' + b.trowCount + ')' : ''));
              if (b.pageNotes && b.pageNotes.length) {
                lines.push('  Notes page   :');
                b.pageNotes.forEach((pn) => lines.push('    - ' + pn));
              }
              if (b.buttonsVisible && b.buttonsVisible.length) {
                lines.push('  Boutons vus  : ' + b.buttonsVisible.map((bt) => (bt.text || bt.dataGo || bt.tag) + (bt.dataGo ? '[' + bt.dataGo + ']' : '')).join(' | '));
              }
              if (b.instaDiag) {
                lines.push('  IG URL       : ' + (b.instaDiag.finalUrl || ''));
                if (b.instaDiag.pageNotes && b.instaDiag.pageNotes.length) {
                  lines.push('  IG Notes     : ' + b.instaDiag.pageNotes.join(' || '));
                }
                if (b.instaDiag.buttonsSeen && b.instaDiag.buttonsSeen.length) {
                  lines.push('  IG Boutons   : ' + b.instaDiag.buttonsSeen.join(' | '));
                }
              }
            });
            lines.push('');
            lines.push('--- JOURNAL RÉCENT (' + logs.length + ' entrées) ---');
            logs.slice(-100).forEach((l) => {
              lines.push('[' + new Date(l.t).toLocaleTimeString() + '] ' + l.text);
            });
            content = lines.join('\n');
          }

          const url = `data:${'$'}{mime};charset=utf-8,` + encodeURIComponent(content);
          await chrome.downloads.download({ url, filename, saveAs: true });
          const msg = 'Exporté : ' + filename + ' (' + reports.length + ' bugs)';
          log(msg);
          chrome.storage.local.set({ lastExport: { filename, ts: Date.now(), count: reports.length } });
          return { ok: true, filename, count: reports.length };
        }

        async function captureManualSnapshot() {
          let tid = prTabId;
          try {
            const [active] = await chrome.tabs.query({ active: true, currentWindow: true });
            if (active && active.id) tid = active.id;
          } catch {}
          if (!tid) return { ok: false };
          await inject(tid, 'content-pr.js');
          await sleep(300);
          const snap = await send(tid, { type: 'pr:snapshot' }, 10000);
          if (!snap || !snap.diag) return { ok: false };
          recordBug({
            phase: 'manual',
            code: 'manual_snapshot',
            message: 'Capture manuelle de la page active (' + (snap.diag.stepDetected || 'idle') + ')',
            diag: snap.diag
          });
          log('Capture DOM enregistrée (' + ((snap.diag.pageNotes || []).length) + ' note(s))');
          return { ok: true, notesCount: (snap.diag.pageNotes || []).length };
        }

        async function inject(tabId, file) {
          try {
            await Promise.race([
              chrome.scripting.executeScript({ target: { tabId }, files: [file] }),
              sleep(8000)
            ]);
            return true;
          } catch {
            return false;
          }
        }

        function send(tabId, msg, timeoutMs = 15000) {
          return new Promise((resolve) => {
            let settled = false;
            const timer = setTimeout(() => {
              if (!settled) {
                settled = true;
                resolve(null);
              }
            }, timeoutMs);
            try {
              chrome.tabs.sendMessage(tabId, msg, (resp) => {
                if (settled) return;
                settled = true;
                clearTimeout(timer);
                if (chrome.runtime.lastError) return resolve(null);
                resolve(resp || null);
              });
            } catch {
              if (!settled) {
                settled = true;
                clearTimeout(timer);
                resolve(null);
              }
            }
          });
        }

        async function sendAndEnsure(tabId, msg, timeoutMs = 18000) {
          let resp = await send(tabId, msg, timeoutMs);
          if (resp !== null) return resp;
          await inject(tabId, 'content-pr.js');
          await sleep(500);
          return await send(tabId, msg, timeoutMs);
        }

        async function safeCloseInstaTab() {
          const tid = instaTabId;
          instaTabId = null;
          if (tid) {
            try { await Promise.race([chrome.tabs.remove(tid), sleep(3000)]); } catch {}
          }
        }

        // --- capture comportementale (tous sites) ---
        const SKIP = /\.(png|jpg|jpeg|gif|webp|woff2?|ttf|svg|css)(\?|${'$'})/i;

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
            if (behaviour.length > 500) behaviour = behaviour.slice(-500);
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

        async function ensureTargetTab(preferredTabId) {
          let tab = null;
          if (preferredTabId) {
            try { tab = await chrome.tabs.get(preferredTabId); } catch {}
          }
          if (!tab) {
            try {
              const [active] = await chrome.tabs.query({ active: true, currentWindow: true });
              if (active) tab = active;
            } catch {}
          }
          if (!tab) {
            tab = await chrome.tabs.create({ url: 'https://pr.social/tasks?net=instagram', active: true });
            await sleep(3000);
          }
          prTabId = tab.id;
          if (!tab.url || !/^https?:\/\//i.test(tab.url)) {
            await chrome.tabs.update(prTabId, { url: 'https://pr.social/tasks?net=instagram', active: false });
            await sleep(3200);
          }
          await inject(prTabId, 'content-pr.js');
          await sleep(450);
          return prTabId;
        }

        async function runTargetTabAction(url, runId) {
          await safeCloseInstaTab();
          let targetTab = null;
          try {
            targetTab = await chrome.tabs.create({ url, active: false });
          } catch (e) {
            recordBug({
              phase: 'insta:open',
              code: 'tab_open_error',
              message: 'Erreur ouverture onglet cible : ' + (e && e.message ? e.message : 'erreur'),
              taskUrl: url
            });
            log('Impossible d’ouvrir la tâche : ' + (e && e.message ? e.message : 'erreur'));
            return { ok: false, confirmed: false };
          }
          if (!targetTab || !targetTab.id) return { ok: false, confirmed: false };
          const tid = targetTab.id;
          instaTabId = tid;

          let doneResolve;
          let listener = null;
          let hardTimer = null;
          let settled = false;

          const finish = (result) => {
            if (settled) return;
            settled = true;
            if (hardTimer) { clearTimeout(hardTimer); hardTimer = null; }
            if (listener) {
              try { chrome.runtime.onMessage.removeListener(listener); } catch {}
              listener = null;
            }
            doneResolve(result);
          };

          const donePromise = new Promise((resolve) => {
            doneResolve = resolve;
            hardTimer = setTimeout(() => finish({ ok: false, confirmed: false, reason: 'timeout' }), 34000);
            listener = (m, sender) => {
              if (!m || m.type !== 'followed') return;
              if (sender && sender.tab && sender.tab.id && sender.tab.id !== tid) return;
              finish({
                ok: m.ok === true,
                confirmed: m.confirmed === true,
                already: !!m.already,
                loginRequired: !!m.loginRequired,
                unavailable: !!m.unavailable,
                blocked: !!m.blocked,
                reason: m.reason || null,
                instaDiag: m.diag || null
              });
            };
            chrome.runtime.onMessage.addListener(listener);
          });

          try {
            let lastUrl = '';
            for (let attempt = 0; attempt < 9; attempt++) {
              if (settled || !running || runId !== activeRunId) break;
              await sleep(attempt === 0 ? 1800 : 2800);
              if (settled || !running || runId !== activeRunId) break;
              let curTab = null;
              try { curTab = await chrome.tabs.get(tid); } catch {}
              const curUrl = (curTab && curTab.url) ? curTab.url : '';
              if (curUrl && (/^https?:\/\//i.test(curUrl)) && (attempt === 0 || curUrl !== lastUrl || attempt % 2 === 1)) {
                lastUrl = curUrl;
                await inject(tid, 'content-insta.js');
              }
            }
            const res = await donePromise;
            if (res.ok && res.confirmed) {
              await sleep(1100);
              log(res.already ? 'Déjà abonné ✓' : 'Abonnement confirmé ✓');
            } else {
              const code = res.loginRequired ? 'login_required'
                : res.blocked ? 'ig_blocked'
                : res.unavailable ? 'ig_unavailable'
                : (res.reason || 'not_confirmed');
              recordBug({
                phase: 'insta:action',
                code,
                message: 'Échec confirmation action cible (' + code + ')',
                taskUrl: url,
                instaDiag: res.instaDiag || { finalUrl: lastUrl || url }
              });
              if (res.loginRequired) {
                log('Connexion requise sur Instagram → Vérifier annulé');
              } else if (res.blocked) {
                log('Action bloquée sur Instagram → Vérifier annulé');
              } else if (res.unavailable) {
                log('Profil/page introuvable → Vérifier annulé');
              } else {
                log('Abonnement non confirmé → Vérifier annulé');
              }
            }
            return res;
          } finally {
            finish({ ok: false, confirmed: false });
            await safeCloseInstaTab();
            await sleep(900);
          }
        }

        async function executeFollowWithRetry(url, runId) {
          let res = await runTargetTabAction(url, runId);
          if (!running || runId !== activeRunId) return res;
          if (!res.ok && !res.loginRequired && !res.blocked && !res.unavailable) {
            log('Nouvel essai sur la même tâche réservée (sans la sauter)…');
            await sleep(2200);
            res = await runTargetTabAction(url, runId);
          }
          return res;
        }

        async function verifyAndAdvance(runId, needsVerify) {
          if (!running || runId !== activeRunId) return 'stopped';

          if (needsVerify !== false) {
            await humanPause(700, 1400);
            let ver = await sendAndEnsure(prTabId, { type: 'pr:verify' }, 18000);
            if ((!ver || (!ver.ok && ver.retryable)) && running && runId === activeRunId) {
              log('Vérification en attente, nouvel essai…');
              await sleep(2400);
              ver = await sendAndEnsure(prTabId, { type: 'pr:verify' }, 18000);
            }
            if (ver && ver.rateLimited) {
              recordBug({
                phase: 'pr:verify',
                code: 'rate_limited',
                message: 'Limite de requêtes détectée pendant Vérifier',
                diag: ver.diag
              });
              log('Limite détectée → pause 15 s');
              return 'backoff';
            }
            if (!ver || !ver.ok) {
              recordBug({
                phase: 'pr:verify',
                code: 'verify_timeout',
                message: 'La vérification pr.social n’a pas validé la tâche',
                diag: ver && ver.diag
              });
              log('Vérification non finalisée — la tâche reste prioritaire');
              return 'retry';
            }
            setActiveTask(null);
            log('Vérifié ✓');
            if (!running || runId !== activeRunId) return 'stopped';
            await humanPause(900, 1800);
          } else {
            setActiveTask(null);
          }

          const nx = await sendAndEnsure(prTabId, { type: 'pr:nextTask', force: false }, 14000);
          if (nx && nx.rateLimited) {
            recordBug({
              phase: 'pr:nextTask',
              code: 'rate_limited',
              message: 'Limite détectée pendant Suivant',
              diag: nx.diag
            });
            log('Limite détectée → pause 15 s');
            return 'backoff';
          }
          if (nx && nx.reason === 'task_still_open') {
            recordBug({
              phase: 'pr:nextTask',
              code: 'task_still_open',
              message: 'Suivant bloqué par sécurité : une tâche était toujours ouverte',
              diag: nx.diag
            });
          }
          if (!nx || !nx.ok) {
            return needsVerify === false ? 'ok' : 'retry';
          }
          await humanPause(1000, 2000);
          return 'ok';
        }

        async function handleUnconfirmedReservedTask(runId, actionRes) {
          if (!running || runId !== activeRunId) return 'stopped';
          if (actionRes.loginRequired) return 'pause_login';

          if (actionRes.unavailable) {
            const cancelRes = await sendAndEnsure(prTabId, { type: 'pr:cancelTask' }, 10000);
            if (cancelRes && cancelRes.cancelled) {
              setActiveTask(null);
              await sendAndEnsure(prTabId, { type: 'pr:clearOpened' }, 6000);
              await sendAndEnsure(prTabId, { type: 'pr:nextTask', force: true }, 12000);
              log('Tâche indisponible annulée proprement → suivante');
              return 'retry';
            }
            log('Profil introuvable et impossible d’annuler auto → termine ou passe manuellement la tâche sur pr.social');
            return 'pause_pending';
          }

          if (actionRes.blocked) {
            log('Limite Instagram → tâche gardée en attente, pause 35 s avant reprise');
            return 'long_backoff';
          }

          log('Tâche réservée conservée en priorité (pas de saut) → nouvel essai dans un instant');
          return 'backoff';
        }

        async function recoverPendingIfBlocked(runId, preDiag) {
          recordBug({
            phase: 'recovery',
            code: 'pending_blocked',
            message: 'Avertissement pr.social : finir la tâche déjà commencée',
            diag: preDiag
          });
          log('Tâche déjà commencée détectée → reprise automatique…');
          const rec = await sendAndEnsure(prTabId, { type: 'pr:recoverPending' }, 15000);
          if (rec && rec.reloaded) {
            await sleep(3600);
            await inject(prTabId, 'content-pr.js');
            await sleep(500);
          }
          const st2 = await sendAndEnsure(prTabId, { type: 'pr:state' }, 12000);
          if (st2 && (st2.step === 'ready' || st2.step === 'verify' || st2.step === 'start')) {
            log('Tâche en attente retrouvée (' + st2.step + ') ✓');
            return st2;
          }
          if (activeTask && activeTask.url && /^https?:\/\//i.test(activeTask.url) && !activeTask.confirmed) {
            log('Reprise du dernier lien réservé mémorisé : ' + activeTask.url);
            const actionRes = await executeFollowWithRetry(activeTask.url, runId);
            if (actionRes.ok && actionRes.confirmed) {
              activeTask.confirmed = true;
              setActiveTask(activeTask);
            }
          }
          return st2;
        }

        async function loopOnce(runId) {
          if (!running || runId !== activeRunId) return 'stopped';

          await ensureTargetTab(prTabId);
          if (!running || runId !== activeRunId) return 'stopped';

          let st = await sendAndEnsure(prTabId, { type: 'pr:state' }, 12000);
          if (st && st.step === 'pending_blocked') {
            st = await recoverPendingIfBlocked(runId, st.diag);
            if (st && st.step === 'pending_blocked') {
              stats.errors++;
              saveStats('Tâche en cours');
              log('pr.social demande de finir la tâche commencée → ouvre la tâche en attente puis appuie sur Démarrer');
              return 'pause_pending';
            }
          }

          const curStep = st && st.step;

          if ((resumeFrom === 'ready' || (!resumeFrom && curStep === 'ready')) && st && st.url) {
            log('Reprise tâche ouverte : ' + st.url);
            setActiveTask({ url: st.url, confirmed: false, startedAt: Date.now() });
            await sendAndEnsure(prTabId, { type: 'pr:markOpened', url: st.url }, 8000);
            const actionRes = await executeFollowWithRetry(st.url, runId);
            if (!actionRes.ok || !actionRes.confirmed) {
              stats.errors++;
              saveStats('Abo non confirmé');
              return await handleUnconfirmedReservedTask(runId, actionRes);
            }
            setActiveTask({ url: st.url, confirmed: true, startedAt: Date.now() });
            const adv = await verifyAndAdvance(runId, true);
            if (adv === 'ok') { stats.done++; saveStats('Tâche validée'); }
            return adv;
          }

          if (resumeFrom === 'verify' || (!resumeFrom && curStep === 'verify')) {
            if (activeTask && activeTask.url && !activeTask.confirmed && !resumeFrom) {
              log('Confirmation abonnement avant Vérifier : ' + activeTask.url);
              const actionRes = await executeFollowWithRetry(activeTask.url, runId);
              if (!actionRes.ok || !actionRes.confirmed) {
                stats.errors++;
                saveStats('Abo non confirmé');
                return await handleUnconfirmedReservedTask(runId, actionRes);
              }
              activeTask.confirmed = true;
              setActiveTask(activeTask);
            }
            log('Vérification de la tâche…');
            const adv = await verifyAndAdvance(runId, true);
            if (adv === 'ok') { stats.done++; saveStats('Vérifié'); }
            return adv;
          }

          let start = await sendAndEnsure(prTabId, { type: 'pr:startTask', from: resumeFrom }, 22000);

          let tries = 0;
          while (running && runId === activeRunId && start && !start.ok && start.reason === 'taken' && tries < 15) {
            stats.skipped++;
            saveStats('Place prise');
            if (tries === 0 || tries === 5) {
              recordBug({
                phase: 'pr:startTask',
                code: 'taken',
                message: 'Places prises sur pr.social (' + (tries + 1) + ')',
                diag: start.diag
              });
            }
            log('Place prise → suivante (' + (tries + 1) + '/15)');
            await sendAndEnsure(prTabId, { type: 'pr:nextTask', force: true }, 12000);
            await humanPause(1100, 1900);
            start = await sendAndEnsure(prTabId, { type: 'pr:startTask', from: null }, 22000);
            tries++;
          }

          if (!running || runId !== activeRunId) return 'stopped';

          if (start && start.reason === 'pending_blocked') {
            await recoverPendingIfBlocked(runId, start.diag);
            return 'retry';
          }

          if (start && start.reason === 'rate_limited') {
            recordBug({
              phase: 'pr:startTask',
              code: 'rate_limited',
              message: 'Trop de requêtes sur pr.social',
              diag: start.diag
            });
            stats.errors++;
            saveStats('Pause limite');
            log('Trop de requêtes sur le site → pause de sécurité');
            return 'backoff';
          }

          if (!start || !start.ok) {
            const failCode = (start && start.reason) || 'no_task';
            recordBug({
              phase: 'pr:startTask',
              code: failCode,
              message: 'Impossible de démarrer une tâche (' + failCode + ')',
              diag: start && start.diag
            });
            if (start && start.reason === 'taken') {
              log('Trop de places prises consécutives → pause');
              return 'backoff';
            }
            stats.errors++;
            saveStats('Attente (' + failCode + ')');
            log('En attente d’une tâche (' + ((start && start.step) || curStep || 'idle') + ')');
            return 'retry';
          }

          if (start.step === 'verify' && !start.url) {
            const adv = await verifyAndAdvance(runId, true);
            if (adv === 'ok') { stats.done++; saveStats('Vérifié'); }
            return adv;
          }

          if (start.url) {
            log('Tâche réservée : ' + start.url);
            setActiveTask({ url: start.url, confirmed: false, startedAt: Date.now() });
          }

          const needFollow = !resumeFrom || ['row', 'start', 'ready'].includes(resumeFrom);
          if (needFollow && start.url && /^https?:\/\//i.test(start.url)) {
            await sendAndEnsure(prTabId, { type: 'pr:markOpened', url: start.url }, 8000);
            const actionRes = await executeFollowWithRetry(start.url, runId);
            if (!running || runId !== activeRunId) return 'stopped';

            if (!actionRes.ok || !actionRes.confirmed) {
              stats.errors++;
              saveStats('Abo non confirmé');
              return await handleUnconfirmedReservedTask(runId, actionRes);
            }
            setActiveTask({ url: start.url, confirmed: true, startedAt: Date.now() });
          }

          const adv = await verifyAndAdvance(runId, start.needsVerify !== false);
          if (adv === 'ok') {
            stats.done++;
            saveStats('Tâche validée');
          }
          return adv;
        }

        async function mainLoop(tabId, runId) {
          let consecutiveFailures = 0;
          try {
            await loadSavedActiveTask();
            await ensureTargetTab(tabId);
            while (running && runId === activeRunId) {
              let res = 'retry';
              try {
                res = await loopOnce(runId);
              } catch (err) {
                recordBug({
                  phase: 'mainLoop',
                  code: 'exception',
                  message: err && err.message ? err.message : String(err || 'unknown')
                });
                stats.errors++;
                saveStats('Récupération erreur');
                log('Récupération auto : ' + (err && err.message ? err.message : 'erreur réseau/DOM'));
                res = 'retry';
              }
              if (!running || runId !== activeRunId) break;

              if (res === 'stopped') break;
              if (res === 'pause_login') {
                log('Connecte-toi à Instagram dans le navigateur puis relance Ando BOT.');
                break;
              }
              if (res === 'pause_pending') {
                log('Ando BOT mis en pause pour protéger la tâche en attente.');
                break;
              }
              if (res === 'ok') {
                consecutiveFailures = 0;
                resumeFrom = null;
                continue;
              }
              consecutiveFailures++;
              if (!neverStop && consecutiveFailures >= 2) {
                log('Boucle terminée (mode normal)');
                break;
              }
              const waitSec = res === 'long_backoff' ? 35 : (res === 'backoff' ? 14 : Math.min(4 + consecutiveFailures * 2, 15));
              log('Reprise dans ' + waitSec + ' s' + (neverStop ? ' (mode sans fin)' : ' (nouvel essai)'));
              await sleep(waitSec * 1000);
              resumeFrom = null;
            }
          } finally {
            await safeCloseInstaTab();
            if (runId === activeRunId) {
              running = false;
              recording = false;
              stopKeepAlive();
              try { chrome.storage.local.set({ running: false }); } catch {}
              log('Ando BOT arrêté');
            }
          }
        }

        async function startAutomation(tabId, opts) {
          const myRunId = ++activeRunId;
          await safeCloseInstaTab();
          running = true;
          recording = true;
          behaviour = [];
          neverStop = !!(opts && opts.neverStop);
          screenOffMode = !(opts && opts.screenOff === false);
          notifMode = !(opts && opts.notifMode === false);
          resumeFrom = (opts && opts.resumeFrom) || null;
          const prevData = await chrome.storage.local.get('bugReports');
          const bugCount = Array.isArray(prevData && prevData.bugReports) ? prevData.bugReports.length : 0;
          stats = { done: 0, skipped: 0, errors: 0, bugs: bugCount, lastAction: 'Démarré' };
          chrome.storage.local.set({ running: true, stats });
          startKeepAlive((opts && opts.label) || 'Ando BOT • Farm actif');
          setNativeNotifMode(notifMode);
          log('Ando BOT v1.9 démarré sur : ' + ((opts && opts.host) || 'onglet actif'));
          mainLoop(tabId, myRunId);
        }

        async function stopAutomation(reason) {
          activeRunId++;
          running = false;
          recording = false;
          stopKeepAlive();
          await safeCloseInstaTab();
          chrome.storage.local.set({ running: false });
          if (reason) log(reason);
        }

        window.__andoBotNativeCmd = async function(cmd, opts) {
          try {
            if (cmd === 'start') {
              const stored = await chrome.storage.local.get(['pendingOpts']);
              const prevOpts = (stored && stored.pendingOpts) ? stored.pendingOpts : {};
              const merged = Object.assign({
                neverStop: true,
                screenOff: true,
                notifMode: true,
                host: 'pr.social',
                label: 'Ando BOT • Arrière-plan',
                resumeFrom: null
              }, prevOpts, opts || {});
              const tid = await ensureTargetTab(prTabId);
              await chrome.storage.local.set({
                pendingStartTab: tid,
                pendingOpts: merged,
                logs: [],
                running: true
              });
              await startAutomation(tid, merged);
              return true;
            }
            if (cmd === 'stop') {
              await stopAutomation('Arrêté depuis la notification / widget');
              return true;
            }
            if (cmd === 'snapshot') {
              await captureManualSnapshot();
              return true;
            }
            if (cmd === 'setNotifMode') {
              notifMode = !(opts && opts.enabled === false);
              const stored = await chrome.storage.local.get(['pendingOpts']);
              const prevOpts = (stored && stored.pendingOpts) ? stored.pendingOpts : {};
              prevOpts.notifMode = notifMode;
              await chrome.storage.local.set({ pendingOpts: prevOpts });
              return true;
            }
          } catch {}
          return false;
        };

        chrome.alarms.onAlarm.addListener(async (a) => {
          if (a.name === 'startNow') {
            const data = await chrome.storage.local.get(['pendingStartTab', 'pendingOpts']);
            if (data && data.pendingStartTab) {
              await startAutomation(data.pendingStartTab, data.pendingOpts || {});
            }
          }
          if (a.name === 'stopNow') { await stopAutomation('Arrêté par l’utilisateur'); }
          if (a.name === 'dumpNow') { await dumpBehaviour(); }
          if (a.name === 'exportBugsJson') { await exportBugsReport('json'); }
          if (a.name === 'exportBugsTxt') { await exportBugsReport('txt'); }
          if (a.name === 'captureSnapshot') { await captureManualSnapshot(); }
        });

        chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
          if (!msg) return false;
          if (msg.type === 'ping') { sendResponse({ ok: true, running, stats, activeTask }); return true; }
          if (msg.type === 'dump') { dumpBehaviour().then(() => sendResponse({ ok: true })); return true; }
          if (msg.type === 'exportBugs') {
            exportBugsReport(msg.format || 'json').then((r) => sendResponse(r));
            return true;
          }
          if (msg.type === 'captureSnapshot') {
            captureManualSnapshot().then((r) => sendResponse(r));
            return true;
          }
          if (msg.type === 'clearBugs') {
            stats.bugs = 0;
            chrome.storage.local.set({
              bugReports: [],
              bugSummary: { total: 0, byCode: {}, topCauses: [], topNotes: [], lastBug: null },
              logs: [],
              stats
            });
            sendResponse({ ok: true });
            return true;
          }
          if (msg.type === 'start') {
            chrome.storage.local.set({ logs: [] });
            startAutomation(msg.tabId, msg).then(() => sendResponse({ ok: true }));
            return true;
          }
          if (msg.type === 'stop') {
            stopAutomation('Arrêté par l’utilisateur').then(() => sendResponse({ ok: true }));
            return true;
          }
          return true;
        });
    """.trimIndent()

    val contentPrJs: String = """
        (() => {
          if (window.__prLoaded && window.__prVersion === '1.8') return;
          window.__prLoaded = true;
          window.__prVersion = '1.8';
          window.__prRowCursor = window.__prRowCursor || 0;
          window.__prOpenedHref = window.__prOpenedHref || null;

          const sleep = (ms) => new Promise(r => setTimeout(r, ms));
          const isPrSocial = /(^|\.)pr\.social${'$'}/i.test(location.hostname);

          function norm(s) {
            return String(s || '').replace(/[\u2018\u2019\u2032]/g, "'").replace(/\s+/g, ' ').trim();
          }

          function isVisible(el) {
            if (!el || !el.isConnected || el.disabled) return false;
            if (el.getAttribute && el.getAttribute('aria-disabled') === 'true') return false;
            try {
              const st = window.getComputedStyle(el);
              if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) {
                return false;
              }
            } catch {}
            const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            return !!(rect && rect.width > 0 && rect.height > 0);
          }

          function smartClick(el) {
            if (!el) return false;
            try { el.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' }); } catch {}
            try { el.focus({ preventScroll: true }); } catch {}
            try {
              el.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true, view: window }));
              el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, view: window }));
              el.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, view: window }));
              el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, view: window }));
            } catch {}
            try { el.click(); return true; } catch {}
            return false;
          }

          function triggerPrOpenSignal(anchorEl) {
            if (!anchorEl) return;
            const prevOpen = window.open;
            const blocker = (ev) => { try { ev.preventDefault(); } catch {} };
            try {
              window.open = () => null;
              anchorEl.addEventListener('click', blocker, true);
              smartClick(anchorEl);
            } catch {} finally {
              try { anchorEl.removeEventListener('click', blocker, true); } catch {}
              try { window.open = prevOpen; } catch {}
            }
          }

          function findByRegex(selectors, regex) {
            const nodes = document.querySelectorAll(selectors);
            for (const el of nodes) {
              if (!isVisible(el)) continue;
              const txt = norm(el.textContent || el.value || el.getAttribute('aria-label') || el.getAttribute('title') || '');
              if (txt && regex.test(txt)) return el;
            }
            return null;
          }

          const nextBtn = () => {
            const direct = document.querySelector('[data-go="next"]');
            if (isVisible(direct)) return direct;
            return findByRegex(
              'button, a, [role="button"], input[type="button"], input[type="submit"]',
              isPrSocial
                ? /^(suivant|t[âa]che suivante|next|skip|passer)$/i
                : /^(suivant|next|continue|continuer|skip|passer)$/i
            );
          };

          const startBtn = () => {
            const direct = document.querySelector('[data-go="start"], button.btn-p[data-go="start"]');
            if (isVisible(direct)) return direct;
            for (const b of document.querySelectorAll('button.btn-p')) {
              if (isVisible(b) && /commencer|start/i.test(norm(b.textContent))) return b;
            }
            if (!isPrSocial) {
              return findByRegex(
                'button, a, [role="button"], input[type="button"], input[type="submit"]',
                /(commencer|d[ée]marrer|start|claim|collect|harvest|farm|mine|earn|gagner|reclamer|r[ée]clamer)/i
              );
            }
            return null;
          };

          const verifyBtn = () => {
            const direct = document.querySelector('[data-go="verify"]');
            if (isVisible(direct)) return direct;
            for (const b of document.querySelectorAll('button.btn-p')) {
              if (isVisible(b) && /v[ée]rifier|verify/i.test(norm(b.textContent))) return b;
            }
            if (!isPrSocial) {
              return findByRegex(
                'button, a, [role="button"], input[type="button"], input[type="submit"]',
                /(v[ée]rifier|verify|check|confirm|valider|terminer)/i
              );
            }
            return null;
          };

          const openLinkBtn = () => {
            const direct = document.querySelector('a.qb[data-go="do-open"]');
            if (isVisible(direct) && direct.href) return direct;
            if (!isPrSocial) {
              for (const a of document.querySelectorAll('a[href^="http"]')) {
                if (isVisible(a) && (a.target === '_blank' || /instagram\.com/i.test(a.href))) return a;
              }
            }
            return null;
          };

          const cancelBtn = () => {
            const direct = document.querySelector('[data-go="cancel"], [data-go="abort"], [data-go="drop"]');
            if (isVisible(direct)) return direct;
            return findByRegex(
              'button, a, [role="button"]',
              /^(annuler|abandonner|lib[ée]rer|cancel|abort)$/i
            );
          };

          function visibleRows() {
            return [...document.querySelectorAll('button.trow')].filter(el => isVisible(el));
          }

          function pickRow(advanceCursor) {
            const rows = visibleRows();
            if (!rows.length) {
              window.__prRowCursor = 0;
              return null;
            }
            const pendingRow = rows.find(r =>
              r.classList.contains('active') ||
              r.classList.contains('started') ||
              r.classList.contains('pending') ||
              /en cours|commenc[ée]e|reprendre|v[ée]rifier/i.test(norm(r.textContent))
            );
            if (pendingRow) return pendingRow;

            if (advanceCursor) {
              window.__prRowCursor = (window.__prRowCursor + 1) % rows.length;
            } else if (window.__prRowCursor >= rows.length) {
              window.__prRowCursor = 0;
            }
            return rows[window.__prRowCursor];
          }

          function collectPageNotes() {
            const notes = [];
            const seen = new Set();
            const sels = '.note, .note.warn, .note.err, .alert, .toast, [role="alert"], [role="dialog"] p, [role="dialog"] .msg, .error, .err, .msg, .banner, .status, .warn, .info';
            for (const el of document.querySelectorAll(sels)) {
              if (!isVisible(el)) continue;
              const txt = norm(el.textContent);
              if (txt && txt.length >= 3 && txt.length <= 280 && !seen.has(txt)) {
                seen.add(txt);
                notes.push(txt);
                if (notes.length >= 16) break;
              }
            }
            return notes;
          }

          function collectVisibleButtons() {
            const list = [];
            for (const el of document.querySelectorAll('button, a[data-go], a.qb, [role="button"], input[type="button"], input[type="submit"]')) {
              if (!isVisible(el)) continue;
              list.push({
                tag: el.tagName ? el.tagName.toLowerCase() : 'el',
                text: norm(el.textContent || el.value || el.getAttribute('aria-label') || '').slice(0, 60),
                dataGo: el.getAttribute ? (el.getAttribute('data-go') || '') : '',
                href: el.href ? String(el.href).slice(0, 120) : ''
              });
              if (list.length >= 16) break;
            }
            return list;
          }

          function collectPageDiagnostics() {
            return {
              pageUrl: location.href,
              pageTitle: document.title || '',
              stepDetected: currentStep(),
              trowCount: visibleRows().length,
              openedHref: window.__prOpenedHref || null,
              pageNotes: collectPageNotes(),
              buttonsVisible: collectVisibleButtons()
            };
          }

          function isTaken() {
            const banners = document.querySelectorAll('.note.warn, .note.warn b, .alert, .toast, [role="alert"]');
            for (const el of banners) {
              if (!isVisible(el)) continue;
              const txt = norm(el.textContent);
              if (/places sont prises|plus de places|spots? taken|t[âa]che indisponible|task unavailable/i.test(txt)) {
                return true;
              }
            }
            return false;
          }

          function hasPendingTaskWarning() {
            const banners = document.querySelectorAll('.note.warn, .note.err, .alert, .toast, [role="alert"], .error, .msg');
            for (const el of banners) {
              if (!isVisible(el)) continue;
              const txt = norm(el.textContent);
              if (/finir.*t[âa]che|terminer.*t[âa]che|t[âa]che.*(d[ée]j[àa].*commenc[ée]e|en cours|non termin[ée]e|attente)|finish.*task|complete.*pending|already.*started/i.test(txt)) {
                return true;
              }
            }
            return false;
          }

          function findPendingResumeTrigger() {
            const banners = document.querySelectorAll('.note.warn, .note.err, .alert, .toast, [role="alert"], .msg');
            for (const el of banners) {
              if (!isVisible(el)) continue;
              const link = el.querySelector('a, button, [role="button"]');
              if (link && isVisible(link)) return link;
            }
            const rows = visibleRows();
            const activeRow = rows.find(r =>
              r.classList.contains('active') ||
              r.classList.contains('started') ||
              r.classList.contains('pending') ||
              /en cours|commenc[ée]e|reprendre|v[ée]rifier/i.test(norm(r.textContent))
            );
            if (activeRow) return activeRow;
            return findByRegex('button, a, [role="button"]', /^(reprendre|continuer|voir la t[âa]che|t[âa]che en cours|v[ée]rifier)$/i);
          }

          function isRateLimited() {
            const banners = document.querySelectorAll('.note.warn, .note.err, .alert, .toast, [role="alert"], .error');
            for (const el of banners) {
              if (!isVisible(el)) continue;
              const txt = norm(el.textContent);
              if (/trop de requ[êe]tes|rate limit|too many requests|patientez|slow down|blocked|temporarily/i.test(txt)) {
                return true;
              }
            }
            return false;
          }

          function hasOpenTaskModal() {
            return !!(openLinkBtn() || verifyBtn() || startBtn());
          }

          function currentStep() {
            if (isRateLimited()) return 'rate_limited';
            if (isTaken()) return 'taken';
            const qb = openLinkBtn();
            if (qb && qb.href && qb.href !== window.__prOpenedHref) return 'ready';
            if (verifyBtn()) return 'verify';
            if (qb) return 'ready';
            if (hasPendingTaskWarning()) return 'pending_blocked';
            if (startBtn()) return 'start';
            if (visibleRows().length > 0) return 'row';
            if (nextBtn()) return 'next';
            return 'idle';
          }

          async function waitFor(fn, timeout = 12000) {
            const s = Date.now();
            while (Date.now() - s < timeout) {
              const el = fn();
              if (el) return el;
              await sleep(250);
            }
            return null;
          }

          function dismissExtraDrawersOnly() {
            if (hasOpenTaskModal()) return;
            for (const sel of ['[data-more-close]', '[data-dismiss="modal"]', '.modal .close', '.xbtn']) {
              const btn = document.querySelector(sel);
              if (isVisible(btn)) smartClick(btn);
            }
          }

          chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
            (async () => {
              if (!msg || !msg.type) return sendResponse({ ok: false });

              if (msg.type === 'pr:snapshot') {
                return sendResponse({ ok: true, diag: collectPageDiagnostics() });
              }

              if (msg.type === 'pr:markOpened') {
                window.__prOpenedHref = msg.url || null;
                const qb = openLinkBtn();
                if (qb) triggerPrOpenSignal(qb);
                return sendResponse({ ok: true });
              }

              if (msg.type === 'pr:clearOpened') {
                window.__prOpenedHref = null;
                return sendResponse({ ok: true });
              }

              if (msg.type === 'pr:state') {
                const open = openLinkBtn();
                const step = currentStep();
                return sendResponse({
                  step,
                  url: open ? open.href : null,
                  pageUrl: location.href,
                  diag: step === 'pending_blocked' || step === 'rate_limited' ? collectPageDiagnostics() : null
                });
              }

              if (msg.type === 'pr:recoverPending') {
                const trigger = findPendingResumeTrigger();
                if (trigger) {
                  smartClick(trigger);
                  const deadline = Date.now() + 3500;
                  while (Date.now() < deadline) {
                    if (openLinkBtn() || verifyBtn() || startBtn()) break;
                    await sleep(250);
                  }
                  return sendResponse({ ok: true, reloaded: false, step: currentStep(), diag: collectPageDiagnostics() });
                }
                if (hasPendingTaskWarning() && isPrSocial) {
                  setTimeout(() => { try { location.reload(); } catch {} }, 150);
                  return sendResponse({ ok: true, reloaded: true, step: 'reloading' });
                }
                return sendResponse({ ok: false, reloaded: false, step: currentStep(), diag: collectPageDiagnostics() });
              }

              if (msg.type === 'pr:cancelTask') {
                const c = cancelBtn();
                if (!c) return sendResponse({ cancelled: false, diag: collectPageDiagnostics() });
                smartClick(c);
                await sleep(1400);
                window.__prOpenedHref = null;
                return sendResponse({ cancelled: true, step: currentStep() });
              }

              if (msg.type === 'pr:startTask') {
                if (isRateLimited()) {
                  return sendResponse({ ok: false, reason: 'rate_limited', step: 'rate_limited', diag: collectPageDiagnostics() });
                }

                const stepNow = currentStep();
                if (stepNow === 'pending_blocked') {
                  return sendResponse({ ok: false, reason: 'pending_blocked', step: 'pending_blocked', diag: collectPageDiagnostics() });
                }
                if (msg.from && stepNow === msg.from) {
                  const open = openLinkBtn();
                  return sendResponse({ ok: true, step: msg.from, url: open ? open.href : null, needsVerify: !!verifyBtn() || isPrSocial });
                }
                if (stepNow === 'ready') {
                  const open = openLinkBtn();
                  return sendResponse({ ok: true, step: 'ready', url: open ? open.href : null, needsVerify: true });
                }
                if (stepNow === 'verify') {
                  return sendResponse({ ok: true, step: 'verify', url: null, needsVerify: true });
                }
                if (stepNow === 'taken') {
                  const diag = collectPageDiagnostics();
                  const n = nextBtn();
                  if (n) { smartClick(n); await sleep(900); }
                  return sendResponse({ ok: false, reason: 'taken', step: 'taken', diag });
                }

                dismissExtraDrawersOnly();
                await sleep(200);

                if (isPrSocial) {
                  if (stepNow === 'next' || stepNow === 'idle') {
                    const n = nextBtn();
                    if (n) { smartClick(n); await sleep(1000); }
                  }

                  if (!startBtn() && !openLinkBtn() && !verifyBtn()) {
                    let row = await waitFor(() => pickRow(false), 7500);
                    if (!row) {
                      await sleep(2000);
                      row = pickRow(false);
                    }
                    if (!row && !startBtn() && !openLinkBtn()) {
                      return sendResponse({ ok: false, reason: 'no_row', step: currentStep(), diag: collectPageDiagnostics() });
                    }
                    if (row) {
                      smartClick(row);
                      const deadline = Date.now() + 3500;
                      while (Date.now() < deadline) {
                        if (isRateLimited()) return sendResponse({ ok: false, reason: 'rate_limited', step: 'rate_limited', diag: collectPageDiagnostics() });
                        if (hasPendingTaskWarning()) return sendResponse({ ok: false, reason: 'pending_blocked', step: 'pending_blocked', diag: collectPageDiagnostics() });
                        if (isTaken() || startBtn() || openLinkBtn() || verifyBtn()) break;
                        await sleep(250);
                      }
                    }
                  }

                  if (hasPendingTaskWarning()) {
                    return sendResponse({ ok: false, reason: 'pending_blocked', step: 'pending_blocked', diag: collectPageDiagnostics() });
                  }
                  if (isTaken()) {
                    const diag = collectPageDiagnostics();
                    pickRow(true);
                    const n = nextBtn();
                    if (n) { smartClick(n); await sleep(900); }
                    return sendResponse({ ok: false, reason: 'taken', step: 'taken', diag });
                  }
                }

                const s = await waitFor(startBtn, isPrSocial ? 11000 : 5000);
                if (!s) {
                  const qbFallback = openLinkBtn();
                  if (qbFallback) {
                    return sendResponse({ ok: true, url: qbFallback.href, step: currentStep(), needsVerify: isPrSocial || !!verifyBtn() });
                  }
                  if (hasPendingTaskWarning()) {
                    return sendResponse({ ok: false, reason: 'pending_blocked', step: 'pending_blocked', diag: collectPageDiagnostics() });
                  }
                  return sendResponse({ ok: false, reason: 'no_start', step: currentStep(), diag: collectPageDiagnostics() });
                }
                smartClick(s);

                if (isPrSocial) {
                  const deadline = Date.now() + 4500;
                  while (Date.now() < deadline) {
                    if (openLinkBtn() || verifyBtn() || isTaken() || hasPendingTaskWarning()) break;
                    await sleep(250);
                  }
                } else {
                  await sleep(900);
                }

                if (hasPendingTaskWarning()) {
                  return sendResponse({ ok: false, reason: 'pending_blocked', step: 'pending_blocked', diag: collectPageDiagnostics() });
                }
                if (isTaken()) {
                  return sendResponse({ ok: false, reason: 'taken', step: 'taken', diag: collectPageDiagnostics() });
                }

                const qb = openLinkBtn();
                return sendResponse({
                  ok: true,
                  url: qb ? qb.href : null,
                  step: currentStep(),
                  needsVerify: isPrSocial || !!verifyBtn()
                });
              }

              if (msg.type === 'pr:verify') {
                if (isRateLimited()) return sendResponse({ ok: false, rateLimited: true, step: 'rate_limited', diag: collectPageDiagnostics() });
                const qb = openLinkBtn();
                if (qb) triggerPrOpenSignal(qb);
                await sleep(300);

                const b = await waitFor(verifyBtn, isPrSocial ? 12000 : 3000);
                if (!b) {
                  window.__prOpenedHref = null;
                  if (nextBtn() || visibleRows().length > 0) return sendResponse({ ok: true, step: currentStep() });
                  return sendResponse({ ok: false, retryable: false, step: currentStep(), diag: collectPageDiagnostics() });
                }
                smartClick(b);
                const deadline = Date.now() + 9000;
                while (Date.now() < deadline) {
                  await sleep(350);
                  if (isRateLimited()) return sendResponse({ ok: false, rateLimited: true, step: 'rate_limited', diag: collectPageDiagnostics() });
                  if (!verifyBtn() || nextBtn() || visibleRows().length > 0) {
                    window.__prRowCursor = 0;
                    window.__prOpenedHref = null;
                    return sendResponse({ ok: true, step: currentStep() });
                  }
                }
                return sendResponse({ ok: false, retryable: true, step: currentStep(), diag: collectPageDiagnostics() });
              }

              if (msg.type === 'pr:nextTask') {
                if (!msg.force && (openLinkBtn() || verifyBtn() || startBtn())) {
                  return sendResponse({ ok: false, reason: 'task_still_open', step: currentStep(), diag: collectPageDiagnostics() });
                }
                window.__prOpenedHref = null;
                if (isRateLimited()) return sendResponse({ ok: false, rateLimited: true, step: 'rate_limited', diag: collectPageDiagnostics() });
                const n = await waitFor(nextBtn, isPrSocial ? 8000 : 2500);
                if (!n) {
                  if (visibleRows().length > 0 || startBtn()) {
                    return sendResponse({ ok: true, step: currentStep() });
                  }
                  return sendResponse({ ok: false, step: currentStep(), diag: collectPageDiagnostics() });
                }
                smartClick(n);
                window.__prRowCursor = 0;
                await sleep(1000);
                return sendResponse({ ok: true, step: currentStep() });
              }
            })();
            return true;
          });
        })();
    """.trimIndent()

    val contentInstaJs: String = """
        (() => {
          if (window.__kestrelInstaBusy) return;
          window.__kestrelInstaBusy = true;

          const sleep = (ms) => new Promise(r => setTimeout(r, ms));

          function norm(s) {
            return String(s || '').replace(/[\u2018\u2019\u2032]/g, "'").replace(/\s+/g, ' ').trim();
          }

          const FOLLOW_RX = /^(follow|follow back|suivre|suivre en retour|subscribe|s'abonner|like|j'aime|claim|collect)${'$'}/i;
          const DONE_RX = /^(following|suivi|suivi\(e\)|abonn[ée]|abonn[ée]\(e\)|requested|demand[ée]|subscribed|liked|unlike|je n'aime plus|claimed)${'$'}/i;
          const DISMISS_RX = /^(plus tard|not now|refuser les cookies optionnels|decline optional cookies|continuer sur le web|continue on web|close|fermer)${'$'}/i;

          function isVisible(el) {
            if (!el || !el.isConnected || el.disabled) return false;
            if (el.getAttribute && el.getAttribute('aria-disabled') === 'true') return false;
            try {
              const st = window.getComputedStyle(el);
              if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') < 0.05) {
                return false;
              }
            } catch {}
            const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            return !!(rect && rect.width > 0 && rect.height > 0);
          }

          function extractLabels(el) {
            const labels = [];
            const txt = norm(el.textContent);
            if (txt && txt.length <= 40) labels.push(txt);
            const aria = norm(el.getAttribute && el.getAttribute('aria-label'));
            if (aria && aria.length <= 40) labels.push(aria);
            const title = norm(el.getAttribute && el.getAttribute('title'));
            if (title && title.length <= 40) labels.push(title);
            const svgs = el.querySelectorAll ? el.querySelectorAll('svg[aria-label]') : [];
            for (const svg of svgs) {
              const sAria = norm(svg.getAttribute('aria-label'));
              if (sAria && sAria.length <= 40) labels.push(sAria);
            }
            return labels;
          }

          function collectInstaDiagnostics() {
            const pageNotes = [];
            const seenNotes = new Set();
            for (const el of document.querySelectorAll('[role="dialog"], [role="alert"], .alert, h1, h2')) {
              if (!isVisible(el)) continue;
              const txt = norm(el.textContent);
              if (txt && txt.length <= 220 && !seenNotes.has(txt)) {
                seenNotes.add(txt);
                pageNotes.push(txt);
                if (pageNotes.length >= 8) break;
              }
            }
            const buttonsSeen = [];
            const seenBtns = new Set();
            for (const el of document.querySelectorAll('button, div[role="button"], a[role="button"], div._ap3a')) {
              if (!isVisible(el)) continue;
              for (const lbl of extractLabels(el)) {
                if (!seenBtns.has(lbl)) {
                  seenBtns.add(lbl);
                  buttonsSeen.push(lbl);
                  if (buttonsSeen.length >= 16) break;
                }
              }
              if (buttonsSeen.length >= 16) break;
            }
            return {
              finalUrl: location.href,
              pageTitle: document.title || '',
              pageNotes,
              buttonsSeen
            };
          }

          function isLoginGate() {
            const url = location.href || '';
            if (/\/accounts\/login/i.test(url)) return true;
            if (document.querySelector('input[name="username"], input[type="password"]')) return true;
            return false;
          }

          function isPageUnavailable() {
            const bodyTxt = norm(document.body ? document.body.textContent : '');
            return /page isn't available|page n'est malheureusement pas disponible|sorry, this page|cette page n'est pas disponible|user not found/i.test(bodyTxt);
          }

          function isActionBlocked() {
            const dialogs = document.querySelectorAll('[role="dialog"], .alert, [role="alert"]');
            for (const d of dialogs) {
              if (!isVisible(d)) continue;
              const txt = norm(d.textContent);
              if (/try again later|r[ée]essayez plus tard|action blocked|action bloqu[ée]e|restrict certain activity|limitons la fr[ée]quence/i.test(txt)) {
                return true;
              }
            }
            return false;
          }

          function dismissBlockingPopups() {
            const nodes = document.querySelectorAll('button, div[role="button"], a[role="button"]');
            for (const el of nodes) {
              if (!isVisible(el)) continue;
              for (const lbl of extractLabels(el)) {
                if (DISMISS_RX.test(lbl)) {
                  try { el.click(); } catch {}
                  return true;
                }
              }
            }
            return false;
          }

          function scan() {
            const candidates = document.querySelectorAll('button, div[role="button"], a[role="button"], div._ap3a');
            for (const el of candidates) {
              if (!isVisible(el)) continue;
              const labels = extractLabels(el);
              for (const lbl of labels) {
                if (DONE_RX.test(lbl)) return { el, done: true, label: lbl };
                if (FOLLOW_RX.test(lbl)) return { el, done: false, label: lbl };
              }
            }
            return null;
          }

          function performClick(el) {
            try { el.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' }); } catch {}
            try { el.focus({ preventScroll: true }); } catch {}
            try {
              el.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true, view: window }));
              el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, view: window }));
              el.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, view: window }));
              el.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, view: window }));
            } catch {}
            try { el.click(); } catch {}
          }

          async function waitForConfirmedDone(prevEl, waitMs) {
            const deadline = Date.now() + waitMs;
            while (Date.now() < deadline) {
              await sleep(350);
              if (isActionBlocked()) return { confirmed: false, blocked: true };
              const check = scan();
              if (check && check.done) return { confirmed: true, blocked: false };
              if (prevEl && prevEl.isConnected) {
                const labels = extractLabels(prevEl);
                if (labels.some(l => DONE_RX.test(l))) return { confirmed: true, blocked: false };
              }
            }
            return { confirmed: false, blocked: false };
          }

          (async () => {
            try {
              const startTs = Date.now();
              while (Date.now() - startTs < 25000) {
                if (isActionBlocked()) {
                  chrome.runtime.sendMessage({ type: 'followed', ok: false, confirmed: false, blocked: true, diag: collectInstaDiagnostics() });
                  return;
                }
                if (isLoginGate() && !scan()) {
                  chrome.runtime.sendMessage({ type: 'followed', ok: false, confirmed: false, loginRequired: true, diag: collectInstaDiagnostics() });
                  return;
                }
                if (isPageUnavailable()) {
                  chrome.runtime.sendMessage({ type: 'followed', ok: false, confirmed: false, unavailable: true, diag: collectInstaDiagnostics() });
                  return;
                }
                dismissBlockingPopups();
                const hit = scan();
                if (hit) {
                  if (hit.done) {
                    await sleep(400);
                    chrome.runtime.sendMessage({ type: 'followed', ok: true, confirmed: true, already: true });
                    return;
                  }
                  performClick(hit.el);
                  let status = await waitForConfirmedDone(hit.el, 5500);
                  if (status.blocked) {
                    chrome.runtime.sendMessage({ type: 'followed', ok: false, confirmed: false, blocked: true, diag: collectInstaDiagnostics() });
                    return;
                  }
                  if (!status.confirmed) {
                    dismissBlockingPopups();
                    const retryHit = scan();
                    if (retryHit && retryHit.done) {
                      status = { confirmed: true, blocked: false };
                    } else if (retryHit && !retryHit.done) {
                      performClick(retryHit.el);
                      status = await waitForConfirmedDone(retryHit.el, 5000);
                    }
                  }
                  if (status.blocked) {
                    chrome.runtime.sendMessage({ type: 'followed', ok: false, confirmed: false, blocked: true, diag: collectInstaDiagnostics() });
                    return;
                  }
                  if (status.confirmed) {
                    chrome.runtime.sendMessage({ type: 'followed', ok: true, confirmed: true, already: false });
                  } else {
                    chrome.runtime.sendMessage({ type: 'followed', ok: false, confirmed: false, reason: 'not_confirmed', diag: collectInstaDiagnostics() });
                  }
                  return;
                }
                await sleep(550);
              }
              chrome.runtime.sendMessage({ type: 'followed', ok: false, confirmed: false, reason: 'timeout', diag: collectInstaDiagnostics() });
            } finally {
              window.__kestrelInstaBusy = false;
            }
          })();
        })();
    """.trimIndent()

    val popupHtml: String = """
        <!DOCTYPE html>
        <html lang="fr">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <title>Ando BOT</title>
          <link rel="stylesheet" href="popup.css">
        </head>
        <body>
          <div class="shell">
            <header class="topbar">
              <div class="brand">
                <div class="logo">AB</div>
                <div>
                  <div class="title-row">
                    <h1>Ando BOT</h1>
                    <span class="ver">v1.9</span>
                  </div>
                  <div id="site-info" class="site-sub">Cible : chargement…</div>
                </div>
              </div>
              <span id="status-badge" class="pill off"><i class="dot"></i>ARRÊTÉ</span>
            </header>

            <section class="kpis">
              <div class="kpi"><span class="k-val ok" id="st-done">0</span><span class="k-lbl">Validées</span></div>
              <div class="kpi"><span class="k-val warn" id="st-skip">0</span><span class="k-lbl">Prises</span></div>
              <div class="kpi"><span class="k-val err" id="st-bugs">0</span><span class="k-lbl">Bugs</span></div>
              <div class="kpi"><span class="k-val info" id="st-rate">—</span><span class="k-lbl">Succès</span></div>
            </section>

            <div id="diag-banner" class="diag-banner clean">
              <span class="diag-tag">DIAGNOSTIC</span>
              <span id="diag-text">Aucun blocage détecté pour le moment.</span>
            </div>

            <section class="card controls">
              <div class="field">
                <label for="resume">Mode de reprise</label>
                <select id="resume">
                  <option value="">Automatique (anti-saut + abo OK)</option>
                  <option value="row">Ligne / ouverture</option>
                  <option value="start">Après Commencer</option>
                  <option value="ready">Après le lien</option>
                  <option value="verify">Après vérification</option>
                  <option value="next">Avant suivante</option>
                </select>
              </div>
              <div class="toggles">
                <label class="switch-row"><input type="checkbox" id="never" checked><span>Mode continu (reprise auto)</span></label>
                <label class="switch-row"><input type="checkbox" id="screenOff" checked><span>Écran éteint + sans image</span></label>
                <label class="switch-row"><input type="checkbox" id="notifMode" checked><span>Notification live (logs + panel intégré)</span></label>
              </div>
              <div class="action-bar">
                <button id="go" class="btn btn-primary">▶ Démarrer</button>
                <button id="stop" class="btn btn-danger">■ Stop</button>
                <button id="snap" class="btn btn-ghost" title="Capturer les notes et boutons visibles">◎ Capturer</button>
              </div>
              <div class="quick-tools">
                <button id="pin-widget" class="btn btn-secondary">📲 Ajouter le Widget sur l’écran</button>
              </div>
            </section>

            <nav class="tabs">
              <button class="tab active" data-tab="log">Journal</button>
              <button class="tab" data-tab="bugs">Analyse (<span id="tab-bug-count">0</span>)</button>
              <button class="tab" data-tab="export">Export</button>
            </nav>

            <section id="pane-log" class="pane active">
              <pre id="log" class="console"></pre>
            </section>

            <section id="pane-bugs" class="pane">
              <div id="causes-box" class="causes-box"></div>
              <div id="bug-list" class="bug-list"></div>
            </section>

            <section id="pane-export" class="pane">
              <div class="export-card">
                <div class="export-desc">Exporte toutes les erreurs, les notes affichées par les pages et l’état des boutons pour diagnostiquer et améliorer Ando BOT.</div>
                <div class="export-grid">
                  <button id="exp-json" class="btn btn-accent">Exporter JSON</button>
                  <button id="exp-txt" class="btn btn-secondary">Exporter TXT</button>
                </div>
                <div class="export-grid">
                  <button id="dump" class="btn btn-ghost">Comportement (.json)</button>
                  <button id="clear-bugs" class="btn btn-outline-danger">Vider historique</button>
                </div>
                <div id="export-status" class="export-status"></div>
              </div>
            </section>
          </div>
          <script src="popup.js"></script>
        </body>
        </html>
    """.trimIndent()

    val popupCss: String = """
        * { box-sizing: border-box; }
        body {
          margin: 0;
          padding: 0;
          width: 100%;
          font: 12.5px/1.4 system-ui, -apple-system, Segoe UI, Roboto, sans-serif;
          background: #090d16;
          color: #e5e7eb;
        }
        .shell { padding: 12px; display: flex; flex-direction: column; gap: 9px; }
        .topbar { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
        .brand { display: flex; align-items: center; gap: 9px; min-width: 0; flex: 1; }
        .logo {
          width: 32px; height: 32px; border-radius: 9px; flex-shrink: 0;
          background: linear-gradient(135deg, #10b981, #0ea5e9);
          color: #03131a; font-weight: 800; font-size: 13px;
          display: flex; align-items: center; justify-content: center;
          box-shadow: 0 2px 10px rgba(16, 185, 129, 0.25);
        }
        .title-row { display: flex; align-items: center; gap: 6px; }
        h1 { margin: 0; font-size: 14.5px; font-weight: 700; color: #f9fafb; letter-spacing: 0.2px; }
        .ver { font-size: 10px; font-weight: 700; color: #38bdf8; background: rgba(56, 189, 248, 0.12); padding: 1px 6px; border-radius: 99px; border: 1px solid rgba(56, 189, 248, 0.25); }
        .site-sub { font-size: 11px; color: #9ca3af; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
        .pill {
          display: inline-flex; align-items: center; gap: 5px; flex-shrink: 0;
          font-size: 10px; font-weight: 700; letter-spacing: 0.5px;
          padding: 4px 9px; border-radius: 99px; border: 1px solid transparent;
        }
        .pill .dot { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
        .pill.on { background: rgba(16, 185, 129, 0.14); color: #34d399; border-color: rgba(16, 185, 129, 0.35); }
        .pill.off { background: #111827; color: #9ca3af; border-color: #1f2937; }

        .kpis { display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px; }
        .kpi {
          background: #111827; border: 1px solid #1f2937; border-radius: 9px;
          padding: 6px 4px; text-align: center;
        }
        .k-val { display: block; font-size: 14px; font-weight: 700; font-variant-numeric: tabular-nums; }
        .k-val.ok { color: #34d399; }
        .k-val.warn { color: #fbbf24; }
        .k-val.err { color: #f87171; }
        .k-val.info { color: #38bdf8; }
        .k-lbl { font-size: 10px; color: #9ca3af; }

        .diag-banner {
          display: flex; align-items: flex-start; gap: 7px;
          padding: 7px 9px; border-radius: 8px; font-size: 11px;
          border: 1px solid #1f2937; background: #111827;
        }
        .diag-banner.alert { border-color: rgba(245, 158, 11, 0.4); background: rgba(245, 158, 11, 0.08); color: #fde68a; }
        .diag-banner.clean { border-color: rgba(16, 185, 129, 0.28); background: rgba(16, 185, 129, 0.07); color: #a7f3d0; }
        .diag-tag {
          font-size: 9px; font-weight: 800; padding: 2px 5px; border-radius: 4px;
          background: rgba(255,255,255,0.1); flex-shrink: 0; margin-top: 1px;
        }

        .card { background: #111827; border: 1px solid #1f2937; border-radius: 10px; padding: 9px; }
        .field label { display: block; font-size: 11px; font-weight: 600; color: #9ca3af; margin-bottom: 4px; }
        select {
          width: 100%; padding: 6px 8px; border-radius: 7px;
          background: #0b1220; color: #f3f4f6; border: 1px solid #263244; font-size: 12px;
        }
        .toggles { display: flex; flex-direction: column; gap: 5px; margin: 8px 0; }
        .switch-row { display: flex; align-items: center; gap: 7px; font-size: 11.5px; color: #d1d5db; cursor: pointer; }
        .switch-row input { accent-color: #10b981; margin: 0; }

        .action-bar { display: grid; grid-template-columns: 1.2fr 0.9fr 1fr; gap: 6px; }
        .quick-tools { margin-top: 6px; display: grid; grid-template-columns: 1fr; }
        .btn {
          padding: 8px 6px; border-radius: 8px; font-size: 11.5px; font-weight: 700;
          cursor: pointer; border: 1px solid #263244; background: #182234; color: #e5e7eb;
          transition: opacity 0.15s;
        }
        .btn:active { opacity: 0.8; }
        .btn-primary { background: linear-gradient(135deg, #10b981, #059669); color: #022c22; border: none; }
        .btn-danger { background: linear-gradient(135deg, #ef4444, #dc2626); color: #fff; border: none; }
        .btn-accent { background: linear-gradient(135deg, #0ea5e9, #2563eb); color: #fff; border: none; }
        .btn-secondary { background: #1e293b; color: #f8fafc; border-color: #334155; }
        .btn-ghost { background: #0b1220; color: #cbd5e1; }
        .btn-outline-danger { background: rgba(239, 68, 68, 0.08); color: #fca5a5; border-color: rgba(239, 68, 68, 0.35); }

        .tabs { display: grid; grid-template-columns: repeat(3, 1fr); gap: 4px; background: #111827; padding: 3px; border-radius: 9px; border: 1px solid #1f2937; }
        .tab {
          background: transparent; border: none; color: #9ca3af; font-size: 11px; font-weight: 600;
          padding: 6px 4px; border-radius: 7px; cursor: pointer;
        }
        .tab.active { background: #1e293b; color: #f9fafb; }

        .pane { display: none; }
        .pane.active { display: block; }
        .console {
          background: #050811; color: #6ee7b7; border: 1px solid #1f2937; border-radius: 9px;
          font: 11px/1.4 ui-monospace, SFMono-Regular, Menlo, monospace;
          height: 145px; overflow: auto; padding: 8px; margin: 0; white-space: pre-wrap;
        }
        .causes-box { display: flex; flex-wrap: wrap; gap: 5px; margin-bottom: 6px; }
        .cause-chip {
          font-size: 10.5px; padding: 3px 7px; border-radius: 6px;
          background: rgba(248, 113, 113, 0.12); color: #fca5a5; border: 1px solid rgba(248, 113, 113, 0.28);
        }
        .bug-list { max-height: 120px; overflow: auto; display: flex; flex-direction: column; gap: 6px; }
        .bug-item {
          background: #0b1220; border: 1px solid #1f2937; border-radius: 8px; padding: 7px 8px; font-size: 11px;
        }
        .bug-head { display: flex; justify-content: space-between; font-weight: 700; color: #fbbf24; margin-bottom: 2px; }
        .bug-notes { color: #93c5fd; font-size: 10.5px; margin-top: 3px; word-break: break-word; }
        .bug-empty { color: #6b7280; font-size: 11px; text-align: center; padding: 16px 8px; }

        .export-card { background: #111827; border: 1px solid #1f2937; border-radius: 9px; padding: 10px; display: flex; flex-direction: column; gap: 8px; }
        .export-desc { font-size: 11px; color: #9ca3af; }
        .export-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 6px; }
        .export-status { font-size: 11px; color: #34d399; min-height: 15px; }
    """.trimIndent()

    val popupJs: String = """
        const logEl = document.getElementById('log');
        const siteInfoEl = document.getElementById('site-info');
        const badgeEl = document.getElementById('status-badge');
        const doneEl = document.getElementById('st-done');
        const skipEl = document.getElementById('st-skip');
        const bugsEl = document.getElementById('st-bugs');
        const rateEl = document.getElementById('st-rate');
        const tabBugCountEl = document.getElementById('tab-bug-count');
        const diagBannerEl = document.getElementById('diag-banner');
        const diagTextEl = document.getElementById('diag-text');
        const causesBoxEl = document.getElementById('causes-box');
        const bugListEl = document.getElementById('bug-list');
        const exportStatusEl = document.getElementById('export-status');
        const neverEl = document.getElementById('never');
        const screenOffEl = document.getElementById('screenOff');
        const notifModeEl = document.getElementById('notifMode');
        const resumeEl = document.getElementById('resume');

        document.querySelectorAll('.tab').forEach((btn) => {
          btn.onclick = () => {
            document.querySelectorAll('.tab').forEach(t => t.classList.remove('active'));
            document.querySelectorAll('.pane').forEach(p => p.classList.remove('active'));
            btn.classList.add('active');
            const target = document.getElementById('pane-' + btn.dataset.tab);
            if (target) target.classList.add('active');
          };
        });

        function escapeHtml(s) {
          return String(s || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
        }

        function syncNativeNotifMode(enabled) {
          try {
            if (window.KestrelPanelBridge && window.KestrelPanelBridge.setAndoBotNotifMode) {
              window.KestrelPanelBridge.setAndoBotNotifMode(Boolean(enabled));
            }
          } catch {}
        }

        function renderState() {
          chrome.storage.local.get([
            'logs', 'running', 'stats', 'pendingOpts', 'bugReports', 'bugSummary', 'lastExport', 'activeTask'
          ], (data = {}) => {
            const logs = Array.isArray(data.logs) ? data.logs : [];
            logEl.textContent = logs.map(l => `[${'$'}{new Date(l.t).toLocaleTimeString()}] ${'$'}{l.text}`).join('\n');
            logEl.scrollTop = logEl.scrollHeight;

            const isRunning = !!data.running;
            badgeEl.innerHTML = `<i class="dot"></i>${'$'}{isRunning ? 'ACTIF' : 'ARRÊTÉ'}`;
            badgeEl.className = 'pill ' + (isRunning ? 'on' : 'off');

            const st = data.stats || {};
            const reports = Array.isArray(data.bugReports) ? data.bugReports : [];
            const done = Number(st.done || 0);
            const skip = Number(st.skipped || 0);
            const bugsCount = reports.length;
            doneEl.textContent = String(done);
            skipEl.textContent = String(skip);
            bugsEl.textContent = String(bugsCount);
            tabBugCountEl.textContent = String(bugsCount);
            const totalAttempts = done + bugsCount;
            rateEl.textContent = totalAttempts > 0 ? Math.round((done * 100) / totalAttempts) + '%' : '—';

            if (data.pendingOpts) {
              if (typeof data.pendingOpts.neverStop === 'boolean') neverEl.checked = data.pendingOpts.neverStop;
              if (typeof data.pendingOpts.screenOff === 'boolean') screenOffEl.checked = data.pendingOpts.screenOff;
              if (typeof data.pendingOpts.notifMode === 'boolean') notifModeEl.checked = data.pendingOpts.notifMode;
            }

            const summary = data.bugSummary || {};
            const lastBug = summary.lastBug || (reports.length ? reports[reports.length - 1] : null);
            if (lastBug) {
              diagBannerEl.className = 'diag-banner alert';
              const firstNote = (lastBug.pageNotes && lastBug.pageNotes[0])
                ? ` • Note : "${'$'}{lastBug.pageNotes[0].slice(0, 80)}"`
                : '';
              diagTextEl.textContent = `${'$'}{lastBug.code} : ${'$'}{lastBug.message}${'$'}{firstNote}`;
            } else {
              diagBannerEl.className = 'diag-banner clean';
              diagTextEl.textContent = (data.activeTask && data.activeTask.url)
                ? 'Tâche verrouillée en cours : ' + data.activeTask.url
                : 'Aucun blocage détecté pour le moment.';
            }

            const topCauses = Array.isArray(summary.topCauses) ? summary.topCauses : [];
            causesBoxEl.innerHTML = topCauses.map(c =>
              `<span class="cause-chip">${'$'}{escapeHtml(c.code)} ×${'$'}{c.count}</span>`
            ).join('');

            if (reports.length === 0) {
              bugListEl.innerHTML = '<div class="bug-empty">Aucun bug enregistré. Utilise « Capturer » ou lance le bot pour analyser la page.</div>';
            } else {
              bugListEl.innerHTML = reports.slice(-15).reverse().map(b => {
                const notes = (b.pageNotes && b.pageNotes.length)
                  ? `<div class="bug-notes">Notes page : ${'$'}{escapeHtml(b.pageNotes.slice(0, 2).join(' | '))}</div>`
                  : (b.instaDiag && b.instaDiag.buttonsSeen && b.instaDiag.buttonsSeen.length
                    ? `<div class="bug-notes">Boutons IG : ${'$'}{escapeHtml(b.instaDiag.buttonsSeen.slice(0, 5).join(', '))}</div>`
                    : '');
                return `<div class="bug-item">
                  <div class="bug-head"><span>${'$'}{escapeHtml(b.code)}</span><span>${'$'}{escapeHtml(b.time || '')}</span></div>
                  <div>${'$'}{escapeHtml(b.hint || b.message)}</div>
                  ${'$'}{notes}
                </div>`;
              }).join('');
            }

            if (data.lastExport && data.lastExport.filename) {
              exportStatusEl.textContent = `Dernier export : ${'$'}{data.lastExport.filename} (${'$'}{data.lastExport.count} bugs)`;
            }
          });
        }
        renderState();
        chrome.storage.onChanged.addListener((ch) => {
          if (ch.logs || ch.running || ch.stats || ch.pendingOpts || ch.bugReports || ch.bugSummary || ch.lastExport || ch.activeTask) {
            renderState();
          }
        });

        try {
          if (window.KestrelPanelBridge && window.KestrelPanelBridge.getAndoBotNotifMode) {
            notifModeEl.checked = Boolean(window.KestrelPanelBridge.getAndoBotNotifMode());
          }
        } catch {}

        notifModeEl.onchange = async () => {
          const enabled = Boolean(notifModeEl.checked);
          syncNativeNotifMode(enabled);
          try {
            const res = await chrome.storage.local.get('pendingOpts');
            const opts = Object.assign({}, (res && res.pendingOpts) ? res.pendingOpts : {}, { notifMode: enabled });
            await chrome.storage.local.set({ pendingOpts: opts });
          } catch {}
          diagTextEl.textContent = enabled
            ? 'Mode notification activé : logs + panel visibles sans ouvrir Kestrel.'
            : 'Mode notification masqué.';
        };

        chrome.tabs.query({ active: true, currentWindow: true }).then(([tab]) => {
          const url = (tab && tab.url) ? tab.url : 'Aucun site actif';
          siteInfoEl.textContent = 'Cible : ' + url;
        }).catch(() => {});

        document.getElementById('go').onclick = async () => {
          const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
          if (!tab) { alert("Aucun onglet actif trouvé."); return; }
          const screenOff = screenOffEl.checked;
          const notifMode = notifModeEl.checked;
          let host = 'tous sites';
          try { host = new URL(tab.url).hostname || 'pr.social'; } catch {}
          const opts = {
            neverStop: neverEl.checked,
            screenOff,
            notifMode,
            host,
            label: 'Ando BOT • ' + host,
            resumeFrom: resumeEl.value || null
          };
          if (window.KestrelPanelBridge && window.KestrelPanelBridge.setExtensionKeepAlive) {
            window.KestrelPanelBridge.setExtensionKeepAlive(Boolean(screenOff), screenOff ? opts.label : '');
          }
          syncNativeNotifMode(notifMode);
          await chrome.storage.local.set({
            pendingStartTab: tab.id,
            pendingOpts: opts,
            logs: [],
            running: true
          });
          chrome.alarms.create('startNow', { when: Date.now() + 80 });
          try { await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ['content-pr.js'] }); } catch {}
        };

        document.getElementById('stop').onclick = async () => {
          if (window.KestrelPanelBridge && window.KestrelPanelBridge.setExtensionKeepAlive) {
            window.KestrelPanelBridge.setExtensionKeepAlive(false, '');
          }
          await chrome.storage.local.set({ running: false });
          chrome.alarms.create('stopNow', { when: Date.now() + 50 });
        };

        document.getElementById('snap').onclick = async () => {
          exportStatusEl.textContent = 'Capture des notes de la page…';
          try {
            await chrome.runtime.sendMessage({ type: 'captureSnapshot' });
          } catch {
            chrome.alarms.create('captureSnapshot', { when: Date.now() + 40 });
          }
        };

        document.getElementById('pin-widget').onclick = () => {
          let ok = false;
          try {
            if (window.KestrelPanelBridge && window.KestrelPanelBridge.pinAndoBotWidget) {
              ok = Boolean(window.KestrelPanelBridge.pinAndoBotWidget());
            }
          } catch {}
          diagTextEl.textContent = ok
            ? 'Demande d’ajout du Widget envoyée au lanceur du téléphone.'
            : 'Ajoute le widget « Ando BOT • Logs & Panel » depuis l’écran d’accueil Android.';
        };

        document.getElementById('exp-json').onclick = async () => {
          exportStatusEl.textContent = 'Génération du rapport JSON…';
          try {
            const r = await chrome.runtime.sendMessage({ type: 'exportBugs', format: 'json' });
            if (r && r.filename) exportStatusEl.textContent = 'Exporté : ' + r.filename;
          } catch {
            chrome.alarms.create('exportBugsJson', { when: Date.now() + 40 });
          }
        };

        document.getElementById('exp-txt').onclick = async () => {
          exportStatusEl.textContent = 'Génération du rapport TXT…';
          try {
            const r = await chrome.runtime.sendMessage({ type: 'exportBugs', format: 'txt' });
            if (r && r.filename) exportStatusEl.textContent = 'Exporté : ' + r.filename;
          } catch {
            chrome.alarms.create('exportBugsTxt', { when: Date.now() + 40 });
          }
        };

        document.getElementById('dump').onclick = async () => {
          chrome.alarms.create('dumpNow', { when: Date.now() + 60 });
        };

        document.getElementById('clear-bugs').onclick = async () => {
          try {
            await chrome.runtime.sendMessage({ type: 'clearBugs' });
            exportStatusEl.textContent = 'Historique vidé.';
          } catch {}
        };
    """.trimIndent()

    val readmeMd: String = """
        # Ando BOT (v1.9)

        ## Mode Notification & Widget Écran
        - **Mode Notification (logs + panel intégré)** : affiche le journal en direct, les compteurs et les boutons **Démarrer / Stop / Capturer / Panel** directement dans la notification Android, même sans ouvrir l'application.
        - **Widget écran d'accueil** : widget interactif temps réel avec logs monospace et lancement direct.
        - Onglet **Analyse** & **Export** : diagnostic des blocages et export `.json` / `.txt`.
    """.trimIndent()
}
