package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

/** issue #24：EndPrefs 钳制与 set_at 合并（照 XinfaPrefs 口径）。 */
public class EndPrefsTest {

    private static JSONObject p(int max, int pct, int dwell, long at) throws Exception {
        return new JSONObject().put("light_max", max).put("light_cap_pct", pct)
                .put("open_dwell_min", dwell).put("set_at", at);
    }

    @Test public void defaultsWhenMissing() {
        EndPrefs.Snapshot s = new EndPrefs.Snapshot(
                EndPrefs.lightMaxOf(null), EndPrefs.capPctOf(null), EndPrefs.dwellOf(null));
        assertEquals(3, s.lightMax);
        assertEquals(0, s.capPct);
        assertEquals(6, s.dwellMin);
        assertEquals(3, EndPrefs.lightMaxOf(new JSONObject()));
    }

    @Test public void clamps() throws Exception {
        assertEquals(5, EndPrefs.lightMaxOf(p(9, 0, 6, 1)));
        assertEquals(1, EndPrefs.lightMaxOf(p(0, 0, 6, 1)));
        assertEquals(0, EndPrefs.capPctOf(p(3, -5, 6, 1)));
        assertEquals(50, EndPrefs.capPctOf(p(3, 60, 6, 1))); // 就近钳到合法档
        assertEquals(25, EndPrefs.capPctOf(p(3, 30, 6, 1)));
        assertEquals(6, EndPrefs.dwellOf(p(3, 0, 7, 1)));
        assertEquals(10, EndPrefs.dwellOf(p(3, 0, 12, 1)));
    }

    @Test public void mergeNewerWins() throws Exception {
        JSONObject local = p(3, 0, 6, 100), remote = p(5, 50, 10, 200);
        assertSame(remote, EndPrefs.merge(local, remote));
        JSONObject newer = p(2, 25, 3, 300);
        assertSame(newer, EndPrefs.merge(newer, remote));
        assertSame(local, EndPrefs.merge(local, null));
        assertSame(remote, EndPrefs.merge(null, remote));
        JSONObject tie = p(4, 0, 6, 100);
        assertSame(local, EndPrefs.merge(local, tie)); // 一样新取本地
        assertNull(EndPrefs.merge(null, null));
    }

    @Test public void sameAsComparesValuesAndStamp() throws Exception {
        assertTrue(EndPrefs.sameAs(p(3, 0, 6, 7), p(3, 0, 6, 7)));
        assertFalse(EndPrefs.sameAs(p(3, 0, 6, 7), p(3, 0, 6, 8)));
        assertFalse(EndPrefs.sameAs(p(3, 0, 6, 7), p(4, 0, 6, 7)));
        assertFalse(EndPrefs.sameAs(p(3, 0, 6, 7), null));
        assertTrue(EndPrefs.sameAs(null, null));
    }
}
