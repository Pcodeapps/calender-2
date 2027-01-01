package com.parsagames.amiralmomenincalendar;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

/** صفحهٔ اذان؛ روی قفل‌صفحه هم نمایش داده می‌شود (گوشی روشن یا خاموش) */
public class AdhanScreenActivity extends Activity {
    private final Handler handler = new Handler();
    private ImageView spk;
    private ThemeColors.T th;
    private boolean muted = false;
    private Runnable poll;
    private boolean seenPlaying = false;
    private int idle = 0;
    private static java.lang.ref.WeakReference<AdhanScreenActivity> cur;

    /** بعد از تمام شدن صدای اذان، صفحهٔ اذان بسته می‌شود */
    static void closeIfOpen() {
        final AdhanScreenActivity a = cur == null ? null : cur.get();
        if (a == null) return;
        a.handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                try { a.finish(); } catch (Exception e) { /* ignore */ }
            }
        }, 1500L);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON);
        cur = new java.lang.ref.WeakReference<AdhanScreenActivity>(this);
        build();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        startPoll();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (poll != null) handler.removeCallbacks(poll);
    }

    private void startPoll() {
        if (poll != null) handler.removeCallbacks(poll);
        poll = new Runnable() {
            @Override
            public void run() {
                if (AdhanService.playing) { seenPlaying = true; idle = 0; }
                else {
                    idle++;
                    if (!muted) setMuted(true);
                    if ((seenPlaying && idle >= 3) || idle >= 30) { finish(); return; }
                }
                handler.postDelayed(this, 1000L);
            }
        };
        handler.postDelayed(poll, 1000L);
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static String fa(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') sb.append((char) ('۰' + (c - '0')));
            else sb.append(c);
        }
        return sb.toString();
    }

    private TextView tv(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER);
        v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private GradientDrawable box(int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private int mix(int a, int b, float k) {
        int r = (int) (Color.red(a) * (1 - k) + Color.red(b) * k);
        int g = (int) (Color.green(a) * (1 - k) + Color.green(b) * k);
        int bl = (int) (Color.blue(a) * (1 - k) + Color.blue(b) * k);
        return Color.rgb(r, g, bl);
    }

    private void build() {
        th = ThemeColors.get(this, "app");
        String name = getIntent() != null ? getIntent().getStringExtra("name") : null;
        if (name == null || name.length() == 0) name = AdhanService.curName;
        if (name == null || name.length() == 0) name = "اذان";
        String kind = name.contains("صبح") ? "fajr" : (name.contains("ظهر") ? "dhuhr" : (name.contains("مغرب") ? "maghrib" : ""));

        JSONObject day = null;
        try {
            String all = getSharedPreferences(AdhanScheduler.PREFS, 0).getString("widget", "");
            if (all != null && all.length() > 2) {
                Calendar c = Calendar.getInstance();
                String key = String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
                day = new JSONObject(all).optJSONObject(key);
            }
        } catch (Exception e) {
            day = null;
        }

        int cardBg = mix(th.bg, th.text, 0.07f);
        int line = mix(th.bg, th.text, 0.18f);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(th.bg);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(18), dp(34), dp(18), dp(22));
        sv.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(tv("🔔", 30, th.gold, false));
        root.addView(tv(name, 28, th.gold, true));

        if (day != null) {
            String d1 = day.optString("wd", "") + (day.optString("j", "").length() > 0 ? "  " + day.optString("j", "") : "");
            root.addView(tv(d1, 16, th.text, true), lpTop(10));
            String d2 = day.optString("h", "");
            String g = day.optString("g", "");
            String d3 = d2 + (d2.length() > 0 && g.length() > 0 ? "   •   " : "") + g;
            if (d3.length() > 0) root.addView(tv(d3, 13, th.dim, false), lpTop(4));
            String city = day.optString("city", "");
            if (city.length() > 0) root.addView(tv("📍 " + city, 14, th.azure, true), lpTop(10));

            JSONObject t = day.optJSONObject("t");
            if (t != null) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                row.setBackground(box(cardBg, line, 14));
                row.setPadding(dp(4), dp(10), dp(4), dp(10));
                String[][] cols = {{"fajr", "اذان صبح"}, {"sunrise", "طلوع"}, {"dhuhr", "اذان ظهر"},
                        {"sunset", "غروب"}, {"maghrib", "اذان مغرب"}, {"midnight", "نیمه‌شب"}};
                for (int i = 0; i < cols.length; i++) {
                    LinearLayout col = new LinearLayout(this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    col.setGravity(Gravity.CENTER);
                    boolean on = cols[i][0].equals(kind);
                    TextView lb = tv(cols[i][1], 10.5f, on ? th.gold : th.dim, on);
                    TextView tm = tv(fa(t.optString(cols[i][0], "—")), 15, on ? th.gold : th.text, true);
                    col.addView(lb);
                    col.addView(tm);
                    row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }
                root.addView(row, lpTop(14));
            }

            String zk = day.optString("zk", "");
            if (zk.length() > 0) {
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(box(cardBg, line, 14));
                card.setPadding(dp(14), dp(12), dp(14), dp(12));
                card.addView(tv("📿 ذکر روز", 13, th.gold, true));
                TextView z = tv(zk, 20, th.text, true);
                z.setLineSpacing(0, 1.3f);
                card.addView(z, lpTop(6));
                String zc = day.optString("zc", "");
                if (zc.length() > 0) card.addView(tv(zc, 13, th.azure, true), lpTop(4));
                root.addView(card, lpTop(14));
            }
            String zs = day.optString("zs", "");
            if ("fajr".equals(kind) && zs.length() > 0) {
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(box(cardBg, line, 14));
                card.setPadding(dp(14), dp(12), dp(14), dp(12));
                card.addView(tv("🌅 ذکر بعد از نماز صبح", 13, th.gold, true));
                card.addView(tv(zs, 20, th.text, true), lpTop(6));
                String zsc = day.optString("zsc", "");
                if (zsc.length() > 0) card.addView(tv(zsc, 13, th.azure, true), lpTop(4));
                String zb = day.optString("zsb", "");
                if (zb.length() > 0) card.addView(tv(zb, 12, th.dim, false), lpTop(4));
                root.addView(card, lpTop(10));
            }
        }

        View spacer = new View(this);
        root.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        btns.setGravity(Gravity.CENTER);
        btns.addView(button(0, "قبله‌نما", "qibla"), btnLp());
        btns.addView(button(1, "ذکر شمار", "dhikr"), btnLp());
        btns.addView(button(2, "رکعت‌شمار", "rakat"), btnLp());
        btns.addView(button(3, "صدای اذان", ""), btnLp());
        LinearLayout.LayoutParams bl = lpTop(18);
        root.addView(btns, bl);

        setContentView(sv);
        muted = !AdhanService.playing;
        applyMuteIcon();
    }

    private LinearLayout.LayoutParams lpTop(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(topDp);
        return p;
    }

    private LinearLayout.LayoutParams btnLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.leftMargin = dp(4);
        p.rightMargin = dp(4);
        return p;
    }

    private View button(int kind, String label, final String target) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(box(mix(th.bg, th.text, 0.09f), th.gold, 16));
        int sz = dp(64);
        col.addView(tile, new LinearLayout.LayoutParams(sz, sz));
        if (kind == 0) {
            TextView e = tv("🧭", 28, th.gold, false);
            tile.addView(e, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            ImageView iv = new ImageView(this);
            int res = getResources().getIdentifier(kind == 1 ? "ic_adhan_dhikr" : (kind == 2 ? "ic_adhan_rakat" : "ic_adhan_spk"), "drawable", getPackageName());
            if (res != 0) iv.setImageResource(res);
            iv.setColorFilter(th.gold);
            iv.setPadding(dp(16), dp(16), dp(16), dp(16));
            tile.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (kind == 3) spk = iv;
        }
        col.addView(tv(label, 12, th.text, false), lpTop(6));
        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (target.length() == 0) {
                    AdhanService.requestStop(AdhanScreenActivity.this);
                    setMuted(true);
                } else {
                    openApp(target);
                }
            }
        });
        return col;
    }

    private void setMuted(boolean m) {
        muted = m;
        applyMuteIcon();
    }

    private void applyMuteIcon() {
        if (spk == null) return;
        int res = getResources().getIdentifier(muted ? "ic_adhan_spk_off" : "ic_adhan_spk", "drawable", getPackageName());
        if (res != 0) spk.setImageResource(res);
        spk.setColorFilter(th.gold);
    }

    /** باز کردن برنامه در بخش خواسته‌شده (قفل صفحه هم باز می‌شود) */
    private void openApp(final String target) {
        getSharedPreferences(AdhanScheduler.PREFS, 0).edit().putString("pending_open", target).apply();
        final Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch == null) return;
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        launch.putExtra("open", target);
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && km != null && km.isKeyguardLocked()) {
            km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override
                public void onDismissSucceeded() {
                    go(launch);
                }

                @Override
                public void onDismissCancelled() {
                    // کاربر قفل را باز نکرد
                }

                @Override
                public void onDismissError() {
                    go(launch);
                }
            });
        } else {
            go(launch);
        }
    }

    private void go(Intent launch) {
        try {
            startActivity(launch);
        } catch (Exception e) {
            // ignore
        }
        finish();
    }

    @Override
    protected void onDestroy() {
        if (poll != null) handler.removeCallbacks(poll);
        super.onDestroy();
        if (cur != null && cur.get() == this) cur = null;
    }
}
