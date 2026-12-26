// Injecté au tout début de chaque page et de chaque cadre, dans un monde isolé : le site ne voit pas ce code.
const { ipcRenderer, webFrame } = require('electron');
if (/^https?:$/.test(location.protocol)) {
  const r = ipcRenderer.sendSync('ab-page', location.href);
  addEventListener('pointerdown', e => { if (e.isTrusted) ipcRenderer.send('ab-geste'); }, true);
  if (r) {
    const css = t => { if (t) try { webFrame.insertCSS(t, { cssOrigin: 'user' }); } catch {} };
    if (r.js) webFrame.executeJavaScript(r.js).catch(() => {});
    css(r.css);
    if (r.ext) webFrame.executeJavaScriptInIsolatedWorld(1207, [{ code: r.ext }]).catch(() => {});

    // Classes, identifiants et liens présents dans la page : seules les règles qui peuvent s'appliquer sont demandées
    const seen = { classes: new Set(), ids: new Set(), hrefs: new Set() };
    let queue = new Set(), tm = 0;
    const scan = roots => {
      const add = { classes: [], ids: [], hrefs: [] }, put = (k, v) => { if (v && !seen[k].has(v)) { seen[k].add(v); add[k].push(v); } };
      const one = e => { if (e.id) put('ids', String(e.id)); for (const c of e.classList || []) put('classes', c); const h = e.getAttribute('href'); if (h && h.length < 300) put('hrefs', h); };
      for (const x of roots) { if (x.nodeType !== 1) continue; one(x); for (const e of x.querySelectorAll('[id],[class],[href]')) one(e); }
      if (add.classes.length || add.ids.length || add.hrefs.length) ipcRenderer.invoke('ab-dom', location.href, add).then(css).catch(() => {});
    };
    const flush = () => { tm = 0; const q = [...queue]; queue = new Set(); scan(q); };
    const start = () => {
      scan([document.documentElement]);
      new MutationObserver(ms => {
 for (const m of ms) if (m.type === 'attributes') queue.add(m.target); else for (const n of m.addedNodes) if (n.nodeType === 1) queue.add(n);
        if (queue.size && !tm) tm = setTimeout(flush, 40);
      }).observe(document.documentElement, { subtree: true, childList: true, attributes: true, attributeFilter: ['class', 'id'] });
    };
    if (document.readyState === 'loading') addEventListener('DOMContentLoaded', start, { once: true }); else start();
  }
}
