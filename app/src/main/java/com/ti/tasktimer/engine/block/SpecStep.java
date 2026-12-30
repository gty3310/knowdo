package com.ti.tasktimer.engine.block;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 心法里的一个步骤（或一个触发）：{"id", "b", "p", "t", "prompt", "when", "then", "else"}。
 * 直接包着原 JSON 对象，不认识的字段原样留着，写回时一个不丢。纯 Java。
 */
public final class SpecStep {

    final JSONObject raw;
    private final List<SpecStep> thenSteps;
    private final List<SpecStep> elseSteps;

    SpecStep(JSONObject raw) throws SpecException {
        this.raw = raw;
        this.thenSteps = parseList(raw, "then");
        this.elseSteps = parseList(raw, "else");
    }

    static List<SpecStep> parseList(JSONObject parent, String key) throws SpecException {
        if (!parent.has(key) || parent.isNull(key)) return Collections.emptyList();
        JSONArray a = parent.optJSONArray(key);
        if (a == null) throw new SpecException(key + " is not an array");
        List<SpecStep> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) throw new SpecException(key + "[" + i + "] is not an object");
            out.add(new SpecStep(o));
        }
        return Collections.unmodifiableList(out);
    }

    /** 步骤 id，心法内唯一，挪位置不变；缺了回空串。 */
    public String id() {
        return raw.optString("id", "");
    }

    /** 积木 id；缺了回空串。 */
    public String block() {
        return raw.optString("b", "");
    }

    /** 旋钮值；没设回 null（用默认值）。 */
    public Object param(String name) {
        JSONObject p = raw.optJSONObject("p");
        if (p == null || !p.has(name) || p.isNull(name)) return null;
        return p.opt(name);
    }

    /** 设过的旋钮名。 */
    public List<String> paramNames() {
        return keys(raw.optJSONObject("p"));
    }

    /** 用户改过的显示文字；没改回 null（跟随默认值）。 */
    public String text(String key) {
        JSONObject t = raw.optJSONObject("t");
        if (t == null || !t.has(key) || t.isNull(key)) return null;
        return t.optString(key, null);
    }

    /** 改过的文字键。 */
    public List<String> textKeys() {
        return keys(raw.optJSONObject("t"));
    }

    /** 用户改过的提示词；没改回 null。 */
    public String prompt() {
        if (!raw.has("prompt") || raw.isNull("prompt")) return null;
        return raw.optString("prompt", null);
    }

    public boolean hasPromptField() {
        return raw.has("prompt") && !raw.isNull("prompt");
    }

    /** 「如果」的条件 {"ref","op","value"}；没有回 null。 */
    public JSONObject when() {
        return raw.optJSONObject("when");
    }

    public boolean hasWhenField() {
        return raw.has("when") && !raw.isNull("when");
    }

    /** 「并且 / 或者」的几个条件，每个和 when 同样写法；没有回空表。坏的项（不是对象）跳过。 */
    public List<JSONObject> conds() {
        List<JSONObject> out = new ArrayList<>();
        org.json.JSONArray a = raw.optJSONArray("conds");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(o);
        }
        return out;
    }

    public boolean hasCondsField() {
        return raw.has("conds") && !raw.isNull("conds");
    }

    /** 这一步写的所有条件：「如果」的 when，加「并且 / 或者」的 conds。找引用、改引用都用这个。 */
    public List<JSONObject> conditions() {
        List<JSONObject> out = new ArrayList<>();
        JSONObject w = when();
        if (w != null) out.add(w);
        out.addAll(conds());
        return out;
    }

    /** 写了但类型不对的字段：p / t / when 必须是对象，prompt 必须是文字。 */
    public List<String> badlyTypedFields() {
        List<String> out = new ArrayList<>();
        for (String k : new String[] {"p", "t", "when"}) {
            if (raw.has(k) && !raw.isNull(k) && raw.optJSONObject(k) == null) out.add(k);
        }
        if (raw.has("prompt") && !raw.isNull("prompt") && !(raw.opt("prompt") instanceof String)) out.add("prompt");
        if (hasCondsField() && raw.optJSONArray("conds") == null) out.add("conds");
        return out;
    }

    public boolean hasBranches() {
        return raw.has("then") || raw.has("else");
    }

    public List<SpecStep> thenSteps() {
        return thenSteps;
    }

    public List<SpecStep> elseSteps() {
        return elseSteps;
    }

    /** 旋钮和文字里写的原始值（含 {步骤.产出} 引用的字符串），给校验器找引用。 */
    List<String> stringValues() {
        List<String> out = new ArrayList<>();
        collect(raw.optJSONObject("p"), out);
        collect(raw.optJSONObject("t"), out);
        String pr = prompt();
        if (pr != null) out.add(pr);
        return out;
    }

    private static void collect(JSONObject o, List<String> out) {
        if (o == null) return;
        for (String k : keys(o)) {
            Object v = o.opt(k);
            if (v instanceof String) out.add((String) v);
        }
    }

    private static List<String> keys(JSONObject o) {
        if (o == null) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) out.add(it.next());
        Collections.sort(out);
        return out;
    }
}
