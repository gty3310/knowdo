package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class WorkEnvTest {
    private static Map<String, Set<String>> envs() {
        Map<String, Object> all = new HashMap<>();
        all.put("envapp_跟 AI 聊天|com.anthropic.claude", true);
        all.put("envapp_跟 AI 聊天|com.openai.chatgpt", true);
        all.put("envapp_a|b|com.x", true);              // 名字里带竖线，按最后一个切
        all.put("envapp_电脑|com.y", false);
        all.put("envapp_坏键", true);
        all.put("envuse_跟 AI 聊天", "讨论任务");
        all.put("wl_com.z", true);
        return WorkEnv.appsIn(all);
    }

    @Test
    public void readsOnlyTickedApps() {
        Map<String, Set<String>> envs = envs();
        assertEquals(2, envs.size());
        assertEquals(new HashSet<>(Arrays.asList("com.anthropic.claude", "com.openai.chatgpt")),
                envs.get("跟 AI 聊天"));
        assertEquals(Collections.singleton("com.x"), envs.get("a|b"));
    }

    @Test
    public void environmentKeysFollowTheAccount() {
        assertTrue(SettingsCatalog.isSynced("screenguard", "envapp_写代码|com.x"));
        assertTrue(SettingsCatalog.isSynced("screenguard", "envuse_写代码"));
    }

    @Test
    public void matchesThroughAnyOfTheTaskTags() {
        List<String> tags = Arrays.asList("社交", "跟 AI 聊天");
        assertEquals(Collections.singletonList("跟 AI 聊天"),
                WorkEnv.matching(envs(), tags, "com.openai.chatgpt"));
        assertTrue(WorkEnv.matching(envs(), tags, "com.x").isEmpty());
        assertTrue(WorkEnv.matching(envs(), null, "com.x").isEmpty());
    }

    @Test
    public void lockStopsNewEnvironmentsButNotPlainTags() {
        Set<String> names = envs().keySet();
        List<String> kept = WorkEnv.keepUnderLock(names,
                Collections.singletonList("a|b"), Arrays.asList("a|b", "跟 AI 聊天", "电脑"));
        assertEquals(Arrays.asList("a|b", "电脑"), kept);
    }

    @Test
    public void pickAnswerMustBeOneOfTheNames() {
        List<String> names = Arrays.asList("跟 AI 聊天", "写代码");
        assertEquals("写代码", WorkEnvPicker.answer("好的 {\"env\": \"写代码\"}", names));
        assertNull(WorkEnvPicker.answer("{\"env\":\"\"}", names));
        assertNull(WorkEnvPicker.answer("{\"env\":\"看视频\"}", names));
        assertNull(WorkEnvPicker.answer(null, names));
    }

    @Test
    public void picksOnlyEmptyUnseenOpenTasks() {
        TaskItem t = TaskItem.create("和 AI 过一遍本周任务");
        Set<String> seen = new HashSet<>();
        assertTrue(WorkEnvPicker.needsPick(t, seen));
        seen.add(t.id);
        assertFalse(WorkEnvPicker.needsPick(t, seen));
        seen.clear();
        t.scenarios.add("电脑");
        assertFalse(WorkEnvPicker.needsPick(t, seen));
    }

    @Test
    public void throttleOnlyAfterAnOnTaskVerdictForTheSameApp() {
        assertTrue(PipelineAnalyzer.throttled("t|a", "t|a", 1_000L, 60_000L));
        assertFalse(PipelineAnalyzer.throttled("t|a", "t|a", 1_000L, 121_000L));
        assertFalse(PipelineAnalyzer.throttled("t|b", "t|a", 1_000L, 60_000L));
        assertFalse(PipelineAnalyzer.throttled("t|a", null, 0L, 60_000L));
    }
}
