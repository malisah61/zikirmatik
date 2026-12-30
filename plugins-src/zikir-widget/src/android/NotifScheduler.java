package com.mehmetalisahin.zikirwidget;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * Yerel bildirimler: namaz vakti, vakitten sonra tesbihat, günlük zikir hatırlatıcı, hedef hatırlatıcı.
 * Ayarlar ve gün gün namaz vakitleri uygulamadan "setTimes" ile gelir (SharedPreferences).
 * Önümüzdeki ~2 günün olayları kurulur; her bildirimde, açılışta, telefon yeniden başlayınca
 * ve saat/saat dilimi değişince yeniden hesaplanır.
 */
public class NotifScheduler extends BroadcastReceiver {

    static final String ACTION_FIRE = "com.mehmetalisahin.zikirwidget.NOTIF";
    static final String ACTION_MUTE = "com.mehmetalisahin.zikirwidget.MUTE";
    static final String CHANNEL = "zikir_bildirim";
    static final int ID_PRAYER = 100;
    private static final int BASE_CODE = 7000;
    private static final int MAX_ALARMS = 24;

    private static final String[][] VAKITLER = {
        { "imsak", "Fajr", "İmsak" }, { "ogle", "Dhuhr", "Öğle" }, { "ikindi", "Asr", "İkindi" },
        { "aksam", "Maghrib", "Akşam" }, { "yatsi", "Isha", "Yatsı" }
    };

    // ---------------- Alıcı: bildirim zamanı geldi / telefon açıldı / saat değişti ----------------
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String a = intent != null ? intent.getAction() : null;
        if (ACTION_MUTE.equals(a)) {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(ID_PRAYER);
            return;
        }
        if (ACTION_FIRE.equals(a)) {
            String kind = intent.getStringExtra("kind");
            String title = intent.getStringExtra("title");
            String text = intent.getStringExtra("text");
            if ("goal".equals(kind)) {
                SharedPreferences p = prefs(ctx);
                int target = p.getInt("target", 0);
                int count = (!p.getBoolean("reset_daily", true) || Zaman.dayKey(ctx).equals(p.getString("date", ""))) ? p.getInt("count", 0) : 0;
                if (target <= 0 || count >= target) { reschedule(ctx); return; }
                title = "🎯 Hedefin yarım kaldı";
                text = p.getString("name", "Zikir") + ": " + count + " / " + target + ". Tamamlamak için dokun.";
            }
            post(ctx, kind, title, text, intent.getStringExtra("sound"));
        }
        reschedule(ctx);
    }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(ZikirWidgetProvider.PREFS, Context.MODE_PRIVATE);
    }

    static boolean canExact(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    // ---------------- Bildirim gösterme ----------------
    // Ses seçenekleri: "ezan_tam", "ezan_kisa", "bildirim", "sessiz". Android'de kanal sesi sonradan değişmediği için
    // her ses ayrı bir kanaldır.
    static String channelFor(Context ctx, String sound) {
        if (sound == null) sound = "bildirim";
        if (Build.VERSION.SDK_INT < 26) return CHANNEL;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        String id, name;
        switch (sound) {
            case "ezan_tam": id = "zk_ezan_tam"; name = "Ezan (tam)"; break;
            case "ezan_kisa": id = "zk_ezan_kisa"; name = "Ezan (kısa)"; break;
            case "sessiz": id = "zk_sessiz"; name = "Sessiz hatırlatmalar"; break;
            default: id = CHANNEL; name = "Vakit ve zikir hatırlatmaları"; sound = "bildirim";
        }
        if (nm != null && nm.getNotificationChannel(id) == null) {
            NotificationChannel ch = new NotificationChannel(id, name,
                    "sessiz".equals(sound) ? NotificationManager.IMPORTANCE_DEFAULT : NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Namaz vakti, tesbihat ve zikir hatırlatmaları");
            if (sound.startsWith("ezan")) {
                int res = ctx.getResources().getIdentifier(sound, "raw", ctx.getPackageName());
                if (res != 0) {
                    Uri uri = Uri.parse("android.resource://" + ctx.getPackageName() + "/" + res);
                    ch.setSound(uri, new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
                }
            } else if ("sessiz".equals(sound)) {
                ch.setSound(null, null);
                ch.enableVibration(true);
            }
            nm.createNotificationChannel(ch);
        }
        return id;
    }

    static void post(Context ctx, String kind, String title, String text) { post(ctx, kind, title, text, "bildirim"); }

    static void post(Context ctx, String kind, String title, String text, String sound) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String channel = channelFor(ctx, sound);
            Intent open = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
            PendingIntent pi = open != null ? PendingIntent.getActivity(ctx, 11, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE) : null;
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(ctx, channel) : new Notification.Builder(ctx);
            b.setSmallIcon(ctx.getApplicationInfo().icon)
             .setContentTitle(title)
             .setContentText(text)
             .setStyle(new Notification.BigTextStyle().bigText(text))
             .setAutoCancel(true)
             .setContentIntent(pi);
            boolean ezan = sound != null && sound.startsWith("ezan");
            if (ezan) {
                // Bildirimi kapatınca ya da "Sustur"a basınca ezan susar
                PendingIntent mute = PendingIntent.getBroadcast(ctx, 12,
                        new Intent(ctx, NotifScheduler.class).setAction(ACTION_MUTE), PendingIntent.FLAG_IMMUTABLE);
                b.addAction(new Notification.Action.Builder(null, "🔇 Sustur", mute).build());
                b.setDeleteIntent(mute);
                if (Build.VERSION.SDK_INT >= 21) b.setCategory(Notification.CATEGORY_ALARM);
            }
            if (Build.VERSION.SDK_INT < 26) {
                b.setPriority(Notification.PRIORITY_HIGH);
                if (ezan) {
                    int res = ctx.getResources().getIdentifier(sound, "raw", ctx.getPackageName());
                    if (res != 0) b.setSound(Uri.parse("android.resource://" + ctx.getPackageName() + "/" + res));
                    b.setDefaults(Notification.DEFAULT_VIBRATE);
                } else if ("sessiz".equals(sound)) b.setDefaults(Notification.DEFAULT_VIBRATE);
                else b.setDefaults(Notification.DEFAULT_ALL);
            }
            int id = ("prayer".equals(kind) ? ID_PRAYER : "pre".equals(kind) ? 150 : "tesbihat".equals(kind) ? 200 : "goal".equals(kind) ? 300 : "daily".equals(kind) ? 400 : 500);
            nm.notify(id, b.build());
        } catch (Exception ignored) { }
    }

    // ---------------- Zamanlama ----------------
    private static class Olay implements Comparable<Olay> {
        long at; String kind, title, text, sound = "bildirim";
        Olay(long at, String kind, String title, String text) { this.at = at; this.kind = kind; this.title = title; this.text = text; }
        Olay snd(String s) { if (s != null) this.sound = s; return this; }
        public int compareTo(Olay o) { return Long.compare(at, o.at); }
    }

    private static long at(Calendar day, int minutes) {
        Calendar c = (Calendar) day.clone();
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static List<Olay> olaylar(Context ctx) {
        List<Olay> list = new ArrayList<>();
        SharedPreferences p = prefs(ctx);
        JSONObject cfg;
        JSONObject times;
        try {
            cfg = new JSONObject(p.getString("notif_cfg", "{}"));
            times = new JSONObject(p.getString("times_json", "{}"));
        } catch (Exception e) { return list; }
        long now = System.currentTimeMillis();
        Calendar day = Calendar.getInstance();
        for (int d = 0; d < 3; d++) {
            String ds = Zaman.fmt(day);
            JSONObject t = times.optJSONObject(ds);
            JSONObject pr = cfg.optJSONObject("pr");
            if (t != null) {
                for (String[] v : VAKITLER) {
                    int m = Zaman.minutes(t.optString(v[1], ""));
                    if (m < 0) continue;
                    String hm = String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60);
                    boolean vakitAcik = pr == null || pr.optBoolean(v[0], true);
                    String remSound = cfg.optString("remSound", "bildirim");
                    if (cfg.optBoolean("prOn", false) && vakitAcik) {
                        list.add(new Olay(at(day, m), "prayer", "🕌 " + v[2] + " vakti",
                                v[2] + " vakti girdi (" + hm + "). Allah kabul etsin.").snd(cfg.optString("prSound", "ezan_kisa")));
                    }
                    int pre = cfg.optInt("preMin", 0);
                    if (pre > 0 && vakitAcik) {
                        list.add(new Olay(at(day, m) - pre * 60000L, "pre", "⏳ " + v[2] + " vaktine " + pre + " dk",
                                v[2] + " vakti " + hm + "'de giriyor. Hazırlanmayı unutma.").snd(remSound));
                    }
                    if (cfg.optBoolean("tesOn", false) && (pr == null || pr.optBoolean(v[0], true))) {
                        int after = Math.max(5, cfg.optInt("tesMin", 20));
                        list.add(new Olay(at(day, m) + after * 60000L, "tesbihat", "📿 Tesbihat vakti",
                                v[2] + " namazından sonra tesbihatını unutma (Sübhanallah 33, Elhamdülillah 33, Allahu Ekber 33).").snd(remSound));
                    }
                }
            }
            if (cfg.optBoolean("dailyOn", false)) {
                JSONArray arr = cfg.optJSONArray("daily");
                if (arr != null) for (int i = 0; i < arr.length(); i++) {
                    int m = Zaman.minutes(arr.optString(i, ""));
                    if (m >= 0) list.add(new Olay(at(day, m), "daily", "📿 Zikir vakti", "Bugünkü zikrini çektin mi? Bir dokunuşla başla.").snd(cfg.optString("remSound", "bildirim")));
                }
            }
            if (cfg.optBoolean("goalOn", false)) {
                int m = Zaman.minutes(cfg.optString("goal", "20:00"));
                if (m >= 0) list.add(new Olay(at(day, m), "goal", "🎯 Hedef", "").snd(cfg.optString("remSound", "bildirim")));
            }
            day.add(Calendar.DAY_OF_MONTH, 1);
        }
        List<Olay> future = new ArrayList<>();
        for (Olay o : list) if (o.at > now + 5000) future.add(o);
        Collections.sort(future);
        return future;
    }

    static void reschedule(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            SharedPreferences p = prefs(ctx);
            int old = p.getInt("alarm_n", 0);
            for (int i = 0; i < Math.max(old, MAX_ALARMS) + 1; i++) {
                PendingIntent pi = PendingIntent.getBroadcast(ctx, BASE_CODE + i, new Intent(ctx, NotifScheduler.class).setAction(ACTION_FIRE),
                        PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
                if (pi != null) { am.cancel(pi); pi.cancel(); }
            }
            List<Olay> list = olaylar(ctx);
            int n = Math.min(list.size(), MAX_ALARMS);
            boolean exact = canExact(ctx);
            for (int i = 0; i < n; i++) {
                Olay o = list.get(i);
                Intent it = new Intent(ctx, NotifScheduler.class).setAction(ACTION_FIRE)
                        .putExtra("kind", o.kind).putExtra("title", o.title).putExtra("text", o.text).putExtra("sound", o.sound);
                PendingIntent pi = PendingIntent.getBroadcast(ctx, BASE_CODE + i, it,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                if (exact && Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, o.at, pi);
                else if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, o.at, pi);
                else am.setExact(AlarmManager.RTC_WAKEUP, o.at, pi);
            }
            p.edit().putInt("alarm_n", n).apply();
        } catch (Exception ignored) { }
    }
}
