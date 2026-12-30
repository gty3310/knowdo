package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** 4d 的新积木：每周几、正在上课、并且 / 或者（11.16、11.18）。 */
public class LookBlocksTest {

    private static final TimeZone TZ = TimeZone.getTimeZone("Asia/Shanghai");
    private static final BlockRegistry REG = BlockRegistry.standard();
    private static final SpecValidator V = new SpecValidator(REG, Integer.MAX_VALUE);

    private static long at(int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(TZ);
        c.clear();
        c.set(y, mo - 1, d, h, mi);
        return c.getTimeInMillis();
    }

    // ---------------- 每周几 ----------------

    @Test public void weeklyPicksTheNextMatchingDay() {
        long tueNoon = at(2026, 12, 29, 12, 0); // 2026-12-29 是周二
        assertEquals(at(2027, 1, 3, 20, 0), Schedule.nextWeekly("7", "20:00", tueNoon, TZ)); // 下一个周日
        assertEquals(at(2026, 12, 29, 20, 0), Schedule.nextWeekly("2", "20:00", tueNoon, TZ)); // 今天还没到点
        assertEquals(at(2027, 1, 5, 8, 0), Schedule.nextWeekly("2", "08:00", tueNoon, TZ)); // 今天过了：下周二
        assertEquals(at(2026, 12, 30, 9, 0), Schedule.nextWeekly("135", "09:00", tueNoon, TZ));
        assertEquals(-1, Schedule.nextWeekly("", "09:00", tueNoon, TZ));
        assertEquals(-1, Schedule.nextWeekly("7", "25:00", tueNoon, TZ));
    }

    // ---------------- 正在上课 ----------------

    private static JSONObject gcal() throws Exception {
        return new JSONObject().put("date", "2026-12-29").put("events", new JSONArray()
                .put(new JSONObject().put("title", "张老师 国学").put("start", "09:00").put("end", "10:30"))
                .put(new JSONObject().put("title", "午饭").put("start", "12:00"))
                .put(new JSONObject().put("title", "全天").put("allDay", true).put("start", "00:00")));
    }

    @Test public void inClassLooksAtEventsInProgress() throws Exception {
        assertTrue(CalendarMatch.inProgress(gcal(), "2026-12-29", 9 * 60 + 30, "张老师"));
        assertFalse(CalendarMatch.inProgress(gcal(), "2026-12-29", 10 * 60 + 30, "张老师")); // 结束那一刻不算
        assertFalse(CalendarMatch.inProgress(gcal(), "2026-12-29", 9 * 60 + 30, "数学"));
        assertTrue(CalendarMatch.inProgress(gcal(), "2026-12-29", 12 * 60 + 59, "")); // 没写结束：按 60 分钟算
        assertFalse(CalendarMatch.inProgress(gcal(), "2026-12-29", 13 * 60, ""));
        assertFalse(CalendarMatch.inProgress(gcal(), "2026-12-29", 15 * 60, "")); // 全天事件不算
        assertFalse(CalendarMatch.inProgress(gcal(), "2026-12-30", 9 * 60 + 30, "")); // 缓存不是今天
        assertFalse(CalendarMatch.inProgress(null, "2026-12-29", 9 * 60 + 30, ""));
    }

    // ---------------- 并且 / 或者 ----------------

    /** 时段 → 正在用（s1）→ 正在计时（s2）→ 并且（s3: s1 成立且 s2 不成立）→ 大窗（s4）。 */
    private static String logicSpec(String how, JSONArray conds) throws Exception {
        JSONObject o = new JSONObject(BuiltinSpecs.blank("u1", "x"));
        o.put("triggers", new JSONArray().put(new JSONObject().put("id", "t1").put("b", "trigger.window")));
        JSONObject logic = new JSONObject().put("id", "s3").put("b", "flow.logic").put("conds", conds);
        if (how != null) logic.put("p", new JSONObject().put("how", how));
        o.put("steps", new JSONArray()
                .put(new JSONObject().put("id", "s1").put("b", "cond.using_class"))
                .put(new JSONObject().put("id", "s2").put("b", "cond.timer_running"))
                .put(logic)
                .put(new JSONObject().put("id", "s4").put("b", "ui.card")));
        return o.toString();
    }

    private static JSONObject cond(String ref, Object value) throws Exception {
        return new JSONObject().put("ref", ref).put("op", "==").put("value", value);
    }

    private static JSONArray conds(JSONObject... cs) {
        JSONArray a = new JSONArray();
        for (JSONObject c : cs) a.put(c);
        return a;
    }

    @Test public void logicValidates() throws Exception {
        String good = logicSpec(null, conds(cond("s1.ok", true), cond("s2.ok", false)));
        assertTrue(V.validate(XinfaSpec.parse(good)).issues.toString(), V.validate(XinfaSpec.parse(good)).ok());
        // 没有条件、引用后面的、引用不存在的、类型对不上、超过 5 个：都不过
        assertTrue(V.validate(XinfaSpec.parse(logicSpec(null, conds()))).has(SpecValidator.Code.BAD_WHEN));
        assertFalse(V.validate(XinfaSpec.parse(logicSpec(null, conds(cond("s4.ok", true))))).ok());
        assertFalse(V.validate(XinfaSpec.parse(logicSpec(null, conds(cond("nope.ok", true))))).ok());
        assertFalse(V.validate(XinfaSpec.parse(logicSpec(null, conds(cond("s1.ok", 3))))).ok());
        JSONArray six = new JSONArray();
        for (int i = 0; i < 6; i++) six.put(cond("s1.ok", true));
        assertTrue(V.validate(XinfaSpec.parse(logicSpec(null, six))).has(SpecValidator.Code.BAD_WHEN));
        // conds 只许写在「并且 / 或者」上
        JSONObject o = new JSONObject(good);
        o.getJSONArray("steps").getJSONObject(3).put("conds", conds(cond("s1.ok", true)));
        assertTrue(V.validate(XinfaSpec.parse(o.toString())).has(SpecValidator.Code.BAD_FIELD));
        o = new JSONObject(good);
        o.getJSONArray("steps").getJSONObject(2).put("conds", "s1.ok");
        assertTrue(V.validate(XinfaSpec.parse(o.toString())).has(SpecValidator.Code.BAD_FIELD));
    }

    /** 被「并且 / 或者」引用的条件不成立也不停（交给它判）；它自己没被「如果」引用，不成立就停。 */
    @Test public void referencedConditionsFeedTheLogic() throws Exception {
        Program p = Program.compile(XinfaSpec.parse(logicSpec(null, conds(cond("s1.ok", true), cond("s2.ok", false)))));
        assertTrue(p.at(p.indexOf("s1")).feedsIf);
        assertTrue(p.at(p.indexOf("s2")).feedsIf);
        assertFalse(p.at(p.indexOf("s3")).feedsIf);
    }

    @Test public void testAllAndAny() throws Exception {
        JSONObject out = new JSONObject().put("s1.ok", true).put("s2.ok", true).put("s5.n", 3);
        List<JSONObject> both = java.util.Arrays.asList(cond("s1.ok", true), cond("s2.ok", false));
        assertFalse(Program.testAll(both, true, out));
        assertTrue(Program.testAll(both, false, out));
        JSONObject n = new JSONObject().put("ref", "s5.n").put("op", "<=").put("value", 3);
        assertTrue(Program.testAll(java.util.Arrays.asList(cond("s1.ok", true), n), true, out));
        assertFalse(Program.testAll(java.util.Collections.<JSONObject>emptyList(), true, out));
        assertFalse(Program.testAll(java.util.Arrays.asList(cond("missing.ok", true)), false, out)); // 取不到当不成立
    }

    @Test public void readbackSaysAllOrAny() throws Exception {
        SpecReadback rb = new SpecReadback(REG, false);
        XinfaSpec all = XinfaSpec.parse(logicSpec(null, conds(cond("s1.ok", true), cond("s2.ok", false))));
        String line = rb.step(SpecScope.find(all, "s3"), all);
        assertTrue(line, line.startsWith("都成立："));
        assertTrue(line, line.contains("「正在用某类软件」成立"));
        assertTrue(line, line.contains("「正在计时做事」没有成立"));
        XinfaSpec any = XinfaSpec.parse(logicSpec("any", conds(cond("s1.ok", true))));
        assertTrue(rb.step(SpecScope.find(any, "s3"), any).startsWith("任一成立："));
        assertTrue(rb.text(any).contains("任一成立"));
    }

    /** 复制一段时，复制品里互相的引用跟着换（conds 里的也换），指向外面的不动。 */
    @Test public void duplicateRemapsCondRefs() throws Exception {
        SpecEdit e = new SpecEdit(logicSpec(null, conds(cond("s1.ok", true))));
        String copy = e.duplicate("s3");
        XinfaSpec s = XinfaSpec.parse(e.json());
        assertEquals("s1.ok", SpecScope.find(s, copy).conds().get(0).optString("ref"));
        e.setConds(copy, null);
        assertTrue(SpecScope.find(XinfaSpec.parse(e.json()), copy).conds().isEmpty());
        assertTrue(e.undo());
        assertEquals(1, SpecScope.find(XinfaSpec.parse(e.json()), copy).conds().size());
    }

    /** 改了 conds 算影响执行（被引用的那块的文字也算）：生效中的心法改条件要过门。 */
    @Test public void condsCountAsExecution() throws Exception {
        String a = logicSpec(null, conds(cond("s1.ok", true)));
        String b = logicSpec(null, conds(cond("s1.ok", false)));
        assertTrue(new SpecDiff(REG, x -> null).executionChanged(XinfaSpec.parse(a), XinfaSpec.parse(b)));
        assertFalse(new SpecDiff(REG, x -> null).executionChanged(XinfaSpec.parse(a), XinfaSpec.parse(a)));
    }

    @Test public void cannotPlaceLogicWithNothingBefore() throws Exception {
        XinfaSpec s = XinfaSpec.parse(BuiltinSpecs.blank("u1", "x"));
        assertEquals(SpecScope.Problem.NOTHING_TO_TEST,
                SpecScope.placeProblem(REG, s, SpecEdit.Pos.top("steps", 0), REG.get("flow.logic")));
    }

    @Test public void weeklyCatchUpLooksBack() {
        long tueNoon = at(2026, 12, 29, 12, 0);
        assertEquals(at(2026, 12, 29, 11, 50), Schedule.prevWeekly("2", "11:50", tueNoon, TZ)); // 今天刚过点
        assertEquals(at(2026, 12, 27, 20, 0), Schedule.prevWeekly("7", "20:00", tueNoon, TZ)); // 上个周日
        assertEquals(at(2026, 12, 22, 13, 0), Schedule.prevWeekly("2", "13:00", tueNoon, TZ)); // 今天还没到：上周二
        assertEquals(tueNoon, Schedule.prevWeekly("2", "12:00", tueNoon, TZ));
        assertEquals(-1, Schedule.prevWeekly("", "12:00", tueNoon, TZ));
    }

    /** _ 开头的名字是引擎自己用的：计数、存数、读数都不许用（#46 复查）。 */
    @Test public void internalVarNamesAreRejected() {
        for (String b : new String[] {"write.count", "data.vars"}) {
            assertNotNull(b, REG.get(b).param("name").check("_acted_at"));
            assertNotNull(b, REG.get(b).param("name").check(" _x"));
            assertNull(b, REG.get(b).param("name").check("次数_1"));
        }
    }

    @Test public void firstUnlockNeedsTheFloatWindow() {
        assertEquals("float_window", REG.get("trigger.first_unlock").permission);
    }
}
