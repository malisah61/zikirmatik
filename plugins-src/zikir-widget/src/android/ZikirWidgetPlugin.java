package com.mehmetalisahin.zikirwidget;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import com.google.android.play.core.review.ReviewInfo;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;

import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaPlugin;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class ZikirWidgetPlugin extends CordovaPlugin {

    private CallbackContext permCallback;

    @Override
    public void onRequestPermissionResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == 77 && permCallback != null) {
            boolean ok = grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            permCallback.success(ok ? 1 : 0);
            permCallback = null;
        }
    }

    @Override
    public boolean execute(String action, JSONArray args, CallbackContext callbackContext) throws JSONException {
        Context ctx = cordova.getActivity().getApplicationContext();
        SharedPreferences prefs = ctx.getSharedPreferences(ZikirWidgetProvider.PREFS, Context.MODE_PRIVATE);

        if ("update".equals(action)) {
            JSONObject o = args.getJSONObject(0);
            prefs.edit()
                .putString("name", o.optString("name", ""))
                .putInt("count", o.optInt("count", 0))
                .putInt("target", o.optInt("target", 0))
                .putInt("today", o.optInt("today", 0))
                .putInt("streak", o.optInt("streak", 0))
                .putString("color", o.optString("color", "#0f5132"))
                .putString("date", o.optString("date", ""))
                .putBoolean("vib", o.optBoolean("vib", true))
                .putBoolean("sound", o.optBoolean("sound", true))
                .putString("fajr", o.optString("fajr", ""))
                .apply();
            ZikirWidgetProvider.updateAll(ctx);
            callbackContext.success();
            return true;
        }

        if ("vibrate".equals(action)) {
            JSONArray arr = args.optJSONArray(0);
            long[] pattern;
            if (arr != null && arr.length() > 0) {
                // JS deseni (titre, dur, titre...) -> Android dalga deseni (bekle, titre, bekle...)
                pattern = new long[arr.length() + 1];
                pattern[0] = 0;
                for (int i = 0; i < arr.length(); i++) pattern[i + 1] = Math.max(0, arr.optLong(i, 0));
            } else {
                pattern = new long[] { 0, Math.max(1, args.optLong(0, 40)) };
            }
            ZikirWidgetProvider.vibrate(ctx, pattern);
            callbackContext.success();
            return true;
        }

        if ("consume".equals(action)) {
            // {"2026-12-30|ogle": 5, ...} ; eski sürümden kalan sayı "legacy" olarak eklenir
            JSONObject out;
            try { out = new JSONObject(prefs.getString("pending_map", "{}")); } catch (Exception e) { out = new JSONObject(); }
            int legacy = prefs.getInt("pending", 0);
            if (legacy > 0) out.put("legacy", legacy);
            prefs.edit().putString("pending_map", "{}").putInt("pending", 0).apply();
            callbackContext.success(out);
            return true;
        }

        if ("setTimes".equals(action)) {
            // Namaz vakitleri (gün gün), gün düzeni ve bildirim ayarları
            JSONObject o = args.getJSONObject(0);
            SharedPreferences.Editor e = prefs.edit();
            if (o.has("times")) e.putString("times_json", o.getJSONObject("times").toString());
            if (o.has("dayMode")) e.putString("day_mode", o.optString("dayMode", "normal"));
            if (o.has("notif")) e.putString("notif_cfg", o.getJSONObject("notif").toString());
            e.apply();
            NotifScheduler.reschedule(ctx);
            ZikirWidgetProvider.updateAll(ctx);
            callbackContext.success();
            return true;
        }

        if ("notifPermission".equals(action)) {
            if (Build.VERSION.SDK_INT >= 33 && !cordova.hasPermission(android.Manifest.permission.POST_NOTIFICATIONS)) {
                permCallback = callbackContext;
                cordova.requestPermission(this, 77, android.Manifest.permission.POST_NOTIFICATIONS);
            } else {
                callbackContext.success(1);
            }
            return true;
        }

        if ("notifStatus".equals(action)) {
            JSONObject r = new JSONObject();
            r.put("notif", Build.VERSION.SDK_INT < 33 || cordova.hasPermission(android.Manifest.permission.POST_NOTIFICATIONS));
            r.put("exact", NotifScheduler.canExact(ctx));
            callbackContext.success(r);
            return true;
        }

        if ("openExactSettings".equals(action)) {
            try {
                Intent i = Build.VERSION.SDK_INT >= 31
                    ? new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.getPackageName()))
                    : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                cordova.getActivity().startActivity(i);
            } catch (Exception ignored) { }
            callbackContext.success();
            return true;
        }

        if ("testNotif".equals(action)) {
            NotifScheduler.post(ctx, "test", "📿 Bildirimler açık", "Zikirmatik bildirimleri böyle görünecek.");
            callbackContext.success();
            return true;
        }

        if ("floatStart".equals(action)) {
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(ctx)) {
                prefs.edit().putBoolean("float_want", true).apply();
                try {
                    Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.getPackageName()));
                    cordova.getActivity().startActivity(i);
                } catch (Exception e) {
                    cordova.getActivity().startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
                }
                callbackContext.success("permission");
                return true;
            }
            prefs.edit().putBoolean("float_on", true).putBoolean("float_want", false).apply();
            // Takılı kalmış eski balonu temizleyip sıfırdan başlat
            try { ctx.stopService(new Intent(ctx, FloatingZikirService.class)); } catch (Exception ignored) { }
            startFloat(ctx, FloatingZikirService.ACTION_START, true);
            callbackContext.success("on");
            return true;
        }

        if ("floatStop".equals(action)) {
            prefs.edit().putBoolean("float_on", false).putBoolean("float_want", false).apply();
            try { ctx.stopService(new Intent(ctx, FloatingZikirService.class)); } catch (Exception ignored) { }
            callbackContext.success("off");
            return true;
        }

        if ("floatStatus".equals(action)) {
            JSONObject r = new JSONObject();
            r.put("on", prefs.getBoolean("float_on", false));
            r.put("permission", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx));
            callbackContext.success(r);
            return true;
        }

        if ("openAppSettings".equals(action)) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                cordova.getActivity().startActivity(i);
            } catch (Exception ignored) { }
            callbackContext.success();
            return true;
        }

        if ("openStore".equals(action)) {
            String pkg = ctx.getPackageName();
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg));
                i.setPackage("com.android.vending");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                cordova.getActivity().startActivity(i);
            } catch (Exception e) {
                try {
                    Intent w = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + pkg));
                    w.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    cordova.getActivity().startActivity(w);
                } catch (Exception ignored) { }
            }
            callbackContext.success();
            return true;
        }

        if ("review".equals(action)) {
            final Activity act = cordova.getActivity();
            act.runOnUiThread(() -> {
                try {
                    final ReviewManager rm = ReviewManagerFactory.create(act);
                    rm.requestReviewFlow().addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            ReviewInfo info = task.getResult();
                            rm.launchReviewFlow(act, info).addOnCompleteListener(t2 -> callbackContext.success("done"));
                        } else {
                            callbackContext.error("unavailable");
                        }
                    });
                } catch (Exception e) {
                    callbackContext.error("unavailable");
                }
            });
            return true;
        }

        return false;
    }

    private static void startFloat(Context ctx, String action, boolean foregroundStart) {
        try {
            Intent i = new Intent(ctx, FloatingZikirService.class).setAction(action);
            if (foregroundStart && Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception ignored) { }
    }

    private SharedPreferences prefs() {
        return cordova.getActivity().getApplicationContext()
            .getSharedPreferences(ZikirWidgetProvider.PREFS, Context.MODE_PRIVATE);
    }

    @Override
    public void onResume(boolean multitasking) {
        super.onResume(multitasking);
        Context ctx = cordova.getActivity().getApplicationContext();
        SharedPreferences p = prefs();
        p.edit().putBoolean("app_visible", true).apply();
        boolean can = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx);
        if (p.getBoolean("float_want", false) && can) {
            p.edit().putBoolean("float_on", true).putBoolean("float_want", false).apply();
        }
        // Uygulama açıkken balon gizlenir (servis çalışmaya devam eder)
        if (p.getBoolean("float_on", false) && can) startFloat(ctx, FloatingZikirService.ACTION_START, true);
    }

    @Override
    public void onPause(boolean multitasking) {
        super.onPause(multitasking);
        Context ctx = cordova.getActivity().getApplicationContext();
        SharedPreferences p = prefs();
        p.edit().putBoolean("app_visible", false).apply();
        if (p.getBoolean("float_on", false)) startFloat(ctx, FloatingZikirService.ACTION_SHOW, false);
    }
}
