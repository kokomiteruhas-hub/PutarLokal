#!/bin/sh
# Pasang APK di emulator, buat contoh video, buka aplikasi, lalu cari crash.
set -e
PKG=id.putarlokal.app
adb shell mkdir -p /sdcard/Movies
adb shell screenrecord --time-limit 5 /sdcard/Movies/lanskap.mp4
adb shell screenrecord --time-limit 5 --size 720x1280 /sdcard/Movies/tegak.mp4
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Movies/lanskap.mp4
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Movies/tegak.mp4
echo "== PASANG =="
adb install app/build/outputs/apk/release/app-release.apk
adb shell pm grant $PKG android.permission.READ_MEDIA_VIDEO
adb logcat -c
echo "== BUKA =="
adb shell am start -W -n $PKG/.MainActivity
sleep 15
adb shell uiautomator dump /sdcard/ui.xml
adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]\+"' | head -30
echo "== CEK CRASH =="
if adb logcat -d -b crash | grep -q "$PKG"; then adb logcat -d -b crash; exit 1; fi
adb shell pidof $PKG
echo "LULUS: terpasang dan terbuka tanpa crash"
