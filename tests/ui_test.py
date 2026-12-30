"""
Zikirmatik arayüz testi: her sürümden önce GitHub'da otomatik çalışır.
Başarısız olursa APK/AAB yayınlanmaz.
"""
import os, sys
from playwright.sync_api import sync_playwright

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', 'www', 'index.html'))
URL = 'file://' + ROOT
CHROME = os.environ.get('CHROME_PATH')  # yerelde /usr/bin/google-chrome

# Android eklentisini taklit eder (kayan balon / puan kartları görünsün diye)
MOCK = """
window.__calls = [];
window.ZikirWidget = {
  update(o){__calls.push(['update',o])}, vibrate(){}, consume(ok){ok&&ok(0)},
  floatStart(ok){__calls.push(['floatStart']); ok&&ok('on')}, floatStop(ok){__calls.push(['floatStop']); ok&&ok('off')},
  floatStatus(ok){ok&&ok({on:false,permission:true})}, review(){}, openStore(){__calls.push(['openStore'])},
  openAppSettings(){__calls.push(['openAppSettings'])},
  setTimes(o){__calls.push(['setTimes',o])}, notifPermission(ok){__calls.push(['notifPermission']); ok&&ok(1)},
  notifStatus(ok){ok&&ok({notif:true,exact:false})}, openExactSettings(){}, testNotif(){__calls.push(['testNotif'])},
  previewSound(n,ok){__calls.push(['previewSound',n]); ok&&ok('playing')}, stopPreview(){__calls.push(['stopPreview'])}
};
"""

hatalar = []
def hata(msg):
    hatalar.append(msg); print('  ❌', msg)
def tamam(msg):
    print('  ✅', msg)

UNCOVERED_JS = """
() => {
  const page = document.querySelector('.active-page');
  const els = [...page.querySelectorAll('button, input, select, a, [onclick]')];
  const sorunlu = [];
  for (const el of els) {
    const st = getComputedStyle(el);
    if (st.display === 'none' || st.visibility === 'hidden' || el.offsetParent === null) continue;
    if (el.type === 'file') continue;
    el.scrollIntoView({block: 'center'});
    const r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) continue;
    const x = r.left + r.width / 2, y = r.top + r.height / 2;
    const top = document.elementFromPoint(x, y);
    const ok = top && (top === el || el.contains(top) || (top.closest && top.closest('label') && top.closest('label').contains(el)) || (el.closest('label') && el.closest('label').contains(top)));
    if (!ok) sorunlu.push((el.innerText || el.id || el.tagName).trim().slice(0, 40) + ' <- ' + (top ? (top.id || top.tagName + '.' + top.className) : 'yok'));
  }
  return sorunlu;
}
"""

def sayfa_kontrol(pg, ad):
    s = pg.evaluate(UNCOVERED_JS)
    if s: hata(f'{ad}: üstü kapalı / basılamayan öğe: {s}')
    else: tamam(f'{ad}: tüm butonlar basılabilir')

def aktif(pg):
    return pg.evaluate("document.querySelector('.active-page').id")

def tikla_metin(pg, metin):
    loc = pg.locator(f'.active-page >> text="{metin}"').first
    loc.scroll_into_view_if_needed()
    bb = loc.bounding_box()
    pg.mouse.click(bb['x'] + bb['width'] / 2, bb['y'] + bb['height'] / 2)
    pg.wait_for_timeout(250)

def calistir(viewport, karanlik=False):
    print(f'\n=== Ekran {viewport["width"]}x{viewport["height"]}' + (' (gece modu)' if karanlik else '') + ' ===')
    with sync_playwright() as pw:
        b = pw.chromium.launch(**({'executable_path': CHROME} if CHROME else {}))
        ctx = b.new_context(viewport=viewport, has_touch=True)
        ctx.add_init_script(MOCK)
        pg = ctx.new_page()
        js_hatalari = []
        pg.on('pageerror', lambda e: js_hatalari.append(str(e)))
        pg.on('dialog', lambda d: d.accept())
        pg.goto(URL); pg.wait_for_timeout(500)
        pg.evaluate("document.dispatchEvent(new Event('deviceready'))"); pg.wait_for_timeout(300)
        if karanlik:
            pg.evaluate("if(!db.settings.dark) toggleDarkMode()")

        # Ana sayfa
        sayfa_kontrol(pg, 'Ana sayfa')
        once = pg.evaluate("db.items[db.activeIdx] ? db.items[db.activeIdx].total : -1")
        for _ in range(3):
            pg.locator('#tap-btn').click(); pg.wait_for_timeout(60)
        sonra = pg.evaluate("db.items[db.activeIdx] ? db.items[db.activeIdx].total : -1")
        if sonra == once + 3: tamam('TIKLA butonu sayacı artırıyor')
        else: hata(f'TIKLA sayacı artırmadı ({once} -> {sonra})')

        # İstatistik
        tikla_metin(pg, '📊 İstatistik')
        if aktif(pg) == 'history-page': tamam('İstatistik açılıyor')
        else: hata('İstatistik açılmadı')
        etiketler = pg.evaluate("[...document.querySelectorAll('#chart-container .chart-label')].map(e=>e.innerText)")
        if len(etiketler) == 7 and len(set(etiketler)) == 7: tamam(f'Grafik gün adları doğru {etiketler}')
        else: hata(f'Grafik gün adları hatalı: {etiketler}')
        sayfa_kontrol(pg, 'İstatistik')
        pg.locator('.calendar-day').nth(10).click(); pg.wait_for_timeout(150)
        if pg.evaluate("document.getElementById('day-detail-panel').style.display") == 'block': tamam('Takvim gün detayı açılıyor')
        else: hata('Takvim gün detayı açılmadı')
        tikla_metin(pg, '◀ Önceki') if pg.locator('.active-page >> text="◀ Önceki"').count() else None
        tikla_metin(pg, '⬅️ Geri')
        if aktif(pg) != 'home-page': hata('İstatistikten geri dönülemedi')

        # Liste ve hazır zikirler
        for buton, sayfa in [('📂 Liste', 'list-page'), ('⚙️ Ayarlar', 'settings-page')]:
            tikla_metin(pg, buton)
            if aktif(pg) == sayfa: tamam(f'{buton} açılıyor')
            else: hata(f'{buton} açılmadı')
            sayfa_kontrol(pg, buton)
            if sayfa == 'settings-page':
                for cb, key in [('#s-on', 'sound'), ('#v-on', 'vib')]:
                    v0 = pg.evaluate(f"!!db.settings.{key}")
                    pg.locator(cb).click(); pg.wait_for_timeout(100)
                    v1 = pg.evaluate(f"!!db.settings.{key}")
                    if v1 != v0: tamam(f'{key} ayarı değişiyor')
                    else: hata(f'{key} ayarı değişmiyor')
                if pg.locator('#float-info').is_visible() and pg.locator('#rate-info').is_visible(): tamam('Kayan balon ve puan kartları görünüyor')
                else: hata('Kayan balon / puan kartı görünmüyor')
                pg.locator('#float-on').click(); pg.wait_for_timeout(200)
                pg.locator('text=⭐ Puan ver ve yorum yaz').click(); pg.wait_for_timeout(100)
                calls = [c[0] for c in pg.evaluate("__calls")]
                if 'floatStart' in calls and 'openStore' in calls: tamam('Balon açma ve puan butonu eklentiye ulaşıyor')
                else: hata(f'Eklenti çağrıları eksik: {calls}')
                # Bildirim mesajı kaybolduktan sonra hiçbir şeyi kapatmamalı
                pg.wait_for_timeout(4300)
                sayfa_kontrol(pg, 'Ayarlar (bildirim kaybolduktan sonra)')
            pg.evaluate("showPage('home-page')"); pg.wait_for_timeout(150)
        sayfa_kontrol(pg, 'Ana sayfa (bildirimden sonra)')
        pg.evaluate("showPage('library-page')"); pg.wait_for_timeout(150)
        sayfa_kontrol(pg, 'Hazır zikirler')
        pg.evaluate("showPage('home-page')")

        # Gün ve vakit kuralları (iki mod)
        sonuc = pg.evaluate("""() => {
            const R = Date; const out = [];
            db.settings.timesByDate = {}; db.settings.prayerTimes = {Fajr:'06:45', Dhuhr:'12:30', Asr:'15:00', Maghrib:'17:20', Isha:'18:50'};
            const cases = [
              ['normal','2026-12-27T03:00:00','2026-12-27','yatsı'], ['normal','2026-12-26T23:59:00','2026-12-26','yatsı'],
              ['normal','2026-12-27T07:00:00','2026-12-27','imsak'], ['normal','2026-12-27T13:00:00','2026-12-27','ogle'],
              ['normal','2026-12-27T16:00:00','2026-12-27','ikindi'], ['normal','2026-12-27T18:00:00','2026-12-27','aksam'],
              ['namaz','2026-12-27T03:00:00','2026-12-26','yatsı'], ['namaz','2026-12-27T06:45:00','2026-12-27','imsak'],
              ['namaz','2027-01-01T01:00:00','2026-12-31','yatsı'] ];
            for (const [mode, iso, gun, vakit] of cases) {
                db.settings.dayMode = mode;
                window.Date = class extends R { constructor(...a){ a.length ? super(...a) : super(iso); } static now(){ return new R(iso).getTime(); } };
                out.push([mode, iso, getTodayString(), gun, getAktifVakit(), vakit]);
            }
            window.Date = R; db.settings.dayMode = 'normal'; return out; }""")
        for mode, iso, got, exp, v, vexp in sonuc:
            if got == exp and v == vexp: tamam(f'{mode}: {iso} -> {got} {v}')
            else: hata(f'{mode}: {iso} -> {got} {v} (beklenen {exp} {vexp})')

        # Uygulama kapalıyken (widget/balon) çekilenler doğru gün ve vakte yazılmalı
        r = pg.evaluate("""() => {
            const z = db.items[db.activeIdx], today = getTodayString(), dun = shiftDay(today, -1);
            const t0 = z.total, h0 = (z.history[dun] && z.history[dun].yatsı) || 0, b0 = (z.history[today] && z.history[today].total) || 0;
            const m = {}; m[dun + '|yatsi'] = 5; m[today + '|ogle'] = 3;
            applyPendingTaps(m);
            return [z.total - t0, z.history[dun].yatsı - h0, z.history[today].total - b0];
        }""")
        if r == [3, 5, 3]: tamam('Widget/balon sayıları doğru gün ve vakte yazılıyor (dün 5 yatsı, bugün 3)')
        else: hata(f'Widget/balon sayıları yanlış yere yazıldı: {r}')

        # Gün değişimi: telefon kapalıyken gün geçtiyse açılınca sayaç sıfırlanmalı
        r = pg.evaluate("""() => {
            const z = db.items[db.activeIdx]; z.total = 50; db.settings.lastDate = shiftDay(getTodayString(), -1);
            onReturn(); return [z.total, db.settings.lastDate === getTodayString(), document.getElementById('count-display').innerText];
        }""")
        if r[0] == 0 and r[1] and r[2] == '0': tamam('Ertesi gün açılınca sayaç hemen yeni güne geçiyor')
        else: hata(f'Gün değişimi hatalı: {r}')

        # Gün sonunda sıfırlama kapalıysa sayaç devam etmeli, istatistik yine gün gün tutulmalı
        r = pg.evaluate("""() => {
            const z = db.items[db.activeIdx]; db.settings.resetDaily = false; z.total = 40; db.settings.lastDate = shiftDay(getTodayString(), -1);
            onReturn(); const a = z.total; handleTap(); const b = z.total, h = z.history[getTodayString()].total;
            db.settings.resetDaily = true; return [a, b, h >= 1];
        }""")
        if r == [40, 41, True]: tamam('Sıfırlama kapalıyken sayaç ertesi gün devam ediyor, istatistik tutuluyor')
        else: hata(f'Sıfırlama kapalı modu hatalı: {r}')

        # Normal modda vakit sayıları gizli, namaz modunda görünür
        r = pg.evaluate("""() => { setDayMode('normal'); const a = getComputedStyle(document.getElementById('v-ogle')).display;
            setDayMode('namaz'); const b = getComputedStyle(document.getElementById('v-ogle')).display; setDayMode('normal'); return [a, b]; }""")
        if r[0] == 'none' and r[1] != 'none': tamam('Normal modda vakit sayıları gizli, namaz modunda görünür')
        else: hata(f'Mod görünümü hatalı: {r}')

        # Üstüne ekle: şu anki vakte eklenir
        pg.locator('#manual-count').fill('7'); pg.locator('#manual-count + button').click(); pg.wait_for_timeout(150)
        r = pg.evaluate("(() => { const z=db.items[db.activeIdx]; return [z.total, (z.history[getTodayString()]||{})[getAktifVakit()]||0]; })()")
        if r[0] >= 7 and r[1] >= 7: tamam(f'Üstüne ekle çalışıyor (bu vakitte {r[1]})')
        else: hata(f'Üstüne ekle çalışmadı: {r}')

        # Hazır zikirler: sayı seçerek ekleme
        pg.evaluate("showPage('library-page')"); pg.wait_for_timeout(150)
        n_items = pg.locator('#library-container .zikir-item').count()
        if n_items >= 30: tamam(f'Hazır zikir sayısı: {n_items}')
        else: hata(f'Hazır zikir az: {n_items}')
        pg.locator('#library-container .zikir-item', has_text='Rabbi Zidni İlma').first.click(); pg.wait_for_timeout(150)
        if pg.locator('#count-modal').is_visible(): tamam('Sayı seçme penceresi açılıyor')
        else: hata('Sayı seçme penceresi açılmadı')
        sayfa_kontrol(pg, 'Sayı seçme penceresi') if False else None
        pg.locator('#cm-count').fill('41'); pg.locator('#cm-ok').click(); pg.wait_for_timeout(200)
        r = pg.evaluate("(() => { const z=db.items[db.activeIdx]; return [z.name, z.target, document.querySelector('.active-page').id]; })()")
        if r[0] == 'Rabbi Zidni İlma' and r[1] == 41 and r[2] == 'home-page': tamam('Hazır zikir seçilen sayıyla eklendi (41)')
        else: hata(f'Hazır zikir eklenemedi: {r}')

        # Bildirim ayarları ve gün düzeni Android'e gidiyor
        pg.evaluate("showPage('settings-page')"); pg.wait_for_timeout(200)
        if pg.locator('#notif-card').is_visible(): tamam('Bildirim ayarları görünüyor')
        else: hata('Bildirim ayarları görünmüyor')
        pg.locator('#n-pr').click(); pg.locator('#dm-namaz').click(); pg.wait_for_timeout(200)
        pg.locator('#n-pre').select_option('15'); pg.locator('#n-pr-sound').select_option('ezan_tam'); pg.wait_for_timeout(100)
        pg.locator('#n-play').click(); pg.wait_for_timeout(100)
        if pg.evaluate("__calls.some(c=>c[0]==='previewSound' && c[1]==='ezan_tam')"): tamam('Ezan dinleme butonu çalışıyor')
        else: hata('Ezan dinleme butonu çalışmadı')
        calls = pg.evaluate("__calls.filter(c=>c[0]==='setTimes').map(c=>[c[1].dayMode, c[1].notif.prOn, c[1].notif.preMin, c[1].notif.prSound])")
        if calls and calls[-1] == ['namaz', True, 15, 'ezan_tam']: tamam('Gün düzeni ve bildirim ayarı Android tarafına gönderiliyor')
        else: hata(f'Ayarlar Android tarafına gitmedi: {calls[-3:]}')
        sayfa_kontrol(pg, 'Ayarlar (bildirimlerle)')
        pg.locator('#dm-normal').click(); pg.evaluate("showPage('home-page')")

        if js_hatalari: hata(f'JavaScript hataları: {js_hatalari}')
        else: tamam('JavaScript hatası yok')
        b.close()

for vp in [{'width': 360, 'height': 640}, {'width': 393, 'height': 851}, {'width': 412, 'height': 915}]:
    calistir(vp)
calistir({'width': 393, 'height': 851}, karanlik=True)

print()
if hatalar:
    print(f'TEST BAŞARISIZ: {len(hatalar)} sorun'); sys.exit(1)
print('TÜM TESTLER GEÇTİ')
