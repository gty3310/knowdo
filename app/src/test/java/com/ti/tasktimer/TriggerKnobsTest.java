package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class TriggerKnobsTest {

    private static final String BED = TriggerKnobs.BEDTIME_ZH;
    private static final String VID = TriggerKnobs.ONE_VIDEO_ZH;

    private static final String[] BED_TEXTS = {
        BED,
        "晚上十点半问我几点睡，到点最多再推 2 小时，早上六点解除。我自己加的话不要动",
        "晚上 11 点问。最多再推 30 分。早上 7:15 解除",
        "我只想要早点睡",
    };

    private static final String[] VID_TEXTS = {
        VID,
        "连续三次「只是想看看」就提醒。连着 5 个视频都不到 8 秒。等 10 秒。满 20 分钟。呼吸 15 秒。60 秒没问",
        "随便看看",
    };

    @Test public void everyBedtimeKnobRoundTrips() {
        int[][] vals = {{21 * 60 + 45, 23 * 60, 18 * 60}, {0, 45, 180}, {5 * 60, 7 * 60 + 30, 0}};
        for (String t : BED_TEXTS) {
            for (int k = 0; k < TriggerKnobs.BEDTIME.length; k++) {
                for (int v : vals[k]) {
                    String knob = TriggerKnobs.BEDTIME[k];
                    String out = TriggerKnobs.set(t, BED, knob, v);
                    assertNotNull(knob + "=" + v + " on " + t, out);
                    assertEquals(v, TriggerKnobs.get(out, knob));
                }
            }
        }
    }

    @Test public void everyOneVideoKnobRoundTrips() {
        for (String t : VID_TEXTS) {
            for (String knob : TriggerKnobs.ONE_VIDEO) {
                int[] rg = TriggerKnobs.range(knob);
                int[] vs = TriggerKnobs.isSwitch(knob) ? new int[] {0, 1} : new int[] {rg[0], rg[1], (rg[0] + rg[1]) / 2};
                for (int v : vs) {
                    String out = TriggerKnobs.set(t, VID, knob, v);
                    assertNotNull(knob + "=" + v + " on " + t, out);
                    assertEquals(knob, v, TriggerKnobs.get(out, knob));
                }
            }
        }
    }

    @Test public void onlyTheNumberChanges() {
        String t = "晚上十点半问我几点睡，到点最多再推 2 小时，早上六点解除。我自己加的话不要动";
        String out = TriggerKnobs.set(t, BED, TriggerKnobs.DELAY, 60);
        assertEquals("晚上十点半问我几点睡，到点最多再推 60 分钟，早上六点解除。我自己加的话不要动", out);
        out = TriggerKnobs.set(t, BED, TriggerKnobs.ASK, 22 * 60);
        assertEquals("晚上10:00问我几点睡，到点最多再推 2 小时，早上六点解除。我自己加的话不要动", out);
    }

    @Test public void missingSentenceIsAppended() {
        String out = TriggerKnobs.set("我只想要早点睡", BED, TriggerKnobs.UNLOCK, 7 * 60);
        assertEquals("我只想要早点睡。到早上 7:00 解除。", out);
    }

    @Test public void englishTextStartsFromChineseDefault() {
        String en = "Every night at 10:30 pm ask what time I'll sleep; at most 120 minutes later";
        String out = TriggerKnobs.set(en, BED, TriggerKnobs.DELAY, 30);
        assertTrue(out.startsWith("每天晚上 10:30 问我"));
        assertEquals(30, TriggerKnobs.get(out, TriggerKnobs.DELAY));
    }

    @Test public void switchesRemoveAndRestoreTheirPhrase() {
        String off = TriggerKnobs.set(VID, VID, TriggerKnobs.TIMER, 0);
        assertFalse(off.contains("正在计时"));
        assertTrue(off.contains("满 10 分钟"));
        String on = TriggerKnobs.set(off, VID, TriggerKnobs.TIMER, 1);
        assertEquals(1, TriggerKnobs.get(on, TriggerKnobs.TIMER));
        String noPass = TriggerKnobs.set(VID, VID, TriggerKnobs.PASS, 0);
        assertFalse(noPass.contains("放行"));
        assertEquals(VID.length() - "朋友发来的、搜出来的视频，第一个直接放行。".length(), noPass.length());
    }

    @Test public void outOfRangeIsRefused() {
        assertNull(TriggerKnobs.set(BED, BED, TriggerKnobs.DELAY, 181));
        assertNull(TriggerKnobs.set(BED, BED, TriggerKnobs.ASK, 12 * 60));
        assertNull(TriggerKnobs.set(VID, VID, TriggerKnobs.REASK, 5));
    }

    @Test public void sideEffectsAreRefused() {
        // 「等 N 秒」排在快划那句里：改快划的秒数会被 P_WAIT 读走，读回不对就不存
        String t = "连着 3 个等 5 秒不到 10 秒";
        String out = TriggerKnobs.set(t, VID, TriggerKnobs.WAIT, 9);
        if (out != null) assertEquals(9, TriggerKnobs.get(out, TriggerKnobs.WAIT));
    }
}
