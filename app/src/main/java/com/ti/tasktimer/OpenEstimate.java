package com.ti.tasktimer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 不定型「大致时间」修正建议（issue #24）：同一任务最近若干天的实际分钟，
 * 取中位数、四舍五入到 5 分；样本不足 3 天不给建议；与现大致时间相差
 * 不到 max(5 分, 20%) 也不给（免得天天催改）。纯函数，可单测。
 */
public final class OpenEstimate {

    private OpenEstimate() {}

    /** @return 建议的大致时间（分钟），不建议改时返回 null。 */
    public static Integer suggest(List<Integer> dailyMinutes, int approxMin) {
        if (dailyMinutes == null) return null;
        List<Integer> vals = new ArrayList<>();
        for (Integer v : dailyMinutes) if (v != null && v > 0) vals.add(v);
        if (vals.size() < 3) return null;
        Collections.sort(vals);
        int n = vals.size();
        int median = n % 2 == 1 ? vals.get(n / 2)
                : (int) Math.round((vals.get(n / 2 - 1) + vals.get(n / 2)) / 2.0);
        int rounded = Math.max(5, (int) Math.round(median / 5.0) * 5);
        int threshold = Math.max(5, (int) Math.round(Math.max(1, approxMin) * 0.2));
        if (Math.abs(rounded - approxMin) < threshold) return null;
        return rounded;
    }
}
