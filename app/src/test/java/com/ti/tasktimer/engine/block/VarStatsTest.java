package com.ti.tasktimer.engine.block;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

public class VarStatsTest {

    @Test
    public void trendSkipsDaysWithoutRecords() {
        assertArrayEquals(new double[] {4, 4}, VarStats.trend(Arrays.asList(6.0, null, 4.0, 2.0)), 0.001);
        assertNull(VarStats.trend(Arrays.asList(6.0, null, null)));
    }

    @Test
    public void weekCompareNeedsBothWeeks() {
        assertNull(VarStats.weekCompare(Arrays.asList(1.0, 2.0)));
        assertArrayEquals(new double[] {3, 1}, VarStats.weekCompare(Arrays.asList(
                3.0, null, null, null, null, null, null, 1.0)), 0.001);
    }

    @Test
    public void crossedFiresOnlyWhenPassingTheLine() {
        assertTrue(VarStats.crossed(4.0, 5, 5, true));
        assertFalse(VarStats.crossed(5.0, 6, 5, true));
        assertTrue(VarStats.crossed(null, 5, 5, true));
        assertTrue(VarStats.crossed(3.0, 2, 2, false));
        assertFalse(VarStats.crossed(2.0, 1, 2, false));
    }

    @Test
    public void streakFiresOnTheExactDay() {
        assertTrue(VarStats.exactStreak(ago -> ago <= 3, 3));
        assertFalse(VarStats.exactStreak(ago -> ago <= 4, 3));
        assertFalse(VarStats.exactStreak(ago -> ago <= 2, 3));
    }
}
