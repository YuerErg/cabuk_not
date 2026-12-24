#!/usr/bin/env bash
set -uo pipefail
adb logcat -G 8M; adb logcat -c
gradle connectedDebugAndroidTest > test.txt 2>&1; T=$?
grep -E "FAILED|Error|Exception|expected|Tests " test.txt | cut -c1-300 | head -30
adb logcat -d -s EKRAN | grep -o 'EKRAN *: .*' | sed 's/EKRAN *: /##/'
adb uninstall com.yuererg.cabuknot >/dev/null 2>&1; adb logcat -c
timeout 1500 python3 ci/arayuz.py app/build/outputs/apk/release/app-release.apk; U=$?
[ $U = 0 ] || adb logcat -d '*:W' | grep -iE 'cabuknot|AndroidRuntime' | tail -40
echo "cihaz testi=$T arayüz=$U"
exit $((T + U))
