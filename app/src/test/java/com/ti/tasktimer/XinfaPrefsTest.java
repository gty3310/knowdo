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

    // ---------------- 旧心法的开关跟着账号同步（4g） ----------------

    private static JSONObject on(JSONObject o, String id, boolean v, long at) throws Exception {
        JSONObject m = o.optJSONObject("on");
        if (m == null) {
            m = new JSONObject();
            o.put("on", m);
        }
        m.put(id, new JSONObject().put("on", v).put("at", at));
        return o;
    }

    @Test public void eachSwitchMergesOnItsOwnTime() throws Exception {
        JSONObject local = on(on(p("lenient", 100), "bedtime", true, 50), "one_video", false, 300);
        JSONObject remote = on(on(p("strict", 200), "bedtime", false, 400), "one_video", true, 10);
        JSONObject m = XinfaPrefs.merge(local, remote);
        assertEquals("strict", XinfaPrefs.strictnessOf(m)); // 严格度照旧按 set_at
        assertEquals(Boolean.FALSE, XinfaPrefs.onOf(m, "bedtime")); // 云端更新
        assertEquals(Boolean.FALSE, XinfaPrefs.onOf(m, "one_video")); // 本机更新
        assertNull(XinfaPrefs.onOf(m, "distract")); // 没记过：用本机的
    }

    @Test public void oneSideHasNoSwitchesYet() throws Exception {
        JSONObject local = p("lenient", 100);
        JSONObject remote = on(p("lenient", 50), "bedtime", true, 400);
        JSONObject m = XinfaPrefs.merge(local, remote);
        assertEquals(Boolean.TRUE, XinfaPrefs.onOf(m, "bedtime"));
        assertEquals(100, m.optLong("set_at"));
        assertFalse(XinfaPrefs.sameAs(m, local)); // 本机要换上
        assertFalse(XinfaPrefs.sameAs(m, remote)); // 云端要回写（set_at 新的那份）
    }
}
