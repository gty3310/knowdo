package com.ti.tasktimer.engine.block;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PrincipleRemindTest {

    private static XinfaSpec made() throws Exception {
        return XinfaSpec.parse(PrincipleRemind.make("u1", "p-1", "每天早上，先静心", "一起床先静心", "06:30", "记下了"));
    }

    private static SpecValidator.Result check(XinfaSpec s) {
        return new SpecValidator(BlockRegistry.standard(), Integer.MAX_VALUE).validate(s);
    }

    @Test
    public void madeSpecPassesValidationAndRemembersItsText() throws Exception {
        XinfaSpec s = made();
        assertTrue(String.valueOf(check(s).issues), check(s).ok());
        assertEquals("p-1", PrincipleRemind.principleOf(s));
        assertEquals("06:30", PrincipleRemind.timeOf(s));
        assertEquals(XinfaSpec.MODE_LIVE, s.mode());
    }

    @Test
    public void timeAndTextCanChange() throws Exception {
        XinfaSpec s = XinfaSpec.parse(PrincipleRemind.withTime(made(), "21:00"));
        s = XinfaSpec.parse(PrincipleRemind.withText(s, "早起静一静", "站桩十分钟"));
        assertTrue(check(s).ok());
        assertEquals("21:00", PrincipleRemind.timeOf(s));
        assertEquals("站桩十分钟", s.body());
        assertTrue(s.toJson().contains("\"title\":\"早起静一静\""));
    }

    @Test
    public void longNameStillFitsTheCardTitle() throws Exception {
        String name = "这是一句很长很长很长很长很长很长很长很长的心法标题";
        XinfaSpec s = XinfaSpec.parse(PrincipleRemind.make("u2", "p-2", name, name, "08:00", "好"));
        assertTrue(String.valueOf(check(s).issues), check(s).ok());
        assertEquals(name, s.name());
    }

    @Test
    public void copyAndMarketDoNotCarryTheLink() throws Exception {
        XinfaSpec copy = XinfaSpec.parse(BuiltinSpecs.copyOf(made(), "u3", "副本"));
        assertEquals("", PrincipleRemind.principleOf(copy));
        assertFalse(MarketSpec.publicJson(made(), BlockRegistry.standard()).contains("p-1"));
    }

    @Test
    public void changedShapeHasNoSimpleTime() throws Exception {
        String json = PrincipleRemind.make("u4", "p-4", "a", "b", "08:00", "好")
                .replace("trigger.daily", "trigger.manual");
        assertNull(PrincipleRemind.timeOf(XinfaSpec.parse(json)));
    }
}
