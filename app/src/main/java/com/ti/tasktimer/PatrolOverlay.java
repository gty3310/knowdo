package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Color;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 后台分神巡查提醒大窗（BigOverlay 内容）：BgPatrol 每半小时巡查过线时，
 * 先按心法「分神提醒」的现行正文请 AI 结合刚才的活动小结生成一句提醒，
 * 再经 BigOverlay.requestPatrol 出这张 99% 大窗。形态与检查页/问询页
 * 同壳（BigOverlay 通用内容盒），不是全屏 Activity。
 *
 * 处置记账（与守卫问询同口径）：
 * - 出窗即记 GuardEvents 备注（note，不计分神）＋震一下
 * - 「我在做正事」＝申诉放行口径：当前活动段标临时任务段（假分神放行
 *   同路），自检记 didRight=true，备注记一笔
 * - 「知道了」＝承认分神：自检记 didRight=false（知行指数分神计数既有
 *   口径），备注记一笔
 */
public final class PatrolOverlay implements BigOverlay.Content {

    private Context ctx;
    private String message = "";
    private String detailLine = "";
    private boolean shownRecorded;

    /** 新一次触发先重置（等价新开一页）：提醒话与统计小字整份换新。 */
    void prepare(String msg, String detail) {
        message = msg == null ? "" : msg;
        detailLine = detail == null ? "" : detail;
        shownRecorded = false;
    }

    @Override
    public View createView(final Context c) {
        ctx = c;
        Strings.init(c);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(247, 243, 236));
        int pad = dp(c, 28);
        root.setPadding(pad, dp(c, 56), pad, pad);
        ScrollView sv = new ScrollView(c);
        sv.setBackgroundColor(Color.rgb(247, 243, 236));
        sv.setFillViewport(true);
        sv.addView(root);
        LinearLayout page = new LinearLayout(c);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.rgb(247, 243, 236));
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView body = new TextView(c);
        body.setText(message.isEmpty() ? XinfaTexts.get(c, XinfaTexts.DI_FALLBACK) : message);
        body.setTextSize(26);
        body.setLineSpacing(0, 1.3f);
        body.setTextColor(Color.rgb(31, 47, 42));
        root.addView(body);

        if (!detailLine.isEmpty()) {
            TextView sub = new TextView(c);
            sub.setText(detailLine);
            sub.setTextSize(14);
            sub.setTextColor(Color.rgb(117, 117, 117));
            sub.setPadding(0, dp(c, 16), 0, 0);
            root.addView(sub);
        }

        Button right = new Button(c);
        right.setText(XinfaTexts.get(c, XinfaTexts.DI_RIGHT));
        right.setTextSize(18);
        right.setTextColor(Color.WHITE);
        right.setBackgroundColor(Color.rgb(90, 90, 90));
        right.setAllCaps(false);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 56));
        rp.topMargin = dp(c, 32);
        right.setLayoutParams(rp);
        right.setOnClickListener(v -> onDoingRight());
        root.addView(right);

        Button got = new Button(c);
        got.setText(XinfaTexts.get(c, XinfaTexts.DI_GOT));
        got.setTextSize(18);
        got.setTextColor(Color.WHITE);
        got.setBackgroundColor(Color.rgb(217, 75, 58));
        got.setAllCaps(false);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 56));
        gp.topMargin = dp(c, 12);
        got.setLayoutParams(gp);
        got.setOnClickListener(v -> onGotIt());
        root.addView(got);

        return page;
    }

    @Override
    public void onShown(Context c) {
        Vibrator vib = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (vib != null) vib.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE));
        if (!shownRecorded) {
            shownRecorded = true;
            GuardEvents.addNote(c, currentTask(c), "patrol", 0f,
                    "巡查提醒弹出" + (detailLine.isEmpty() ? "" : "：" + detailLine));
        }
    }

    @Override
    public boolean tick(Context c) {
        // 任务停了提醒就没对象了，自动收回（等价原页随生命周期消失）；
        // 免监测任务也不出巡查（issue #27），除非用户保留了「分神提醒」（NoGuardXinfa）
        return TimerState.isRunning(c) && !NoGuardXinfa.paused(c, "distract");
    }

    @Override
    public void onDismissed(Context c) {
        FloatingWindow.endOverlayInputFocus(c);
    }

    // ---------------- 处置 ----------------

    private void onDoingRight() {
        if (ctx == null) return;
        // 申诉放行口径：当前段标临时任务段（与 L2「在忙正事」放行同路），
        // 本轮巡查作罢；自检记 didRight=true（不计分神）
        ActivityStream.markCurrentTempTask(ctx);
        String id = SelfChecks.begin(ctx, "drift", TimerState.taskId(ctx));
        SelfChecks.answer(ctx, id, Boolean.TRUE, null);
        GuardEvents.addNote(ctx, currentTask(ctx), "patrol", 0f, "巡查提醒：用户称在做正事");
        BigOverlay.dismissPatrol(ctx);
    }

    private void onGotIt() {
        if (ctx == null) return;
        String id = SelfChecks.begin(ctx, "drift", TimerState.taskId(ctx));
        SelfChecks.answer(ctx, id, Boolean.FALSE, null);
        GuardEvents.addNote(ctx, currentTask(ctx), "patrol", 0f, "巡查提醒：用户点了知道了");
        BigOverlay.dismissPatrol(ctx);
    }

    private TaskItem currentTask(Context c) {
        try {
            TaskStore st = new TaskStore(c);
            st.load();
            return st.byId(TimerState.taskId(c));
        } catch (Exception e) {
            return null;
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
