package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * 加时全流程（issue #24 定稿口径）：**每次**加时都完整走——
 * 动机门（MotiveGate，唯一实现）→ 说出下一步（记 next_step 事件）→
 * 查当日额度（ExtendLedger，事件行数）→ 在额度内选时长 → 记 extend 事件
 * → 带凭证调 TimerService.extendTimerGranted（汇点强校验，无凭证拒收）。
 * 旧口径「本页只过一次动机门」就此作废。
 *
 * 宿主只提供一个纵向容器与回调：成功/取消后页面恢复由宿主在回调里处理。
 * strict 档与次数用尽时只显示说明＋返回，不给任何加时入口。
 * open（不定型）不限次数、不限每次量（选项按大致时间生成），但同样过门＋说下一步。
 */
public final class ExtendFlow {

    /** 大窗（CheckOverlay）里输入框需要挂悬浮窗输入焦点机制时由宿主提供。 */
    public interface InputHook {
        void hook(EditText e);
    }

    public interface Host {
        /** 加时已记账并发出（凭证已带），宿主决定退场方式。 */
        void onExtended(int addSec);
        /** 用户点了「先不加了」，宿主恢复原页面。 */
        void onCancelled();
    }

    private ExtendFlow() {}

    /** 入口可见性（主页/日历 +15 chip）：strict 永不显示；次数用尽不显示；open 常显。 */
    public static boolean canExtendNow(Context c, TaskItem t) {
        if (t == null) return false;
        String tier = t.tier();
        if (EndTier.STRICT.equals(tier)) return false;
        if (EndTier.OPEN.equals(tier)) return true;
        return ExtendLedger.quota(c, t).hasLeft();
    }

    /**
     * @param requestedSec 已经说过的时长（秒）；在额度内就不再重选，只确认一次。
     *                     0＝还没说，或超额度时，在流程里选（只能选额度内的）
     */
    public static void start(final Context c, final LinearLayout container,
                             final int requestedSec, final Host host) {
        start(c, container, requestedSec, host, null);
    }

    public static void start(final Context c, final LinearLayout container,
                             final int requestedSec, final Host host,
                             final InputHook inputHook) {
        container.removeAllViews();
        final String tid = TimerState.taskId(c);
        // 心法积木「要给任务加时」旁听（XINFA 11.16）：只说点了加时，拦不住加时，后面照常问
        com.ti.tasktimer.engine.Engine.taskEvent(c, com.ti.tasktimer.engine.EngineEvents.TASK_EXTEND, tid, "tap");
        final TaskItem task = tid == null || tid.isEmpty() ? null : new TaskStore(c).byId(tid);
        final String tier = TimerState.runTier(c);
        final boolean open = EndTier.OPEN.equals(tier);
        final ExtendLedger.Quota quota = ExtendLedger.quota(c, task);

        if (EndTier.STRICT.equals(tier)) {
            note(c, container, Strings.tierStrictNote());
            backButton(c, container, host);
            return;
        }
        if (!open && !quota.hasLeft()) {
            note(c, container, Strings.extQuotaNone());
            backButton(c, container, host);
            return;
        }
        // 第一步：动机门（每次都过）
        MotiveGate.buildInto(c, container,
                () -> stepTwo(c, container, task, tier, open, quota, requestedSec, host, inputHook));
    }

    /** 第二步：说下一步＋查额度＋选时长。 */
    private static void stepTwo(final Context c, final LinearLayout container,
                                final TaskItem task, final String tier, final boolean open,
                                final ExtendLedger.Quota quota, final int requestedSec,
                                final Host host, final InputHook inputHook) {
        container.removeAllViews();
        TextView title = new TextView(c);
        title.setText(Strings.extTitle());
        title.setTextSize(26);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        title.setTextColor(Ui.text(c));
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(c, 20), 0, dp(c, 14));
        container.addView(title);

        TextView qLine = new TextView(c);
        qLine.setText(open ? Strings.extOpenQuota()
                : Strings.extQuotaLeft(quota.max - quota.used, quota.capMin));
        qLine.setTextSize(15);
        qLine.setTextColor(Ui.sub(c));
        qLine.setGravity(Gravity.CENTER);
        qLine.setPadding(0, 0, 0, dp(c, 16));
        container.addView(qLine);

        TextView stepLabel = new TextView(c);
        stepLabel.setText(Strings.extStepLabel());
        stepLabel.setTextSize(16);
        stepLabel.setTextColor(Ui.text(c));
        stepLabel.setPadding(0, 0, 0, dp(c, 6));
        container.addView(stepLabel);
        final EditText step = new EditText(c);
        if (EndTier.askedMin(requestedSec, open ? EndTier.UNLIMITED : quota.capMin) == 0) {
            step.setHint(Strings.extStepHint()); // 提示语说的是「再选加多少」，只在要选时出现
        }
        step.setTextSize(17);
        step.setTextColor(Ui.text(c));
        step.setHintTextColor(Ui.sub(c));
        if (inputHook != null) inputHook.hook(step);
        container.addView(step);

        final TextView status = new TextView(c);
        status.setTextSize(14);
        status.setTextColor(Ui.accent(c));
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(c, 8), 0, 0);
        container.addView(status);

        // 时长在外面已经说过（过半页按钮、聊天里说的、行页 +15、心法）且在额度内：
        // 这里不再让人重选，写完下一步点一次就算上
        final int asked = EndTier.askedMin(requestedSec, open ? EndTier.UNLIMITED : quota.capMin);
        if (asked > 0) {
            Button ok = flowButton(c, "确定 +" + asked + " 分钟", true,
                    () -> tryCommit(c, task, tier, open, quota, step, status, asked, host));
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 60));
            olp.topMargin = dp(c, 10);
            ok.setLayoutParams(olp);
            container.addView(ok);
            addBack(c, container, host);
            return;
        }

        int baseForOptions = open ? Math.max(1, TimerState.openApproxSec(c) / 60) : quota.baseMin;
        List<Integer> options = EndTier.optionsFor(baseForOptions, open ? EndTier.UNLIMITED : quota.capMin);
        for (final int min : options) {
            Button b = flowButton(c, "+" + min + " 分钟", false,
                    () -> tryCommit(c, task, tier, open, quota, step, status, min, host));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 60));
            lp.topMargin = dp(c, 10);
            b.setLayoutParams(lp);
            container.addView(b);
        }

        // 自定义分钟数（仍受额度上限约束，open 不限）
        final EditText custom = new EditText(c);
        custom.setHint(Strings.chkCustomHint());
        custom.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        custom.setTextSize(17);
        custom.setTextColor(Ui.text(c));
        custom.setHintTextColor(Ui.sub(c));
        custom.setGravity(Gravity.CENTER);
        if (inputHook != null) inputHook.hook(custom);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(c, 14);
        custom.setLayoutParams(clp);
        container.addView(custom);
        Button customBtn = flowButton(c, Strings.chkCustomBtn(), false, () -> {
            try {
                int min = Integer.parseInt(custom.getText().toString().trim());
                if (min > 0) tryCommit(c, task, tier, open, quota, step, status, min, host);
            } catch (NumberFormatException ignored) { }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 60));
        blp.topMargin = dp(c, 8);
        customBtn.setLayoutParams(blp);
        container.addView(customBtn);
        addBack(c, container, host);
    }

    private static void addBack(Context c, LinearLayout container, Host host) {
        Button back = flowButton(c, Strings.extBack(), false, host::onCancelled);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 60));
        klp.topMargin = dp(c, 16);
        back.setLayoutParams(klp);
        container.addView(back);
    }

    private static void tryCommit(Context c, TaskItem task, String tier, boolean open,
                                  ExtendLedger.Quota quota, EditText stepInput,
                                  TextView status, int min, Host host) {
        String stepText = stepInput.getText().toString().trim();
        if (stepText.length() < 2) {
            status.setText(Strings.extStepNeed());
            return;
        }
        if (!open && quota.capMin != EndTier.UNLIMITED && min > quota.capMin) {
            status.setText(Strings.extQuotaLeft(quota.max - quota.used, quota.capMin));
            return;
        }
        String tid = task != null ? task.id : TimerState.taskId(c);
        int n = quota.used + 1;
        int capForEvent = open ? EndTier.UNLIMITED : quota.capMin;
        // 先记下一步，再记加时（两条都进 zhi_events，本地先行）
        String safe = stepText.replace(';', '；').replace('=', '＝');
        if (safe.length() > 50) safe = safe.substring(0, 50);
        ExtendLedger.event(c, tid, ExtendLedger.KIND_NEXT_STEP,
                "text=" + safe + ";n=" + n + ";day=" + Rollover.logicalToday(c), "加时");
        boolean ok = ExtendLedger.commit(c, task, n, min * 60, capForEvent, tier);
        if (!ok) {
            // commit 内部已记日志与 TimerState 事件；流程不因记账失败卡死用户
            TimerState.logEvent(c, "加时记账未确认落盘，仍按凭证加时 +" + min + " 分钟");
        }
        TimerService.extendTimerGranted(c, min * 60);
        host.onExtended(min * 60);
    }

    private static void note(Context c, LinearLayout container, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(19);
        t.setTextColor(Ui.text(c));
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(c, 40), 0, dp(c, 20));
        container.addView(t);
    }

    private static void backButton(Context c, LinearLayout container, Host host) {
        Button b = flowButton(c, Strings.extBack(), true, host::onCancelled);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 68));
        lp.topMargin = dp(c, 12);
        b.setLayoutParams(lp);
        container.addView(b);
    }

    /** 与检查页大按钮同一视觉语言：主按钮＝朱砂填充，次按钮＝描边。 */
    private static Button flowButton(Context c, String text, boolean primary, Runnable onClick) {
        Button b = new Button(c);
        b.setText(text);
        b.setTextSize(19);
        b.setAllCaps(false);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, 14));
        if (primary) {
            g.setColor(Ui.accent(c));
            b.setTextColor(Ui.onAccent(c));
        } else {
            g.setColor(Ui.surface(c));
            g.setStroke(dp(c, 1), Ui.line(c));
            b.setTextColor(Ui.text(c));
        }
        b.setBackground(g);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }
}
