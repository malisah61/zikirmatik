# Zikirmatik Pro: Tesbih & Vakit

Namaz vakitlerine göre zikir takibi, takvim, seri ve gece modu olan zikirmatik uygulaması (Cordova).

Google Play: https://play.google.com/store/apps/details?id=com.mehmetalisahin.zikirmatikpro

## Derleme

`main` dalına her gönderimde GitHub Actions uygulamayı otomatik derler ve **Releases** bölümüne koyar:

- `.aab` → Google Play Console'a yüklenecek dosya
- `.apk` → telefona doğrudan kurup denemek için

İmzalı sürüm için depo ayarlarında iki gizli değer (Settings → Secrets and variables → Actions) gerekir:

- `KEYSTORE_BASE64` — yükleme anahtarının base64 hali
- `KEYSTORE_PASSWORD` — anahtar şifresi

Bunlar yoksa sadece deneme (debug) APK'sı üretilir. İmza anahtarı bu depoya **asla** konmaz.

## Klasörler

- `www/` — uygulamanın kendisi (index.html)
- `config.xml` — Cordova ayarları, eklentiler, AdMob uygulama kimliği
- `res/icon.png` — Android ikonu
- `resources/` — VoltBuilder için ikon ve açılış ekranı şablonları
