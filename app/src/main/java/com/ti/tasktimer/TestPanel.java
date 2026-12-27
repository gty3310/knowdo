package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 测试面板（测试者模式）：一个可缩小的悬浮窗，单独一个，不和别的悬浮窗共用。
 *
 * - 缩小时是一个小圆点「测 3/9」，可拖到任意位置；点一下展开。
 * - 展开后列出这一版要测的条目，每条可点 ✓（测过没问题）或 ✗（有问题，底下写一句发生了什么）；
 *   带「快进」的条目（如睡前锁）点一下就把时间点挪到几分钟后，白天也能测。
 * - 测试者模式开着、有悬浮窗权限时，打开知行就会出现小圆点（MainActivity.onResume 调 ensure）；
 *   在设置里关掉测试者模式就收掉。
 * 只在主线程调。
 */
public final class TestPanel {

    private static View root;
    private static WindowManager.LayoutParams lp;
    private static boolean expanded;

    private TestPanel() {}

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 测试者模式开着就保证小圆点在；关着就收掉。 */
    public static void ensure(Context c) {
        if (!ScreenGuardPrefs.diagMode(c) || !AlertHelper.canDrawOverlays(c)) {
            hide(c);
            return;
        }
        if (root != null) return;
        expanded = false;
        build(c.getApplicationContext());
        TestPlan.refresh(c, ok -> rebuild());
    }

    public static void hide(Context c) {
        if (root == null) return;
        try {
            ((WindowManager) c.getApplicationContext().getSystemService(Context.WINDOW_SERVICE)).removeView(root);
        } catch (Exception e) {
            android.util.Log.w("TestPanel", "remove failed", e);
        }
        root = null;
    }

    private static void rebuild() {
        if (root == null) return;
        Context c = root.getContext();
        hide(c);
        build(c);
    }

    private static GradientDrawable bg(Context c, int fill, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    private static TextView tv(Context c, String t, float size, int color) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private static TextView chip(Context c, String t, int color) {
        TextView v = tv(c, t, 15, color);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        return v;
    }

    private static final int INK = Color.rgb(247, 243, 236);
    private static final int SUB = Color.rgb(178, 190, 183);
    private static final int OK = Color.rgb(120, 200, 140);
    private static final int BAD = Color.rgb(230, 110, 90);

    private static void build(final Context c) {
        WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        Strings.init(c);
        int total = TestPlan.items(c).length();
        String count = TestPlan.doneCount(c) + "/" + total;

        View v;
        if (!expanded) {
            TextView dot = tv(c, Strings.testDot() + " " + count, 13, INK);
            dot.setGravity(Gravity.CENTER);
            dot.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
            dot.setBackground(bg(c, Color.argb(225, 31, 47, 42), 20));
            v = dot;
        } else {
            v = panel(c, count);
        }

        boolean first = lp == null;
        if (first) {
            lp = new WindowManager.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.END;
            lp.x = dp(c, 8);
            lp.y = dp(c, 160);
        }
        lp.width = expanded ? dp(c, 300) : ViewGroup.LayoutParams.WRAP_CONTENT;
        lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        View drag = expanded ? v.findViewWithTag("drag") : v;
        if (drag != null) drag.setOnTouchListener(new Dragger(c, !expanded));
        try {
            wm.addView(v, lp);
            root = v;
        } catch (Exception e) {
            android.util.Log.w("TestPanel", "add failed", e);
            root = null;
        }
    }

    private static View panel(final Context c, String count) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 12));
        box.setBackground(bg(c, Color.argb(240, 31, 47, 42), 14));

        LinearLayout head = new LinearLayout(c);
        head.setTag("drag");
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = tv(c, Strings.testTitle(TestPlan.versionName(c)) + "  " + count, 14, INK);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(title);
        TextView refresh = chip(c, "↻", SUB);
        refresh.setOnClickListener(x -> {
            Toast.makeText(c, Strings.testRefreshing(), Toast.LENGTH_SHORT).show();
            TestPlan.refresh(c, ok -> {
                if (!ok) Toast.makeText(c, Strings.testRefreshFailed(), Toast.LENGTH_SHORT).show();
                rebuild();
            });
        });
        head.addView(refresh);
        TextView min = chip(c, "—", SUB);
        min.setOnClickListener(x -> { expanded = false; rebuild(); });
        head.addView(min);
        box.addView(head);

        if (!Supa.isLoggedIn(c)) {
            TextView n = tv(c, Strings.testNotLoggedIn(), 11, SUB);
            n.setPadding(0, dp(c, 2), 0, dp(c, 4));
            box.addView(n);
        }

        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        JSONArray items = TestPlan.items(c);
        if (items.length() == 0) list.addView(tv(c, Strings.testEmpty(), 13, SUB));
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it != null) list.addView(itemRow(c, i + 1, it));
        }
        ScrollView sc = new ScrollView(c);
        sc.addView(list);
        int maxH = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.55f);
        sc.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.min(maxH, dp(c, 64) * Math.max(1, items.length()) + dp(c, 40))));
        box.addView(sc);
        return box;
    }

    private static View itemRow(final Context c, int n, final JSONObject it) {
        final String id = it.optString("id");
        String st = TestPlan.status(c, id);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(c, 8), 0, dp(c, 4));

        String mark = TestPlan.PASS.equals(st) ? "✓ " : TestPlan.FAIL.equals(st) ? "✗ " : "";
        int color = TestPlan.PASS.equals(st) ? OK : TestPlan.FAIL.equals(st) ? BAD : INK;
        row.addView(tv(c, mark + n + ". " + it.optString(Strings.en() ? "en" : "zh", it.optString("zh")), 13, color));
        if (TestPlan.FAIL.equals(st) && !TestPlan.note(c, id).isEmpty()) {
            row.addView(tv(c, "   " + TestPlan.note(c, id), 12, SUB));
        }

        LinearLayout btns = new LinearLayout(c);
        btns.setGravity(Gravity.END);
        if ("bedtime_soon".equals(it.optString("action"))) {
            TextView ff = chip(c, Strings.testFastForward(), SUB);
            ff.setOnClickListener(x -> {
                BedtimeLock.testSoon(c);
                Toast.makeText(c, Strings.testFastForwardDone(), Toast.LENGTH_LONG).show();
            });
            btns.addView(ff);
        }
        if ("end_now".equals(it.optString("action"))) {
            // issue #24：把当前计时立刻快进到点（结束点设到现在，下一拍走到点逻辑），
            // 测各档到点行为不用真等；不定型任务无结束点，点了只提示去改大致时间
            TextView ff = chip(c, Strings.testFastForward(), SUB);
            ff.setOnClickListener(x -> {
                if (TimerState.isOpen(c)) {
                    Toast.makeText(c, Strings.en()
                            ? "Open-ended task: shorten its rough time instead"
                            : "不定型任务没有结束点：把大致时间改小来测", Toast.LENGTH_LONG).show();
                    return;
                }
                TimerState.finishNow(c);
                Toast.makeText(c, Strings.testFastForwardDone(), Toast.LENGTH_LONG).show();
            });
            btns.addView(ff);
        }
        TextView ok = chip(c, "✓", OK);
        ok.setOnClickListener(x -> { TestPlan.mark(c, it, TestPlan.PASS, ""); rebuild(); });
        btns.addView(ok);
        TextView bad = chip(c, "✗", BAD);
        btns.addView(bad);
        row.addView(btns);

        final LinearLayout noteBox = new LinearLayout(c);
        noteBox.setVisibility(View.GONE);
        final EditText in = new EditText(c);
        in.setHint(Strings.testNoteHint());
        in.setTextColor(INK);
        in.setHintTextColor(SUB);
        in.setTextSize(13);
        in.setText(TestPlan.note(c, id));
        in.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        noteBox.addView(in);
        TextView send = chip(c, Strings.testNoteSend(), INK);
        send.setOnClickListener(x -> {
            TestPlan.mark(c, it, TestPlan.FAIL, in.getText().toString().trim());
            setFocusable(c, false);
            rebuild();
        });
        noteBox.addView(send);
        row.addView(noteBox);

        bad.setOnClickListener(x -> {
            noteBox.setVisibility(View.VISIBLE);
            setFocusable(c, true); // 要打字：悬浮窗临时可获焦点
            in.requestFocus();
            InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(in, InputMethodManager.SHOW_IMPLICIT);
        });
        return row;
    }

    private static void setFocusable(Context c, boolean on) {
        if (root == null || lp == null) return;
        if (on) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        try {
            ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(root, lp);
        } catch (Exception e) {
            android.util.Log.w("TestPanel", "update failed", e);
        }
    }

    /** 拖动；小圆点上的「点一下」＝展开。 */
    private static final class Dragger implements View.OnTouchListener {
        private final Context c;
        private final boolean tapExpands;
        private int sx, sy;
        private float tx, ty;
        private boolean moved;

        Dragger(Context c, boolean tapExpands) { this.c = c; this.tapExpands = tapExpands; }

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (lp == null || root == null) return false;
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    sx = lp.x; sy = lp.y; tx = e.getRawX(); ty = e.getRawY(); moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int dx = (int) (e.getRawX() - tx), dy = (int) (e.getRawY() - ty);
                    if (Math.abs(dx) + Math.abs(dy) > 8) moved = true;
                    lp.x = sx - dx; // gravity END：x 向左为正
                    lp.y = sy + dy;
                    try {
                        ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(root, lp);
                    } catch (Exception ignored) { }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved && tapExpands) { expanded = true; rebuild(); }
                    return true;
                default:
                    return false;
            }
        }
    }
}
