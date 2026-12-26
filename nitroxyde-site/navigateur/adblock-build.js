// Construction du moteur de filtrage dans un fil séparé : l'analyse des listes (environ 1 s) ne fige jamais l'interface
const { parentPort, workerData } = require('worker_threads');
const fs = require('fs');
const { FiltersEngine, Request } = require('@ghostery/adblocker');

// Conditions « !#if » des listes uBlock : on se présente comme uBlock Origin sur Chromium
const ENV = new Map(Object.entries({ ext_ublock: true, ext_ubol: false, ext_abp: false, env_chromium: true, env_firefox: false, env_safari: false, env_mobile: false, env_mv3: false,
  cap_html_filtering: false, cap_user_stylesheet: true, cap_ipaddress: false, adguard: false }));
const OPTIONS = { loadExtendedSelectors: true, loadPreprocessors: true, enableMutationObserver: true };

// Règles que le moteur lirait de travers : options qu'il ne connaît pas, ou « $ » à l'intérieur d'une option en expression régulière.
// Mal découpées, elles bloqueraient des pages entières.
const COSM = /#@?[?$%]*#/;
function usable(l) {
  if (!l || l[0] === '!' || COSM.test(l)) return true;
  if (/[$,](ipaddress|header|responseheader)=/.test(l)) return false;
  const i = l.lastIndexOf('$');
  return i < 0 || /^~?[a-z0-9_-]+([=,]|\s*$)/i.test(l.slice(i + 1)) || !/\$~?[a-z0-9_-]+[=,]/i.test(l.slice(0, i));
}
// Filet de sécurité : une règle qui bloque ces adresses ordinaires est fausse (erreur dans une liste du jour), elle est retirée
const S = 'https://www.exemple-nx.fr', C = 'https://static.exemple-nx-cdn.com', NORMAL = [
  ['/', 'mainFrame'], ['/actualites/2026/article-du-jour-123456.html', 'mainFrame'], ['/assets/css/style.4f3a2b1c.css', 'stylesheet'], ['/_next/static/chunks/main-9f8e7d6c5b4a.js', 'script'],
  ['/js/app.js', 'script'], ['/images/2026/12/photo-principale-1200x800.jpg', 'image'], ['/logo.svg', 'image'], ['/fonts/inter-latin.woff2', 'font'], ['/api/v1/articles?page=2', 'xhr'],
  ['/video/film.mp4', 'media'], ['/connexion', 'subFrame'],
];
const PROBES = [S, C].flatMap(o => NORMAL.map(([p, type]) => Request.fromRawDetails({ url: o + p, type, sourceUrl: S + '/' })));
function safe(engine) {
  const bad = engine.getFilters().networkFilters.filter(f => !f.isException() && !f.isBadFilter() && !f.isRemoveParam() && !f.isCSP() && PROBES.some(r => f.match(r))).map(f => f.getId());
  if (bad.length) engine.update({ removedNetworkFilters: bad });
  return bad.length;
}

exports.ENV = ENV;
exports.build = ({ lists, resources, out }) => {
  const text = lists.map(f => fs.readFileSync(f, 'utf8')).join('\n').split(/\r?\n/).filter(usable).join('\n');
  const engine = FiltersEngine.parse(text, OPTIONS);
  let removed = safe(engine);
  engine.updateResources(fs.readFileSync(resources, 'utf8'), 'nx');
  // Règles de pop-ups ($popup) et sites piégés ($all, $doc) : moteur à part, interrogé seulement à l'ouverture d'une fenêtre
  const pop = [];
  for (const l of text.split('\n')) {
    if (l[0] === '!' || COSM.test(l)) continue;
    const i = l.lastIndexOf('$');
    if (i < 1) continue;
    const o = l.slice(i + 1).trim().split(',');
    if (!o.some(x => x === 'popup' || x === 'popunder' || x === 'all' || x === 'doc' || x === 'document')) continue;
    pop.push(l.slice(0, i) + '$' + ['document', ...o.filter(x => !['popup', 'popunder', 'all', 'doc', 'document'].includes(x))].join(','));
  }
  const popups = FiltersEngine.parse(pop.join('\n'), { loadCosmeticFilters: false });
  removed += safe(popups);
  const f = engine.getFilters();
  for (const [name, e] of [['moteur.bin', engine], ['popups.bin', popups]]) { fs.writeFileSync(out + '/' + name + '.tmp', e.serialize()); fs.renameSync(out + '/' + name + '.tmp', out + '/' + name); }
  return { rules: f.networkFilters.length + f.cosmeticFilters.length, popups: popups.getFilters().networkFilters.length, removed };
};
if (parentPort && workerData?.nx) {
  try { parentPort.postMessage({ ok: exports.build(workerData) }); } catch (e) { parentPort.postMessage({ err: String(e && e.message || e) }); }
}
