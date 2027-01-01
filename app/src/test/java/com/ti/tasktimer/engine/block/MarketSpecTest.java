package com.ti.tasktimer.engine.block;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MarketSpecTest {

    private final BlockRegistry reg = BlockRegistry.standard();

    private static XinfaSpec spec(String extra, String steps) throws SpecException {
        return XinfaSpec.parse("{\"v\":1,\"id\":\"mine_1\",\"name\":\"睡\",\"body\":\"早睡\",\"mode\":\"live\","
                + "\"rev\":9," + extra
                + "\"triggers\":[{\"id\":\"t1\",\"b\":\"trigger.daily\",\"p\":{\"at\":\"23:00\"}}],"
                + "\"steps\":[" + steps + "]}");
    }

    private static final String NOTIFY = "{\"id\":\"s1\",\"b\":\"phone.notify\",\"t\":{\"text\":\"该睡了\"},"
            + "\"p\":{\"secret\":\"x\"},\"email\":\"a@b.com\"}";

    @Test public void publicJsonCarriesOnlyWhatIsKnown() throws SpecException {
        XinfaSpec s = spec("\"owner_email\":\"a@b.com\",\"apps\":[\"com.x\"],\"market_from\":{\"author\":\"y\"},", NOTIFY);
        String out = MarketSpec.publicJson(s, reg);
        for (String bad : new String[] {"a@b.com", "com.x", "secret", "mine_1", "\"mode\"", "\"rev\"", "market_from"}) {
            assertFalse(bad, out.contains(bad));
        }
        assertTrue(out.contains("早睡"));
        assertTrue(out.contains("23:00"));
    }

    @Test public void netAndChainAndWholeAreRefused() throws SpecException {
        XinfaSpec net = spec("", "{\"id\":\"s1\",\"b\":\"net.page\",\"p\":{\"url\":\"https://example.com\"}}");
        assertEquals(MarketSpec.Refusal.NET, MarketSpec.refusal(net, reg));
        assertNull(MarketSpec.takenJson(net, reg, "n", "m", "a"));
        XinfaSpec chain = spec("", "{\"id\":\"s1\",\"b\":\"flow.chain\",\"p\":{\"target\":\"x\"}}");
        assertEquals(MarketSpec.Refusal.CHAIN, MarketSpec.refusal(chain, reg));
        XinfaSpec unknown = spec("", "{\"id\":\"s1\",\"b\":\"act.zzz\"}");
        assertEquals(MarketSpec.Refusal.UNKNOWN, MarketSpec.refusal(unknown, reg));
    }

    @Test public void takenCopyIsOffNewIdAndRemembersAuthor() throws SpecException {
        XinfaSpec s = spec("", "{\"id\":\"s1\",\"b\":\"phone.notify\"}");
        assertNull(MarketSpec.refusal(s, reg));
        String json = MarketSpec.takenJson(s, reg, "mine_2", "m-1", "晚风");
        assertNotNull(json);
        XinfaSpec t = XinfaSpec.parse(json);
        assertEquals("mine_2", t.id());
        assertEquals(XinfaSpec.MODE_OFF, t.mode());
        assertEquals("晚风", MarketSpec.author(t));
        assertNull(MarketSpec.author(s));
    }

    @Test public void locksAreReported() throws SpecException {
        XinfaSpec s = spec("", "{\"id\":\"s1\",\"b\":\"act.lock_until\",\"p\":{\"until\":\"06:00\"}}");
        assertTrue(MarketSpec.can(s, reg, false).locks);
    }

    @Test public void writtenTextsAndPersonalHits() throws SpecException {
        XinfaSpec s = spec("", "{\"id\":\"s1\",\"b\":\"phone.notify\",\"t\":{\"text\":\"打给 138 0013 8000\"}}");
        String all = String.join("\n", MarketSpec.writtenTexts(s, reg));
        assertTrue(all.contains("138"));
        assertEquals(1, MarketSpec.personalHits(all).size());
        assertTrue(MarketSpec.personalHits("23:00 到 06:00").isEmpty());
    }

    @Test public void nicknames() {
        assertTrue(MarketSpec.nicknameOk("静水"));
        assertFalse(MarketSpec.nicknameOk("  "));
        assertFalse(MarketSpec.nicknameOk("a@b.com"));
        assertFalse(MarketSpec.nicknameOk("13800138000"));
        assertFalse(MarketSpec.nicknameOk("一二三四五六七八九十一二三四五六七"));
    }
}
