var exec = require('cordova/exec');

module.exports = {
    // Uygulamadaki güncel zikir bilgisini widget'a gönderir
    update: function (state, ok, err) {
        exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'update', [state]);
    },
    // Yerel (native) titreşim: sayı (ms) ya da desen dizisi [titre, dur, titre...]
    vibrate: function (pattern) {
        exec(function () {}, function () {}, 'ZikirWidget', 'vibrate', [pattern]);
    },
    // Widget'taki +1 butonuna uygulama kapalıyken kaç kez basıldığını alır ve sıfırlar
    // Kayan zikirmatik (diğer uygulamaların üzerinde balon)
    floatStart: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'floatStart', []); },
    floatStop: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'floatStop', []); },
    floatStatus: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'floatStatus', []); },
    setTimes: function (o, ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'setTimes', [o]); },
    notifPermission: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'notifPermission', []); },
    notifStatus: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'notifStatus', []); },
    openExactSettings: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'openExactSettings', []); },
    previewSound: function (name, ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'previewSound', [name]); },
    stopPreview: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'stopPreview', []); },
    testNotif: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'testNotif', []); },
    openStore: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'openStore', []); },
    openAppSettings: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'openAppSettings', []); },
    // Google Play uygulama içi puanlama penceresi
    review: function (ok, err) { exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'review', []); },
    consume: function (ok, err) {
        exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'consume', []);
    }
};
