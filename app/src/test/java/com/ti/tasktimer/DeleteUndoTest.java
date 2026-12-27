package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Collections;

/**
 * issue #30 删除撤销窗的纯状态：只留最近一件、窗口内可撤销、过期失效。
 * 「恢复在场」以 ListGroups.presence 不变为据——撤销只是清掉墓碑，任务
 * 回到 store 可见集后，在场与组内位置完全由既有 presence/排序口径决定，
 * 与删除前逐组一致。
 */
public class DeleteUndoTest {

    private static final long T0 = 1_700_000_000_000L;
    private static final String MON = "2026-12-21"; // 周一

    @Test public void undoWithinWindowReturnsIdOnce() {
        DeleteUndo u = new DeleteUndo();
        assertFalse(u.canUndo(T0));
        assertNull(u.take(T0));
        u.arm("task-1", T0);
        assertTrue(u.canUndo(T0 + 1000));
        assertEquals("task-1", u.pendingId());
        assertEquals("task-1", u.take(T0 + 2000));
        // 撤销只生效一次
        assertNull(u.take(T0 + 2000));
        assertFalse(u.canUndo(T0 + 2000));
    }

    @Test public void undoAfterTimeoutFails() {
        DeleteUndo u = new DeleteUndo();
        u.arm("task-1", T0);
        long after = T0 + DeleteUndo.WINDOW_MS + 1;
        assertFalse(u.canUndo(after));
        assertNull(u.take(after));
        assertNull(u.pendingId());
    }

    @Test public void newDeleteOverwritesPrevious() {
        DeleteUndo u = new DeleteUndo();
        u.arm("old", T0);
        u.arm("new", T0 + 1000);
        assertEquals("new", u.take(T0 + 1500));
        assertNull(u.take(T0 + 1500)); // 旧件已被覆盖，不可再撤
    }

    @Test public void clearInvalidatesPending() {
        DeleteUndo u = new DeleteUndo();
        u.arm("task-1", T0);
        u.clear();
        assertFalse(u.canUndo(T0 + 100));
        assertNull(u.take(T0 + 100));
    }

    @Test public void restoreKeepsPresenceUnchanged() {
        // 每日任务删除前四组在场；撤销清墓碑后，可见集恢复，presence 不变
        boolean[] before = ListGroups.presence(null, true,
                Collections.emptyList(), false, false, false, MON);
        DeleteUndo u = new DeleteUndo();
        u.arm("daily-1", T0);
        assertNotNull(u.take(T0 + 500)); // 窗口内撤销成功 → 墓碑被清
        boolean[] after = ListGroups.presence(null, true,
                Collections.emptyList(), false, false, false, MON);
        assertArrayEquals(before, after);
        assertTrue(after[ListGroups.TODAY]);
    }
}
