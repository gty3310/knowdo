package com.ti.tasktimer;

import static org.junit.Assert.*;

import java.util.Calendar;
import org.junit.Test;

public class BedtimeRulesTest {

    private static String defaultZh() {
        return Xinfa.byId(BedtimeLock.XINFA_ID).triggerZh;
    }

    @Test public void defaultTextParsesToDefaults() {
        BedtimeRules r = BedtimeRules.parse(defaultZh());
        assertEquals(22 * 60 + 30, r.askMin);
        assertEquals(120, r.maxDelayMin);
        assertEquals(6 * 60, r.unlockMin);
    }

    @Test public void editsChangeRules() {
        String t = defaultZh().replace("晚上 10:30 问", "晚上十点问").replace("最多再推 120 分钟", "最多再推半小时")
                .replace("到早上 6:00 解除", "到早上 7 点半解除");
        BedtimeRules r = BedtimeRules.parse(t);
        assertEquals(22 * 60, r.askMin);
        assertEquals(120, r.maxDelayMin); // 「半小时」认不出 → 默认
        assertEquals(7 * 60 + 30, r.unlockMin);
        BedtimeRules r2 = BedtimeRules.parse(defaultZh().replace("最多再推 120 分钟", "最多再推 0 分钟"));
        assertEquals(0, r2.maxDelayMin);
        BedtimeRules r3 = BedtimeRules.parse(defaultZh().replace("最多再推 120 分钟", "最多再推 1 小时"));
        assertEquals(60, r3.maxDelayMin);
    }

    @Test public void englishFallsBack() {
        assertSame(BedtimeRules.DEFAULT, BedtimeRules.parse("ask at 10:30 pm"));
    }

    private static Calendar day(int y, int m, int d) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d, 0, 0, 0);
        return c;
    }

    @Test public void planBeforeAndAfterMidnight() {
        BedtimeRules r = BedtimeRules.DEFAULT;
        Calendar n = day(2026, 12, 9);
        BedtimeRules.Plan p = r.plan(n, 23 * 60 + 30);
        assertEquals(BedtimeRules.at(n, 0, 22 * 60 + 30), p.askAt);
        assertEquals(BedtimeRules.at(n, 0, 23 * 60 + 30), p.bedAt);
        assertEquals(BedtimeRules.at(n, 1, 6 * 60), p.unlockAt);
        BedtimeRules.Plan q = r.plan(n, 30); // 00:30
        assertEquals(BedtimeRules.at(n, 1, 30), q.bedAt);
        assertEquals(BedtimeRules.at(n, 1, 6 * 60), q.unlockAt);
        BedtimeRules.Plan e = r.plan(n, 21 * 60); // 比问的时间还早
        assertEquals(e.askAt, e.bedAt);
    }

    @Test public void nightFollowsLogicalDayButKeepsLastNightUntilUnlock() {
        // 日界 04:00、解锁 06:00：05:00 时逻辑日已是 11 日，但 10 日那一晚还没解锁，仍算 10 日
        BedtimeRules r = BedtimeRules.DEFAULT;
        long unlock10 = r.plan(BedtimeRules.dayStart("2026-12-10"), 23 * 60 + 30).unlockAt;
        Calendar five = day(2026, 12, 11);
        five.set(Calendar.HOUR_OF_DAY, 5);
        assertEquals("2026-12-10", BedtimeRules.pickNight("2026-12-11", "2026-12-10", "2026-12-10",
                unlock10, five.getTimeInMillis()));
        // 06:30 已过解锁点：换到 11 日
        Calendar sixThirty = day(2026, 12, 11);
        sixThirty.set(Calendar.HOUR_OF_DAY, 6);
        sixThirty.set(Calendar.MINUTE, 30);
        assertEquals("2026-12-11", BedtimeRules.pickNight("2026-12-11", "2026-12-10", "2026-12-10",
                unlock10, sixThirty.getTimeInMillis()));
        // 存的不是上一晚（比如昨晚心法没开）：直接用今天
        assertEquals("2026-12-11", BedtimeRules.pickNight("2026-12-11", "2026-12-10", "2026-12-08",
                unlock10, five.getTimeInMillis()));
        // 01:00 逻辑日还是 10 日：存的也是 10 日，就是 10 日
        assertEquals("2026-12-10", BedtimeRules.pickNight("2026-12-10", "2026-12-09", "2026-12-10",
                0, five.getTimeInMillis()));
        assertEquals(10, BedtimeRules.dayStart("2026-12-10").get(Calendar.DAY_OF_MONTH));
    }

    @Test public void allowList() {
        assertTrue(BedtimeRules.allowed("com.tencent.mm", "com.tencent.mm.ui.chatting.ChattingUI"));
        assertTrue(BedtimeRules.allowed("com.tencent.mm", "com.tencent.mm.ui.LauncherUI"));
        assertTrue(BedtimeRules.allowed("com.tencent.mm", "com.tencent.mm.plugin.voip.ui.VideoActivity"));
        assertFalse(BedtimeRules.allowed("com.tencent.mm", "com.tencent.mm.plugin.finder.ui.FinderHomeAffinityUI"));
        assertFalse(BedtimeRules.allowed("com.tencent.mm", "com.tencent.mm.plugin.sns.ui.SnsTimeLineUI"));
        assertFalse(BedtimeRules.allowed("com.tencent.mm", "com.tencent.mm.plugin.webview.ui.tools.WebViewUI"));
        assertFalse(BedtimeRules.allowed("com.tencent.mm", "com.tencent.mm.plugin.appbrand.ui.AppBrandUI"));
        assertTrue(BedtimeRules.allowed("com.google.android.dialer", null));
        assertTrue(BedtimeRules.allowed("com.android.incallui", null));
        assertTrue(BedtimeRules.allowed("com.google.android.deskclock", null));
        assertTrue(BedtimeRules.allowed("com.android.deskclock", null));
        assertTrue(BedtimeRules.allowed("com.sec.android.app.clockpackage", null));
        assertFalse(BedtimeRules.allowed("com.android.settings", null));
        assertFalse(BedtimeRules.allowed("com.google.android.apps.nexuslauncher", null));
        assertFalse(BedtimeRules.allowed("com.ss.android.ugc.aweme", null));
        // 仿冒包名：名字里带 clock / dialer 也不放行
        assertFalse(BedtimeRules.allowed("com.evil.deskclock.video", null));
        assertFalse(BedtimeRules.allowed("com.fake.dialer", null));
        assertFalse(BedtimeRules.allowed("com.game.alarmclockpro", null));
        // 名单外的厂商时钟：只有「像时钟/电话」这一半在纯逻辑里判，另一半（系统预装）在 BedtimeLock 里判
        assertTrue(BedtimeRules.looksLikeClockOrPhone("com.miui.alarmclock"));
        assertTrue(BedtimeRules.looksLikeClockOrPhone("com.vivo.dialer"));
        assertFalse(BedtimeRules.looksLikeClockOrPhone("com.ss.android.ugc.aweme"));
        assertFalse(BedtimeRules.looksLikeClockOrPhone("com.tencent.mm"));
    }

    // ---- 测试快进：到点由卡上选的时间决定，和手机时钟一致 ----
    private static long at(int h, int m) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(2026, java.util.Calendar.DECEMBER, 12, h, m, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    @org.junit.Test public void testPlanFollowsChosenBedTime() {
        long ask = at(23, 45) + 17_000; // 问点带秒数
        BedtimeRules.Plan p = BedtimeRules.testPlan(ask, 23 * 60 + 50);
        assertEquals(ask, p.askAt);
        assertEquals(at(23, 50), p.bedAt);
        assertEquals(at(23, 50) + 12 * 60_000L, p.unlockAt);
    }

    @org.junit.Test public void testPlanCrossesMidnightAndEarlierPickIsDueNow() {
        long ask = at(23, 45);
        assertEquals(at(23, 45) + 62 * 60_000L, BedtimeRules.testPlan(ask, 47).bedAt);   // 0:47
        assertEquals(ask, BedtimeRules.testPlan(ask, 23 * 60 + 30).bedAt);               // 比问点早：问完就到点
        assertEquals(ask, BedtimeRules.testPlan(ask, 23 * 60 + 45).bedAt);              // 同一分钟
        assertEquals(at(23, 45) + 62 * 60_000L, BedtimeRules.testPlan(ask, 47 + 1440).bedAt); // 超过 1440 的也按一天内算
    }
}
