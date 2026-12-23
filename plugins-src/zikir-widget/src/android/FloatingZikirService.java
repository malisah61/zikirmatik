package com.mehmetalisahin.zikirwidget;

import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Kayan zikirmatik: diğer uygulamaların üzerinde duran, sürüklenebilen küçük gri balon.
 * Dokun = +1, sürükle = taşı (bırakınca kenara yapışır), basılı tut = kapat.
 * Uygulama ön plandayken gizlenir, uygulamadan çıkınca görünür.
 */
public class FloatingZikirService extends Service implements SharedPreferences.OnSharedPreferenceChangeListener {

    public static final String ACTION_START = "start";
    public static final String ACTION_SHOW = "show";
    public static final String ACTION_HIDE = "hide";
    public static final String ACTION_STOP = "stop";

    private static final String CHANNEL = "zikir_float";
    private static final int NOTIF_ID = 4711;

    private WindowManager wm;
    private TextView bubble;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private boolean added = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(ZikirWidgetProvider.PREFS, Context.MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null && intent.getAction() != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            prefs.edit().putBoolean("float_on", false).apply();
            stopSelfSafely();
            return START_NOT_STICKY;
        }
        goForeground();
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            stopSelfSafely();
            return START_NOT_STICKY;
        }
        if (ACTION_HIDE.equals(action)) {
            removeBubble();
        } else if (ACTION_SHOW.equals(action)) {
            addBubble();
        } else {
            // START: uygulama açıkken başlatılır; balon uygulamadan çıkınca görünür
            if (prefs.getBoolean("app_visible", false)) removeBubble(); else addBubble();
        }
        return START_STICKY;
    }

    private void goForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Kayan Zikirmatik", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        Intent stop = new Intent(this, FloatingZikirService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stop, piFlags);
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent openPi = open != null ? PendingIntent.getActivity(this, 3, open, piFlags) : null;

        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(getApplicationInfo().icon)
         .setContentTitle("Kayan zikirmatik açık")
         .setContentText("Kapatmak için dokunun ya da balona basılı tutun")
         .setOngoing(true)
         .setContentIntent(openPi)
         .addAction(new Notification.Action.Builder(null, "Kapat", stopPi).build());
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void addBubble() {
        if (added) { refresh(); return; }
        int size = dp(62);
        bubble = new TextView(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(170, 40, 40, 40));
        bg.setStroke(dp(2), Color.argb(150, 255, 255, 255));
        bubble.setBackground(bg);
        bubble.setGravity(Gravity.CENTER);
        bubble.setTextColor(Color.WHITE);
        bubble.setTypeface(Typeface.DEFAULT_BOLD);
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        bubble.setAlpha(0.85f);

        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                                               : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(size, size, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        lp.x = prefs.getInt("float_x", dm.widthPixels - size);
        lp.y = prefs.getInt("float_y", dm.heightPixels / 3);

        bubble.setOnTouchListener(new DragTouch());
        try {
            wm.addView(bubble, lp);
            added = true;
            refresh();
        } catch (Exception e) {
            added = false;
        }
    }

    private void removeBubble() {
        if (added && bubble != null) {
            try { wm.removeView(bubble); } catch (Exception ignored) { }
        }
        added = false;
        bubble = null;
    }

    private void refresh() {
        if (bubble == null) return;
        int count = prefs.getInt("count", 0);
        if (!ZikirWidgetProvider.todayString().equals(prefs.getString("date", ""))) count = 0;
        bubble.setText(String.valueOf(count));
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, count >= 10000 ? 12 : count >= 1000 ? 14 : 17);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        handler.post(this::refresh);
    }

    private class DragTouch implements View.OnTouchListener {
        private float downRawX, downRawY;
        private int startX, startY;
        private boolean dragging, longPressed;
        private final int slop = ViewConfiguration.get(FloatingZikirService.this).getScaledTouchSlop();
        private final Runnable longPress = () -> {
            longPressed = true;
            ZikirWidgetProvider.vibrate(FloatingZikirService.this, new long[] { 0, 60 });
            Toast.makeText(FloatingZikirService.this, "Kayan zikirmatik kapatıldı", Toast.LENGTH_SHORT).show();
            prefs.edit().putBoolean("float_on", false).apply();
            stopSelfSafely();
        };

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX(); downRawY = e.getRawY();
                    startX = lp.x; startY = lp.y;
                    dragging = false; longPressed = false;
                    v.setAlpha(1f);
                    handler.postDelayed(longPress, 800);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downRawX, dy = e.getRawY() - downRawY;
                    if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                        dragging = true;
                        handler.removeCallbacks(longPress);
                    }
                    if (dragging && added) {
                        lp.x = startX + (int) dx;
                        lp.y = startY + (int) dy;
                        try { wm.updateViewLayout(bubble, lp); } catch (Exception ignored) { }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(longPress);
                    if (longPressed) return true;
                    v.setAlpha(0.85f);
                    if (dragging) {
                        snapToEdge();
                    } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        ZikirWidgetProvider.plusOne(FloatingZikirService.this);
                        v.animate().scaleX(0.85f).scaleY(0.85f).setDuration(60)
                         .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(90).start()).start();
                    }
                    return true;
            }
            return false;
        }
    }

    // AssistiveTouch gibi bırakınca en yakın kenara kayar
    private void snapToEdge() {
        if (!added || bubble == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = lp.width;
        int target = (lp.x + w / 2) < dm.widthPixels / 2 ? 0 : dm.widthPixels - w;
        lp.y = Math.max(0, Math.min(lp.y, dm.heightPixels - lp.height));
        ValueAnimator a = ValueAnimator.ofInt(lp.x, target);
        a.setDuration(180);
        a.addUpdateListener(an -> {
            if (!added || bubble == null) return;
            lp.x = (int) an.getAnimatedValue();
            try { wm.updateViewLayout(bubble, lp); } catch (Exception ignored) { }
        });
        a.start();
        prefs.edit().putInt("float_x", target).putInt("float_y", lp.y).apply();
    }

    private void stopSelfSafely() {
        removeBubble();
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE); else stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        removeBubble();
        super.onDestroy();
    }
}
