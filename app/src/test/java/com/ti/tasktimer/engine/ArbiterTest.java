package com.ti.tasktimer.engine;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

public class ArbiterTest {
    final List<String> ui = new ArrayList<>();
    final List<String> log = new ArrayList<>();
    long now = 1_000_000;
    boolean call;
    String situation;
    Arbiter arb;

    @Before public void setUp() {
        arb = new Arbiter(new Arbiter.Surface() {
            @Override public void show(XIntent x) { ui.add("show " + x.id); }
            @Override public void hide(XIntent x) { ui.add("hide " + x.id); }
            @Override public void merge(XIntent s, XIntent e) { ui.add("merge " + e.id + ">" + s.id); }
        }, (x, d) -> log.add(x.id + ":" + d.verdict), new Arbiter.World() {
            @Override public long now() { return now; }
            @Override public boolean inCall() { return call; }
            @Override public String situation() { return situation; }
        }, 2);
    }

    XIntent x(String id, int pri) { return XIntent.builder(id, "t", now).priority(pri).build(); }

    @Test public void preemptedCardReturnsAfterDismiss() {
        arb.submit(x("a", 50));
        arb.submit(x("b", 80));
        assertEquals("b", arb.showing().id);
        assertEquals(1, arb.queued());
        arb.dismiss("b");
        assertEquals("a", arb.showing().id);
        assertEquals(List.of("show a", "hide a", "show b", "hide b", "show a"), ui);
    }

    @Test public void queuedDuringCallComesOutAfterHangUp() {
        call = true;
        arb.submit(x("a", 80));
        assertNull(arb.showing());
        arb.tick();
        assertNull(arb.showing());
        call = false;
        arb.tick();
        assertEquals("a", arb.showing().id);
        assertEquals(List.of("a:QUEUE", "a:SHOW"), log);
    }

    @Test public void expiredInQueueIsDroppedAndRecorded() {
        arb.submit(x("a", 50));
        arb.submit(XIntent.builder("b", "t", now).expiresAt(now + 10).build());
        now += 100;
        arb.dismiss("a");
        assertNull(arb.showing());
        assertTrue(log.contains("b:DROP"));
    }

    @Test public void budgetCountsSoftOnlyAndRecovers() {
        arb.submit(x("a", 50)); arb.dismiss("a");
        arb.submit(x("b", 50)); arb.dismiss("b");
        assertEquals(ArbiterPolicy.Verdict.SUPPRESS, arb.submit(x("c", 50)).verdict);
        assertEquals(ArbiterPolicy.Verdict.SHOW, arb.submit(x("h", 80)).verdict);
        arb.dismiss("h");
        now += 61 * 60 * 1000L;
        assertEquals(ArbiterPolicy.Verdict.SHOW, arb.submit(x("d", 50)).verdict);
    }

    @Test public void resubmitSameIdReplacesQueued() {
        arb.submit(x("a", 80));
        arb.submit(x("b", 50));
        arb.submit(XIntent.builder("b", "t", now).priority(50).text("v2").build());
        assertEquals(1, arb.queued());
        arb.dismiss("a");
        assertEquals("v2", arb.showing().text);
    }

    @Test public void mergeKeepsShowing() {
        arb.submit(XIntent.builder("a", "t", now).mergeKey("k").build());
        arb.submit(XIntent.builder("b", "u", now).mergeKey("k").build());
        assertEquals("a", arb.showing().id);
        assertEquals(0, arb.queued());
        assertTrue(ui.contains("merge b>a"));
    }

    @Test public void resubmitShowingIdRefreshesWithoutDuplicate() {
        arb.submit(x("a", 80));
        ArbiterPolicy.Decision d = arb.submit(XIntent.builder("a", "t", now).priority(80).text("v2").build());
        assertEquals(ArbiterPolicy.Verdict.MERGE, d.verdict);
        assertEquals(0, arb.queued());
        assertEquals("v2", arb.showing().text);
        assertEquals(List.of("a:SHOW"), log);
        arb.dismiss("a");
        assertNull(arb.showing());
    }

    @Test public void sleepingLetsHardBedtimeThroughButSuppressesSoft() {
        situation = ArbiterPolicy.SITUATION_SLEEPING;
        assertEquals(ArbiterPolicy.Verdict.SUPPRESS, arb.submit(x("soft", 50)).verdict);
        assertEquals(ArbiterPolicy.Verdict.SHOW, arb.submit(x("bedtime.lock", 80)).verdict);
    }
}
