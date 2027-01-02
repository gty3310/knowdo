package com.ti.tasktimer;

import android.app.Activity;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 强制模式的那一页：回桌面或打开别的软件时弹它，只列能用的软件。是普通页面不是盖屏层，
 * 所以别的软件的悬浮窗照常浮在上面。从悬浮窗点进不放行的软件，会再回到这页。
 */
public class ForceHomeActivity extends Activity {
    private static final int TOP = 5;
    private static final long USAGE_SPAN_MS = 7L * 24 * 60 * 60 * 1000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean toolsOpen;
    /** 最近 7 天每个软件在前台的时长；没给「使用情况访问」就是空的，不显示「最常用」。 */
    private Map<String, Long> usage = new HashMap<>();
    private EditText search;
    private LinearLayout root; // 搜索框以下的部分，每次重画

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Strings.init(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(28);
        page.setPadding(pad, dp(56), pad, pad);
        page.setFocusableInTouchMode(true); // 进页面不自动弹键盘
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        search = AppSearch.box(this, q -> render());
        search.setTextColor(Color.rgb(40, 34, 28));
        search.setHintTextColor(Color.rgb(110, 100, 90));
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        page.addView(search);
        page.addView(root);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(247, 243, 236));
        scroll.addView(page);
        setContentView(scroll);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        usage = readUsage();
        search.setText("");
        search.clearFocus();
        render();
    }

    @Override
    protected void onPause() {
        main.removeCallbacksAndMessages(null);
        super.onPause();
    }

    /** 返回键不离开这页。 */
    @Override
    public void onBackPressed() { }

    private void render() {
        main.removeCallbacksAndMessages(null);
        final XinfaLock.Focus f = XinfaLock.focus(this);
        if (f == null) { // 到点了，或正在临时解锁
            finish();
            return;
        }
        root.removeAllViews();
        root.addView(text(Strings.forceTitle(f.name, f.until), 24, true));
        root.addView(text(Strings.xinfaLockLeft((int) Math.max(1, (f.leftMs + 59_999L) / 60_000L)), 16, false));
        String query = search.getText().toString().trim();
        if (query.isEmpty()) showAll(f);
        else showMatches(f, query);
        root.addView(text(Strings.forceStillWorks(ForceExit.NONE.equals(f.exit)), 14, false));
        if (!ForceExit.NONE.equals(f.exit)) {
            root.addView(button(Strings.forceExitButton(), v -> startActivity(
                    new Intent(this, ForceExitActivity.class)
                            .putExtra(ForceExitActivity.EXTRA_ID, f.id)
                            .putExtra(ForceExitActivity.EXTRA_NAME, f.name))));
        }
        main.postDelayed(this::render, 15_000L);
    }

    /** 这一页上能点开的软件：环境里的、电话短信闹钟，加必要工具。知行自己另放。 */
    private Set<String> openable(XinfaLock.Focus f) {
        Set<String> all = new LinkedHashSet<>(ForceMode.shown(this, f.apps));
        all.addAll(f.tools);
        all.remove(getPackageName());
        for (Iterator<String> it = all.iterator(); it.hasNext(); ) {
            if (getPackageManager().getLaunchIntentForPackage(it.next()) == null) it.remove();
        }
        return all;
    }

    private void showAll(final XinfaLock.Focus f) {
        Set<String> all = openable(f);
        // 能开的本来就不超过 5 个时，不用再挑
        List<String> top = all.size() > TOP ? ForceMode.mostUsed(all, usage, TOP) : new ArrayList<String>();
        if (!top.isEmpty()) {
            root.addView(text(Strings.forceTop(), 16, false));
            for (String pkg : top) addOpen(root, pkg);
        }
        root.addView(text(top.isEmpty() ? Strings.forceOnlyThese() : Strings.forceRest(), 16, false));
        List<String> apps = ForceMode.shown(this, f.apps);
        for (String pkg : apps) {
            if (!pkg.equals(getPackageName()) && !top.contains(pkg)) addOpen(root, pkg);
        }
        addSites(f, "");
        addOpen(root, getPackageName());

        final LinearLayout more = new LinearLayout(this);
        more.setOrientation(LinearLayout.VERTICAL);
        more.setVisibility(toolsOpen ? View.VISIBLE : View.GONE);
        for (String pkg : f.tools) if (!apps.contains(pkg) && !top.contains(pkg)) addOpen(more, pkg);
        if (more.getChildCount() > 0) {
            toolsSection(root, more, () -> toolsOpen = more.getVisibility() == View.VISIBLE);
        }
    }

    /** 搜索只在这一页本来就能开的东西里找，搜不出别的。 */
    private void showMatches(XinfaLock.Focus f, String query) {
        int before = root.getChildCount();
        Set<String> all = openable(f);
        all.add(getPackageName());
        for (String pkg : all) {
            if (AppSearch.matches(AppLister.labelOf(this, pkg), pkg, query)) addOpen(root, pkg);
        }
        addSites(f, query);
        if (root.getChildCount() == before) root.addView(text(Strings.forceNoMatch(), 16, false));
    }

    private void addSites(XinfaLock.Focus f, String query) {
        final String browser = f.sites.isEmpty() ? null : BrowserSite.opener(this);
        if (browser == null) return;
        for (final String site : new java.util.TreeSet<>(f.sites)) {
            if (AppSearch.matches(site, site, query)) {
                root.addView(button(site, v -> BrowserSite.open(this, browser, site)));
            }
        }
    }

    private Map<String, Long> readUsage() {
        Map<String, Long> out = new HashMap<>();
        if (!new UsageStatsDetector().isReady(this)) return out;
        try {
            UsageStatsManager usm = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            for (Map.Entry<String, UsageStats> e
                    : usm.queryAndAggregateUsageStats(now - USAGE_SPAN_MS, now).entrySet()) {
                out.put(e.getKey(), e.getValue().getTotalTimeInForeground());
            }
        } catch (Exception e) {
            android.util.Log.w("ForceHome", "read usage failed", e);
        }
        return out;
    }

    /**
     * 「必要工具」是一个开合标题，不是又一个软件按钮：一条分隔线、带 ▸／▾ 的小字，点开后
     * 工具缩进列在下面。盖屏层那一页（{@link XinfaLock}）也用这个。
     *
     * @param onToggle 开合之后调一下；不需要传 null
     */
    static void toolsSection(LinearLayout root, final LinearLayout more, final Runnable onToggle) {
        Context c = root.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        View line = new View(c);
        line.setBackgroundColor(Color.rgb(214, 206, 192));
        LinearLayout.LayoutParams lineAt = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(d)));
        lineAt.topMargin = Math.round(22 * d);
        root.addView(line, lineAt);

        final int count = more.getChildCount();
        final TextView head = new TextView(c);
        head.setText(Strings.forceToolsHeader(more.getVisibility() == View.VISIBLE, count));
        head.setTextSize(15);
        head.setTextColor(Color.rgb(110, 100, 90));
        head.setPadding(0, Math.round(14 * d), 0, Math.round(6 * d));
        head.setOnClickListener(v -> {
            boolean open = more.getVisibility() != View.VISIBLE;
            more.setVisibility(open ? View.VISIBLE : View.GONE);
            head.setText(Strings.forceToolsHeader(open, count));
            if (onToggle != null) onToggle.run();
        });
        root.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        more.setPadding(Math.round(18 * d), 0, 0, 0);
        root.addView(more);
    }

    private void addOpen(LinearLayout box, String pkg) {
        final Intent open = getPackageManager().getLaunchIntentForPackage(pkg);
        if (open == null) return; // 输入法这类没有图标的不列
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        box.addView(button(AppLister.labelOf(this, pkg), v -> {
            try {
                startActivity(open);
            } catch (Exception e) {
                android.util.Log.w("ForceHome", "open allowed app failed", e);
            }
        }));
    }

    private TextView text(String s, int size, boolean serif) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.rgb(40, 34, 28));
        if (serif) t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        t.setPadding(0, dp(8), 0, dp(8));
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
