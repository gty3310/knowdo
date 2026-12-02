package com.ti.tasktimer;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * PropFailLog 纯逻辑测试（纯 JVM，不碰 Android）：失败分类三类全覆盖＋
 * 成功/无围栏不留存＋滚动裁剪只留最近 50 条。
 * 跑法与 MdTextTest 相同：javac + JUnitCore 直跑（被测类取构建产物）。
 */
public class PropFailLogTest {

    // ---------- 成功路径不留存 ----------

    @Test public void noFenceNoRecord() {
        // 没出围栏（纯聊天回复）：不是失败，不留存
        assertNull(PropFailLog.classify(false, false, false, false));
    }

    @Test public void normalizedOkNoRecord() {
        // 围栏闭合、JSON 解开、规范化通过：卡收下了，不留存
        assertNull(PropFailLog.classify(true, true, true, true));
    }

    // ---------- 三类失败 ----------

    @Test public void unclosedFence() {
        // 围栏出现但没闭合（JSON/规范化根本没机会跑）
        assertEquals(PropFailLog.UNCLOSED,
                PropFailLog.classify(true, false, false, false));
    }

    @Test public void jsonInvalid() {
        // 围栏闭合了，但原文＋修复后仍解不开
        assertEquals(PropFailLog.JSON_INVALID,
                PropFailLog.classify(true, true, false, false));
    }

    @Test public void normalizeNull() {
        // JSON 解开了，规范化校验没过、提案被丢
        assertEquals(PropFailLog.NORMALIZE_NULL,
                PropFailLog.classify(true, true, true, false));
    }

    // ---------- 滚动裁剪 ----------

    @Test public void trimKeepsUnderCapUntouched() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 50; i++) lines.add("line" + i);
        List<String> out = PropFailLog.trimToRecent(lines, PropFailLog.MAX_ENTRIES);
        assertEquals(50, out.size());
        assertEquals("line0", out.get(0));
        assertEquals("line49", out.get(49));
    }

    @Test public void trimDropsOldestBeyondCap() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 53; i++) lines.add("line" + i);
        List<String> out = PropFailLog.trimToRecent(lines, PropFailLog.MAX_ENTRIES);
        assertEquals(50, out.size());
        assertEquals("line3", out.get(0));   // 最旧的 3 条被删
        assertEquals("line52", out.get(49)); // 最新一条保留
    }
}
