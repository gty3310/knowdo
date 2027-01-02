package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public class ForceExitTest {
    @Test
    public void defaultIsWalk250() {
        assertEquals(ForceExit.WALK, ForceExit.norm(null));
        assertEquals(ForceExit.WALK, ForceExit.norm("别的"));
        assertEquals(ForceExit.NONE, ForceExit.norm("none"));
        assertEquals(250, ForceExit.clamp(ForceExit.WALK, 0));
        assertEquals(30, ForceExit.clamp(ForceExit.TYPE, 0));
        assertEquals(5, ForceExit.clamp(ForceExit.WAIT, 0));
        assertEquals(120, ForceExit.clamp(ForceExit.WAIT, 999));
        assertEquals(400, ForceExit.clamp(ForceExit.WALK, 400));
    }

    @Test
    public void typedTextIgnoresSpacesAndCase() {
        String target = ForceExit.random(30, new Random(1));
        assertEquals(30, target.length());
        assertTrue(ForceExit.matches(" " + target.substring(0, 5).toUpperCase() + " " + target.substring(5), target));
        assertFalse(ForceExit.matches(target.substring(1), target));
        assertFalse(ForceExit.matches(null, target));
    }

    @Test
    public void walkCountsSteadyStepsOnly() {
        ForceExit.Walk w = new ForceExit.Walk(0);
        for (int i = 0; i < 9; i++) w.step(i * 500L);
        assertEquals(0, w.counted);          // 连着不够 10 步
        w.step(9 * 500L);
        assertEquals(10, w.counted);
        w.step(10 * 500L);
        assertEquals(11, w.counted);
        w.step(20_000L);                     // 停了一会
        assertEquals(11, w.counted);
        for (int i = 1; i < 50; i++) w.step(20_000L + i * 100L); // 太快：乱晃
        assertEquals(11, w.counted);
    }

    @Test
    public void aRemoteStartIsHandledOncePerRun() {
        assertFalse(ForceMode.handled("a", "", 0, 100, false));    // 还没处理过
        assertTrue(ForceMode.handled("a", "a", 200, 100, false));  // 对账回声
        assertTrue(ForceMode.handled("a", "a", 200, 300, true));   // 暂停很久后继续，不再锁
        assertFalse(ForceMode.handled("a", "a", 200, 300, false)); // 上一轮过期了的新开始
        assertFalse(ForceMode.handled("b", "a", 200, 100, true));  // 换了任务
    }

    @Test
    public void onlyCallScreensOfChatAppsAreCallScreens() {
        assertTrue(LockRules.isCallScreen("com.tencent.mm", "com.tencent.mm.plugin.voip.ui.VideoActivity"));
        assertTrue(LockRules.isCallScreen("com.tencent.mm", "com.tencent.mm.plugin.multitalk.ui.MultiTalkMainUI"));
        assertTrue(LockRules.isCallScreen("com.whatsapp", "com.whatsapp.calling.VoipActivityV2"));
        assertTrue(LockRules.isCallScreen("org.thoughtcrime.securesms",
                "org.thoughtcrime.securesms.components.webrtc.v2.CallActivity"));
        assertFalse(LockRules.isCallScreen("com.tencent.mm", "com.tencent.mm.ui.LauncherUI"));
        assertFalse(LockRules.isCallScreen("com.tencent.mm", "com.tencent.mm.ui.chatting.ChattingUI"));
        assertFalse(LockRules.isCallScreen("com.whatsapp", "com.whatsapp.HomeActivity"));
        assertFalse(LockRules.isCallScreen("com.android.chrome", "org.voip.VoipActivity"));
        assertFalse(LockRules.isCallScreen("com.tencent.mm", null));
    }

    @Test
    public void forcedModeAllowsOnlyEnvironmentAppsAndCalls() {
        Map<String, Set<String>> envs = new HashMap<>();
        envs.put("冥想", new HashSet<>(Arrays.asList("com.interaxon.muse", "com.brainfm.app")));
        envs.put("社交", new HashSet<>(Collections.singletonList("com.tencent.mm")));
        Set<String> apps = ForceMode.allowed(envs, Arrays.asList(ForceMode.TAG, "冥想"));
        assertEquals(new HashSet<>(Arrays.asList("com.interaxon.muse", "com.brainfm.app")), apps);
        assertTrue(ForceMode.forced(Arrays.asList("冥想", ForceMode.TAG)));
        assertFalse(ForceMode.forced(Collections.singletonList("冥想")));

        Set<String> always = Collections.singleton("sms");
        for (String ok : new String[]{"com.interaxon.muse", "sms", "self",
                "com.google.android.dialer", "com.google.android.deskclock"}) {
            assertTrue(ok, LockRules.passesForced(ok, "self", apps, always));
        }
        for (String no : new String[]{"com.tencent.mm", "com.android.settings", "com.android.chrome", "com.miui.home"}) {
            assertFalse(no, LockRules.passesForced(no, "self", apps, always));
        }
    }

    @Test
    public void mostUsedTakesTheLongestAmongTheAllowedOnly() {
        java.util.Map<String, Long> time = new java.util.HashMap<>();
        time.put("a", 10L);
        time.put("b", 30L);
        time.put("c", 20L);
        time.put("zero", 0L);
        time.put("not.allowed", 99L);
        org.junit.Assert.assertEquals(java.util.Arrays.asList("b", "c"),
                ForceMode.mostUsed(java.util.Arrays.asList("a", "b", "c", "zero", "never"), time, 2));
    }

    @Test
    public void usedInThisTaskComesFirstThenMostUsed() {
        java.util.Map<String, Long> time = new java.util.HashMap<>();
        time.put("a", 10L);
        time.put("b", 30L);
        time.put("c", 20L);
        time.put("gone", 99L);
        java.util.List<String> open = java.util.Arrays.asList("a", "b", "c", "d", "gemini");
        // 用过的在前（哪怕系统记录里没有它），不在能开名单里的不出现，也不重复
        org.junit.Assert.assertEquals(java.util.Arrays.asList("gemini", "a", "b", "c"),
                ForceUse.rank(open, java.util.Arrays.asList("gemini", "gone", "a"), time, 5));
        org.junit.Assert.assertEquals(java.util.Arrays.asList("gemini", "a", "b"),
                ForceUse.rank(open, java.util.Arrays.asList("gemini", "a"), time, 3));
        org.junit.Assert.assertEquals(java.util.Arrays.asList("c", "a", "b"),
                ForceUse.push(java.util.Arrays.asList("a", "c", "b"), "c", 5));
        org.junit.Assert.assertEquals(java.util.Arrays.asList("d", "a"),
                ForceUse.push(java.util.Arrays.asList("a", "c"), "d", 2));
    }
}
