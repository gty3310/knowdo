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
import android.view.ViewGroup;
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
    private static final int TOP = 5, TOP_MORE = 15;
    private static final long USAGE_SPAN_MS = 7L * 24 * 60 * 60 * 1000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean toolsOpen;
    private boolean topOpen;
    private String lockId = "";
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
        int side = Kit.dp(this, Kit.SIDE);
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
        lockId = f.id;
        root.removeAllViews();
        TextView title = Kit.title(this, f.name);
        title.setPadding(Kit.dp(this, Kit.INSET), Kit.dp(this, 20), Kit.dp(this, Kit.INSET), 0);
        root.addView(title);
        root.addView(status(f));
        String query = search.getText().toString().trim();
        if (query.isEmpty()) showAll(f);
        else showMatches(f, query);
        TextView note = Kit.note(this, Strings.forceStillWorks(ForceExit.NONE.equals(f.exit)));
        note.setPadding(Kit.dp(this, Kit.INSET), Kit.dp(this, 20), Kit.dp(this, Kit.INSET), Kit.dp(this, 12));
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
        line.setPadding(Kit.dp(this, Kit.INSET), 0, Kit.dp(this, Kit.INSET), 0);
        line.addView(Kit.dot(this));
        TextView t = Kit.note(this, Strings.forceStatus(f.until,
                (int) Math.max(1, (f.leftMs + 59_999L) / 60_000L)));
        t.setPadding(Kit.dp(this, 8), 0, 0, 0);
        line.addView(t);
        return line;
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

    /** 一组小标题加它下面那张白卡片。 */
    private LinearLayout group(String name) {
        root.addView(Kit.section(this, name));
        LinearLayout card = Kit.card(this);
        root.addView(card);
        return card;
    }

    private void showAll(final XinfaLock.Focus f) {
        Set<String> all = openable(f);
        // 这个任务里用过的排最前，后面按整台手机用得最多的补
        List<String> ranked = ForceUse.rank(all, ForceUse.recent(this, f.id), usage, TOP_MORE);
        // 能开的本来就不超过 5 个时不另分一组，只把顺序排好
        final boolean split = all.size() > TOP && !ranked.isEmpty();
        List<String> top = new ArrayList<>();
        if (split) {
            top.addAll(ranked.subList(0, Math.min(ranked.size(), topOpen ? TOP_MORE : TOP)));
            LinearLayout card = group(Strings.forceTop());
            for (String pkg : top) addOpen(card, pkg);
            if (ranked.size() > TOP) {
                card.addView(Kit.row(this,
                        topOpen ? Strings.forceTopLess() : Strings.forceTopMore(ranked.size()), null,
                        topOpen ? Kit.UP : Kit.DOWN, v -> {
                            topOpen = !topOpen;
                            render();
                        }));
            }
        }
        LinearLayout rest = group(split ? Strings.forceRest() : Strings.forceOnlyThese());
        List<String> apps = ForceMode.shown(this, f.apps);
        Set<String> ordered = new LinkedHashSet<>();
        if (!split) {
            for (String pkg : ranked) if (apps.contains(pkg)) ordered.add(pkg);
        }
        ordered.addAll(apps);
        for (String pkg : ordered) {
            if (!pkg.equals(getPackageName()) && !top.contains(pkg)) addOpen(rest, pkg);
        }
        addSites(rest, f, "");
        addOpen(rest, getPackageName());

        final List<String> extra = new ArrayList<>();
        for (String pkg : f.tools) {
            if (!apps.contains(pkg) && !top.contains(pkg)
                    && getPackageManager().getLaunchIntentForPackage(pkg) != null) extra.add(pkg);
        }
        if (extra.isEmpty()) return;
        // 开合栏单独一张卡，箭头朝下／朝上，和软件行分得开；点开后工具缩进列在里面
        LinearLayout tools = Kit.card(this);
        tools.addView(Kit.row(this, Strings.forceToolsName(extra.size()), null,
                toolsOpen ? Kit.UP : Kit.DOWN, v -> {
                    toolsOpen = !toolsOpen;
                    render();
                }));
        if (toolsOpen) {
            LinearLayout more = new LinearLayout(this);
            more.setOrientation(LinearLayout.VERTICAL);
            more.setPadding(Kit.dp(this, 18), 0, 0, 0);
            for (String pkg : extra) addOpen(more, pkg);
            tools.addView(more);
        }
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.topMargin = Kit.dp(this, 12);
        root.addView(tools, gap);
    }

    /** 搜索只在这一页本来就能开的东西里找，搜不出别的。 */
    private void showMatches(XinfaLock.Focus f, String query) {
        LinearLayout card = group(Strings.forceOnlyThese());
        Set<String> all = openable(f);
        all.add(getPackageName());
        for (String pkg : all) {
            if (AppSearch.matches(AppLister.labelOf(this, pkg), pkg, query)) addOpen(card, pkg);
        }
        addSites(card, f, query);
        if (card.getChildCount() == 0) {
            card.addView(Kit.row(this, Strings.forceNoMatch(), null, null, null));
        }
    }

    private void addSites(LinearLayout box, XinfaLock.Focus f, String query) {
        final String browser = f.sites.isEmpty() ? null : BrowserSite.opener(this);
        if (browser == null) return;
        for (final String site : new java.util.TreeSet<>(f.sites)) {
            if (AppSearch.matches(site, site, query)) {
                box.addView(Kit.row(this, site, Strings.forceSiteNote(), Kit.GO,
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
        box.addView(Kit.row(this, AppLister.labelOf(this, pkg), null, Kit.GO, v -> {
            ForceUse.note(this, lockId, pkg);
            try {
                startActivity(open);
            } catch (Exception e) {
                android.util.Log.w("ForceHome", "open allowed app failed", e);
            }
        }));
    }
}
