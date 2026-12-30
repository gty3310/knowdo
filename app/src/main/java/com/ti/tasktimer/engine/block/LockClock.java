package com.ti.tasktimer.engine.block;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * 心法锁定的计时（4f，11.16）。纯 Java，方便单测。
 *
 * - 一次锁（盖住或锁定到）记下总时长和开始时的开机计时：同一次开机按开机计时算剩多少，
 *   改系统时间提前不了，也拖不长。重启后开机计时清零，就按「上次看到时已经锁了多久」加上
 *   墙上时钟走过的时间算；时钟往回拨不加时，总时长永远不超过原来定的
 * - 各条心法的锁首尾相接（中间断开不到 GAP_MS）算同一段；同一段最长 MAX_MS（12 小时），
 *   锁满了必须解开，之后 PAUSE_MS（1 小时）内不许再锁
 */
public final class LockClock {

    /** 一段连续锁定最长多久。 */
    public static final long MAX_MS = BlockRegistry.MAX_LOCK_MIN * 60_000L;
    /** 锁满之后多久内不许再锁。 */
    public static final long PAUSE_MS = BlockRegistry.RELOCK_PAUSE_MIN * 60_000L;
    /** 前一把锁解开后这么快又锁上，算首尾相接。 */
    public static final long GAP_MS = 2 * 60_000L;

    private LockClock() {}

    /** 一把锁的计时。 */
    public static final class Timer {
        /** 定下来锁多久（毫秒）。 */
        public long durMs;
        /** 开锁时的开机计时（毫秒）。 */
        public long startElapsed;
        /** 开锁时是第几次开机（系统给的开机次数；拿不到就用开机时刻粗估）。 */
        public String boot = "";
        /** 最后一次看的时候已经锁了多久、那时的墙上时钟。 */
        public long accountedMs;
        public long seenWall;

        public static Timer start(long durMs, long nowElapsed, String boot, long nowWall) {
            Timer t = new Timer();
            t.durMs = Math.max(0, durMs);
            t.startElapsed = nowElapsed;
            t.boot = boot == null ? "" : boot;
            t.seenWall = nowWall;
            return t;
        }

        /**
         * 现在还剩多少（毫秒，≥0），顺手记下已经锁了多久。同一次开机按开机计时；换了一次开机，
         * 按上次记下的已锁时长加墙上时钟走过的（往回拨不算），并把新的开机计时当起点。
         */
        public long remaining(long nowElapsed, String nowBoot, long nowWall) {
            String b = nowBoot == null ? "" : nowBoot;
            if (b.equals(boot) && nowElapsed >= startElapsed) {
                accountedMs = Math.max(accountedMs, nowElapsed - startElapsed);
            } else {
                accountedMs += Math.max(0, nowWall - seenWall);
                // 新的一次开机：以后按这次的开机计时接着算
                boot = b;
                startElapsed = nowElapsed - accountedMs;
            }
            seenWall = nowWall;
            return Math.max(0, durMs - accountedMs);
        }

        public JSONObject toJson() throws JSONException {
            return new JSONObject().put("dur", durMs).put("el", startElapsed).put("boot", boot)
                    .put("acc", accountedMs).put("seen", seenWall);
        }

        public static Timer fromJson(JSONObject o) {
            Timer t = new Timer();
            if (o == null) return t;
            t.durMs = o.optLong("dur", 0);
            t.startElapsed = o.optLong("el", 0);
            t.boot = o.optString("boot", "");
            t.accountedMs = o.optLong("acc", 0);
            t.seenWall = o.optLong("seen", 0);
            return t;
        }
    }

    /** 各条心法一起算的那一段连续锁定。 */
    public static final class Chain {
        /** 这一段从几时开始锁（墙上时钟）；0＝现在没在一段里。 */
        public long runStart;
        /** 最后一把锁解开的时刻。 */
        public long lastEnd;
        /** 锁满 12 小时后，几时之前不许再锁。 */
        public long pauseUntil;

        /**
         * 要新锁 wantMs 这么久：返回实际能锁多久（这一段剩下的和 wantMs 取小），不许锁就返回 0。
         * 能锁就把这一段的起点定下来。anyActive＝现在还有别的锁没解开。
         */
        public long admit(long now, long wantMs, boolean anyActive) {
            if (now < pauseUntil) return 0;
            boolean joined = anyActive || (runStart > 0 && now - lastEnd <= GAP_MS);
            if (!joined) runStart = now;
            long left = runStart + MAX_MS - now;
            if (left <= 0) return 0;
            return Math.min(wantMs, left);
        }

        /** 所有锁都解开了（now 是解开的时刻）：锁满了这一段就开始 1 小时的不许再锁。 */
        public void allEnded(long now) {
            if (runStart <= 0) return;
            if (now - runStart >= MAX_MS - 60_000L) pauseUntil = now + PAUSE_MS;
            lastEnd = now;
        }

        /** 这一段锁满了没有（到点必须解开）。 */
        public boolean full(long now) {
            return runStart > 0 && now - runStart >= MAX_MS;
        }

        public JSONObject toJson() throws JSONException {
            return new JSONObject().put("start", runStart).put("end", lastEnd).put("pause", pauseUntil);
        }

        public static Chain fromJson(JSONObject o) {
            Chain c = new Chain();
            if (o == null) return c;
            c.runStart = o.optLong("start", 0);
            c.lastEnd = o.optLong("end", 0);
            c.pauseUntil = o.optLong("pause", 0);
            return c;
        }
    }

    /**
     * 「锁定到 HH:mm」换算成要锁多久：下一个 HH:mm（今天还没到就是今天，过了就是明天）。
     * 超过 12 小时按 12 小时（回读写明）。时刻写错返回 0。
     */
    public static long untilMs(String hhmm, long now, java.util.TimeZone tz) {
        int m = Schedule.minuteOfDay(hhmm);
        if (m < 0) return 0;
        int nowMin = Schedule.minuteOfDay(now, tz);
        java.util.Calendar c = java.util.Calendar.getInstance(tz);
        c.setTimeInMillis(now);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        c.set(java.util.Calendar.HOUR_OF_DAY, m / 60);
        c.set(java.util.Calendar.MINUTE, m % 60);
        if (m <= nowMin) c.add(java.util.Calendar.DAY_OF_MONTH, 1);
        return Math.min(MAX_MS, Math.max(0, c.getTimeInMillis() - now));
    }
}
