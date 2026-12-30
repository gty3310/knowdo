package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 助理页（点头像页改版，用户 2026-11-29 审定小样 v3）：点头像不再直进
 * 设置，先见到小王阳明这个人。三签：
 * - 档案：四格（来历／他眼里的你／说话的规矩／提醒句，拼起来就是聊天
 *   system prompt 的人格段，改格子即改他）＋心法一节（与四格同页，
 *   数据沿用 Xinfa 本机存储，编辑仍走 XinfaActivity）；
 * - 陪修：用户立的规矩、他陪着一起守的四件事，每件一个暂停开关
 *   （Peixiu；sleep/morning 已真接线，evening/audit 本版只存开关）；
 * - 设置：常用入口深链回 SettingsActivity 的既有二级页，一项不新写，
 *   末行「全部设置」回设置页本体，旧设置一项不丢。
 */
public class AssistantActivity extends Activity {

    private static final int TAB_PROFILE = 0;
    private static final int TAB_PEIXIU = 1;
    private static final int TAB_SETTINGS = 2;

    private LinearLayout content;
    private TextView[] tabViews;
    private int tab = TAB_PROFILE;
    private YangmingAvatar yangming;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }

    private TextView tv(String text, float size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(0, 1.3f);
        return v;
    }

    private TextView serif(String text, float size, int color, boolean bold) {
        TextView v = tv(text, size, color);
        v.setTypeface(Typeface.SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
        return v;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.bg(this));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(24), dp(20), dp(32));
        scroll.addView(col);
        setContentView(scroll);

        buildHeader(col);
        buildTabs(col);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(6);
        content.setLayoutParams(cp);
        col.addView(content);
        showTab(TAB_PROFILE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (yangming != null) yangming.start();
        showTab(tab); // 从心法编辑等页回来时，行上的文字可能已变，整签重画
    }

    @Override
    protected void onPause() {
        if (yangming != null) yangming.stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (yangming != null) AvatarState.unregister(yangming);
        super.onDestroy();
    }

    // ---------------- 头部 ----------------

    private void buildHeader(LinearLayout col) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setGravity(Gravity.CENTER_HORIZONTAL);

        ImageView avatar = new ImageView(this);
        yangming = new YangmingAvatar(this, avatar);
        AvatarState.register(yangming);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.RECTANGLE);
        ring.setCornerRadius(dp(21)); // 圆角半径约为边长（96dp）的 22%，与 YangmingAvatar 裁切同口径
        ring.setStroke(Math.max(1, dp(1)), Ui.line(this));
        avatar.setBackground(ring);
        avatar.setPadding(dp(3), dp(3), dp(3), dp(3));
        avatar.setContentDescription(Strings.assistantName());
        head.addView(avatar, new LinearLayout.LayoutParams(dp(96), dp(96)));

        TextView name = serif(Strings.assistantName(), 23, Ui.text(this), true);
        name.setPadding(0, dp(12), 0, 0);
        head.addView(name);
        TextView status = tv("● " + Strings.assistantStatus(), 12.5f, Ui.sub(this));
        status.setPadding(0, dp(5), 0, 0);
        head.addView(status);
        col.addView(head);
    }

    // ---------------- 三签 ----------------

    private void buildTabs(LinearLayout col) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(20);
        rp.bottomMargin = dp(8);
        row.setLayoutParams(rp);
        String[] labels = { Strings.tabProfile(), Strings.tabPeixiu(), Strings.settingsTitle() };
        tabViews = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = tv(labels[i], 13.5f, Ui.text(this));
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            t.setLayoutParams(lp);
            t.setOnClickListener(v -> showTab(idx));
            tabViews[i] = t;
            row.addView(t);
        }
        col.addView(row);
    }

    private void paintTabs() {
        for (int i = 0; i < tabViews.length; i++) {
            boolean on = i == tab;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(999));
            g.setColor(on ? Ui.text(this) : Ui.surface(this));
            g.setStroke(dp(1), on ? Ui.text(this) : Ui.line(this));
            tabViews[i].setBackground(g);
            tabViews[i].setTextColor(on ? Ui.bg(this) : Ui.text(this));
        }
    }

    private void showTab(int which) {
        tab = which;
        paintTabs();
        content.removeAllViews();
        switch (which) {
            case TAB_PEIXIU: buildPeixiuTab(); break;
            case TAB_SETTINGS: buildSettingsTab(); break;
            default: buildProfileTab(); break;
        }
    }

    private void divider() {
        View line = new View(this);
        line.setBackgroundColor(Ui.line(this));
        content.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
    }

    // ---------------- 档案签 ----------------

    private String cellTitle(String key) {
        switch (key) {
            case ProfileCells.KEY_ORIGIN: return Strings.cellTitleOrigin();
            case ProfileCells.KEY_ABOUT_USER: return Strings.cellTitleAboutUser();
            case ProfileCells.KEY_SPEAKING_RULES: return Strings.cellTitleSpeakingRules();
            default: return Strings.cellTitleReminderLine();
        }
    }

    private void buildProfileTab() {
        for (final String key : ProfileCells.KEYS) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding(dp(4), dp(12), dp(4), dp(12));
            TextView title = tv(cellTitle(key), 12, Ui.accent(this));
            cell.addView(title);
            TextView body = tv(ProfileCells.get(this, key), 14.5f, Ui.text(this));
            body.setPadding(0, dp(3), 0, 0);
            cell.addView(body);
            cell.setOnClickListener(v -> editCell(key));
            content.addView(cell);
            divider();
        }

        TextView note = tv(Strings.profileNote(), 12.5f, Ui.sub(this));
        note.setPadding(dp(4), dp(10), dp(4), 0);
        content.addView(note);
        TextView viewOrig = tv(Strings.viewPromptOriginal() + " ›", 12.5f, Ui.sub(this));
        viewOrig.setPadding(dp(4), dp(4), dp(4), 0);
        viewOrig.setOnClickListener(v ->
                startActivity(new Intent(this, PromptPreviewActivity.class)));
        content.addView(viewOrig);

        // 心法一节（与四格同页）：数据沿用 Xinfa，点行直达 XinfaActivity 的编辑页
        TextView xinfaHead = serif(Strings.xinfaTitle(), 15, Ui.text(this), true);
        xinfaHead.setPadding(dp(4), dp(22), dp(4), dp(4));
        content.addView(xinfaHead);
        for (final Xinfa.Item it : Xinfa.STARTERS) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(11), dp(4), dp(11));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            texts.addView(tv(Strings.en() ? it.nameEn : it.nameZh, 14.5f, Ui.text(this)));
            TextView sub = tv(Xinfa.trigger(this, it) + " · " + Xinfa.desc(this, it),
                    12, Ui.sub(this));
            sub.setPadding(0, dp(2), 0, 0);
            texts.addView(sub);
            row.addView(texts);
            row.addView(tv("›", 15, Ui.sub(this)));
            row.setOnClickListener(v -> {
                Intent i = new Intent(this, XinfaActivity.class);
                i.putExtra(XinfaActivity.EXTRA_ITEM, it.id);
                startActivity(i);
            });
            content.addView(row);
            divider();
        }
        for (final com.ti.tasktimer.engine.block.XinfaSpec sp : XinfaBlocks.userSpecs(this)) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(11), dp(4), dp(11));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            texts.addView(tv(sp.name(), 14.5f, Ui.text(this)));
            texts.addView(tv(Strings.xinfaState(sp.mode()), 12, Ui.sub(this)));
            row.addView(texts);
            row.addView(tv("›", 15, Ui.sub(this)));
            row.setOnClickListener(v -> XinfaEditActivity.open(this, sp.id()));
            content.addView(row);
            divider();
        }
        TextView add = tv(Strings.xinfaAddRow(), 12.5f, Ui.accent(this));
        add.setPadding(dp(4), dp(11), dp(4), 0);
        add.setOnClickListener(v -> XinfaEditActivity.create(this));
        content.addView(add);
    }

    private void editCell(final String key) {
        final EditText input = new EditText(this);
        input.setText(ProfileCells.get(this, key));
        input.setMinLines(3);
        input.setGravity(Gravity.TOP);
        input.setTextSize(16);
        input.setTextColor(Ui.text(this));
        input.setHintTextColor(Ui.sub(this));
        new AlertDialog.Builder(this)
                .setTitle(cellTitle(key))
                .setView(input)
                .setPositiveButton(Strings.en() ? "Save" : "保存", (d, w) -> {
                    ProfileCells.set(this, key, input.getText().toString().trim());
                    toast(Strings.xinfaSaved());
                    showTab(TAB_PROFILE);
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    // ---------------- 陪修签 ----------------

    private String peixiuTitle(String key) {
        switch (key) {
            case Peixiu.KEY_EVENING: return Strings.peixiuItemEvening();
            case Peixiu.KEY_MORNING: return Strings.peixiuItemMorning();
            case Peixiu.KEY_SLEEP: return Strings.peixiuItemSleep();
            default: return Strings.peixiuItemAudit();
        }
    }

    private void buildPeixiuTab() {
        TextView head = tv(Strings.peixiuHead(), 12, Ui.sub(this));
        head.setPadding(dp(4), dp(4), dp(4), dp(6));
        content.addView(head);
        for (final String key : Peixiu.KEYS) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(11), dp(4), dp(11));
            TextView title = tv(peixiuTitle(key), 14.5f, Ui.text(this));
            title.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(title);
            final TextView state = tv("", 12, Ui.sub(this));
            state.setPadding(0, 0, dp(8), 0);
            row.addView(state);
            Switch sw = new Switch(this);
            sw.setChecked(!Peixiu.isPaused(this, key));
            state.setText(sw.isChecked() ? Strings.peixiuRunning() : Strings.peixiuPaused());
            sw.setOnCheckedChangeListener((b, on) -> {
                Peixiu.setPaused(this, key, !on);
                state.setText(on ? Strings.peixiuRunning() : Strings.peixiuPaused());
            });
            row.addView(sw);
            content.addView(row);
            divider();
        }
        TextView add = tv(Strings.peixiuAddRow(), 12.5f, Ui.accent(this));
        add.setPadding(dp(4), dp(11), dp(4), 0);
        add.setOnClickListener(v -> toast(Strings.peixiuAddToast()));
        content.addView(add);
    }

    // ---------------- 设置签 ----------------

    private void settingsRow(String label, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(12), dp(4), dp(12));
        TextView t = tv(label, 14.5f, Ui.text(this));
        t.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(t);
        row.addView(tv("›", 15, Ui.sub(this)));
        row.setOnClickListener(onClick);
        content.addView(row);
        divider();
    }

    private void openSettingsPage(String pageName) {
        Intent i = new Intent(this, SettingsActivity.class);
        if (pageName != null) i.putExtra(SettingsActivity.EXTRA_PAGE, pageName);
        startActivity(i);
    }

    private void buildSettingsTab() {
        settingsRow(Strings.grpAspiration(), v -> openSettingsPage(SettingsActivity.PAGE_NAME_ASP));
        settingsRow(Strings.setRowHealth(), v -> openSettingsPage(SettingsActivity.PAGE_NAME_HEALTH));
        settingsRow(Strings.setRowGuard(), v -> openSettingsPage(SettingsActivity.PAGE_NAME_GUARD));
        settingsRow(Strings.whatsNewEntry(), v -> WhatsNew.show(this));
        settingsRow(Strings.setRowHelpAbout(), v ->
                startActivity(new Intent(this, HelpActivity.class)));
        settingsRow(Strings.setRowAll(), v -> openSettingsPage(null));
    }
}
