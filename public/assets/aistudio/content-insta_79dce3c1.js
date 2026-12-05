(() => {
  const sleep = (ms) => new Promise(r => setTimeout(r, ms));
  const FOLLOW = ['Follow', 'Suivre'];
  const DONE = ['Following', 'Abonné', 'Abonné(e)'];

  function scan() {
    for (const el of document.querySelectorAll('button, div[role="button"], div._ap3a')) {
      const t = el.textContent.trim();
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