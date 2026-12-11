package com.ti.tasktimer.engine;

import android.os.Handler;
import android.os.HandlerThread;

/**
 * 引擎的唯一心跳（设计第 5 节）：一个工作线程＋一张时间表。
 * 事件用 post 投进来，定时用 schedule 排进时间表；每次时间表变化都把「最早的那个点」
 * 告诉 NextDueListener（由 EngineAlarm 订成唯一的系统闹钟，保证后台也能醒）。
 * 每个任务单独 try/catch，一个心法出错不拖垮整条心跳。
 */
public final class Heartbeat {

    public interface NextDueListener {
        /** 最早的待办时间（epoch ms）；-1 表示没有待办。 */
        void onNextDue(long atMs);
    }

    public interface ErrorSink {
        void onError(String where, Throwable t);
    }

    private final HandlerThread thread;
    private final Handler handler;
    private final Timetable table = new Timetable();
    private final NextDueListener nextDue;
    private final ErrorSink errors;
    private final Runnable pump = this::pump;
    private final java.util.Map<String, Runnable> repeats = new java.util.HashMap<>();

    public Heartbeat(NextDueListener nextDue, ErrorSink errors) {
        this.nextDue = nextDue;
        this.errors = errors;
        thread = new HandlerThread("knowdo-xinfa-engine");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    /** 事件入口：在心跳线程上尽快执行。 */
    public void post(String where, Runnable r) {
        handler.post(() -> runSafely(where, r));
    }

    /** 定时入口：同 key 覆盖；时间没变就不重订系统闹钟。 */
    public void schedule(String key, long atMs, Runnable r) {
        handler.post(() -> {
            boolean same = table.atOf(key) == atMs;
            table.schedule(key, atMs, r);
            if (!same) rearm();
        });
    }

    public void cancel(String key) {
        handler.post(() -> {
            table.cancel(key);
            rearm();
        });
    }

    /**
     * 进程内的短周期重复任务（如锁定时段每 2 秒巡查）：只用心跳线程的 Handler，不进时间表、
     * 不订系统闹钟（每 2 秒订一次精确闹钟太耗电）。进程被杀就停，靠时间表上的下一个点重新拉起。
     * 同 key 已在跑就不重复起。
     */
    public void repeat(final String key, final long periodMs, final Runnable r) {
        handler.post(() -> {
            if (repeats.containsKey(key)) return;
            Runnable loop = new Runnable() {
                @Override public void run() {
                    if (repeats.get(key) != this) return;
                    runSafely("repeat:" + key, r);
                    if (repeats.get(key) == this) handler.postDelayed(this, periodMs);
                }
            };
            repeats.put(key, loop);
            handler.postDelayed(loop, periodMs);
        });
    }

    public void stopRepeat(final String key) {
        handler.post(() -> {
            Runnable loop = repeats.remove(key);
            if (loop != null) handler.removeCallbacks(loop);
        });
    }

    /** 系统闹钟到点、开机、服务重连时调：把到点的任务跑掉并重新对时。 */
    public void wake() {
        handler.post(pump);
    }

    private void pump() {
        long now = System.currentTimeMillis();
        Timetable.Entry e;
        while ((e = table.pollDue(now)) != null) {
            runSafely("timer:" + e.key, e.task);
        }
        rearm();
    }

    private void rearm() {
        handler.removeCallbacks(pump);
        long next = table.nextDue();
        if (next >= 0) handler.postDelayed(pump, Math.max(0, next - System.currentTimeMillis()));
        try { nextDue.onNextDue(next); } catch (Throwable t) { errors.onError("next_due", t); }
    }

    private void runSafely(String where, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            errors.onError(where, t);
        }
    }
}
