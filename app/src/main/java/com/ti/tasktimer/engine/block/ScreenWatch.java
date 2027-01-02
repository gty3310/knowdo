package com.ti.tasktimer.engine.block;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 一条积木心法用没用到屏幕监测：看它的触发和每一步（含「如果」的两条分叉），只要有一块积木
 * 标了 {@link BlockDef#watchesScreen} 就算用到。不靠手写名单：以后新加、改写的心法自动认得出。
 * 纯 Java。
 */
public final class ScreenWatch {

    private ScreenWatch() {}

    /** 用到了没有；spec 为 null 回 false。认不出的积木 id（新版写的、本机没有）不算。 */
    public static boolean uses(XinfaSpec spec, BlockRegistry reg) {
        return !blocks(spec, reg).isEmpty();
    }

    /** 用到的那几块看屏幕的积木 id，按出现先后、不重复。 */
    public static List<String> blocks(XinfaSpec spec, BlockRegistry reg) {
        Set<String> out = new LinkedHashSet<>();
        if (spec == null || reg == null) return new ArrayList<>(out);
        List<SpecStep> all = new ArrayList<>(spec.triggers());
        all.addAll(spec.allSteps());
        for (SpecStep s : all) {
            BlockDef d = reg.get(s.block());
            if (d != null && d.watchesScreen) out.add(d.id);
        }
        return new ArrayList<>(out);
    }
}
