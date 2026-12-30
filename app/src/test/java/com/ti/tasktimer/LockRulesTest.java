package com.ti.tasktimer;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class LockRulesTest {
    static final Set<String> HOMES = Collections.singleton("com.miui.home");

    static boolean passes(String pkg, boolean userAllowed) {
        return LockRules.passes(pkg, null, HOMES, "my.dialer", userAllowed);
    }

    @Test public void homePhoneAndClockAlwaysPass() {
        assertTrue(passes("com.miui.home", false));
        assertTrue(passes("my.dialer", false));
        assertTrue(passes("com.android.incallui", false));
        assertTrue(passes("com.google.android.deskclock", false));
    }

    @Test public void userAllowedAppPassesOthersDoNot() {
        assertTrue(passes("my.own.alarm", true));
        assertFalse(passes("my.own.alarm", false));
        assertFalse(passes("com.android.settings", false));
        assertFalse(passes(null, true));
    }

    @Test public void wechatChatPassesButNotFeeds() {
        assertTrue(LockRules.passes(BedtimeRules.WECHAT, "com.tencent.mm.ui.LauncherUI", HOMES, null, false));
        assertFalse(LockRules.passes(BedtimeRules.WECHAT, "com.tencent.mm.plugin.finder.ui.FinderHomeUI",
                HOMES, null, false));
    }

    @Test public void onlyTheDefaultLauncherCounts() {
        assertEquals(Collections.singleton("a.home"),
                LockRules.homes("a.home", Arrays.asList("a.home", "b.home")));
    }

    @Test public void noDefaultLauncherTakesAllButSettings() {
        assertEquals(new HashSet<>(Arrays.asList("a.home", "b.home")),
                LockRules.homes("android", Arrays.asList("a.home", "com.android.settings", "b.home")));
        assertTrue(LockRules.homes(null, Arrays.asList("com.android.settings")).isEmpty());
    }
}
