#!/bin/bash
# Lance le parcours de Tests/ dans un simulateur d'iPhone et range les captures dans sortie/
set -uo pipefail
cd "$(dirname "$0")/.."
S=../sortie
ID=$(xcrun simctl list devices available -j | node outils/captures.js simulateur)
xcrun simctl list devices available | grep "$ID" | tee -a $S/journal.txt
xcrun simctl boot "$ID"
xcrun simctl bootstatus "$ID" > /dev/null
xcrun simctl spawn "$ID" log stream --predicate 'eventMessage CONTAINS "NX "' --style compact > $S/appli.txt 2>&1 &
LOG=$!
O="-project Nitroxyde.xcodeproj -scheme Nitroxyde -derivedDataPath build"
xcodebuild build-for-testing $O -destination "id=$ID" > $S/tests.txt 2>&1 || { grep "error:" $S/tests.txt | sort -u | tee -a $S/journal.txt; kill $LOG; exit 1; }

# Premier lancement sans l'outil de test : réveille le simulateur et donne des captures même si les essais échouent
xcrun simctl install "$ID" build/Build/Products/Debug-iphonesimulator/Nitroxyde.app
SIMCTL_CHILD_NX_RAZ=1 xcrun simctl launch "$ID" fr.nitroxyde.browser | tee -a $S/journal.txt
sleep 40; xcrun simctl io "$ID" screenshot $S/00-reveil.png
xcrun simctl spawn "$ID" launchctl list | grep nitroxyde | tee -a $S/journal.txt
xcrun simctl terminate "$ID" fr.nitroxyde.browser

# L'outil de test d'Apple abandonne parfois sur un simulateur qui vient de démarrer
for n in 1 2 3; do
  rm -rf res.xcresult
  xcodebuild test-without-building $O -destination "id=$ID" -resultBundlePath res.xcresult > $S/tests.txt 2>&1
  CODE=$?
  grep -q "Test Case" $S/tests.txt && break
  echo "essai $n : outil de test non démarré" | tee -a $S/journal.txt; sleep 30
done
kill $LOG
grep -E "error:|Test Case|NX " $S/tests.txt | tee -a $S/journal.txt
xcrun xcresulttool export attachments --path res.xcresult --output-path captures
node outils/captures.js ranger captures $S
for f in $S/*.png; do sips -Z 1100 "$f" > /dev/null; done
exit $CODE
