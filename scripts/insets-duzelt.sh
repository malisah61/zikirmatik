#!/bin/bash
# cordova-android 15: CordovaActivity, WebView'in LayoutParams'ini FrameLayout'a cast ediyor.
# admob-plus banner WebView'i LinearLayout'a tasiyinca ClassCastException ile cokuyor.
# Cozum: cast'i her iki layout'un ortak ust sinifi MarginLayoutParams'a cevir.
set -e
F=$(find platforms/android/CordovaLib -name CordovaActivity.java | head -1)
echo "Dosya: $F"
grep -n 'FrameLayout.LayoutParams' "$F" || true
perl -pi -e 's/\(\s*FrameLayout\.LayoutParams\s*\)\s*(\w+)\.getLayoutParams\(\)/(android.view.ViewGroup.MarginLayoutParams) $1.getLayoutParams()/g; s/FrameLayout\.LayoutParams(\s+\w+\s*=\s*\(android\.view\.ViewGroup\.MarginLayoutParams\))/android.view.ViewGroup.MarginLayoutParams$1/g' "$F"
echo "--- sonra:"
grep -n 'MarginLayoutParams\|FrameLayout.LayoutParams' "$F" || true
if grep -q '(FrameLayout.LayoutParams) *[a-zA-Z]*\.getLayoutParams' "$F"; then echo "DUZELTME UYGULANAMADI"; exit 1; fi
