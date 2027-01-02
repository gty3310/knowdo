package com.ti.tasktimer;

import android.app.Activity;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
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
        int side = Kit.dp(this, 24);
        page.setPadding(side, Kit.dp(this, 48), side, Kit.dp(this, 32));
        page.setFocusableInTouchMode(true); // 进页面不自动弹键盘
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        search = AppSearch.box(this, q -> render());
        Kit.field(search);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        page.addView(search);
        page.addView(root);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Kit.bg(this));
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
        TextView title = Kit.title(this, f.name);
        title.setPadding(0, Kit.dp(this, 28), 0, Kit.dp(this, 4));
        root.addView(title);
        root.addView(status(f));
        String query = search.getText().toString().trim();
        if (query.isEmpty()) showAll(f);
        else showMatches(f, query);
        TextView note = Kit.note(this, Strings.forceStillWorks(ForceExit.NONE.equals(f.exit)));
        note.setPadding(0, Kit.dp(this, 20), 0, Kit.dp(this, 16));
        root.addView(note);
        if (!ForceExit.NONE.equals(f.exit)) {
            root.addView(Kit.secondary(this, Strings.forceExitButton(), v -> startActivity(
                    new Intent(this, ForceExitActivity.class)
                            .putExtra(ForceExitActivity.EXTRA_ID, f.id)
                            .putExtra(ForceExitActivity.EXTRA_NAME, f.name))));
        }
        main.postDelayed(this::render, 15_000L);
    }

    /** 标题下面那一行：朱砂红小点记着「正锁着」，后面写锁到几点、还有几分钟。 */
    private View status(XinfaLock.Focus f) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(Kit.dot(this));
        TextView t = Kit.note(this, Strings.forceStatus(f.until,
                (int) Math.max(1, (f.leftMs + 59_999L) / 60_000L)));
        t.setPadding(Kit.dp(this, 8), 0, 0, 0);
        line.addView(t);
        return line;
    }

    /** 一组小标题加它下面那条顶线。 */
    private void group(String name) {
        root.addView(Kit.section(this, name));
        root.addView(Kit.divider(this));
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
            group(Strings.forceTop());
            for (String pkg : top) addOpen(root, pkg);
        }
        group(top.isEmpty() ? Strings.forceOnlyThese() : Strings.forceRest());
        List<String> apps = ForceMode.shown(this, f.apps);
        for (String pkg : apps) {
            if (!pkg.equals(getPackageName()) && !top.contains(pkg)) addOpen(root, pkg);
        }
        addSites(f, "");
        addOpen(root, getPackageName());

        final LinearLayout more = new LinearLayout(this);
        more.setOrientation(LinearLayout.VERTICAL);
        more.setPadding(Kit.dp(this, 18), 0, 0, 0);
        for (String pkg : f.tools) if (!apps.contains(pkg) && !top.contains(pkg)) addOpen(more, pkg);
        if (more.getChildCount() == 0) return;
        // 开合栏：和软件行同一种行，右边是 ▸／▾，点开后工具缩进列在下面
        root.addView(Kit.row(this, Strings.forceToolsName(more.getChildCount()), null,
                toolsOpen ? "▾" : "▸", v -> {
                    toolsOpen = !toolsOpen;
                    render();
                }));
        if (toolsOpen) root.addView(more);
    }

    /** 搜索只在这一页本来就能开的东西里找，搜不出别的。 */
    private void showMatches(XinfaLock.Focus f, String query) {
        root.addView(Kit.section(this, Strings.forceOnlyThese()));
        root.addView(Kit.divider(this));
        int before = root.getChildCount();
        Set<String> all = openable(f);
        all.add(getPackageName());
        for (String pkg : all) {
            if (AppSearch.matches(AppLister.labelOf(this, pkg), pkg, query)) addOpen(root, pkg);
        }
        addSites(f, query);
        if (root.getChildCount() == before) {
            TextView none = Kit.note(this, Strings.forceNoMatch());
            none.setPadding(0, Kit.dp(this, 20), 0, 0);
            root.addView(none);
        }
    }

    private void addSites(XinfaLock.Focus f, String query) {
        final String browser = f.sites.isEmpty() ? null : BrowserSite.opener(this);
        if (browser == null) return;
        for (final String site : new java.util.TreeSet<>(f.sites)) {
            if (AppSearch.matches(site, site, query)) {
                root.addView(Kit.row(this, site, Strings.forceSiteNote(), "›",
                        v -> BrowserSite.open(this, browser, site)));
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

    private void addOpen(LinearLayout box, String pkg) {
        final Intent open = getPackageManager().getLaunchIntentForPackage(pkg);
        if (open == null) return; // 输入法这类没有图标的不列
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        box.addView(Kit.row(this, AppLister.labelOf(this, pkg), null, "›", v -> {
            try {
                startActivity(open);
            } catch (Exception e) {
                android.util.Log.w("ForceHome", "open allowed app failed", e);
            }
        }));
    }
}
