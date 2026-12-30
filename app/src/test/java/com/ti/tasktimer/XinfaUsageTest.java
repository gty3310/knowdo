package com.ti.tasktimer;

import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class XinfaUsageTest {

    private static XinfaUsage.Sum used(long tokens, double usd, long web) {
        XinfaUsage.Sum s = new XinfaUsage.Sum();
        s.tokens = tokens;
        s.usd = usd;
        s.web = web;
        return s;
    }

    @Test public void readsUsageAndCostFromTheLastChunk() throws Exception {
        XinfaUsage.Sum s = XinfaUsage.usageIn(new JSONObject("{\"choices\":[],\"usage\":{\"prompt_tokens\":30,"
                + "\"completion_tokens\":12,\"total_tokens\":42,\"cost\":0.00031}}"));
        assertEquals(42, s.tokens);
        assertEquals(0.00031, s.usd, 1e-9);
        assertEquals(42, XinfaUsage.usageIn(new JSONObject(
                "{\"usage\":{\"prompt_tokens\":30,\"completion_tokens\":12}}")).tokens);
        assertNull(XinfaUsage.usageIn(new JSONObject("{\"choices\":[{\"delta\":{}}]}")));
        assertNull(XinfaUsage.usageIn(new JSONObject("{\"usage\":null}")));
    }

    @Test public void eachDeviceAddsToItsOwnCellAndTheTotalIsTheSum() {
        Map<String, Object> cells = new HashMap<>();
        cells.put("d_a", XinfaUsage.added(XinfaUsage.added(null, "night", used(10, 0.01, 0)),
                "night", used(5, 0.002, 1)));
        cells.put("d_b", XinfaUsage.added(null, "night", used(7, 0, 2)));
        cells.put("d_c", XinfaUsage.added("broken", "distract_shadow", used(3, 0, 0)));
        XinfaUsage.Sum night = XinfaUsage.total(cells, "night");
        assertEquals(22, night.tokens);
        assertEquals(0.012, night.usd, 1e-9);
        assertEquals(3, night.web);
        assertEquals(3, XinfaUsage.total(cells, "distract").tokens);
        assertTrue(XinfaUsage.total(cells, "other").empty());
    }

    @Test public void moneyShowsSmallAmounts() {
        assertEquals("0", XinfaUsage.money(0));
        assertEquals("<0.0001", XinfaUsage.money(0.00001));
        assertEquals("0.0003", XinfaUsage.money(0.00031));
        assertEquals("2.50", XinfaUsage.money(2.5));
    }

    @Test public void countsAndSwitchFollowTheAccount() {
        assertTrue(SettingsSync.known("xinfa_usage/d_some-device"));
        assertTrue(SettingsSync.known("xinfa_prefs/show_usage"));
    }
}
