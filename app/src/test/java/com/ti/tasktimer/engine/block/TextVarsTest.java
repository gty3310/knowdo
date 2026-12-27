package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public class TextVarsTest {

    @Test public void replacesKnownKeepsUnknown() {
        Map<String, String> v = new HashMap<>();
        v.put("now", "23:40");
        v.put("s3.say", "去睡吧");
        v.put("app", "a$b\\c");
        assertEquals("已经 23:40 了，你还在用 a$b\\c，{task}；去睡吧",
                TextVars.render("已经 {now} 了，你还在用 {app}，{task}；{s3.say}", v));
        assertEquals("", TextVars.render(null, v));
        assertEquals("{now}", TextVars.render("{now}", null));
        assertEquals("{ now }", TextVars.render("{ now }", v));
    }

    @Test public void listsNames() {
        assertEquals(Arrays.asList("now", "s3.say", "now"), TextVars.names("{now}{s3.say}x{now}"));
        assertTrue(TextVars.names(null).isEmpty());
    }
}
