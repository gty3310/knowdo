package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * issue #24 定稿计数口径：次数＝zhi_events 中该任务该逻辑日 extend 行数；
 * 已加秒＝这些行的 add_sec 之和。事件行形状与 ZhiPage 落盘一致
 * {subject_type, subject_id, kind, value(k=v;...;day=...)}。
 */
public class ExtendLedgerTest {

    private static JSONObject ev(String task, String kind, String value) throws Exception {
        return new JSONObject()
                .put("subject_type", "task")
                .put("subject_id", task)
                .put("kind", kind)
                .put("value", value);
    }

    private static JSONArray sample() throws Exception {
        JSONArray a = new JSONArray();
        a.put(ev("t1", "extend", "add_sec=900;n=1;cap_min=15;tier=medium;day=2026-12-13"));
        a.put(ev("t1", "extend", "add_sec=480;n=2;cap_min=8;tier=medium;day=2026-12-13"));
        a.put(ev("t1", "extend", "add_sec=600;n=1;cap_min=15;tier=medium;day=2026-12-12"));
        a.put(ev("t2", "extend", "add_sec=300;n=1;cap_min=-1;tier=light;day=2026-12-13"));
        a.put(ev("t1", "next_step", "text=写完提纲;n=3;day=2026-12-13"));
        a.put(ev("t1", "extend_refused", "add_sec=900;why=no_grant;day=2026-12-13"));
        // 别的 subject_type 不算
        a.put(new JSONObject().put("subject_type", "principle").put("subject_id", "t1")
                .put("kind", "extend").put("value", "add_sec=999;day=2026-12-13"));
        return a;
    }

    @Test public void countsRowsPerTaskPerDay() throws Exception {
        JSONArray a = sample();
        assertEquals(2, ExtendLedger.usedCount(a, "t1", "2026-12-13"));
        assertEquals(1, ExtendLedger.usedCount(a, "t1", "2026-12-12"));
        assertEquals(3, ExtendLedger.usedCount(a, "t1", null)); // 全部天（非重复任务预算口径）
        assertEquals(1, ExtendLedger.usedCount(a, "t2", "2026-12-13"));
        assertEquals(0, ExtendLedger.usedCount(a, "nope", "2026-12-13"));
        assertEquals(0, ExtendLedger.usedCount(null, "t1", "2026-12-13"));
    }

    @Test public void sumsAddedSeconds() throws Exception {
        JSONArray a = sample();
        assertEquals(1380, ExtendLedger.addedSec(a, "t1", "2026-12-13"));
        assertEquals(1980, ExtendLedger.addedSec(a, "t1", null));
        assertEquals(300, ExtendLedger.addedSec(a, "t2", "2026-12-13"));
        assertEquals(0, ExtendLedger.addedSec(a, "t1", "2026-12-11"));
    }

    @Test public void parseKvToleratesJunk() {
        assertEquals("900", ExtendLedger.parseKv("add_sec=900;n=1").get("add_sec"));
        assertNull(ExtendLedger.parseKv("").get("add_sec"));
        assertNull(ExtendLedger.parseKv(null).get("add_sec"));
        // 没有等号的段被忽略，不抛异常
        assertEquals("a", ExtendLedger.parseKv("k=a;b").get("k"));
        assertNull(ExtendLedger.parseKv("k=a;b").get("b"));
    }
}
