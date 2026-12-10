package com.ti.tasktimer.engine;

import java.util.List;

/**
 * 仲裁规则（设计 3.4），纯函数：给定当前局面和一个新意图，决定它的结局。纯 Java，可单测。
 *
 * 判定顺序：
 * 1. 过期 → DROP
 * 2. 通话中且不是安全类 → QUEUE（挂断后再出）
 * 3. 情境压制：睡觉时段里，硬规矩以下 → SUPPRESS
 * 4. 打扰预算：硬规矩以下、近一小时已打断次数达上限 → SUPPRESS
 * 5. 有卡在显且 mergeKey 相同 → MERGE
 * 6. 有卡在显：新意图优先级更高 → PREEMPT（在显的回队列），否则 QUEUE
 * 7. 否则 SHOW
 */
public final class ArbiterPolicy {

    public enum Verdict { SHOW, PREEMPT, QUEUE, MERGE, SUPPRESS, DROP }

    public static final int DEFAULT_BUDGET_PER_HOUR = 6;
    public static final String SITUATION_SLEEPING = "sleeping";

    public static final class Decision {
        public final Verdict verdict;
        public final String reason;
        Decision(Verdict v, String reason) { this.verdict = v; this.reason = reason; }
        @Override public String toString() { return verdict + "(" + reason + ")"; }
    }

    /** 局面快照。 */
    public static final class Situation {
        public final XIntent showing;      // 正在显示的，可为 null
        public final boolean inCall;
        public final String situation;     // 如 "sleeping"；可为 null
        public final int interruptsLastHour;
        public final int budgetPerHour;
        public final long now;

        public Situation(XIntent showing, boolean inCall, String situation,
                         int interruptsLastHour, int budgetPerHour, long now) {
            this.showing = showing;
            this.inCall = inCall;
            this.situation = situation;
            this.interruptsLastHour = interruptsLastHour;
            this.budgetPerHour = budgetPerHour;
            this.now = now;
        }
    }

    private ArbiterPolicy() {}

    public static Decision decide(Situation s, XIntent in) {
        if (in.expired(s.now)) return new Decision(Verdict.DROP, "expired");
        if (s.inCall && in.priority < XIntent.PRI_SAFETY) return new Decision(Verdict.QUEUE, "in_call");
        if (SITUATION_SLEEPING.equals(s.situation) && !in.isHard())
            return new Decision(Verdict.SUPPRESS, "sleeping");
        if (!in.isHard() && s.interruptsLastHour >= s.budgetPerHour)
            return new Decision(Verdict.SUPPRESS, "budget");
        if (s.showing != null) {
            if (in.mergeKey != null && in.mergeKey.equals(s.showing.mergeKey))
                return new Decision(Verdict.MERGE, "same_merge_key");
            if (in.priority > s.showing.priority) return new Decision(Verdict.PREEMPT, "higher_priority");
            return new Decision(Verdict.QUEUE, "busy");
        }
        return new Decision(Verdict.SHOW, "free");
    }

    /**
     * 从队列里挑下一个该出的：优先级最高、未过期；同优先级先来先出。没有返回 null。
     * 不修改列表。
     */
    public static XIntent pickNext(List<XIntent> queue, long now) {
        XIntent best = null;
        for (XIntent x : queue) {
            if (x.expired(now)) continue;
            if (best == null || x.priority > best.priority) best = x;
        }
        return best;
    }
}
