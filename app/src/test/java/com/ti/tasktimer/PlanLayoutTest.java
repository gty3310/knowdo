package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

public class PlanLayoutTest {

    @Test public void longerTasksAreTallerWithinLimits() {
        assertEquals(56, PlanLayout.rowHeightDp(5));
        assertEquals(56, PlanLayout.rowHeightDp(60));
        assertEquals(72, PlanLayout.rowHeightDp(90));
        assertEquals(96, PlanLayout.rowHeightDp(120));
        assertEquals(200, PlanLayout.rowHeightDp(600));
    }

    @Test public void overflowStartsAtTheTaskThatNoLongerFits() {
        assertEquals(-1, PlanLayout.firstOverflow(new int[]{60, 60}, 120));
        assertEquals(1, PlanLayout.firstOverflow(new int[]{60, 61}, 120));
        assertEquals(0, PlanLayout.firstOverflow(new int[]{30}, 0));
        assertEquals(-1, PlanLayout.firstOverflow(new int[]{}, 0));
    }

    @Test public void carriedUntilDecided() {
        assertTrue(PlanLayout.isCarried(true, false, false, false));
        assertFalse(PlanLayout.isCarried(true, true, false, false));
        assertFalse(PlanLayout.isCarried(false, false, false, false));
        assertFalse(PlanLayout.isCarried(true, false, true, false));
        assertFalse(PlanLayout.isCarried(true, false, false, true));
    }
}
