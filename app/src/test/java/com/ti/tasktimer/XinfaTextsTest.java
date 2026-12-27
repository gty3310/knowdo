package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class XinfaTextsTest {

    @Test public void slotsAreUniqueAndHaveDefaults() {
        Set<String> ids = new HashSet<>();
        for (XinfaTexts.Slot s : XinfaTexts.SLOTS) {
            assertTrue(s.id, ids.add(s.id));
            assertFalse(s.id, s.def().trim().isEmpty());
        }
        assertEquals(9, XinfaTexts.of(BedtimeLock.XINFA_ID).size());
        assertEquals(13, XinfaTexts.of(WechatVideoWatch.XINFA_ID).size());
        assertEquals(4, XinfaTexts.of("distract").size());
    }

    @Test public void variablesAreFilledAndMayBeDeleted() {
        assertEquals("到点了 · 23:00", XinfaTexts.fill("到点了 · {time}", "time", "23:00"));
        assertEquals("该睡了", XinfaTexts.fill("该睡了", "time", "23:00"));
        assertEquals("", XinfaTexts.fill(null, "n", "3"));
    }

    @Test public void distractPromptKeepsTheFixedLine() {
        assertTrue(XinfaTexts.distractSystem(null).endsWith(XinfaTexts.DISTRACT_PROMPT_FIXED));
    }
}
