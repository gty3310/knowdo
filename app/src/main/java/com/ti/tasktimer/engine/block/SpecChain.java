package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 「接着跑另一条心法」（flow.chain，4e）的绕圈和层数检查：存的时候查一次，跑的时候按运行带着的路径再查一次（11.16）。
 * 最多接 FlowBlocks.MAX_CHAIN 层：A 接 B 接 C 接 D 可以，再接 E 就太深。纯 Java。
 */
public final class SpecChain {

    public enum Problem { LOOP, TOO_DEEP }

    private SpecChain() {}

    /** 这一条心法里写了要接着跑的那些心法 id（含分叉里的），按出现先后，不重复。 */
    public static List<String> targets(XinfaSpec s) {
        Set<String> out = new LinkedHashSet<>();
        for (SpecStep st : s.allSteps()) {
            if (!FlowBlocks.CHAIN.equals(st.block())) continue;
            Object t = st.param("target");
            if (t instanceof String && !((String) t).trim().isEmpty()) out.add(((String) t).trim());
        }
        return new ArrayList<>(out);
    }

    /**
     * 从 start 出发沿「接着跑」往下走：绕回走过的心法回 LOOP，接到第 MAX_CHAIN 层还要接回 TOO_DEEP，没问题回 null。
     * 找不到的目标不算问题（跑的时候那一步回 NO）。lookup 给其它心法的 JSON（start 自己用传进来的这一份）。
     */
    public static Problem check(XinfaSpec start, SpecDiff.Lookup lookup) {
        List<String> path = new ArrayList<>();
        path.add(start.id());
        return walk(start, path, lookup);
    }

    private static Problem walk(XinfaSpec s, List<String> path, SpecDiff.Lookup lookup) {
        for (String t : targets(s)) {
            if (path.contains(t)) return Problem.LOOP;
            if (path.size() > FlowBlocks.MAX_CHAIN) return Problem.TOO_DEEP;
            String json = lookup == null ? null : lookup.spec(t);
            XinfaSpec next = null;
            try {
                if (json != null) next = XinfaSpec.parse(json);
            } catch (SpecException ignored) {
                // 读不出来的目标当没有
            }
            if (next == null) continue;
            path.add(t);
            Problem p = walk(next, path, lookup);
            path.remove(path.size() - 1);
            if (p != null) return p;
        }
        return null;
    }

    /** 跑的时候：path 是这次运行已经接过的心法（不含当前这条），当前这条是 self。 */
    public static Problem atRun(List<String> path, String self, String target) {
        if (target == null || target.equals(self) || path.contains(target)) return Problem.LOOP;
        if (path.size() >= FlowBlocks.MAX_CHAIN) return Problem.TOO_DEEP;
        return null;
    }
}
