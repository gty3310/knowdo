package com.ti.tasktimer.engine.block;

/**
 * 积木常用的额外规矩（BlockDef.Rule），给 blocks/*Blocks 登记时用。纯 Java。
 */
public final class Rules {

    private Rules() {}

    /** 时段起止不能相同（相同时分不清是一整天还是零分钟）。 */
    public static BlockDef.Rule differentTimes(final String from, final String to) {
        return (s, d) -> {
            Object a = d.value(s, from);
            Object b = d.value(s, to);
            return a != null && a.equals(b) ? from + " equals " + to : null;
        };
    }

    /** 选了几个选项，前几个选项的文字就都不能空，免得出空白按钮。 */
    public static BlockDef.Rule optionsFilled(final String countParam, final String prefix) {
        return (s, d) -> {
            Integer n = Param.asInt(d.value(s, countParam));
            if (n == null) return null; // 旋钮本身不对，由旋钮检查报
            for (int i = 1; i <= n; i++) {
                String t = d.textValue(s, prefix + i, false);
                if (t == null || t.trim().isEmpty()) return prefix + i + " empty";
            }
            return null;
        };
    }

    /** 这几段文字都不能空（如 AI 说一句的兜底句：AI 不通时就靠它）。 */
    public static BlockDef.Rule textsFilled(final String... keys) {
        return (s, d) -> {
            for (String k : keys) {
                for (boolean en : new boolean[] {false, true}) {
                    String t = d.textValue(s, k, en);
                    if (t == null || t.trim().isEmpty()) return k + " empty";
                }
            }
            return null;
        };
    }
}
