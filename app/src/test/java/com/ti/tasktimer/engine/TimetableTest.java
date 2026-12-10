package com.ti.tasktimer.engine;

import static org.junit.Assert.*;

import org.junit.Test;

public class TimetableTest {
    private static final Runnable NOP = () -> { };

    @Test public void emptyHasNoNextDue() {
        Timetable t = new Timetable();
        assertEquals(-1, t.nextDue());
        assertNull(t.pollDue(Long.MAX_VALUE));
    }

    @Test public void popsInTimeOrderThenFifo() {
        Timetable t = new Timetable();
        t.schedule("c", 300, NOP);
        t.schedule("a", 100, NOP);
        t.schedule("b1", 200, NOP);
        t.schedule("b2", 200, NOP);
        assertEquals(100, t.nextDue());
        assertEquals("a", t.pollDue(1000).key);
        assertEquals("b1", t.pollDue(1000).key);
        assertEquals("b2", t.pollDue(1000).key);
        assertEquals("c", t.pollDue(1000).key);
        assertNull(t.pollDue(1000));
    }

    @Test public void notDueYetStays() {
        Timetable t = new Timetable();
        t.schedule("a", 500, NOP);
        assertNull(t.pollDue(499));
        assertEquals(1, t.size());
        assertNotNull(t.pollDue(500));
        assertEquals(0, t.size());
    }

    @Test public void sameKeyOverrides() {
        Timetable t = new Timetable();
        t.schedule("a", 100, NOP);
        t.schedule("a", 900, NOP);
        assertEquals(1, t.size());
        assertEquals(900, t.nextDue());
        assertNull(t.pollDue(500));
    }

    @Test public void cancelRemoves() {
        Timetable t = new Timetable();
        t.schedule("a", 100, NOP);
        t.schedule("b", 200, NOP);
        t.cancel("a");
        assertFalse(t.has("a"));
        assertEquals(200, t.nextDue());
    }

    @Test public void rescheduleAfterPollWorks() {
        Timetable t = new Timetable();
        t.schedule("a", 100, NOP);
        assertNotNull(t.pollDue(100));
        t.schedule("a", 150, NOP);
        assertEquals(150, t.nextDue());
    }

    @Test public void atOfReportsLiveTime() {
        Timetable t = new Timetable();
        assertEquals(-1, t.atOf("a"));
        t.schedule("a", 100, NOP);
        t.schedule("a", 300, NOP);
        assertEquals(300, t.atOf("a"));
        t.cancel("a");
        assertEquals(-1, t.atOf("a"));
    }
}
