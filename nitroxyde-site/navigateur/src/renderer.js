const $ = id => document.getElementById(id);
const els = new Map(), chips = new Map();
document.documentElement.dataset.os = nx.os;
document.querySelectorAll('[data-i]').forEach(b => b.prepend(nxIcon(b.dataset.i)));   // icônes de la barre

// Barre latérale : messageries, musique (4 sources), assistants (3 comptes) et outils. Vraies icônes récupérées auprès des sites.
const BRAND = { discord: '#5865F2', whatsapp: '#25D366', telegram: '#229ED9', ytmusic: '#FF0000', spotify: '#1DB954', deezer: '#A238FF', chatgpt: '#10A37F', gemini: '#4285F4', claude: '#D97757' };
const NAMES = { discord: 'Discord', whatsapp: 'WhatsApp', telegram: 'Telegram', ytmusic: 'YouTube Music', spotify: 'Spotify', deezer: 'Deezer', chatgpt: 'ChatGPT', gemini: 'Gemini', claude: 'Claude' };
const MUSIC = ['music', 'ytmusic', 'spotify', 'deezer'], AIS = ['chatgpt', 'gemini', 'claude'];
let svc = {}, headKey = '', lastMode, lastS, hudTimer = 0;

function glyph(id) {   // vraie icône du service, sinon pastille à ses couleurs
  const box = document.createElement('span');
  box.className = 'gl'; box.textContent = NAMES[id][0]; box.style.background = BRAND[id];
  if (svc[id]) {
    const im = document.createElement('img');
    im.alt = ''; im.src = svc[id]; im.onerror = () => im.remove();
    box.className = 'gl ok'; box.textContent = ''; box.style.background = ''; box.append(im);
  }
  return box;
}
// Messageries : leur vrai logo ; outils : icônes au trait du jeu de l'interface
const RAIL = [['discord'], ['whatsapp'], ['telegram'], ['-'], ['music', 'music', 'Musique (Nitroxyde, YouTube Music, Spotify, Deezer)'],
  ['ai', 'sparkle', 'Assistants avec ton compte (ChatGPT, Gemini, Claude)'], ['notes', 'notes', 'Notes'], ['calc', 'calc', 'Calculatrice'], ['translate', 'translate', 'Traduction'], ['downloads', 'download', 'Téléchargements']];
const tool = name => { const s = document.createElement('span'); s.className = 'gl tool'; s.append(nxIcon(name)); return s; };
function markRail(s) {
  const on = id => id === 'music' ? MUSIC.includes(s.side) : id === 'ai' ? AIS.includes(s.side) : id === s.side;
  $('rail').querySelectorAll('button[data-id]').forEach(b => b.classList.toggle('on', on(b.dataset.id)));
}
function buildRail() {
  const r = $('rail');
  r.replaceChildren();
  for (const [id, icon, label] of RAIL) {
    if (id === '-') { r.append(document.createElement('hr')); continue; }
    const b = document.createElement('button');
    b.dataset.id = id; b.title = label || NAMES[id];
    b.append(icon ? tool(icon) : glyph(id));
    b.onclick = () => nx.nav('side', id);
    r.append(b);
  }
  const pip = document.createElement('button');
  pip.className = 'pip'; pip.append(tool('pip')); pip.title = 'Mini lecteur vidéo (Alt+P)'; pip.onclick = () => nx.nav('pip');
  r.append(pip);
  if (lastS) markRail(lastS);
}
const SHORT = { music: 'Nitroxyde', ytmusic: 'YT Music' };
function drawHead(s) {   // bandeau des sources (musique ou assistants) au-dessus du panneau
  const grp = MUSIC.includes(s.side) ? MUSIC : AIS.includes(s.side) ? AIS : null;
  $('sidehead').hidden = !grp;
  if (!grp) { headKey = ''; return; }
  const k = grp.join() + s.side + Object.values(svc).filter(Boolean).length;
  if (k === headKey) return;
  headKey = k;
  $('sidehead').replaceChildren(...grp.map(id => {
    const b = document.createElement('button');
    b.className = id === s.side ? 'on' : '';
    b.append(id === 'music' ? tool('music') : glyph(id), document.createTextNode(SHORT[id] || NAMES[id]));
    b.onclick = () => nx.nav('sideSet', id);
    return b;
  }));
}
function hud(on) {   // mode Gaming : CPU et RAM du navigateur en direct dans la barre (texte seul, chiffres à largeur fixe)
  clearInterval(hudTimer);
  $('hud').hidden = !on;
  if (!on) return;
  const ram = mo => mo >= 1024 ? (mo / 1024).toFixed(1).replace('.', ',') + ' Go' : mo + ' Mo';
  const upd = async () => {
    if (document.hidden) return;   // fenêtre réduite : pas de mesure inutile
    const p = await nx.nav('perf').catch(() => null);
    if (!p) return;
    $('hcpu').textContent = `CPU ${p.cpu} %`; $('hram').textContent = `RAM ${ram(p.ram)}`;
    $('hud').dataset.load = p.cpu >= 60 ? 'hi' : p.cpu >= 30 ? 'mid' : '';
  };
  upd(); hudTimer = setInterval(upd, 2000);
}
async function loadSvc() { svc = await nx.nav('svcIcons'); buildRail(); headKey = ''; if (lastS) drawHead(lastS); }
buildRail(); loadSvc(); setTimeout(loadSvc, 6000); setTimeout(loadSvc, 20000);
nx.onExtra(n => document.documentElement.style.setProperty('--extra', n + 'px'));

// Panneau latéral redimensionnable : la poignée se place au bord du panneau, le glisser change sa largeur
nx.onSideW(w => { document.documentElement.style.setProperty('--sidew', w + 'px'); $('grip').hidden = !w; });
{
  const g = $('grip');
  let raf = 0, nextW = 0;
  g.onpointerdown = e => {
    e.preventDefault(); g.setPointerCapture(e.pointerId); g.classList.add('on');
    const right = document.documentElement.dataset.rail === 'right';
    g.onpointermove = ev => {
      nextW = right ? innerWidth - ev.clientX - 48 - 3 : ev.clientX - 48 - 3;
      if (!raf) raf = requestAnimationFrame(() => { raf = 0; nx.nav('sideW', nextW); });
    };
  };
  g.onpointerup = g.onpointercancel = () => { g.onpointermove = null; g.classList.remove('on'); };
  g.ondblclick = () => nx.nav('sideW', 'reset');
}

function mk(t) {
  const el = document.createElement('div');
  el.className = 'tab new';
  el.innerHTML = '<img hidden alt=""><span class="t"></span><i class="au" hidden></i><b class="x">×</b>';
  setTimeout(() => el.classList.remove('new'), 300);
  el.onclick = e => { const c = e.target.classList; if (c.contains('x')) collapse(el); nx.nav(c.contains('x') ? 'close' : c.contains('au') ? 'mute' : 'activate', t.id); };
  el.onauxclick = e => { if (e.button === 1) nx.nav('close', t.id); };
  el.oncontextmenu = e => { e.preventDefault(); nx.nav('tabMenu', t.id); };
  el.onmouseenter = async () => {   // mémoire estimée de l'onglet (infobulle native)
    const name = el.querySelector('.t').textContent;
    if (lastMode !== 'gaming') { el.title = name; return; }   // CPU et RAM : seulement en mode Gaming
    const mb = await nx.nav('ram', t.id);
    el.title = mb === null ? name + '\nEn veille : mémoire libérée' : mb < 0 ? name : `${name}\nMémoire ≈ ${mb} Mo`;
  };
  return el;
}

nx.onState(s => {
  const seen = new Set(), order = [];
  let last = null;
  for (const t of s.tabs) {
    const g = t.group && s.groups.find(x => x.id === t.group);
    if (g && t.group !== last) {
      let c = chips.get(g.id);
      if (!c) { c = document.createElement('div'); c.className = 'grp'; c.onclick = () => nx.nav('groupMenu', g.id); chips.set(g.id, c); }
      c.textContent = g.name; c.style.setProperty('--c', g.color);
      order.push(c);
    }
    last = t.group;
    seen.add(t.id);
    let el = els.get(t.id);
    if (!el) { el = mk(t); els.set(t.id, el); }
    el.classList.toggle('on', t.id === s.active);
    el.classList.toggle('zzz', t.sleeping);
    el.classList.toggle('priv', !!t.priv);
    el.classList.toggle('pin', !!t.pinned);
    if (g) { el.dataset.g = '1'; el.style.setProperty('--c', g.color); } else delete el.dataset.g;
    el.querySelector('.t').textContent = t.title;
    const au = el.querySelector('.au');
    au.hidden = !(t.audible || t.muted);
    if (au.dataset.m !== String(!!t.muted)) { au.dataset.m = String(!!t.muted); au.replaceChildren(nxIcon(t.muted ? 'mute' : 'speaker')); au.title = t.muted ? 'Rétablir le son' : 'Couper le son de l’onglet'; }
    const img = el.querySelector('img');
    if (t.icon && img.src !== t.icon) img.src = t.icon;
    img.hidden = !t.icon;
    el.dataset.l = (t.title[0] || '•').toUpperCase();
    if (t.id === s.active) {
      $('load').classList.toggle('on', !!t.loading);
      $('sc').textContent = t.blocked || '';
      $('shield').classList.toggle('on', t.blocked > 0);
      if (document.activeElement !== $('url')) $('url').value = t.url;
    }
    order.push(el);
  }
  for (const [id, el] of els) {
    if (!seen.has(id)) { els.delete(id); collapse(el); }
  }
  for (const [id, c] of chips) if (!s.groups.some(x => x.id === id)) { chips.delete(id); c.remove(); }
  const plus = $('plus'), cur = [...$('tabs').children].filter(n => n !== plus && !n.classList.contains('out'));
  if (cur.length !== order.length || cur.some((n, i) => n !== order[i])) for (const n of order) $('tabs').insertBefore(n, plus);
  const vp = s.vpn || {};   // bouton VPN : allumé + pays quand la protection est active
  $('vpn').classList.toggle('on', !!vp.on);
  $('vcc').textContent = vp.on ? vp.cc || (vp.app ? 'APP' : 'ON') : 'VPN';
  $('vpn').title = vp.on ? 'VPN actif (Alt+V)' : 'VPN désactivé (Alt+V)';
  $('back').disabled = !s.back;
  $('fwd').disabled = !s.fwd;
  $('star').classList.toggle('on', !!s.star);
  $('star').title = s.star ? 'Retirer des favoris (Ctrl+D)' : 'Ajouter aux favoris (Ctrl+D)';
  lastS = s; markRail(s); drawHead(s);
  if (s.mode !== lastMode) { lastMode = s.mode; hud(s.mode === 'gaming'); }
});

// Recherche dans la page
const q = $('q');
const find = (fwd = true, next = false) => nx.nav('find', { text: q.value, fwd, next });
nx.onFind(m => {
  if (m === 'open') { $('find').hidden = false; q.focus(); q.select(); }
  else if (m === 'close') $('find').hidden = true;
  else $('cnt').textContent = q.value ? `${m.n}/${m.total}` : '';
});
q.oninput = () => find();
q.onkeydown = e => {
  if (e.key === 'Enter') find(!e.shiftKey, true);
  if (e.key === 'Escape') nx.nav('findclose');
};
$('fp').onclick = () => find(false, true);
$('fn').onclick = () => find(true, true);
$('fx').onclick = () => nx.nav('findclose');

$('plus').onclick = () => nx.nav('new');
$('back').onclick = () => nx.nav('back');
$('fwd').onclick = () => nx.nav('forward');
$('rl').onclick = () => nx.nav('reload');
$('home').onclick = () => nx.nav('home');
$('star').onclick = () => nx.nav('star');
$('menu').onclick = () => nx.nav('menu');
$('vpn').onclick = () => nx.nav('vpn');
$('shield').onclick = () => nx.nav('shield');
$('ai').onclick = () => nx.nav('ai');
// Barre d'adresse : suggestions du moteur sous le champ (comme Chrome), ↑ ↓ pour choisir, Entrée pour lancer
let sugT = 0, typed = '';
const urlRect = () => { const r = $('url').getBoundingClientRect(); return { x: r.left, y: r.top, w: r.width, h: r.height }; };
$('url').oninput = e => {
  typed = e.target.value;
  clearTimeout(sugT);
  sugT = setTimeout(() => nx.nav('sug', { q: typed, rect: urlRect() }), 80);
};
$('url').onkeydown = async e => {
  if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
    e.preventDefault();
    const v = await nx.nav('sugMove', e.key === 'ArrowDown' ? 1 : -1);
    if (v != null) { $('url').value = v; $('url').setSelectionRange(v.length, v.length); }
  } else if (e.key === 'Escape') nx.nav('sugHide');
  else if (e.key === 'Enter' && e.target.value.trim()) { clearTimeout(sugT); nx.nav('go', e.target.value); e.target.blur(); }
};
$('url').addEventListener('blur', () => setTimeout(() => nx.nav('sugHide'), 200));
nx.onUrlBlur(() => $('url').blur());
nx.onFocusUrl(() => { $('url').focus(); $('url').select(); });

// Thème et suggestions d'adresses
nx.onTheme(skin);

// Musique de fond : la page de l'interface vit toute la session, elle joue la piste choisie
// Repli d'un onglet fermé : largeur → 0 en 180 ms (les voisins glissent), puis retrait
function collapse(el) {
  if (el.classList.contains('out')) return;
  const vertical = /left|right/.test(document.documentElement.dataset.pos || '');
  if (vertical) el.style.maxHeight = el.offsetHeight + 'px'; else el.style.maxWidth = el.offsetWidth + 'px';
  el.style.pointerEvents = 'none';
  el.getBoundingClientRect();
  el.classList.add('out');
  setTimeout(() => el.remove(), 200);
}
// ---- Musique de fond : lecture avec fondus, spectre en direct, touches multimédia ----
// La page de l'interface vit toute la session : c'est elle qui joue la piste choisie.
const bgm = $('bgm'), root = document.documentElement;
let M = { vol: 0.3 }, fadeRaf = 0, gen = 0;

// Volume amené en douceur vers la cible (courbe ease-out), puis action éventuelle
// (minuterie plutôt qu'animation : elle continue quand la fenêtre est réduite, une pause par les touches multimédia aboutit donc toujours)
function fadeTo(target, ms, done) {
  clearInterval(fadeRaf);
  const from = bgm.volume, t0 = Date.now();
  const step = () => {
    const k = Math.min(1, (Date.now() - t0) / ms), e = 1 - (1 - k) ** 3;
    bgm.volume = Math.max(0, Math.min(1, from + (target - from) * e));
    if (k >= 1) { clearInterval(fadeRaf); done?.(); }
  };
  fadeRaf = setInterval(step, 16);
  step();
}

nx.onMusic(m => {
  const g = ++gen, change = m.src && bgm.dataset.src !== m.src, wasPlaying = !bgm.paused;
  M = m;
  bgm.loop = m.loop;
  $('music').classList.toggle('on', !!m.on);
  $('music').title = (m.title ? `${m.title}${m.artist ? ' — ' + m.artist : ''}\n` : '') + 'Clic : lecteur · clic droit : menu rapide · Alt+M';
  const start = () => {
    if (g !== gen) return;
    if (change) { bgm.dataset.src = m.src; bgm.src = m.src; bgm.volume = 0; }
    if (m.on && m.src) { if (bgm.paused) bgm.volume = 0; bgm.play().then(() => g === gen && fadeTo(m.vol, change ? 900 : 700)).catch(() => {}); }
    else bgm.pause();
  };
  if (change && wasPlaying) fadeTo(0, 350, start);        // changement de piste : fondu enchaîné
  else if (!m.on && wasPlaying) fadeTo(0, 400, () => g === gen && bgm.pause());   // pause : fondu de sortie
  else if (m.on && wasPlaying && !change) fadeTo(m.vol, 250);       // simple changement de volume
  else start();
  setMeta(m);
});
bgm.onended = () => nx.nav('musicNext');
$('music').onclick = () => nx.nav('musicPanel');
$('music').onauxclick = e => { if (e.button === 1) nx.nav('musicToggle'); };   // clic molette : pause rapide
$('music').oncontextmenu = e => { e.preventDefault(); nx.nav('music'); };
nx.onSeek(t => { if (isFinite(bgm.duration)) bgm.currentTime = Math.min(t, bgm.duration - 0.2); pulse(true); });

// Touches multimédia du clavier, casque Bluetooth et panneau multimédia de Windows
function setMeta(m) {
  if (!('mediaSession' in navigator)) return;
  try {
    // (pas de pochette : Chromium n'accepte pas d'image en file:// pour les contrôles multimédias)
    navigator.mediaSession.metadata = m.title ? new MediaMetadata({ title: m.title, artist: m.artist || (m.special ? 'Thème ' + m.special : 'Nitroxyde'), album: 'Nitroxyde Navigation' }) : null;
    navigator.mediaSession.playbackState = m.on ? 'playing' : 'paused';
  } catch {}
}
if ('mediaSession' in navigator) {
  const ms = navigator.mediaSession, on = (a, fn) => { try { ms.setActionHandler(a, fn); } catch {} };
  on('play', () => nx.nav('musicSet', true));
  on('pause', () => nx.nav('musicSet', false));
  on('nexttrack', () => nx.nav('musicNext'));
  on('previoustrack', () => nx.nav('musicPrev'));
  on('seekto', d => { if (isFinite(bgm.duration)) bgm.currentTime = d.seekTime; });
}

// ---- Spectre : analyse de la piste en cours (copie du flux, le son lui-même n'est pas modifié) ----
// 16 bandes + basses / médiums / aigus, envoyés ~30 fois par seconde : le disque, le nouvel onglet et le lecteur s'animent avec.
let actx, an, srcNode, bins, beatRaf = 0, lastSent = 0, bassAvg = 0.2, kick = 0;
function hookAnalyser() {
  try {
    actx ??= new AudioContext();
    if (!an) { an = actx.createAnalyser(); an.fftSize = 512; an.smoothingTimeConstant = 0.72; bins = new Uint8Array(an.frequencyBinCount); }
    const st = bgm.captureStream();
    if (!st.getAudioTracks().length) return;
    srcNode?.disconnect();
    srcNode = actx.createMediaStreamSource(st);
    srcNode.connect(an);   // pas vers la sortie : le son sort déjà par l'élément <audio>
    actx.resume().catch(() => {});
  } catch {}
}
const EDGES = [1, 2, 3, 4, 6, 8, 11, 15, 20, 27, 36, 48, 64, 85, 112, 150, 200];   // bandes réparties de façon logarithmique
function pulse(force) {
  const now = Date.now();
  if (!force && now - lastSent < 32) return;
  lastSent = now;
  const playing = !bgm.paused && M.react !== false && !!an;
  const bands = new Array(16).fill(0);
  if (playing) {
    an.getByteFrequencyData(bins);
    for (let i = 0; i < 16; i++) { let s = 0; for (let k = EDGES[i]; k < EDGES[i + 1]; k++) s += bins[k]; bands[i] = s / (EDGES[i + 1] - EDGES[i]) / 255; }
  }
  const bass = (bands[0] + bands[1] + bands[2] + bands[3]) / 4, mid = (bands[5] + bands[6] + bands[7] + bands[8]) / 4, high = (bands[11] + bands[12] + bands[13]) / 3;
  bassAvg = bassAvg * 0.96 + bass * 0.04;
  kick = Math.max(kick * 0.82, bass > bassAvg * 1.18 && bass > 0.35 ? Math.min(1, (bass - bassAvg) * 3.2) : 0);   // coup de grosse caisse détecté
  const d = { bands: bands.map(x => Math.round(x * 100) / 100), bass: +bass.toFixed(3), mid: +mid.toFixed(3), high: +high.toFixed(3), kick: +kick.toFixed(3),
    t: +bgm.currentTime.toFixed(2), dur: isFinite(bgm.duration) ? +bgm.duration.toFixed(2) : 0, playing: !bgm.paused, vol: M.vol, title: M.title || '', artist: M.artist || '' };
  // variables CSS du disque : réécrites seulement si elles changent visiblement (moins de recalculs de style)
  if (Math.abs(d.bass - lastB) > .015 || (d.bass === 0) !== (lastB === 0)) { lastB = d.bass; root.style.setProperty('--beat', d.bass.toFixed(2)); }
  if (Math.abs(d.kick - lastK) > .03 || (d.kick === 0) !== (lastK === 0)) { lastK = d.kick; root.style.setProperty('--kick', d.kick.toFixed(2)); }
  if (beatWant || force) nx.beat(d);   // envoyé seulement si le nouvel onglet ou le lecteur est affiché
}
let beatWant = false, lastB = -1, lastK = -1;
nx.onBeatWant(w => { beatWant = !!w; if (w) pulse(true); });
function beatLoop() { pulse(); beatRaf = bgm.paused ? 0 : requestAnimationFrame(beatLoop); }
bgm.addEventListener('playing', () => { hookAnalyser(); if (!beatRaf) beatRaf = requestAnimationFrame(beatLoop); });
bgm.addEventListener('pause', () => { cancelAnimationFrame(beatRaf); beatRaf = 0; kick = 0; setTimeout(() => pulse(true), 40); });
bgm.addEventListener('emptied', () => pulse(true));
