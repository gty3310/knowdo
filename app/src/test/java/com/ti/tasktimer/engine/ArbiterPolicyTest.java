package com.ti.tasktimer.engine;

import static org.junit.Assert.*;

import java.util.Arrays;

import org.junit.Test;

public class ArbiterPolicyTest {
    static XIntent x(String id, int pri) { return XIntent.builder(id, "t", 0).priority(pri).build(); }

    static ArbiterPolicy.Situation s(XIntent showing, boolean call, String sit, int used) {
        return new ArbiterPolicy.Situation(showing, call, sit, used, 6, 1000);
    }

    static ArbiterPolicy.Verdict v(ArbiterPolicy.Situation s, XIntent in) {
        return ArbiterPolicy.decide(s, in).verdict;
    }

    @Test public void freeShows() {
        assertEquals(ArbiterPolicy.Verdict.SHOW, v(s(null, false, null, 0), x("a", 50)));
    }

    @Test public void expiredDrops() {
        XIntent e = XIntent.builder("e", "t", 0).expiresAt(999).build();
        assertEquals(ArbiterPolicy.Verdict.DROP, v(s(null, false, null, 0), e));
    }

    @Test public void callQueuesAllButSafety() {
        assertEquals(ArbiterPolicy.Verdict.QUEUE, v(s(null, true, null, 0), x("h", XIntent.PRI_HARD_RULE)));
        assertEquals(ArbiterPolicy.Verdict.SHOW, v(s(null, true, null, 0), x("s", XIntent.PRI_SAFETY)));
    }

    @Test public void sleepingSuppressesSoftOnly() {
        assertEquals(ArbiterPolicy.Verdict.SUPPRESS, v(s(null, false, "sleeping", 0), x("r", 50)));
        assertEquals(ArbiterPolicy.Verdict.SHOW, v(s(null, false, "sleeping", 0), x("h", 80)));
    }

    @Test public void budgetSuppressesSoftOnly() {
        assertEquals(ArbiterPolicy.Verdict.SUPPRESS, v(s(null, false, null, 6), x("r", 50)));
        assertEquals(ArbiterPolicy.Verdict.SHOW, v(s(null, false, null, 6), x("h", 80)));
    }

    @Test public void sameMergeKeyMerges() {
        XIntent a = XIntent.builder("a", "t", 0).mergeKey("k").build();
        XIntent b = XIntent.builder("b", "u", 0).mergeKey("k").priority(90).build();
        assertEquals(ArbiterPolicy.Verdict.MERGE, v(s(a, false, null, 0), b));
    }

    @Test public void busyPreemptsOrQueues() {
        XIntent shown = x("a", 50);
        assertEquals(ArbiterPolicy.Verdict.PREEMPT, v(s(shown, false, null, 0), x("b", 80)));
        assertEquals(ArbiterPolicy.Verdict.QUEUE, v(s(shown, false, null, 0), x("c", 50)));
        assertEquals(ArbiterPolicy.Verdict.QUEUE, v(s(shown, false, null, 0), x("d", 20)));
    }

    @Test public void pickNextHighestThenFifoSkipsExpired() {
        XIntent a = x("a", 50), b = x("b", 80), c = x("c", 80);
        XIntent dead = XIntent.builder("d", "t", 0).priority(100).expiresAt(10).build();
        assertSame(b, ArbiterPolicy.pickNext(Arrays.asList(a, dead, b, c), 1000));
        assertNull(ArbiterPolicy.pickNext(Arrays.asList(dead), 1000));
    }
}
