#!/usr/bin/env node
// Lancé par GitHub Actions après la construction de l'APK : publie l'APK dans une Release GitHub (tag android-vX.Y.Z)
// et met à jour la partie « android » de version.json. Les applis installées la lisent et notifient l'utilisateur.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { execSync } = require('child_process');

const android = path.join(__dirname, '..'), repoRoot = path.join(android, '..'), site = path.join(repoRoot, 'nitroxyde-site');
const props = Object.fromEntries(fs.readFileSync(path.join(android, 'app', 'version.properties'), 'utf8').split(/\r?\n/)
  .map(l => l.replace(/^\uFEFF/, '').trim()).filter(l => l && !l.startsWith('#') && l.includes('=')).map(l => l.split('=').map(x => x.trim())));
const version = props.versionName, name = `Nitroxyde-Browser-Android-${version}.apk`;
const file = path.join(android, 'app', 'build', 'outputs', 'apk', 'release', name);
if (!fs.existsSync(file)) { console.error('APK introuvable : ' + file); process.exit(1); }
let notes = '';
try { notes = fs.readFileSync(path.join(android, 'app', 'notes.txt'), 'utf8').replace(/^\uFEFF/, '').trim().slice(0, 300); } catch {}

const buf = fs.readFileSync(file), sha = crypto.createHash('sha256').update(buf).digest('hex');
const repo = process.env.GITHUB_REPOSITORY, tag = 'android-v' + version;
const sh = c => execSync(c, { stdio: 'inherit' });
const ok = c => { try { execSync(c, { stdio: 'ignore' }); return true; } catch { return false; } };

// 1. Release GitHub (fichier remplacé si la version existe déjà) ; elle n'est pas « latest » : le navigateur PC garde cette place
fs.writeFileSync(path.join(android, 'notes.md'), `Nitroxyde Browser ${version} pour Android 8 et plus.\n\n${notes}\n\nSHA-256 : ${sha}\n\nInstallation : https://www.nitroxyde.fr/telecharger#android`);
if (ok(`gh release view ${tag} --repo ${repo}`)) sh(`gh release upload ${tag} "${file}" --clobber --repo ${repo}`);
else sh(`gh release create ${tag} "${file}" --repo ${repo} --title "Nitroxyde Android ${version}" --notes-file "${path.join(android, 'notes.md')}" --latest=false`);

// 2 et 3. version.json : partie Android mise à jour, le reste (navigateur PC) conservé, puis enregistrement.
// L'autre publication peut pousser en même temps : on repart à chaque essai de la dernière version en ligne.
const vf = path.join(site, 'version.json'), url = `https://github.com/${repo}/releases/download/${tag}/${name}`, branch = process.env.GITHUB_REF_NAME || 'main';
process.chdir(repoRoot);
const who = process.env.GITHUB_ACTOR || 'nitroxyde', id = process.env.GITHUB_ACTOR_ID;
sh(`git config user.name "${who}"`);
sh(`git config user.email "${id ? id + '+' : ''}${who}@users.noreply.github.com"`);
for (let attempt = 1; ; attempt++) {
  sh(`git fetch origin ${branch}`);
  sh(`git reset --hard origin/${branch}`);
  const j = JSON.parse(fs.readFileSync(vf, 'utf8'));
  j.files = { ...j.files, android: url }; j.sha256 = { ...j.sha256, android: sha }; j.size = { ...j.size, android: buf.length };
  j.android = { version, file: url, page: 'https://www.nitroxyde.fr/telecharger#android', sha256: sha, size: buf.length, notes };
  fs.writeFileSync(vf, JSON.stringify(j, null, 2) + '\n');
  sh('git add nitroxyde-site/version.json');
  if (ok('git diff --cached --quiet')) { console.log('version.json déjà à jour.'); process.exit(0); }
  sh(`git commit -m "Android ${version} disponible au téléchargement"`);
  if (ok(`git push origin HEAD:${branch}`)) { console.log(`\nversion.json → Android ${version} · ${(buf.length / 1048576).toFixed(1)} Mo · ${sha}`); process.exit(0); }
  if (attempt >= 5) { console.error('Envoi de version.json impossible après 5 essais.'); process.exit(1); }
  Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 6000);   // pause de 6 s avant de réessayer
}
