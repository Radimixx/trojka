#!/usr/bin/env bash
# Smoke test zmenšeného (R8) buildu: dohraje celý level, otevře obchod, hlídá pády.
set -euo pipefail
PKG=cz.radimixx.trojka.qa
ACT=cz.radimixx.trojka.MainActivity
adb install -r app/build/outputs/apk/qa/app-qa.apk
adb logcat -c
adb shell am start -n $PKG/$ACT --es screen game --ei level 7 --ei autoplay 300
sleep 75
adb exec-out screencap -p > shots/qa-level7-end.png
adb shell am force-stop $PKG
adb shell am start -n $PKG/$ACT --es screen shop
sleep 8
adb shell am force-stop $PKG
adb shell am start -n $PKG/$ACT
sleep 6
if adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime: .*$PKG" ; then
  echo "QA build crashed"; exit 1
fi
adb shell pidof $PKG && echo "QA smoke test OK"
