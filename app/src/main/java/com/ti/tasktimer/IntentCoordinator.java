package com.ti.tasktimer;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * 离线意图的执行策略层（v2.21.0）：引擎只管听懂，这里管能不能直接办
 * （桌面验证第三轮报告第 7 节的 high 直开策略表，硬规矩）——
 *
 * - start_task 直开须同时满足四条：管线输出 high；原句强证据命中
 *   （嵌套去重后）恰好 1 个且与输出 task 相同；原句含祈使/意愿标记；
 *   该任务在本地名单内。其余一律先摆清单（候选优先，无候选列全名单）
 * - add_time：percent 以兜底六解析为准（管线已覆盖），percent 钳
 *   10–100、minutes 钳 1–120，达标即执行（检查页宿主侧还要过动机门，
 *   那是宿主的既有口径，不在本层）
 * - pause_current / done_next / stop_all：直接执行
 * - list_tasks：摆全名单
 * - unknown / 引擎无意见：本层不办，交回宿主（在线走云端，离线排队）
 *
 * 执行前一律对本地任务库校验：task 原名换 id 时按标题精确匹配，
 * 对不准（同名多个/已删）降级摆清单。
 */
public final class IntentCoordinator {
    private IntentCoordinator() { }

    public enum Kind { EXECUTE, SHOW_LIST, NONE }

    public static final class Decision {
        public Kind kind = Kind.NONE;
        public IntentResult intent;              // EXECUTE/SHOW_LIST 时的意图
        public TaskItem task;                    // EXECUTE start_task 的目标（已校验）
        public List<TaskItem> listTasks;         // SHOW_LIST 的候选任务（已校验）
        public int addSec;                       // EXECUTE add_time 的秒数（分钟路径）
        public int addPercent;                   // EXECUTE add_time 的百分比（>0 时宿主按任务总时长换算）
    }

    /** 候选名单口径：未删、未完成今天、非 AI 任务（AI 任务不能计时），按行页可见序。 */
    public static List<TaskItem> candidateTasks(Context c) {
        TaskStore store = new TaskStore(c);
        List<TaskItem> out = new ArrayList<>();
        for (TaskItem t : store.visibleSorted()) {
            if (t == null || t.deleted || t.isAi()) continue;
            if (t.isDoneToday()) continue;
            out.add(t);
        }
        return out;
    }

    public static List<String> titlesOf(List<TaskItem> tasks) {
        List<String> out = new ArrayList<>(tasks.size());
        for (TaskItem t : tasks) out.add(t.title);
        return out;
    }

    /**
     * 一句话的完整裁决。allowLlm=false 时只走规则层（在线快速通道用，
     * 不让云端回复等本地模型）；true 时规则层无意见再问小模型。
     * 可能阻塞（模型推理），须在后台线程调。
     */
    public static Decision decide(Context c, String text, boolean allowLlm) {
        List<TaskItem> tasks = candidateTasks(c);
        List<String> titles = titlesOf(tasks);
        IntentText.ensurePinyin(c);
        IntentResult r = RuleIntentEngine.get().recognize(c, text, titles);
        if (r == null && allowLlm && LlmIntentEngine.get().available(c)) {
            r = LlmIntentEngine.get().recognize(c, text, titles);
        }
        if (r == null) return new Decision();
        return applyStrategy(text, r, tasks, titles);
    }

    /** 策略表本体（纯逻辑＋任务校验，桌面单测覆盖这一层）。 */
    public static Decision applyStrategy(String sentence, IntentResult r,
                                         List<TaskItem> tasks, List<String> titles) {
        Decision d = new Decision();
        d.intent = r;
        if (r == null || r.action == null) return d;
        switch (r.action) {
            case "start_task": {
                List<String> ev = IntentFallbacks.evidenceTasks(sentence, titles);
                boolean direct = r.task != null && r.isHigh()
                        && ev.size() == 1 && ev.get(0).equals(r.task)
                        && IntentFallbacks.hasVolition(sentence)
                        && titles.contains(r.task);
                if (direct) {
                    TaskItem t = uniqueByTitle(tasks, r.task);
                    if (t != null) {
                        d.kind = Kind.EXECUTE;
                        d.task = t;
                        return d;
                    }
                }
                d.kind = Kind.SHOW_LIST;
                List<String> names = !r.candidates.isEmpty() ? r.candidates
                        : (!ev.isEmpty() ? ev : titles);
                d.listTasks = byTitles(tasks, names);
                if (d.listTasks.isEmpty()) d.listTasks = tasks;
                return d;
            }
            case "list_tasks": {
                d.kind = Kind.SHOW_LIST;
                d.listTasks = tasks;
                return d;
            }
            case "add_time": {
                if (r.percent != null) {
                    d.addPercent = Math.max(10, Math.min(100, r.percent));
                    d.kind = Kind.EXECUTE;
                    return d;
                }
                if (r.minutes != null) {
                    int mins = Math.max(1, Math.min(120, r.minutes));
                    d.addSec = mins * 60;
                    d.kind = Kind.EXECUTE;
                    return d;
                }
                return d;
            }
            case "pause_current":
            case "done_next":
            case "stop_all": {
                d.kind = Kind.EXECUTE;
                return d;
            }
            default:
                return d;
        }
    }

    /** 标题精确匹配且唯一才返回（同名多个＝对不准，交回摆清单）。 */
    static TaskItem uniqueByTitle(List<TaskItem> tasks, String title) {
        TaskItem found = null;
        for (TaskItem t : tasks) {
            if (t.title != null && t.title.equals(title)) {
                if (found != null) return null;
                found = t;
            }
        }
        return found;
    }

    static List<TaskItem> byTitles(List<TaskItem> tasks, List<String> names) {
        List<TaskItem> out = new ArrayList<>();
        for (String n : IntentFallbacks.dedup(names)) {
            TaskItem t = uniqueByTitle(tasks, n);
            if (t != null && !out.contains(t)) out.add(t);
        }
        return out;
    }
}
