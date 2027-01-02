package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class TestPlanTest {

    @Test
    public void cloudResultsFillGapsButKeepLocal() throws Exception {
        JSONObject local = new JSONObject("{\"a\":{\"status\":\"pass\",\"note\":\"\"}}");
        JSONArray cloud = new JSONArray("[{\"item_id\":\"a\",\"status\":\"fail\",\"note\":\"x\"},"
                + "{\"item_id\":\"b\",\"status\":\"fail\",\"note\":null}]");
        TestPlan.mergeCloud(local, cloud);
        assertEquals("pass", local.getJSONObject("a").getString("status"));
        assertEquals("fail", local.getJSONObject("b").getString("status"));
        assertEquals("", local.getJSONObject("b").getString("note"));
    }

    @Test
    public void versionLabel() {
        assertEquals("2.33.0", TestPlan.label("2.33.0", 187));
        assertEquals("2.32.0", TestPlan.label(null, 186));
        assertEquals("2.24.0", TestPlan.label("", 176));
        assertEquals("#200", TestPlan.label(null, 200));
    }
}
