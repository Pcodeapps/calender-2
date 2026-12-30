package com.parsagames.amiralmomenincalendar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

/** هشدار قبل/بعد از اذان: آلارم‌های جدا از اذان اصلی (شناسهٔ ۱۰۱ تا ۳۰۰) */
public class AlertScheduler {
    static final String PREFS = "alert_native";
    static final int BASE_ID = 101;
    static final int MAX_ID = 300;

    static void save(Context c, String times, String file, String url, float vol) {
        c.getSharedPreferences(PREFS, 0).edit()
                .putString("times", times)
                .putString("file", file)
                .putString("url", url)
                .putFloat("vol", vol)
                .apply();
    }

    private static PendingIntent pi(Context c, int id, String title, String text, String btn, int flag) {
        Intent i = new Intent(c, AlertService.class);
        i.setAction(AlertService.ACTION_PLAY);
        i.putExtra("title", title);
        i.putExtra("text", text);
        i.putExtra("btn", btn);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            return PendingIntent.getForegroundService(c, id, i, flag | PendingIntent.FLAG_IMMUTABLE);
        }
        return PendingIntent.getService(c, id, i, flag | PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancelAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        for (int id = BASE_ID; id <= MAX_ID; id++) {
            PendingIntent old = pi(c, id, "", "", "", PendingIntent.FLAG_NO_CREATE);
            if (old != null) {
                am.cancel(old);
                old.cancel();
            }
        }
    }

    static void scheduleAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        cancelAll(c);
        String json = c.getSharedPreferences(PREFS, 0).getString("times", "[]");
        PendingIntent show = null;
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (launch != null) show = PendingIntent.getActivity(c, 0, launch, PendingIntent.FLAG_IMMUTABLE);
        long now = System.currentTimeMillis();
        try {
            JSONArray arr = new JSONArray(json);
            for (int k = 0; k < arr.length(); k++) {
                JSONObject o = arr.getJSONObject(k);
                int id = o.getInt("id");
                long at = o.getLong("at");
                if (id < BASE_ID || id > MAX_ID || at <= now) continue;
                PendingIntent p = pi(c, id, o.optString("title", "هشدار اذان"), o.optString("text", ""),
                        o.optString("btn", "قطع هشدار"), PendingIntent.FLAG_UPDATE_CURRENT);
                try {
                    am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), p);
                } catch (Exception e1) {
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= 23) {
                            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
                        } else {
                            am.set(AlarmManager.RTC_WAKEUP, at, p);
                        }
                    } catch (Exception e2) {
                        // ignore
                    }
                }
            }
        } catch (Exception e) {
            // bad data: nothing is scheduled
        }
    }

    static void playNow(Context c, String title, String text, String btn) {
        Intent s = new Intent(c, AlertService.class);
        s.setAction(AlertService.ACTION_PLAY);
        s.putExtra("title", title);
        s.putExtra("text", text);
        s.putExtra("btn", btn);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            c.startForegroundService(s);
        } else {
            c.startService(s);
        }
    }
}
