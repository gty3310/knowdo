package com.ti.tasktimer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * 离线意图的结构合同（单一真源）＋由它生成的 llama.cpp grammar（结构化输出改造第 5 步）。
 *
 * 形状与 assets/intent_system_prompt.txt 的「输出格式示例」逐条一致（prompt 里已复述
 * 各字段含义——llama.cpp 的 grammar 本身不进 prompt，模型看不到，所以说明必须写在
 * prompt 里），也与 IntentFallbacks.parse 读的字段一致：
 *   {"action":"add_time","minutes":15} | {"action":"add_time","percent":50}
 *   {"action":"start_task","task":<名单原名|null>,"confidence":"high"|"low"}
 *   {"action":"pause_current"|"list_tasks"|"done_next"|"stop_all"|"unknown"}
 *
 * 三种 grammar 模式（{@link Mode}）：
 * - JSON：现行 assets/json.gbnf（任何 JSON 都行），默认；
 * - SCHEMA：按上面的形状约束，task 是任意字符串（名单匹配仍交给兜底二）；
 * - SCHEMA_ENUM：task 只能是候选名单里的原名或 null——模型在采样层就写不出名单外的名字。
 * 默认仍是 JSON：两种 schema 模式要先在桌面 63 句测试集上与现行 grammar 对比
 * （调研文档第 6 节第 7 项），过了再改 {@link #MODE}。改这里的形状时同步改 prompt
 * 示例与 IntentFallbacks。
 */
public final class IntentSchema {
    private IntentSchema() { }

    public enum Mode { JSON, SCHEMA, SCHEMA_ENUM }

    /** 线上使用的模式：桌面对比通过前保持 JSON（现行行为一字不变）。 */
    public static final Mode MODE = Mode.JSON;

    /** 意图 schema；enumTasks=true 时 task 收窄为名单原名＋null。 */
    public static JSONObject schema(List<String> taskTitles, boolean enumTasks) {
        try {
            JSONObject minutes = obj("integer").put("minimum", 1);
            JSONObject percent = obj("integer").put("minimum", 1);

            JSONObject addMin = shape(new String[]{"action", "minutes"},
                    new Object[]{constOf("add_time"), minutes}, new String[]{"action", "minutes"});
            JSONObject addPct = shape(new String[]{"action", "percent"},
                    new Object[]{constOf("add_time"), percent}, new String[]{"action", "percent"});

            JSONObject task;
            if (enumTasks) {
                JSONArray en = new JSONArray();
                for (String t : taskTitles) en.put(t);
                en.put(JSONObject.NULL);
                task = new JSONObject().put("enum", en);
            } else {
                task = new JSONObject().put("type", new JSONArray().put("string").put("null"));
            }
            JSONObject conf = new JSONObject().put("enum", new JSONArray().put("high").put("low"));
            JSONObject start = shape(new String[]{"action", "task", "confidence"},
                    new Object[]{constOf("start_task"), task, conf},
                    new String[]{"action", "task", "confidence"});

            JSONObject bareAction = new JSONObject().put("enum", new JSONArray()
                    .put("pause_current").put("list_tasks").put("done_next")
                    .put("stop_all").put("unknown"));
            JSONObject bare = shape(new String[]{"action"}, new Object[]{bareAction},
                    new String[]{"action"});

            return new JSONObject().put("anyOf",
                    new JSONArray().put(addMin).put(addPct).put(start).put(bare));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 按模式给 grammar 文本；JSON 模式返回 null（调用方用 json.gbnf）。 */
    public static String grammar(Mode mode, List<String> taskTitles) {
        if (mode == Mode.JSON) return null;
        return SchemaGbnf.convert(schema(taskTitles, mode == Mode.SCHEMA_ENUM));
    }

    private static JSONObject obj(String type) throws Exception {
        return new JSONObject().put("type", type);
    }

    private static JSONObject constOf(String v) throws Exception {
        return new JSONObject().put("const", v);
    }

    private static JSONObject shape(String[] keys, Object[] schemas, String[] required)
            throws Exception {
        JSONObject props = new JSONObject();
        JSONArray order = new JSONArray();
        for (int i = 0; i < keys.length; i++) {
            props.put(keys[i], schemas[i]);
            order.put(keys[i]);
        }
        JSONArray req = new JSONArray();
        for (String r : required) req.put(r);
        return new JSONObject().put("type", "object").put("properties", props)
                .put("required", req).put("x-order", order);
    }
}
