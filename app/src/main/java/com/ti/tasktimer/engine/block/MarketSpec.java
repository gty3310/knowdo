package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 心法集市的纯逻辑（不依赖 Android）：公开出去的是什么、哪些心法不能公开、拿回来的那份长什么样、它能对手机做什么。
 *
 * <p>公开的 JSON 按白名单重新拼：名字、正文、触发、步骤、限制、锁定时段。开关状态、来源、内置记号、
 * 任何不认识的字段都不带。账号和软件名单本来就不在心法里。
 */
public final class MarketSpec {

    /** 标签：云端只认这几个键（docs/migrations/2026-12-30-xinfa-market.sql）。 */
    public static final List<String> TAGS = Collections.unmodifiableList(
            Arrays.asList("sleep", "focus", "study", "calm", "phone"));
    public static final int MAX_TAGS = 3;
    public static final int MAX_NICKNAME = 16;
    public static final int MAX_BYTES = 32 * 1024;
    /** 拿来的那份记着来自哪条、谁写的；随心法一起同步到别的设备。 */
    public static final String FIELD_FROM = "market_from";

    /** 不能公开或拿走的原因。 */
    public enum Refusal {
        /** 有能上网或连别的服务的积木：别人写的心法不能把拿走者的内容送出去。 */
        NET,
        /** 「接着跑」指着发布者自己的另一条心法。 */
        CHAIN,
        /** 旧心法包成的一整块，逻辑在软件里，分享出去没有意义。 */
        WHOLE,
        /** 有不认识的积木，或没填好。 */
        UNKNOWN,
        TOO_BIG
    }

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("\\+?\\d[\\d \\-]{5,}\\d");

    /** 看不见的字符（控制、零宽、改书写方向）：昵称里不许有，免得冒充别人。 */
    private static final Pattern HIDDEN_CHARS = Pattern.compile("[\\p{Cc}\\p{Cf}]");

    private MarketSpec() { }

    public static String tagName(String key, boolean en) {
        switch (key) {
            case "sleep": return en ? "Sleep" : "睡觉";
            case "focus": return en ? "Focus" : "专注";
            case "study": return en ? "Study" : "学习";
            case "calm": return en ? "Calm" : "静心";
            case "phone": return en ? "Phone" : "手机";
            default: return key;
        }
    }

    /** 能公开/拿走回 null。 */
    public static Refusal refusal(XinfaSpec spec, BlockRegistry reg) {
        if (spec.hasDrivenBy()) return Refusal.WHOLE;
        List<SpecStep> all = new ArrayList<>(spec.triggers());
        all.addAll(spec.allSteps());
        for (SpecStep s : all) {
            String b = s.block();
            if (b.startsWith("net.") || b.startsWith("conn.")) return Refusal.NET;
            if (FlowBlocks.CHAIN.equals(b)) return Refusal.CHAIN;
            if (reg.get(b) == null) return Refusal.UNKNOWN;
        }
        SpecValidator.Result r = new SpecValidator(reg, Integer.MAX_VALUE).validate(spec);
        if (!r.ok()) return Refusal.UNKNOWN;
        try {
            if (publicJson(spec, reg).getBytes("UTF-8").length > MAX_BYTES) return Refusal.TOO_BIG;
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
        return null;
    }

    /** 发到云端、别人看得到的那份。 */
    public static String publicJson(XinfaSpec spec, BlockRegistry reg) {
        try {
            JSONObject src = new JSONObject(spec.toJson());
            JSONObject out = new JSONObject();
            out.put("v", XinfaSpec.FORMAT);
            out.put("id", "market");
            out.put("name", spec.name());
            out.put("body", spec.body());
            out.put("triggers", steps(src.optJSONArray("triggers"), reg));
            out.put("steps", steps(src.optJSONArray("steps"), reg));
            JSONObject limits = only(src.optJSONObject("limits"), "cooldown_min", "max_per_day");
            if (limits != null) out.put("limits", limits);
            if (src.has("lock_while")) out.put("lock_while", src.get("lock_while"));
            return out.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONArray steps(JSONArray in, BlockRegistry reg) throws JSONException {
        JSONArray out = new JSONArray();
        if (in == null) return out;
        for (int i = 0; i < in.length(); i++) {
            JSONObject s = in.getJSONObject(i);
            BlockDef d = reg.get(s.optString("b", ""));
            JSONObject o = new JSONObject();
            for (String k : new String[] {"id", "b", "prompt"}) {
                if (s.has(k)) o.put(k, s.get(k));
            }
            JSONObject when = only(s.optJSONObject("when"), "ref", "op", "value");
            if (when != null) o.put("when", when);
            JSONArray conds = s.optJSONArray("conds");
            if (conds != null) {
                JSONArray kept = new JSONArray();
                for (int j = 0; j < conds.length(); j++) kept.put(only(conds.getJSONObject(j), "ref", "op", "value"));
                o.put("conds", kept);
            }
            // 旋钮和文字只带这块积木认识的
            JSONObject p = s.optJSONObject("p");
            if (p != null && d != null) {
                JSONObject kept = new JSONObject();
                for (Param q : d.params()) if (p.has(q.name)) kept.put(q.name, p.get(q.name));
                if (kept.length() > 0) o.put("p", kept);
            }
            JSONObject t = s.optJSONObject("t");
            if (t != null && d != null) {
                JSONObject kept = new JSONObject();
                for (TextSlot q : d.texts()) if (t.has(q.key)) kept.put(q.key, t.get(q.key));
                if (kept.length() > 0) o.put("t", kept);
            }
            if (s.has("then")) o.put("then", steps(s.optJSONArray("then"), reg));
            if (s.has("else")) o.put("else", steps(s.optJSONArray("else"), reg));
            out.put(o);
        }
        return out;
    }

    private static JSONObject only(JSONObject in, String... keys) throws JSONException {
        if (in == null) return null;
        JSONObject out = new JSONObject();
        for (String k : keys) if (in.has(k)) out.put(k, in.get(k));
        return out;
    }

    /**
     * 拿回来的那份：云端内容不可信，先按白名单重拼一遍，换新 id、关着、记下来源。
     * 不能拿回 null（原因用 {@link #refusal} 查）。
     */
    public static String takenJson(XinfaSpec shared, BlockRegistry reg, String newId, String marketId, String author) {
        if (refusal(shared, reg) != null) return null;
        try {
            JSONObject o = new JSONObject(publicJson(shared, reg));
            o.put("id", newId);
            o.put("mode", XinfaSpec.MODE_OFF);
            o.put("rev", 0);
            o.put(FIELD_FROM, new JSONObject().put("id", marketId).put("author", author));
            return o.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 拿来的心法的原作者；自己写的回 null。 */
    public static String author(XinfaSpec spec) {
        Object f = spec.field(FIELD_FROM);
        if (!(f instanceof JSONObject)) return null;
        String a = ((JSONObject) f).optString("author", "");
        return a.isEmpty() ? null : a;
    }

    /** 能对手机做什么。names 是要读、要改的积木名；permissions 是要开的权限。 */
    public static final class Can {
        /** 会全屏盖住或锁住软件。 */
        public boolean locks;
        public boolean usesAi;
        public final Set<String> reads = new LinkedHashSet<>();
        public final Set<String> changes = new LinkedHashSet<>();
        public final Set<String> permissions = new LinkedHashSet<>();
    }

    public static Can can(XinfaSpec spec, BlockRegistry reg, boolean en) {
        Can c = new Can();
        List<SpecStep> all = new ArrayList<>(spec.triggers());
        all.addAll(spec.allSteps());
        for (SpecStep s : all) {
            BlockDef d = reg.get(s.block());
            if (d == null) continue;
            if (d.id.equals("act.cover") || d.id.equals("act.lock_until")) c.locks = true;
            if (d.category == BlockDef.Category.AI || d.hasPrompt()) c.usesAi = true;
            if (d.category == BlockDef.Category.READ) c.reads.add(d.name(en));
            if (d.effect == BlockDef.Effect.WRITE) c.changes.add(d.name(en));
            if (d.permission != null) c.permissions.add(d.permission);
        }
        // 文字和提示词里的 {task}、{app} 不用读数据积木也能拿到，一样要列出来
        List<String> texts = writtenTexts(spec, reg);
        for (SpecStep s : all) {
            BlockDef d = reg.get(s.block());
            if (d != null && d.hasPrompt() && s.prompt() == null) texts.add(d.prompt);
        }
        for (String t : texts) {
            for (String n : TextVars.names(t)) {
                if (n.equals("task")) c.reads.add(en ? "current task name" : "正在做的任务名");
                if (n.equals("app")) c.reads.add(en ? "current app name" : "正在用的软件名");
            }
        }
        return c;
    }

    /**
     * 除了回读之外，会一起公开的自己写的字：名字、正文、填的文字旋钮、改过的弹窗文字和提示词。
     * 发布页原样列给用户看，拿的人在详情页也看得到。
     */
    public static List<String> writtenTexts(XinfaSpec spec, BlockRegistry reg) {
        List<String> out = new ArrayList<>();
        List<SpecStep> all = new ArrayList<>(spec.triggers());
        all.addAll(spec.allSteps());
        for (SpecStep s : all) {
            BlockDef d = reg.get(s.block());
            if (d == null) continue;
            for (Param p : d.params()) {
                Object v = s.param(p.name);
                if ((p.type == Param.Type.TEXT || p.type == Param.Type.VAR) && v instanceof String
                        && !((String) v).trim().isEmpty()) {
                    out.add((String) v);
                }
            }
            for (TextSlot t : d.texts()) {
                String v = s.text(t.key);
                if (v != null && !v.trim().isEmpty()) out.add(v);
            }
            if (s.prompt() != null && !s.prompt().trim().isEmpty()) out.add(s.prompt());
        }
        return out;
    }

    /** 公开内容里看起来像邮箱、电话的几段，发布页提醒用户。 */
    public static List<String> personalHits(String publicJson) {
        Set<String> hits = new LinkedHashSet<>();
        for (Pattern p : new Pattern[] {EMAIL, PHONE}) {
            Matcher m = p.matcher(publicJson);
            while (m.find()) hits.add(m.group());
        }
        return new ArrayList<>(hits);
    }

    /** 昵称能用回 true（云端也照这个查一遍）。 */
    public static boolean nicknameOk(String nick) {
        if (nick == null) return false;
        String n = nick.trim();
        int len = n.codePointCount(0, n.length());
        if (HIDDEN_CHARS.matcher(n).find()) return false;
        return len >= 1 && len <= MAX_NICKNAME && n.indexOf('@') < 0 && !n.matches(".*\\d{6,}.*");
    }
}
