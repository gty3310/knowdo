package com.ti.tasktimer.engine.block;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 一条心法的数据（设计 XINFA-BLOCKS 第 3 节），JSON 形如
 * {"v":1,"id","name","body","mode","rev","triggers":[...],"steps":[...],"limits":{...},"lock_while"}。
 *
 * 读写往返不丢字段：内部包着原 JSON，不认识的字段（新版软件加的）原样写回。
 * 这里只管结构；内容对不对（积木认不认识、旋钮越没越界）归 SpecValidator。
 * 第 1 步还没有存储和执行，Xinfa 仍读原来的存储（第 2 步才切）。纯 Java。
 */
public final class XinfaSpec {

    /** 本版软件读写的格式版本。更高的 v 说明是新版软件写的，整条不跑（设计 5.4）。 */
    public static final int FORMAT = 1;

    public static final String MODE_DRAFT = "draft";
    public static final String MODE_SHADOW = "shadow";
    public static final String MODE_LIVE = "live";
    public static final String MODE_OFF = "off";

    /** lock_while 只认两种：不写（不锁编辑）、window（时段内不许改）。 */
    public static final String LOCK_WINDOW = "window";

    private final JSONObject raw;
    private final List<SpecStep> triggers;
    private final List<SpecStep> steps;

    private XinfaSpec(JSONObject raw) throws SpecException {
        this.raw = raw;
        this.triggers = SpecStep.parseList(raw, "triggers");
        this.steps = SpecStep.parseList(raw, "steps");
    }

    public static XinfaSpec parse(String json) throws SpecException {
        if (json == null) throw new SpecException("null");
        try {
            return new XinfaSpec(new JSONObject(json));
        } catch (JSONException e) {
            throw new SpecException("not json: " + e.getMessage());
        }
    }

    /** 写回 JSON：原样保留全部字段（包括不认识的）。 */
    public String toJson() {
        return raw.toString();
    }

    /** 格式版本；缺了回 0。 */
    public int v() {
        return raw.optInt("v", 0);
    }

    public String id() {
        return raw.optString("id", "");
    }

    public String name() {
        return raw.optString("name", "");
    }

    public String body() {
        return raw.optString("body", "");
    }

    /** draft / shadow / live / off；缺了按 draft，不跑。 */
    public String mode() {
        return raw.optString("mode", MODE_DRAFT);
    }

    public int rev() {
        return raw.optInt("rev", 0);
    }

    public String lockWhile() {
        return raw.optString("lock_while", "");
    }

    /** 两次出手之间至少隔几分钟；0＝不限。 */
    public int cooldownMin() {
        JSONObject l = raw.optJSONObject("limits");
        return l == null ? 0 : l.optInt("cooldown_min", 0);
    }

    /** 每天最多出手几次；0＝不限。 */
    public int maxPerDay() {
        JSONObject l = raw.optJSONObject("limits");
        return l == null ? 0 : l.optInt("max_per_day", 0);
    }

    JSONObject limitsRaw() {
        return raw.optJSONObject("limits");
    }

    boolean hasField(String k) {
        return raw.has(k) && !raw.isNull(k);
    }

    Object field(String k) {
        return raw.opt(k);
    }

    /** 由别处带着跑、不自己排时（如 distract_shadow 跟着 BgPatrol）。 */
    public boolean hasDrivenBy() {
        return hasField(BuiltinSpecs.FIELD_DRIVEN_BY);
    }

    /** 不出现在心法列表里（内部心法）。 */
    public boolean hidden() {
        return raw.optBoolean(BuiltinSpecs.FIELD_HIDDEN, false);
    }

    /** 用户在旧界面改过的触发文字（11.4），没有回空串。 */
    public String triggerNote() {
        return raw.optString(BuiltinSpecs.FIELD_TRIGGER_NOTE, "");
    }

    /** 改一项顶层字段，返回改好的新 JSON（原对象不动）；rev 加一。 */
    public String with(String key, Object value) throws SpecException {
        try {
            org.json.JSONObject o = new org.json.JSONObject(raw.toString());
            o.put(key, value);
            o.put("rev", o.optInt("rev", 0) + 1);
            return o.toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    /** 只改 rev（编辑器存的时候按库里的 rev 往上加），返回新 JSON。 */
    public String withRev(int rev) throws SpecException {
        try {
            return new org.json.JSONObject(raw.toString()).put("rev", rev).toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    /**
     * 改某一步（或某个触发）的一个旋钮，返回改好的新 JSON（原对象不动）；rev 加一。
     * 找不到这一步抛 SpecException。改完是否合格由调用方再跑一遍 SpecValidator。
     */
    public String withParam(String stepId, String name, Object value) throws SpecException {
        try {
            org.json.JSONObject o = new org.json.JSONObject(raw.toString());
            org.json.JSONObject st = find(o.optJSONArray("triggers"), stepId);
            if (st == null) st = find(o.optJSONArray("steps"), stepId);
            if (st == null) throw new SpecException("no step " + stepId);
            org.json.JSONObject p = st.optJSONObject("p");
            if (p == null) {
                p = new org.json.JSONObject();
                st.put("p", p);
            }
            p.put(name, value);
            o.put("rev", o.optInt("rev", 0) + 1);
            return o.toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    private static org.json.JSONObject find(org.json.JSONArray a, String id) {
        if (a == null) return null;
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            if (id.equals(x.optString("id", ""))) return x;
            org.json.JSONObject in = find(x.optJSONArray("then"), id);
            if (in == null) in = find(x.optJSONArray("else"), id);
            if (in != null) return in;
        }
        return null;
    }

    public List<SpecStep> triggers() {
        return triggers;
    }

    public List<SpecStep> steps() {
        return steps;
    }

    /** 全部步骤（不含触发），按执行先后、分叉里的紧跟在「如果」后面。 */
    public List<SpecStep> allSteps() {
        List<SpecStep> out = new ArrayList<>();
        flatten(steps, out);
        return out;
    }

    private static void flatten(List<SpecStep> in, List<SpecStep> out) {
        for (SpecStep s : in) {
            out.add(s);
            flatten(s.thenSteps(), out);
            flatten(s.elseSteps(), out);
        }
    }
}
