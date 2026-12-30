package com.ti.tasktimer;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 全屏锁开始前的白名单弹窗：勾好点确认就存进软件分类，以后直接锁、不再问。
 * 没人碰它 {@link #TIMEOUT_MS} 毫秒就按现有分类先锁，什么都不存，下次再问。
 */
final class LockPicker {

    static final long TIMEOUT_MS = 60_000L;

    interface Done {
        void confirmed();
        void home();
        void timedOut();
    }

    private LockPicker() {}

    private static final class Row {
        final String pkg, label;
        final boolean fixed, ticked, alarmLike;
        CheckBox box;

        Row(String pkg, String label, boolean fixed, boolean ticked, boolean alarmLike) {
            this.pkg = pkg;
            this.label = label;
            this.fixed = fixed;
            this.ticked = ticked;
            this.alarmLike = alarmLike;
        }
    }

    static View build(final Context c, final Done done) {
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] touched = {false};
        final Runnable timeout = done::timedOut;

        final TextView count = new TextView(c);
        final LinearLayout root = new LinearLayout(c) {
            @Override public boolean dispatchTouchEvent(MotionEvent ev) {
                if (!touched[0]) {
                    touched[0] = true;
                    h.removeCallbacks(timeout);
                    count.setText("");
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(247, 243, 236));
        int pad = dp(c, 24);
        root.setPadding(pad, dp(c, 56), pad, pad);
        root.setClickable(true);

        root.addView(text(c, Strings.lockPickTitle(), 24, Color.rgb(31, 47, 42)));
        root.addView(text(c, Strings.lockPickNote(), 14, Color.rgb(117, 117, 117)));
        count.setText(Strings.lockPickTimeout((int) (TIMEOUT_MS / 1000)));
        count.setTextSize(13);
        count.setTextColor(Color.rgb(217, 75, 58));
        root.addView(count);

        final LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(c);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final List<Row> rows = new ArrayList<>();
        final Button ok = button(c, Strings.lockPickOk(), Color.rgb(217, 75, 58));
        ok.setEnabled(false);
        ok.setOnClickListener(v -> {
            save(c, rows);
            done.confirmed();
        });
        root.addView(ok);
        Button home = button(c, Strings.lockGoHome(), Color.rgb(90, 90, 90));
        home.setOnClickListener(v -> done.home());
        root.addView(home);

        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                if (!touched[0]) h.postDelayed(timeout, TIMEOUT_MS);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                h.removeCallbacks(timeout);
            }
        });

        final Context app = c.getApplicationContext();
        new Thread(() -> {
            final List<Row> found = load(app);
            h.post(() -> {
                for (Row r : found) {
                    CheckBox b = new CheckBox(c);
                    b.setText(r.label);
                    b.setTextSize(17);
                    b.setTextColor(Color.rgb(31, 47, 42));
                    b.setButtonTintList(ColorStateList.valueOf(Color.rgb(31, 47, 42)));
                    b.setPadding(dp(c, 8), dp(c, 10), 0, dp(c, 10));
                    b.setChecked(r.ticked);
                    b.setEnabled(!r.fixed);
                    r.box = b;
                    rows.add(r);
                    list.addView(b);
                }
                ok.setEnabled(true);
            });
        }).start();
        return root;
    }

    /** 闹钟类排最前，再是已勾的，其余按名字。微信不列：聊天和通话一直能用。 */
    private static List<Row> load(Context c) {
        List<Row> out = new ArrayList<>();
        Set<String> alarms = LockPass.alarmApps(c);
        String dialer = LockPass.dialer(c);
        for (AppClass.App a : AppClass.launchable(c)) {
            if (BedtimeRules.WECHAT.equals(a.pkg)) continue;
            boolean fixed = BedtimeRules.isPhonePkg(a.pkg) || BedtimeRules.isClockPkg(a.pkg)
                    || a.pkg.equals(dialer);
            String low = a.label.toLowerCase();
            boolean alarmLike = alarms.contains(a.pkg) || low.contains("闹")
                    || low.contains("alarm") || low.contains("clock") || low.contains("时钟");
            boolean ticked = fixed || alarms.contains(a.pkg)
                    || AppClass.ALLOW.equals(AppClass.of(c, a.pkg));
            out.add(new Row(a.pkg, a.label, fixed, ticked, alarmLike));
        }
        // launchable 已按名字排好，稳定排序只提前两类
        Collections.sort(out, (x, y) -> rank(x) - rank(y));
        return out;
    }

    private static int rank(Row r) {
        return r.alarmLike ? 0 : r.ticked ? 1 : 2;
    }

    private static void save(Context c, List<Row> rows) {
        for (Row r : rows) {
            if (r.fixed) continue;
            boolean want = r.box.isChecked();
            if (want != AppClass.ALLOW.equals(AppClass.of(c, r.pkg))) {
                AppClass.setManual(c, r.pkg, want ? AppClass.ALLOW : AppClass.NORMAL, "lock_picker");
            }
        }
        LockPass.setPicked(c);
    }

    private static TextView text(Context c, String s, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(0, 0, 0, dp(c, 8));
        return t;
    }

    private static Button button(Context c, String s, int bg) {
        Button b = new Button(c);
        b.setText(s);
        b.setTextSize(18);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 52));
        lp.topMargin = dp(c, 10);
        b.setLayoutParams(lp);
        return b;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
