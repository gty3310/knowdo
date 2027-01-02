package com.ti.tasktimer;

import static org.junit.Assert.*;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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

    private static List<String> l(String... s) {
        return new ArrayList<>(Arrays.asList(s));
    }

    @Test public void picksComeFirstThenDraggedOrder() {
        assertEquals(l("c", "b", "a", "d"),
                PlanLayout.arrange(l("a", "b", "c", "d"), l("c", "gone"), l("b", "a")));
    }

    @Test public void moveTakesOutThenInserts() {
        assertEquals(l("b", "c", "a"), PlanLayout.move(l("a", "b", "c"), 0, 2));
        assertEquals(l("c", "a", "b"), PlanLayout.move(l("a", "b", "c"), 2, 0));
        assertEquals(l("a", "b", "c"), PlanLayout.move(l("a", "b", "c"), -1, 0));
    }

    @Test public void taskThatDoesNotFitGoesAfterTheNap() {
        // 9:00 起，12:00-13:00 午睡：两小时的排在前面，再来两小时的做不完，排到午睡后
        int[][] nap = {{720, 780}};
        assertArrayEquals(new int[]{1}, PlanLayout.lockSlots(new int[]{120, 120}, 540, nap));
        assertArrayEquals(new int[]{2}, PlanLayout.lockSlots(new int[]{120, 60}, 540, nap));
    }

    @Test public void pastBlocksAreNotDrawn() {
        int[][] locks = {{480, 540}, {900, 960}};
        assertArrayEquals(new int[]{-1, 1}, PlanLayout.lockSlots(new int[]{30}, 600, locks));
    }

    @Test public void picksAreOnlyKeptForTheirDay() {
        String raw = DayPicks.encode("2027-01-03", l("a", "b"));
        assertEquals(l("a", "b"), DayPicks.decode(raw, "2027-01-03"));
        assertEquals(l(), DayPicks.decode(raw, "2027-01-04"));
        assertEquals(l(), DayPicks.decode(DayPicks.encode("2027-01-03", l()), "2027-01-03"));
    }

    @Test public void chosenOrderSchedulesFirst() {
        List<String> front = l("z");
        java.util.Comparator<LocalAutoScheduler.Candidate> c =
                LocalAutoScheduler.orderWithFront("2027-01-03", front);
        LocalAutoScheduler.Candidate first = candidate("z", "secondary"), must = candidate("m", "must");
        assertTrue(c.compare(first, must) < 0);
        assertTrue(c.compare(must, first) > 0);
    }

    private static LocalAutoScheduler.Candidate candidate(String id, String priority) {
        TaskItem t = new TaskItem();
        t.id = id;
        t.priority = priority;
        t.deadline = "2027-01-03";
        t.durationMinutes = 60;
        return new LocalAutoScheduler.Candidate(t, "2027-01-03");
    }
}
