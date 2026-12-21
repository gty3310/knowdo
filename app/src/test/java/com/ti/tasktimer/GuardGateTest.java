package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

/** issue #27 免监测总闸的纯判定：只有「在计时＋当前任务带标记」才免监测。 */
public class GuardGateTest {

    private static TaskItem task(boolean noGuard) {
        TaskItem t = new TaskItem();
        t.noGuard = noGuard;
        return t;
    }

    @Test public void suppressedOnlyWhenRunningMarkedTask() {
        assertTrue(GuardGate.decide(true, task(true)));
        assertFalse(GuardGate.decide(true, task(false)));
        assertFalse(GuardGate.decide(false, task(true))); // 暂停/未计时恒不免
        assertFalse(GuardGate.decide(true, null));         // 查不到任务回落为监测
        assertFalse(GuardGate.decide(false, null));
    }

    @Test public void pauseSentinelUnaffected() {
        // 哨兵任务是采样时合成的内存对象，noGuard 缺省 false，判定恒假
        TaskItem sentinel = new TaskItem();
        sentinel.pauseGuard = true;
        assertFalse(GuardGate.decide(true, sentinel));
    }
}
