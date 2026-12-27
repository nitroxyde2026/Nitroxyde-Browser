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
xcodebuild test -project Nitroxyde.xcodeproj -scheme Nitroxyde -destination "id=$ID" -derivedDataPath build -resultBundlePath res.xcresult > $S/tests.txt 2>&1
CODE=$?
kill $LOG
grep -E "error:|Test Case|NX " $S/tests.txt | tee -a $S/journal.txt
xcrun xcresulttool export attachments --path res.xcresult --output-path captures
node outils/captures.js ranger captures $S
for f in $S/*.png; do sips -Z 1100 "$f" > /dev/null; done
exit $CODE
