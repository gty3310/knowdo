package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * 聊天里「说人话就办」的开始/切换执行体（v2.21.0）：与行页 ▶ 同一条
 * 开始路径（暂停槽续跑→resumeTimer；其余→startTimerSmart 抵扣口径，
 * 兜底 startTimer 全时长），外加一份撤销快照——切换前把正在跑的任务
 * （id/总时长/剩余秒）存下来，撤销＝停掉新任务、按快照把旧任务接回去。
 * 快照只存一份（最新一次切换），只存本机 prefs；新任务已不再运行
 * （自己结束/又被切走）时快照视为过期，canUndo 返回 false。
 *
 * 口径注记：撤销恢复的剩余秒是切换那一刻的快照值，与行页「切换≠暂停」
 * 的原生语义（旧任务停表、已用按 SessionLog 分段落账）相比多给了
 * 切换到撤销之间流逝的那几秒——这是撤销体验的有意取舍，报告里有记。
 */
public final class TaskSwitchActions {
    private static final String PREFS = "task_switch_undo";

    private TaskSwitchActions() { }

    /** 开始/切换到目标任务（先存撤销快照）。成功返回 true。 */
    public static boolean startTask(Context c, TaskItem target) {
        if (target == null || target.isAi()) return false;
        saveSnapshot(c, target.id);
        if (target.id.equals(TimerState.pausedTaskId(c))) {
            int total = TimerState.pausedTotalSec(c);
            if (total <= 0) total = Math.max(1, target.durationMinutes) * 60;
            int remain = (int) Math.max(1, TimerState.pausedRemainMs(c) / 1000);
            TimerService.resumeTimer(c, total, remain, target.id, target.title);
            return true;
        }
        if (!TimerService.startTimerSmart(c, target)) {
            TimerService.startTimer(c, Math.max(1, target.durationMinutes) * 60,
                    target.id, target.title);
        }
        return true;
    }

    private static void saveSnapshot(Context c, String newTaskId) {
        try {
            JSONObject o = new JSONObject();
            o.put("newId", newTaskId);
            o.put("at", System.currentTimeMillis());
            if (TimerState.isRunning(c)) {
                long remainMs = TimerState.endAt(c) - System.currentTimeMillis();
                o.put("kind", "running");
                o.put("id", TimerState.taskId(c));
                o.put("title", TimerState.taskTitle(c));
                o.put("total", TimerState.totalSec(c));
                o.put("remain", Math.max(1, remainMs / 1000));
            } else if (TimerState.isPaused(c)
                    && !String.valueOf(TimerState.pausedTaskId(c)).equals(newTaskId)) {
                o.put("kind", "none"); // 暂停槽与本次切换无关，撤销只需停掉新任务
            } else if (TimerState.isPaused(c)) {
                // 新任务就是暂停槽里那个：撤销＝停掉后把它放回暂停槽
                o.put("kind", "pausedself");
                o.put("id", TimerState.pausedTaskId(c));
                o.put("title", TimerState.pausedTitle(c));
                o.put("total", TimerState.pausedTotalSec(c));
                o.put("remain", Math.max(1, TimerState.pausedRemainMs(c) / 1000));
            } else {
                o.put("kind", "none");
            }
            prefs(c).edit().putString("snap", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static boolean canUndo(Context c) {
        JSONObject o = snapshot(c);
        if (o == null) return false;
        return TimerState.isRunning(c)
                && o.optString("newId", "").equals(String.valueOf(TimerState.taskId(c)));
    }

    /** 撤销切换：停掉新任务，按快照恢复。返回恢复到的任务名（无则空串）。 */
    public static String undo(Context c) {
        JSONObject o = snapshot(c);
        clear(c);
        if (o == null) return "";
        TimerService.stopTimer(c);
        String kind = o.optString("kind", "none");
        if ("running".equals(kind)) {
            String id = o.optString("id", "");
            String title = o.optString("title", "");
            int total = o.optInt("total", 0);
            long remain = o.optLong("remain", 0);
            if (!id.isEmpty() && total > 0 && remain > 0) {
                TimerService.resumeTimer(c, total, (int) remain, id, title);
                return title;
            }
        } else if ("pausedself".equals(kind)) {
            String id = o.optString("id", "");
            String title = o.optString("title", "");
            int total = o.optInt("total", 0);
            long remain = o.optLong("remain", 0);
            if (!id.isEmpty() && total > 0 && remain > 0) {
                TimerService.resumeTimer(c, total, (int) remain, id, title);
                TimerService.pauseTimer(c);
                return title;
            }
        }
        return "";
    }

    private static JSONObject snapshot(Context c) {
        try {
            String s = prefs(c).getString("snap", null);
            return s == null ? null : new JSONObject(s);
        } catch (Exception e) {
            return null;
        }
    }

    public static void clear(Context c) {
        prefs(c).edit().remove("snap").apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
