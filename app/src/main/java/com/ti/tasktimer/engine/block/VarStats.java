package com.ti.tasktimer.engine.block;

import java.util.List;
import java.util.function.IntPredicate;

/**
 * B5 四块积木的算术（平均和趋势、和上周比、某个数字变了、连续几天）。纯 Java。
 * 心法的数字是一直累加的，这里一律按「每个逻辑日最后记下的值」算；没记录的日子跳过，不当 0（11.16）。
 */
public final class VarStats {

    private VarStats() {}

    /** @param newestFirst 从昨天往前每天最后的值，没记的是 null。回 {平均, 最新减最早}；不足两天有记录回 null。 */
    public static double[] trend(List<Double> newestFirst) {
        Double newest = null;
        Double oldest = null;
        double sum = 0;
        int n = 0;
        for (Double v : newestFirst) {
            if (v == null) continue;
            if (newest == null) newest = v;
            oldest = v;
            sum += v;
            n++;
        }
        return n < 2 ? null : new double[] {round(sum / n), round(newest - oldest)};
    }

    /** @param newestFirst 从昨天往前 14 天。回 {近 7 天平均, 再前 7 天平均}；哪一段没记录回 null。 */
    public static double[] weekCompare(List<Double> newestFirst) {
        Double a = average(newestFirst, 0, 7);
        Double b = average(newestFirst, 7, 14);
        return a == null || b == null ? null : new double[] {round(a), round(b)};
    }

    private static Double average(List<Double> l, int from, int to) {
        double sum = 0;
        int n = 0;
        for (int i = from; i < to && i < l.size(); i++) {
            if (l.get(i) == null) continue;
            sum += l.get(i);
            n++;
        }
        return n == 0 ? null : sum / n;
    }

    /** 这次改动是不是「刚跨过」这条线。prev 为 null＝以前没记过。 */
    public static boolean crossed(Double prev, double now, double line, boolean up) {
        if (up) return now >= line && (prev == null || prev < line);
        return now <= line && (prev == null || prev > line);
    }

    /** 正好连续 n 天：1..n 天前都达标、n+1 天前没达标（这样一段连续只出手一次）。 */
    public static boolean exactStreak(IntPredicate doneDaysAgo, int n) {
        for (int i = 1; i <= n; i++) {
            if (!doneDaysAgo.test(i)) return false;
        }
        return !doneDaysAgo.test(n + 1);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
