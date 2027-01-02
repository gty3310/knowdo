package com.ti.tasktimer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;

/**
 * 「今天安排」页排版用的纯判定（2027-01-03 界面改版）。纯 Java，可在 JVM 上单测。
 */
public final class PlanLayout {
    private PlanLayout() {}

    /** 任务卡连同间距的高度（dp）：按时长走，一小时 48；最矮放得下一行字和一次点按。 */
    public static int rowHeightDp(int minutes) {
        int h = Math.round(Math.max(0, minutes) * 0.8f);
        return Math.max(56, Math.min(200, h));
    }

    /**
     * 按清单顺序累加还剩时长，返回第一件放不下的下标；都放得下返回 -1。
     * 已经排超以后的每一件都算放不下。
     */
    public static int firstOverflow(int[] remainMinutes, int availableMinutes) {
        int sum = 0;
        for (int i = 0; i < remainMinutes.length; i++) {
            sum += Math.max(0, remainMinutes[i]);
            if (sum > availableMinutes) return i;
        }
        return -1;
    }

    /** 这件是不是还放在「昨天剩下的」里：今天滚进来、还没表态、不是重复任务、没推到以后。 */
    public static boolean isCarried(boolean rolled, boolean decided, boolean recurring, boolean postponed) {
        return rolled && !decided && !recurring && !postponed;
    }

    /** 清单里的先后：挑中的按挑的次序在最前，其余按拖出来的顺序，没拖过的保持原序排在后面。 */
    static List<String> arrange(List<String> ids, List<String> picks, List<String> manual) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String id : picks) if (ids.contains(id)) out.add(id);
        for (String id : manual) if (ids.contains(id)) out.add(id);
        out.addAll(ids);
        return new ArrayList<>(out);
    }

    /** 把第 from 件挪到第 to 个位置（to 按拿走之后的下标算）。 */
    static List<String> move(List<String> ids, int from, int to) {
        List<String> out = new ArrayList<>(ids);
        if (from < 0 || from >= out.size()) return out;
        String id = out.remove(from);
        out.add(Math.max(0, Math.min(to, out.size())), id);
        return out;
    }

    /**
     * 每个占用时段画在第几件任务前面：照清单顺序往下排，一件在时段开始前做不完，
     * 就让它排到时段之后。已经过去的时段返回 -1（不画），排到最后的返回任务件数。
     * locks 是按开始排好的 {开始, 结束} 墙钟分钟。
     */
    static int[] lockSlots(int[] remain, int now, int[][] locks) {
        int[] slot = new int[locks.length];
        int next = 0, t = now;
        while (next < locks.length && locks[next][1] <= now) slot[next++] = -1;
        for (int i = 0; i < remain.length; i++) {
            while (next < locks.length && locks[next][0] - t < remain[i]) {
                slot[next] = i;
                t = Math.max(t, locks[next][1]);
                next++;
            }
            t += remain[i];
        }
        while (next < locks.length) slot[next++] = remain.length;
        return slot;
    }

    /** front 里列了的按列出的次序排在最前，其余照 base 排。 */
    static <T> Comparator<T> frontFirst(final List<String> front, final Function<T, String> id,
                                        final Comparator<T> base) {
        if (front == null || front.isEmpty()) return base;
        return (a, b) -> {
            int ia = front.indexOf(id.apply(a)), ib = front.indexOf(id.apply(b));
            if (ia >= 0 && ib >= 0) return Integer.compare(ia, ib);
            if (ia >= 0) return -1;
            if (ib >= 0) return 1;
            return base.compare(a, b);
        };
    }
}
