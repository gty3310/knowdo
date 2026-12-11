package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class XinfaPrefsTest {
    private static JSONObject p(String mode, long at) throws Exception {
        return new JSONObject().put("strictness", mode).put("set_at", at);
    }

    @Test public void newerWins() throws Exception {
        JSONObject local = p("lenient", 100), remote = p("strict", 200);
        assertSame(remote, XinfaPrefs.merge(local, remote));
        JSONObject newer = p("lenient", 300);
        assertSame(newer, XinfaPrefs.merge(newer, remote));
    }

    @Test public void nullSidesAndTies() throws Exception {
        JSONObject a = p("strict", 5);
        assertSame(a, XinfaPrefs.merge(null, a));
        assertSame(a, XinfaPrefs.merge(a, null));
        JSONObject b = p("lenient", 5);
        assertSame(a, XinfaPrefs.merge(a, b)); // 一样新取本地
        assertNull(XinfaPrefs.merge(null, null));
    }

    @Test public void strictnessDefaultsToLenient() throws Exception {
        assertEquals("lenient", XinfaPrefs.strictnessOf(null));
        assertEquals("lenient", XinfaPrefs.strictnessOf(new JSONObject().put("strictness", "weird")));
        assertEquals("strict", XinfaPrefs.strictnessOf(p("strict", 1)));
        assertTrue(XinfaPrefs.sameAs(p("strict", 1), p("strict", 1)));
        assertFalse(XinfaPrefs.sameAs(p("strict", 1), p("strict", 2)));
        assertFalse(XinfaPrefs.sameAs(p("strict", 1), null));
    }
}
