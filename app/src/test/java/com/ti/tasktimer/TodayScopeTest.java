package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * issue #30 / #31（2026-12-27）：「属于今天」判定、存量清理、日期快捷钮。
 * 基准日 2026-12-27 是周日。
 */
public class TodayScopeTest {

    private static final String SUN = "2026-12-27";

    // ---------- #31 日期快捷钮 ----------

    @Test public void sundayNextMondayIsNotTomorrow() {
        String[] v = TodayScope.deadlineShortcuts(SUN);
        assertEquals("2026-12-27", v[0]);
        assertEquals("2026-12-28", v[1]); // 明天＝周一
        assertEquals("2027-01-02", v[2]); // 周六
        assertEquals("2027-01-04", v[3]); // 下周一：明天之后的第一个周一
    }

    @Test public void fridaySaturdayIsNotTomorrow() {
        String[] v = TodayScope.deadlineShortcuts("2026-12-25"); // 周五
        assertEquals("2026-12-26", v[1]); // 明天＝周六
        assertEquals("2027-01-02", v[2]); // 周六取明天之后的那个
        assertEquals("2026-12-28", v[3]);
    }

    @Test public void fourShortcutsAlwaysDistinctAndAfterTomorrow() {
        for (int i = 0; i < 7; i++) { // 2026-12-21 周一 … 2026-12-27 周日
            String today = DayUtil.addDays("2026-12-21", i);
            String[] v = TodayScope.deadlineShortcuts(today);
            Set<String> set = new HashSet<>();
            for (String d : v) assertTrue(today + " 撞值 " + d, set.add(d));
            assertTrue(v[2].compareTo(v[1]) > 0);
            assertTrue(v[3].compareTo(v[1]) > 0);
            assertEquals(Calendar.SATURDAY, DayUtil.parse(v[2]).get(Calendar.DAY_OF_WEEK));
            assertEquals(Calendar.MONDAY, DayUtil.parse(v[3]).get(Calendar.DAY_OF_WEEK));
            // 最远不过 8 天
            assertTrue(v[2].compareTo(DayUtil.addDays(today, 8)) <= 0);
            assertTrue(v[3].compareTo(DayUtil.addDays(today, 8)) <= 0);
        }
    }

    // ---------- #30 属于今天 ----------

    @Test public void futureOneTimeTaskIsNotSchedulableToday() {
        assertFalse(TodayScope.schedulableOn(false, false, "2026-12-28", true, SUN));
        assertFalse(TodayScope.schedulableOn(false, false, "2027-01-02", false, SUN));
        assertTrue(TodayScope.schedulableOn(false, false, SUN, false, SUN));          // 今天到期
        assertTrue(TodayScope.schedulableOn(false, false, "2026-12-20", false, SUN)); // 逾期
    }

    @Test public void noDeadlineOnlyMust() {
        assertTrue(TodayScope.schedulableOn(false, false, null, true, SUN));
        assertFalse(TodayScope.schedulableOn(false, false, null, false, SUN));
        assertFalse(TodayScope.schedulableOn(false, false, "", false, SUN));
    }

    @Test public void recurringFollowsOccurrence() {
        assertTrue(TodayScope.schedulableOn(true, true, null, false, SUN));
        assertFalse(TodayScope.schedulableOn(true, false, null, true, SUN)); // 今天不出现的每周
        TaskItem weekly = TaskItem.create("w");
        weekly.repeat = TaskItem.REPEAT_WEEKLY;
        weekly.repeatWeekdays.add(1); // 只周一
        assertFalse(TodayScope.schedulableOn(weekly, SUN));
        assertTrue(TodayScope.schedulableOn(weekly, "2026-12-28"));
        TaskItem daily = TaskItem.create("d");
        daily.repeat = TaskItem.REPEAT_DAILY;
        assertTrue(TodayScope.schedulableOn(daily, SUN));
    }

    // ---------- #30 存量清理 ----------

    private static JSONObject block(String tid, String start, boolean manual) throws Exception {
        JSONObject o = new JSONObject().put("taskId", tid).put("start", start).put("end", "23:00");
        if (manual) o.put("manual", true);
        return o;
    }

    private static TaskItem task(String id, String deadline, String priority) {
        TaskItem t = TaskItem.create(id);
        t.id = id;
        t.deadline = deadline;
        t.priority = priority;
        return t;
    }

    @Test public void purgeRemovesOnlyAutoBlocksNotBelongingToTheDay() throws Exception {
        Map<String, TaskItem> m = new HashMap<>();
        m.put("today", task("today", SUN, "secondary"));
        m.put("tomorrow", task("tomorrow", "2026-12-28", "must"));
        m.put("later", task("later", "2027-01-02", "secondary"));
        m.put("manualFuture", task("manualFuture", "2027-01-02", "secondary"));
        TaskItem doneFuture = task("doneFuture", "2026-12-28", "secondary");
        doneFuture.status = "done";
        m.put("doneFuture", doneFuture);
        m.put("noDlSecondary", task("noDlSecondary", null, "secondary"));
        m.put("noDlMust", task("noDlMust", null, "must"));
        m.put("running", task("running", "2026-12-30", "must"));
        JSONArray b = new JSONArray()
                .put(block("today", "06:00", false))
                .put(block("tomorrow", "06:15", false))
                .put(block("later", "06:30", false))
                .put(block("manualFuture", "07:00", true))
                .put(block("doneFuture", "08:00", false))
                .put(block("noDlSecondary", "09:00", false))
                .put(block("noDlMust", "10:00", false))
                .put(block("running", "11:00", false))
                .put(block("missing", "12:00", false));
        JSONObject sch = new JSONObject().put("date", SUN).put("blocks", b);
        JSONObject out = TodayScope.purgeNotOnDay(sch, m, "running");
        assertNotNull(out);
        Set<String> kept = new HashSet<>();
        JSONArray kb = out.getJSONArray("blocks");
        for (int i = 0; i < kb.length(); i++) kept.add(kb.getJSONObject(i).getString("taskId"));
        assertTrue(kept.contains("today"));
        assertTrue(kept.contains("manualFuture"));  // 用户亲手拖进来的保留
        assertTrue(kept.contains("doneFuture"));    // 已完成的保留（既成事实）
        assertTrue(kept.contains("noDlMust"));
        assertTrue(kept.contains("running"));       // 计时中的保留
        assertTrue(kept.contains("missing"));       // 无从判断的保留
        assertFalse(kept.contains("tomorrow"));
        assertFalse(kept.contains("later"));
        assertFalse(kept.contains("noDlSecondary"));
        assertEquals(9, sch.getJSONArray("blocks").length()); // 原文档不动
    }

    @Test public void purgeJudgesPastDocumentByItsOwnDate() throws Exception {
        // 昨天（12-26）的文档里留着截止 12-27 的自动块：按文档日期它不属于 12-26，摘掉，
        // 免得次日滚入把它当「往日日程里出现过」的任务处理
        Map<String, TaskItem> m = new HashMap<>();
        m.put("a", task("a", SUN, "secondary"));
        JSONObject sch = new JSONObject().put("date", "2026-12-26")
                .put("blocks", new JSONArray().put(block("a", "09:00", false)));
        JSONObject out = TodayScope.purgeNotOnDay(sch, m, null);
        assertNotNull(out);
        assertEquals(0, out.getJSONArray("blocks").length());
    }

    @Test public void purgeReturnsNullWhenClean() throws Exception {
        Map<String, TaskItem> m = new HashMap<>();
        m.put("a", task("a", SUN, "secondary"));
        JSONObject sch = new JSONObject().put("date", SUN)
                .put("blocks", new JSONArray().put(block("a", "09:00", false)));
        assertNull(TodayScope.purgeNotOnDay(sch, m, null));
        assertNull(TodayScope.purgeNotOnDay(null, m, null));
    }

    // ---------- 凌晨换日缝（2026-12-28） ----------

    @Test public void beforeDayStartOnlyWhenCalendarAhead() {
        assertTrue(TodayScope.beforeDayStart("2026-12-28", "2026-12-27"));  // 0:15，逻辑日未换
        assertFalse(TodayScope.beforeDayStart("2026-12-28", "2026-12-28")); // 4 点后
        assertFalse(TodayScope.beforeDayStart(null, "2026-12-28"));
        assertFalse(TodayScope.beforeDayStart("2026-12-28", null));
    }
}
