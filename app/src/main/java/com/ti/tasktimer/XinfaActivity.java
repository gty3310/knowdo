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
    /** 详情页还没保存的正文：动开关、数字时页面会重画，靠它不丢字（复查第 8 条）。 */
    private String draftBody;
    private String draftId;
    /** 三条旧心法的文字草稿（11.9）：槽位 → 新文字；值为 null＝恢复默认。跟正文一起保存。 */
    private final java.util.Map<String, String> textDraft = new java.util.HashMap<>();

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
        draftBody = null;
        draftId = null;
        textDraft.clear();
        col.removeAllViews();
        TextView back = tv("‹ " + s("返回", "Back"), 15, Ui.sub(this));
        back.setPadding(0, 0, 0, dp(8));
        back.setOnClickListener(v -> finish());
        col.addView(back);

        col.addView(serif(Strings.xinfaTitle(), 26, Ui.text(this), true));
        TextView note = tv(Strings.xinfaDemoNote(), 13, Ui.sub(this));
        note.setPadding(0, dp(6), 0, dp(12));
        col.addView(note);
        addStrictRow();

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
            if (XinfaBlocks.isBlockXinfa(it.id)) addBlockControls(card, it, false);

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
        bodyIn.setText(it.id.equals(draftId) && draftBody != null ? draftBody : Xinfa.body(this, it));
        bodyIn.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence q, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence q, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable q) {
                draftId = it.id;
                draftBody = q.toString();
            }
        });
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
        final boolean blocks = XinfaBlocks.isBlockXinfa(it.id);
        if (blocks) {
            // 积木心法：触发由积木定，改旋钮就行；以前写的触发文字原样显示、不参与执行（11.4）
            trigLabel.setText(Strings.xinfaBlocksLabel());
            addBlockControls(col, it, true);
        } else {
            col.addView(trigIn);
        }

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
                // 锁没锁以点下去这一刻为准：页面可能在到点前就开着（页面置灰仍用打开时的值）
                if (bedtime && !checked && BedtimeLock.lockedNow(XinfaActivity.this)) {
                    // 锁定中关闭＝逃生口：先恢复开着，过 XinfaGate 那道门（跟 AI 说理由）才能关
                    v.setChecked(true);
                    showEscape(it);
                    return;
                }
                if (bedtime && checked && bedNumbersChangedWhileOff(it)) {
                    // 关着时改了数字再打开＝绕过改数字那道门（复查）：先恢复关着，过了门才打开
                    v.setChecked(false);
                    BedtimeRules was = BedtimeRules.parse(getSharedPreferences("xinfa_prefs", MODE_PRIVATE)
                            .getString(BED_SNAPSHOT, ""));
                    BedtimeRules now = BedtimeRules.parse(Xinfa.trigger(XinfaActivity.this, it));
                    XinfaGate.ask(XinfaActivity.this, it.id, Strings.xinfaBedReopenGateTitle(),
                            Strings.xinfaBedNumbersGateAction(was.summary(), now.summary()),
                            Strings.xinfaBedNumbersGateHint(), Strings.xinfaBedNumbersGateCancel(),
                            (r, how) -> {
                                clearBedSnapshot();
                                Xinfa.setOn(XinfaActivity.this, it, true);
                                showDetail(it);
                            });
                    return;
                }
                if (bedtime && !checked) {
                    // 记下关掉那一刻的规则文字，再打开时比一比数字有没有变（逃生口也走这里）
                    BedtimeLock.switchOff(XinfaActivity.this);
                } else {
                    if (bedtime && checked) clearBedSnapshot();
                    Xinfa.setOn(XinfaActivity.this, it, checked);
                }
                if (checked && bedtime && !AppClass.autoDone(XinfaActivity.this)) {
                    // 第一次打开会盖住软件的心法：先自动分好类，用户随后可在分类页改
                    toast(Strings.appClassAutoRunning());
                    AppClass.autoClassify(XinfaActivity.this, (n, ai) ->
                            toast(ai ? Strings.appClassAutoDone(n) : Strings.appClassAutoNoAi(n)));
                }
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
                Button apps = new Button(this);
                apps.setText(Strings.appClassOpen());
                apps.setOnClickListener(v -> showApps(it));
                col.addView(apps);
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
            addLegacyControls(col, it, trigIn, frozen);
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
        if (com.ti.tasktimer.engine.block.BuiltinSpecs.NIGHT.equals(it.id)) {
            // 晚间收束不锁软件：到点锁软件归「到点睡觉」，不能有两套锁（11.2）；原来存的值保留不动
            lockRow.setVisibility(View.GONE);
            lockNote.setText(Strings.xinfaNightLockNote());
        }

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        Button save = new Button(this);
        save.setText(Strings.xinfaSave());
        if (frozen) {
            bodyIn.setEnabled(false);
            trigIn.setEnabled(false);
            save.setEnabled(false);
        }
        save.setOnClickListener(v -> saveDetail(it, bodyIn.getText().toString(),
                trigIn.getText().toString(), lockSw.isChecked()));
        btnRow.addView(save);
        Button demo = new Button(this);
        demo.setText(Strings.xinfaTry());
        demo.setEnabled(!frozen);
        // 「试一下」用眼前的草稿真弹一次，不用先保存（11.10）
        demo.setOnClickListener(v -> tryNow(it, bodyIn.getText().toString(), trigIn.getText().toString()));
        btnRow.addView(demo);
        col.addView(btnRow);
    }

    // ---------------- 三条旧心法：旋钮、文字、试一下、过门（XINFA-BLOCKS 11.9–11.10） ----------------

    /** 到点睡觉关掉那一刻的「触发时机」文字（关着时改数字再打开要过门）。 */
    private static final String BED_SNAPSHOT = BedtimeLock.SNAPSHOT_KEY;

    private boolean bedNumbersChangedWhileOff(Xinfa.Item it) {
        String snap = getSharedPreferences("xinfa_prefs", MODE_PRIVATE).getString(BED_SNAPSHOT, null);
        if (snap == null) return false; // 从来没开过，或开着时关的不是用户（第一次打开不过门）
        BedtimeRules a = BedtimeRules.parse(snap);
        BedtimeRules b = BedtimeRules.parse(Xinfa.trigger(this, it));
        return a.askMin != b.askMin || a.maxDelayMin != b.maxDelayMin || a.unlockMin != b.unlockMin;
    }

    private void clearBedSnapshot() {
        getSharedPreferences("xinfa_prefs", MODE_PRIVATE).edit().remove(BED_SNAPSHOT).apply();
    }

    private static boolean isLegacy(String id) {
        return BedtimeLock.XINFA_ID.equals(id) || WechatVideoWatch.XINFA_ID.equals(id) || "distract".equals(id);
    }

    /** 旋钮（改的是「触发时机」那段草稿里的数字）＋开放的文字。锁定时段里都不能动。 */
    private void addLegacyControls(final LinearLayout parent, final Xinfa.Item it, final EditText trigIn,
                                   final boolean frozen) {
        final LinearLayout knobBox = new LinearLayout(this);
        knobBox.setOrientation(LinearLayout.VERTICAL);
        knobBox.setPadding(0, dp(12), 0, 0);
        parent.addView(knobBox);
        renderKnobs(knobBox, it, trigIn, frozen);
        if (!"distract".equals(it.id)) {
            trigIn.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence q, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence q, int a, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable q) {
                    renderKnobs(knobBox, it, trigIn, frozen);
                }
            });
        }

        TextView tl = tv(Strings.xinfaTextsLabel(), 13, Ui.accent(this));
        tl.setPadding(0, dp(16), 0, dp(4));
        parent.addView(tl);
        for (final XinfaTexts.Slot slot : XinfaTexts.of(it.id)) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));
            TextView l = tv(slot.label(), 12, Ui.sub(this));
            row.addView(l);
            String now = textDraft.containsKey(slot.id)
                    ? (textDraft.get(slot.id) == null ? slot.def() : textDraft.get(slot.id))
                    : XinfaTexts.get(this, slot.id);
            final TextView val = tv(now, 15, Ui.text(this));
            row.addView(val);
            if (!frozen) {
                row.setOnClickListener(v -> editText(slot, val));
            }
            parent.addView(row);
        }
    }

    private void editText(final XinfaTexts.Slot slot, final TextView val) {
        final EditText in = new EditText(this);
        in.setText(val.getText());
        if (slot.multiline) {
            in.setMinLines(4);
            in.setGravity(Gravity.TOP);
        } else {
            in.setSingleLine(false);
        }
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(slot.label())
                .setMessage(Strings.xinfaTextMax(slot.maxLen))
                .setView(in)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(Strings.xinfaTextDefault(), (d, w) -> {
                    textDraft.put(slot.id, null);
                    val.setText(slot.def());
                })
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String t = in.getText().toString();
            if (t.length() > slot.maxLen) {
                // 超了不让存：一次只看一个的卡不能滚动，字太长按钮会被挤出屏幕（11.9）
                toast(Strings.xinfaTextTooLong(slot.maxLen, t.length()));
                return;
            }
            textDraft.put(slot.id, t.trim().isEmpty() ? null : t);
            val.setText(t.trim().isEmpty() ? slot.def() : t);
            dlg.dismiss();
        }));
        dlg.show();
    }

    private void renderKnobs(final LinearLayout box, final Xinfa.Item it, final EditText trigIn, final boolean frozen) {
        box.removeAllViews();
        if ("distract".equals(it.id)) {
            // 分神提醒的数字不开放，只显示：要和新版并排对比，中途改了对比就作废（11.9）
            TextView t = tv(Strings.xinfaDistractNumbers(), 12, Ui.sub(this));
            box.addView(t);
            return;
        }
        final String text = trigIn.getText().toString();
        final boolean bed = BedtimeLock.XINFA_ID.equals(it.id);
        final String zh = bed ? TriggerKnobs.BEDTIME_ZH : TriggerKnobs.ONE_VIDEO_ZH;
        TextView l = tv(Strings.xinfaKnobsLabel(), 13, Ui.accent(this));
        l.setPadding(0, 0, 0, dp(4));
        box.addView(l);
        for (final String knob : bed ? TriggerKnobs.BEDTIME : TriggerKnobs.ONE_VIDEO) {
            final int cur = TriggerKnobs.get(text, knob);
            final int[] rg = TriggerKnobs.range(knob);
            final boolean time = TriggerKnobs.ASK.equals(knob) || TriggerKnobs.UNLOCK.equals(knob);
            final Knob apply = v -> {
                int nv = v instanceof Number ? ((Number) v).intValue()
                        : com.ti.tasktimer.engine.block.Schedule.minuteOfDay(String.valueOf(v));
                if (nv < rg[0] || nv > rg[1]) {
                    // 说清能选几点到几点，别叫人去改那段话（那样也会读错，11.9）
                    toast(time ? Strings.xinfaKnobRange(BedtimeRules.hhmm(rg[0]), BedtimeRules.hhmm(rg[1]))
                            : Strings.xinfaKnobRange(String.valueOf(rg[0]), String.valueOf(rg[1])));
                    renderKnobs(box, it, trigIn, frozen);
                    return;
                }
                String out = TriggerKnobs.set(trigIn.getText().toString(), zh, knob, nv);
                if (out == null) {
                    toast(Strings.xinfaKnobFailed());
                    renderKnobs(box, it, trigIn, frozen); // 开关拨回原位
                } else {
                    trigIn.setText(out);
                }
            };
            if (TriggerKnobs.isSwitch(knob)) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView n = tv(Strings.xinfaKnobName(knob), 14, Ui.text(this));
                n.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(n);
                Switch sw = new Switch(this);
                sw.setChecked(cur == 1);
                sw.setEnabled(!frozen);
                sw.setOnCheckedChangeListener((v, on) -> apply.set(on ? 1 : 0));
                row.addView(sw);
                box.addView(row);
            } else if (time) {
                if (frozen) {
                    box.addView(tv(Strings.xinfaKnobName(knob) + "  " + BedtimeRules.hhmm(cur), 14, Ui.text(this)));
                } else {
                    addTimeKnob(box, Strings.xinfaKnobName(knob), BedtimeRules.hhmm(cur), apply);
                }
            } else if (frozen) {
                box.addView(tv(Strings.xinfaKnobName(knob) + "  " + cur, 14, Ui.text(this)));
            } else {
                addStepper(box, Strings.xinfaKnobName(knob), cur, rg[0], rg[1], knobStep(knob), apply);
            }
        }
    }

    private static int knobStep(String knob) {
        switch (knob) {
            case TriggerKnobs.DELAY: return 15;
            case TriggerKnobs.REASK: return 30;
            case TriggerKnobs.BREATH: return 5;
            default: return 1;
        }
    }

    /** 保存：正文、触发文字、锁开关、文字草稿一起存。到点睡觉开着时三个数有任何一个变了，先过 XinfaGate（11.9）。 */
    private void saveDetail(final Xinfa.Item it, final String body, final String trigger, final boolean lock) {
        if (lockedForEdit(it)) return;
        if (BedtimeLock.XINFA_ID.equals(it.id) && Xinfa.isOn(this, it)) {
            BedtimeRules a = BedtimeRules.parse(Xinfa.trigger(this, it));
            BedtimeRules b = BedtimeRules.parse(trigger);
            if (a.askMin != b.askMin || a.maxDelayMin != b.maxDelayMin || a.unlockMin != b.unlockMin) {
                XinfaGate.ask(this, it.id, Strings.xinfaBedNumbersGateTitle(),
                        Strings.xinfaBedNumbersGateAction(a.summary(), b.summary()),
                        Strings.xinfaBedNumbersGateHint(), Strings.xinfaBedNumbersGateCancel(),
                        (r, how) -> {
                            // 写理由的工夫可能跨过到点：存之前再查一次
                            if (!lockedForEdit(it)) doSave(it, body, trigger, lock);
                        });
                return;
            }
        }
        doSave(it, body, trigger, lock);
    }

    /** 到点睡觉正锁着：一律不存，提示一句并重画详情页（编辑框随之置灰）。 */
    private boolean lockedForEdit(Xinfa.Item it) {
        if (!BedtimeLock.XINFA_ID.equals(it.id) || !BedtimeLock.lockedNow(this)) return false;
        toast(Strings.bedtimeFrozenNote());
        showDetail(it);
        return true;
    }

    private void doSave(Xinfa.Item it, String body, String trigger, boolean lock) {
        Xinfa.save(this, it, body, trigger, lock);
        if (isLegacy(it.id)) {
            for (java.util.Map.Entry<String, String> e : textDraft.entrySet()) {
                XinfaTexts.Slot slot = XinfaTexts.slot(e.getKey());
                if (slot == null || !slot.xinfaId.equals(it.id)) continue;
                if (e.getValue() == null) XinfaTexts.reset(this, e.getKey());
                else XinfaTexts.set(this, e.getKey(), e.getValue());
            }
        }
        toast(Strings.xinfaSaved());
        showList();
    }

    /** 「试一下」：用眼前的草稿真弹一次（11.10）。 */
    private void tryNow(Xinfa.Item it, String body, String trigger) {
        org.json.JSONObject card;
        if (isLegacy(it.id)) {
            card = XinfaTry.legacyCard(this, it, body, trigger, textDraft);
        } else if (XinfaBlocks.isBlockXinfa(it.id)) {
            com.ti.tasktimer.engine.block.XinfaSpec sp = XinfaBlocks.spec(this, it.id);
            card = null;
            if (sp != null) {
                try {
                    card = XinfaBlocks.tryCardFor(com.ti.tasktimer.engine.block.XinfaSpec.parse(sp.with("body", body)));
                } catch (com.ti.tasktimer.engine.block.SpecException e) {
                    card = null;
                }
            }
        } else {
            showDemo(it);
            return;
        }
        if (!XinfaTry.show(this, it.id, card)) toast(Strings.xinfaTryNoCard());
    }

    // ---------------- 积木心法：开关、数字、下一次（XINFA-BLOCKS 第 2 步） ----------------

    /**
     * 课前自勉、晚间收束：开关＋能直接改的数字（列表卡片上就能改，设计 7 节第 3 条）＋下一次什么时候弹。
     * detail＝详情页：再加上以前写的触发说明（原样显示）和整条的大白话回读。
     */
    private void addBlockControls(final LinearLayout parent, final Xinfa.Item it, final boolean detail) {
        final com.ti.tasktimer.engine.block.XinfaSpec sp = XinfaBlocks.spec(this, it.id);
        if (sp == null) return;
        if (detail && !sp.triggerNote().isEmpty()) {
            TextView note = tv(Strings.xinfaTriggerNoteLabel() + "\n" + sp.triggerNote(), 12, Ui.sub(this));
            note.setPadding(0, 0, 0, dp(8));
            parent.addView(note);
        }
        if (detail) {
            TextView rb = tv(new com.ti.tasktimer.engine.block.SpecReadback(
                    com.ti.tasktimer.engine.block.BlockRegistry.standard(), Strings.en()).text(sp), 13, Ui.text(this));
            rb.setPadding(0, 0, 0, dp(8));
            parent.addView(rb);
        }

        LinearLayout onRow = new LinearLayout(this);
        onRow.setOrientation(LinearLayout.HORIZONTAL);
        onRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView onLabel = tv(Strings.xinfaOnLabel(), 15, Ui.text(this));
        onLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        onRow.addView(onLabel);
        final Switch sw = new Switch(this);
        sw.setChecked(Xinfa.isOn(this, it));
        sw.setOnCheckedChangeListener((v, on) -> {
            getSharedPreferences("xinfa_blocks", MODE_PRIVATE).edit().putBoolean("auto_hint_" + it.id, true).apply();
            Xinfa.setOn(XinfaActivity.this, it, on);
            if (detail) showDetail(it); else showList();
        });
        onRow.addView(sw);
        parent.addView(onRow);

        // 「现在能自动触发了」只提示一次（11.4）：用户动过一次开关就不再提
        if (!Xinfa.isOn(this, it) && !getSharedPreferences("xinfa_blocks", MODE_PRIVATE)
                .getBoolean("auto_hint_" + it.id, false)) {
            TextView hint = tv(Strings.xinfaNowAuto(), 12, Ui.accent(this));
            hint.setPadding(0, dp(2), 0, dp(4));
            parent.addView(hint);
        }

        if (com.ti.tasktimer.engine.block.BuiltinSpecs.PRECLASS.equals(it.id)) {
            final String tid = sp.triggers().get(0).id();
            Object title = sp.triggers().get(0).param("title");
            addTextKnob(parent, Strings.xinfaClassTitleLabel(), title == null ? "" : String.valueOf(title),
                    v -> saveKnob(it, sp, tid, "title", v, detail));
            Object before = sp.triggers().get(0).param("before");
            addStepper(parent, Strings.xinfaMinutesBefore(), before == null ? 10 : ((Number) before).intValue(),
                    0, 240, 5, v -> saveKnob(it, sp, tid, "before", v, detail));
        } else if (com.ti.tasktimer.engine.block.BuiltinSpecs.NIGHT.equals(it.id)) {
            final String tid = sp.triggers().get(0).id();
            Object at = sp.triggers().get(0).param("at");
            addTimeKnob(parent, Strings.xinfaAtTime(), at == null ? "22:00" : String.valueOf(at),
                    v -> saveKnob(it, sp, tid, "at", v, detail));
            Object rounds = sp.steps().isEmpty() ? null : sp.steps().get(0).param("rounds");
            final String sid = sp.steps().isEmpty() ? "s1" : sp.steps().get(0).id();
            addStepper(parent, Strings.xinfaChatRounds(), rounds == null ? 3 : ((Number) rounds).intValue(),
                    1, 5, 1, v -> saveKnob(it, sp, sid, "rounds", v, detail));
        }

        if (Xinfa.isOn(this, it)) {
            String next = XinfaBlocks.nextText(this, it.id);
            if (next != null) {
                TextView n = tv(next, 12, Ui.sub(this));
                n.setPadding(0, dp(4), 0, 0);
                parent.addView(n);
            }
        }
        String last = XinfaBlocks.lastEnd.get(it.id);
        String plain = last == null ? null : Strings.xinfaLastEnd(last.substring(0, last.indexOf('|')),
                last.substring(last.indexOf('|') + 1));
        if (plain != null) {
            TextView l = tv(Strings.xinfaLastRun(plain), 12, Ui.sub(this));
            parent.addView(l);
        }
    }

    private interface Knob { void set(Object v); }

    private void saveKnob(Xinfa.Item it, com.ti.tasktimer.engine.block.XinfaSpec sp, String stepId,
                          String name, Object v, boolean detail) {
        try {
            String err = XinfaBlocks.saveSpec(this, it.id, sp.withParam(stepId, name, v), "user_knob");
            if (err != null) toast(err);
        } catch (com.ti.tasktimer.engine.block.SpecException e) {
            toast(String.valueOf(e.getMessage()));
        }
        if (detail) showDetail(it); else showList();
    }

    private void addStepper(LinearLayout parent, String label, final int value, final int min, final int max,
                            final int step, final Knob k) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = tv(label, 14, Ui.text(this));
        l.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(l);
        Button minus = new Button(this);
        minus.setText("−");
        minus.setEnabled(value - step >= min);
        minus.setOnClickListener(v -> k.set(Math.max(min, value - step)));
        row.addView(minus);
        TextView val = tv(String.valueOf(value), 16, Ui.text(this));
        val.setPadding(dp(8), 0, dp(8), 0);
        row.addView(val);
        Button plus = new Button(this);
        plus.setText("+");
        plus.setEnabled(value + step <= max);
        plus.setOnClickListener(v -> k.set(Math.min(max, value + step)));
        row.addView(plus);
        parent.addView(row);
    }

    private void addTimeKnob(LinearLayout parent, String label, final String value, final Knob k) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = tv(label, 14, Ui.text(this));
        l.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(l);
        Button b = new Button(this);
        b.setText(value);
        b.setOnClickListener(v -> {
            int m = com.ti.tasktimer.engine.block.Schedule.minuteOfDay(value);
            if (m < 0) m = 22 * 60;
            new android.app.TimePickerDialog(XinfaActivity.this, (tp, h, mm) ->
                    k.set(String.format(java.util.Locale.US, "%02d:%02d", h, mm)), m / 60, m % 60, true).show();
        });
        row.addView(b);
        parent.addView(row);
    }

    private void addTextKnob(LinearLayout parent, String label, final String value, final Knob k) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = tv(label, 14, Ui.text(this));
        l.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(l);
        Button b = new Button(this);
        b.setText(value.isEmpty() ? "…" : value);
        b.setAllCaps(false);
        b.setOnClickListener(v -> {
            final EditText in = new EditText(XinfaActivity.this);
            in.setText(value);
            new android.app.AlertDialog.Builder(XinfaActivity.this)
                    .setTitle(label)
                    .setView(in)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok, (d, w) -> {
                        String t = in.getText().toString().trim();
                        if (!t.isEmpty()) k.set(t);
                    })
                    .show();
        });
        row.addView(b);
        parent.addView(row);
    }

    // ---------------- 演示大窗 ----------------

    /** 仿问询大窗：深色底板罩住全屏，中间一张大卡显示心法到点时的样子。 */
    /** 「到点睡觉」锁定中的逃生口：过 XinfaGate（跟 AI 说理由；严格/宽松/断网三种走法），过了才关并记账本。 */
    private void showEscape(final Xinfa.Item it) {
        XinfaGate.ask(this, it.id, Strings.bedtimeEscapeTitle(), Strings.gateActionEscape(), (r, how) -> {
            BedtimeLock.escape(XinfaActivity.this, r, how);
            showDetail(it);
        });
    }

    // ---------------- 严格度 ----------------

    private void addStrictRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = tv(Strings.strictLabel(), 16, Ui.text(this));
        label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label);
        final Switch sw = new Switch(this);
        sw.setChecked(XinfaPrefs.isStrict(this));
        final TextView sub = tv(XinfaPrefs.isStrict(this) ? Strings.strictNoteOn() : Strings.strictNoteOff(), 12, Ui.sub(this));
        sw.setOnCheckedChangeListener((v, checked) -> {
            if (!checked && BedtimeLock.lockedNow(XinfaActivity.this)) {
                // 严格改宽松只能在锁定时段外
                v.setChecked(true);
                toast(Strings.strictLockedToast());
                return;
            }
            XinfaPrefs.setStrictness(XinfaActivity.this, checked ? XinfaPrefs.STRICT : XinfaPrefs.LENIENT);
            sub.setText(checked ? Strings.strictNoteOn() : Strings.strictNoteOff());
        });
        row.addView(sw);
        col.addView(row);
        sub.setPadding(0, dp(2), 0, dp(18));
        col.addView(sub);
    }

    // ---------------- 软件分类 ----------------

    /** 软件分类页：每个软件一行，点一下在「放行」「普通」间切换；微信固定为「微信」。 */
    private void showApps(final Xinfa.Item it) {
        col.removeAllViews();
        TextView back = tv("‹ " + (Strings.en() ? it.nameEn : it.nameZh), 15, Ui.sub(this));
        back.setPadding(0, 0, 0, dp(8));
        back.setOnClickListener(v -> showDetail(it));
        col.addView(back);
        col.addView(serif(Strings.appClassTitle(), 24, Ui.text(this), true));
        TextView note = tv(Strings.appClassNote(), 13, Ui.sub(this));
        note.setPadding(0, dp(6), 0, dp(12));
        col.addView(note);
        final boolean locked = BedtimeLock.lockedNow(this);
        if (locked) {
            TextView ln = tv(Strings.appClassLockedNote(), 12, Ui.accent(this));
            ln.setPadding(0, 0, 0, dp(10));
            col.addView(ln);
        }
        Button auto = new Button(this);
        auto.setText(Strings.appClassAutoBtn());
        auto.setOnClickListener(v -> {
            auto.setEnabled(false);
            toast(Strings.appClassAutoRunning());
            AppClass.autoClassify(XinfaActivity.this, (n, ai) -> {
                toast(ai ? Strings.appClassAutoDone(n) : Strings.appClassAutoNoAi(n));
                showApps(it);
            });
        });
        col.addView(auto);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.addView(tv("…", 14, Ui.sub(this)));
        col.addView(list);
        new Thread(() -> {
            final java.util.List<AppClass.App> apps = AppClass.launchable(XinfaActivity.this);
            runOnUiThread(() -> {
                if (list.getParent() == null) return;
                list.removeAllViews();
                for (AppClass.App app : apps) list.addView(appRow(list, it, app, locked));
            });
        }).start();
    }

    private View appRow(final LinearLayout list, final Xinfa.Item it, final AppClass.App app, final boolean locked) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        String name = app.label + (AppClass.isNew(this, app.pkg) ? "  " + Strings.appClassNewTag() : "");
        TextView label = tv(name, 15, Ui.text(this));
        label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label);
        final String cls = AppClass.of(this, app.pkg);
        TextView tag = tv(Strings.appClassName(cls), 14,
                AppClass.ALLOW.equals(cls) ? Ui.accent(this) : Ui.sub(this));
        row.addView(tag);
        if (!AppClass.WECHAT.equals(cls)) {
            row.setOnClickListener(v -> {
                final String to = AppClass.ALLOW.equals(cls) ? AppClass.NORMAL : AppClass.ALLOW;
                // 锁没锁以点下去这一刻为准（页面可能在到点前就开着）
                if (AppClass.ALLOW.equals(to) && BedtimeLock.lockedNow(XinfaActivity.this)) {
                    // 锁定中把软件放出来＝松开约束：过 XinfaGate 那道门
                    XinfaGate.ask(XinfaActivity.this, it.id, Strings.appClassGateTitle(app.label),
                            Strings.gateActionAllow(app.label), (r, how) -> {
                                AppClass.setManual(XinfaActivity.this, app.pkg, to, r + " (" + how + ")");
                                rebind(list, row, it, app, locked);
                            });
                    return;
                }
                AppClass.setManual(XinfaActivity.this, app.pkg, to, null);
                rebind(list, row, it, app, locked);
            });
        }
        return row;
    }

    /** 改完一行就地换掉这一行，列表不跳回顶上。 */
    private void rebind(LinearLayout list, View row, Xinfa.Item it, AppClass.App app, boolean locked) {
        int i = list.indexOfChild(row);
        if (i < 0) return;
        list.removeViewAt(i);
        list.addView(appRow(list, it, app, locked), i);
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
