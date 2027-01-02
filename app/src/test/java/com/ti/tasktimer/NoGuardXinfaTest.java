package com.ti.tasktimer;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 免监测任务里心法停不停（NoGuardXinfa.decide）。 */
public class NoGuardXinfaTest {

    @Test public void pausesOnlyScreenRulesNotKeptDuringNoGuardTask() {
        assertTrue(NoGuardXinfa.decide(true, true, false));
        assertFalse("保留了就照常", NoGuardXinfa.decide(true, true, true));
        assertFalse("不看屏幕的照常", NoGuardXinfa.decide(true, false, false));
        assertFalse("平时不停", NoGuardXinfa.decide(false, true, false));
    }

    @Test public void legacyDeclarations() {
        assertTrue(Xinfa.byId("distract").watchesScreen());
        assertTrue(Xinfa.byId(WechatVideoWatch.XINFA_ID).watchesScreen());
        assertFalse("到点睡觉按钟点锁，不看屏幕", Xinfa.byId(BedtimeLock.XINFA_ID).watchesScreen());
    }
}
