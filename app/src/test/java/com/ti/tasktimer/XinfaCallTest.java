package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class XinfaCallTest {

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
