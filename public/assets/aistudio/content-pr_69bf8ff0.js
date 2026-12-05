(() => {
  if (window.__prLoaded) return;
  window.__prLoaded = true;

  const sleep = (ms) => new Promise(r => setTimeout(r, ms));
  const find = (sel, text) =>
    [...document.querySelectorAll(sel)].find(el => !text || el.textContent.includes(text));

  const nextBtn  = () => document.querySelector('[data-go="next"]');
  const startBtn = () =>
    document.querySelector('[data-go="start"], button.btn-p[data-go="start"]') ||
    [...document.querySelectorAll('button.btn-p')].find(b => /commencer/i.test(b.textContent));
  const verifyBtn = () =>
    document.querySelector('[data-go="verify"]') ||
    [...document.querySelectorAll('button.btn-p')].find(b => /v[ée]rifier/i.test(b.textContent));

  function isTaken() {
    const b = document.querySelector('.note.warn b');
    if (b && /places sont prises/i.test(b.textContent)) return true;
    const note = document.querySelector('.note.warn');
    if (note && /places sont prises/i.test(note.textContent)) return true;
    return /places sont prises/i.test(document.body.textContent);
  }

  // Étape courante déduite du DOM, pour savoir où on en est réellement
  function currentStep() {
    if (isTaken()) return 'taken';
    if (verifyBtn()) return 'verify';
    if (startBtn()) return 'start';
    if (document.querySelector('a.qb[data-go="do-open"]')) return 'ready';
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
        // force le déroulé jusqu'à l'étape demandée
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

        // on est peut-être déjà au bon endroit (reprise)
        if (msg.from && currentStep() === msg.from) {
          return sendResponse({ ok: true, step: msg.from });
        }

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

        const s = await waitFor(startBtn, 13000);
        if (!s) return sendResponse({ ok: false, reason: 'no_start', step: currentStep() });
        s.click();
        await sleep(1200);

        const qb = document.querySelector('a.qb[data-go="do-open"]');
        return sendResponse({ ok: true, url: qb ? qb.href : null, step: currentStep() });
      }

      if (msg.type === 'pr:verify') {
        const b = await waitFor(verifyBtn, 15000);
        if (!b) return sendResponse({ ok: false, step: currentStep() });
        b.click();
        await sleep(3500);
        return sendResponse({ ok: true, step: currentStep() });
      }

      if (msg.type === 'pr:nextTask') {
        const n = await waitFor(nextBtn, 10000);
        if (!n) return sendResponse({ ok: false, step: currentStep() });
        n.click();
        await sleep(1200);
        return sendResponse({ ok: true, step: currentStep() });
      }
    })();
    return true;
  });
})();