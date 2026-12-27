// « simulateur » : choisit l'iPhone le plus récent disponible ; « ranger » : donne leur nom aux captures du parcours
const fs = require('fs'), path = require('path'), [, , mode, from, to] = process.argv;
if (mode === 'simulateur') {
  const d = JSON.parse(fs.readFileSync(0, 'utf8')).devices, v = k => k.match(/(\d+)-(\d+)$/).slice(1).reduce((a, x) => a * 100 + +x, 0);
  const k = Object.keys(d).filter(k => /iOS-\d+-\d+$/.test(k) && d[k].some(x => /^iPhone \d+/.test(x.name))).sort((a, b) => v(b) - v(a))[0];
  console.log(d[k].find(x => /^iPhone \d+/.test(x.name)).udid);
} else for (const t of JSON.parse(fs.readFileSync(path.join(from, 'manifest.json'), 'utf8'))) for (const a of t.attachments || []) {
  const n = a.suggestedHumanReadableName || '';
  if (/^\d\d-/.test(n)) fs.copyFileSync(path.join(from, a.exportedFileName), path.join(to, n.split('_')[0] + path.extname(a.exportedFileName)));
}
