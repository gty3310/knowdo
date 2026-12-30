package com.ti.tasktimer.engine.block;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpecAskTest {

    private static final String REPLY = "好的：\n```json\n{\"name\":\"睡前放下手机\",\"mode\":\"live\",\"id\":\"night\",\"lock_while\":\"window\","
            + "\"triggers\":[{\"id\":\"t1\",\"b\":\"trigger.daily\",\"p\":{\"at\":\"22:30\"}}],"
            + "\"steps\":[{\"id\":\"s1\",\"b\":\"ui.card\"}]}\n```";

    @Test
    public void takesTheSpecButNeverItsIdModeOrLock() {
        XinfaSpec s = SpecAsk.fromReply(REPLY, "u_1", "新心法", 20);
        assertEquals("u_1", s.id());
        assertEquals(XinfaSpec.MODE_DRAFT, s.mode());
        assertEquals("", s.lockWhile());
        assertEquals("睡前放下手机", s.name());
        assertTrue(new SpecValidator(BlockRegistry.standard(), Integer.MAX_VALUE).validate(s, null).ok());
    }

    @Test
    public void unreadableReplyIsRejected() {
        assertNull(SpecAsk.fromReply("做不到", "u_1", "新心法", 20));
        assertNull(SpecAsk.fromReply("{not json}", "u_1", "新心法", 20));
    }

    @Test
    public void catalogListsBlocksWithTheirKnobs() {
        String p = SpecAsk.writerPrompt(BlockRegistry.standard());
        assertTrue(p.contains("trigger.daily｜每天几点｜触发｜at=22:00(HH:mm)"));
        assertTrue(p.length() < 20000);
    }
}
