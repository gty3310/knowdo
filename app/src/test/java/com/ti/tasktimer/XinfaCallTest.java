package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class XinfaCallTest {

    private static JSONObject extend(long ts) throws Exception {
        return new JSONObject().put("subject_type", "task").put("subject_id", "a").put("kind", "extend")
                .put("value", "add_sec=600;n=1;day=2026-12-30").put("tsMs", ts);
    }

    private static JSONObject drift(long ts) throws Exception {
        return new JSONObject().put("taskId", "a").put("ts", ts);
    }

    @Test public void onlyDriftsAfterTheNthExtensionCount() throws Exception {
        JSONArray events = new JSONArray().put(extend(100)).put(extend(200));
        JSONArray guard = new JSONArray().put(drift(150)).put(drift(210)).put(drift(220))
                .put(drift(230).put("note", true)).put(drift(240).put("overturned", true));
        assertFalse(XinfaCall.extendThenDrift(events, guard, "a", "2026-12-30", 2, 3));
        guard.put(drift(250));
        assertTrue(XinfaCall.extendThenDrift(events, guard, "a", "2026-12-30", 2, 3));
        assertFalse(XinfaCall.extendThenDrift(events, guard, "a", "2026-12-30", 3, 3));
        assertFalse(XinfaCall.extendThenDrift(events, guard, "a", "2026-12-31", 2, 3));
        assertFalse(XinfaCall.extendThenDrift(events, guard, "b", "2026-12-30", 2, 3));
    }

    @Test public void classAndCompanyNamesNeverRing() {
        assertTrue(XinfaCall.obviouslyNotAlone("下午上课"));
        assertTrue(XinfaCall.obviouslyNotAlone("Team Meeting"));
        assertFalse(XinfaCall.obviouslyNotAlone("改知行的代码"));
    }

    @Test public void countsAddUpAcrossDevicesAndResetEachDay() {
        String a = XinfaCall.added(null, "2026-12-30", "u1");
        a = XinfaCall.added(a, "2026-12-30", "u1");
        String b = XinfaCall.added(null, "2026-12-30", "u1");
        Map<String, Object> cells = new HashMap<>();
        cells.put("d_a", a);
        cells.put("d_b", b);
        assertEquals(3, XinfaCall.total(cells, "2026-12-30", "u1"));
        assertEquals(0, XinfaCall.total(cells, "2026-12-30", "u2"));
        assertEquals(0, XinfaCall.total(cells, "2026-12-31", "u1"));
        assertEquals(1, XinfaCall.total(java.util.Collections.singletonMap(
                "d_a", XinfaCall.added(a, "2026-12-31", "u1")), "2026-12-31", "u1"));
    }
}
