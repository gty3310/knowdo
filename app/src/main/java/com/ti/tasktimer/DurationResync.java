package com.ti.tasktimer;

/**
 * 时长对账的纯计算层（零 Android 依赖，可 JVM 单测）。
 *
 * 背景（2026-11-29 诊断 DIAG-duration-desync）：计时开始时计划时长被抄成快照存进
 * TimerState（totalSec／endAt），此后任务行 durationMinutes 的修改没有任何路径回写
 * 快照，悬浮窗分母、到点判定、结束催促全锚在旧值上。修法裁决：任务行是计划时长的
 * 唯一事实源，TimerState 是运行投影；投影靠「计划基线 planSnapSec 与任务行现值之差」
 * 对账平移。本类只做数学：算计划总秒数、算差值、按差值算平移后的运行/暂停字段；
 * 落点（写 TimerState、重排闹钟、收结束页）在 TimerService.handleDurationResync。
 *
 * 语义要点：
 * - 「改计划」与「临时加时（extend）」是两个语义：extend 只改 totalSec/endAt、不动
 *   基线；对账差值只认「新计划 − 基线」，所以加时后再改计划，两者叠加互不覆盖。
 * - 平移口径「已用不变」：startedAt 不动，endAt 与 totalSec 同步 ±delta。
 * - 已到点（endFired）后再改：新结束点回到未来 → 复活（清 endFired、回计时态，
 *   用户 2026-11-29 拍板）；仍在过去 → 只平移 totalSec（悬浮窗分母跟上新计划），
 *   endAt 不动——endAt 是 EndNag 武装时的 endKey，动了它催促链的严格相等门会
 *   误判「已处置」而错位，保持相等则催促链继续按原口径工作。
 */
public final class DurationResync {

    private DurationResync() {}

    /** 计划总秒数：有子任务时恒等于子任务之和（TaskItem 既有口径），否则 durationMinutes。 */
    public static int planSecOf(int durationMinutes, boolean hasSubtasks, int subtasksTotalMinutes) {
        int min = hasSubtasks ? Math.max(1, subtasksTotalMinutes) : Math.max(1, durationMinutes);
        return min * 60;
    }

    /** 对账差值（秒）：新计划 − 基线。0 表示无事可做。 */
    public static int deltaSec(int newPlanSec, int planSnapSec) {
        return newPlanSec - planSnapSec;
    }

    // ---------- 计时中平移 ----------

    public static final int ACT_NONE = 0;
    /** 普通平移：endAt/totalSec 同步 ±delta（新结束点在未来、或尚未到点时改小到已过点都走这里，后者由下一拍 tick 自然走结束流程）。 */
    public static final int ACT_SHIFT = 1;
    /** 已到点后改大、新结束点回到未来：平移并清 endFired，收起结束页回计时态。 */
    public static final int ACT_REVIVE = 2;
    /** 已到点后改完仍在过去：只平移 totalSec，endAt/endFired 不动（保 EndNag endKey 相等关系）。 */
    public static final int ACT_TOTAL_ONLY = 3;

    public static final class RunningResult {
        public int action = ACT_NONE;
        public long newEndAt;
        public int newTotalSec;
        /** 新过半点；-1＝不改动（已触发过半时过半点已无意义）。 */
        public long newHalfAt = -1;
        public boolean clearEndFired;
    }

    /**
     * 计时中按 delta 平移。halfAt 仅在未触发过半时按新总时长重算（锚 startedAt，
     * 抵扣开始的虚拟起点同样成立：已用＝now−startedAt 不变，中间点＝起点＋新总时长/2）。
     */
    public static RunningResult running(long now, long startedAt, long endAt, int totalSec,
                                        boolean halfFired, boolean endFired, int deltaSec) {
        RunningResult r = new RunningResult();
        r.newEndAt = endAt;
        r.newTotalSec = totalSec;
        if (deltaSec == 0) return r;
        int newTotal = totalSec + deltaSec;
        long shiftedEnd = endAt + deltaSec * 1000L;
        if (endFired) {
            if (shiftedEnd > now) {
                r.action = ACT_REVIVE;
                r.newEndAt = shiftedEnd;
                r.newTotalSec = newTotal;
                if (!halfFired) r.newHalfAt = startedAt + newTotal * 500L;
                r.clearEndFired = true;
            } else {
                r.action = ACT_TOTAL_ONLY;
                r.newTotalSec = newTotal;
            }
            return r;
        }
        r.action = ACT_SHIFT;
        r.newEndAt = shiftedEnd;
        r.newTotalSec = newTotal;
        if (!halfFired) r.newHalfAt = startedAt + newTotal * 500L;
        return r;
    }

    // ---------- 暂停中平移 ----------

    /**
     * 暂停槽按 delta 平移：p_totalSec ±delta，p_remainMs ±delta（下限 0——改小到
     * 剩余耗尽时恢复即到点，与队列重建 rewritePausedSub 的口径一致）。
     * 返回 {newTotalSec, newRemainMs}。
     */
    public static long[] paused(int pausedTotalSec, long pausedRemainMs, int deltaSec) {
        int newTotal = Math.max(1, pausedTotalSec + deltaSec);
        long newRemain = Math.max(0L, pausedRemainMs + deltaSec * 1000L);
        return new long[]{newTotal, newRemain};
    }
}
