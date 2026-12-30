package com.ti.tasktimer;

import static com.ti.tasktimer.BedtimeDecision.*;
import static org.junit.Assert.*;

import org.junit.Test;

/** 搬家前 BedtimeLock.evaluate 的每条分支，逐条对照。 */
public class BedtimeDecisionTest {
    static final long ASK_AT = 1000, BED_AT = 2000, UNLOCK_AT = 3000;

    static BedtimeDecision d(long now, int stage, int maxDelay, boolean screen, boolean call,
                             boolean allowed, boolean askShowing) {
        return decide(now, ASK_AT, BED_AT, UNLOCK_AT, stage, maxDelay, screen, call, allowed, askShowing);
    }

    @Test public void outsideWindowHidesAndStops() {
        BedtimeDecision x = d(999, ST_NONE, 60, true, false, false, false);
        assertEquals(NONE, x.ui);
        assertFalse(x.inWindow);
        assertFalse(d(3000, ST_LOCKED, 60, true, false, false, false).inWindow);
    }

    @Test public void beforeBedAsksOnceThenKeepsOrHides() {
        assertEquals(ASK, d(1500, ST_NONE, 60, true, false, false, false).ui);
        // 问卡开着但灭屏/通话：保持
        assertEquals(KEEP, d(1500, ST_NONE, 60, false, false, false, true).ui);
        assertEquals(KEEP, d(1500, ST_NONE, 60, true, true, false, true).ui);
        // 没开问卡且不能出：收
        assertEquals(NONE, d(1500, ST_NONE, 60, false, false, false, false).ui);
        // 已定时间：收
        assertEquals(NONE, d(1500, ST_SET, 60, true, false, false, true).ui);
        assertTrue(d(1500, ST_SET, 60, true, false, false, false).inWindow);
    }

    @Test public void atBedConfirmUnlessAllowedOrChanged() {
        assertEquals(CONFIRM, d(2000, ST_SET, 60, true, false, false, false).ui);
        assertEquals(CONFIRM, d(2000, ST_NONE, 60, true, false, false, false).ui);
        assertEquals(NONE, d(2000, ST_SET, 60, true, false, true, false).ui);
        assertEquals(NONE, d(2000, ST_SET, 60, false, false, false, false).ui);
        assertFalse(d(2000, ST_SET, 60, true, false, false, false).markLocked);
    }

    @Test public void lockAfterChangeOrNoDelay() {
        BedtimeDecision x = d(2500, ST_CHANGED, 60, true, false, false, false);
        assertEquals(LOCK, x.ui);
        assertTrue(x.markLocked);
        BedtimeDecision y = d(2500, ST_SET, 0, true, false, false, false);
        assertEquals(LOCK, y.ui);
        assertTrue(y.markLocked);
        BedtimeDecision z = d(2500, ST_LOCKED, 60, true, false, false, false);
        assertEquals(LOCK, z.ui);
        assertFalse(z.markLocked);
        assertEquals(NONE, d(2500, ST_LOCKED, 60, true, false, true, false).ui);
        assertEquals(NONE, d(2500, ST_LOCKED, 60, true, true, false, false).ui);
        // 灭屏时也要进入锁定状态
        assertTrue(d(2500, ST_CHANGED, 60, false, false, false, false).markLocked);
    }

    private static BedtimeDecision pick(long now, int stage, boolean allowed, boolean needPick) {
        return decide(now, ASK_AT, BED_AT, UNLOCK_AT, stage, 60, true, false, allowed, false, needPick);
    }

    @Test public void unpickedWhitelistComesBeforeAnyBlock() {
        assertEquals(PICK, pick(2000, ST_SET, false, true).ui);
        BedtimeDecision x = pick(2500, ST_CHANGED, false, true);
        assertEquals(PICK, x.ui);
        assertTrue(x.markLocked);
        // 选过了直接锁；放行页面和问几点睡不受影响
        assertEquals(LOCK, pick(2500, ST_LOCKED, false, false).ui);
        assertEquals(NONE, pick(2500, ST_LOCKED, true, true).ui);
        assertEquals(ASK, pick(1500, ST_NONE, false, true).ui);
    }
}
