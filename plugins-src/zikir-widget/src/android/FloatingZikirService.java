package com.mehmetalisahin.zikirwidget;

import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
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
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Kayan zikirmatik: diğer uygulamaların üzerinde duran, sürüklenebilen küçük gri balon.
 * Dokun = +1, sürükle = taşı (bırakınca kenara yapışır), basılı tut = menü (Uygulamaya dön / Kapat).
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
    private BubbleView bubble;
    private WindowManager.LayoutParams lp;
    private View menu;
    private SharedPreferences prefs;
    private boolean added = false;
    private long addedAt = 0;
    private ToneGenerator tone;
    private final Handler handler = new Handler(Looper.getMainLooper());

    // Ekran açılınca / kilit açılınca balonu geri getir (bazı telefonlar ekran kapanınca pencereyi kaldırıyor)
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            handler.removeCallbacks(syncRunnable);
            handler.postDelayed(syncRunnable, 400);
        }
    };

    private final Runnable syncRunnable = this::syncVisibility;

    /** Uygulama görünür değilse ve balon açıksa balonu göster, aksi halde gizle. */
    private void syncVisibility() {
        if (!prefs.getBoolean("float_on", false)) return;
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return;
        if (prefs.getBoolean("app_visible", false)) removeBubble();
        else addBubble(); // zaten ekliyse sadece günceller, ikinci balon oluşmaz
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(ZikirWidgetProvider.PREFS, Context.MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenReceiver, f);
        } catch (Exception ignored) { }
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
            syncVisibility();
        } else {
            syncVisibility();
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
         .setContentText("Kapatmak için balona basılı tutun")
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

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                                           : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void addBubble() {
        if (added && bubble != null) {
            // Sistem (ör. Xiaomi kilit ekranı) pencereyi kaldırdıysa yeniden ekle; yeni eklenmişse dokunma
            boolean gone = !bubble.isAttachedToWindow() && System.currentTimeMillis() - addedAt > 1500;
            if (!gone) { refresh(); return; }
            added = false;
        }
        if (bubble != null) { try { wm.removeView(bubble); } catch (Exception ignored) { } bubble = null; }
        int size = dp(68);
        bubble = new BubbleView(this);
        bubble.setAlpha(0.88f);
        lp = new WindowManager.LayoutParams(size, size, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        placeFromPrefs();
        bubble.setOnTouchListener(new DragTouch());
        try {
            wm.addView(bubble, lp);
            added = true;
            addedAt = System.currentTimeMillis();
            refresh();
        } catch (Exception e) {
            added = false;
        }
    }

    /** Konum ekrana oranla saklanır (sol/sağ kenar + yükseklik oranı); dik/yatay her ekranda görünür kalır. */
    private void placeFromPrefs() {
        if (lp == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean right = prefs.getBoolean("float_right", true);
        float fy = prefs.getFloat("float_fy", 0.33f);
        fy = Math.max(0f, Math.min(1f, fy));
        lp.x = right ? Math.max(0, dm.widthPixels - lp.width) : 0;
        lp.y = (int) (fy * Math.max(0, dm.heightPixels - lp.height));
    }

    private void savePlace(boolean right) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int range = Math.max(1, dm.heightPixels - lp.height);
        float fy = Math.max(0f, Math.min(1f, lp.y / (float) range));
        prefs.edit().putBoolean("float_right", right).putFloat("float_fy", fy).apply();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Ekran döndü (ör. YouTube tam ekran): balonu yeni ekranın içine yerleştir
        handler.postDelayed(() -> {
            hideMenu();
            if (added && bubble != null) {
                placeFromPrefs();
                try { wm.updateViewLayout(bubble, lp); } catch (Exception ignored) { }
            }
        }, 150);
    }

    private void removeBubble() {
        hideMenu();
        if (added && bubble != null) {
            try { wm.removeView(bubble); } catch (Exception ignored) { }
        }
        added = false;
        bubble = null;
    }

    private void refresh() {
        if (bubble == null) return;
        int count = prefs.getInt("count", 0);
        if (prefs.getBoolean("reset_daily", true) && !ZikirWidgetProvider.todayString(this).equals(prefs.getString("date", ""))) count = 0;
        bubble.set(count, prefs.getInt("target", 0));
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if ("app_visible".equals(key)) { handler.removeCallbacks(syncRunnable); handler.post(syncRunnable); }
        else handler.post(this::refresh);
    }

    private void playClick(boolean done) {
        if (!prefs.getBoolean("sound", true)) return;
        try {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 45);
            tone.startTone(done ? ToneGenerator.TONE_PROP_ACK : ToneGenerator.TONE_PROP_BEEP, done ? 250 : 60);
        } catch (Exception ignored) { }
    }

    private void tap(View v) {
        int n = ZikirWidgetProvider.plusOne(this);
        int target = prefs.getInt("target", 0);
        playClick(target > 0 && n == target);
        v.animate().scaleX(0.86f).scaleY(0.86f).setDuration(60)
         .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(90).start()).start();
    }

    // ---------- Basılı tutunca açılan menü ----------
    private TextView menuButton(String text, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(18), dp(12), dp(18), dp(12));
        t.setOnClickListener(l);
        return t;
    }

    private void showMenu() {
        hideMenu();
        if (lp == null) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(235, 30, 30, 30));
        bg.setCornerRadius(dp(16));
        box.setBackground(bg);
        box.setPadding(dp(4), dp(4), dp(4), dp(4));

        box.addView(menuButton("📱  Uygulamaya dön", v -> {
            hideMenu();
            Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (open != null) {
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                try { startActivity(open); } catch (Exception ignored) { }
            }
        }));
        box.addView(menuButton("✖  Balonu kapat", v -> {
            prefs.edit().putBoolean("float_on", false).apply();
            stopSelfSafely();
        }));
        box.addView(menuButton("↩  Vazgeç", v -> hideMenu()));

        WindowManager.LayoutParams mp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        mp.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean left = lp.x + lp.width / 2 < dm.widthPixels / 2;
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int mw = box.getMeasuredWidth(), mh = box.getMeasuredHeight();
        mp.x = left ? lp.x + lp.width + dp(6) : lp.x - mw - dp(6);
        mp.y = Math.max(0, Math.min(lp.y + lp.height / 2 - mh / 2, dm.heightPixels - mh));
        box.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) { hideMenu(); return true; }
            return false;
        });
        try {
            wm.addView(box, mp);
            menu = box;
        } catch (Exception ignored) { }
    }

    private void hideMenu() {
        if (menu != null) {
            try { wm.removeView(menu); } catch (Exception ignored) { }
            menu = null;
        }
    }

    private class DragTouch implements View.OnTouchListener {
        private float downRawX, downRawY;
        private int startX, startY;
        private boolean dragging, longPressed;
        private final int slop = ViewConfiguration.get(FloatingZikirService.this).getScaledTouchSlop();
        private final Runnable longPress = () -> {
            longPressed = true;
            ZikirWidgetProvider.vibrate(FloatingZikirService.this, new long[] { 0, 40 });
            showMenu();
        };

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    hideMenu();
                    downRawX = e.getRawX(); downRawY = e.getRawY();
                    startX = lp.x; startY = lp.y;
                    dragging = false; longPressed = false;
                    v.setAlpha(1f);
                    handler.postDelayed(longPress, 650);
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
                    v.setAlpha(0.88f);
                    if (longPressed) return true;
                    if (dragging) snapToEdge();
                    else if (e.getActionMasked() == MotionEvent.ACTION_UP) tap(v);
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
        savePlace(target > 0);
    }

    private void stopSelfSafely() {
        removeBubble();
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE); else stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        try { unregisterReceiver(screenReceiver); } catch (Exception ignored) { }
        removeBubble();
        if (tone != null) { try { tone.release(); } catch (Exception ignored) { } tone = null; }
        super.onDestroy();
    }

    /** Gri yuvarlak balon: ortada sayı, altında hedef, çevresinde ilerleme halkası. */
    private class BubbleView extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private int count, target;

        BubbleView(Context c) {
            super(c);
            bg.setColor(Color.argb(185, 38, 38, 38));
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(dp(3.5f));
            track.setColor(Color.argb(90, 255, 255, 255));
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(3.5f));
            ring.setStrokeCap(Paint.Cap.ROUND);
            big.setColor(Color.WHITE);
            big.setTypeface(Typeface.DEFAULT_BOLD);
            big.setTextAlign(Paint.Align.CENTER);
            small.setColor(Color.argb(210, 255, 255, 255));
            small.setTextAlign(Paint.Align.CENTER);
            small.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10, getResources().getDisplayMetrics()));
        }

        void set(int c, int t) { count = c; target = t; invalidate(); }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - dp(3);
            cv.drawCircle(cx, cy, r, bg);
            oval.set(cx - r, cy - r, cx + r, cy + r);
            boolean done = target > 0 && count >= target;
            cv.drawArc(oval, 0, 360, false, track);
            if (target > 0) {
                ring.setColor(done ? Color.rgb(250, 204, 21) : Color.rgb(52, 211, 153));
                cv.drawArc(oval, -90, 360f * Math.min(1f, count / (float) target), false, ring);
            }
            String num = String.valueOf(count);
            float sp = num.length() >= 5 ? 13 : num.length() == 4 ? 15 : 19;
            big.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
            if (target > 0) {
                cv.drawText(num, cx, cy + big.getTextSize() * 0.15f, big);
                cv.drawText(done ? "✓ " + target : "/ " + target, cx, cy + big.getTextSize() * 0.15f + small.getTextSize() * 1.25f, small);
            } else {
                cv.drawText(num, cx, cy + big.getTextSize() * 0.35f, big);
            }
        }
    }
}
