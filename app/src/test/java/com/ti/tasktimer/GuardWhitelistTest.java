package com.ti.tasktimer;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 必要工具名单：从偏好里挑包名，以及它跟账号走。 */
public class GuardWhitelistTest {

    @Test public void onlyTickedWhitelistKeysCount() {
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("wl_com.a", true);
        prefs.put("wl_com.b", false);
        prefs.put("wl_", true);
        prefs.put("enabled", true);
        prefs.put("wl_com.c", "true");
        assertEquals(new HashSet<>(Arrays.asList("com.a")), GuardWhitelist.packagesIn(prefs));
    }

    @Test public void appsPutIntoAnEnvironmentAreNotPresetEssentials() {
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("envapp_聊天|com.a", true);
        assertTrue(GuardWhitelist.inAnyEnv(WorkEnv.appsIn(prefs), "com.a"));
        assertFalse(GuardWhitelist.inAnyEnv(WorkEnv.appsIn(prefs), "com.b"));
    }

    @Test public void followsTheAccount() {
        assertTrue(SettingsSync.known("screenguard/wl_com.example"));
    }
}
