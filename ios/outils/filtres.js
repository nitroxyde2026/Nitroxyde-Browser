#!/usr/bin/env node
// Bloqueur iOS : convertit les listes publiques (EasyList, uBlock Origin, Liste FR, AdGuard...) au format de Safari (WKContentRuleList).
// Usage : node filtres.js <dossier de sortie>. Lancé à chaque construction de l'appli et chaque jour par GitHub Actions.
const fs = require('fs');
const path = require('path');

const LISTS = [
  'https://easylist.to/easylist/easylist.txt',
  'https://easylist.to/easylist/easyprivacy.txt',
  'https://easylist-downloads.adblockplus.org/liste_fr.txt',
  'https://filters.adtidy.org/extension/ublock/filters/16.txt',
  'https://ublockorigin.github.io/uAssetsCDN/filters/filters.min.txt',
  'https://ublockorigin.github.io/uAssetsCDN/filters/privacy.min.txt',
  'https://ublockorigin.github.io/uAssetsCDN/filters/badware.min.txt',
  'https://ublockorigin.github.io/uAssetsCDN/filters/unbreak.min.txt',
  'https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext',
];
const PER_FILE = 30000;
const TYPES = { script: 'script', image: 'image', stylesheet: 'style-sheet', css: 'style-sheet', font: 'font', media: 'media', xmlhttprequest: 'raw', xhr: 'raw', ping: 'ping', websocket: 'websocket', subdocument: 'document', frame: 'document', popup: 'popup', other: 'other' };
const PROCEDURAL = /:(has-text|upward|remove|style|matches-|xpath|-abp-|min-text|others|watch|contains|nth-ancestor|if|if-not|remove-attr|remove-class|properties)\b|:-abp-/;

const isDomain = d => /^[a-z0-9_-]+(\.[a-z0-9_-]+)+$/.test(d);
const esc = s => s.replace(/[.+?${}()|[\]\\]/g, '\\$&');
const START = '^[^:]+://+([^:/]+\\.)?';

const blocks = new Map(), allows = new Map(), generic = new Set(), specific = new Map(), unhide = new Map(), noGeneric = new Set(), noHide = new Set();

// « ||hote/chemin*^ » -> expression comprise par WebKit
function pattern(p) {
  if (!p.startsWith('||')) return null;
  p = p.slice(2);
  const m = p.match(/^([a-z0-9._-]+)(.*)$/i);
  if (!m || !isDomain(m[1].toLowerCase())) return null;
  const host = m[1].toLowerCase();
  let rest = m[2];
  if (rest === '' || rest === '^' || rest === '^*') return START + esc(host) + '[:/]';
  if (!/^[\x21-\x7e]+$/.test(rest) || rest.length > 120) return null;
  const end = rest.endsWith('|');
  if (end) rest = rest.slice(0, -1);
  if (rest.includes('|')) return null;
  rest = rest.replace(/\*+$/, '');
  return START + esc(host) + esc(rest).replace(/\*+/g, '.*').replace(/\^/g, '[^a-z0-9._%-]') + (end ? '$' : '');
}

function network(l) {
  const exc = l.startsWith('@@');
  if (exc) l = l.slice(2);
  const i = l.lastIndexOf('$');
  const opts = i > 0 ? l.slice(i + 1).split(',') : [];
  if (i > 0) l = l.slice(0, i);
  const t = {}, types = [];
  for (const o of opts) {
    const [k, v] = o.split('=');
    if (k === 'third-party' || k === '3p') t['load-type'] = ['third-party'];
    else if (k === '~third-party' || k === '1p' || k === 'first-party') t['load-type'] = ['first-party'];
    else if (k === 'domain' || k === 'from') {
      const all = v.split('|'), yes = all.filter(d => d[0] !== '~'), no = all.filter(d => d[0] === '~').map(d => d.slice(1));
      if (yes.length && no.length) return;
      const ds = (yes.length ? yes : no).filter(isDomain).map(d => '*' + d);
      if (!ds.length) return;
      t[yes.length ? 'if-domain' : 'unless-domain'] = ds;
    } else if (exc && /^(generichide|ghide)$/.test(k)) { const d = l.replace(/^\|\|/, '').replace(/[\^/].*$/, ''); if (isDomain(d)) noGeneric.add('*' + d); return; }
    else if (exc && /^(elemhide|ehide)$/.test(k)) { const d = l.replace(/^\|\|/, '').replace(/[\^/].*$/, ''); if (isDomain(d)) noHide.add('*' + d); return; }
    else if (TYPES[k] && v === undefined) types.push(TYPES[k]);
    else if (k === 'important' || k === 'all') continue;
    else return;   // option que Safari ne sait pas exprimer : règle ignorée plutôt que trop large
  }
  if (types.length) t['resource-type'] = [...new Set(types)];
  const f = pattern(l);
  if (!f) return;
  // un site ouvert volontairement n'est jamais bloqué : sans précision, seules les requêtes vers un autre domaine sont visées
  if (!exc && !t['load-type']) t['load-type'] = ['third-party'];
  const r = { trigger: { 'url-filter': f, ...t }, action: { type: exc ? 'ignore-previous-rules' : 'block' } };
  (exc ? allows : blocks).set(JSON.stringify(r.trigger), r);
}

function cosmetic(sites, sel, exc) {
  if (!sel || sel.startsWith('+js') || sel.startsWith('^') || PROCEDURAL.test(sel) || !/^[\x20-\x7e]+$/.test(sel) || sel.includes('{')) return;
  const ds = sites ? sites.split(',').map(s => s.trim()).filter(d => d[0] !== '~' && isDomain(d)) : [];
  if (exc) { const s = unhide.get(sel) || new Set(); (sites ? ds : ['*']).forEach(d => s.add(d)); unhide.set(sel, s); return; }
  if (!sites) { generic.add(sel); return; }
  for (const d of ds) { if (!specific.has(d)) specific.set(d, new Set()); specific.get(d).add(sel); }
}

function line(l) {
  l = l.trim();
  if (!l || l[0] === '!' || l[0] === '[') return;
  let m = l.match(/^(?:127\.0\.0\.1|0\.0\.0\.0)\s+(\S+)$/);
  if (m) return network('||' + m[1] + '^');
  m = l.match(/^([^#]*)(#@?#)(.+)$/);
  if (m) return cosmetic(m[1], m[3], m[2] === '#@#');
  if (/#[@?$%]*#/.test(l)) return;
  network(l);
}

const hide = (sel, trigger = {}) => ({ trigger: { 'url-filter': '.*', ...trigger }, action: { type: 'css-display-none', selector: sel } });
const chunks = (a, n) => Array.from({ length: Math.ceil(a.length / n) }, (_, i) => a.slice(i * n, i * n + n));

(async () => {
  const out = path.resolve(process.argv[2] || 'filtres');
  fs.mkdirSync(out, { recursive: true });
  let ok = 0;
  for (const u of LISTS) {
    try {
      const r = await fetch(u, { signal: AbortSignal.timeout(60000) }), t = await r.text();
      if (!r.ok || t.length < 1000 || /^\s*</.test(t)) throw new Error('réponse ' + r.status);
      t.split('\n').forEach(line); ok++;
    } catch (e) { console.error('liste indisponible :', u, e.message); }
  }
  if (ok < 6) { console.error('Trop de listes indisponibles.'); process.exit(1); }

  // Réseau : les exceptions ne valent que dans leur propre fichier, elles sont donc répétées à la fin de chacun
  const files = chunks([...blocks.values()], PER_FILE).map(c => [...c, ...allows.values()]);

  // Masquage : règles générales, sites où elles sont annulées, puis règles propres à chaque site
  const plain = [], css = [];
  for (const s of generic) {
    const u = unhide.get(s);
    if (u?.has('*')) continue;
    if (u?.size) css.push(hide(s, { 'unless-domain': [...u].map(d => '*' + d) })); else plain.push(s);
  }
  css.unshift(...chunks(plain, 40).map(c => hide(c.join(', '))));
  if (noGeneric.size) css.push({ trigger: { 'url-filter': '.*', 'if-domain': [...noGeneric] }, action: { type: 'ignore-previous-rules' } });
  for (const [d, set] of specific) {
    const l = [...set].filter(s => { const u = unhide.get(s); return !(u && (u.has('*') || u.has(d))); });
    for (const c of chunks(l, 40)) css.push(hide(c.join(', '), { 'if-domain': ['*' + d] }));
  }
  if (noHide.size) css.push({ trigger: { 'url-filter': '.*', 'if-domain': [...noHide] }, action: { type: 'ignore-previous-rules' } });
  files.push(css);

  files.forEach((f, i) => fs.writeFileSync(path.join(out, `regles-${i}.json`), JSON.stringify(f)));
  const info = { version: Date.now(), files: files.length, rules: blocks.size + generic.size + [...specific.values()].reduce((n, s) => n + s.size, 0) };
  fs.writeFileSync(path.join(out, 'infos.json'), JSON.stringify(info));
  console.log(info, 'réseau', blocks.size, 'exceptions', allows.size, 'masquage', css.length, files.map(f => f.length));
})();
