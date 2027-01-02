package com.ti.tasktimer;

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
}
