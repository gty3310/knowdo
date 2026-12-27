package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

public class ScheduleTest {

    private static final TimeZone TZ = TimeZone.getTimeZone("Asia/Shanghai");

    /** 2026-12-27（周日）hh:mm 的时刻。 */
    private static long t(int h, int m) {
        Calendar c = Calendar.getInstance(TZ);
        c.clear();
        c.set(2026, Calendar.DECEMBER, 27, h, m, 0);
        return c.getTimeInMillis();
    }

    @Test public void daily() {
        assertEquals(t(22, 0), Schedule.nextDaily("22:00", t(21, 59), TZ));
        assertEquals(t(22, 0) + 86_400_000L, Schedule.nextDaily("22:00", t(22, 0), TZ));
        assertEquals(-1, Schedule.nextDaily("25:00", t(1, 0), TZ));
    }

    @Test public void everyAlignedToMidnight() {
        assertEquals(t(10, 30), Schedule.nextEvery(30, t(10, 1), TZ));
        assertEquals(t(11, 0), Schedule.nextEvery(30, t(10, 30), TZ));
        // 跨零点：不超过下一个零点
        assertEquals(t(0, 0) + 86_400_000L, Schedule.nextEvery(45, t(23, 50), TZ));
    }

    @Test public void windows() {
        assertTrue(Schedule.inWindow("23:00", "06:00", t(23, 30), TZ));
        assertTrue(Schedule.inWindow("23:00", "06:00", t(5, 59), TZ));
        assertFalse(Schedule.inWindow("23:00", "06:00", t(6, 0), TZ));
        assertTrue(Schedule.inWindow("06:00", "23:00", t(12, 0), TZ));
        assertFalse(Schedule.inWindow("06:00", "23:00", t(23, 0), TZ));
        assertFalse(Schedule.inWindow("06:00", "06:00", t(12, 0), TZ));
        assertEquals(t(23, 0) - 86_400_000L, Schedule.windowStart("23:00", "06:00", t(2, 0), TZ));
        assertEquals(t(23, 0), Schedule.windowStart("23:00", "06:00", t(12, 0), TZ));
    }

    @Test public void weekdays() {
        assertEquals(7, Schedule.weekday(t(12, 0), TZ)); // 2026-12-27 是周日
        assertTrue(Schedule.onDay("67", t(12, 0), TZ));
        assertFalse(Schedule.onDay("12345", t(12, 0), TZ));
    }

    @Test public void calendarMatch() throws Exception {
        JSONObject g = new JSONObject("{\"date\":\"2026-12-27\",\"events\":["
                + "{\"title\":\"张老师 · 大学\",\"start\":\"15:00\",\"end\":\"16:30\"},"
                + "{\"title\":\"张老师 早课\",\"start\":\"08:00\",\"end\":\"09:00\"},"
                + "{\"title\":\"张老师 讲座\",\"allDay\":true},"
                + "{\"title\":\"李老师\",\"start\":\"19:00\",\"end\":\"20:00\"},"
                + "{\"title\":\"张老师 晚课\",\"start\":\"14:05\",\"end\":\"15:00\"}]}");
        List<CalendarMatch.Hit> hits = CalendarMatch.upcoming(g, "2026-12-27", 14 * 60, 10, "张老师");
        assertEquals(2, hits.size());
        assertEquals("张老师 晚课", hits.get(0).title);
        assertEquals(13 * 60 + 55, hits.get(0).fireMin); // 已过 → 调用方立刻补弹
        assertEquals("2026-12-27|15:00|张老师 · 大学", hits.get(1).key);
        assertEquals(14 * 60 + 50, hits.get(1).fireMin);
        assertTrue(CalendarMatch.upcoming(g, "2026-12-28", 0, 10, "张老师").isEmpty());
        assertTrue(CalendarMatch.upcoming(g, "2026-12-27", 0, 10, " ").isEmpty());
    }

    @Test public void builtinsValidate() throws Exception {
        SpecValidator v = new SpecValidator(BlockRegistry.standard(), 1000);
        for (String id : BuiltinSpecs.ids()) {
            SpecValidator.Result r = v.validate(XinfaSpec.parse(BuiltinSpecs.template(id, "正文").toString()));
            assertTrue(id + " " + r.issues, r.ok());
        }
        assertEquals("off", BuiltinSpecs.template(BuiltinSpecs.PRECLASS, null).getString("mode"));
        assertEquals("off", BuiltinSpecs.template(BuiltinSpecs.NIGHT, null).getString("mode"));
        assertEquals("shadow", BuiltinSpecs.template(BuiltinSpecs.DISTRACT_SHADOW, null).getString("mode"));
        String p = BuiltinSpecs.fixedChatPrompt(BuiltinSpecs.NIGHT, 3, "「到点睡觉」开着，22:30 会另外问他几点睡。");
        assertTrue(p, p.contains("不会锁软件"));
        assertTrue(p, p.contains("不要问他几点睡"));
        assertFalse(BuiltinSpecs.fixedChatPrompt(BuiltinSpecs.NIGHT, 3, null).contains("不要问他几点睡"));
    }
}
