package com.parsagames.amiralmomenincalendar;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "Adhan")
public class AdhanPlugin extends Plugin {

    @PluginMethod
    public void schedule(PluginCall call) {
        String times = call.getString("times", "[]");
        String file = call.getString("file", "");
        String url = call.getString("url", "");
        AdhanScheduler.save(getContext(), times, file, url);
        Float vv = call.getFloat("volume", 1f);
        getContext().getSharedPreferences(AdhanScheduler.PREFS, 0).edit().putFloat("vol", vv == null ? 1f : vv.floatValue()).apply();
        AdhanScheduler.scheduleAll(getContext());
        call.resolve();
    }

    @PluginMethod
    public void playNow(PluginCall call) {
        String file = call.getString("file", "");
        String url = call.getString("url", "");
        String name = call.getString("name", "اذان");
        if ((file != null && file.length() > 0) || (url != null && url.length() > 0)) {
            getContext().getSharedPreferences(AdhanScheduler.PREFS, 0).edit()
                    .putString("file", file).putString("url", url).apply();
        }
        Float pv = call.getFloat("volume", 1f);
        getContext().getSharedPreferences(AdhanScheduler.PREFS, 0).edit().putFloat("vol", pv == null ? 1f : pv.floatValue()).apply();
        AdhanScheduler.startPlay(getContext(), name);
        call.resolve();
    }

    /** بخشی که کاربر از صفحهٔ اذان زده (qibla / dhikr / rakat)؛ یک بار خوانده می‌شود و پاک می‌شود */
    @PluginMethod
    public void getPendingOpen(PluginCall call) {
        android.content.SharedPreferences sp = getContext().getSharedPreferences(AdhanScheduler.PREFS, 0);
        String v = sp.getString("pending_open", "");
        if (v != null && v.length() > 0) sp.edit().remove("pending_open").apply();
        JSObject o = new JSObject();
        o.put("target", v == null ? "" : v);
        call.resolve(o);
    }

    @PluginMethod
    public void cancel(PluginCall call) {
        AdhanScheduler.save(getContext(), "[]", "", "");
        AdhanScheduler.scheduleAll(getContext());
        call.resolve();
    }

    @PluginMethod
    public void setWidgetData(PluginCall call) {
        String json = call.getString("json", "");
        getContext().getSharedPreferences(AdhanScheduler.PREFS, 0).edit().putString("widget", json).apply();
        CalendarWidget.updateAll(getContext());
        DateNotifier.refresh(getContext());
        call.resolve();
    }

    @PluginMethod
    public void isPlaying(PluginCall call) {
        com.getcapacitor.JSObject o = new com.getcapacitor.JSObject();
        o.put("playing", AdhanService.playing);
        call.resolve(o);
    }

    @PluginMethod
    public void stop(PluginCall call) {
        AdhanService.requestStop(getContext());
        call.resolve();
    }

    @PluginMethod
    public void requestNotifPermission(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33 && getActivity() != null) {
            if (getContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                getActivity().requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9917);
            }
        }
        call.resolve();
    }

    /** وضعیت اذان‌گو برای نمایش در برنامه (چند آلارم ثبت شده، مجوز اعلان، محدودیت باتری، صدای آلارم) */
    @PluginMethod
    public void status(PluginCall call) {
        Context c = getContext();
        JSObject o = new JSObject();
        int n = 0;
        long next = 0;
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences(AdhanScheduler.PREFS, 0).getString("times", "[]"));
            long now = System.currentTimeMillis();
            for (int i = 0; i < a.length(); i++) {
                JSONObject t = a.getJSONObject(i);
                long at = t.optLong("at", 0);
                if (at > now) {
                    n++;
                    if (next == 0 || at < next) next = at;
                }
            }
        } catch (Exception e) {
            // ignore
        }
        o.put("scheduled", n);
        o.put("next", next);
        boolean notif = true;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && Build.VERSION.SDK_INT >= 24) notif = nm.areNotificationsEnabled();
        } catch (Exception e) {
            // ignore
        }
        o.put("notif", notif);
        boolean battery = true;
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            if (pm != null && Build.VERSION.SDK_INT >= 23) battery = pm.isIgnoringBatteryOptimizations(c.getPackageName());
        } catch (Exception e) {
            // ignore
        }
        o.put("battery", battery);
        int vol = -1;
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) vol = am.getStreamVolume(AudioManager.STREAM_ALARM);
        } catch (Exception e) {
            // ignore
        }
        boolean exact = true;
        try {
            android.app.AlarmManager al = (android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (al != null && Build.VERSION.SDK_INT >= 31) exact = al.canScheduleExactAlarms();
        } catch (Exception e) {
            // ignore
        }
        o.put("exact", exact);
        o.put("alarmVol", vol);
        o.put("log", c.getSharedPreferences(AdhanScheduler.PREFS, 0).getString("log", ""));
        call.resolve(o);
    }

    @PluginMethod
    public void testAlarm(PluginCall call) {
        AdhanScheduler.scheduleTest(getContext());
        call.resolve();
    }

    @PluginMethod
    public void openExactSettings(PluginCall call) {
        Context c = getContext();
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                i.setData(Uri.fromParts("package", c.getPackageName(), null));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            }
        } catch (Exception e) {
            // ignore
        }
        call.resolve();
    }

    /** باز کردن تنظیمات «بدون محدودیت باتری» برنامه */
    @PluginMethod
    public void openBattery(PluginCall call) {
        Context c = getContext();
        try {
            Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception e) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.fromParts("package", c.getPackageName(), null));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            } catch (Exception e2) {
                // ignore
            }
        }
        call.resolve();
    }

    /** ===== هشدار اذان ===== */
    @PluginMethod
    public void scheduleAlert(PluginCall call) {
        String times = call.getString("times", "[]");
        String file = call.getString("file", "");
        String url = call.getString("url", "");
        Float v = call.getFloat("volume", 0.8f);
        float vol = v == null ? 0.8f : v.floatValue();
        AlertScheduler.save(getContext(), times, file, url, vol);
        AlertScheduler.scheduleAll(getContext());
        call.resolve();
    }

    @PluginMethod
    public void cancelAlert(PluginCall call) {
        AlertScheduler.save(getContext(), "[]", "", "", 0.8f);
        AlertScheduler.cancelAll(getContext());
        call.resolve();
    }

    @PluginMethod
    public void testAlert(PluginCall call) {
        String file = call.getString("file", "");
        String url = call.getString("url", "");
        Float v = call.getFloat("volume", 0.8f);
        float vol = v == null ? 0.8f : v.floatValue();
        getContext().getSharedPreferences(AlertScheduler.PREFS, 0).edit()
                .putString("file", file).putString("url", url).putFloat("vol", vol).apply();
        AlertScheduler.playNow(getContext(), call.getString("title", "هشدار اذان"),
                call.getString("text", ""), call.getString("btn", "قطع هشدار"));
        call.resolve();
    }

    @PluginMethod
    public void stopAlert(PluginCall call) {
        AlertService.requestStop(getContext());
        call.resolve();
    }
}
