package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 不定型（open）监测（issue #24，2026-12-13 二次修订口径，覆盖设计稿 3.5/3.6）：
 *  - 大致时间之内：不提示、不监测（tick 里 FocusGuard 不跑、无障碍守卫不武装）；
 *  - 到大致时间：给一次**安静**全屏提示（AlertHelper.fireOpenQuiet，不响闹钟不长震）；
 *  - 过了大致时间：武装现有守卫管线（KnowDoAccessibilityService.onTimerStarted）——
 *    分神判定、申辩、AI 终判全走现有逻辑，这里不新造判定与卡片；
 *  - 监测失效（拿不到前台应用／无障碍不可用）：不静默——每 10 分钟
 *    重复一次安静全屏提示降级（TASKLIST 第 10 条定稿口径）；
 *  - 任务结束（完成/停止/切换）：记 open_actual（本次实际分钟数），供
 *    OpenEstimate 回算下次的大致时间建议。
 * 状态存独立 prefs「open_watch」，不进云端（纯本机运行期状态）。
 */
public final class OpenWatch {
    private static final String PREF = "open_watch";

    private OpenWatch() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** open 任务开始/恢复时调：复位武装与提示状态，记本次真实开始时刻。 */
    public static void onTaskStarted(Context c, TaskItem t) {
        sp(c).edit()
                .putBoolean("armed", false)
                .putLong("real_start_ms", System.currentTimeMillis())
                .putLong("last_prompt_ms", 0)
                .putBoolean("actual_done", false)
                .apply();
    }

    /** open 任务结束（stop/switch）时调：记 open_actual，一次运行只记一次。 */
    public static void onTaskEnded(Context c, String how) {
        SharedPreferences p = sp(c);
        if (p.getBoolean("actual_done", false)) return;
        long start = p.getLong("real_start_ms", 0);
        if (start <= 0) return;
        p.edit().putBoolean("actual_done", true).putBoolean("armed", false).apply();
        int actualMin = (int) Math.max(1, (System.currentTimeMillis() - start) / 60000);
        int approxMin = Math.max(1, TimerState.openApproxSec(c) / 60);
        ExtendLedger.event(c, TimerState.taskId(c), ExtendLedger.KIND_OPEN_ACTUAL,
                "actual_min=" + actualMin + ";approx_min=" + approxMin + ";how=" + how
                        + ";day=" + Rollover.logicalToday(c), "不定型");
    }

    /** TimerService.tick 在 open 模式下每拍调（约 250ms，内部按状态节流）。 */
    public static void tick(Context c) {
        if (!TimerState.isRunning(c) || !TimerState.isOpen(c)) return;
        long now = System.currentTimeMillis();
        long elapsedMs = now - TimerState.startedAt(c);
        long approxMs = TimerState.openApproxSec(c) * 1000L;
        if (elapsedMs < approxMs) return; // 大致时间之内：不提示、不监测
        SharedPreferences p = sp(c);
        // 到大致时间：安静全屏提示一次（加时后 open_prompt_fired 复位，会再提示一次）
        if (!TimerState.openPromptFired(c)) {
            TimerState.markOpenPromptFired(c);
            TimerState.setOpenPromptPending(c, true);
            p.edit().putLong("last_prompt_ms", now).apply();
            AlertHelper.fireOpenQuiet(c);
            return;
        }
        // 免监测任务（issue #27）：到点安静提示照旧（上面已发），但不武装
        // 守卫、也不出监测失效降级提示
        if (GuardGate.suppressed(c)) return;
        // 过了大致时间：武装现有守卫（分神判定＋申辩＋AI 终判全走现有管线）
        if (!p.getBoolean("armed", false)) {
            if (FocusGuard.detectorReady(c)) {
                KnowDoAccessibilityService.onTimerStarted(c);
                p.edit().putBoolean("armed", true).apply();
                TimerState.logEvent(c, "不定型：已过大致时间，守卫开始监测");
                return;
            }
            // 监测失效降级：每 10 分钟重复安静提示，绝不静默
            long interval = 10 * 60000L;
            if (now - p.getLong("last_prompt_ms", 0) >= interval) {
                p.edit().putLong("last_prompt_ms", now).apply();
                TimerState.setOpenPromptPending(c, true);
                AlertHelper.fireOpenQuiet(c);
                TimerState.logEvent(c, "不定型：监测不可用，降级为定期安静提示");
            }
        }
    }
}
