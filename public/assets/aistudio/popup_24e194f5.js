const logEl = document.getElementById('log');

function renderLogs() {
  chrome.storage.local.get('logs', ({ logs = [] }) => {
    logEl.textContent = logs.map(l => `[${new Date(l.t).toLocaleTimeString()}] ${l.text}`).join('\n');
    logEl.scrollTop = logEl.scrollHeight;
  });
}
renderLogs();
chrome.storage.onChanged.addListener((ch) => { if (ch.logs) renderLogs(); });

document.getElementById('go').onclick = async () => {
  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  if (!tab || !tab.url.includes('pr.social')) { alert("Ouvre une page pr.social d'abord."); return; }
  const opts = {
    neverStop: document.getElementById('never').checked,
    resumeFrom: document.getElementById('resume').value || null
  };
  await chrome.storage.local.set({ pendingStartTab: tab.id, pendingOpts: opts, logs: [], running: true });
  chrome.alarms.create('startNow', { when: Date.now() + 100 });
  try { await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ['content-pr.js'] }); } catch {}
};

document.getElementById('stop').onclick = async () => {
  await chrome.storage.local.set({ running: false });
  chrome.alarms.create('stopNow', { when: Date.now() + 100 });
};

document.getElementById('dump').onclick = async () => {
  chrome.alarms.create('dumpNow', { when: Date.now() + 100 });
};