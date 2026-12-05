package com.ti.tasktimer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * SchemaGbnf / IntentSchema 单测（纯 JVM，跑法同 IntentPipelineTest：javac + JUnitCore）。
 * grammar 能否被 llama.cpp 真正解析、能否接受/拒绝具体输出，另用 llama.cpp 官方
 * test-gbnf-validator 验过（见提交说明）；这里钉死结构与转义不走样。
 */
public class SchemaGbnfTest {

    static final List<String> TASKS = Arrays.asList("读《论语》", "写日记", "站桩", "他说\"好\"");

    @Test public void literalEscapesQuotesAndBackslashes() {
        assertEquals("\"\\\"add_time\\\"\"", SchemaGbnf.literal("add_time"));
        assertEquals("\"null\"", SchemaGbnf.literal(JSONObject.NULL));
        // 原文含引号：先 JSON 编码成 \"，再 GBNF 转义成 \\\"
        assertEquals("\"\\\"他说\\\\\\\"好\\\\\\\"\\\"\"", SchemaGbnf.literal("他说\"好\""));
    }

    @Test public void jsonModeKeepsCurrentGrammar() {
        assertNull(IntentSchema.grammar(IntentSchema.Mode.JSON, TASKS));
        assertEquals(IntentSchema.Mode.JSON, IntentSchema.MODE);
    }

    @Test public void enumModeListsEveryTitleAndNull() {
        String g = IntentSchema.grammar(IntentSchema.Mode.SCHEMA_ENUM, TASKS);
        assertTrue(g.startsWith("root ::= "));
        for (String t : TASKS) assertTrue(t, g.contains(SchemaGbnf.literal(t)));
        assertTrue(g.contains("\"null\""));
        assertTrue(g.contains(SchemaGbnf.literal("pause_current")));
        // 枚举模式下不应出现自由字符串规则
        assertFalse(g.contains("[^"));
    }

    @Test public void freeModeHasStringRuleAndNoTitles() {
        String g = IntentSchema.grammar(IntentSchema.Mode.SCHEMA, TASKS);
        assertTrue(g.contains("[^"));
        assertFalse(g.contains("站桩"));
    }

    @Test public void keyOrderFollowsXOrder() {
        String g = IntentSchema.grammar(IntentSchema.Mode.SCHEMA_ENUM, TASKS);
        int a = g.indexOf(SchemaGbnf.literal("action"));
        int t = g.indexOf(SchemaGbnf.literal("task"));
        int c = g.indexOf(SchemaGbnf.literal("confidence"));
        assertTrue(a >= 0 && a < t && t < c);
    }

    @Test public void optionalKeysAreBracketed() throws Exception {
        JSONObject s = new JSONObject()
                .put("type", "object")
                .put("x-order", new JSONArray().put("a").put("b"))
                .put("required", new JSONArray().put("a"))
                .put("properties", new JSONObject()
                        .put("a", new JSONObject().put("const", "x"))
                        .put("b", new JSONObject().put("type", "integer").put("minimum", 0)));
        String g = SchemaGbnf.convert(s);
        assertTrue(g, g.contains("( \",\" \"\\\"b\\\"\" \":\" "));
        assertTrue(g, g.contains(")? \"}\""));
    }
}
