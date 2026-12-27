#!/bin/bash
# Construit l'application pour iPhone, sans signature, et en fait un fichier .ipa
set -euo pipefail
cd "$(dirname "$0")/.."
S=../sortie
if ! xcodebuild -project Nitroxyde.xcodeproj -scheme Nitroxyde -configuration Release -sdk iphoneos -derivedDataPath build CODE_SIGNING_ALLOWED=NO build > $S/construction.txt 2>&1; then
  grep -E "error:" $S/construction.txt | sort -u | tee -a $S/journal.txt
  tail -30 $S/construction.txt | cut -c1-300 >> $S/journal.txt
  exit 1
fi
grep -E "App/.*warning:" $S/construction.txt | sort -u | head -40 >> $S/journal.txt || true
rm -rf ipa && mkdir -p ipa/Payload
cp -R build/Build/Products/Release-iphoneos/Nitroxyde.app ipa/Payload/
(cd ipa && zip -qry Nitroxyde-iOS.ipa Payload)
ls -l ipa | tee -a $S/journal.txt
shasum -a 256 ipa/Nitroxyde-iOS.ipa | tee -a $S/journal.txt
