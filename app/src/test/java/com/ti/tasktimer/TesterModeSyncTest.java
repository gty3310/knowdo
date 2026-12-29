package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class TesterModeSyncTest {
    @Test public void reinstalledPhoneTakesCloudValue() throws Exception {
        JSONObject cloud = new JSONObject().put("wifi_only", false)
                .put("diag_mode", TesterModeSync.value(true, 100));
        JSONObject merged = TesterModeSync.merge(null, TesterModeSync.from(cloud));
        assertTrue(merged.getBoolean("on"));
        assertNull(TesterModeSync.cloudValue(cloud, false, merged));
    }

    @Test public void newerWinsAndTieKeepsLocal() {
        JSONObject on = TesterModeSync.value(true, 100), offLater = TesterModeSync.value(false, 200);
        assertSame(offLater, TesterModeSync.merge(on, offLater));
        assertSame(offLater, TesterModeSync.merge(offLater, on));
        JSONObject sameTime = TesterModeSync.value(false, 100);
        assertSame(on, TesterModeSync.merge(on, sameTime));
        assertNull(TesterModeSync.merge(null, null));
    }

    @Test public void writeKeepsOtherKeys() throws Exception {
        JSONObject cloud = new JSONObject().put("wifi_only", false).put("other", 1);
        JSONObject out = TesterModeSync.cloudValue(cloud, null, TesterModeSync.value(true, 100));
        assertFalse(out.getBoolean("wifi_only"));
        assertEquals(1, out.getInt("other"));
        assertTrue(out.getJSONObject("diag_mode").getBoolean("on"));
    }

    @Test public void wifiChangeDoesNotDropTesterMode() throws Exception {
        JSONObject cloud = new JSONObject().put("wifi_only", true)
                .put("diag_mode", TesterModeSync.value(true, 100));
        JSONObject out = TesterModeSync.cloudValue(cloud, false, null);
        assertFalse(out.getBoolean("wifi_only"));
        assertTrue(out.getJSONObject("diag_mode").getBoolean("on"));
    }

    @Test public void nothingLocalWritesNothing() {
        assertNull(TesterModeSync.cloudValue(null, null, null));
        assertNull(TesterModeSync.from(new JSONObject()));
    }
}
