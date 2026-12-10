package com.ti.tasktimer;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 心法页（v2.5.0 demo）：列表 → 详情编辑 → 演示大窗，全在一页内切换。
 * 演示窗仿现行问询大窗的深色底板样式，只展示样子，不接真触发。
 */
public class XinfaActivity extends Activity {

    /** 助理页档案签的心法行直达某条的编辑页（传 Xinfa.Item.id）。 */
    public static final String EXTRA_ITEM = "xinfa_item";

    private FrameLayout rootFrame;
    private LinearLayout col;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    private static String s(String zh, String en) { return Strings.en() ? en : zh; }
    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }

    private GradientDrawable roundBg(int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != Color.TRANSPARENT) g.setStroke(dp(1), stroke);
        return g;
    }

    private TextView tv(String text, float size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(0, 1.25f);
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
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(Ui.bg(this));
        ScrollView scroll = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(32));
        scroll.addView(col);
        rootFrame.addView(scroll);
        setContentView(rootFrame);
        showList();
        String itemId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_ITEM);
        if (itemId != null) {
            Xinfa.Item it = Xinfa.byId(itemId);
            if (it != null) showDetail(it);
        }
    }

    // ---------------- 列表 ----------------

    private void showList() {
        col.removeAllViews();
        TextView back = tv("‹ " + s("返回", "Back"), 15, Ui.sub(this));
        back.setPadding(0, 0, 0, dp(8));
        back.setOnClickListener(v -> finish());
        col.addView(back);

        col.addView(serif(Strings.xinfaTitle(), 26, Ui.text(this), true));
        TextView note = tv(Strings.xinfaDemoNote(), 13, Ui.sub(this));
        note.setPadding(0, dp(6), 0, dp(18));
        col.addView(note);

        for (final Xinfa.Item it : Xinfa.STARTERS) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(16), dp(14), dp(16), dp(12));
            card.setBackground(roundBg(Ui.surface(this), Ui.line(this), 12));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.bottomMargin = dp(12);
            card.setLayoutParams(cp);

            card.addView(serif(Strings.en() ? it.nameEn : it.nameZh, 19, Ui.text(this), true));
            TextView desc = tv(Xinfa.desc(this, it), 14, Ui.sub(this));
            desc.setPadding(0, dp(4), 0, 0);
            card.addView(desc);
            TextView trig = tv(s("触发：", "Trigger: ") + Xinfa.trigger(this, it), 13, Ui.sub(this));
            trig.setPadding(0, dp(4), 0, dp(10));
            card.addView(trig);

            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            Button demo = new Button(this);
            demo.setText(Strings.xinfaDemo());
            demo.setOnClickListener(v -> showDemo(it));
            btnRow.addView(demo);
            Button edit = new Button(this);
            edit.setText(Strings.xinfaEdit());
            edit.setOnClickListener(v -> showDetail(it));
            btnRow.addView(edit);
            card.addView(btnRow);

            card.setOnClickListener(v -> showDetail(it));
            col.addView(card);
        }
    }

    // ---------------- 详情（可编辑） ----------------

    private void showDetail(final Xinfa.Item it) {
        col.removeAllViews();
        TextView back = tv("‹ " + Strings.xinfaTitle(), 15, Ui.sub(this));
        back.setPadding(0, 0, 0, dp(8));
        back.setOnClickListener(v -> showList());
        col.addView(back);

        col.addView(serif(Strings.en() ? it.nameEn : it.nameZh, 24, Ui.text(this), true));

        TextView bodyLabel = tv(Strings.xinfaBodyLabel(), 13, Ui.accent(this));
        bodyLabel.setPadding(0, dp(18), 0, dp(6));
        col.addView(bodyLabel);
        final EditText bodyIn = new EditText(this);
        bodyIn.setText(Xinfa.body(this, it));
        bodyIn.setMinLines(5);
        bodyIn.setGravity(Gravity.TOP);
        bodyIn.setTextSize(16);
        bodyIn.setTextColor(Ui.text(this));
        bodyIn.setHintTextColor(Ui.sub(this));
        col.addView(bodyIn);

        TextView trigLabel = tv(Strings.xinfaTriggerLabel(), 13, Ui.accent(this));
        trigLabel.setPadding(0, dp(16), 0, dp(6));
        col.addView(trigLabel);
        final EditText trigIn = new EditText(this);
        trigIn.setText(Xinfa.trigger(this, it));
        trigIn.setTextSize(16);
        trigIn.setTextColor(Ui.text(this));
        trigIn.setHintTextColor(Ui.sub(this));
        col.addView(trigIn);

        // 「分神提醒」已接真触发（后台分神巡查）：多一行启用开关，关了巡查不弹
        final boolean oneVideo = WechatVideoWatch.XINFA_ID.equals(it.id);
        final boolean bedtime = BedtimeLock.XINFA_ID.equals(it.id);
        // 「到点睡觉」锁定时段里：开关与编辑都禁用（用户事先给自己立的约束）
        final boolean frozen = bedtime && BedtimeLock.lockedNow(this);
        if ("distract".equals(it.id) || oneVideo || bedtime) {
            LinearLayout onRow = new LinearLayout(this);
            onRow.setOrientation(LinearLayout.HORIZONTAL);
            onRow.setGravity(Gravity.CENTER_VERTICAL);
            onRow.setPadding(0, dp(16), 0, 0);
            TextView onLabel = tv(Strings.xinfaOnLabel(), 16, Ui.text(this));
            onLabel.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            onRow.addView(onLabel);
            final Switch onSw = new Switch(this);
            onSw.setChecked(Xinfa.isOn(this, it));
            onSw.setOnCheckedChangeListener((v, checked) -> {
                if (frozen && !checked) {
                    // 锁定中关闭＝逃生口：先恢复开着，写理由并等 30 秒才能确认
                    v.setChecked(true);
                    showEscape(it);
                    return;
                }
                Xinfa.setOn(XinfaActivity.this, it, checked);
            });
            onRow.addView(onSw);
            col.addView(onRow);
            TextView onNote = tv(frozen ? Strings.bedtimeFrozenNote()
                    : bedtime ? Strings.bedtimeOnNote()
                    : oneVideo ? Strings.oneVideoOnNote() : Strings.xinfaOnNote(), 12, Ui.sub(this));
            onNote.setPadding(0, dp(4), 0, 0);
            col.addView(onNote);
            if (bedtime) {
                final TextView bedNow = tv(Strings.oneVideoRulesLabel()
                        + BedtimeRules.parse(trigIn.getText().toString()).summary(), 12, Ui.text(this));
                bedNow.setPadding(0, dp(8), 0, 0);
                col.addView(bedNow);
                trigIn.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void afterTextChanged(android.text.Editable s) {
                        bedNow.setText(Strings.oneVideoRulesLabel() + BedtimeRules.parse(s.toString()).summary());
                    }
                });
                TextView bedDiag = tv(BedtimeLock.diagText(this), 11, Ui.sub(this));
                bedDiag.setPadding(0, dp(8), 0, 0);
                bedDiag.setTextIsSelectable(true);
                col.addView(bedDiag);
            }
            if (oneVideo) {
                // 改「触发时机」文字＝改检测逻辑：边打字边显示现在生效的规则
                final TextView rulesNow = tv(Strings.oneVideoRulesLabel()
                        + OneVideoRules.parse(trigIn.getText().toString()).summary(), 12, Ui.text(this));
                rulesNow.setPadding(0, dp(8), 0, 0);
                col.addView(rulesNow);
                trigIn.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void afterTextChanged(android.text.Editable s) {
                        rulesNow.setText(Strings.oneVideoRulesLabel() + OneVideoRules.parse(s.toString()).summary());
                    }
                });
                TextView diag = tv(WechatVideoWatch.diagText(this), 11, Ui.sub(this));
                diag.setPadding(0, dp(8), 0, 0);
                diag.setTextIsSelectable(true);
                col.addView(diag);
            }
        }

        LinearLayout lockRow = new LinearLayout(this);
        lockRow.setOrientation(LinearLayout.HORIZONTAL);
        lockRow.setGravity(Gravity.CENTER_VERTICAL);
        lockRow.setPadding(0, dp(16), 0, 0);
        TextView lockLabel = tv(Strings.xinfaLockLabel(), 16, Ui.text(this));
        lockLabel.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lockRow.addView(lockLabel);
        final Switch lockSw = new Switch(this);
        lockSw.setChecked(Xinfa.lockApps(this, it));
        lockSw.setEnabled(!frozen);
        lockRow.addView(lockSw);
        col.addView(lockRow);
        TextView lockNote = tv(Strings.xinfaLockNote(), 12, Ui.sub(this));
        lockNote.setPadding(0, dp(4), 0, dp(20));
        col.addView(lockNote);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        Button save = new Button(this);
        save.setText(Strings.xinfaSave());
        if (frozen) {
            bodyIn.setEnabled(false);
            trigIn.setEnabled(false);
            save.setEnabled(false);
        }
        save.setOnClickListener(v -> {
            Xinfa.save(XinfaActivity.this, it,
                    bodyIn.getText().toString(), trigIn.getText().toString(),
                    lockSw.isChecked());
            toast(Strings.xinfaSaved());
            showList();
        });
        btnRow.addView(save);
        Button demo = new Button(this);
        demo.setText(Strings.xinfaDemo());
        demo.setEnabled(!frozen);
        demo.setOnClickListener(v -> {
            Xinfa.save(XinfaActivity.this, it,
                    bodyIn.getText().toString(), trigIn.getText().toString(),
                    lockSw.isChecked());
            showDemo(it);
        });
        btnRow.addView(demo);
        col.addView(btnRow);
    }

    // ---------------- 演示大窗 ----------------

    /** 仿问询大窗：深色底板罩住全屏，中间一张大卡显示心法到点时的样子。 */
    /** 「到点睡觉」锁定中的逃生口：写一句理由，等 30 秒，确认后关掉并记账本。 */
    private void showEscape(final Xinfa.Item it) {
        final EditText reason = new EditText(this);
        reason.setHint(Strings.bedtimeEscapeHint());
        reason.setMinLines(2);
        final android.app.AlertDialog d = new android.app.AlertDialog.Builder(this)
                .setTitle(Strings.bedtimeEscapeTitle())
                .setMessage(Strings.bedtimeEscapeMsg())
                .setView(reason)
                .setNegativeButton(Strings.bedtimeEscapeCancel(), null)
                .setPositiveButton(Strings.bedtimeEscapeWait(30), null)
                .create();
        d.setOnShowListener(x -> {
            final Button ok = d.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
            ok.setEnabled(false);
            final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            final int[] left = {30};
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!d.isShowing()) return;
                    left[0]--;
                    if (left[0] > 0) {
                        ok.setText(Strings.bedtimeEscapeWait(left[0]));
                        h.postDelayed(this, 1000);
                    } else {
                        ok.setText(Strings.bedtimeEscapeOk());
                        ok.setEnabled(true);
                    }
                }
            }, 1000);
            ok.setOnClickListener(v -> {
                String r = reason.getText().toString().trim();
                if (r.isEmpty()) {
                    toast(Strings.bedtimeEscapeNeedReason());
                    return;
                }
                BedtimeLock.escape(XinfaActivity.this, r);
                d.dismiss();
                showDetail(it);
            });
        });
        d.show();
    }

    private void showDemo(final Xinfa.Item it) {
        final FrameLayout veil = new FrameLayout(this);
        veil.setBackgroundColor(Color.argb(235, 24, 35, 31));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(24), dp(28), dp(24), dp(22));
        card.setBackground(roundBg(Color.rgb(31, 47, 42), Color.rgb(70, 92, 84), 14));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.gravity = Gravity.CENTER;
        cp.leftMargin = dp(14);
        cp.rightMargin = dp(14);
        card.setLayoutParams(cp);

        TextView tag = tv(Strings.xinfaDemoTag(), 12, Color.rgb(217, 75, 58));
        card.addView(tag);
        TextView name = serif(Strings.en() ? it.nameEn : it.nameZh, 22,
                Color.rgb(247, 243, 236), true);
        name.setPadding(0, dp(8), 0, 0);
        card.addView(name);
        TextView trig = tv(Xinfa.trigger(this, it), 13, Color.rgb(178, 190, 183));
        trig.setPadding(0, dp(4), 0, dp(14));
        card.addView(trig);
        TextView body = serif(Xinfa.body(this, it), 19, Color.rgb(247, 243, 236), false);
        body.setLineSpacing(0, 1.45f);
        card.addView(body);
        if (Xinfa.lockApps(this, it)) {
            TextView lock = tv(Strings.xinfaDemoLockLine(), 13, Color.rgb(178, 190, 183));
            lock.setPadding(0, dp(14), 0, 0);
            card.addView(lock);
        }
        Button close = new Button(this);
        close.setText(Strings.xinfaDemoClose());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(20);
        close.setLayoutParams(bp);
        close.setOnClickListener(v -> rootFrame.removeView(veil));
        card.addView(close);

        veil.addView(card);
        rootFrame.addView(veil);
    }
}
