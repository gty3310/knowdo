package com.ti.tasktimer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * 强制模式的那一页：回桌面或打开别的软件时弹它，只列能用的软件。是普通页面不是盖屏层，
 * 所以别的软件的悬浮窗照常浮在上面。从悬浮窗点进不放行的软件，会再回到这页。
 */
public class ForceHomeActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean toolsOpen;
    private LinearLayout root;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Strings.init(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(28);
        root.setPadding(pad, dp(56), pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(247, 243, 236));
        scroll.addView(root);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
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
        root.addView(text(Strings.forceOnlyThese(), 16, false));
        List<String> apps = ForceMode.shown(this, f.apps);
        for (String pkg : apps) if (!pkg.equals(getPackageName())) addOpen(root, pkg);
        final String browser = f.sites.isEmpty() ? null : BrowserSite.opener(this);
        if (browser != null) {
            for (final String site : new java.util.TreeSet<>(f.sites)) {
                root.addView(button(site, v -> BrowserSite.open(this, browser, site)));
            }
        }
        addOpen(root, getPackageName());

        final LinearLayout more = new LinearLayout(this);
        more.setOrientation(LinearLayout.VERTICAL);
        more.setVisibility(toolsOpen ? View.VISIBLE : View.GONE);
        for (String pkg : f.tools) if (!apps.contains(pkg)) addOpen(more, pkg);
        if (more.getChildCount() > 0) {
            toolsSection(root, more, () -> toolsOpen = more.getVisibility() == View.VISIBLE);
        }
        root.addView(text(Strings.forceStillWorks(ForceExit.NONE.equals(f.exit)), 14, false));
        if (!ForceExit.NONE.equals(f.exit)) {
            root.addView(button(Strings.forceExitButton(), v -> startActivity(
                    new Intent(this, ForceExitActivity.class)
                            .putExtra(ForceExitActivity.EXTRA_ID, f.id)
                            .putExtra(ForceExitActivity.EXTRA_NAME, f.name))));
        }
        main.postDelayed(this::render, 15_000L);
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
