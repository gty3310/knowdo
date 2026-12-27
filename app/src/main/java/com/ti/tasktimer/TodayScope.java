package com.ti.tasktimer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Map;

/**
 * 「属于今天」与日期快捷钮的纯判定（issue #30 / #31，2026-12-27）。纯 Java，可在 JVM 上单测。
 *
 * 一、排程候选（issue #30）：自动排程、快速重排、AI 重排、今日存量清理共用同一份判定，
 * 禁止各算各的。某任务在某天「属于今天、可以排进当天日程」当且仅当：
 * - 重复任务：当天是它的出现日（每日＝天天；每周＝选中的星期）；
 * - 一次性有截止：截止日 ≤ 当天（今天到期或逾期）；
 * - 一次性无截止：只有必做算（与 v1.54.0 今天安排页红字点名「属于今天」同一口径）。
 * 截止在当天之后的一次性任务、当天不出现的每周任务，一律不排进当天。
 * 改前（v1.27.0 起）候选池不看截止日：未到期任务只是排在第 4/5 档靠后，今天有空档照样落块，
 * 于是截止明天、下周的任务被排进今天、在行页今天组里出现（用户 2026-12-27 截图）。
 *
 * 二、日期快捷钮（issue #31）：今天／明天／周六／下周一四个值任何星期几都互不相同。
 * 周六、下周一取「明天之后」的第一个该星期几：
 * - 今天周日：明天＝周一，下周一取再下一个周一（+8 天）；
 * - 今天周五：明天＝周六，周六取再下一个周六（+8 天）。
 * 改前两钮取「今天之后最近的该星期几」，周日时下周一＝明天、周五时周六＝明天，两钮同值，
 * 于是同时标红、点了日期也不变。
 */
public final class TodayScope {
    private TodayScope() {}

    /**
     * 某任务在 day 这天是否属于当天、可排进当天日程。
     *
     * @param recurring   是否重复任务（每日／每周）
     * @param occursOnDay 重复任务在 day 是否出现（TaskItem.isDueOn(day)）；一次性任务忽略
     * @param deadline    一次性任务的截止日 yyyy-MM-dd，可空
     * @param must        优先级是否必做
     * @param day         判定的那一天（逻辑今天，或日程文档的日期）
     */
    public static boolean schedulableOn(boolean recurring, boolean occursOnDay, String deadline,
                                        boolean must, String day) {
        if (recurring) return occursOnDay;
        if (deadline != null && !deadline.isEmpty()) {
            return day != null && deadline.compareTo(day) <= 0;
        }
        return must;
    }

    /** schedulableOn 的 TaskItem 版。 */
    public static boolean schedulableOn(TaskItem t, String day) {
        if (t == null) return false;
        return schedulableOn(t.isRecurring(), t.isDueOn(day), t.deadline,
                "must".equals(t.priority), day);
    }

    /**
     * 日程文档里的一块是否该在清理时摘掉（存量清理，issue #30 第六节 2）：
     * 自动排进去的（非用户亲手拖定）、任务还在、当天没完成、不在计时，且按 schedulableOn
     * 不属于那一天。用户亲手拖进来的块、已完成任务的块、计时中的块一律保留。
     * 任务不存在时无从判断，保留（与快速重排「无从判断的块锁定」同口径）。
     */
    public static boolean shouldPurgeBlock(boolean manual, boolean taskFound, boolean deleted,
                                           boolean doneOnDay, boolean running,
                                           boolean schedulableOnDay) {
        if (manual || !taskFound || deleted || doneOnDay || running) return false;
        return !schedulableOnDay;
    }

    /**
     * 按 shouldPurgeBlock 清一份日程文档（日期取文档自己的 date）。有块被摘时返回清过的新文档
     * （原文档不动），没有可摘的返回 null。tasks 按 id 索引；runningTaskId 可空。
     * 任意日期的文档都按它自己的日期判：Rollover 次日会把「最近一份往日日程里出现过」的任务
     * 截止日改成新的今天，若昨天的文档里留着截止在未来的自动块，未来任务会被拉成今天到期——
     * 所以往日文档也要清。
     */
    public static JSONObject purgeNotOnDay(JSONObject sch, Map<String, TaskItem> tasks,
                                           String runningTaskId) {
        if (sch == null) return null;
        String day = sch.optString("date", "");
        JSONArray blocks = sch.optJSONArray("blocks");
        if (day.isEmpty() || blocks == null) return null;
        try {
            JSONArray kept = new JSONArray();
            boolean hit = false;
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject o = blocks.optJSONObject(i);
                if (o == null) continue;
                String tid = o.optString("taskId", "");
                TaskItem t = tasks == null ? null : tasks.get(tid);
                boolean done = t != null && (t.isRecurring()
                        ? t.doneDates != null && t.doneDates.contains(day)
                        : "done".equals(t.status));
                boolean purge = shouldPurgeBlock(o.optBoolean("manual", false), t != null,
                        t != null && t.deleted, done,
                        runningTaskId != null && runningTaskId.equals(tid),
                        t != null && schedulableOn(t, day));
                if (purge) { hit = true; continue; }
                kept.put(o);
            }
            if (!hit) return null;
            JSONObject out = new JSONObject(sch.toString());
            out.put("blocks", kept);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 凌晨换日缝（2026-12-28 用户截图）：App 的一天在「新一天从几点算起」（默认 04:00）才换，
     * 而日程文档按日历日期记。日历日已经到了新的一天、逻辑日还是前一天时（默认 0:00–4:00）
     * 返回 true。这段时间里：今天列表不认日历日的那份日程，自动排程不往新一天的日程里排，
     * 「今天还剩」记 0（逻辑日的 22:30 已经过了）。
     */
    public static boolean beforeDayStart(String calendarToday, String logicToday) {
        return calendarToday != null && logicToday != null
                && calendarToday.compareTo(logicToday) > 0;
    }

    /** 今天／明天／周六／下周一四个快捷日期（yyyy-MM-dd），保证互不相同。 */
    public static String[] deadlineShortcuts(String today) {
        String tomorrow = DayUtil.addDays(today, 1);
        return new String[]{today, tomorrow,
                firstWeekdayAfter(tomorrow, Calendar.SATURDAY),
                firstWeekdayAfter(tomorrow, Calendar.MONDAY)};
    }

    /** 严格晚于 date 的第一个该星期几（dow 用 Calendar.SUNDAY..SATURDAY）。 */
    public static String firstWeekdayAfter(String date, int dow) {
        Calendar cal = DayUtil.parse(date);
        if (cal == null) return DayUtil.addDays(date, 7);
        int add = (dow - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7;
        if (add == 0) add = 7;
        return DayUtil.addDays(date, add);
    }
}
