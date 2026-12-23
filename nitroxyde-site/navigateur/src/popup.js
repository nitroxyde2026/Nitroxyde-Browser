// Panneaux déroulants de la barre : menu ☰ et VPN
const $ = id => document.getElementById(id);
const h = (tag, props = {}, ...kids) => { const e = Object.assign(document.createElement(tag), props); e.append(...kids.filter(k => k != null && k !== false)); return e; };
const box = $('box');
let I = {}, K = {};
nxt(skin);
// Icônes au trait, sans couleur (suivent la couleur du thème)
const svg = d => `<svg viewBox="0 0 24 24">${d}</svg>`;
const ICONS = {
  history: svg('<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>'),
  star: svg('<path d="m12 3.5 2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z"/>'),
  down: svg('<path d="M12 4v11m-4.5-4.5L12 15l4.5-4.5M5 19.5h14"/>'),
  key: svg('<circle cx="8" cy="15" r="4"/><path d="m10.9 12.1 8.6-8.6m-3 3 2.5 2.5m-5-.5 2 2"/>'),
  full: svg('<path d="M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5"/>'),
  shield: svg('<path d="M12 2.8 4.5 5.6v5.6c0 4.6 3.1 8.6 7.5 10 4.4-1.4 7.5-5.4 7.5-10V5.6z"/>'),
};

const kbd = id => { const c = K[id]; return c ? h('kbd', { textContent: c.replace(/Shift/g, 'Maj').replace('Escape', 'Échap').replace('ArrowLeft', '←').replace('ArrowRight', '→') }) : null; };
const item = (icon, label, fn, id, extra) => h('button', { className: 'it', onclick: fn }, h('span', { className: 'l', textContent: label }), extra || kbd(id));
const act = (icon, label, id) => item(icon, label, () => nxm.call('act', id), id);
const call = (cmd, arg) => nxm.call(cmd, arg);
const fit = () => requestAnimationFrame(() => nxm.call('size', box.scrollHeight + 8));

let view = '';
nxm.onOpen((kind, info) => {
  document.body.dataset.kind = kind; view = kind; stopViz();
  if (kind === 'suggest') return suggestView(info);
  I = info; K = info.keys || {}; if (kind === 'music') MU = info.music;
  (kind === 'vpn' ? vpnView : kind === 'music' ? musicView : menuView)(); fit();
});

// ---------------- Suggestions de la barre d'adresse ----------------
const ICO = {
  search: '<circle cx="10.5" cy="10.5" r="6"/><path d="m15 15 5 5"/>',
  history: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
  bookmark: '<path d="m12 3.5 2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z"/>',
  url: '<circle cx="12" cy="12" r="8.5"/><path d="M3.5 12h17M12 3.5c2.5 2.6 3.7 5.4 3.7 8.5s-1.2 5.9-3.7 8.5c-2.5-2.6-3.7-5.4-3.7-8.5s1.2-5.9 3.7-8.5"/>',
};
function suggestView({ items, sel, q }) {
  const low = q.toLowerCase();
  box.replaceChildren(...items.map((it, i) => {
    const row = h('div', { className: 'sg' + (i === sel ? ' on' : '') });
    row.innerHTML = `<svg viewBox="0 0 24 24">${ICO[it.type] || ICO.search}</svg>`;
    const t = h('span', { className: 'st' });
    if (it.type === 'search' && it.text.toLowerCase().startsWith(low) && it.text.length > q.length) t.append(it.text.slice(0, q.length), h('b', { textContent: it.text.slice(q.length) }));   // la suite proposée en gras, comme Google
    else t.textContent = it.text;
    row.append(t);
    if (it.type !== 'search') row.append(h('small', { textContent: it.url.replace(/^https?:\/\/(www\.)?/, '').slice(0, 60) }));
    if (it.type === 'history') row.append(h('i', { className: 'del', textContent: '✕', title: 'Retirer de l’historique', onmousedown: e => { e.stopPropagation(); e.preventDefault(); call('delHist', i); } }));
    row.onmousedown = e => { e.preventDefault(); call('pick', i); };
    return row;
  }));
  fit();
}

// ---------------- Menu ☰ ----------------
function menuView() {
  const web = I.web, zoomVal = h('span', { className: 'val', textContent: I.zoom + ' %' });
  const zoom = async d => { zoomVal.textContent = (await call('zoom', d)) + ' %'; };
  const lang = h('select', { title: 'Langue de traduction' }, ...I.langs.map(([v, n]) => h('option', { value: v, textContent: n, selected: v === I.lang })));
  const mode = h('div', { className: 'seg' }, ...[['normal', 'Basique'], ['gaming', 'Gaming']].map(([v, n]) =>
    h('button', { textContent: n, className: I.mode === v ? 'on' : '', onclick: async () => { I = { ...I, ...(await call('mode', v)) }; menuView(); } })));
  const net = h('select', { title: 'Débit maximal du navigateur', onchange: e => call('netLimit', +e.target.value) },
    ...[[0, 'Illimité'], [2, '2 Mbit/s'], [5, '5 Mbit/s'], [10, '10 Mbit/s'], [25, '25 Mbit/s'], [50, '50 Mbit/s'], [100, '100 Mbit/s']]
      .map(([v, n]) => h('option', { value: v, textContent: n, selected: v === I.netLimit })));
  const more = h('details', {},
    h('summary', { className: 'it' }, h('span', { className: 'l', textContent: 'Plus d’outils' }), h('span', { className: 'arr', textContent: '›' })),
    item('', 'Sessions enregistrées', () => call('native', 'sessions'), null, h('span', { className: 'arr', textContent: '›' })),
    item('', 'Profils', () => call('native', 'profiles'), null, h('span', { className: 'arr', textContent: '›' })),
    act('', 'Code source de la page', 'source'),
    act('', 'Outils de développement', 'devtools'),
    item('', 'Extensions', () => call('page', 'settings')),
    item('', 'Raccourcis clavier', () => call('page', 'settings')),
    act('', 'Mini lecteur vidéo', 'pip'));
  more.ontoggle = fit;

  box.replaceChildren(
    h('div', { className: 'head' }, h('img', { src: 'logo.png', alt: '' }), h('span', { className: 'v', textContent: 'v' + I.version + (I.profile ? ' · ' + I.profile : '') }), mode),
    act('', 'Nouvel onglet', 'newTab'),
    act('', 'Nouvel onglet privé', 'privateTab'),
    act('', 'Rouvrir l’onglet fermé', 'reopenTab'),
    h('hr'),
    h('div', { className: 'ctl' }, h('span', { className: 'l', textContent: 'Zoom' }),
      h('button', { className: 'sq', textContent: '−', title: 'Zoom arrière (Ctrl -)', onclick: () => zoom(-1) }), zoomVal,
      h('button', { className: 'sq', textContent: '+', title: 'Zoom avant (Ctrl +)', onclick: () => zoom(1) }),
      h('button', { textContent: '100 %', title: 'Taille normale (Ctrl 0)', onclick: () => zoom(0) }),
      (() => { const b = h('button', { className: 'sq', title: 'Plein écran (F11)', onclick: () => call('act', 'fullscreen') }); b.innerHTML = ICONS.full; return b; })()),
    I.translated
      ? h('div', { className: 'ctl' }, h('span', { className: 'l', textContent: 'Traduite' }), h('button', { textContent: 'Original', title: 'Afficher la page d’origine', onclick: () => call('original') }), lang,
          h('button', { className: 'sq', textContent: '↻', title: 'Traduire dans cette langue', onclick: () => call('translate', lang.value) }))
      : h('div', { className: 'ctl' + (web ? '' : ' dis'), title: web ? '' : 'Ouvre un site pour le traduire' }, h('span', { className: 'l', textContent: 'Traduire en' }), lang,
          h('button', { textContent: 'Traduire', disabled: !web, onclick: () => call('translate', lang.value) })),
    h('div', { className: 'ctl' }, h('span', { className: 'l', textContent: 'Rechercher avec' }),
      h('select', { title: 'Moteur de la barre d’adresse et du nouvel onglet', onchange: e => call('engine', e.target.value) },
        ...[['google', 'Google'], ['duckduckgo', 'DuckDuckGo'], ['bing', 'Bing'], ['brave', 'Brave Search'], ['ecosia', 'Ecosia'], ['qwant', 'Qwant'], ['startpage', 'Startpage']]
          .map(([v, n]) => h('option', { value: v, textContent: n, selected: v === I.engine })))),
    h('hr'),
    h('div', { className: 'grid' },
      ...[[ICONS.history, 'Historique', 'history'], [ICONS.star, 'Favoris', 'bookmarks'], [ICONS.down, 'Télécharg.', 'downloads'], [ICONS.key, 'Mots de passe', 'passwords']]
        .map(([i, n, p]) => { const b = h('button', { onclick: () => call('page', p), title: n }, n); b.insertAdjacentHTML('afterbegin', i); return b; })),
    h('hr'),
    act('', 'Rechercher dans la page', 'find'),
    act('', 'Imprimer…', 'print'),
    act('', 'Enregistrer la page…', 'savePage'),
    item('', 'Copier le lien de la page', () => call('copyLink')),
    act('', I.speaking ? 'Arrêter la lecture à voix haute' : 'Lire la page à voix haute', 'speak'),
    act('', 'Mode lecture', 'reader'),
    act('', 'Forcer le mode sombre sur la page', 'forceDark'),
    act('', 'Capture d’écran de la page', 'screenshot'),
    h('hr'),
    act('', 'Assistant IA', 'ai'),
    act('', I.side ? 'Masquer la barre latérale' : 'Afficher la barre latérale', 'sidebar'),
    act('', 'Gestionnaire des tâches', 'tasks'),
    h('div', { className: 'ctl' }, h('span', { className: 'l', textContent: 'Limiteur réseau' }), net),
    item('', 'Effacer les données de navigation…', () => call('clearData')),
    more,
    h('hr'),
    h('div', { className: 'foot' },
      item('', 'Paramètres', () => call('page', 'settings')),
      item('', 'Aide', () => call('act', 'help')),
      item('', 'Quitter', () => call('act', 'quit'))));
  box.querySelector('.it')?.focus();
}

// ---------------- Lecteur de musique ----------------
// Visualiseur alimenté par le pouls envoyé par l'interface ; il s'arrête dès que le panneau est fermé.
const fmt = t => { t = Math.max(0, Math.floor(t || 0)); return `${Math.floor(t / 60)}:${String(t % 60).padStart(2, '0')}`; };
const ico = d => { const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'); s.setAttribute('viewBox', '0 0 24 24'); s.innerHTML = d; return s; };
const PI = {
  play: '<path d="M8 5.5v13l10.5-6.5z" fill="currentColor" stroke="none"/>',
  pause: '<path d="M7.5 5.5h3v13h-3zM13.5 5.5h3v13h-3z" fill="currentColor" stroke="none"/>',
  prev: '<path d="M18 6v12L9.5 12zM6.5 6v12" />', next: '<path d="M6 6v12l8.5-6zM17.5 6v12"/>',
  shuffle: '<path d="M4 7h3.5c4.5 0 4.5 10 9 10H20m0 0-2.5-2.5M20 17l-2.5 2.5M4 17h3.5c1.7 0 2.7-1.4 3.6-3.2m2.3-3.6c.8-1.7 1.8-3.2 3.6-3.2H20m0 0-2.5-2.5M20 7l-2.5 2.5"/>',
  repeat: '<path d="M5 11V9.5A2.5 2.5 0 0 1 7.5 7H19m0 0-2.5-2.5M19 7l-2.5 2.5M19 13v1.5a2.5 2.5 0 0 1-2.5 2.5H5m0 0 2.5 2.5M5 17l2.5-2.5"/>',
  vol: '<path d="M4 9.5h3.5L12 6v12l-4.5-3.5H4z"/><path d="M15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11"/>',
  plus: '<path d="M12 5v14M5 12h14"/>', x: '<path d="M7 7l10 10M17 7 7 17"/>',
};
let MU = null, beat = null, shown = new Array(48).fill(0), vizRaf = 0, lastBeat = 0, dragging = false, peak = 0;
function stopViz() { cancelAnimationFrame(vizRaf); vizRaf = 0; }
nxm.onMusic(d => { if (view === 'music') { MU = d; musicView(); } });
nxm.onBeat(d => {
  beat = d; lastBeat = Date.now();
  if (view !== 'music') return;
  const pr = $('mprog'), tt = $('mtime');
  if (pr && !dragging && d.dur) { pr.max = d.dur; pr.value = d.t; pr.style.setProperty('--p', (d.t / d.dur * 100).toFixed(2) + '%'); }
  if (tt) tt.textContent = `${fmt(d.t)} / ${fmt(d.dur)}`;
  if (!vizRaf) vizRaf = requestAnimationFrame(drawViz);
});

function drawViz() {
  vizRaf = 0;
  const cv = $('mviz');
  if (!cv || view !== 'music') return;
  const r = devicePixelRatio || 1, W = cv.clientWidth, H = cv.clientHeight;
  if (cv.width !== Math.round(W * r)) { cv.width = Math.round(W * r); cv.height = Math.round(H * r); }
  const g = cv.getContext('2d'), cs = getComputedStyle(document.documentElement);
  const ac = cs.getPropertyValue('--ac').trim() || '#fff', gl = cs.getPropertyValue('--gl').trim() || ac;
  g.setTransform(r, 0, 0, r, 0, 0);
  g.clearRect(0, 0, W, H);
  const live = beat && beat.playing && Date.now() - lastBeat < 400, n = shown.length, src = beat?.bands || [];
  // 16 bandes étirées en 48 barres (interpolation), montée rapide, descente douce
  for (let i = 0; i < n; i++) {
    const p = i / (n - 1) * 15, a = Math.floor(p), f = p - a, v = live ? (src[a] || 0) * (1 - f) + (src[Math.min(15, a + 1)] || 0) * f : 0;
    shown[i] = v > shown[i] ? shown[i] + (v - shown[i]) * 0.6 : shown[i] * 0.88;
  }
  peak = Math.max(peak * 0.94, beat?.kick || 0);
  const bw = W / n, mid = H * 0.62;
  const grad = g.createLinearGradient(0, 0, 0, mid);
  grad.addColorStop(0, gl); grad.addColorStop(1, ac);
  g.globalCompositeOperation = 'lighter';
  for (let i = 0; i < n; i++) {
    const v = Math.max(0.02, shown[i]), bh = v * (mid - 6), x = i * bw + bw * 0.18, w = bw * 0.64;
    g.fillStyle = grad; g.globalAlpha = 0.95;
    g.fillRect(x, mid - bh, w, bh);
    g.globalAlpha = 0.22;       // reflet sous la ligne
    g.fillRect(x, mid + 2, w, bh * 0.45);
  }
  g.globalAlpha = 0.35 + peak * 0.65;          // ligne d'horizon qui s'allume sur les basses
  g.fillStyle = ac; g.fillRect(0, mid, W, 1);
  g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
  if (live || shown.some(x => x > 0.01)) vizRaf = requestAnimationFrame(drawViz);
}

async function mcall(op, v) { MU = await call('music', { op, v }); musicView(); }
function musicView() {
  const m = MU || I.music, sp = !!m.special;
  const btn = (name, title, fn, cls = '') => { const b = h('button', { className: 'mb ' + cls, title, onclick: fn }); b.append(ico(PI[name])); return b; };
  const prog = h('input', { type: 'range', id: 'mprog', min: 0, max: beat?.dur || 1, step: 0.1, value: beat?.t || 0, title: 'Position dans la piste' });
  prog.style.setProperty('--p', beat?.dur ? (beat.t / beat.dur * 100).toFixed(2) + '%' : '0%');
  prog.onpointerdown = () => { dragging = true; };
  prog.oninput = () => { prog.style.setProperty('--p', (prog.value / prog.max * 100).toFixed(2) + '%'); $('mtime').textContent = `${fmt(prog.value)} / ${fmt(prog.max)}`; };
  prog.onchange = () => { dragging = false; call('music', { op: 'seek', v: +prog.value }); };
  const vol = h('input', { type: 'range', className: 'mvol', min: 0, max: 1, step: 0.01, value: m.vol, title: 'Volume', oninput: e => { e.target.style.setProperty('--p', e.target.value * 100 + '%'); call('music', { op: 'vol', v: +e.target.value }); } });
  vol.style.setProperty('--p', m.vol * 100 + '%');
  const list = h('div', { className: 'mlist' }, ...m.tracks.map(t => {
    const on = t.path === m.track, row = h('div', { className: 'mt' + (on ? ' on' : '') + (sp ? ' dis' : ''), title: sp ? 'Thème spécial actif : sa musique tourne en boucle' : 'Jouer',
      onclick: () => !sp && mcall('play', t.path) },
      h('span', { className: 'eq', hidden: !on || !m.on }, h('i'), h('i'), h('i')),
      h('span', { className: 'tn' }, h('b', { textContent: t.title }), t.artist ? h('small', { textContent: t.artist }) : null),
      t.def ? h('small', { className: 'tag', textContent: 'défaut' }) : null);
    if (t.user) { const x = btn('x', 'Supprimer cette musique', e => { e.stopPropagation(); mcall('del', t.path); }, 'del'); row.append(x); }
    return row;
  }));
  const chip = (op, label, on) => h('button', { className: 'mc' + (on ? ' on' : ''), textContent: label, onclick: () => mcall(op) });
  box.replaceChildren(
    h('div', { className: 'mhead' }, h('canvas', { id: 'mviz' }),
      h('div', { className: 'mmeta' },
 h('b', { textContent: m.title || 'Aucune musique' }),
 h('small', { textContent: sp ? `Thème ${m.special}${m.artist ? ' · ' + m.artist : ''}` : m.artist || (m.tracks.length ? 'Nitroxyde' : 'Ajoute tes musiques ci-dessous') }))),
    h('div', { className: 'mprog' }, prog, h('small', { id: 'mtime', textContent: `${fmt(beat?.t)} / ${fmt(beat?.dur)}` })),
    h('div', { className: 'mctl' },
      btn('shuffle', 'Lecture aléatoire', () => mcall('shuffle'), (m.shuffle ? 'on' : '') + (sp ? ' dis' : '')),
      btn('prev', 'Précédente (Ctrl+Alt+←)', () => mcall('prev'), sp ? 'dis' : ''),
      btn(m.on ? 'pause' : 'play', m.on ? 'Pause' : 'Lecture', () => mcall('toggle'), 'big'),
      btn('next', 'Suivante (Ctrl+Alt+→)', () => mcall('next'), sp ? 'dis' : ''),
      btn('repeat', 'Répéter la piste', () => mcall('repeat'), (m.repeat ? 'on' : '') + (sp ? ' dis' : ''))),
    h('div', { className: 'mvolr' }, ico(PI.vol), vol, h('small', { className: 'mvv', textContent: Math.round(m.vol * 100) + ' %' })),
    h('hr'),
    sp ? h('div', { className: 'tip', textContent: `Le thème ${m.special} impose sa musique. Choisis un autre thème pour retrouver ta playlist.` }) : null,
    list,
    h('div', { className: 'foot' }, (() => { const b = h('button', { className: 'it', onclick: () => mcall('add') }, h('span', { className: 'l', textContent: 'Ajouter des musiques…' })); b.prepend(ico(PI.plus)); return b; })()),
    h('div', { className: 'chips' }, chip('start', 'Au démarrage', m.start), chip('auto', 'Pause si un site joue du son', m.auto), chip('react', 'Fonds réactifs', m.react)),
    h('hr'),
    h('div', { className: 'msrc' }, h('small', { textContent: 'Ta musique en ligne, dans le panneau latéral :' }),
      ...[['ytmusic', 'YouTube Music'], ['spotify', 'Spotify'], ['deezer', 'Deezer']].map(([id, n]) => h('button', { textContent: n, onclick: () => call('musicSide', id) }))));
  vol.addEventListener('input', () => { box.querySelector('.mvv').textContent = Math.round(vol.value * 100) + ' %'; });
  fit();
  if (!vizRaf) vizRaf = requestAnimationFrame(drawViz);
}

// ---------------- VPN ----------------
let V = null, busy = false, msg = '';
async function vpnView(state) {
  V = state || V || I.vpn;
  const v = V, prov = v.providers.find(p => p.id === v.provider) || v.providers[0];
  const sw = h('div', { className: 'sw' + (v.on ? ' on' : '') + (busy ? ' busy' : ''), title: v.on ? 'Déconnecter' : 'Connecter',
    onclick: () => run(v.on ? 'disconnect' : 'connect') });
  const ip = v.ip;
  const ok = v.on && ip && (v.proxied || ip.mullvad);
  const card = h('div', { className: 'card ' + (v.on ? (ok || (v.on && !v.proxied && ip) ? 'ok' : 'bad') : '') },
    h('div', { className: 'st', textContent: busy ? 'Connexion…' : v.on ? (v.proxied ? 'Protégé' : `${prov.name} (appli)`) : 'Non protégé' }),
    v.on && v.label ? h('div', { className: 'ip', textContent: v.label }) : null,
    ip ? h('div', { className: 'ip', textContent: `IP visible des sites : ${ip.ip}${ip.city || ip.country ? ' · ' + [ip.city, ip.country].filter(Boolean).join(', ') : ''}${ip.org ? ' · ' + ip.org : ''}${ip.mullvad ? ' · ✓ sortie Mullvad' : ''}` }) : null,
    msg ? h('div', { className: 'err', textContent: msg }) : null,
    h('div', { className: 'ip' }, h('a', { textContent: 'Vérifier mon adresse IP', onclick: () => run('check') })));

  const chips = h('div', { className: 'chips' }, ...v.providers.map(p =>
    h('button', { className: p.id === v.provider ? 'on' : '', textContent: p.name, onclick: () => run('set', { provider: p.id }) })));

  const body = [];
  const save = (k, el) => { el.onchange = () => run('set', { [k]: el.type === 'number' ? +el.value : el.value }); return el; };
  if (v.provider === 'nord') {
    body.push(
      h('div', { className: 'f' }, h('label', { textContent: 'Pays du serveur' }),
        save('country', h('select', {}, ...v.countries.map(c => h('option', { value: c.id, textContent: (c.flag ? c.flag + '  ' : '') + c.name, selected: c.id === v.country }))))),
      h('div', { className: 'f' }, h('label', { textContent: 'Identifiant de service NordVPN' }), save('user', h('input', { value: v.user, placeholder: 'ex. AbCdEf12345', spellcheck: false }))),
      h('div', { className: 'f' }, h('label', { textContent: 'Mot de passe de service' }), save('pass', h('input', { type: 'password', placeholder: v.hasPass ? '•••••••• (enregistré)' : 'mot de passe de service' }))),
      h('div', { className: 'tip' }, 'Ce ne sont pas ton e-mail et ton mot de passe Nord : ce sont les « identifiants de service » de ton compte. ',
        h('a', { textContent: 'Les trouver', onclick: () => call('vpn', { cmd: 'site', arg: { id: 'nord' } }) })));
  } else if (v.provider === 'proton' || v.provider === 'mullvad') {
    const inst = v.installed[v.provider];
    body.push(
      h('div', { className: 'tip' }, `${prov.name} ne fournit pas de serveurs pour un navigateur seul : son appli protège tout le PC (navigateur compris). ` +
        (v.provider === 'proton' ? 'L’offre gratuite de Proton suffit.' : 'Mullvad ne demande ni e-mail ni nom.') + ' Connecte-toi dans l’appli, puis active ici : Nitroxyde vérifie que tes sites voient bien l’IP du VPN.'),
      h('button', { className: 'btn ghost', textContent: inst ? `Ouvrir ${prov.name}` : `Télécharger ${prov.name}`, onclick: () => call('vpn', { cmd: 'openApp', arg: { id: v.provider } }) }));
  } else if (v.provider === 'tor') {
    body.push(h('div', { className: 'tip' }, 'Le réseau Tor rend ta navigation très anonyme mais plus lente. Lance le Tor Browser (ou le service Tor) et laisse-le ouvert, puis active ici.'),
      h('button', { className: 'btn ghost', textContent: 'Télécharger Tor', onclick: () => call('vpn', { cmd: 'site', arg: { id: 'tor' } }) }));
  } else {
    body.push(
      h('div', { className: 'f' }, h('label', { textContent: 'Type' }), save('type', h('select', {}, ...[['socks5', 'SOCKS5'], ['https', 'HTTPS'], ['http', 'HTTP']].map(([x, n]) => h('option', { value: x, textContent: n, selected: x === v.type }))))),
      h('div', { className: 'row2' },
        h('div', { className: 'f' }, h('label', { textContent: 'Serveur' }), save('host', h('input', { value: v.host, placeholder: 'proxy.exemple.com', spellcheck: false }))),
        h('div', { className: 'f', style: 'flex:0 0 90px' }, h('label', { textContent: 'Port' }), save('port', h('input', { type: 'number', value: v.port || '', placeholder: '1080' })))),
      h('div', { className: 'row2' },
        h('div', { className: 'f' }, h('label', { textContent: 'Identifiant (facultatif)' }), save('user', h('input', { value: v.user, spellcheck: false }))),
        h('div', { className: 'f' }, h('label', { textContent: 'Mot de passe' }), save('pass', h('input', { type: 'password', placeholder: v.hasPass ? '••••••••' : '' })))),
      h('div', { className: 'tip', textContent: 'Fonctionne avec les proxys SOCKS5 de Surfshark, PIA, Windscribe, IPVanish ou ton propre serveur.' }));
  }

  box.replaceChildren(...[
    (() => { const d = h('div', { className: 'vh' }, h('b', { textContent: 'VPN' }), sw); d.insertAdjacentHTML('afterbegin', ICONS.shield); return d; })(),
    card, chips, ...body,
    v.provider !== 'proton' && v.provider !== 'mullvad'
      ? h('label', { className: 'chk' }, h('input', { type: 'checkbox', checked: v.kill, onchange: e => run('set', { kill: e.target.checked }) }), 'Coupe-circuit : bloquer la navigation si le VPN ne répond pas')
      : null,
    h('div', { className: 'tip', textContent: 'Concerne les onglets et le panneau latéral. Tes adresses DNS et WebRTC passent aussi par le VPN : pas de fuite de ta vraie IP.' })].filter(Boolean));
  fit();
}
async function run(cmd, arg) {
  if (busy) return;
  busy = cmd === 'connect' || cmd === 'check' || (cmd === 'set' && V.on);
  msg = '';
  if (busy) vpnView();
  const r = await call('vpn', { cmd, arg });
  busy = false;
  if (r && r.err) msg = r.err;
  vpnView(r && r.providers ? r : await call('vpn', { cmd: 'state' }));
}
