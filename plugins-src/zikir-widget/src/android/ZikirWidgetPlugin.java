package com.mehmetalisahin.zikirwidget;

import android.content.Context;
import android.content.SharedPreferences;

import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaPlugin;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class ZikirWidgetPlugin extends CordovaPlugin {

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
            int pending = prefs.getInt("pending", 0);
            prefs.edit().putInt("pending", 0).apply();
            callbackContext.success(pending);
            return true;
        }

        return false;
    }
}
