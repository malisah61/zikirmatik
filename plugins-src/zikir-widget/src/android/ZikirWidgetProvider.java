package com.mehmetalisahin.zikirwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ZikirWidgetProvider extends AppWidgetProvider {

    public static final String PREFS = "zikir_widget";
    public static final String ACTION_PLUS = "com.mehmetalisahin.zikirwidget.PLUS";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            manager.updateAppWidget(id, build(context));
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && ACTION_PLUS.equals(intent.getAction())) {
            plusOne(context);
        }
    }

    // Widget ve kayan zikirmatik için ortak +1 (uygulama açılınca "pending" uygulamaya aktarılır)
    public static int plusOne(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String today = todayString(context);
        int count = prefs.getInt("count", 0);
        int todayTotal = prefs.getInt("today", 0);
        if (!today.equals(prefs.getString("date", ""))) {
            // Yeni gün: günlük toplam sıfırlanır; "gün sonunda sıfırla" açıksa sayaç da sıfırlanır
            if (prefs.getBoolean("reset_daily", true)) count = 0;
            todayTotal = 0;
        }
        // Uygulama kapalıyken çekilen her zikir, çekildiği gün ve vakitle saklanır
        String key = today + "|" + Zaman.vakit(context);
        String map = prefs.getString("pending_map", "{}");
        try {
            org.json.JSONObject o = new org.json.JSONObject(map);
            o.put(key, o.optInt(key, 0) + 1);
            map = o.toString();
        } catch (Exception e) {
            map = "{}";
        }
        prefs.edit()
            .putString("pending_map", map)
            .putInt("count", count + 1)
            .putInt("today", todayTotal + 1)
            .putString("date", today)
            .apply();
        updateAll(context);
        int n = count + 1, target = prefs.getInt("target", 0);
        if (prefs.getBoolean("vib", true)) {
            // Uygulamadaki gibi: hedefte uzun, hedefe 3 kala kısa üçlü titreşim
            if (target > 0 && n == target) vibrate(context, new long[] { 0, 200, 100, 200, 100, 200 });
            else if (target > 0 && target - n == 3) vibrate(context, new long[] { 0, 50, 50, 50 });
            else vibrate(context, new long[] { 0, 30 });
        }
        return n;
    }

    // Uygulama ve widget için ortak titreşim (Android 6-16 uyumlu)
    @SuppressWarnings("deprecation")
    public static void vibrate(Context context, long[] pattern) {
        try {
            Vibrator vib;
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vib = vm != null ? vm.getDefaultVibrator() : null;
            } else {
                vib = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vib == null || !vib.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) {
                if (pattern.length == 2) {
                    vib.vibrate(VibrationEffect.createOneShot(Math.max(1, pattern[1]), VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vib.vibrate(VibrationEffect.createWaveform(pattern, -1));
                }
            } else {
                vib.vibrate(pattern, -1);
            }
        } catch (Exception e) {
            // titreşim yoksa sessizce geç
        }
    }

    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, ZikirWidgetProvider.class));
        if (ids == null || ids.length == 0) return;
        RemoteViews views = build(context);
        for (int id : ids) {
            manager.updateAppWidget(id, views);
        }
    }

    /** Zikir günü (gün düzeni ayarına göre 00:00 ya da imsak). */
    static String todayString(Context context) {
        return Zaman.dayKey(context);
    }

    private static int resId(Context context, String name, String type) {
        Resources res = context.getResources();
        return res.getIdentifier(name, type, context.getPackageName());
    }

    static RemoteViews build(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String pkg = context.getPackageName();
        RemoteViews v = new RemoteViews(pkg, resId(context, "zikir_widget", "layout"));

        String name = prefs.getString("name", "");
        int count = prefs.getInt("count", 0);
        int target = prefs.getInt("target", 0);
        int todayTotal = prefs.getInt("today", 0);
        int streak = prefs.getInt("streak", 0);
        if (!todayString(context).equals(prefs.getString("date", ""))) {
            if (prefs.getBoolean("reset_daily", true)) count = 0;
            todayTotal = 0;
        }

        int nameId = resId(context, "zw_name", "id");
        int countId = resId(context, "zw_count", "id");
        int subId = resId(context, "zw_sub", "id");
        int progressId = resId(context, "zw_progress", "id");
        int rootId = resId(context, "zw_root", "id");
        int plusId = resId(context, "zw_plus", "id");

        if (name == null || name.length() == 0) {
            v.setTextViewText(nameId, "Zikirmatik");
            v.setTextViewText(countId, "0");
            v.setTextViewText(subId, "Uygulamayı açıp bir zikir seçin");
            v.setProgressBar(progressId, 100, 0, false);
        } else {
            v.setTextViewText(nameId, name);
            v.setTextViewText(countId, target > 0 ? (count + " / " + target) : String.valueOf(count));
            v.setTextViewText(subId, "Bugün: " + todayTotal + "   •   🔥 " + streak + " gün");
            if (target > 0) {
                v.setProgressBar(progressId, target, Math.min(count, target), false);
            } else {
                v.setProgressBar(progressId, 100, 0, false);
            }
        }

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

        // Widget'a dokununca uygulama açılır
        Intent open = context.getPackageManager().getLaunchIntentForPackage(pkg);
        if (open != null) {
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            v.setOnClickPendingIntent(rootId, PendingIntent.getActivity(context, 0, open, flags));
        }

        // +1 butonu: uygulamayı açmadan zikir sayar
        Intent plus = new Intent(context, ZikirWidgetProvider.class);
        plus.setAction(ACTION_PLUS);
        v.setOnClickPendingIntent(plusId, PendingIntent.getBroadcast(context, 1, plus, flags));

        return v;
    }
}
