package com.parsagames.amiralmomenincalendar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.File;

/** پخش هشدار اذان؛ فقط اعلان نشان می‌دهد (بدون صفحهٔ اذان) و دکمهٔ «قطع هشدار» دارد */
public class AlertService extends Service {
    static final String ACTION_PLAY = "com.parsagames.amiralmomenincalendar.ALERT_PLAY";
    static final String ACTION_STOP = "com.parsagames.amiralmomenincalendar.ALERT_STOP";
    static final String CHANNEL = "alert_channel_v1";
    static final int NOTIF_ID = 7741;
    static volatile boolean playing = false;

    private MediaPlayer player;
    private PowerManager.WakeLock wake;
    private final Handler handler = new Handler();
    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            shutdown();
        }
    };

    static void requestStop(Context c) {
        try {
            Intent i = new Intent(c, AlertService.class);
            i.setAction(ACTION_STOP);
            c.startService(i);
        } catch (Exception e) {
            // ignore
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }
        String title = intent == null ? null : intent.getStringExtra("title");
        String text = intent == null ? null : intent.getStringExtra("text");
        String btn = intent == null ? null : intent.getStringExtra("btn");
        if (title == null || title.length() == 0) title = "هشدار اذان";
        if (text == null) text = "";
        if (btn == null || btn.length() == 0) btn = "قطع هشدار";
        showNotification(title, text, btn);
        playing = true;
        startPlayback();
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, 6 * 60 * 1000L);
        return START_NOT_STICKY;
    }

    private void showNotification(String title, String text, String btn) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "هشدار اذان", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        Intent stop = new Intent(this, AlertService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 11, stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent openPi = null;
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch != null) openPi = PendingIntent.getActivity(this, 12, launch, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        int icon = getResources().getIdentifier("ic_notif", "drawable", getPackageName());
        b.setSmallIcon(icon != 0 ? icon : getApplicationInfo().icon)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setOngoing(true)
                .setAutoCancel(false)
                .setCategory(Notification.CATEGORY_ALARM)
                .addAction(0, btn, stopPi);
        if (openPi != null) b.setContentIntent(openPi);
        Notification n = b.build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            try {
                if (nm != null) nm.notify(NOTIF_ID, n);
            } catch (Exception e2) {
                // ignore
            }
        }
    }

    private void startPlayback() {
        releasePlayer();
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && wake == null) {
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alert:play");
                wake.acquire(7 * 60 * 1000L);
            }
        } catch (Exception e) {
            // ignore
        }
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null && am.getStreamVolume(android.media.AudioManager.STREAM_ALARM) == 0) {
                am.setStreamVolume(android.media.AudioManager.STREAM_ALARM,
                        Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM) * 6 / 10), 0);
            }
        } catch (Exception e) {
            // ignore
        }
        android.content.SharedPreferences sp = getSharedPreferences(AlertScheduler.PREFS, 0);
        String file = sp.getString("file", "");
        String url = sp.getString("url", "");
        float vol = sp.getFloat("vol", 0.8f);
        if (vol < 0f) vol = 0f;
        if (vol > 1f) vol = 1f;
        if (file != null && file.startsWith("file://")) file = file.substring(7);
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            if (file != null && file.length() > 0 && new File(file).exists()) {
                player.setDataSource(file);
            } else if (url != null && url.startsWith("http")) {
                player.setDataSource(url);
            } else {
                player.setDataSource(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
            }
            player.setVolume(vol, vol);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    mp.start();
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    shutdown();
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    shutdown();
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            shutdown();
        }
    }

    private void releasePlayer() {
        try {
            if (player != null) {
                try {
                    player.stop();
                } catch (Exception e) {
                    // ignore
                }
                player.release();
            }
        } catch (Exception e) {
            // ignore
        }
        player = null;
    }

    private void shutdown() {
        playing = false;
        handler.removeCallbacks(timeout);
        releasePlayer();
        try {
            if (wake != null && wake.isHeld()) wake.release();
        } catch (Exception e) {
            // ignore
        }
        wake = null;
        try {
            stopForeground(true);
        } catch (Exception e) {
            // ignore
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        playing = false;
        handler.removeCallbacks(timeout);
        releasePlayer();
        try {
            if (wake != null && wake.isHeld()) wake.release();
        } catch (Exception e) {
            // ignore
        }
        super.onDestroy();
    }
}
