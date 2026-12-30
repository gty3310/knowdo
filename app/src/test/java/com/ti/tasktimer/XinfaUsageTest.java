package com.ti.tasktimer;

import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class XinfaUsageTest {

    private static XinfaUsage.Sum used(double usd, long web) {
        XinfaUsage.Sum s = new XinfaUsage.Sum();
        s.usd = usd;
        s.web = web;
        return s;
    }

    @Test public void readsCostFromTheLastChunk() throws Exception {
        XinfaUsage.Sum s = XinfaUsage.usageIn(new JSONObject("{\"choices\":[],\"usage\":{\"prompt_tokens\":30,"
                + "\"completion_tokens\":12,\"total_tokens\":42,\"cost\":0.00031}}"));
        assertEquals(0.00031, s.usd, 1e-9);
        assertTrue(XinfaUsage.usageIn(new JSONObject("{\"usage\":{\"total_tokens\":42}}")).empty());
        assertNull(XinfaUsage.usageIn(new JSONObject("{\"choices\":[{\"delta\":{}}]}")));
        assertNull(XinfaUsage.usageIn(new JSONObject("{\"usage\":null}")));
    }

    @Test public void eachDeviceAddsToItsOwnCellAndTheTotalIsTheSum() {
        Map<String, Object> cells = new HashMap<>();
        cells.put("d_a", XinfaUsage.added(XinfaUsage.added(null, "night", used(0.01, 0)),
                "night", used(0.002, 1)));
        cells.put("d_b", XinfaUsage.added(null, "night", used(0, 2)));
        cells.put("d_c", XinfaUsage.added("broken", "distract_shadow", used(0.003, 0)));
        XinfaUsage.Sum night = XinfaUsage.total(cells, "night");
        assertEquals(0.012, night.usd, 1e-9);
        assertEquals(3, night.web);
        assertEquals(0.003, XinfaUsage.total(cells, "distract").usd, 1e-9);
        assertTrue(XinfaUsage.total(cells, "other").empty());
    }

    @Test public void chineseShowsYuanAndEnglishDollars() {
        assertEquals("$0", XinfaUsage.money(0, true));
        assertEquals("¥0", XinfaUsage.money(0, false));
        assertEquals("<$0.0001", XinfaUsage.money(0.00001, true));
        assertEquals("$0.0003", XinfaUsage.money(0.0003, true));
        assertEquals("¥0.0020", XinfaUsage.money(0.0003, false));
        assertEquals("$2.00", XinfaUsage.money(2, true));
        assertEquals("¥13.26", XinfaUsage.money(2, false));
    }

    @Test public void countsAndSwitchFollowTheAccount() {
        assertTrue(SettingsSync.known("xinfa_usage/d_some-device"));
        assertTrue(SettingsSync.known("xinfa_prefs/show_usage"));
    }
}
