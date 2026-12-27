package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class XinfaSpecTest {

    @Test public void readsFields() throws Exception {
        XinfaSpec s = XinfaSpec.parse(Fixtures.BEDTIME);
        assertEquals(1, s.v());
        assertEquals("bedtime", s.id());
        assertEquals("到点睡觉", s.name());
        assertEquals("live", s.mode());
        assertEquals(7, s.rev());
        assertEquals(3, s.maxPerDay());
        assertEquals(0, s.cooldownMin());
        assertEquals("window", s.lockWhile());
        assertEquals(1, s.triggers().size());
        assertEquals("trigger.window", s.triggers().get(0).block());
        assertEquals("23:00", s.triggers().get(0).param("from"));
        assertEquals(4, s.steps().size());
        SpecStep iff = s.steps().get(3);
        assertEquals(1, iff.thenSteps().size());
        assertEquals(1, iff.elseSteps().size());
        assertEquals("s3.ok", iff.when().getString("ref"));
        assertEquals("该睡了", s.steps().get(1).text("title"));
        assertNull(s.steps().get(1).text("nope"));
        assertEquals("急事才算过关", s.steps().get(2).prompt());
        assertNull(s.steps().get(0).prompt());
    }

    @Test public void allStepsInExecutionOrder() throws Exception {
        XinfaSpec s = XinfaSpec.parse(Fixtures.BEDTIME);
        StringBuilder b = new StringBuilder();
        for (SpecStep x : s.allSteps()) b.append(x.id()).append(' ');
        assertEquals("s1 s2 s3 s4 s5 s6 ", b.toString());
    }

    @Test public void roundTripKeepsUnknownFields() throws Exception {
        JSONObject o = new JSONObject(Fixtures.BEDTIME);
        o.put("future_field", new JSONObject().put("x", 1));
        o.getJSONArray("steps").getJSONObject(0).put("future_step_field", "keep me");
        o.getJSONArray("steps").getJSONObject(0).getJSONObject("p").put("future_param", 5);
        XinfaSpec s = XinfaSpec.parse(o.toString());
        JSONObject back = new JSONObject(s.toJson());
        assertEquals(1, back.getJSONObject("future_field").getInt("x"));
        assertEquals("keep me", back.getJSONArray("steps").getJSONObject(0).getString("future_step_field"));
        assertEquals(5, back.getJSONArray("steps").getJSONObject(0).getJSONObject("p").getInt("future_param"));
        // 再读一遍，结果一样
        assertEquals(back.toString(), new JSONObject(XinfaSpec.parse(s.toJson()).toJson()).toString());
    }

    @Test public void missingPartsUseDefaults() throws Exception {
        XinfaSpec s = XinfaSpec.parse("{}");
        assertEquals(0, s.v());
        assertEquals("", s.id());
        assertEquals(XinfaSpec.MODE_DRAFT, s.mode());
        assertTrue(s.triggers().isEmpty());
        assertTrue(s.steps().isEmpty());
        assertEquals(0, s.maxPerDay());
    }

    @Test public void brokenStructureThrows() {
        String[] bad = {
                null,
                "not json",
                "{\"steps\":{}}",
                "{\"triggers\":\"x\"}",
                "{\"steps\":[1]}",
                "{\"steps\":[{\"id\":\"a\",\"then\":{}}]}",
        };
        for (String b : bad) {
            try {
                XinfaSpec.parse(b);
                fail("should throw: " + b);
            } catch (SpecException expected) {
                // ok
            }
        }
    }

    @Test public void withParamEditsTriggersAndBranches() throws Exception {
        XinfaSpec s = XinfaSpec.parse(Fixtures.BEDTIME);
        XinfaSpec a = XinfaSpec.parse(s.withParam("t1", "from", "22:30"));
        assertEquals("22:30", a.triggers().get(0).param("from"));
        assertEquals(8, a.rev());
        XinfaSpec b = XinfaSpec.parse(s.withParam("s6", "minutes", 45));
        assertEquals(45, b.steps().get(3).elseSteps().get(0).param("minutes"));
        XinfaSpec c = XinfaSpec.parse(s.withParam("s2", "min_chars", 8)); // 原来没有 p 也能加
        assertEquals(8, c.steps().get(1).param("min_chars"));
        assertEquals(7, s.rev()); // 原对象不动
        try {
            s.withParam("s99", "x", 1);
            fail();
        } catch (SpecException expected) {
            // ok
        }
        XinfaSpec m = XinfaSpec.parse(s.with("mode", "off"));
        assertEquals("off", m.mode());
        assertEquals(8, m.rev());
    }

    @Test public void builtinFields() throws Exception {
        XinfaSpec d = XinfaSpec.parse(BuiltinSpecs.template(BuiltinSpecs.DISTRACT_SHADOW, null).toString());
        assertTrue(d.hidden());
        assertTrue(d.hasDrivenBy());
        XinfaSpec p = XinfaSpec.parse(BuiltinSpecs.template(BuiltinSpecs.PRECLASS, "正文")
                .put(BuiltinSpecs.FIELD_TRIGGER_NOTE, "每次上课前").toString());
        assertFalse(p.hidden());
        assertFalse(p.hasDrivenBy());
        assertEquals("每次上课前", p.triggerNote());
        assertEquals("正文", p.body());
    }
}
