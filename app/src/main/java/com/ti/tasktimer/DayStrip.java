package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 今日时段横条的共享绘制器（v2.13.0）。
 *
 * 这条横条原本只活在今天安排页（TodayPlanActivity.refreshStrip）：时间轴＝
 * 今晨起床（DayAvail.wakeMin）→ +1440 分钟；分段由 DayAvail 当日锁时段
 * （locksFor）切分——锁时段画带名实段、其余画虚线「空闲」、轴尾按睡眠时长
 * （DayAvail.sleepDurMin）画「睡觉」段；现在之前压半透明灰、现在位置画一条
 * 朱砂红竖线（DayAccount.nowMinutes − wakeMin）。本类把这套组装＋渲染收成
 * 唯一实现，今天安排页与行页共用同一份数据、同一套算法，不许别处再写一份。
 *
 * v2.13.0 新增一层：正在计时的任务若在今日排程（SyncManager.latestSchedule
 * ＋LocalAutoScheduler.blocksOf，与今天安排页任务卡同源）里有块，给那段描一圈
 * 朱砂边——原条只有锁时段、没有任务块，这层让「现在正在做的事排在哪」在条上
 * 也能一眼看到。没有排程块就不画，不另造数据。
 *
 * v2.13.0 续作再补一层：把今日排程的全部任务块画上条（块内写任务名）——用户
 * 定这版的原话是「任务被安排进哪个时间段，要能在时段条上看到」，只画锁时段
 * 兑现不了这句。数据源与安排页任务卡行同源同读法；任务块画在锁时段分段之上
 * （锁时段是底、任务是主角），过去灰罩之下（过去的块随全轴一同压淡）；已完成
 * 的块再压一层 alpha 变淡。安排页条下原有的任务卡行不动。
 *
 * 本类只负责画；今天安排页的拖拽建/移锁时段触摸层仍留在该页自己手里。
 */
public final class DayStrip {

    private DayStrip() { }

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static String s(String zh, String en) { return Strings.en() ? en : zh; }

    private static int cardBg(Context c) {
        return Ui.dark(c) ? Ui.muted(c) : Color.rgb(255, 253, 248);
    }

    private static GradientDrawable round(Context c, int fill, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    private static GradientDrawable roundStroke(Context c, int fill, int stroke, int radiusDp) {
        GradientDrawable g = round(c, fill, radiusDp);
        g.setStroke(dp(c, 1), stroke);
        return g;
    }

    /** 条容器的底（卡片底＋细边），与今天安排页原条一致。 */
    public static GradientDrawable background(Context c) {
        return roundStroke(c, cardBg(c), Ui.line(c), 12);
    }

    /**
     * 把横条画进 strip 容器（先清空再画）。容器宽度还没量出来（<=0）时返回
     * false，调用方 post 重试——与今天安排页原 refreshStrip 的行为一致。
     */
    public static boolean draw(Context c, FrameLayout strip, String logicToday) {
        strip.removeAllViews();
        int w = strip.getWidth();
        if (w <= 0) return false;
        List<DayAvail.Seg> locks = DayAvail.locksFor(c, logicToday);
        int sleepS = 1440 - DayAvail.sleepDurMin(c);
        // 组装全轴分段：空闲 / 锁时 / 睡眠
        List<int[]> spans = new ArrayList<>(); // {s, e, kind, lockIdx} kind 0 空闲 1 锁时 2 睡眠
        int cur = 0;
        List<DayAvail.Seg> sorted = new ArrayList<>(locks);
        for (int i = 0; i < sorted.size(); i++) {
            DayAvail.Seg g = sorted.get(i);
            if (g.s > cur) spans.add(new int[]{cur, Math.min(g.s, sleepS), 0, -1});
            spans.add(new int[]{g.s, g.e, 1, i});
            cur = Math.max(cur, g.e);
        }
        if (cur < sleepS) spans.add(new int[]{cur, sleepS, 0, -1});
        spans.add(new int[]{sleepS, 1440, 2, -1});
        for (int[] sp : spans) {
            if (sp[1] - sp[0] < 8) continue; // 太窄不画（拖拽命中仍走数据判定）
            TextView seg = new TextView(c);
            seg.setTextSize(9);
            seg.setGravity(Gravity.CENTER);
            seg.setSingleLine(true);
            seg.setEllipsize(android.text.TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    Math.max(dp(c, 6), (int) ((sp[1] - sp[0]) * (long) w / 1440)), dp(c, 16));
            lp.leftMargin = (int) (sp[0] * (long) w / 1440);
            lp.topMargin = dp(c, 3);
            if (sp[2] == 2) {
                seg.setText(s("睡觉", "Sleep"));
                seg.setTextColor(Ui.bg(c));
                seg.setBackground(round(c, Ui.text(c), 6));
            } else if (sp[2] == 1) {
                DayAvail.Seg g = sorted.get(sp[3]);
                seg.setText(g.name.isEmpty() ? s("锁时", "Locked") : g.name);
                seg.setTextColor(Ui.text(c));
                seg.setBackground(round(c, Ui.dark(c) ? Color.rgb(70, 82, 74) : Color.rgb(223, 227, 218), 6));
            } else {
                seg.setText(s("空闲", "Free"));
                seg.setTextColor(Ui.sub(c));
                GradientDrawable d = round(c, Color.TRANSPARENT, 6);
                d.setStroke(dp(c, 1), Ui.dark(c) ? Color.rgb(96, 108, 100) : Color.rgb(201, 194, 176),
                        dp(c, 4), dp(c, 3));
                seg.setBackground(d);
            }
            strip.addView(seg, lp);
        }
        int wake = DayAvail.wakeMin(c);
        // 排程任务块（v2.13.0 续作新增）：今日排程的每一块都画上条，块内写任务
        // 名。数据源与今天安排页任务卡行同源同读法（latestSchedule＋blocksOf）。
        // 安排页任务卡没有按块配色的规则，这里用墨青黑浅底＋墨字：浅色下比锁时
        // 段底深一档、深色下比锁时段底浅一档，保证任务块压在锁时段之上时仍分得
        // 清。画在过去灰罩之下——过去的块随全轴一同压淡；已完成的块另压 alpha。
        // 轴宽 <2 分钟不画；2–8 分钟只画块身不写名（与分段 ≥8 分钟才成段的既有
        // 窄段阈值一致），≥8 分钟写名、放不下走尾部截断。
        JSONObject sch0 = SyncManager.latestSchedule(c);
        List<LocalAutoScheduler.Block> blocks =
                LocalAutoScheduler.blocksOf(sch0, TaskItem.today());
        if (!blocks.isEmpty()) {
            TaskStore store = new TaskStore(c);
            for (LocalAutoScheduler.Block b : blocks) {
                TaskItem t = store.byId(b.taskId);
                if (t == null || t.deleted) continue;
                int bs = Math.max(0, b.startMin - wake);
                int be = Math.min(1440, b.endMin - wake);
                if (be - bs < 2) continue;
                TextView blk = new TextView(c);
                blk.setTextSize(9);
                blk.setGravity(Gravity.CENTER);
                blk.setSingleLine(true);
                blk.setEllipsize(android.text.TextUtils.TruncateAt.END);
                if (be - bs >= 8) blk.setText(t.title);
                blk.setTextColor(Ui.text(c));
                blk.setBackground(round(c, Ui.dark(c)
                        ? Color.rgb(96, 110, 100) : Color.rgb(198, 208, 196), 6));
                if (t.isDoneToday()) blk.setAlpha(0.45f);
                blk.setClickable(false);
                blk.setFocusable(false);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                        Math.max(dp(c, 6), (int) ((be - bs) * (long) w / 1440)), dp(c, 16));
                blp.leftMargin = (int) (bs * (long) w / 1440);
                blp.topMargin = dp(c, 3);
                strip.addView(blk, blp);
            }
        }
        // 现在标记（v1.46.0）：整日轴保留，轴上现在之前压一层半透明灰，
        // 现在位置画一条朱砂红竖线。两层都不可点击/不可聚焦，不挡容器触摸。
        int nowAxis = Math.max(0, Math.min(1440,
                DayAccount.nowMinutes() - wake));
        if (nowAxis > 0) {
            View past = new View(c);
            past.setBackgroundColor(Color.argb(150, 128, 128, 128));
            past.setClickable(false);
            past.setFocusable(false);
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                    (int) (nowAxis * (long) w / 1440),
                    ViewGroup.LayoutParams.MATCH_PARENT);
            plp.leftMargin = 0;
            strip.addView(past, plp);
            View mark = new View(c);
            mark.setBackgroundColor(Ui.accent(c));
            mark.setClickable(false);
            mark.setFocusable(false);
            FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(
                    dp(c, 2), ViewGroup.LayoutParams.MATCH_PARENT);
            mlp.leftMargin = Math.max(0, (int) (nowAxis * (long) w / 1440) - dp(c, 1));
            strip.addView(mark, mlp);
        }
        // 正在进行任务的高亮（v2.13.0 新增）：正在计时的任务在今日排程里有块
        // 时，给那段描朱砂边；画在灰罩与红线之上，不被过去灰罩洗淡。
        if (TimerState.isRunning(c)) {
            String tid = TimerState.taskId(c);
            if (tid != null && !tid.isEmpty()) {
                JSONObject sch = SyncManager.latestSchedule(c);
                for (LocalAutoScheduler.Block b : LocalAutoScheduler.blocksOf(sch, TaskItem.today())) {
                    if (!tid.equals(b.taskId)) continue;
                    int hs = Math.max(0, b.startMin - wake);
                    int he = Math.min(1440, b.endMin - wake);
                    if (he - hs >= 8) {
                        View hl = new View(c);
                        GradientDrawable g = round(c, Color.TRANSPARENT, 6);
                        g.setStroke(dp(c, 2), Ui.accent(c));
                        hl.setBackground(g);
                        hl.setClickable(false);
                        hl.setFocusable(false);
                        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                                Math.max(dp(c, 6), (int) ((he - hs) * (long) w / 1440)), dp(c, 16));
                        hlp.leftMargin = (int) (hs * (long) w / 1440);
                        hlp.topMargin = dp(c, 3);
                        strip.addView(hl, hlp);
                    }
                    break;
                }
            }
        }
        return true;
    }

    /** 条下刻度两端文字：起床 HH:MM／明早 HH:MM（中间的 12:00、18:00 是静态的，宿主页自己放）。 */
    public static void refreshScale(Context c, TextView wakeView, TextView endView) {
        int wake = DayAvail.wakeMin(c);
        if (wakeView != null) wakeView.setText(s("起床 ", "Up ") + LocalAutoScheduler.hhmm(wake));
        if (endView != null) endView.setText(s("明早 ", "Next ") + LocalAutoScheduler.hhmm(wake));
    }
}
