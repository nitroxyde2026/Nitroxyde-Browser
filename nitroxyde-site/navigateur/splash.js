// Écran de démarrage (src/splash.html) : petite fenêtre avec le logo qui tourne pendant que le navigateur se prépare.
// Il vérifie aussi la connexion : si elle est lente ou absente, l'écran passe en animation « recherche du réseau »,
// réessaie tout seul et propose « Ouvrir quand même ».
const { BrowserWindow, net, app } = require('electron');
const path = require('path');

const PROBE = 'https://www.nitroxyde.fr/version.json';   // le site Nitroxyde (déjà contacté pour les mises à jour)
const MIN_MS = 1500;      // un tour complet du logo, pas de clignotement si tout est instantané
const SLOW_MS = 1500;     // au-delà, la connexion est jugée lente
const RETRY_S = 4;        // hors ligne : nouvel essai toutes les 4 s
const MAX_OFF_MS = 30000; // hors ligne : le navigateur s'ouvre quand même après 30 s
const MAX_SLOW_MS = 12000;
const SLOW_SHOW_MS = 2600; // connexion lente : animation réseau visible au moins ce temps

let win = null, t0 = 0, done = false, revealFn = null, net0 = 'probing', userQuit = true;

function send(o) { if (win && !win.isDestroyed()) win.webContents.executeJavaScript(`window.nx&&nx.set(${JSON.stringify(o)})`).catch(() => {}); }

/** État de la connexion : 'ok', 'slow' (réponse lente ou délai dépassé) ou 'off' (aucun réseau) */
async function probe(timeout = 4000) {
  if (!net.isOnline()) return 'off';
  const ctl = new AbortController(), timer = setTimeout(() => ctl.abort(), timeout), start = Date.now();
  try {
    await net.fetch(PROBE + '?ping=' + start, { method: 'HEAD', signal: ctl.signal, cache: 'no-store' });
    return Date.now() - start > SLOW_MS ? 'slow' : 'ok';
  } catch {
    return ctl.signal.aborted ? 'slow' : 'off';
  } finally { clearTimeout(timer); }
}

/** Ouvre l'écran de démarrage ; la promesse se résout dès qu'il est affiché (le reste du démarrage peut alors bloquer) */
exports.open = (show = true) => new Promise(resolve => {
if (!show || process.argv.includes('--no-splash')) return resolve();
  t0 = Date.now();
  setTimeout(resolve, 1500);   // sécurité
  win = new BrowserWindow({
    width: 360, height: 380, center: true, frame: false, resizable: false, maximizable: false, fullscreenable: false,
    show: false, backgroundColor: '#07080b', title: 'Nitroxyde Browser', icon: path.join(__dirname, 'src', 'icon.png'),
    webPreferences: { sandbox: true, contextIsolation: true, spellcheck: false },
  });
  win.once('ready-to-show', () => { if (!done) win.show(); setTimeout(resolve, 80); });   // une image affichée, puis on continue
  win.loadFile(path.join(__dirname, 'src', 'splash.html'), { query: { v: app.getVersion() } });
  win.webContents.on('page-title-updated', (e, t) => { e.preventDefault(); if (t === 'open') finish(); });
  win.webContents.on('before-input-event', (e, i) => { if (i.type === 'keyDown' && i.key === 'Escape' && net0 !== 'ok' && net0 !== 'probing') finish(); });
  win.on('closed', () => { win = null; if (!done && userQuit) app.quit(); });   // fermer l'écran de démarrage = quitter
});

/**
 * Attend que le navigateur soit prêt (promesse `ready`) et que la connexion le permette, puis appelle reveal().
 * `activeContents()` renvoie la page de l'onglet actif : en connexion lente, on attend qu'elle ait fini de charger.
 */
exports.until = (ready, activeContents, reveal) => {
  revealFn = reveal;
  if (!win) { ready.then(reveal); return; }
  let mainReady = false, slowSince = 0, offSince = 0, holdUntil = 0;
  ready.then(() => {
    mainReady = true;
    if (net0 === 'ok' || net0 === 'probing') send({ mode: 'load', status: 'Chargement des onglets' });
    else if (net0 === 'slow') send({ mode: 'slow', status: 'Connexion lente', detail: 'Tes onglets chargent, encore un instant…' });
    check();
  });

  const pageLoaded = () => { const wc = activeContents(); return !wc || wc.isDestroyed() || (!wc.isLoading() && !!wc.getURL()); };
  const check = () => {
    if (done) return;
    const now = Date.now();
    if (now < holdUntil) return;
    if (net0 === 'ok' && mainReady && now - t0 >= MIN_MS) return finish();
    // connexion lente : l'onglet actif doit avoir chargé (et l'animation réseau a eu le temps d'être vue)
    if (net0 === 'slow' && mainReady && now - slowSince > SLOW_SHOW_MS && (pageLoaded() || now - slowSince > MAX_SLOW_MS)) return finish();
    if (net0 === 'off' && now - offSince > MAX_OFF_MS && mainReady) return finish();
  };
  const tick = setInterval(() => { if (done) clearInterval(tick); else check(); }, 200);

  // Première vérification ; si elle traîne plus de 1,2 s, l'écran annonce déjà une connexion lente
  const slowHint = setTimeout(() => { if (net0 === 'probing') { net0 = 'slow'; slowSince = Date.now(); send({ mode: 'slow', status: 'Connexion lente', detail: 'Le réseau met du temps à répondre…' }); } }, 1200);
  const run = async () => {
    const r = await probe();
    clearTimeout(slowHint);
    if (done) return;
    if (r === 'ok') {
      const was = net0; net0 = 'ok';
      if (was === 'off') {   // connexion retrouvée : bref état « vert » puis ouverture
        send({ mode: 'ok', status: 'Connexion rétablie', detail: 'C’est reparti !' });
        holdUntil = Date.now() + 1100;
      } else if (was === 'slow') send({ mode: 'load', status: mainReady ? 'Chargement des onglets' : 'Démarrage' });   // fausse alerte : réponse juste un peu tardive
      check();
    } else if (r === 'slow') {
      if (net0 !== 'slow') { net0 = 'slow'; slowSince = Date.now(); }
      send({ mode: 'slow', status: 'Connexion lente', detail: mainReady ? 'Tes onglets chargent, encore un instant…' : 'Le réseau met du temps à répondre…' });
      check();
    } else {
      if (net0 !== 'off') { net0 = 'off'; offSince = Date.now(); }
      send({ mode: 'off', status: 'Pas de connexion internet', detail: 'Vérifie ton Wi-Fi ou ton câble.', retryIn: RETRY_S });
      setTimeout(() => { if (!done) run(); }, RETRY_S * 1000 + 300);
    }
  };
  run();
};

function finish() {
  if (done) return;
  done = true;
  try { revealFn?.(); } catch {}
  if (!win || win.isDestroyed()) return;
  userQuit = false;
  win.webContents.executeJavaScript('window.nx&&nx.bye()').catch(() => {});
  setTimeout(() => { if (win && !win.isDestroyed()) win.destroy(); }, 260);
}
