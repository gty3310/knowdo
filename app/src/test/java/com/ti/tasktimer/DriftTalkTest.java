package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DriftTalkTest {

    @Test
    public void readsJsonReply() {
        DriftTalk.Reply r = DriftTalk.parse("```json\n{\"say\":\"好，查资料算正事\",\"ok\":true}\n```");
        assertTrue(r.ok);
        assertEquals("好，查资料算正事", r.say);
    }

    @Test
    public void plainTextNeverCountsAsAccepted() {
        DriftTalk.Reply r = DriftTalk.parse("agree，没问题");
        assertFalse(r.ok);
        assertEquals("agree，没问题", r.say);
    }

    @Test
    public void missingOkMeansNotAccepted() {
        assertFalse(DriftTalk.parse("{\"say\":\"你在查什么\"}").ok);
    }

    @Test
    public void emptySayGetsAFallbackLine() {
        DriftTalk.Reply r = DriftTalk.parse("{\"ok\":true}");
        assertTrue(r.ok);
        assertNotNull(r.say);
        assertFalse(r.say.isEmpty());
    }

    @Test
    public void emptyReplyIsNull() {
        assertNull(DriftTalk.parse(null));
        assertNull(DriftTalk.parse("  "));
    }

    @Test
    public void promptCarriesTaskAndWhatTheAppSaw() {
        String p = DriftTalk.systemPrompt("读经", "读大学", "他打开了「抖音」");
        assertTrue(p.contains("读经"));
        assertTrue(p.contains("读大学"));
        assertTrue(p.contains("他打开了「抖音」"));
    }
}
