package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 大白话回读（设计第 7 节第 2 条）：从心法 JSON 直接生成，不经 AI，所以它说的就是会执行的。
 * 每块积木的说法来自 BlockDef.say；不认识的积木明说「需要更新软件」，不猜。纯 Java。
 */
public final class SpecReadback {

    private static final Pattern SLOT = Pattern.compile("\\{(t\\.)?([A-Za-z0-9_]+)\\}");
    private static final Pattern OPTIONAL = Pattern.compile("\\[([^\\[\\]]*)\\]");
    private static final String INDENT = "   ";

    /** 给心法 id 回它的名字（「接着跑」回读用）；没有就回 null。App 启动时由 XinfaBlocks 装上，单测里不装。 */
    private static volatile SpecDiff.Lookup targetNames;

    public static void setTargetNames(SpecDiff.Lookup names) {
        targetNames = names;
    }

    private final BlockRegistry registry;
    private final boolean en;

    public SpecReadback(BlockRegistry registry, boolean en) {
        this.registry = registry;
        this.en = en;
    }

    /** 整条心法的回读，一行一句。 */
    public List<String> lines(XinfaSpec spec) {
        List<String> out = new ArrayList<>();
        String mode = modeLine(spec.mode());
        if (mode != null) out.add(mode);
        StringBuilder when = new StringBuilder(en ? "When " : "当 ");
        if (spec.triggers().isEmpty()) when.append(en ? "(no trigger yet)" : "（还没有触发）");
        for (int i = 0; i < spec.triggers().size(); i++) {
            if (i > 0) when.append(en ? ", or " : "，或 ");
            when.append(step(spec.triggers().get(i), spec));
        }
        out.add(when.toString());
        List<SpecStep> steps = spec.steps();
        for (int i = 0; i < steps.size(); i++) {
            addStep(steps.get(i), (i + 1) + ". ", "", spec, out);
        }
        String limits = limitsLine(spec);
        if (limits != null) out.add(limits);
        if (spec.hasField("lock_while")) {
            if (XinfaSpec.LOCK_WINDOW.equals(spec.field("lock_while"))) {
                out.add(en ? "Can't be edited during its time window" : "生效的时段里不能改这条心法");
            } else {
                out.add(en ? "(edit lock setting not understood)" : "（不能改的时段没写对）");
            }
        }
        return out;
    }

    public String text(XinfaSpec spec) {
        StringBuilder b = new StringBuilder();
        for (String l : lines(spec)) {
            if (b.length() > 0) b.append('\n');
            b.append(l);
        }
        return b.toString();
    }

    private void addStep(SpecStep s, String bullet, String indent, XinfaSpec spec, List<String> out) {
        if (FlowBlocks.IF.equals(s.block())) {
            out.add(indent + bullet + cond(s, spec));
            for (SpecStep t : s.thenSteps()) addStep(t, "- ", indent + INDENT, spec, out);
            if (!s.elseSteps().isEmpty()) {
                out.add(indent + INDENT + (en ? "otherwise" : "否则"));
                for (SpecStep e : s.elseSteps()) addStep(e, "- ", indent + INDENT, spec, out);
            }
            return;
        }
        out.add(indent + bullet + step(s, spec));
    }

    /** 同 {@link #step(SpecStep)}，里面的变量也说成大白话，不让用户看见 {s2.text}（11.14）。 */
    public String step(SpecStep s, XinfaSpec spec) {
        if (FlowBlocks.LOGIC.equals(s.block())) return logic(s, spec);
        return friendly(step(s), spec);
    }

    /** 文字里的变量换成大白话：〔现在几点〕〔写一句理由的理由〕；指向的积木不在了写〔引用断了〕。 */
    public String friendly(String text, XinfaSpec spec) {
        if (text == null) return "";
        Map<String, String> vars = new HashMap<>();
        for (String n : TextVars.names(text)) {
            String l = SpecScope.varLabel(registry, spec, n, en);
            if (l != null) vars.put(n, en ? "[" + l + "]" : "〔" + l + "〕");
        }
        return TextVars.render(text, vars);
    }

    /** 「如果」那一句。 */
    public String condition(SpecStep s, XinfaSpec spec) {
        return cond(s, spec);
    }

    /** 一块积木的一句话。 */
    public String step(SpecStep s) {
        BlockDef d = registry.get(s.block());
        if (d == null) {
            return en ? "(needs a newer app: " + s.block() + ")" : "（这块积木需要更新软件：" + s.block() + "）";
        }
        if (FlowBlocks.CHAIN.equals(d.id)) return chain(s, d);
        String tpl = d.say(en);
        // 先处理 [ ... ] 可省略片段：里面有一个占位是空的，整段省掉
        Matcher om = OPTIONAL.matcher(tpl);
        StringBuffer b = new StringBuffer();
        while (om.find()) {
            String inner = fill(om.group(1), s, d);
            boolean empty = hasEmptySlot(om.group(1), s, d);
            om.appendReplacement(b, Matcher.quoteReplacement(empty ? "" : inner));
        }
        om.appendTail(b);
        return fill(b.toString(), s, d);
    }

    /** 「接着跑「晚间收束」」：说出目标的名字；还没选、找不到了也明说（#47 复查）。 */
    private String chain(SpecStep s, BlockDef d) {
        String id = String.valueOf(d.value(s, "target")).trim();
        if (id.isEmpty()) return en ? "Then run another rule (not picked yet)" : "接着跑另一条心法（还没选）";
        SpecDiff.Lookup names = targetNames;
        String name = names == null ? id : names.spec(id);
        if (name == null) return en ? "Then run another rule (it's gone)" : "接着跑另一条心法（那一条找不到了）";
        return en ? "Then run \"" + name + "\"" : "接着跑「" + name + "」";
    }

    private String fill(String tpl, SpecStep s, BlockDef d) {
        Matcher m = SLOT.matcher(tpl);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String v = slot(m.group(1) != null, m.group(2), s, d);
            m.appendReplacement(b, Matcher.quoteReplacement(v == null ? m.group(0) : v));
        }
        m.appendTail(b);
        return b.toString();
    }

    private boolean hasEmptySlot(String tpl, SpecStep s, BlockDef d) {
        Matcher m = SLOT.matcher(tpl);
        while (m.find()) {
            String v = slot(m.group(1) != null, m.group(2), s, d);
            if (v == null || v.trim().isEmpty()) return true;
        }
        return false;
    }

    /** 占位的值：{名} 是旋钮，{t.键} 是显示文字（用户改过用改过的）。模板写错的回 null，原样显示。 */
    private String slot(boolean isText, String key, SpecStep s, BlockDef d) {
        if (isText) {
            TextSlot t = d.text(key);
            if (t == null) return null;
            String v = s.text(key);
            return v != null ? v : t.def(en);
        }
        Param p = d.param(key);
        if (p == null) return null;
        return p.display(s.param(key), en);
    }

    private String cond(SpecStep s, XinfaSpec spec) {
        return cond(s.when(), spec, en ? "If " : "如果");
    }

    /** 「并且 / 或者」那一句：都成立 / 任一成立，后面列出几个条件（4d）。 */
    public String logic(SpecStep s, XinfaSpec spec) {
        BlockDef d = registry.get(s.block());
        boolean all = d == null || !"any".equals(d.value(s, "how"));
        StringBuilder b = new StringBuilder(all ? (en ? "All of: " : "都成立：") : (en ? "Any of: " : "任一成立："));
        java.util.List<JSONObject> cs = s.conds();
        if (cs.isEmpty()) return b.append(en ? "(no condition yet)" : "（还没有条件）").toString();
        for (int i = 0; i < cs.size(); i++) {
            if (i > 0) b.append(en ? "; " : "；");
            b.append(cond(cs.get(i), spec, ""));
        }
        return b.toString();
    }

    private String cond(JSONObject w, XinfaSpec spec, String head) {
        if (w == null) return head + (en ? "(condition not set)" : "（条件还没写好）");
        String ref = w.optString("ref", "");
        int dot = ref.indexOf('.');
        SpecStep target = null;
        if (dot > 0) {
            for (SpecStep x : spec.allSteps()) if (x.id().equals(ref.substring(0, dot))) target = x;
        }
        BlockDef d = target == null ? null : registry.get(target.block());
        Output o = d == null ? null : d.output(ref.substring(dot + 1));
        if (o == null) return head + (en ? "(condition not set)" : "（条件还没写好）");
        String name = SpecScope.blockName(registry, spec, target, en);
        String who = en ? "\"" + name + "\"" : "「" + name + "」";
        String op = w.optString("op", "==");
        Object value = w.opt("value");
        if (o.type == Output.Type.BOOL) {
            boolean yes = Boolean.TRUE.equals(value) == "==".equals(op);
            if (en) return head + who + (yes ? " " : " not ") + o.en;
            return head + who + (yes ? "" : "没有") + o.zh;
        }
        String answer = SpecScope.answerText(d, target, o, value, en);
        if (answer != null && ("==".equals(op) || "!=".equals(op))) {
            // 「选了第几个」直接写选的是哪一句，不让人对着数字猜
            boolean is = "==".equals(op);
            int n = Param.asInt(value);
            if (en) return head + who + (is ? " answer is " : " answer is not ") + "#" + n + " \"" + friendly(answer, spec) + "\"";
            return head + who + (is ? "选了第 " : "没选第 ") + n + " 个「" + friendly(answer, spec) + "」";
        }
        String label = en ? o.en : o.zh;
        String v = value == null ? "" : String.valueOf(value);
        if (en) return head + who + " " + label + " " + opWord(op) + " " + v;
        return head + who + "的" + label + opWord(op) + " " + v;
    }

    private String opWord(String op) {
        switch (op) {
            case "==": return en ? "is" : "是";
            case "!=": return en ? "is not" : "不是";
            case "<": return en ? "below" : "低于";
            case "<=": return en ? "at most" : "不超过";
            case ">": return en ? "above" : "高于";
            case ">=": return en ? "at least" : "至少";
            default: return op;
        }
    }

    private String modeLine(String mode) {
        if (XinfaSpec.MODE_SHADOW.equals(mode)) return en ? "Log only, no pop-ups" : "只记录，不弹窗";
        if (XinfaSpec.MODE_DRAFT.equals(mode)) return en ? "Draft, not in effect" : "草稿，还没生效";
        if (XinfaSpec.MODE_OFF.equals(mode)) return en ? "Off" : "已关";
        return null;
    }

    private String limitsLine(XinfaSpec spec) {
        List<String> parts = new ArrayList<>();
        if (spec.maxPerDay() > 0) {
            parts.add(en ? "at most " + spec.maxPerDay() + " times a day" : "每天最多 " + spec.maxPerDay() + " 次");
        }
        if (spec.cooldownMin() > 0) {
            String d = Param.duration(spec.cooldownMin(), en);
            parts.add(en ? "then quiet for " + d : "每次之后 " + d + "内不再出手");
        }
        if (parts.isEmpty()) return null;
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (b.length() > 0) b.append(en ? "; " : "；");
            b.append(p);
        }
        return b.toString();
    }
}
