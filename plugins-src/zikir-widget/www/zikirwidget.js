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
    consume: function (ok, err) {
        exec(ok || function () {}, err || function () {}, 'ZikirWidget', 'consume', []);
    }
};
