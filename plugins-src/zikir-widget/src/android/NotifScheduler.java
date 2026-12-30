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
    static final String CHANNEL = "zikir_bildirim";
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
        if (ACTION_FIRE.equals(a)) {
            String kind = intent.getStringExtra("kind");
            String title = intent.getStringExtra("title");
            String text = intent.getStringExtra("text");
            if ("goal".equals(kind)) {
                SharedPreferences p = prefs(ctx);
                int target = p.getInt("target", 0);
                int count = Zaman.dayKey(ctx).equals(p.getString("date", "")) ? p.getInt("count", 0) : 0;
                if (target <= 0 || count >= target) { reschedule(ctx); return; }
                title = "🎯 Hedefin yarım kaldı";
                text = p.getString("name", "Zikir") + ": " + count + " / " + target + ". Tamamlamak için dokun.";
            }
            post(ctx, kind, title, text);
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
    static void post(Context ctx, String kind, String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "Vakit ve zikir hatırlatmaları", NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("Namaz vakti, tesbihat ve zikir hatırlatmaları");
                nm.createNotificationChannel(ch);
            }
            Intent open = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
            PendingIntent pi = open != null ? PendingIntent.getActivity(ctx, 11, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE) : null;
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(ctx, CHANNEL) : new Notification.Builder(ctx);
            b.setSmallIcon(ctx.getApplicationInfo().icon)
             .setContentTitle(title)
             .setContentText(text)
             .setStyle(new Notification.BigTextStyle().bigText(text))
             .setAutoCancel(true)
             .setContentIntent(pi);
            if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
            int id = ("prayer".equals(kind) ? 100 : "tesbihat".equals(kind) ? 200 : "goal".equals(kind) ? 300 : "daily".equals(kind) ? 400 : 500);
            nm.notify(id, b.build());
        } catch (Exception ignored) { }
    }

    // ---------------- Zamanlama ----------------
    private static class Olay implements Comparable<Olay> {
        long at; String kind, title, text;
        Olay(long at, String kind, String title, String text) { this.at = at; this.kind = kind; this.title = title; this.text = text; }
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
                    if (cfg.optBoolean("prOn", false) && (pr == null || pr.optBoolean(v[0], true))) {
                        list.add(new Olay(at(day, m), "prayer", "🕌 " + v[2] + " vakti",
                                v[2] + " vakti girdi (" + hm + "). Allah kabul etsin."));
                    }
                    if (cfg.optBoolean("tesOn", false) && (pr == null || pr.optBoolean(v[0], true))) {
                        int after = Math.max(5, cfg.optInt("tesMin", 20));
                        list.add(new Olay(at(day, m) + after * 60000L, "tesbihat", "📿 Tesbihat vakti",
                                v[2] + " namazından sonra tesbihatını unutma (Sübhanallah 33, Elhamdülillah 33, Allahu Ekber 33)."));
                    }
                }
            }
            if (cfg.optBoolean("dailyOn", false)) {
                JSONArray arr = cfg.optJSONArray("daily");
                if (arr != null) for (int i = 0; i < arr.length(); i++) {
                    int m = Zaman.minutes(arr.optString(i, ""));
                    if (m >= 0) list.add(new Olay(at(day, m), "daily", "📿 Zikir vakti", "Bugünkü zikrini çektin mi? Bir dokunuşla başla."));
                }
            }
            if (cfg.optBoolean("goalOn", false)) {
                int m = Zaman.minutes(cfg.optString("goal", "20:00"));
                if (m >= 0) list.add(new Olay(at(day, m), "goal", "🎯 Hedef", ""));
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
                        .putExtra("kind", o.kind).putExtra("title", o.title).putExtra("text", o.text);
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
