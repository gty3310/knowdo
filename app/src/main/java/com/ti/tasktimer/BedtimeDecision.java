package com.ti.tasktimer;

/**
 * 心法「到点睡觉」的判断（P4 最小子集）：给定这一刻的时间、今晚的进度和感知，决定该出哪张卡。
 * 纯函数，不碰界面、不碰存储，可在 JVM 上单测。BedtimeLock 拿结果去交意图、改状态。
 *
 * 规则与搬家前 BedtimeLock.evaluate 一字不差：
 * - 不在「问点 → 解除点」之间：收卡、停巡查。
 * - 到点前：还没定时间、屏幕可用、没在通话 → 问几点睡；问卡开着但暂时不能出（灭屏/通话）→ 保持不动；其余收卡。
 * - 到点后、还没锁、没改过、允许改（最多推 &gt; 0）：不在放行页面 → 到点卡，否则收卡。
 * - 其余进入锁定（第一次进入时 markLocked）：不在放行页面 → 锁卡，否则收卡。
 * - 要盖屏但用户还没选过白名单（needPick）：到点卡、锁卡换成白名单弹窗。
 */
final class BedtimeDecision {

    static final int NONE = 0, ASK = 1, CONFIRM = 2, LOCK = 3, PICK = 4, KEEP = -1;

    static final int ST_NONE = 0, ST_SET = 1, ST_CHANGED = 2, ST_LOCKED = 3;

    final int ui;             // 想要的卡；KEEP＝维持现状
    final boolean inWindow;   // 在问点到解除点之间（要巡查）
    final boolean markLocked; // 这一刻第一次进入锁定

    private BedtimeDecision(int ui, boolean inWindow, boolean markLocked) {
        this.ui = ui;
        this.inWindow = inWindow;
        this.markLocked = markLocked;
    }

    /** 带白名单弹窗：本该出到点卡或锁卡、而白名单还没选过时，先出弹窗。 */
    static BedtimeDecision decide(long now, long askAt, long bedAt, long unlockAt,
                                  int stage, int maxDelay, boolean screenOk, boolean inCall,
                                  boolean allowed, boolean askShowing, boolean needPick) {
        BedtimeDecision d = decide(now, askAt, bedAt, unlockAt, stage, maxDelay, screenOk, inCall,
                allowed, askShowing);
        if (needPick && (d.ui == CONFIRM || d.ui == LOCK)) {
            return new BedtimeDecision(PICK, d.inWindow, d.markLocked);
        }
        return d;
    }

    /**
     * @param askShowing 问卡现在是不是正开着
     * @param allowed    前台是不是放行页面
     */
    static BedtimeDecision decide(long now, long askAt, long bedAt, long unlockAt,
                                  int stage, int maxDelay, boolean screenOk, boolean inCall,
                                  boolean allowed, boolean askShowing) {
        if (now < askAt || now >= unlockAt) return new BedtimeDecision(NONE, false, false);
        boolean canShow = screenOk && !inCall;
        if (now < bedAt) {
            if (stage == ST_NONE && canShow) return new BedtimeDecision(ASK, true, false);
            if (!askShowing || stage != ST_NONE) return new BedtimeDecision(NONE, true, false);
            return new BedtimeDecision(KEEP, true, false);
        }
        if (stage < ST_LOCKED && stage != ST_CHANGED && maxDelay > 0) {
            return new BedtimeDecision(canShow && !allowed ? CONFIRM : NONE, true, false);
        }
        return new BedtimeDecision(canShow && !allowed ? LOCK : NONE, true, stage != ST_LOCKED);
    }
}
