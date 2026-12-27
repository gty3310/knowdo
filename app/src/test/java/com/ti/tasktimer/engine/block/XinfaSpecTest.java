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
}
