package com.ti.tasktimer;

import java.util.List;

/**
 * 行页分组在场的纯判定（issue #29，用户 2026-12-21 19:11 最终定案）：
 * 「什么时候有，就什么时候能看到」——按组判断在场：一件任务在某组覆盖的
 * 日期范围内只要有 ≥1 次出现，就在该组里出现一份（每组内最多一份）。
 * 组序与区间（互不重叠）：今天＝[今天]、明天＝[明天]、本周＝(明天, 本周
 * 周日]、以后＝(本周周日, ∞)＋无日期。
 *
 * 推论（与用户原话对齐）：
 * - 每日任务：今天、明天、本周、以后各有一份；本周内重复多次也只一份。
 * - 今天跳过的任务：今天组没有它，明天/本周组照常在场；不设已跳过组、
 *   不留任何跳过标记。重复任务今天已完成（2026-12-21 19:23 用户拍板）
 *   与跳过同等待遇：今天组摘除、不设组不留标记；一次性任务的已完成
 *   （status=done）维持现行落点不动。跳过/完成都不影响其他组的在场。
 * - 一次性任务：只在它落日所在的那组出现一份；今天排了时段块的，额外
 *   在今天组在场。截止早于今天、已经做完的一次性任务不在任何组（issue #30，
 *   2026-12-27）：它们是往日的事，行页收进「更早已完成」折叠。
 * 本类只算在场、不排序：组内顺序完全沿用 listPageSorted 的既有顺序。
 */
public final class ListGroups {
    public static final int TODAY = 0;
    public static final int TOMORROW = 1;
    public static final int WEEK = 2;
    public static final int LATER = 3;
    public static final int COUNT = 4;

    private ListGroups() {}

    /** 默认展开态：只有今天组默认展开，其余默认折叠。 */
    public static boolean defaultOpen(int group) { return group == TODAY; }

    /**
     * 「跳过」钮的显示条件（issue #30）：跳过是「今天不做」的动作，只在今天
     * 组的卡片/行上出现；正在计时或暂停中（计时流程自有出口）、今日已完成、
     * 今日已跳过的都不出现——后两者的今天组在场已被 presence 摘除，这里再
     * 兜一层，保证渲染侧口径与在场口径一致。
     */
    public static boolean skipButtonVisible(int group, boolean running, boolean paused,
                                            boolean doneToday, boolean skippedToday) {
        return group == TODAY && !running && !paused && !doneToday && !skippedToday;
    }

    /** 本周（ISO：周一至周日）的周日日期；星期解析失败时回落到 today+7 天。 */
    public static String weekEndOf(String today) {
        int iso = TaskItem.isoWeekday(today);
        if (iso < 1 || iso > 7) return DayUtil.addDays(today, 7);
        return DayUtil.addDays(today, 7 - iso);
    }

    /**
     * 一件任务在四组里的在场（true＝该组里出现一份）。
     *
     * @param deadline       一次性任务的截止日；重复任务传 null（出现由重复规则推）
     * @param daily          是否每日重复
     * @param weekdays       每周重复的星期集（ISO 1..7）；非每周/未选星期传 null 或空
     * @param doneToday      今日已完成（重复任务＝doneDates 含逻辑今天）：与跳过
     *                       同等待遇摘除今天组；一次性任务的 status 已完成传此
     *                       参数：今天及以后到期的维持现行落点，截止早于今天的
     *                       不在任何组（issue #30）
     * @param skippedToday   今日已跳过（只摘掉今天组的在场，其他组照常）
     * @param scheduledToday 今天日程里有它的时段块（只给今天组加一份在场）
     * @param today          逻辑今天（Rollover 口径，yyyy-MM-dd）
     */
    public static boolean[] presence(String deadline, boolean daily, List<Integer> weekdays,
                                     boolean doneToday, boolean skippedToday,
                                     boolean scheduledToday, String today) {
        boolean[] p = new boolean[COUNT];
        String tomorrow = DayUtil.addDays(today, 1);
        String weekEnd = weekEndOf(today);
        boolean recurring = daily;
        if (daily) {
            // 每日重复：每个区间都有出现，四组各一份
            p[TODAY] = p[TOMORROW] = p[WEEK] = p[LATER] = true;
        } else if (weekdays != null && !weekdays.isEmpty()) {
            recurring = true;
            p[TODAY] = occursOn(today, weekdays);
            p[TOMORROW] = occursOn(tomorrow, weekdays);
            for (String d = DayUtil.addDays(tomorrow, 1);
                 d.compareTo(weekEnd) <= 0; d = DayUtil.addDays(d, 1)) {
                if (occursOn(d, weekdays)) { p[WEEK] = true; break; }
            }
            p[LATER] = true; // 每周重复在下周以后必然再出现
        } else if (deadline != null) {
            if (deadline.compareTo(today) < 0) {
                // 逾期：没做完的归今天组；已做完的一次性任务（status=done）是往日的事，
                // 不进今天组（issue #30：2026-12-27 今天组 106 件里八成是这种旧的已完成任务），
                // 行页把它们收进「更早已完成」折叠里，按截止日归日
                p[TODAY] = !doneToday;
            } else if (deadline.equals(today)) p[TODAY] = true;       // 今天到期（含今天已完成）
            else if (deadline.equals(tomorrow)) p[TOMORROW] = true;
            else if (deadline.compareTo(weekEnd) <= 0) p[WEEK] = true;
            else p[LATER] = true;
        } else {
            p[LATER] = true; // 无日期（一次性无截止／每周未选星期）：只在「以后」
        }
        if (scheduledToday) p[TODAY] = true;
        if (skippedToday && !doneToday) p[TODAY] = false;
        // 今日已完成（用户 2026-12-21 19:23 拍板）：重复任务与跳过同等待遇，
        // 今天组摘除、其他组照常；一次性任务的 status 已完成不在此列。
        // recurring 只认每日与已选星期的每周——未选星期的每周没有「今日轮」，
        // 不摘除（它今天组在场只可能来自 scheduledToday，维持现行）。
        if (doneToday && recurring) p[TODAY] = false;
        return p;
    }

    private static boolean occursOn(String date, List<Integer> weekdays) {
        int iso = TaskItem.isoWeekday(date);
        return iso >= 1 && weekdays.contains(iso);
    }
}
