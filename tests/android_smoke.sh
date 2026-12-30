#!/bin/bash
# Android çökme testi: APK'yı sanal telefona kurar, açar, döndürür, arka plana alır,
# ekranı kapatıp açar, rastgele dokunuşlar yapar ve çökme olup olmadığına bakar.
set -x
APK=$(ls cikti/*.apk | head -1)
PKG=com.mehmetalisahin.zikirmatikpro
# Ezan ses dosyaları APK içinde olmalı
unzip -l "$APK" | grep -E '\.ogg' || { echo "EZAN SES DOSYASI YOK"; exit 1; }
adb install -r "$APK" || exit 1
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb logcat -c
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 20
for i in 1 2 3; do adb shell input tap 540 1200; sleep 0.3; done
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 4
adb shell settings put system user_rotation 0; sleep 4
adb shell input keyevent KEYCODE_HOME; sleep 3
adb shell input keyevent KEYCODE_POWER; sleep 3
adb shell input keyevent KEYCODE_WAKEUP; sleep 3
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1; sleep 6
adb shell monkey -p $PKG --pct-syskeys 0 --throttle 150 -s 42 400 || true
sleep 5
adb logcat -d > logcat.txt || true
adb logcat -d -b crash > crash.txt || true
if grep -E "FATAL EXCEPTION|ANR in" -A3 logcat.txt crash.txt | grep -q -E "$PKG|zikirwidget"; then
  echo "UYGULAMA COKTU"
  grep -A30 "FATAL EXCEPTION" logcat.txt | head -80
  exit 1
fi
if ! adb shell pidof $PKG >/dev/null; then
  adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1; sleep 8
  adb shell pidof $PKG >/dev/null || { echo "UYGULAMA ACILMIYOR"; exit 1; }
fi
echo "Cokme yok"
