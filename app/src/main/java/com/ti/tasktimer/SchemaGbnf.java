package com.ti.tasktimer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON Schema → GBNF（llama.cpp grammar）转换器（结构化输出改造第 5 步，见
 * docs/STRUCTURED-OUTPUT-RESEARCH.zh.md 5.3/落地顺序 5）：让本地小模型的语法约束
 * 由一份 schema 生成，不再手写 grammar，也不再只用「任何 JSON 都行」的 json.gbnf。
 *
 * 只支持本项目用得到的子集（够用、可读、可单测）：
 * - type：object / string / integer / boolean / null，以及 ["x","null"] 这样的可空写法
 * - const、enum（字符串 / 整数 / null 混排）
 * - object：properties 按声明顺序输出；在 required 里的键必出，其余键各自可省（顺序不变）；
 *   不允许额外键（等价 additionalProperties:false）
 * - array：items（单一 schema）
 * - anyOf / oneOf：各分支取并集
 * - integer 可带 minimum（≥1 生成正整数、≥0 生成非负整数），否则允许负号
 * 输出无多余空白（紧凑 JSON），对 1.5B 小模型更省 token、也更稳。
 *
 * 纯 Java＋org.json，不碰 Android API，可在桌面 JVM 上单测（见 SchemaGbnfTest）。
 */
public final class SchemaGbnf {

    private final Map<String, String> rules = new LinkedHashMap<>();
    private int counter = 0;

    private SchemaGbnf() { }

    /** 把 schema 转成完整 grammar 文本（root 规则在最前）。 */
    public static String convert(JSONObject schema) {
        SchemaGbnf g = new SchemaGbnf();
        String root = g.visit(schema);
        StringBuilder out = new StringBuilder();
        out.append("root ::= ").append(root).append("\n");
        for (Map.Entry<String, String> e : g.rules.entrySet()) {
            out.append(e.getKey()).append(" ::= ").append(e.getValue()).append("\n");
        }
        return out.toString();
    }

    private String rule(String body) {
        // 同样的规则体复用同一个名字，grammar 更短
        for (Map.Entry<String, String> e : rules.entrySet()) {
            if (e.getValue().equals(body)) return e.getKey();
        }
        String name = "r" + (counter++);
        rules.put(name, body);
        return name;
    }

    private String visit(JSONObject s) {
        if (s.has("const")) return literal(s.opt("const"));
        if (s.has("enum")) {
            JSONArray en = s.optJSONArray("enum");
            List<String> alts = new ArrayList<>();
            for (int i = 0; i < en.length(); i++) alts.add(literal(en.opt(i)));
            return rule(String.join(" | ", alts));
        }
        JSONArray any = s.has("anyOf") ? s.optJSONArray("anyOf") : s.optJSONArray("oneOf");
        if (any != null) {
            List<String> alts = new ArrayList<>();
            for (int i = 0; i < any.length(); i++) alts.add(visit(any.optJSONObject(i)));
            return rule(String.join(" | ", alts));
        }
        Object type = s.opt("type");
        if (type instanceof JSONArray) {
            JSONArray ts = (JSONArray) type;
            List<String> alts = new ArrayList<>();
            for (int i = 0; i < ts.length(); i++) {
                alts.add(visitType(ts.optString(i), s));
            }
            return rule(String.join(" | ", alts));
        }
        return visitType(type == null ? "object" : type.toString(), s);
    }

    private String visitType(String type, JSONObject s) {
        switch (type) {
            case "null": return "\"null\"";
            case "boolean": return rule("\"true\" | \"false\"");
            case "string": return stringRule();
            case "integer":
                if (s.has("minimum") && s.optLong("minimum", -1) >= 1) {
                    return rule("[1-9] [0-9]{0,8}");
                }
                return s.has("minimum") && s.optLong("minimum", -1) >= 0
                        ? rule("[0-9] | [1-9] [0-9]{1,8}")
                        : rule("\"-\"? ([0-9] | [1-9] [0-9]{1,8})");
            case "array": return arrayRule(s);
            case "object": return objectRule(s);
            default: throw new IllegalArgumentException("unsupported type: " + type);
        }
    }

    private String stringRule() {
        return rule("\"\\\"\" ( [^\"\\\\\\x7F\\x00-\\x1F] | \"\\\\\" ([\"\\\\/bfnrt] | \"u\" [0-9a-fA-F]{4}) )* \"\\\"\"");
    }

    private String arrayRule(JSONObject s) {
        JSONObject items = s.optJSONObject("items");
        if (items == null) throw new IllegalArgumentException("array needs items");
        String it = visit(items);
        return rule("\"[\" ( " + it + " ( \",\" " + it + " )* )? \"]\"");
    }

    private String objectRule(JSONObject s) {
        JSONObject props = s.optJSONObject("properties");
        if (props == null || props.length() == 0) return "\"{}\"";
        JSONArray req = s.optJSONArray("required");
        java.util.Set<String> required = new java.util.HashSet<>();
        if (req != null) for (int i = 0; i < req.length(); i++) required.add(req.optString(i));
        // 声明顺序：org.json 的 JSONObject 不保序，靠 "x-order" 或 required 顺序兜底
        List<String> keys = orderedKeys(s, props);
        // 结构：第一个必出键打头；没有必出键时整体退化为「各键可省」（本项目不用这种形态）
        StringBuilder body = new StringBuilder("\"{\"");
        boolean first = true;
        for (String k : keys) {
            String kv = literal(k) + " \":\" " + visit(props.optJSONObject(k));
            boolean must = required.contains(k);
            if (first) {
                if (!must) throw new IllegalArgumentException("first property must be required: " + k);
                body.append(" ").append(kv);
                first = false;
            } else if (must) {
                body.append(" \",\" ").append(kv);
            } else {
                body.append(" ( \",\" ").append(kv).append(" )?");
            }
        }
        body.append(" \"}\"");
        return rule(body.toString());
    }

    private static List<String> orderedKeys(JSONObject s, JSONObject props) {
        List<String> keys = new ArrayList<>();
        JSONArray order = s.optJSONArray("x-order");
        if (order != null) {
            for (int i = 0; i < order.length(); i++) {
                String k = order.optString(i);
                if (props.has(k) && !keys.contains(k)) keys.add(k);
            }
        }
        java.util.Iterator<String> it = props.keys();
        List<String> rest = new ArrayList<>();
        while (it.hasNext()) {
            String k = it.next();
            if (!keys.contains(k)) rest.add(k);
        }
        java.util.Collections.sort(rest);
        keys.addAll(rest);
        return keys;
    }

    /** JSON 值 → GBNF 字面量（先按 JSON 编码，再按 GBNF 字符串转义）。 */
    static String literal(Object v) {
        String json;
        if (v == null || v == JSONObject.NULL) json = "null";
        else if (v instanceof String) json = JSONObject.quote((String) v);
        else json = String.valueOf(v);
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"' || c == '\\') b.append('\\');
            if (c == '\n') { b.append("\\n"); continue; }
            if (c == '\r') { b.append("\\r"); continue; }
            if (c == '\t') { b.append("\\t"); continue; }
            b.append(c);
        }
        return b.append('"').toString();
    }
}
