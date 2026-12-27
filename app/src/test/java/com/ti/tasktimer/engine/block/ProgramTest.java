package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class ProgramTest {

    @Test public void compilesIfElse() throws Exception {
        Program p = Program.compile(XinfaSpec.parse(Fixtures.BEDTIME));
        // s1 s2 s3 IF(s4) s5 JUMP s6
        assertEquals(7, p.size());
        assertEquals(Program.Op.IF, p.at(3).op);
        assertEquals(6, p.at(3).target);
        assertEquals(Program.Op.JUMP, p.at(5).op);
        assertEquals(7, p.at(5).target);
        assertEquals(6, p.indexOf("s6"));
        assertTrue(p.at(2).feedsIf);   // s3 被 s4 引用
        assertFalse(p.at(0).feedsIf);
    }

    @Test public void ifWithoutElse() throws Exception {
        XinfaSpec s = XinfaSpec.parse("{\"steps\":[{\"id\":\"a\",\"b\":\"ui.options\"},"
                + "{\"id\":\"i\",\"b\":\"flow.if\",\"when\":{\"ref\":\"a.choice\",\"op\":\"==\",\"value\":1},"
                + "\"then\":[{\"id\":\"b\",\"b\":\"phone.vibrate\"}]},{\"id\":\"c\",\"b\":\"phone.vibrate\"}]}");
        Program p = Program.compile(s);
        assertEquals(4, p.size());
        assertEquals(3, p.at(1).target);
    }

    @Test public void testsConditions() throws Exception {
        JSONObject out = new JSONObject().put("a.ok", true).put("a.n", 3).put("a.t", "22:30").put("a.s", "x");
        assertTrue(Program.test(new JSONObject("{\"ref\":\"a.ok\",\"op\":\"==\",\"value\":true}"), out));
        assertFalse(Program.test(new JSONObject("{\"ref\":\"a.ok\",\"op\":\"!=\",\"value\":true}"), out));
        assertTrue(Program.test(new JSONObject("{\"ref\":\"a.n\",\"op\":\">=\",\"value\":3}"), out));
        assertFalse(Program.test(new JSONObject("{\"ref\":\"a.n\",\"op\":\"<\",\"value\":3}"), out));
        assertTrue(Program.test(new JSONObject("{\"ref\":\"a.t\",\"op\":\"<\",\"value\":\"23:00\"}"), out));
        assertTrue(Program.test(new JSONObject("{\"ref\":\"a.s\",\"op\":\"==\",\"value\":\"x\"}"), out));
        assertFalse(Program.test(new JSONObject("{\"ref\":\"a.missing\",\"op\":\"==\",\"value\":true}"), out));
        assertFalse(Program.test(null, out));
    }

    @Test public void fillsRefsOnce() throws Exception {
        JSONObject out = new JSONObject().put("s3.say", "{s3.say}好").put("s2.text", "急事");
        assertEquals("AI 说：{s3.say}好；你写：急事；{s9.x}",
                Program.fillRefs("AI 说：{s3.say}；你写：{s2.text}；{s9.x}", out));
    }
}
