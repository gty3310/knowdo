package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

public class OneVideoRulesTest {

    private static String defaultZh() {
        return Xinfa.byId(WechatVideoWatch.XINFA_ID).triggerZh;
    }

    @Test public void defaultTriggerTextParsesToDefaults() {
        OneVideoRules r = OneVideoRules.parse(defaultZh());
        OneVideoRules d = OneVideoRules.DEFAULT;
        assertEquals(d.passPurposeful, r.passPurposeful);
        assertEquals(d.reaskS, r.reaskS);
        assertEquals(d.justLookStreak, r.justLookStreak);
        assertEquals(d.fastStreak, r.fastStreak);
        assertEquals(d.fastS, r.fastS);
        assertEquals(d.midWaitS, r.midWaitS);
        assertEquals(d.heavyMin, r.heavyMin);
        assertEquals(d.heavyWhenTimer, r.heavyWhenTimer);
        assertEquals(d.breathS, r.breathS);
    }

    @Test public void editingNumbersChangesRules() {
        String t = defaultZh().replace("满 10 分钟", "满 5 分钟").replace("连着 3 个不到 10 秒", "连着两个不到十五秒")
                .replace("呼吸 10 秒", "呼吸二十秒").replace("300 秒没问过", "60 秒没问过");
        OneVideoRules r = OneVideoRules.parse(t);
        assertEquals(5, r.heavyMin);
        assertEquals(2, r.fastStreak);
        assertEquals(15, r.fastS);
        assertEquals(20, r.breathS);
        assertEquals(60, r.reaskS);
    }

    @Test public void deletingSwitchSentencesTurnsThemOff() {
        String t = defaultZh().replace("朋友发来的、搜出来的视频，第一个直接放行。", "").replace("，或正在计时做事", "");
        OneVideoRules r = OneVideoRules.parse(t);
        assertFalse(r.passPurposeful);
        assertFalse(r.heavyWhenTimer);
    }

    @Test public void englishTextFallsBackToDefault() {
        assertSame(OneVideoRules.DEFAULT, OneVideoRules.parse("anything in English"));
    }

    @Test public void chineseNumerals() {
        assertEquals(2, OneVideoRules.num("两"));
        assertEquals(10, OneVideoRules.num("十"));
        assertEquals(15, OneVideoRules.num("十五"));
        assertEquals(20, OneVideoRules.num("二十"));
        assertEquals(37, OneVideoRules.num("37"));
    }

    @Test public void tiers() {
        OneVideoRules d = OneVideoRules.DEFAULT;
        assertEquals(WechatVideoWatch.LIGHT, WechatVideoWatch.tierFor(d, 60_000, false, 0, 0));
        assertEquals(WechatVideoWatch.MID, WechatVideoWatch.tierFor(d, 60_000, false, 3, 0));
        assertEquals(WechatVideoWatch.MID, WechatVideoWatch.tierFor(d, 60_000, false, 0, 2));
        assertEquals(WechatVideoWatch.HEAVY, WechatVideoWatch.tierFor(d, 10 * 60_000, false, 0, 0));
        assertEquals(WechatVideoWatch.HEAVY, WechatVideoWatch.tierFor(d, 0, true, 0, 0));
    }

    @Test public void classifyAndEntry() {
        assertEquals(1, WechatVideoWatch.classify("com.tencent.mm.plugin.finder.ui.FinderHomeAffinityUI"));
        assertEquals(2, WechatVideoWatch.classify("com.tencent.mm.plugin.webview.ui.tools.WebViewUI"));
        assertEquals(0, WechatVideoWatch.classify("com.tencent.mm.ui.LauncherUI"));
        assertEquals(-1, WechatVideoWatch.classify("android.widget.FrameLayout"));
        assertTrue(WechatVideoWatch.purposefulFrom("com.tencent.mm.ui.chatting.ChattingUI"));
        assertTrue(WechatVideoWatch.purposefulFrom("com.tencent.mm.plugin.fts.ui.FTSMainUI"));
        assertFalse(WechatVideoWatch.purposefulFrom("com.tencent.mm.ui.LauncherUI"));
    }

    /** 心法积木「朋友发来的视频」（4d）：只认从聊天点进来的，搜一搜不算。 */
    @Test public void sharedComesFromAChatOnly() {
        assertTrue(WechatVideoWatch.fromChat("com.tencent.mm.ui.chatting.ChattingUI"));
        assertFalse(WechatVideoWatch.fromChat("com.tencent.mm.plugin.fts.ui.FTSMainUI"));
        assertFalse(WechatVideoWatch.fromChat(null));
        // 不在视频号里：读不到连续几次（-1），也不算在看朋友发来的
        assertEquals(-1, WechatVideoWatch.justLookStreak());
        assertFalse(WechatVideoWatch.sharedVideo());
    }
}
