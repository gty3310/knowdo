package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import com.ti.tasktimer.engine.block.SpecSync.Action;
import com.ti.tasktimer.engine.block.SpecSync.Local;
import com.ti.tasktimer.engine.block.SpecSync.Remote;

import org.junit.Test;

/** 4g：两边都改、只有一边改、删除对修改、钟快 1 小时、种子不盖云端、锁定中先存着（11.17、11.18）。 */
public class SpecSyncTest {

    private static final long H = 3_600_000L;

    private static Local local(String json, int rev, long edited, boolean synced) {
        Local l = new Local();
        l.json = json;
        l.rev = rev;
        l.editedAt = edited;
        l.synced = synced;
        return l;
    }

    private static Remote remote(String json, int rev, long edited) {
        Remote r = new Remote();
        r.json = json;
        r.rev = rev;
        r.editedAt = edited;
        return r;
    }

    @Test public void onlyOneSideChanged() {
        // 本机没改过：直接换上云端的
        assertEquals(Action.TAKE, SpecSync.decide(local("a", 1, 10, true), remote("b", 2, 20), true, false).action);
        // 本机没有：拿下来
        assertEquals(Action.TAKE, SpecSync.decide(null, remote("b", 2, 20), true, false).action);
        // 一样的：不动
        assertEquals(Action.NONE, SpecSync.decide(local("b", 2, 20, true), remote("b", 2, 20), true, false).action);
    }

    @Test public void bothChangedNewerWinsAndSaysSo() {
        SpecSync.Decision d = SpecSync.decide(local("a", 3, 30, false), remote("b", 2, 20), true, false);
        assertEquals(Action.PUSH_LOCAL, d.action);
        assertTrue(d.conflict);
        d = SpecSync.decide(local("a", 3, 30, false), remote("b", 2, 40), true, false);
        assertEquals(Action.TAKE, d.action);
        assertTrue(d.conflict);
        // 一样新：比 rev，再一样比文本；两台设备算出来同一个赢家
        assertEquals(Action.TAKE, SpecSync.decide(local("a", 2, 30, false), remote("b", 3, 30), true, false).action);
        assertEquals(Action.TAKE, SpecSync.decide(local("a", 2, 30, false), remote("b", 2, 30), true, false).action);
        assertEquals(Action.PUSH_LOCAL, SpecSync.decide(local("b", 2, 30, false), remote("a", 2, 30), true, false).action);
    }

    /** 手机钟快 1 小时：edited_at 定谁赢，拉取靠服务器的 updated_at 往回多取，不漏。 */
    @Test public void aFastClockStillMergesAndPullsWithOverlap() {
        long phoneFast = 100 * H + H; // 这台手机钟快 1 小时
        assertEquals(Action.PUSH_LOCAL, SpecSync.decide(local("a", 3, phoneFast, false), remote("b", 3, 100 * H + 10 * 60_000L), true, false).action);
        assertEquals(100 * H - SpecSync.PULL_OVERLAP_MS, SpecSync.pullFrom(100 * H));
        assertEquals(0, SpecSync.pullFrom(0));
    }

    @Test public void aSeedNeverOverwritesTheCloud() {
        Local seed = local("default", 1, 0, false);
        seed.seeded = true;
        assertEquals(Action.TAKE, SpecSync.decide(seed, remote("edited", 4, 50), true, false).action);
        assertFalse(SpecSync.shouldPush(seed, false, false));
    }

    @Test public void deleteVersusEdit() {
        Remote tomb = remote("", 3, 0);
        tomb.deletedAt = 50;
        // 本机没改过：跟着删
        assertEquals(Action.DELETE_LOCAL, SpecSync.decide(local("a", 2, 10, true), tomb, true, false).action);
        // 本机在删之前改过：删赢
        assertEquals(Action.DELETE_LOCAL, SpecSync.decide(local("a", 3, 40, false), tomb, true, false).action);
        // 本机在删之后又改过（恢复了）：按新的来，推上去
        SpecSync.Decision d = SpecSync.decide(local("a", 3, 60, false), tomb, true, false);
        assertEquals(Action.PUSH_LOCAL, d.action);
        assertTrue(d.conflict);
        // 本机删了、推上去了，云端更早的一版不让它活回来；更新的才活回来
        Local gone = local("", 2, 70, true);
        gone.deleted = true;
        assertEquals(Action.NONE, SpecSync.decide(gone, remote("a", 2, 60), true, false).action);
        assertEquals(Action.TAKE, SpecSync.decide(gone, remote("a", 3, 80), true, false).action);
    }

    @Test public void lockedRulesWaitForTheUnlock() {
        assertEquals(Action.DEFER, SpecSync.decide(local("strict", 1, 10, true), remote("loose", 2, 20), true, true).action);
        Remote tomb = remote("", 3, 0);
        tomb.deletedAt = 50;
        assertEquals(Action.DEFER, SpecSync.decide(local("strict", 1, 10, true), tomb, true, true).action);
        // 本机自己的改动照样推（推不会让锁变松）
        assertEquals(Action.PUSH_LOCAL, SpecSync.decide(local("strict", 3, 90, false), remote("loose", 2, 20), true, true).action);
    }

    @Test public void unknownBlocksAreNotTakenNorWrittenBack() {
        assertEquals(Action.SKIP, SpecSync.decide(local("a", 1, 10, true), remote("new", 2, 20), false, false).action);
        assertFalse(SpecSync.shouldPush(local("x", 1, 10, false), false, true));
    }

    @Test public void hiddenShadowAndSyncedAreNotPushed() {
        assertFalse(SpecSync.shouldPush(local("x", 1, 10, false), true, false));
        assertFalse(SpecSync.shouldPush(local("x", 1, 10, true), false, false));
        assertTrue(SpecSync.shouldPush(local("x", 1, 10, false), false, false));
        assertFalse(SpecSync.shouldPush(null, false, false));
    }
}
