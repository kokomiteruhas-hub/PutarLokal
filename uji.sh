#!/bin/sh
# Pasang APK di emulator, buat contoh video, buka aplikasi, lalu cari crash.
set -e
PKG=id.putarlokal.app
adb shell mkdir -p /sdcard/Movies || true
# Contoh video hanya pelengkap; kalau gagal dibuat, uji pasang tetap jalan.
adb shell screenrecord --time-limit 5 /data/local/tmp/lanskap.mp4 || true
adb shell screenrecord --time-limit 5 --size 720x1280 /data/local/tmp/tegak.mp4 || true
for f in lanskap tegak; do
  adb shell cp /data/local/tmp/$f.mp4 /sdcard/Movies/$f.mp4 || true
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Movies/$f.mp4 || true
done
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
