package com.ti.tasktimer;

import static org.junit.Assert.*;

import java.util.Set;
import org.junit.Test;

public class AiReplyTest {
    @Test public void allowPicksIndexesInRange() {
        Set<Integer> s = AiReply.allow("好的 {\"allow\":[1, 3,\"5\", 99]}", 5);
        assertEquals(3, s.size());
        assertTrue(s.contains(1) && s.contains(3) && s.contains(5));
        assertTrue(AiReply.allow("{\"allow\":[]}", 5).isEmpty());
        assertNull(AiReply.allow("没有 JSON", 5));
        assertNull(AiReply.allow(null, 5));
    }

    @Test public void okAndReply() {
        String t = "{\"ok\": false, \"reply\":\"先睡吧，\\\"明天\\\"再看\"}";
        assertEquals(Boolean.FALSE, AiReply.ok(t));
        assertEquals("先睡吧，\"明天\"再看", AiReply.reply(t));
        assertEquals(Boolean.TRUE, AiReply.ok("{\"ok\":true,\"reply\":\"去吧\"}"));
        assertNull(AiReply.ok("我觉得可以"));
        assertNull(AiReply.reply("{\"ok\":true}"));
    }
}
