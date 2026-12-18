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
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.widget.RemoteViews;

import java.io.File;

public class AdhanService extends Service {
    static final String ACTION_PLAY = "com.parsagames.amiralmomenincalendar.ADHAN_PLAY";
    static final String ACTION_STOP = "com.parsagames.amiralmomenincalendar.ADHAN_STOP";
    static final String ACTION_REPOST = "com.parsagames.amiralmomenincalendar.ADHAN_REPOST";
    /** آیا اذان همین الان در حال پخش است؟ (برنامه برای نمایش دکمهٔ «توقف اذان» می‌پرسد) */
    static volatile boolean playing = false;
    private String lastName = "اذان";
    static final String CHANNEL = "adhan_channel";
    static final int NOTIF_ID = 7731;

    private MediaPlayer player;
    private PowerManager.WakeLock wake;
    private final Handler handler = new Handler();
    private boolean triedFallback = false;
    private long lastStart = 0;

    static void requestStop(Context c) {
        Intent i = new Intent(c, AdhanService.class);
        i.setAction(ACTION_STOP);
        c.startService(i);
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
        if (ACTION_REPOST.equals(action)) {
            // کاربر اعلان اذان را کنار زد؛ تا وقتی اذان پخش می‌شود دوباره نمایشش می‌دهیم
            if (playing && player != null) showNotification(lastName);
            return START_NOT_STICKY;
        }
        AdhanScheduler.log(this, "سرویس اذان شروع شد");
        String name = intent == null ? null : intent.getStringExtra("name");
        if (name == null || name.length() == 0) name = "اذان";
        lastName = name;
        playing = true;
        showNotification(name);
        long nowMs = System.currentTimeMillis();
        if (player != null && nowMs - lastStart < 90000L) {
            return START_NOT_STICKY;   // already playing (alarm + app tick at the same minute)
        }
        lastStart = nowMs;
        startPlayback();
        return START_NOT_STICKY;
    }

    private void showNotification(String name) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "اذان", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        Intent stop = new Intent(this, AdhanService.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent rep = new Intent(this, AdhanService.class);
        rep.setAction(ACTION_REPOST);
        PendingIntent delPi = PendingIntent.getService(this, 3, rep, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent openPi = null;
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch != null) {
            openPi = PendingIntent.getActivity(this, 2, launch, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        }
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        int icon = getResources().getIdentifier("ic_notif", "drawable", getPackageName());
        b.setSmallIcon(icon != 0 ? icon : getApplicationInfo().icon)
                .setContentTitle(name)
                .setContentText("در حال پخش اذان")
                .setOngoing(true)
                .setAutoCancel(false)
                .setDeleteIntent(delPi)
                .addAction(0, "قطع اذان", stopPi);
        if (Build.VERSION.SDK_INT >= 24) {
            RemoteViews rv = new RemoteViews(getPackageName(), R.layout.notif_adhan);
            rv.setTextViewText(R.id.a_title, name);
            rv.setOnClickPendingIntent(R.id.a_stop, stopPi);
            b.setStyle(new Notification.DecoratedCustomViewStyle());
            b.setCustomContentView(rv);
            b.setCustomBigContentView(rv);
        }
        if (openPi != null) b.setContentIntent(openPi);
        Notification n = b.build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            AdhanScheduler.log(this, "خطای سرویس پیش‌زمینه: " + e.getClass().getSimpleName());
            // اگر سیستم اجازهٔ سرویس پیش‌زمینه نداد، باز هم صدا را پخش می‌کنیم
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
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "adhan:play");
                wake.acquire(12 * 60 * 1000L);
            }
        } catch (Exception e) {
            // ignore
        }
        try {
            // اگر صدای آلارم صفر است، اذان شنیده نمی‌شود؛ تا ۶۰٪ بالا می‌بریم
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null && am.getStreamVolume(android.media.AudioManager.STREAM_ALARM) == 0) {
                am.setStreamVolume(android.media.AudioManager.STREAM_ALARM,
                        Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM) * 6 / 10), 0);
            }
        } catch (Exception e) {
            // ignore
        }
        android.content.SharedPreferences sp = getSharedPreferences(AdhanScheduler.PREFS, 0);
        String file = sp.getString("file", "");
        String url = sp.getString("url", "");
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
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    mp.start();
                    AdhanScheduler.log(AdhanService.this, "پخش صدا شروع شد");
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
                    AdhanScheduler.log(AdhanService.this, "خطای پخش " + what + "/" + extra + " ← صدای پیش‌فرض");
                    fallbackRingtone();
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            AdhanScheduler.log(this, "استثنا در پخش: " + e.getClass().getSimpleName());
            fallbackRingtone();
        }
        startInterruptWatch();
        // safety: never play longer than 12 minutes
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                shutdown();
            }
        }, 12 * 60 * 1000L);
    }

    private void fallbackRingtone() {
        if (triedFallback) {
            shutdown();
            return;
        }
        triedFallback = true;
        releasePlayer();
        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            player = new MediaPlayer();
            player.setDataSource(this, u);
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
            player.prepareAsync();
        } catch (Exception e) {
            shutdown();
        }
    }

    private void releasePlayer() {
        if (player != null) {
            try {
                player.stop();
            } catch (Exception e) {
                // ignore
            }
            try {
                player.release();
            } catch (Exception e) {
                // ignore
            }
            player = null;
        }
    }

    /* ===== قطع اذان: دکمهٔ صدا، پخش آهنگ از برنامهٔ دیگر، تماس ورودی/خروجی ===== */
    private long watchStart = 0;
    private android.media.AudioManager watchAm;
    private android.media.AudioManager.OnAudioFocusChangeListener focusListener;
    private android.media.AudioFocusRequest focusReq;
    private android.content.BroadcastReceiver volRx;
    private Runnable callPoll;

    private void interrupted(String why) {
        if (!playing) return;
        AdhanScheduler.log(this, "اذان قطع شد: " + why);
        shutdown();
    }

    private void startInterruptWatch() {
        stopInterruptWatch();
        watchStart = System.currentTimeMillis();
        try {
            watchAm = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
        } catch (Exception e) {
            watchAm = null;
        }
        if (watchAm == null) return;
        // ۱) پخش صدای برنامهٔ دیگر (آهنگ، ویدیو، ...) یا تماس ← از دست رفتن فوکوس صدا
        try {
            focusListener = new android.media.AudioManager.OnAudioFocusChangeListener() {
                @Override
                public void onAudioFocusChange(int change) {
                    if (System.currentTimeMillis() - watchStart < 2500L) return;
                    if (change == android.media.AudioManager.AUDIOFOCUS_LOSS
                            || change == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        interrupted("برنامهٔ دیگری صدا پخش کرد");
                    }
                }
            };
            if (Build.VERSION.SDK_INT >= 26) {
                focusReq = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setOnAudioFocusChangeListener(focusListener, handler)
                        .build();
                watchAm.requestAudioFocus(focusReq);
            } else {
                watchAm.requestAudioFocus(focusListener, android.media.AudioManager.STREAM_ALARM,
                        android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            }
        } catch (Exception e) {
            // ignore
        }
        // ۲) دکمهٔ بلند/کم کردن صدا
        try {
            volRx = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    if (System.currentTimeMillis() - watchStart < 3000L) return; // تغییر صدای خود برنامه
                    interrupted("دکمهٔ صدا زده شد");
                }
            };
            android.content.IntentFilter f = new android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION");
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(volRx, f, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(volRx, f);
            }
        } catch (Exception e) {
            volRx = null;
        }
        // ۳) تماس ورودی/خروجی (بدون نیاز به مجوز): حالت صدای سیستم از حالت عادی خارج می‌شود
        callPoll = new Runnable() {
            @Override
            public void run() {
                try {
                    if (watchAm != null && watchAm.getMode() != android.media.AudioManager.MODE_NORMAL) {
                        interrupted("تماس تلفنی");
                        return;
                    }
                } catch (Exception e) {
                    // ignore
                }
                if (playing) handler.postDelayed(this, 600L);
            }
        };
        handler.postDelayed(callPoll, 1500L);
    }

    private void stopInterruptWatch() {
        try {
            if (watchAm != null) {
                if (Build.VERSION.SDK_INT >= 26) {
                    if (focusReq != null) watchAm.abandonAudioFocusRequest(focusReq);
                } else if (focusListener != null) {
                    watchAm.abandonAudioFocus(focusListener);
                }
            }
        } catch (Exception e) {
            // ignore
        }
        focusReq = null;
        focusListener = null;
        try {
            if (volRx != null) unregisterReceiver(volRx);
        } catch (Exception e) {
            // ignore
        }
        volRx = null;
        callPoll = null;
    }

    private void shutdown() {
        playing = false;
        stopInterruptWatch();
        handler.removeCallbacksAndMessages(null);
        releasePlayer();
        try {
            if (wake != null && wake.isHeld()) wake.release();
        } catch (Exception e) {
            // ignore
        }
        wake = null;
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        playing = false;
        stopInterruptWatch();
        handler.removeCallbacksAndMessages(null);
        releasePlayer();
        super.onDestroy();
    }
}
