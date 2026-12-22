package com.ti.tasktimer;

/**
 * 删除撤销窗的纯状态（issue #30）：只留最近一件待撤销的删除，窗口内可
 * 撤销、过期即失效；新删除覆盖旧件，不做多级撤销栈（用户口径）。本类
 * 只管 id 与时限，不碰任务数据——恢复动作由宿主按 id 回查任务行、清掉
 * 墓碑后重画，任务按既有排序与在场口径回到原组原位置。
 */
public final class DeleteUndo {
    public static final long WINDOW_MS = 6000;

    private String taskId;
    private long expiresAtMs;

    /** 记下刚删的一件（覆盖上一件待撤销件）并开启撤销窗。 */
    public void arm(String id, long nowMs) {
        taskId = id;
        expiresAtMs = nowMs + WINDOW_MS;
    }

    /** 窗口内且有待撤销件时为 true；过期自动作废待撤销件。 */
    public boolean canUndo(long nowMs) {
        if (taskId == null) return false;
        if (nowMs > expiresAtMs) { taskId = null; return false; }
        return true;
    }

    /** 取出待撤销件 id 并清空（撤销只生效一次）；无件或已过期返回 null。 */
    public String take(long nowMs) {
        if (!canUndo(nowMs)) return null;
        String id = taskId;
        taskId = null;
        return id;
    }

    /** 条到期/被关掉时作废待撤销件。 */
    public void clear() { taskId = null; }

    /** 当前待撤销件 id（无则 null），供宿主核对。 */
    public String pendingId() { return taskId; }
}
