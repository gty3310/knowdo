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
import java.util.Set;

public class NewAppsTest {
    private static Set<String> set(String... s) {
        return new HashSet<>(Arrays.asList(s));
    }

    @Test
    public void firstLookAsksAboutNothing() {
        assertTrue(NewApps.fresh(null, set("a", "b")).isEmpty());
        assertEquals(Collections.singleton("c"), NewApps.fresh(set("a", "b"), set("a", "c")));
    }

    @Test
    public void anAnswerOnAnyPhoneStopsTheQuestion() {
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("wl_ticked", true);
        prefs.put("wl_declined", false);
        prefs.put("envapp_写代码|in.env", true);
        assertTrue(NewApps.classified(prefs, "ticked"));
        assertTrue(NewApps.classified(prefs, "declined"));
        assertTrue(NewApps.classified(prefs, "in.env"));
        assertFalse(NewApps.classified(prefs, "new.one"));
    }
}
