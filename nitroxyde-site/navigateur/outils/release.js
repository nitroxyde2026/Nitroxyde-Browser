#!/usr/bin/env node
// Lancé par GitHub Actions après la construction : publie l'installateur dans une Release GitHub
// et met à jour version.json à la racine du site (le bouton « Télécharger » et les mises à jour du navigateur le lisent).
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { execSync } = require('child_process');

const nav = path.join(__dirname, '..'), site = path.join(nav, '..');
const { version } = JSON.parse(fs.readFileSync(path.join(nav, 'package.json'), 'utf8'));
const name = `Nitroxyde-Browser-Setup-${version}.exe`, file = path.join(nav, 'dist', name);
if (!fs.existsSync(file)) { console.error('Installateur introuvable : ' + file); process.exit(1); }

const buf = fs.readFileSync(file), sha = crypto.createHash('sha256').update(buf).digest('hex');
const repo = process.env.GITHUB_REPOSITORY, tag = 'v' + version;
const sh = (c, opt = {}) => execSync(c, { stdio: 'inherit', ...opt });
const ok = c => { try { execSync(c, { stdio: 'ignore' }); return true; } catch { return false; } };

// 1. Release GitHub (créée, ou fichier remplacé si cette version existe déjà)
const notes = `Nitroxyde Browser ${version} pour Windows 10 et 11 (64 bits).\n\nSHA-256 : ${sha}\n\nInstallation et avertissement SmartScreen : https://nitroxyde.fr/telecharger`;
fs.writeFileSync(path.join(nav, 'dist', 'notes.md'), notes);
if (ok(`gh release view ${tag} --repo ${repo}`)) sh(`gh release upload ${tag} "${file}" --clobber --repo ${repo}`);
else sh(`gh release create ${tag} "${file}" --repo ${repo} --title "Nitroxyde Browser ${version}" --notes-file "${path.join(nav, 'dist', 'notes.md')}" --latest`);

// 2 et 3. version.json : partie Windows mise à jour, le reste (application Android…) conservé, puis enregistrement.
// Une autre publication peut pousser en même temps : on repart à chaque essai de la dernière version en ligne
// et on ne réécrit que notre partie (jamais de conflit à résoudre).
let maj = '';   // texte affiché dans la notification de mise à jour (fichier notes.txt du navigateur)
try { maj = fs.readFileSync(path.join(nav, 'notes.txt'), 'utf8').replace(/^\uFEFF/, '').trim().slice(0, 300); } catch {}
const vf = path.join(site, 'version.json'), branch = process.env.GITHUB_REF_NAME || 'main';
process.chdir(site);
// Commit signé du nom de la personne qui a lancé la publication : Vercel accepte alors de redéployer le site
const who = process.env.GITHUB_ACTOR || 'nitroxyde', id = process.env.GITHUB_ACTOR_ID;
sh(`git config user.name "${who}"`);
sh(`git config user.email "${id ? id + '+' : ''}${who}@users.noreply.github.com"`);
for (let attempt = 1; ; attempt++) {
  sh(`git fetch origin ${branch}`);
  sh(`git reset --hard origin/${branch}`);
  let old = {};
  try { old = JSON.parse(fs.readFileSync(vf, 'utf8')); } catch {}
  const info = { ...old, version, notes: maj, url: 'https://nitroxyde.fr/telecharger',
    files: { ...old.files, win: `https://github.com/${repo}/releases/download/${tag}/${name}` }, sha256: { ...old.sha256, win: sha }, size: { ...old.size, win: buf.length } };
  fs.writeFileSync(vf, JSON.stringify(info, null, 2) + '\n');
  sh('git add version.json');
  if (ok('git diff --cached --quiet')) { console.log('version.json déjà à jour.'); process.exit(0); }
  sh(`git commit -m "Navigateur ${version} disponible au téléchargement"`);
  if (ok(`git push origin HEAD:${branch}`)) { console.log(`\nversion.json → ${version} · ${(buf.length / 1048576).toFixed(1)} Mo · ${sha}`); process.exit(0); }
  if (attempt >= 5) { console.error('Envoi de version.json impossible après 5 essais.'); process.exit(1); }
  Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 6000);   // pause de 6 s avant de réessayer
}
