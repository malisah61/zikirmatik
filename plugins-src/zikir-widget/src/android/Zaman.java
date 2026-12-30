package com.mehmetalisahin.zikirwidget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gün ve vakit hesabı: uygulamadaki (index.html) getTodayString / getAktifVakit ile birebir aynı kural.
 *  - "normal" gün düzeni: gün 00:00'da değişir.
 *  - "namaz" gün düzeni: gün imsak (Fajr) vaktinde değişir; gece 00:00–imsak arası önceki günün yatsısıdır.
 *  - Vakit: imsaktan önce = yatsı, sonra imsak / öğle / ikindi / akşam / yatsı.
 */
public final class Zaman {
    private Zaman() { }

    private static final Pattern HM = Pattern.compile("(\\d{1,2}):(\\d{2})");

    public static String fmt(Calendar c) {
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** "06:45 (+03)" -> 405 dakika; okunamazsa -1 */
    public static int minutes(String t) {
        if (t == null) return -1;
        Matcher m = HM.matcher(t);
        if (!m.find()) return -1;
        return Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
    }

    /** O takvim gününün vakitleri; yoksa en son bilinen vakitler (yaklaşık doğru), o da yoksa null. */
    public static JSONObject timesFor(SharedPreferences p, String calDate) {
        try {
            JSONObject all = new JSONObject(p.getString("times_json", "{}"));
            if (all.has(calDate)) return all.getJSONObject(calDate);
            String fajr = p.getString("fajr", "");
            if (fajr != null && !fajr.isEmpty()) {
                JSONObject o = new JSONObject();
                o.put("Fajr", fajr);
                return o;
            }
        } catch (Exception ignored) { }
        return null;
    }

    public static String dayKey(Context ctx) { return dayKey(ctx, Calendar.getInstance()); }

    public static String dayKey(Context ctx, Calendar now) {
        SharedPreferences p = ctx.getSharedPreferences(ZikirWidgetProvider.PREFS, Context.MODE_PRIVATE);
        Calendar c = (Calendar) now.clone();
        if ("namaz".equals(p.getString("day_mode", "normal"))) {
            JSONObject t = timesFor(p, fmt(c));
            int fajr = t != null ? minutes(t.optString("Fajr", "")) : -1;
            int m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
            if (fajr >= 0 && m < fajr) c.add(Calendar.DAY_OF_MONTH, -1);
        }
        return fmt(c);
    }

    public static String vakit(Context ctx) { return vakit(ctx, Calendar.getInstance()); }

    public static String vakit(Context ctx, Calendar now) {
        SharedPreferences p = ctx.getSharedPreferences(ZikirWidgetProvider.PREFS, Context.MODE_PRIVATE);
        JSONObject t = timesFor(p, fmt(now));
        if (t == null || !t.has("Dhuhr")) return "ogle";
        int m = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int fajr = minutes(t.optString("Fajr")), dhuhr = minutes(t.optString("Dhuhr")),
            asr = minutes(t.optString("Asr")), maghrib = minutes(t.optString("Maghrib")), isha = minutes(t.optString("Isha"));
        if (m < fajr) return "yatsı";
        if (m < dhuhr) return "imsak";
        if (m < asr) return "ogle";
        if (m < maghrib) return "ikindi";
        if (m < isha) return "aksam";
        return "yatsı";
    }
}
