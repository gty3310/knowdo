package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

/** 4d 后半：旁听原功能的触发、读 DayAccount / 视频号状态的条件、九块读数据（11.16、11.18）。 */
public class MoreLookBlocksTest {

    private static final BlockRegistry REG = BlockRegistry.standard();
    private static final SpecValidator V = new SpecValidator(REG, Integer.MAX_VALUE);

    private static final String[] TRIGGERS = {"trigger.wechat_feed", "trigger.new_video", "trigger.task_extend",
            "trigger.task_switch", "trigger.pause_over", "trigger.idle", "trigger.drift", "trigger.grace_end"};
    private static final String[] DATA = {"data.habit", "data.tasks", "data.diary", "data.score", "data.usage",
            "data.sleep", "data.steps", "data.heart", "data.calendar"};

    private static JSONObject spec(String trigger, JSONArray steps) throws Exception {
        JSONObject o = new JSONObject(BuiltinSpecs.blank("x", "x")).put("mode", "live");
        o.put("triggers", new JSONArray().put(new JSONObject().put("id", "t1").put("b", trigger)));
        o.put("steps", steps);
        return o;
    }

    @Test public void eachNewTriggerMakesAValidRule() throws Exception {
        for (String t : TRIGGERS) {
            assertEquals(t, BlockDef.Role.TRIGGER, REG.get(t).role);
            assertEquals(t, 186, REG.get(t).since);
            JSONObject o = spec(t, new JSONArray().put(new JSONObject().put("id", "s1").put("b", "ui.card")));
            SpecValidator.Result r = V.validate(XinfaSpec.parse(o.toString()));
            assertTrue(t + " " + r, r.ok());
        }
    }

    @Test public void judgedResultsNeedTheFeatureThatJudgesThem() {
        // 换没换视频、只是想看看几次、是不是朋友发来的：都是「一次只看一个」判的（11.16 旁听已判出的结果）
        assertEquals("one_video", REG.get("trigger.new_video").permission);
        assertEquals("one_video", REG.get("cond.just_looking").permission);
        assertEquals("one_video", REG.get("cond.shared_video").permission);
        // 进出视频号只要无障碍：「一次只看一个」关着也能知道
        assertEquals("accessibility", REG.get("trigger.wechat_feed").permission);
        assertEquals("idle_nag", REG.get("trigger.idle").permission);
        assertNull(REG.get("trigger.task_switch").permission);
    }

    @Test public void everyDataBlockSaysWhetherThereIsARecord() {
        for (String b : DATA) {
            BlockDef d = REG.get(b);
            assertEquals(b, BlockDef.Category.READ, d.category);
            assertEquals(b, BlockDef.Effect.NONE, d.effect);
            boolean has = false;
            for (Output o : d.outputs()) if ("has".equals(o.name) && o.type == Output.Type.BOOL) has = true;
            assertTrue(b, has);
        }
    }

    @Test public void onlyCalendarTitlesAreOutsideContent() {
        for (String b : DATA) assertEquals(b, "data.calendar".equals(b), REG.get(b).untrusted);
    }

    @Test public void calendarTitlesCannotDriveATask() throws Exception {
        JSONArray steps = new JSONArray()
                .put(new JSONObject().put("id", "s1").put("b", "data.calendar"))
                .put(new JSONObject().put("id", "s2").put("b", "flow.if")
                        .put("when", new JSONObject().put("ref", "s1.has").put("op", "==").put("value", true))
                        .put("then", new JSONArray().put(new JSONObject().put("id", "s3").put("b", "task.create"))));
        SpecValidator.Result r = V.validate(XinfaSpec.parse(spec("trigger.daily", steps).toString()));
        assertTrue(r.toString(), r.has(SpecValidator.Code.UNTRUSTED_DRIVES_ACTION));
        // 中间隔一次用户自己的回答就可信
        JSONArray again = new JSONArray().put(steps.get(0)).put(new JSONObject().put("id", "s9").put("b", "ui.options"))
                .put(new JSONObject().put("id", "s2").put("b", "flow.if")
                        .put("when", new JSONObject().put("ref", "s1.has").put("op", "==").put("value", true))
                        .put("then", new JSONArray().put(new JSONObject().put("id", "s3").put("b", "phone.notify"))));
        assertFalse(V.validate(XinfaSpec.parse(spec("trigger.daily", again).toString()))
                .has(SpecValidator.Code.UNTRUSTED_DRIVES_ACTION));
    }

    private static JSONObject gcal() throws Exception {
        return new JSONObject().put("date", "2026-12-30").put("events", new JSONArray()
                .put(new JSONObject().put("title", "晚课 张老师").put("start", "19:00"))
                .put(new JSONObject().put("title", "午饭").put("start", "12:00"))
                .put(new JSONObject().put("title", "早课").put("start", "08:00").put("end", "09:00"))
                .put(new JSONObject().put("title", "全天").put("allDay", true).put("start", "00:00")));
    }

    @Test public void calendarRemainingKeepsNoCacheApartFromNothingLeft() throws Exception {
        assertNull(CalendarMatch.remaining(null, "2026-12-30", 600, ""));
        assertNull(CalendarMatch.remaining(gcal(), "2026-12-31", 600, "")); // 缓存是别的日子：没有记录
        List<CalendarMatch.Hit> left = CalendarMatch.remaining(gcal(), "2026-12-30", 10 * 60, "");
        assertEquals(2, left.size()); // 早课已经开始、全天不算
        assertEquals("午饭", left.get(0).title);
        assertEquals(12 * 60, left.get(0).startMin);
        assertEquals("晚课 张老师", CalendarMatch.remaining(gcal(), "2026-12-30", 600, "张老师").get(0).title);
        assertTrue(CalendarMatch.remaining(gcal(), "2026-12-30", 20 * 60, "").isEmpty()); // 今天没了：空表，不是没有记录
    }

    @Test public void graceEndChoicesAreNamed() {
        Param p = REG.get("trigger.grace_end").param("acted");
        assertNull(p.check("any"));
        assertNull(p.check("stayed"));
        assertNotNull(p.check("left"));
    }
}
