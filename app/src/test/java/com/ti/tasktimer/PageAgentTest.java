package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class PageAgentTest {

    private static PageAgent.Action echo(String name, String confirm, List<String> log) {
        return new PageAgent.Action(name, "", confirm, (args, done) -> {
            log.add(name);
            done.on(name, () -> log.add("undo " + name));
        });
    }

    @Test
    public void onlyRegisteredActionsSurvive() {
        List<PageAgent.Action> actions = Arrays.asList(echo("tick", null, new ArrayList<>()));
        PageAgent.Plan plan = PageAgent.parse("好的\n```json\n{\"say\":\"哪个？\",\"calls\":["
                + "{\"do\":\"delete_everything\"},{\"do\":\"tick\",\"apps\":[\"1\",\"1\",\" 2 \"]}]}\n```",
                actions);
        assertEquals("哪个？", plan.say);
        assertEquals(1, plan.calls.size());
        assertEquals(Arrays.asList("1", "2"), PageAgent.strings(plan.calls.get(0).args, "apps"));
        assertNull(PageAgent.parse("听不懂", actions));
    }

    @Test
    public void confirmActionsWaitAndUndoRunsBackwards() {
        List<String> log = new ArrayList<>();
        List<PageAgent.Call> calls = Arrays.asList(
                new PageAgent.Call(echo("a", null, log), new JSONObject()),
                new PageAgent.Call(echo("loosen", "确认放宽", log), new JSONObject()),
                new PageAgent.Call(echo("b", null, log), new JSONObject()));
        final PageAgent.Result[] got = {null};
        PageAgent.run(calls, r -> got[0] = r);
        assertEquals(Arrays.asList("a", "b"), log);
        assertEquals(Arrays.asList("a", "b"), got[0].lines);
        assertEquals("loosen", got[0].waiting.get(0).action.name);
        log.clear();
        assertTrue(PageAgent.undo(got[0].undos));
        assertEquals(Arrays.asList("undo b", "undo a"), log);
    }

    @Test
    public void siteMustComeFromSearchResults() {
        Map<String, String> hosts = SiteFinder.hosts(
                "Notion\n笔记软件\nhttps://www.notion.so/product\n\nNotion - 百科\n介绍\nhttps://zh.wikipedia.org/wiki/Notion");
        assertEquals(Arrays.asList("notion.so", "zh.wikipedia.org"), new ArrayList<>(hosts.keySet()));
        Map<String, Map<String, String>> candidates = new java.util.LinkedHashMap<>();
        candidates.put("Notion", hosts);
        candidates.put("Gmail", SiteFinder.hosts("Gmail\n邮箱\nhttps://mail.google.com/"));
        Map<String, String> picked = SiteFinder.picks(
                "{\"sites\":{\"Notion\":\"notion.so\",\"Gmail\":\"gmail-login.example.com\"}}", candidates);
        assertEquals("notion.so", picked.get("Notion"));
        assertNull(picked.get("Gmail"));
    }
}
