package com.ti.tasktimer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * 免监测总闸（issue #27）：当前在计时的任务带「不需要监测分神」标记时，
 * 一切分神监测（名单问询、内容判定、宽限处置、盖屏、后台巡查、问询
 * 重出）都不触发。各入口在源头判它，出口（AlertHelper 问询两路、
 * AppBlock.start）再兜底拦一道并留日志——兜底日志出现即说明有入口漏判。
 *
 * 例外（用户 2026-12-21 定 A1）：内容采样照常进行，只在 PipelineAnalyzer
 * 里降级为仅本地 NudeNet 黄图一条链（跳过关键词与云端语义层），黄图
 * 事件照常记录与处置——所以本闸不拦采样本身。
 *
 * 暂停中恒为假：暂停哨兵守卫（pauseGuard）不是真实任务、不受本开关
 * 影响，照旧按暂停目的判（issue 第 6 条）。
 */
public final class GuardGate {
    private static final long CACHE_MS = 3_000L;
    private static String cacheTaskId;
    private static boolean cacheValue;
    private static long cacheAtMs;
    private static String notFoundLoggedFor;

    private GuardGate() {}

    /** 纯判定（无 Android 依赖，供单测）：在计时且当前任务带标记才免监测。 */
    static boolean decide(boolean running, TaskItem current) {
        return running && current != null && current.noGuard;
    }

    /**
     * 当前是否处于免监测：是 TimerState.isRunning 且当前任务 noGuard。
     * 按 taskId 缓存 3 秒（窗口事件很频繁，不能每次读 TaskStore）；taskId
     * 变化立即失效，编辑/保存后由调用方 invalidate。查不到任务时回落为
     * 「照常监测」并节流记一条日志，不静默。
     */
    public static synchronized boolean suppressed(Context c) {
        if (!TimerState.isRunning(c)) return false;
        String id = TimerState.taskId(c);
        if (id == null || id.isEmpty()) return false;
        long now = System.currentTimeMillis();
        if (id.equals(cacheTaskId) && now - cacheAtMs < CACHE_MS) return cacheValue;
        TaskItem t = new TaskStore(c).byId(id);
        boolean v = decide(true, t);
        if (t == null && !id.equals(notFoundLoggedFor)) {
            notFoundLoggedFor = id;
            Log.w("GuardGate", "当前任务查不到，按监测处理 taskId=" + id);
            TimerState.logEvent(c, "免监测判定：当前任务查不到，按监测处理");
        }
        cacheTaskId = id;
        cacheValue = v;
        cacheAtMs = now;
        return v;
    }

    public static synchronized void invalidate() {
        cacheTaskId = null;
        cacheAtMs = 0;
    }

    /** 任务开始（TimerService 六个开始分支统一调）：带标记才做收尾，否则什么都不做。 */
    public static void onTaskStarted(Context c, TaskItem t, String how) {
        if (t == null || !t.noGuard) return;
        applySuppressCleanup(c, "开始（" + how + "）");
    }

    /**
     * 免监测收尾：把在身的盖屏／问询／宽限／巡查一并解除，幂等。
     * 含 UI 动作（收原页与大窗），整段 post 到主线程执行（守卫链常在
     * 后台线程，v2.24.1 的线程崩溃教训）。每步独立 try/catch，失败留痕、
     * 其余步照做。不清：呼吸页（问询流程的一部分，让它自然走完，后续
     * 宽限已被各入口的闸拦下）、PauseLock、BedtimeLock。
     */
    public static void applySuppressCleanup(Context c, String why) {
        final Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> {
            boolean hadBlock = AppBlock.isActive(app);
            step(app, "清盖屏", () -> AppBlock.clear(app));
            step(app, "收问询大窗", () -> BigOverlay.dismissGuard(app));
            step(app, "收问询原页", GuardActivity::dismissCurrent);
            step(app, "清未决问询", () -> GuardPending.clear(app));
            step(app, "撤宽限", () -> {
                GraceEnforcer.cancel(app);
                VerdictEngine.reset(app);
                FocusGuard.reset(app);
            });
            step(app, "清排超宽限槽", () -> OverPlanGate.clearPendingGrace(app));
            step(app, "收巡查大窗", () -> {
                // 用户保留了「分神提醒」就不收（NoGuardXinfa）
                if (NoGuardXinfa.paused(app, "distract")) BigOverlay.dismissPatrol(app);
            });
            TimerState.logEvent(app, "免监测任务「" + TimerState.taskTitle(app) + "」" + why
                    + (hadBlock ? "：已解除在身盖屏与问询" : "：无在身打扰"));
            // 用到屏幕监测的心法默认一起停（NoGuardXinfa，用户 2027-01-02 定）：留痕停了哪几条
            NoGuardXinfa.logPaused(app, why);
        });
    }

    private interface Step { void run(); }

    private static void step(Context c, String name, Step s) {
        try {
            s.run();
        } catch (Exception e) {
            Log.w("GuardGate", "免监测收尾失败：" + name, e);
            try {
                TimerState.logEvent(c, "免监测收尾：" + name + "失败（"
                        + e.getClass().getSimpleName() + "）");
            } catch (Exception ignored) { }
        }
    }
}
