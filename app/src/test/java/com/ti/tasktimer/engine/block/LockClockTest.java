package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

/** 4f：锁的计时、12 小时上限、锁满后 1 小时不许再锁、改系统时间（11.16、11.18）。 */
public class LockClockTest {

    private static final long MIN = 60_000L;
    private static final long H = 60 * MIN;
    private static final TimeZone TZ = TimeZone.getTimeZone("Asia/Shanghai");
    private static final BlockRegistry REG = BlockRegistry.standard();

    @Test public void sameBootIgnoresTheWallClock() {
        LockClock.Timer t = LockClock.Timer.start(30 * MIN, 1_000, "7", 1_000_000);
        assertEquals(30 * MIN, t.remaining(1_000, "7", 1_000_000));
        // 把系统时间往后拨一天：开机计时只过了 10 分钟，还剩 20 分钟
        assertEquals(20 * MIN, t.remaining(1_000 + 10 * MIN, "7", 1_000_000 + 24 * H));
        // 往回拨：也不会多出来
        assertEquals(15 * MIN, t.remaining(1_000 + 15 * MIN, "7", 0));
    }

    @Test public void afterARebootItCarriesOnAndNeverGrows() {
        LockClock.Timer t = LockClock.Timer.start(60 * MIN, 5_000, "7", 1_000_000);
        assertEquals(40 * MIN, t.remaining(5_000 + 20 * MIN, "7", 1_000_000 + 20 * MIN));
        // 重启（开机次数变了），关机这 5 分钟按墙上时钟算
        assertEquals(35 * MIN, t.remaining(30_000, "8", 1_000_000 + 25 * MIN));
        // 之后又按这次开机的计时走
        assertEquals(25 * MIN, t.remaining(30_000 + 10 * MIN, "8", 1_000_000 + 25 * MIN));
        // 重启后时钟被往回拨：不加时
        LockClock.Timer u = LockClock.Timer.start(60 * MIN, 5_000, "7", 1_000_000);
        u.remaining(5_000 + 10 * MIN, "7", 1_000_000 + 10 * MIN);
        assertEquals(50 * MIN, u.remaining(1_000, "9", 0));
    }

    @Test public void timerSurvivesSaving() throws Exception {
        LockClock.Timer t = LockClock.Timer.start(30 * MIN, 1_000, "7", 1_000_000);
        t.remaining(1_000 + 5 * MIN, "7", 1_000_000 + 5 * MIN);
        LockClock.Timer back = LockClock.Timer.fromJson(new JSONObject(t.toJson().toString()));
        assertEquals(20 * MIN, back.remaining(1_000 + 10 * MIN, "7", 1_000_000 + 10 * MIN));
    }

    @Test public void chainedLocksStopAtTwelveHoursThenPauseOneHour() {
        LockClock.Chain c = new LockClock.Chain();
        long t0 = 10 * H;
        assertEquals(8 * H, c.admit(t0, 8 * H, false));
        c.allEnded(t0 + 8 * H); // 没锁满，不罚
        // 第二条心法接着锁（首尾相接）：只剩 4 小时可锁
        assertEquals(4 * H, c.admit(t0 + 8 * H, 8 * H, false));
        assertTrue(c.full(t0 + 12 * H));
        c.allEnded(t0 + 12 * H);
        // 1 小时内不许再锁
        assertEquals(0, c.admit(t0 + 12 * H + 30 * MIN, H, false));
        assertEquals(H, c.admit(t0 + 13 * H, H, false));
    }

    @Test public void aRealBreakStartsAFreshRun() {
        LockClock.Chain c = new LockClock.Chain();
        assertEquals(6 * H, c.admit(0, 6 * H, false));
        c.allEnded(6 * H); // 没锁满，不罚
        assertEquals(0, c.pauseUntil);
        // 隔了半小时再锁：重新算 12 小时
        assertEquals(12 * H, c.admit(6 * H + 30 * MIN, 20 * H, false));
    }

    @Test public void lockWhileAnotherRuns() {
        LockClock.Chain c = new LockClock.Chain();
        assertEquals(10 * H, c.admit(0, 10 * H, false));
        // 别的锁还在：算同一段，剩 9 小时
        assertEquals(9 * H, c.admit(3 * H, 10 * H, true));
    }

    private static long at(int h, int m) {
        Calendar c = Calendar.getInstance(TZ);
        c.clear();
        c.set(2026, 11, 30, h, m);
        return c.getTimeInMillis();
    }

    @Test public void untilATimeIsCappedAtTwelveHours() {
        assertEquals(7 * H, LockClock.untilMs("06:00", at(23, 0), TZ)); // 过夜到明早
        assertEquals(30 * MIN, LockClock.untilMs("23:30", at(23, 0), TZ));
        assertEquals(LockClock.MAX_MS, LockClock.untilMs("22:00", at(6, 0), TZ)); // 16 小时 → 12 小时
        assertEquals(0, LockClock.untilMs("25:00", at(6, 0), TZ));
    }

    @Test public void lockBlocksAreReadyAndGated() {
        for (String b : new String[] {"act.cover", "act.lock_until"}) {
            assertEquals(b, BlockDef.Effect.RESTRICT, REG.get(b).effect);
            assertEquals(b, "accessibility", REG.get(b).permission);
        }
        assertEquals(BlockDef.Effect.RELAX, REG.get("act.grant").effect);
        assertEquals(60, REG.get("act.breathe").param("sec").max);
        assertEquals(60, REG.get("act.hold").param("sec").max);
        assertNotNull(REG.get("act.grant").param("minutes").check(61));
    }

    /** 聊完不算关口：临时放行前面聊过天，要先审理由（11.8），库里也不让放。 */
    @Test public void grantAfterChatNeedsAReview() throws Exception {
        JSONObject o = new JSONObject(BuiltinSpecs.blank("x", "x")).put("mode", "live");
        o.put("triggers", new JSONArray().put(new JSONObject().put("id", "t1").put("b", "trigger.daily")));
        o.put("steps", new JSONArray().put(new JSONObject().put("id", "s1").put("b", "ui.chat")));
        XinfaSpec s = XinfaSpec.parse(o.toString());
        assertEquals(SpecScope.Problem.NEEDS_REVIEW,
                SpecScope.placeProblem(REG, s, SpecEdit.Pos.top("steps", 1), REG.get("act.grant")));
        assertNull(SpecScope.placeProblem(REG, s, SpecEdit.Pos.top("steps", 0), REG.get("act.grant")));
    }
}
