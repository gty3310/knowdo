package com.ti.tasktimer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * ScreenOffPolicy 纯决策层测试（纯 JVM，不碰 Android）：决策表全部分支——
 * 亮屏不拦／熄屏＋任务声音例外必响／熄屏＋普通任务按两开关（含默认组合）。
 * 跑法与 MdTextTest 相同：javac + JUnitCore 直跑（被测类取构建产物）。
 */
public class ScreenOffPolicyTest {

    private static void expect(boolean sound, boolean vibrate,
                               boolean screenOn, boolean soundAllowed,
                               boolean vibrateAllowed, boolean exception) {
        ScreenOffPolicy.Decision d = ScreenOffPolicy.decide(
                screenOn, soundAllowed, vibrateAllowed, exception);
        assertEquals("sound", sound, d.sound);
        assertEquals("vibrate", vibrate, d.vibrate);
    }

    // ---------- 亮屏：全按现状，开关与例外都不拦 ----------

    @Test public void screenOnAlwaysAllows() {
        expect(true, true, true, false, false, false);
        expect(true, true, true, true, true, false);
        expect(true, true, true, false, true, true);
        expect(true, true, true, true, false, false);
    }

    // ---------- 熄屏＋任务设了「声音」（闹钟例外）：必响，开关管不到 ----------

    @Test public void screenOffExceptionAlwaysSounds() {
        expect(true, true, false, false, false, true);
        expect(true, true, false, false, true, true);
        expect(true, true, false, true, false, true);
        expect(true, true, false, true, true, true);
    }

    // ---------- 熄屏＋普通任务：按两个开关，四种组合全覆盖 ----------

    @Test public void screenOffPlainFollowsSwitches() {
        expect(true, true, false, true, true, false);
        expect(true, false, false, true, false, false);
        expect(false, false, false, false, false, false);
    }

    @Test public void screenOffPlainDefaultIsVibrateOnly() {
        // 出厂默认：允许声音关、允许震动开 → 只震不出声（用户 2026-12-02 亲定）
        expect(false, true, false, false, true, false);
    }
}
