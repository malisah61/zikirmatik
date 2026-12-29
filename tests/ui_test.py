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
  openAppSettings(){__calls.push(['openAppSettings'])}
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

        # Zikir günü sınırı (imsak)
        sonuc = pg.evaluate("""() => {
            const R = Date; const out = [];
            db.settings.prayerTimes = Object.assign({}, db.settings.prayerTimes || {}, {Fajr:'06:45', Dhuhr:'12:30', Asr:'15:00', Maghrib:'17:20', Isha:'18:50'});
            for (const [iso, beklenen] of [['2026-12-27T03:00:00','2026-12-26'],['2026-12-27T06:45:00','2026-12-27'],['2027-01-01T01:00:00','2026-12-31']]) {
                window.Date = class extends R { constructor(...a){ a.length ? super(...a) : super(iso); } static now(){ return new R(iso).getTime(); } };
                out.push([iso, getTodayString(), beklenen, getAktifVakit()]);
            }
            window.Date = R; return out; }""")
        for iso, got, exp, vakit in sonuc:
            if got == exp: tamam(f'{iso} -> {got} ({vakit})')
            else: hata(f'Zikir günü hatalı: {iso} -> {got} (beklenen {exp})')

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
