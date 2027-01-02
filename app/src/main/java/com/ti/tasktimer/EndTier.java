package com.ti.tasktimer;

import java.util.ArrayList;
import java.util.List;

/**
 * 结束难度四档（issue #24）的纯计算：归一、上限、次数、选时长选项。
 * 无 IO、无 Android 依赖，可单测。口径（2026-12-13 定稿）：
 * - strict 重：到点停表，不能加时。
 * - medium 中：每逻辑日 2 次，第 1 次上限＝原计划 1/2、第 2 次＝1/4，
 *   Math.round 四舍五入、最低 1 分钟（30 分钟→15/8；10 分钟→5/3）。
 * - light 轻：次数与每次上限由全局设置 EndPrefs 定（默认 3 次、不限）。
 * - open 不定：只给大致时间，加时自选、不限次数不限量（仍过动机门＋下一步）。
 */
public final class EndTier {
    public static final String LIGHT = "light";
    public static final String MEDIUM = "medium";
    public static final String STRICT = "strict";
    public static final String OPEN = "open";

    /** capMin 返回值：不限。 */
    public static final int UNLIMITED = -1;

    private EndTier() {}

    /** 归一：未知/空一律 medium（存量任务与新建默认）。 */
    public static String norm(String t) {
        if (LIGHT.equals(t) || STRICT.equals(t) || OPEN.equals(t)) return t;
        return MEDIUM;
    }

    /** 放宽序：strict 0 ＜ medium 1 ＜ light 2 ＜ open 3。改档位「放宽」判定用。 */
    public static int loosenRank(String t) {
        switch (norm(t)) {
            case STRICT: return 0;
            case MEDIUM: return 1;
            case LIGHT: return 2;
            default: return 3;
        }
    }

    public static boolean isLoosening(String from, String to) {
        return loosenRank(to) > loosenRank(from);
    }

    /** 每逻辑日可加时次数；open 返回 Integer.MAX_VALUE（不限）。 */
    public static int maxCount(String tier, int lightMax) {
        switch (norm(tier)) {
            case STRICT: return 0;
            case MEDIUM: return 2;
            case LIGHT: return Math.max(1, Math.min(5, lightMax));
            default: return Integer.MAX_VALUE;
        }
    }

    /**
     * 第 n 次（1 起）加时的上限分钟：UNLIMITED(-1)＝不限、0＝没有这次额度。
     * baseMin＝原计划分钟（有子任务时为子任务之和，由调用方给）。
     */
    public static int capMin(int baseMin, int n, String tier, int lightCapPct) {
        if (n < 1) return 0;
        baseMin = Math.max(1, baseMin);
        switch (norm(tier)) {
            case STRICT:
                return 0;
            case MEDIUM: {
                if (n > 2) return 0;
                double frac = n == 1 ? 0.5 : 0.25;
                return Math.max(1, (int) Math.round(baseMin * frac));
            }
            case LIGHT: {
                if (lightCapPct <= 0) return UNLIMITED;
                return Math.max(1, (int) Math.round(baseMin * lightCapPct / 100.0));
            }
            default:
                return UNLIMITED; // open
        }
    }

    /**
     * 进加时流程前时长已经说过且在额度内：返回这个分钟数，流程里只确认、不重选；
     * 返回 0＝要在流程里选（还没说，或超出这次上限）。
     */
    public static int askedMin(int requestedSec, int capMin) {
        if (requestedSec <= 0) return 0;
        int min = Math.max(1, Math.round(requestedSec / 60f));
        return capMin == UNLIMITED || min <= capMin ? min : 0;
    }

    /**
     * 选时长步的标准选项（分钟，升序去重）：基数的 +50%、+5、+10、+15，
     * 过滤掉超过 cap 的；cap 为正数且不在表内时把 cap 本身补进去（封顶 120 分）。
     */
    public static List<Integer> optionsFor(int baseMin, int capMin) {
        List<Integer> out = new ArrayList<>();
        int[] cand = {Math.max(1, (int) Math.round(Math.max(1, baseMin) * 0.5)), 5, 10, 15};
        for (int m : cand) {
            if (capMin == UNLIMITED || m <= capMin) {
                if (!out.contains(m)) out.add(m);
            }
        }
        if (capMin > 0 && !out.contains(capMin)) out.add(Math.min(capMin, 120));
        java.util.Collections.sort(out);
        return out;
    }
}
