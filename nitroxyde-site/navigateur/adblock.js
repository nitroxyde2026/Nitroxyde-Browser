const { app, session, net, ipcMain, webContents } = require('electron');
const { Worker } = require('worker_threads');
const fs = require('fs');
const path = require('path');
const store = require('./store');

// Bloqueur : moteur Ghostery nourri par les listes officielles d'uBlock Origin, EasyList, Liste FR et AdGuard, prises à la source
// et renouvelées chaque jour. Quatre niveaux : requêtes réseau, scripts neutralisés avant ceux du site, éléments masqués, pop-ups.
// Tant qu'il n'est pas prêt (tout premier lancement), la liste intégrée de main.js protège déjà.
//
// Electron n'accepte qu'UN écouteur onBeforeRequest par session : main.js garde la main et interroge exports.request().
const U = 'https://ublockorigin.github.io/', G = 'https://raw.githubusercontent.com/ghostery/adblocker/master/packages/adblocker/assets/ublock-origin/';
const LISTS = {
  'ublock-filtres': U + 'uAssetsCDN/filters/filters.min.txt',
  'ublock-correctifs': U + 'uAssetsCDN/filters/quick-fixes.min.txt',
  'ublock-vie-privee': U + 'uAssetsCDN/filters/privacy.min.txt',
  'ublock-sites-pieges': U + 'uAssetsCDN/filters/badware.min.txt',
  'ublock-reparations': U + 'uAssetsCDN/filters/unbreak.min.txt',
  'easylist': 'https://easylist.to/easylist/easylist.txt',
  'easyprivacy': 'https://easylist.to/easylist/easyprivacy.txt',
  'liste-fr': 'https://easylist-downloads.adblockplus.org/liste_fr.txt',
  'adguard-fr': 'https://filters.adtidy.org/extension/ublock/filters/16.txt',
  'peter-lowe': 'https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext',
  'hagezi': 'https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/adblock/light.txt',   // 100 000 domaines de régies et de traceurs (version légère : ne casse pas les sites)
};
// Option « bandeaux de cookies et pop-ups gênants »
const EXTRA = {
  'cookies-easylist': U + 'uAssets/thirdparties/easylist-cookies.txt',
  'cookies-ublock': U + 'uAssets/filters/annoyances-cookies.txt',
  'nuisances-ublock': U + 'uAssets/filters/annoyances-others.txt',
};
const DAY = 864e5;

let engine = null, popups = null, api, lib, info = { rules: 0, date: 0 }, busy = null, hooked = false;
const preloads = new Map(), gestures = new Map();
const set = () => store.get('settings');
const sessions = () => api.partitions.map(p => session.fromPartition(p));
const dir = () => path.join(app.getPath('userData'), 'filtres');
const hostOf = u => { try { const x = new URL(u); return /^https?:$/.test(x.protocol) ? x.hostname.replace(/^www\./, '') : ''; } catch { return ''; } };
exports.init = a => { api = a; };
exports.active = () => !!engine;
exports.info = () => ({ engine: !!engine, ...info, busy: !!busy });

// Bloqueur coupé sur ce site (bouclier) : le site et ses sous-domaines
const allowed = url => { const h = hostOf(url); return !!h && set().allow.some(a => h === a || h.endsWith('.' + a)); };
const topUrl = id => { try { return webContents.fromId(id)?.getURL() || ''; } catch { return ''; } };
exports.off = d => !set().adblock || allowed(topUrl(d.webContentsId));
exports.allow = () => {};   // la liste des exceptions est relue à chaque requête

// ---------------- Listes et moteur ----------------
const names = () => Object.entries(set().cookieBanners !== false ? { ...LISTS, ...EXTRA } : LISTS);
async function download(url, file, ok) {
  const r = await net.fetch(url, { signal: AbortSignal.timeout(45000), cache: 'no-cache' });
  const t = r.ok ? await r.text() : '';
  if (!ok(t)) throw new Error('réponse inattendue ' + r.status);
  await fs.promises.writeFile(file + '.tmp', t); await fs.promises.rename(file + '.tmp', file);
}
const compile = data => new Promise((ok, ko) => {
  const w = new Worker(path.join(__dirname, 'adblock-build.js'), { workerData: { nx: true, ...data } });
  w.once('message', m => (m.ok ? ok(m.ok) : ko(new Error(m.err)))); w.once('error', ko); w.once('exit', () => ko(new Error('construction interrompue')));
});
async function load() {
  const { FiltersEngine } = lib, { ENV } = require('./adblock-build');
  const [a, b] = await Promise.all(['moteur.bin', 'popups.bin'].map(f => fs.promises.readFile(path.join(dir(), f))));
  const e = FiltersEngine.deserialize(new Uint8Array(a)), p = FiltersEngine.deserialize(new Uint8Array(b));
  e.updateEnv(ENV);
  engine = e; popups = p;
}
// Télécharge ce qui a changé ; une liste indisponible garde sa copie précédente
exports.update = () => busy ||= (async () => {
  try {
    fs.mkdirSync(dir(), { recursive: true });
    const want = names(), file = n => path.join(dir(), n + '.txt'), res = path.join(dir(), 'scripts.json');
    await Promise.all([...want.map(([n, u]) => download(u, file(n), t => t.length > 1000 && !/^\s*</.test(t)).catch(e => console.error('[bloqueur]', n, e.message))),
      download(G + 'resources.json', res, t => t.length > 10000 && t.trim()[0] === '{').catch(e => console.error('[bloqueur] scripts', e.message))]);
    const lists = want.map(([n]) => file(n)).filter(f => fs.existsSync(f));
    if (lists.length < 4 || !fs.existsSync(res)) throw new Error('listes indisponibles');
    const r = await compile({ lists, resources: res, out: dir() });
    info = { ...r, lists: lists.length, date: Date.now(), full: set().cookieBanners !== false };
    fs.writeFileSync(path.join(dir(), 'infos.json'), JSON.stringify(info));
    await load();
    return true;
  } catch (e) { console.error('[bloqueur] mise à jour impossible :', e.message); return false; } finally { busy = null; }
})();
const stale = () => Date.now() - info.date > DAY || info.full !== (set().cookieBanners !== false);

exports.start = async () => {
  try { lib = require('@ghostery/adblocker'); } catch (e) { return console.error('[bloqueur] moteur absent :', e.message); }
  hook();
  exports.toggle(set().adblock);
  try { info = JSON.parse(fs.readFileSync(path.join(dir(), 'infos.json'), 'utf8')); await load(); } catch { info = { rules: 0, date: 0 }; }
  for (const f of ['adblock-full.bin', 'adblock-engine.bin']) fs.rm(path.join(app.getPath('userData'), f), { force: true }, () => {});   // ancien moteur
  if (stale()) await exports.update();
  setInterval(() => { if (stale() && net.isOnline()) exports.update(); }, 6e5).unref?.();
};

// ---------------- Réseau ----------------
// Page d'où part la requête : le cadre lui-même, car beaucoup de sites masquent le « referrer » et faussaient les règles par site
function source(d) {
  try { const f = d.resourceType === 'subFrame' ? d.frame?.parent : d.frame; if (f?.url && /^https?:/.test(f.url)) return f.url; } catch {}
  return d.referrer || topUrl(d.webContentsId);
}
const req = d => lib.Request.fromRawDetails({ requestId: String(d.id), tabId: d.webContentsId, url: d.url, type: d.resourceType || 'other', sourceUrl: source(d) });

// Appelé par main.js pour chaque requête : { cancel } ou { redirectURL }, sinon null
exports.request = d => {
  if (!engine || d.resourceType === 'mainFrame' || !/^(https?|wss?):/.test(d.url)) return null;
  try {
    const { match, redirect, rewrite } = engine.match(req(d));
    if (!match && !redirect) return rewrite?.url && rewrite.url !== d.url && d.method === 'GET' ? { redirectURL: rewrite.url } : null;
    api.count('ads'); api.blockedOn(d.webContentsId);
    return redirect ? { redirectURL: redirect.dataUrl } : { cancel: true };
  } catch { return null; }
};

// ---------------- Pages : scripts neutralisés et éléments masqués ----------------
let extLib;
// Chaque script a sa propre portée (sinon leurs fonctions communes s'écrasent entre elles et la page plante), mais tous partagent
// les mêmes fonctions d'origine du navigateur. Un script en échec n'empêche pas les autres, et rien n'est visible depuis le site.
const HEAD = /^if \(typeof scriptletGlobals === 'undefined'\) \{ var scriptletGlobals = \{\}; \};?/;
const bundle = L => L.length ? `(()=>{const scriptletGlobals={},nxDec=a=>{try{return decodeURIComponent(a)}catch{return a}};${L.map(s =>
  `try{(()=>{${s.replace(HEAD, '').replace(/\(a\) => decodeURIComponent\(a\)(?=\)\)\s*;?\s*$)/, 'nxDec')}\n})()}catch{}`).join('\n')}})()` : '';
function cosmetics(url, dom) {
  const h = lib.Request.fromRawDetails({ url, type: 'mainFrame' }), first = !dom;
  const r = engine.getCosmeticsFilters({ url, hostname: h.hostname, domain: h.domain, classes: dom?.classes, ids: dom?.ids, hrefs: dom?.hrefs,
    getBaseRules: first, getInjectionRules: first, getExtendedRules: first, getRulesFromHostname: first, getRulesFromDOM: !first });
  if (!r.active) return null;
  let ext = '';
  if (r.extended.length) {   // sélecteurs avancés d'uBlock (:has-text, :upward, :remove…) : exécutés dans un monde isolé de la page
    extLib ??= fs.readFileSync(path.join(path.dirname(require.resolve('@ghostery/adblocker-extended-selectors')), '..', 'adblocker.umd.min.js'), 'utf8').replace(/\/\/# sourceMappingURL.*$/m, '');
    ext = `${extLib};(${EXT})(globalThis.adblocker,${JSON.stringify(r.extended)})`;
  }
  return { css: r.styles, js: bundle(r.scripts), ext };
}
const EXT = `(A, L) => {
  let tm = 0, last = 0;
  const run = () => {
    tm = 0; last = Date.now();
    for (const x of L) try {
      for (const e of A.querySelectorAll(document.documentElement, x.ast)) {
        if (x.directive) A.handlePseudoDirective(e, x.directive);
 else if (x.attribute && !e.hasAttribute(x.attribute)) e.setAttribute(x.attribute, '');
      }
    } catch {}
  };
  const soon = () => { if (!tm) tm = setTimeout(run, Math.max(60, 350 - (Date.now() - last))); };
  const go = () => { run(); new MutationObserver(soon).observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'id', 'style'] }); };
  if (document.readyState === 'loading') addEventListener('DOMContentLoaded', go, { once: true }); else go();
}`;
const ours = e => { try { return api.partitions.some(p => session.fromPartition(p) === e.sender.session); } catch { return false; } };
function hook() {
  if (hooked) return;
  hooked = true;
  const ready = (e, url) => engine && set().adblock && ours(e) && /^https?:/.test(url) && !allowed(e.sender.getURL() || url) && !allowed(url);
  // Réponse immédiate (synchrone) : les scripts sont en place avant la première ligne de code du site
  ipcMain.on('ab-page', (e, url) => { let r = null; try { url = String(url); if (ready(e, url)) r = cosmetics(url); } catch {} e.returnValue = r; });
  ipcMain.handle('ab-dom', (e, url, dom) => { try { url = String(url); return ready(e, url) ? cosmetics(url, dom)?.css || '' : ''; } catch { return ''; } });
  ipcMain.on('ab-geste', e => gesture(e.sender.id));
  // En-têtes CSP ajoutés par certaines règles (aucun autre module n'écoute onHeadersReceived)
  for (const s of sessions()) s.webRequest.onHeadersReceived({ urls: ['http://*/*', 'https://*/*'] }, (d, cb) => {
    try {
      if (engine && (d.resourceType === 'mainFrame' || d.resourceType === 'subFrame') && !exports.off(d) && !allowed(d.url)) {
        const csp = engine.getCSPDirectives(req(d));
        if (csp) {
          const H = d.responseHeaders || {}, k = Object.keys(H).find(x => x.toLowerCase() === 'content-security-policy');
   return cb({ responseHeaders: { ...H, [k || 'content-security-policy']: [...(k ? H[k] : []), csp] } });
 }
      }
    } catch {}
    cb({});
  });
}
exports.toggle = enable => {
  for (const s of sessions()) {
    try {
      if (enable && !preloads.has(s)) preloads.set(s, s.registerPreloadScript({ type: 'frame', filePath: path.join(__dirname, 'adblock-page.js') }));
      else if (!enable && preloads.has(s)) { s.unregisterPreloadScript(preloads.get(s)); preloads.delete(s); }
    } catch {}
  }
};

// ---------------- Pop-ups ----------------
// Même règle que Chrome : un clic donne droit à UNE fenêtre, pendant 5 s
function gesture(id) { const g = gestures.get(id); if (!g || Date.now() - g.t > 150) gestures.set(id, { t: Date.now(), used: false }); }
exports.watch = wc => {
  const id = wc.id;
  wc.on('input-event', (_, i) => { if (['mouseDown', 'rawKeyDown', 'keyDown', 'touchStart', 'gestureTap'].includes(i.type)) gesture(id); });
  wc.once('destroyed', () => gestures.delete(id));
};
// '' : autorisée ; 'pub' : régie connue ; 'geste' : fenêtre ouverte sans clic
exports.popup = (wc, url) => {
  const page = wc.getURL();
  if (!set().adblock || set().popups === false || !/^https?:/.test(page) || allowed(page)) return '';
  try {
    if (popups && /^https?:/.test(url)) {
      const { match } = popups.match(lib.Request.fromRawDetails({ url, type: 'mainFrame', sourceUrl: page }));
      if (match) { api.count('ads'); api.blockedOn(wc.id); return 'pub'; }
    }
  } catch {}
  const g = gestures.get(wc.id);
  if (!g || g.used || Date.now() - g.t > 5000) { api.count('ads'); api.blockedOn(wc.id); return 'geste'; }
  g.used = true;
  return '';
};
