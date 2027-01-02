package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 测试面板（测试者模式）：一个可缩小的悬浮窗，单独一个，不和别的悬浮窗共用。
 *
 * - 缩小时是贴在屏幕右边的半透明小标签「测」，可上下拖（拖离右边松手会吸回去）；点一下展开。
 * - 展开后当前版本默认打开；往下可以翻以前的版本（版本号分页列出，点开哪版才拉哪版，打过的勾还在）。
 *   每条可点 ✓（测过没问题）、跳过（这次先不测，整条变灰）或 ✗（有问题，底下写一句发生了什么）；
 *   带「快进」的条目（如睡前锁）点一下就把时间点挪到几分钟后，白天也能测。
 * - 测试者模式开着、有悬浮窗权限时，打开知行就会出现小标签（MainActivity.onResume 调 ensure）；
 *   在设置里关掉测试者模式就收掉。
 * 只在主线程调。
 */
public final class TestPanel {

    private static View root;
    private static WindowManager.LayoutParams lp;
    private static boolean expanded;
    /** 小标签和展开面板各记各的位置：面板高，共用一个 y 会被系统挤走。-1＝还没放过。 */
    private static int tabY = -1, panelX = -1, panelY = -1;
    /** 以前版本的翻看状态：收起面板再展开还在，点 ↻ 清掉。 */
    private static final List<TestPlan.Version> versions = new ArrayList<>();
    private static final Set<Integer> open = new HashSet<>();
    private static final Set<Integer> loading = new HashSet<>();
    private static final Map<Integer, JSONArray> loaded = new HashMap<>();
    private static boolean moreVersions = true, loadingVersions, currentClosed;
    private static int generation;

    private TestPanel() {}

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 测试者模式开着就保证小标签在；关着就收掉。 */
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
    private static final int GREY = Color.rgb(122, 134, 128);

    private static void build(final Context c) {
        WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        Strings.init(c);

        View v;
        if (!expanded) {
            TextView tab = tv(c, Strings.testDot(), 13, INK);
            tab.setGravity(Gravity.CENTER);
            tab.setMinWidth(dp(c, 24));
            tab.setMinHeight(dp(c, 36));
            tab.setPadding(dp(c, 4), 0, dp(c, 3), 0);
            GradientDrawable g = bg(c, Color.argb(140, 31, 47, 42), 0);
            float r = dp(c, 10); // 只圆左边两个角，右边贴屏幕
            g.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
            tab.setBackground(g);
            v = tab;
        } else {
            v = panel(c);
        }

        if (lp == null) {
            lp = new WindowManager.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.END;
        }
        // 默认放在屏幕中部偏上：上面四分之一常被别的软件的侧边浮标占着
        if (tabY < 0) tabY = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.42f);
        if (panelY < 0) { panelX = dp(c, 8); panelY = dp(c, 160); }
        lp.x = expanded ? panelX : 0;
        lp.y = expanded ? panelY : tabY;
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

    private static View panel(final Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 12));
        box.setBackground(bg(c, Color.argb(240, 31, 47, 42), 14));

        LinearLayout head = new LinearLayout(c);
        head.setTag("drag");
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = tv(c, Strings.testTitle(), 14, INK);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(title);
        TextView refresh = chip(c, "↻", SUB);
        refresh.setOnClickListener(x -> {
            Toast.makeText(c, Strings.testRefreshing(), Toast.LENGTH_SHORT).show();
            resetOlder();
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

        // 当前版本：默认展开
        LinearLayout current = new LinearLayout(c);
        current.setOrientation(LinearLayout.VERTICAL);
        fillCurrent(c, current);
        list.addView(current);

        LinearLayout older = new LinearLayout(c);
        older.setOrientation(LinearLayout.VERTICAL);
        fillOlder(c, older);
        list.addView(older);

        // 内容多高就多高，最多占大半屏，超出在里面上下翻
        final int maxH = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.55f);
        ScrollView sc = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST));
            }
        };
        sc.addView(list);
        box.addView(sc);
        return box;
    }

    private static TextView header(Context c, String t, int color) {
        TextView h = tv(c, t, 14, color);
        h.setPadding(0, dp(c, 10), 0, dp(c, 6));
        return h;
    }

    private static void fillCurrent(final Context c, final LinearLayout section) {
        section.removeAllViews();
        int vc = TestPlan.planVersion(c);
        JSONArray items = TestPlan.items(c);
        if (items.length() == 0) {
            section.addView(tv(c, Strings.testEmpty(), 13, SUB));
            return;
        }
        String ver = items.optJSONObject(0) == null ? null : items.optJSONObject(0).optString("ver");
        if ((ver == null || ver.isEmpty()) && vc == TestPlan.versionCode(c)) ver = TestPlan.versionName(c);
        TextView h = header(c, (currentClosed ? "▸ " : "▾ ") + Strings.testCurrent(TestPlan.label(ver, vc))
                + "  " + TestPlan.doneCount(c, vc, items) + "/" + items.length(), INK);
        h.setOnClickListener(x -> { currentClosed = !currentClosed; fillCurrent(c, section); });
        section.addView(h);
        if (!currentClosed) addItems(c, section, vc, items, () -> fillCurrent(c, section));
    }

    private static void addItems(Context c, LinearLayout section, int vc, JSONArray items, Runnable redraw) {
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it != null) section.addView(itemRow(c, vc, i + 1, it, redraw));
        }
    }

    /** 以前的版本：先只列版本号（一页几个），点开哪版才拉哪版的条目。 */
    private static void fillOlder(final Context c, final LinearLayout box) {
        box.removeAllViews();
        for (TestPlan.Version v : versions) {
            LinearLayout section = new LinearLayout(c);
            section.setOrientation(LinearLayout.VERTICAL);
            fillVersion(c, section, v);
            box.addView(section);
        }
        if (!moreVersions) return;
        TextView more = header(c, loadingVersions ? Strings.testLoading() : Strings.testOlder(), SUB);
        more.setOnClickListener(x -> {
            if (loadingVersions) return;
            loadingVersions = true;
            more.setText(Strings.testLoading());
            int current = TestPlan.planVersion(c);
            int below = !versions.isEmpty() ? versions.get(versions.size() - 1).code
                    : current > 0 ? current : TestPlan.versionCode(c) + 1;
            final int asked = generation;
            TestPlan.loadVersions(c, below, (page, hasMore) -> {
                if (asked != generation) return; // 中途点过刷新，这页作废
                loadingVersions = false;
                if (page == null) {
                    Toast.makeText(c, Strings.testLoadFailed(), Toast.LENGTH_SHORT).show();
                } else {
                    versions.addAll(page);
                    moreVersions = hasMore;
                }
                // 面板可能已经收起或重画过：box 不在屏上了就重画整个面板
                if (box.isAttachedToWindow()) fillOlder(c, box);
                else if (expanded) rebuild();
            });
        });
        box.addView(more);
    }

    private static void fillVersion(final Context c, final LinearLayout section, final TestPlan.Version v) {
        section.removeAllViews();
        boolean isOpen = open.contains(v.code);
        JSONArray items = loaded.get(v.code);
        String count = items == null ? "" : "  " + TestPlan.doneCount(c, v.code, items) + "/" + items.length();
        TextView h = header(c, (isOpen ? "▾ " : "▸ ") + v.name + count, SUB);
        h.setOnClickListener(x -> {
            if (!open.remove(v.code)) open.add(v.code);
            fillVersion(c, section, v);
            if (!open.contains(v.code) || loaded.containsKey(v.code) || !loading.add(v.code)) return;
            final int asked = generation;
            TestPlan.loadItems(c, v.code, got -> {
                if (asked != generation) return;
                loading.remove(v.code);
                if (got == null) {
                    open.remove(v.code);
                    Toast.makeText(c, Strings.testLoadFailed(), Toast.LENGTH_SHORT).show();
                } else {
                    loaded.put(v.code, got);
                }
                if (section.isAttachedToWindow()) fillVersion(c, section, v);
                else if (expanded) rebuild();
            });
        });
        section.addView(h);
        if (!isOpen) return;
        if (items == null) section.addView(tv(c, Strings.testLoading(), 13, SUB));
        else addItems(c, section, v.code, items, () -> fillVersion(c, section, v));
    }

    private static void resetOlder() {
        generation++;
        versions.clear();
        moreVersions = true;
        loadingVersions = false;
        open.clear();
        loaded.clear();
        loading.clear();
    }

    private static View itemRow(final Context c, final int vc, int n, final JSONObject it, final Runnable redraw) {
        final String id = it.optString("id");
        String st = TestPlan.status(c, vc, id);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(c, 8), 0, dp(c, 4));

        boolean skipped = TestPlan.SKIP.equals(st);
        String mark = TestPlan.PASS.equals(st) ? "✓ " : TestPlan.FAIL.equals(st) ? "✗ " : skipped ? "– " : "";
        int color = TestPlan.PASS.equals(st) ? OK : TestPlan.FAIL.equals(st) ? BAD : skipped ? GREY : INK;
        row.addView(tv(c, mark + n + ". " + it.optString(Strings.en() ? "en" : "zh", it.optString("zh")), 13, color));
        if (TestPlan.FAIL.equals(st) && !TestPlan.note(c, vc, id).isEmpty()) {
            row.addView(tv(c, "   " + TestPlan.note(c, vc, id), 12, SUB));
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
        TextView ok = chip(c, "✓", skipped ? GREY : OK);
        ok.setOnClickListener(x -> { TestPlan.mark(c, vc, it, TestPlan.PASS, ""); redraw.run(); });
        btns.addView(ok);
        TextView skip = chip(c, Strings.testSkip(), skipped ? GREY : SUB);
        skip.setOnClickListener(x -> {
            TestPlan.mark(c, vc, it, TestPlan.SKIP, "");
            setFocusable(c, false);
            redraw.run();
        });
        btns.addView(skip);
        TextView bad = chip(c, "✗", skipped ? GREY : BAD);
        btns.addView(bad);
        row.addView(btns);

        final LinearLayout noteBox = new LinearLayout(c);
        noteBox.setVisibility(View.GONE);
        final EditText in = new EditText(c);
        in.setHint(Strings.testNoteHint());
        in.setTextColor(INK);
        in.setHintTextColor(SUB);
        in.setTextSize(13);
        in.setText(TestPlan.note(c, vc, id));
        in.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        noteBox.addView(in);
        TextView send = chip(c, Strings.testNoteSend(), INK);
        send.setOnClickListener(x -> {
            TestPlan.mark(c, vc, it, TestPlan.FAIL, in.getText().toString().trim());
            setFocusable(c, false);
            redraw.run();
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

    /** 拖动；小标签上的「点一下」＝展开，松手吸回右边。 */
    private static final class Dragger implements View.OnTouchListener {
        private final Context c;
        private final boolean isTab;
        private final int slop;
        private int sx, sy;
        private float tx, ty;
        private boolean moved;

        Dragger(Context c, boolean isTab) {
            this.c = c;
            this.isTab = isTab;
            this.slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override public boolean onTouch(View v, MotionEvent e) {
            if (lp == null || root == null) return false;
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    sx = lp.x; sy = lp.y; tx = e.getRawX(); ty = e.getRawY(); moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    int dx = (int) (e.getRawX() - tx), dy = (int) (e.getRawY() - ty);
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                    if (!moved) return true;
                    lp.x = sx - dx; // gravity END：x 向左为正
                    lp.y = sy + dy;
                    move();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (!moved) {
                        if (isTab && e.getAction() == MotionEvent.ACTION_UP) { expanded = true; rebuild(); }
                    } else if (isTab) {
                        lp.x = 0; // 吸回右边
                        int max = c.getResources().getDisplayMetrics().heightPixels - v.getHeight();
                        lp.y = tabY = Math.max(0, Math.min(lp.y, max));
                        move();
                    } else {
                        panelX = lp.x;
                        panelY = lp.y;
                    }
                    return true;
                default:
                    return false;
            }
        }

        private void move() {
            try {
                ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(root, lp);
            } catch (Exception ignored) { }
        }
    }
}
