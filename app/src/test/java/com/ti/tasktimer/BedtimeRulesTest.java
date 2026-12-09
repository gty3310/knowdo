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
        assertEquals(60, r.maxDelayMin);
        assertEquals(6 * 60, r.unlockMin);
    }

    @Test public void editsChangeRules() {
        String t = defaultZh().replace("晚上 10:30 问", "晚上十点问").replace("最多再推 60 分钟", "最多再推半小时")
                .replace("到早上 6:00 解除", "到早上 7 点半解除");
        BedtimeRules r = BedtimeRules.parse(t);
        assertEquals(22 * 60, r.askMin);
        assertEquals(60, r.maxDelayMin); // 「半小时」认不出 → 默认
        assertEquals(7 * 60 + 30, r.unlockMin);
        BedtimeRules r2 = BedtimeRules.parse(defaultZh().replace("最多再推 60 分钟", "最多再推 0 分钟"));
        assertEquals(0, r2.maxDelayMin);
        BedtimeRules r3 = BedtimeRules.parse(defaultZh().replace("最多再推 60 分钟", "最多再推 1 小时"));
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

    @Test public void nightOfIsPreviousDayBeforeNoon() {
        Calendar oneAm = day(2026, 12, 10);
        oneAm.set(Calendar.HOUR_OF_DAY, 1);
        assertEquals(9, BedtimeRules.nightOf(oneAm.getTimeInMillis()).get(Calendar.DAY_OF_MONTH));
        Calendar elevenPm = day(2026, 12, 9);
        elevenPm.set(Calendar.HOUR_OF_DAY, 23);
        assertEquals(9, BedtimeRules.nightOf(elevenPm.getTimeInMillis()).get(Calendar.DAY_OF_MONTH));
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
    }
}
