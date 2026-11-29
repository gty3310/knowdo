package com.ti.tasktimer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * DurationResync 纯计算层测试（纯 JVM，不碰 Android）：覆盖 DIAG-duration-desync
 * 验收用例中可抽成数学的部分——差值平移、endFired 分支判定、暂停平移、加时与
 * 改计划分开记账、抵扣开始的虚拟起点。用例编号与诊断报告验收清单对应。
 * 跑法与 MdTextTest 相同：javac + JUnitCore 直跑。
 */
public class DurationResyncTest {

    private static final long T0 = 1_700_000_000_000L; // 任意锚点

    // ---------- 计划总秒数口径 ----------

    @Test public void planSecPlain() {
        assertEquals(1200, DurationResync.planSecOf(20, false, 0));
        assertEquals(60, DurationResync.planSecOf(0, false, 0)); // 下限 1 分钟
    }

    @Test public void planSecSubtasksIsSum() { // 用例 7 的口径层：子任务任务计划＝子任务之和
        assertEquals(35 * 60, DurationResync.planSecOf(20, true, 35));
    }

    @Test public void deltaZeroMeansNoop() {
        assertEquals(0, DurationResync.deltaSec(1200, 1200));
        DurationResync.RunningResult r = DurationResync.running(
                T0 + 60_000, T0, T0 + 1_200_000, 1200, false, false, 0);
        assertEquals(DurationResync.ACT_NONE, r.action);
    }

    // ---------- 用例 1/2：计时中改时长（聊天提案与软件内编辑共用同一落点） ----------

    @Test public void runningGrowShiftsEndAndTotal() {
        // 20 分钟任务跑了 10 分钟，计划 +15 分钟 → 结束点与总时长同步 +900 秒，已用不变
        long now = T0 + 600_000;
        DurationResync.RunningResult r = DurationResync.running(
                now, T0, T0 + 1_200_000, 1200, false, false, 900);
        assertEquals(DurationResync.ACT_SHIFT, r.action);
        assertEquals(T0 + 2_100_000, r.newEndAt);
        assertEquals(2100, r.newTotalSec);
        assertFalse(r.clearEndFired);
        // 过半点按新总时长重算：起点 + 2100/2 秒
        assertEquals(T0 + 1_050_000, r.newHalfAt);
    }

    @Test public void runningHalfAlreadyFiredKeepsHalfAt() {
        DurationResync.RunningResult r = DurationResync.running(
                T0 + 900_000, T0, T0 + 1_200_000, 1200, true, false, 900);
        assertEquals(DurationResync.ACT_SHIFT, r.action);
        assertEquals(-1, r.newHalfAt); // 已过半：过半点不动
    }

    // ---------- 用例 4：计时中改小到已过点 → 平移后结束点在过去，下一拍 tick 走结束流程 ----------

    @Test public void runningShrinkToPast() {
        // 20 分钟任务跑了 19 分钟，计划改到 10 分钟 → 新结束点 = 起点+10 分钟 < now
        long now = T0 + 1_140_000;
        DurationResync.RunningResult r = DurationResync.running(
                now, T0, T0 + 1_200_000, 1200, false, false, -600);
        assertEquals(DurationResync.ACT_SHIFT, r.action);
        assertEquals(T0 + 600_000, r.newEndAt);
        assertTrue(r.newEndAt <= now);
        assertEquals(600, r.newTotalSec);
    }

    // ---------- 用例 3：已到点（结束页已出）后改大 → 复活；改小/小改大仍在过去 → 只动分母 ----------

    @Test public void endFiredGrowRevives() {
        // 到点 8 分钟后把计划 20→35 分钟：新结束点 = 原结束点+15 分钟，回到未来
        long now = T0 + 1_200_000 + 480_000;
        DurationResync.RunningResult r = DurationResync.running(
                now, T0, T0 + 1_200_000, 1200, true, true, 900);
        assertEquals(DurationResync.ACT_REVIVE, r.action);
        assertEquals(T0 + 2_100_000, r.newEndAt);
        assertTrue(r.newEndAt > now);
        assertEquals(2100, r.newTotalSec);
        assertTrue(r.clearEndFired);
    }

    @Test public void endFiredShrinkKeepsEndAtAndFired() {
        // 已到点后改小：只平移 totalSec（分母），endAt 不动——保住 EndNag 的 endKey 相等关系
        long now = T0 + 1_200_000 + 480_000;
        DurationResync.RunningResult r = DurationResync.running(
                now, T0, T0 + 1_200_000, 1200, true, true, -300);
        assertEquals(DurationResync.ACT_TOTAL_ONLY, r.action);
        assertEquals(T0 + 1_200_000, r.newEndAt);
        assertEquals(900, r.newTotalSec);
        assertFalse(r.clearEndFired);
    }

    @Test public void endFiredSmallGrowStillPastKeepsEnd() {
        // 已到点后只 +5 分钟、新结束点仍在过去：同样只动分母，不复活
        long now = T0 + 1_200_000 + 480_000;
        DurationResync.RunningResult r = DurationResync.running(
                now, T0, T0 + 1_200_000, 1200, true, true, 300);
        assertEquals(DurationResync.ACT_TOTAL_ONLY, r.action);
        assertEquals(T0 + 1_200_000, r.newEndAt);
        assertEquals(1500, r.newTotalSec);
        assertFalse(r.clearEndFired);
    }

    // ---------- 用例 5：暂停中改时长 ----------

    @Test public void pausedGrowAndShrink() {
        long[] grow = DurationResync.paused(1200, 600_000, 900);
        assertEquals(2100, grow[0]);
        assertEquals(1_500_000, grow[1]);
        long[] shrink = DurationResync.paused(1200, 600_000, -300);
        assertEquals(900, shrink[0]);
        assertEquals(300_000, shrink[1]);
    }

    @Test public void pausedShrinkRemainFloorsAtZero() {
        // 剩余 10 分钟、计划 −15 分钟：剩余下限 0，恢复即到点
        long[] r = DurationResync.paused(1200, 600_000, -900);
        assertEquals(300, r[0]);
        assertEquals(0, r[1]);
    }

    // ---------- 用例 6：加时后再改计划，两者叠加互不覆盖 ----------

    @Test public void extendThenPlanChangeStacks() {
        // 计划 20 分钟、基线 1200；检查页加时 +10 分钟后 totalSec=1800（基线不动）；
        // 再把计划改到 35 分钟 → delta 只认计划差 900，总时长 = 1800+900 = 2700
        // ＝新计划 2100 ＋加时 600，加时没被冲掉、计划也没被旧值覆盖
        int delta = DurationResync.deltaSec(2100, 1200);
        assertEquals(900, delta);
        DurationResync.RunningResult r = DurationResync.running(
                T0 + 600_000, T0, T0 + 1_800_000, 1800, false, false, delta);
        assertEquals(2700, r.newTotalSec);
        assertEquals(T0 + 2_700_000, r.newEndAt);
    }

    // ---------- 用例 8：抵扣开始（虚拟起点）改时长，已用不跳变 ----------

    @Test public void deductedStartShiftKeepsElapsed() {
        // 总 20 分钟、今日已用 8 分钟抵扣开始：虚拟起点 = now−8 分钟，endAt = now＋12 分钟
        long now = T0 + 3_600_000;
        long startedAt = now - 480_000;
        long endAt = now + 720_000;
        // 不变量：endAt − startedAt == totalSec（抵扣开始落点自洽）
        assertEquals(1200_000, endAt - startedAt);
        DurationResync.RunningResult r = DurationResync.running(
                now, startedAt, endAt, 1200, false, false, 900);
        assertEquals(DurationResync.ACT_SHIFT, r.action);
        // 平移后不变量保持（endAt 与 totalSec 同步平移、startedAt 不动 → 已用不变）
        assertEquals(2100_000, r.newEndAt - startedAt);
        assertEquals(2100, r.newTotalSec);
        assertEquals(now + 720_000 + 900_000, r.newEndAt);
    }
}
