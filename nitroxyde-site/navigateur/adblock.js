const { app, session, net, ipcMain } = require('electron');
const fs = require('fs');
const path = require('path');
const store = require('./store');

// Moteur Ghostery (listes EasyList, EasyPrivacy, uBlock) : blocage réseau + masquage des éléments de pub.
// Tant qu'il n'est pas chargé (premier lancement : téléchargement des listes), la liste intégrée de main.js protège déjà.
//
// Important : Electron n'accepte qu'UN écouteur onBeforeRequest par session. On n'utilise donc pas
// enableBlockingInSession (qui remplaçait celui de main.js — HTTPS automatique et nettoyage des liens perdus —
// et plantait à la 2ᵉ session) : main.js garde la main et interroge le moteur via exports.request().
let blocker = null, api, applied = [], hooked = false;
const preloads = new Map();
exports.init = a => { api = a; };
exports.active = () => !!blocker;
const sessions = () => api.partitions.map(p => session.fromPartition(p));
const on = () => !!blocker && store.get('settings').adblock;

exports.start = async () => {
  try {
    const { ElectronBlocker } = require('@ghostery/adblocker-electron');
    // Option « bandeaux de cookies » : listes complètes (pubs, traceurs, bandeaux cookies et nuisances)
    const full = store.get('settings').cookieBanners !== false;
    const cache = path.join(app.getPath('userData'), full ? 'adblock-full.bin' : 'adblock-engine.bin');
    try { if (Date.now() - fs.statSync(cache).mtimeMs > 7 * 864e5) fs.unlinkSync(cache); } catch {}   // listes renouvelées chaque semaine
    blocker = await ElectronBlocker[full ? 'fromPrebuiltFull' : 'fromPrebuiltAdsAndTracking']((...a) => net.fetch(...a), {
      path: cache, read: fs.promises.readFile, write: fs.promises.writeFile,
    });
    blocker.on('request-blocked', req => { api.count('ads'); api.blockedOn(req.tabId); });
    exports.allow(store.get('settings').allow);
    hook();
    exports.toggle(store.get('settings').adblock);
  } catch (err) { console.error('[bloqueur] moteur avancé indisponible :', err.message); blocker = null; }
};

// Écouteurs posés une seule fois ; ils vérifient à chaque appel si le bloqueur est actif
function hook() {
  if (hooked) return;
  hooked = true;
  if (blocker.config.loadCosmeticFilters) {
    ipcMain.handle('@ghostery/adblocker/inject-cosmetic-filters', (e, url, msg) => (on() ? blocker.onInjectCosmeticFilters(e, url, msg) : undefined));
    ipcMain.handle('@ghostery/adblocker/is-mutation-observer-enabled', e => (on() ? blocker.onIsMutationObserverEnabled(e) : false));
  }
  // En-têtes CSP ajoutés par certaines règles (aucun autre module n'écoute onHeadersReceived)
  for (const s of sessions()) s.webRequest.onHeadersReceived({ urls: ['<all_urls>'] }, (d, cb) => (on() ? blocker.onHeadersReceived(d, cb) : cb({})));
}

// Appelé par main.js pour chaque requête : { cancel } ou { redirectURL } si le moteur bloque, sinon null
exports.request = d => {
  if (!on()) return null;
  let out = null;
  try { blocker.onBeforeRequest(d, r => { if (r && (r.cancel || r.redirectURL)) out = r; }); } catch {}
  return out;
};

// Masquage des éléments (script injecté dans les pages) : activé ou retiré selon le réglage
exports.toggle = enable => {
  if (!blocker || !blocker.config.loadCosmeticFilters) return;
  let file;
  try { file = path.resolve(require.resolve('@ghostery/adblocker-electron-preload')); } catch { return; }
  for (const s of sessions()) {
    try {
      if (enable && !preloads.has(s)) preloads.set(s, s.registerPreloadScript({ type: 'frame', filePath: file }));
      else if (!enable && preloads.has(s)) { s.unregisterPreloadScript(preloads.get(s)); preloads.delete(s); }
    } catch {}
  }
};

// Sites où le bloqueur est désactivé (règle d'exception uBlock : @@||site^$document)
exports.allow = hosts => {
  if (!blocker) return;
  const rules = hosts.map(h => `@@||${h}^$document`);
  try {
    blocker.updateFromDiff({ added: rules.filter(r => !applied.includes(r)), removed: applied.filter(r => !rules.includes(r)) });
    applied = rules;
  } catch {}
};
