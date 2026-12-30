package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 编辑器要问的「这个位置」的事（XINFA-BLOCKS 11.14）：前面一定跑过哪些积木、能用它们的哪些结果、
 * 这块积木能不能放在这里、变量用大白话怎么说。
 *
 * 「前面一定跑过」和 SpecValidator.walk 同一个算法：分叉里的积木，分叉外面不算跑过。
 * 编辑器只列得出校验能过的引用。纯 Java。
 */
public final class SpecScope {

    /** 前面某块积木的一个结果。 */
    public static final class Ref {
        public final SpecStep step;
        public final BlockDef block;
        public final Output output;

        Ref(SpecStep step, BlockDef block, Output output) {
            this.step = step;
            this.block = block;
            this.output = output;
        }

        /** 「步骤id.产出」，写进条件的 ref；文字里外面再加花括号。 */
        public String key() {
            return step.id() + "." + output.name;
        }
    }

    /** 放不了的原因。 */
    public enum Problem {
        /** 「什么时候」一段只能放触发。 */
        NOT_A_TRIGGER,
        /** 触发只能放「什么时候」一段。 */
        TRIGGER_IN_STEPS,
        /** 「如果」里面不能再放「如果」。 */
        IF_TOO_DEEP,
        /** 前面要先有某一块（BlockDef.needs）。 */
        NEEDS_BLOCK,
        /** 「如果」前面还没有能用来判断的结果。 */
        NOTHING_TO_TEST,
        /** 动任务的积木前面还没有一张用户答的弹窗（11.16）。 */
        NEEDS_TAP,
        /** 放松类积木前面聊过天、还没「审一审理由」（11.8）。 */
        NEEDS_REVIEW
    }

    /** 全局文字变量，编辑器按这个顺序列。 */
    public static final String[] GLOBALS = {"now", "app", "task", "name", "body"};

    private SpecScope() {}

    /** 某一步（或触发）现在的位置；没有这一步回 null。 */
    public static SpecEdit.Pos posOf(XinfaSpec spec, String id) {
        for (int i = 0; i < spec.triggers().size(); i++) {
            if (spec.triggers().get(i).id().equals(id)) return SpecEdit.Pos.top("triggers", i);
        }
        for (int i = 0; i < spec.steps().size(); i++) {
            SpecStep s = spec.steps().get(i);
            if (s.id().equals(id)) return SpecEdit.Pos.top("steps", i);
            for (int j = 0; j < s.thenSteps().size(); j++) {
                if (s.thenSteps().get(j).id().equals(id)) return SpecEdit.Pos.branch(s.id(), SpecEdit.THEN, j);
            }
            for (int j = 0; j < s.elseSteps().size(); j++) {
                if (s.elseSteps().get(j).id().equals(id)) return SpecEdit.Pos.branch(s.id(), SpecEdit.ELSE, j);
            }
        }
        return null;
    }

    /** 按 id 找触发或步骤；没有回 null。 */
    public static SpecStep find(XinfaSpec spec, String id) {
        for (SpecStep t : spec.triggers()) if (t.id().equals(id)) return t;
        for (SpecStep s : spec.allSteps()) if (s.id().equals(id)) return s;
        return null;
    }

    private static SpecStep stepAt(XinfaSpec spec, SpecEdit.Pos at) {
        if (at == null || "triggers".equals(at.list)) return null;
        List<SpecStep> list = spec.steps();
        if (at.ifId != null) {
            SpecStep s = find(spec, at.ifId);
            if (s == null) return null;
            list = SpecEdit.THEN.equals(at.list) ? s.thenSteps() : s.elseSteps();
        }
        return at.index >= 0 && at.index < list.size() ? list.get(at.index) : null;
    }

    /** 走到 at 这个位置之前，每条路上都一定跑过的步骤，按先后。 */
    public static List<SpecStep> before(XinfaSpec spec, SpecEdit.Pos at) {
        List<SpecStep> out = new ArrayList<>();
        if (at == null || "triggers".equals(at.list)) return out;
        for (int i = 0; i < spec.steps().size(); i++) {
            SpecStep s = spec.steps().get(i);
            if (at.ifId == null) {
                if (i >= at.index) return out;
            } else if (s.id().equals(at.ifId)) {
                List<SpecStep> br = SpecEdit.THEN.equals(at.list) ? s.thenSteps() : s.elseSteps();
                for (int j = 0; j < br.size() && j < at.index; j++) out.add(br.get(j));
                return out;
            }
            out.add(s);
        }
        return out;
    }

    /** at 这个位置能用的前面的结果；types 为空＝不限类型。 */
    public static List<Ref> refs(BlockRegistry reg, XinfaSpec spec, SpecEdit.Pos at, Output.Type... types) {
        List<Ref> out = new ArrayList<>();
        // at 上已经有一步、又是不许碰通知内容的积木（给 AI 的、写笔记的）：这些结果不列给它
        SpecStep here = stepAt(spec, at);
        boolean local = here == null || SpecValidator.mayUseLocal(here.block());
        java.util.Set<String> kept = new java.util.HashSet<>();
        for (SpecStep s : before(spec, at)) {
            BlockDef d = reg.get(s.block());
            if (d == null) continue;
            SpecValidator.keep(reg, s, kept);
            if (!local && kept.contains(s.id())) continue;
            for (Output o : d.outputs()) {
                boolean fits = types.length == 0;
                for (Output.Type t : types) fits |= o.type == t;
                if (fits) out.add(new Ref(s, d, o));
            }
        }
        return out;
    }

    /** d 能不能放在 at；能放回 null。 */
    public static Problem placeProblem(BlockRegistry reg, XinfaSpec spec, SpecEdit.Pos at, BlockDef d) {
        boolean trigger = d.role == BlockDef.Role.TRIGGER;
        if ("triggers".equals(at.list)) return trigger ? null : Problem.NOT_A_TRIGGER;
        if (trigger) return Problem.TRIGGER_IN_STEPS;
        if (FlowBlocks.IF.equals(d.id)) {
            if (at.ifId != null) return Problem.IF_TOO_DEEP;
            if (refs(reg, spec, at).isEmpty()) return Problem.NOTHING_TO_TEST;
        }
        if (FlowBlocks.LOGIC.equals(d.id) && refs(reg, spec, at).isEmpty()) return Problem.NOTHING_TO_TEST;
        if (d.needs != null) {
            for (SpecStep s : before(spec, at)) if (d.needs.equals(s.block())) return null;
            return Problem.NEEDS_BLOCK;
        }
        if (com.ti.tasktimer.engine.block.blocks.TaskBlocks.NEEDS_TAP.contains(d.id)) {
            // 动任务要先有人点过（11.16）：前面一定跑过的步骤里要有一张用户答的弹窗
            for (SpecStep s : before(spec, at)) {
                if (com.ti.tasktimer.engine.block.blocks.TaskBlocks.USER_TAPS.contains(s.block())) return null;
            }
            return Problem.NEEDS_TAP;
        }
        // 放松类（临时放行）前面跑过聊天、又没审理由：聊完不算关口（11.8），库里就不让放
        if (d.effect == BlockDef.Effect.RELAX && chatPending(reg, before(spec, at), false)) return Problem.NEEDS_REVIEW;
        return null;
    }

    /** 和校验器的 chatGate 同一个算法：走完这一串，是不是跑过聊天、后面还没审理由（分叉任一路欠着就算欠着）。 */
    private static boolean chatPending(BlockRegistry reg, List<SpecStep> steps, boolean pending) {
        for (SpecStep s : steps) {
            if (com.ti.tasktimer.engine.block.blocks.UiBlocks.isChat(s.block())) pending = true;
            else if ("ai.review_reason".equals(s.block())) pending = false;
            if (FlowBlocks.IF.equals(s.block())) {
                boolean a = chatPending(reg, s.thenSteps(), pending);
                boolean b = chatPending(reg, s.elseSteps(), pending);
                pending = a || b;
            }
        }
        return pending;
    }

    /**
     * 「正在用」「已持续」放在只看一眼的触发后面：只会在那一刻看一次，多半不是用户想要的（11.14）。
     * 有一个触发不是「每天某段时间」就提示。
     */
    public static boolean looksOnlyOnce(XinfaSpec spec, SpecStep step) {
        if (!"cond.using_class".equals(step.block()) && !"cond.lasted".equals(step.block())) return false;
        for (SpecStep t : spec.triggers()) if (!"trigger.window".equals(t.block())) return true;
        return false;
    }

    /** 这条心法用到的系统权限，按出现先后，不重复。 */
    public static Set<String> permissions(BlockRegistry reg, XinfaSpec spec) {
        Set<String> out = new LinkedHashSet<>();
        List<SpecStep> all = new ArrayList<>(spec.triggers());
        all.addAll(spec.allSteps());
        for (SpecStep s : all) {
            BlockDef d = reg.get(s.block());
            if (d != null && d.permission != null) out.add(d.permission);
        }
        return out;
    }

    // ---------------- 大白话 ----------------

    /** 积木名；同一种积木有好几块时带上第几块，免得分不清（「写一句理由 2」）。 */
    public static String blockName(BlockRegistry reg, XinfaSpec spec, SpecStep step, boolean en) {
        BlockDef d = reg.get(step.block());
        if (d == null) return step.block();
        int count = 0;
        int mine = 0;
        for (SpecStep s : spec.allSteps()) {
            if (!s.block().equals(step.block())) continue;
            count++;
            if (s.id().equals(step.id())) mine = count;
        }
        return count > 1 && mine > 0 ? d.name(en) + " " + mine : d.name(en);
    }

    /** 文字变量（now、s2.text）的大白话；带点但指向的积木或结果不在了，说「引用断了」；都不认识回 null。 */
    public static String varLabel(BlockRegistry reg, XinfaSpec spec, String var, boolean en) {
        int dot = var.indexOf('.');
        if (dot < 0) {
            switch (var) {
                case "now": return en ? "time now" : "现在几点";
                case "app": return en ? "app in use" : "正在用的软件";
                case "task": return en ? "task being timed" : "正在做的任务";
                case "name": return en ? "name of this rule" : "这条心法的名字";
                case "body": return en ? "words of this rule" : "心法文字";
                default: return null;
            }
        }
        SpecStep s = null;
        for (SpecStep x : spec.allSteps()) if (x.id().equals(var.substring(0, dot))) s = x;
        BlockDef d = s == null ? null : reg.get(s.block());
        Output o = d == null ? null : d.output(var.substring(dot + 1));
        if (o == null) return en ? "broken link" : "引用断了";
        String name = blockName(reg, spec, s, en);
        return en ? name + ": " + o.en : name + "：" + o.zh;
    }

    /**
     * 「选了第几个 / 点了第几档」对应的那一句；不是这种结果、或数字不在范围里回 null。
     */
    public static String answerText(BlockDef d, SpecStep step, Output o, Object value, boolean en) {
        if (!"choice".equals(o.name)) return null;
        Integer n = Param.asInt(value);
        String prefix = "ui.options".equals(d.id) ? "o" : "ui.self_ask".equals(d.id) ? "a" : null;
        if (n == null || prefix == null || n < 1 || n > answerCount(d, step)) return null;
        return d.textValue(step, prefix + n, en);
    }

    /** 这一块有几个可选的回答；不是选择类积木回 0。 */
    public static int answerCount(BlockDef d, SpecStep step) {
        if ("ui.self_ask".equals(d.id)) return 3;
        if (!"ui.options".equals(d.id)) return 0;
        Integer n = Param.asInt(d.value(step, "count"));
        return n == null ? 0 : Math.max(0, Math.min(4, n));
    }

    /**
     * 这一块最多聊几轮。不是聊天的积木（「AI 说一句」也带提示词，但没有这个旋钮）按 3，
     * 不能直接拆箱：出卡会空指针，弹窗就再也出不来。
     */
    public static int chatRounds(BlockDef d, SpecStep step) {
        Integer n = Param.asInt(d.value(step, "rounds"));
        return n == null || n <= 0 ? 3 : n;
    }

    /** 「试一下」用的假结果：每个引用填成〔大白话〕，卡上不出现 {s2.text}。 */
    public static JSONObject sampleOutputs(BlockRegistry reg, XinfaSpec spec, boolean en) {
        JSONObject out = new JSONObject();
        for (SpecStep s : spec.allSteps()) {
            BlockDef d = reg.get(s.block());
            if (d == null) continue;
            for (Output o : d.outputs()) {
                String key = s.id() + "." + o.name;
                String l = varLabel(reg, spec, key, en);
                try {
                    out.put(key, en ? "[" + l + "]" : "〔" + l + "〕");
                } catch (JSONException ignored) {
                    // 键是非空字符串，不会抛
                }
            }
        }
        return out;
    }
}
