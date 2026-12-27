package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.junit.Test;

public class ParamTest {

    @Test public void numbers() {
        Param p = Param.minutes("m", "", "", 10, 1, 720, 1);
        assertNull(p.check(10));
        assertNull(p.check(10L));
        assertNull(p.check(10.0));
        assertNotNull(p.check(10.5));
        assertNotNull(p.check(0));
        assertNotNull(p.check(721));
        assertNotNull(p.check("10"));
        assertNotNull(p.check(null));
        assertEquals("10 分钟", p.display(null, false));
        assertEquals("2 小时", p.display(120, false));
        assertEquals("1 h 5 min", p.display(65, true));
    }

    @Test public void times() {
        Param p = Param.time("t", "", "", "22:00");
        assertNull(p.check("00:00"));
        assertNull(p.check("23:59"));
        assertNotNull(p.check("24:00"));
        assertNotNull(p.check("7:00"));
        assertNotNull(p.check(700));
    }

    @Test public void weekdays() {
        Param p = Param.weekdays("d", "", "", "1234567");
        assertNull(p.check("135"));
        assertNotNull(p.check("118"));
        assertNotNull(p.check("11"));
        assertNotNull(p.check(""));
        assertEquals("每天", p.display(null, false));
        assertEquals("周六、周日", p.display("67", false));
        assertEquals("周一、周三", p.display("31", false));
        assertEquals("weekdays", p.display("54321", true));
    }

    @Test public void choicesTextAndVars() {
        Param c = Param.choice("c", "", "", "a", new String[][] {{"a", "甲", "A"}, {"b", "乙", "B"}});
        assertNull(c.check("b"));
        assertNotNull(c.check("z"));
        assertEquals("乙", c.display("b", false));
        Param t = Param.text("t", "", "", "", 1, 3);
        assertNull(t.check("一二三"));
        assertNotNull(t.check("一二三四"));
        assertNotNull(t.check(""));
        Param v = Param.var("v", "", "", "次数");
        assertNull(v.check("分神次数"));
        assertNotNull(v.check("a.b"));
        assertNotNull(v.check("{x}"));
        assertNotNull(v.check("  "));
        assertNull(Param.bool("b", "", "", true).check(false));
        assertNotNull(Param.bool("b", "", "", true).check("true"));
    }
}
