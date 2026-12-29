package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;

/**
 * 把一条心法的步骤编成一串指令，解释器只认一个指令下标（pc），存盘、恢复都只要这一个数。
 *
 * 「如果 / 否则」编成：IF（条件不成立就跳到 else 段）→ then 段 → JUMP（跳过 else 段）→ else 段。
 * 同一份 JSON 每次编出来都一样，所以存盘时只存 pc 和心法 JSON，恢复时重编一次即可。
 * 没有往回跳的指令，所以不会死循环。纯 Java。
 */
public final class Program {

    public enum Op { STEP, IF, JUMP }

    public static final class Ins {
        public final Op op;
        public final SpecStep step;
        /** IF：条件不成立时跳到哪；JUMP：跳到哪。STEP 为 -1。 */
        public final int target;
        /** STEP：这一步是条件积木且后面有「如果」引用它的 ok——不成立也不停，交给「如果」分路。 */
        public final boolean feedsIf;

        Ins(Op op, SpecStep step, int target, boolean feedsIf) {
            this.op = op;
            this.step = step;
            this.target = target;
            this.feedsIf = feedsIf;
        }
    }

    private final List<Ins> code;

    private Program(List<Ins> code) {
        this.code = Collections.unmodifiableList(code);
    }

    public static Program compile(XinfaSpec spec) {
        Set<String> referenced = new HashSet<>();
        for (SpecStep s : spec.allSteps()) {
            // 「如果」和「并且 / 或者」引用的条件：不成立也不停，交给引用它的那一块判
            for (JSONObject w : s.conditions()) {
                String ref = w.optString("ref", "");
                int dot = ref.indexOf('.');
                if (dot > 0) referenced.add(ref.substring(0, dot));
            }
        }
        List<Ins> out = new ArrayList<>();
        emit(spec.steps(), referenced, out);
        return new Program(out);
    }

    private static void emit(List<SpecStep> steps, Set<String> referenced, List<Ins> out) {
        for (SpecStep s : steps) {
            if (FlowBlocks.IF.equals(s.block())) {
                int ifAt = out.size();
                out.add(null); // 占位，else 段起点知道了再填
                emit(s.thenSteps(), referenced, out);
                int jumpAt = -1;
                if (!s.elseSteps().isEmpty()) {
                    jumpAt = out.size();
                    out.add(null);
                }
                int elseAt = out.size();
                emit(s.elseSteps(), referenced, out);
                int end = out.size();
                out.set(ifAt, new Ins(Op.IF, s, elseAt, false));
                if (jumpAt >= 0) out.set(jumpAt, new Ins(Op.JUMP, s, end, false));
            } else {
                out.add(new Ins(Op.STEP, s, -1, referenced.contains(s.id())));
            }
        }
    }

    public int size() {
        return code.size();
    }

    public Ins at(int pc) {
        return code.get(pc);
    }

    /** 某个步骤 id 编在哪（STEP 指令）；没有回 -1。 */
    public int indexOf(String stepId) {
        for (int i = 0; i < code.size(); i++) {
            Ins x = code.get(i);
            if (x.op == Op.STEP && x.step.id().equals(stepId)) return i;
        }
        return -1;
    }

    /**
     * 「如果」的条件成不成立。值从已跑过步骤的产出里取（键是「步骤id.产出名」）；
     * 取不到当不成立。
     */
    public static boolean test(JSONObject when, JSONObject outputs) {
        if (when == null || outputs == null) return false;
        String ref = when.optString("ref", "");
        if (!outputs.has(ref) || outputs.isNull(ref)) return false;
        Object have = outputs.opt(ref);
        Object want = when.opt("value");
        String op = when.optString("op", "==");
        if (have instanceof Boolean || want instanceof Boolean) {
            boolean eq = have.equals(want);
            return "!=".equals(op) ? !eq : "==".equals(op) && eq;
        }
        if (have instanceof Number && want instanceof Number) {
            double a = ((Number) have).doubleValue();
            double b = ((Number) want).doubleValue();
            switch (op) {
                case "==": return a == b;
                case "!=": return a != b;
                case "<": return a < b;
                case "<=": return a <= b;
                case ">": return a > b;
                case ">=": return a >= b;
                default: return false;
            }
        }
        String a = String.valueOf(have);
        String b = String.valueOf(want);
        int c = a.compareTo(b); // HH:mm 按字典序比就是按时刻比
        switch (op) {
            case "==": return c == 0;
            case "!=": return c != 0;
            case "<": return c < 0;
            case "<=": return c <= 0;
            case ">": return c > 0;
            case ">=": return c >= 0;
            default: return false;
        }
    }

    /**
     * 「并且 / 或者」（4d）：all＝几个条件都成立，否则任一成立就算。一个条件都没有当不成立。
     * 每个条件按 {@link #test} 判，取不到的当不成立。
     */
    public static boolean testAll(java.util.List<JSONObject> conds, boolean all, JSONObject outputs) {
        if (conds == null || conds.isEmpty()) return false;
        for (JSONObject c : conds) {
            boolean t = test(c, outputs);
            if (all && !t) return false;
            if (!all && t) return true;
        }
        return all;
    }

    /** 文字里 {步骤id.产出} 的引用换成值（{now} 这类全局变量另由 TextVars 换）。 */
    public static String fillRefs(String text, JSONObject outputs) {
        if (text == null) return null;
        Matcher m = SpecValidator.REF.matcher(text);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String key = m.group(1) + "." + m.group(2);
            Object v = outputs == null ? null : outputs.opt(key);
            m.appendReplacement(b, Matcher.quoteReplacement(v == null ? m.group(0) : String.valueOf(v)));
        }
        m.appendTail(b);
        return b.toString();
    }
}
