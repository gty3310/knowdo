package com.ti.tasktimer;

import android.content.Context;

import java.util.List;

/**
 * 计时对账入口（v1.13.0 子任务接管对账；2026-11-29 升级为统一计时对账并改名
 * TimerResync——原 SubtaskResync 只对账子任务列表，纯时长变化在它眼里「无事可做」，
 * 正是「计时中改任务时长不生效、悬浮窗时长与任务时长不统一」的根源，诊断见
 * DIAG-duration-desync-2026-11-29）。
 *
 * 两项对账，共用同一触发与落点纪律：
 * 1. 子任务队列（v1.13.0，用户定案：「一个任务只要设置了子任务，就默认直接开始
 *    这个子任务计时」——包括计时已经在跑、中途才加/改子任务的情形）：拿当前任务的
 *    最新子任务列表与 TimerState 里「当前队列所依据的快照」比对，不一致才发
 *    TimerService.ACTION_SUB_RESYNC 重建队列。
 * 2. 计划时长（2026-11-29）：任务行是计划时长的唯一事实源，TimerState 是运行投影。
 *    拿任务行现行计划总秒数（有子任务＝子任务之和，否则 durationMinutes）与基线
 *    planSnapSec 比对，不一致才发 TimerService.ACTION_DURATION_RESYNC，由服务按
 *    差值平移 endAt/totalSec（暂停中平移暂停槽），落点后更新基线。基线缺失或属于
 *    别的任务（旧版本遗留/镜像接管）时按现值采纳、不平移。子任务任务的计划变化
 *    本身就是子任务列表变化，归队列重建维护基线，时长对账在落点处对这类任务只
 *    校验不平移（见 TimerService.handleDurationResync）。
 *
 * 触发：TaskStore 任何一次 save（主页展开区/大悬浮窗编辑、聊天提案、同步合并都算）
 * 都会经既有 ChangeListener 通知到 MainActivity / FloatingWindow / TimerService 三处，
 * 它们各自的回调里调一次 check()。check 只做便宜的对账（秒数相等/列表一致立刻返回），
 * 真正改 TimerState 的动作全部汇到 TimerService 在主线程串行处理（单一落点，避免
 * 多个回调并发改状态）。重建/平移只动 TimerState，不写 TaskStore，不会自触发循环。
 *
 * 跨设备：本机是镜像端（timer_state 归另一台设备）时直接跳过——拥有端会处理并把
 * 新状态经 timer_state 推过来，本机镜像跟随，不抢逻辑计时器的所有权。
 */
public final class TimerResync {

    private TimerResync() {}

    public static void check(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        boolean running = TimerState.isRunning(app);
        boolean paused = !running && TimerState.isPaused(app);
        if (!running && !paused) return;
        String tid = running ? TimerState.taskId(app) : TimerState.pausedTaskId(app);
        if (tid == null || tid.isEmpty()) return;
        if (SbTimerSync.isRemoteOwned(app)) {
            if (running) ForceMode.onMirrorTasksChanged(app, tid);
            return;
        }
        TaskItem t = new TaskStore(app).byId(tid);
        if (t == null) return;

        // 1. 子任务队列对账（原 v1.13.0 逻辑不变）
        List<Subtask> cur = t.subtasks;
        List<Subtask> snap = TimerState.subSnapshot(app);
        boolean active = running ? TimerState.subActive(app) : TimerState.pausedSubActive(app);
        boolean has = cur != null && !cur.isEmpty();
        if (!(active == has && sameList(cur, snap))) {
            TimerService.resyncSubtasks(app, tid);
        }

        // 2. 计划时长对账：基线缺失/易主先采纳，差值非 0 才发落点
        int planSec = DurationResync.planSecOf(
                t.durationMinutes, t.hasSubtasks(), t.subtasksTotalMinutes());
        int snapSec = TimerState.planSnapSec(app);
        if (snapSec <= 0 || !tid.equals(TimerState.planSnapTaskId(app))) {
            TimerState.setPlanBaseline(app, tid, planSec);
            return;
        }
        if (planSec != snapSec) TimerService.resyncDuration(app, tid);
    }

    /** 顺序、id、名称、分钟都一致才算同一版队列（改名也要让运行态跟上新名字）。 */
    static boolean sameList(List<Subtask> a, List<Subtask> b) {
        int na = a == null ? 0 : a.size();
        int nb = b == null ? 0 : b.size();
        if (na != nb) return false;
        for (int i = 0; i < na; i++) {
            Subtask x = a.get(i), y = b.get(i);
            if (!eq(x.id, y.id) || !eq(x.title, y.title) || x.minutes != y.minutes) return false;
        }
        return true;
    }

    private static boolean eq(String x, String y) {
        return (x == null ? "" : x).equals(y == null ? "" : y);
    }
}
