const sleep = (ms) => new Promise(r => setTimeout(r, ms));

let running = false;
let prTabId = null;
let instaTabId = null;
let keepAlive = null;
let neverStop = false;
let resumeFrom = null;
let behaviour = [];
let recording = false;

function startKeepAlive() {
  if (keepAlive) return;
  keepAlive = setInterval(() => chrome.runtime.getPlatformInfo(() => {}), 20000);
}
function stopKeepAlive() {
  if (keepAlive) { clearInterval(keepAlive); keepAlive = null; }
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

// --- capture comportementale ---
const SKIP = /\.(png|jpg|jpeg|gif|webp|woff2?|ttf|svg|css)(\?|$)/i;

chrome.webRequest.onBeforeRequest.addListener(
  (d) => {
    if (!recording) return;
    if (SKIP.test(d.url)) return;
    if (!/^https:\/\/(pr\.social|.*\.instagram\.com)/.test(d.url)) return;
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
  { urls: ['https://pr.social/*', 'https://*.instagram.com/*'] },
  ['requestBody', 'extraHeaders']
);

async function dumpBehaviour() {
  const cookies = await chrome.cookies.getAll({ domain: 'pr.social' });
  const igCookies = await chrome.cookies.getAll({ domain: 'instagram.com' });
  const payload = {
    generatedAt: new Date().toISOString(),
    userAgent: navigator.userAgent,
    prCookies: cookies,
    instaCookies: igCookies,
    requests: behaviour
  };
  const blob = 'data:application/json;charset=utf-8,' + encodeURIComponent(JSON.stringify(payload, null, 2));
  await chrome.downloads.download({ url: blob, filename: 'behaviour.json', saveAs: true });
  log('behaviour.json exporté (' + behaviour.length + ' requêtes)');
}

async function ensurePrTab(tabId) {
  prTabId = tabId;
  const tab = await chrome.tabs.get(prTabId);
  if (!tab.url || !tab.url.includes('net=instagram')) {
    await chrome.tabs.update(prTabId, { url: 'https://pr.social/tasks?net=instagram', active: false });
    await sleep(3500);
  }
  await inject(prTabId, 'content-pr.js');
  await sleep(800);
}

async function loopOnce() {
  const st = await send(prTabId, { type: 'pr:state' });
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
  if (needFollow && start.url) {
    const insta = await chrome.tabs.create({ url: start.url, active: false });
    instaTabId = insta.id;
    try {
      await sleep(2500);
      await inject(instaTabId, 'content-insta.js');
      const ok = await new Promise((resolve) => {
        const t = setTimeout(() => resolve(false), 30000);
        const l = (m) => { if (m.type === 'followed') { clearTimeout(t); chrome.runtime.onMessage.removeListener(l); resolve(true); } };
        chrome.runtime.onMessage.addListener(l);
      });
      log(ok ? 'Follow OK' : 'Follow introuvable');
    } finally {
      try { await chrome.tabs.remove(instaTabId); } catch {}
      await sleep(2000);
    }
  }

  const ver = await send(prTabId, { type: 'pr:verify' });
  log(ver && ver.ok ? 'Vérifié' : 'Vérif échouée');

  await sleep(1500);
  const nx = await send(prTabId, { type: 'pr:nextTask' });
  if (!nx || !nx.ok) { log('Plus de suivante'); return 'retry'; }
  await sleep(2000);
  return 'ok';
}

async function mainLoop(tabId) {
  await ensurePrTab(tabId);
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
      resumeFrom = pendingOpts.resumeFrom || null;
      recording = true;
      behaviour = [];
      startKeepAlive();
      mainLoop(pendingStartTab);
    }
  }
  if (a.name === 'stopNow') { running = false; stopKeepAlive(); }
  if (a.name === 'dumpNow') { await dumpBehaviour(); }
});

chrome.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (msg.type === 'ping') { sendResponse({ ok: true }); return true; }
  if (msg.type === 'dump') { dumpBehaviour().then(() => sendResponse({ ok: true })); return true; }
  if (msg.type === 'start') {
    running = true; recording = true; behaviour = [];
    neverStop = !!msg.neverStop; resumeFrom = msg.resumeFrom || null;
    startKeepAlive();
    chrome.storage.local.set({ running: true, logs: [] });
    if (msg.tabId) mainLoop(msg.tabId);
    sendResponse({ ok: true });
  }
  if (msg.type === 'stop') { running = false; recording = false; stopKeepAlive(); chrome.storage.local.set({ running: false }); sendResponse({ ok: true }); }
  return true;
});