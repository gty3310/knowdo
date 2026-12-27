package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

/** 同步省流量判定（2026-12-28）。 */
public class SyncThrottleTest {

    private static final long T = 1_798_400_000_000L; // 任意基准时刻
    private static final long MIN = SyncThrottle.MIN;

    // ---------- 对账节奏 ----------

    @Test public void reconcileWhenNeverSynced() {
        assertTrue(SyncThrottle.reconcileDue(T, 0, 0, true));
    }

    @Test public void joinedWaitsFifteenMinutes() {
        assertFalse(SyncThrottle.reconcileDue(T + 14 * MIN, T, T, true));
        assertTrue(SyncThrottle.reconcileDue(T + 15 * MIN, T, T, true));
    }

    @Test public void offlineWaitsThreeMinutes() {
        assertFalse(SyncThrottle.reconcileDue(T + 2 * MIN, T, T, false));
        assertTrue(SyncThrottle.reconcileDue(T + 3 * MIN, T, T, false));
    }

    @Test public void thirtySecondTickNoLongerReconcilesEveryTime() {
        // 原口径：每 30 秒一次。新口径：推送连着时 15 分钟内只有第一下
        int runs = 0;
        long lastOk = 0, lastAttempt = 0;
        for (long t = T; t < T + 15 * MIN; t += 30_000L) {
            if (SyncThrottle.reconcileDue(t, lastOk, lastAttempt, true)) {
                runs++;
                lastAttempt = t;
                lastOk = t;
            }
        }
        assertEquals(1, runs);
    }

    @Test public void failedAttemptRetriesNoFasterThanOneMinute() {
        // 从没成功过（离线），心跳 30 秒：1 分钟内只试一次
        assertFalse(SyncThrottle.reconcileDue(T + 30_000L, 0, T, false));
        assertTrue(SyncThrottle.reconcileDue(T + MIN, 0, T, false));
    }

    @Test public void clockMovedBackStillReconciles() {
        assertTrue(SyncThrottle.reconcileDue(T, T + 10 * MIN, 0, true));
    }

    @Test public void joinSkipsRightAfterASync() {
        assertFalse(SyncThrottle.reconcileOnJoin(T + 30_000L, T));
        assertTrue(SyncThrottle.reconcileOnJoin(T + 2 * MIN, T));
        assertTrue(SyncThrottle.reconcileOnJoin(T, 0));
    }

    // ---------- 列探测缓存 ----------

    @Test public void presentColumnCachedForADay() {
        assertTrue(SyncThrottle.probeCacheValid(true, T, 183, 183, T + 23 * SyncThrottle.HOUR));
        assertFalse(SyncThrottle.probeCacheValid(true, T, 183, 183, T + SyncThrottle.DAY));
    }

    @Test public void missingColumnRecheckedAfterAnHour() {
        assertTrue(SyncThrottle.probeCacheValid(false, T, 183, 183, T + 59 * MIN));
        assertFalse(SyncThrottle.probeCacheValid(false, T, 183, 183, T + 60 * MIN));
    }

    @Test public void newAppVersionReprobes() {
        assertFalse(SyncThrottle.probeCacheValid(true, T, 183, 184, T + MIN));
    }

    @Test public void onlyDefiniteMissingColumnIsCached() {
        assertTrue(SyncThrottle.isMissingColumn(false, 400, "{\"code\":\"42703\"}"));
        assertTrue(SyncThrottle.isMissingColumn(false, 400, "PGRST204"));
        assertFalse(SyncThrottle.isMissingColumn(true, 0, "timeout"));
        assertFalse(SyncThrottle.isMissingColumn(false, 402, "42703"));
        assertFalse(SyncThrottle.isMissingColumn(false, 401, "jwt expired"));
        assertFalse(SyncThrottle.isMissingColumn(false, 400, null));
    }

    // ---------- 任务整份/增量 ----------

    @Test public void fullUntilServerBumpConfirmed() {
        assertTrue(SyncThrottle.needFullTasks(false, 0, T, T, false, T + MIN));
    }

    @Test public void fullOnceAfterConfirmation() {
        // 确认之前的整份不算数：可能漏了没自动更新时间的改动
        assertTrue(SyncThrottle.needFullTasks(true, T + MIN, T, T, false, T + 2 * MIN));
        assertFalse(SyncThrottle.needFullTasks(true, T, T, T + MIN, false, T + 2 * MIN));
    }

    @Test public void fullWhenNoCursorOrNoSig() {
        assertTrue(SyncThrottle.needFullTasks(true, T, 0, T + MIN, false, T + 2 * MIN));
        assertTrue(SyncThrottle.needFullTasks(true, T, T, T + MIN, true, T + 2 * MIN));
        assertTrue(SyncThrottle.needFullTasks(true, T, T, 0, false, T + 2 * MIN));
    }

    @Test public void fullAgainAfterADay() {
        assertFalse(SyncThrottle.needFullTasks(true, T, T, T + MIN, false, T + MIN + SyncThrottle.DAY - 1));
        assertTrue(SyncThrottle.needFullTasks(true, T, T, T + MIN, false, T + MIN + SyncThrottle.DAY));
    }

    @Test public void sinceIsUtcWithOverlap() {
        // 2026-12-27T16:00:00.000Z 减 5 分钟
        long cursor = 1_798_387_200_000L;
        assertEquals("2026-12-27T15:55:00.000Z", SyncThrottle.sinceIso(cursor));
        assertFalse(SyncThrottle.sinceIso(cursor).contains("+")); // 不带 +，URL 里不用转义
    }

    // ---------- user_state 本机副本 ----------

    @Test public void cacheUsedOnlyWhenUpdatedAtMatches() {
        String a = "2026-12-27T16:00:00.123456+00:00";
        assertTrue(SyncThrottle.userStateCacheUsable(true, a, a, T, T + MIN));
        assertFalse(SyncThrottle.userStateCacheUsable(true, a, "2026-12-27T16:00:01.000000+00:00", T, T + MIN));
        assertFalse(SyncThrottle.userStateCacheUsable(false, a, a, T, T + MIN));
        assertFalse(SyncThrottle.userStateCacheUsable(true, a, "", T, T + MIN));
        assertFalse(SyncThrottle.userStateCacheUsable(true, "", a, T, T + MIN));
    }

    @Test public void cacheExpiresAfterADay() {
        String a = "2026-12-27T16:00:00+00:00";
        assertFalse(SyncThrottle.userStateCacheUsable(true, a, a, T, T + SyncThrottle.DAY));
        assertFalse(SyncThrottle.userStateCacheUsable(true, a, a, T + MIN, T)); // 时钟回拨
    }

    @Test public void serverBumpObservation() {
        assertEquals(Boolean.TRUE, SyncThrottle.observeServerBump(T, T + 5));
        assertEquals(Boolean.FALSE, SyncThrottle.observeServerBump(T, T));
        assertNull(SyncThrottle.observeServerBump(0, T));
        assertNull(SyncThrottle.observeServerBump(T, 0));
        assertNull(SyncThrottle.observeServerBump(T + 5, T));
    }

    // ---------- note 基线 ----------

    @Test public void noteBaseKeepsOldBaseForUnpulledRows() {
        assertEquals("local", SyncThrottle.nextNoteBase(true, true, "local", "remote", "old"));
        assertEquals("remote", SyncThrottle.nextNoteBase(false, true, "local", "remote", "old"));
        assertEquals("old", SyncThrottle.nextNoteBase(false, false, "local", null, "old"));
        assertEquals("local", SyncThrottle.nextNoteBase(false, false, "local", null, null));
    }
}
