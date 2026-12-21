package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

/**
 * issue #27 字段落点：本地 JSON 缺省 false（旧任务行为不变）、往返不丢；
 * 云端行无 no_guard 列时 fromRow 从本地保全、有列时取云端值；
 * toRow 只在列就绪时才写 no_guard。
 */
public class NoGuardMapperTest {

    @Test public void jsonRoundTrip() throws Exception {
        TaskItem t = new TaskItem();
        t.id = "x";
        t.title = "回微信消息";
        assertFalse(t.noGuard); // 缺省＝监测
        JSONObject bare = t.toJson();
        assertTrue(bare.has("noGuard"));
        assertFalse(bare.getBoolean("noGuard"));
        assertFalse(TaskItem.fromJson(bare).noGuard);

        t.noGuard = true;
        assertTrue(TaskItem.fromJson(t.toJson()).noGuard);
    }

    @Test public void jsonMissingKeyDefaultsFalse() throws Exception {
        JSONObject old = new JSONObject();
        old.put("id", "x");
        old.put("title", "旧任务");
        assertFalse(TaskItem.fromJson(old).noGuard);
    }

    @Test public void fromRowPreservesLocalWhenColumnMissing() throws Exception {
        TaskItem local = new TaskItem();
        local.noGuard = true;
        JSONObject row = new JSONObject();
        row.put("id", "x");
        row.put("title", "回微信消息");
        TaskItem merged = SbMapper.fromRow(row, local);
        assertTrue(merged.noGuard); // 列没上线：本地值保全，不被同步冲掉

        JSONObject row2 = new JSONObject();
        row2.put("id", "x");
        row2.put("no_guard", false);
        TaskItem merged2 = SbMapper.fromRow(row2, local);
        assertFalse(merged2.noGuard); // 列已上线：以云端值为准
    }

    @Test public void toRowWritesColumnOnlyWhenReady() throws Exception {
        TaskItem t = new TaskItem();
        t.id = "x";
        t.title = "回微信消息";
        t.noGuard = true;
        JSONObject without = SbMapper.toRow(t, "u", false, false, false, false,
                false, false, false, false, false, false);
        assertFalse(without.has("no_guard"));
        JSONObject with = SbMapper.toRow(t, "u", false, false, false, false,
                false, false, false, false, false, true);
        assertTrue(with.getBoolean("no_guard"));
    }
}
