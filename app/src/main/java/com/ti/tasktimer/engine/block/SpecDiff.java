package com.ti.tasktimer.engine.block;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;

/**
 * 这次保存要不要过 XinfaGate（XINFA-BLOCKS 11.15，4a）。只回答这一件事。
 *
 * 和「最后一次生效的那版」（spec_live）比，不和上一版比：只比上一版的话，先关掉、改松、再打开就绕过去了。
 *
 * | 情况 | 结果 |
 * | 正在锁定，或在 lock_while 时段内 | BLOCKED：改、关、删都不行，只能走逃生口 |
 * | 要生效，spec_live 那版含 RESTRICT，会影响执行的部分变了 | GATE |
 * | 要生效，spec_live 没有或不含 RESTRICT | OK（新加约束不用过门） |
 * | 没在锁定时关掉、删掉、转草稿、转只记录 | OK（{@link #GATE_OFF_OR_DELETE} 默认 false） |
 *
 * 什么算「只改显示文字」：name、t 里的字、body。但正文被提示词引用、或那块积木的产出被条件、参数、
 * 提示词引用时，就算影响执行。不认识的字段也按影响执行算。纯 Java。
 */
public final class SpecDiff {

    public enum Verdict { OK, GATE, BLOCKED }

    /**
     * 没在锁定时关掉或删掉含限制的心法要不要过门。设计默认不过（Ti 还没确认，2026-12-28），
     * 想改成要过门只改这一处。
     */
    public static boolean GATE_OFF_OR_DELETE = false;

    /** 查「接着跑」的目标：给 id 回 JSON，没有回 null。B4e 才有 flow.chain，之前可以传 null。 */
    public interface Lookup {
        String spec(String id);
    }

    private final BlockRegistry registry;
    private final Lookup lookup;

    public SpecDiff(BlockRegistry registry, Lookup lookup) {
        this.registry = registry;
        this.lookup = lookup;
    }

    /**
     * @param live     spec_live 里这条心法最后一次生效的 JSON，没有传 null
     * @param next     要存的 JSON；删除传 null
     * @param lockedNow 正在锁定或在 lock_while 时段里
     */
    public Verdict check(String live, String next, boolean lockedNow) {
        if (lockedNow) return Verdict.BLOCKED;
        XinfaSpec n = parseOrNull(next);
        boolean goingLive = n != null && XinfaSpec.MODE_LIVE.equals(n.mode());
        XinfaSpec l = parseOrNull(live);
        if (l == null || !hasRestrict(l)) return Verdict.OK;
        if (!goingLive) return GATE_OFF_OR_DELETE ? Verdict.GATE : Verdict.OK;
        return executionChanged(l, n) ? Verdict.GATE : Verdict.OK;
    }

    /** 含 RESTRICT 积木；「接着跑」的目标含也算（最多看 3 层）。 */
    public boolean hasRestrict(XinfaSpec s) {
        return hasRestrict(s, 0, new HashSet<String>());
    }

    private boolean hasRestrict(XinfaSpec s, int depth, Set<String> seen) {
        if (s == null || depth > 3 || !seen.add(s.id())) return false;
        for (SpecStep st : s.allSteps()) {
            BlockDef d = registry.get(st.block());
            if (d != null && d.effect == BlockDef.Effect.RESTRICT) return true;
            if ("flow.chain".equals(st.block()) && lookup != null) {
                Object t = st.param("target");
                if (t instanceof String && hasRestrict(parseOrNull(lookup.spec((String) t)), depth + 1, seen)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 去掉只管显示的部分后，两版还一样不一样。 */
    public boolean executionChanged(XinfaSpec a, XinfaSpec b) {
        JSONObject x = executionPart(a);
        JSONObject y = executionPart(b);
        for (JSONObject o : new JSONObject[] {x, y}) {
            stripDefaults(o.optJSONArray("triggers"));
            stripDefaults(o.optJSONArray("steps"));
            stripEmpty(o);
        }
        return !canonical(x).equals(canonical(y));
    }

    /** 只管显示的字段拿掉以后剩下的（给比较用）。 */
    static JSONObject executionPart(XinfaSpec s) {
        try {
            JSONObject o = new JSONObject(s.toJson());
            o.remove("rev");
            o.remove("mode");
            if (!promptsUse(s, "{name}")) o.remove("name");
            o.remove(BuiltinSpecs.FIELD_TRIGGER_NOTE);
            Set<String> referenced = referencedSteps(s);
            if (!bodyInPrompt(s)) o.remove("body");
            stripTexts(o.optJSONArray("triggers"), referenced);
            stripTexts(o.optJSONArray("steps"), referenced);
            stripEmpty(o);
            return o;
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** 参数、提示词写的就是默认值，和没写一样执行：去掉再比（按两下「＋」「−」回到原处不该过门）。 */
    private void stripDefaults(JSONArray a) {
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            BlockDef d = x == null ? null : registry.get(x.optString("b"));
            if (d == null) continue;
            JSONObject p = x.optJSONObject("p");
            if (p != null) {
                for (String k : keys(p)) {
                    Param def = d.param(k);
                    if (p.isNull(k) || (def != null && canonical(def.def).equals(canonical(p.opt(k))))) p.remove(k);
                }
            }
            if (d.prompt != null && d.prompt.equals(x.opt("prompt"))) x.remove("prompt");
            stripDefaults(x.optJSONArray("then"));
            stripDefaults(x.optJSONArray("else"));
        }
    }

    /**
     * 空的 p / t / then / else / limits 和没写是一回事，执行起来没有区别：去掉再比，
     * 免得「改了又改回去」也要过门（#41 复查）。limits 里的 0 就是不限，也去掉。
     */
    private static void stripEmpty(JSONObject o) {
        JSONObject l = o.optJSONObject("limits");
        if (l != null) {
            for (String k : new String[] {"cooldown_min", "max_per_day"}) {
                Integer n = Param.asInt(l.opt(k));
                if (n != null && n == 0) l.remove(k);
            }
            if (l.length() == 0) o.remove("limits");
        }
        stripEmptyIn(o.optJSONArray("triggers"));
        stripEmptyIn(o.optJSONArray("steps"));
    }

    private static void stripEmptyIn(JSONArray a) {
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            for (String k : new String[] {"p", "t"}) {
                JSONObject b = x.optJSONObject(k);
                if (b != null && b.length() == 0) x.remove(k);
            }
            for (String k : new String[] {"then", "else"}) {
                JSONArray b = x.optJSONArray(k);
                if (b == null) continue;
                if (b.length() == 0) x.remove(k);
                else stripEmptyIn(b);
            }
        }
    }

    private static void stripTexts(JSONArray a, Set<String> referenced) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            if (!referenced.contains(x.optString("id"))) x.remove("t");
            stripTexts(x.optJSONArray("then"), referenced);
            stripTexts(x.optJSONArray("else"), referenced);
        }
    }

    /** 产出被条件、参数、提示词引用的步骤（文字里的引用不算：只影响显示）。 */
    private static Set<String> referencedSteps(XinfaSpec s) {
        Set<String> out = new HashSet<>();
        List<SpecStep> all = new ArrayList<>(s.triggers());
        all.addAll(s.allSteps());
        for (SpecStep st : all) {
            JSONObject w = st.when();
            if (w != null) {
                String ref = w.optString("ref", "");
                int dot = ref.indexOf('.');
                if (dot > 0) out.add(ref.substring(0, dot));
            }
            List<String> vals = new ArrayList<>();
            JSONObject p = st.raw.optJSONObject("p");
            if (p != null) {
                for (String k : keys(p)) {
                    Object v = p.opt(k);
                    if (v instanceof String) vals.add((String) v);
                }
            }
            if (st.prompt() != null) vals.add(st.prompt());
            for (String v : vals) {
                Matcher m = SpecValidator.REF.matcher(v);
                while (m.find()) out.add(m.group(1));
            }
        }
        return out;
    }

    /**
     * 正文影响执行：提示词里引用了 {body}，或用了「审一审理由」——它总把正文发给 AI 判理由
     * （XinfaBlocks.review），不看提示词里写没写 {body}（#41 复查）。
     */
    private static boolean bodyInPrompt(XinfaSpec s) {
        if (promptsUse(s, "{body}")) return true;
        for (SpecStep st : s.allSteps()) {
            if ("ai.review_reason".equals(st.block())) return true;
        }
        return false;
    }

    private static boolean promptsUse(XinfaSpec s, String var) {
        for (SpecStep st : s.allSteps()) {
            String pr = st.prompt();
            if (pr != null && pr.contains(var)) return true;
        }
        return false;
    }

    /** 键排好序的 JSON 文本，用来比两份是否一样。 */
    static String canonical(Object v) {
        StringBuilder b = new StringBuilder();
        write(v, b);
        return b.toString();
    }

    private static void write(Object v, StringBuilder b) {
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            List<String> ks = keys(o);
            Collections.sort(ks);
            b.append('{');
            boolean first = true;
            for (String k : ks) {
                if (!first) b.append(',');
                first = false;
                b.append(JSONObject.quote(k)).append(':');
                write(o.opt(k), b);
            }
            b.append('}');
        } else if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            b.append('[');
            for (int i = 0; i < a.length(); i++) {
                if (i > 0) b.append(',');
                write(a.opt(i), b);
            }
            b.append(']');
        } else if (v instanceof String) {
            b.append(JSONObject.quote((String) v));
        } else if (v instanceof Number) {
            // 1 和 1.0 算一样
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && !Double.isInfinite(d)) b.append((long) d);
            else b.append(d);
        } else {
            b.append(String.valueOf(v));
        }
    }

    private static List<String> keys(JSONObject o) {
        List<String> out = new ArrayList<>();
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) out.add(it.next());
        return out;
    }

    private static XinfaSpec parseOrNull(String json) {
        if (json == null) return null;
        try {
            return XinfaSpec.parse(json);
        } catch (SpecException e) {
            return null;
        }
    }
}
