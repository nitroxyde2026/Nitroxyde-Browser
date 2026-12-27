#!/bin/bash
# Rassemble les fichiers partagés avec Android et le PC, puis génère les règles du bloqueur et le projet Xcode.
set -euo pipefail
cd "$(dirname "$0")/.."
NAV=../nitroxyde-site/navigateur
rm -rf App/web && mkdir -p App/web/shared App/web/music App/web/themes
cp ../android/app/src/main/assets/newtab.html ../android/app/src/main/assets/settings.html App/web/
for f in walls.js theme.css intro.html launch.html logo.png icon.png; do cp "$NAV/src/$f" App/web/shared/; done
cp "$NAV"/music/*.mp3 App/web/music/
for t in tron matrix outrun; do mkdir -p "App/web/themes/$t"; cp "$NAV/themes/$t"/*.mp3 "App/web/themes/$t/"; done
[ -f App/filtres/infos.json ] || node outils/filtres.js App/filtres
xcodegen generate
