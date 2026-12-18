#!/usr/bin/env bash
# Pořídí skutečné screenshoty hry v emulátoru (1080x1920) pro Google Play.
set -euo pipefail
PKG=cz.radimixx.trojka.debug
ACT=cz.radimixx.trojka.MainActivity
mkdir -p shots
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global window_animation_scale 1
adb shell "cmd overlay enable com.android.internal.systemui.navbar.gestural" || true

shot() { # name, extra args, wait
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/$ACT $2 >/dev/null
  sleep "$3"
  adb exec-out screencap -p > "shots/$1.png"
  echo "captured $1"
}

shot 01-menu "" 6
shot 02-level-start "--es screen game --ei level 3" 7
shot 03-pyramid-dock "--es screen game --ei level 16 --ei autoplay 5" 12
shot 04-hromada "--es screen game --ei level 20 --ei autoplay 4" 11
shot 05-diamant "--es screen game --ei level 33 --ei autoplay 6" 13
shot 06-obchod "--es screen shop" 6
