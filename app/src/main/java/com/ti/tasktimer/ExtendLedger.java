package com.ti.tasktimer;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * 加时记账与额度（issue #24 定稿口径，覆盖设计稿 3.2 的 max(本地,缓存)）：
 * 次数＝zhi_events 里该任务该逻辑日 kind=extend 的**行数**——一行一次加时，
 * 行 id 由客户端生成（ZhiPage.recordEventExternal 内部 uuid）、上传冲突忽略，
 * 手机与 Mac 读同一份 Supabase 事件，不各记各的。本机事件缓存（ZhiPage.eventsCache）
 * 是云端已拉回行＋本机未上传行的并集，所以本地计数＝云端行数＋本机未上传行数。
 *
 * 剩余时间不另存、全部现算（comment-7）：
 *   剩余 ＝ 原计划 ＋ 加时事件 add_sec 之和 − 已用
 * 切走/暂停/切回/跨设备恢复都读同一份事件与 SessionLog，三数天然一致。
 * 预算的时间窗：每日/每周重复任务按逻辑日；非重复任务按所有天累计
 * （时间预算累计、次数仍按逻辑日清零，comment-8 第 10 条）。
 */
public final class ExtendLedger {
    public static final String KIND_EXTEND = "extend";
    public static final String KIND_NEXT_STEP = "next_step";
    public static final String KIND_REFUSED = "extend_refused";
    public static final String KIND_END_RESULT = "end_result";
    public static final String KIND_OPEN_ACTUAL = "open_actual";

    private static final String TAG = "ExtendLedger";

    private ExtendLedger() {}

    /** 额度快照。 */
    public static final class Quota {
        public int used;          // 该逻辑日已加时次数
        public int max;           // 该档位每日次数（open 为 Integer.MAX_VALUE）
        public int capMin;        // 下一次的上限分钟（EndTier.UNLIMITED=-1 不限，0 无额度）
        public int baseMin;       // 原计划分钟（子任务任务＝子任务之和）
        public int addedSecToday; // 该逻辑日已加秒数之和
        public boolean hasLeft() { return used < max; }
    }

    // ---------------- 纯函数（可单测）：事件行解析与计数 ----------------

    /** value 紧凑键值串解析：k=v;k=v。 */
    public static Map<String, String> parseKv(String value) {
        Map<String, String> m = new HashMap<>();
        if (value == null) return m;
        for (String part : value.split(";")) {
            int i = part.indexOf('=');
            if (i > 0) m.put(part.substring(0, i).trim(), part.substring(i + 1).trim());
        }
        return m;
    }

    private static boolean isEvent(JSONObject e, String taskId, String kind, String day) {
        if (e == null) return false;
        if (!ZhiPage.T_TASK.equals(e.optString("subject_type", ""))) return false;
        if (!taskId.equals(e.optString("subject_id", ""))) return false;
        if (!kind.equals(e.optString("kind", ""))) return false;
        if (day != null) {
            String d = parseKv(e.optString("value", "")).get("day");
            if (!day.equals(d)) return false;
        }
        return true;
    }

    /** 该任务该逻辑日的 extend 行数。day=null 表示所有天。 */
    public static int usedCount(JSONArray events, String taskId, String day) {
        int n = 0;
        if (events == null || taskId == null) return 0;
        for (int i = 0; i < events.length(); i++) {
            if (isEvent(events.optJSONObject(i), taskId, KIND_EXTEND, day)) n++;
        }
        return n;
    }

    /** 该任务 extend 事件的 add_sec 之和（秒）。day=null 表示所有天。 */
    public static int addedSec(JSONArray events, String taskId, String day) {
        int sum = 0;
        if (events == null || taskId == null) return 0;
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (!isEvent(e, taskId, KIND_EXTEND, day)) continue;
            try {
                sum += Integer.parseInt(parseKv(e.optString("value", ""))
                        .getOrDefault("add_sec", "0"));
            } catch (Exception ignored) { }
        }
        return sum;
    }

    // ---------------- Android 侧 ----------------

    /** 原计划分钟：有子任务＝子任务之和（与 DurationResync.planSecOf 同口径）。 */
    public static int baseMin(Context c, TaskItem t) {
        if (t == null) return 30;
        return t.hasSubtasks() ? Math.max(1, t.subtasksTotalMinutes())
                : Math.max(1, t.durationMinutes);
    }

    public static Quota quota(Context c, TaskItem t) {
        Quota q = new Quota();
        if (t == null) { q.max = 0; q.capMin = 0; q.baseMin = 30; return q; }
        String day = Rollover.logicalToday(c);
        JSONArray events = ZhiPage.eventsCache(c);
        EndPrefs.Snapshot p = EndPrefs.snapshot(c);
        String tier = EndTier.norm(t.endTier);
        q.baseMin = baseMin(c, t);
        q.used = usedCount(events, t.id, day);
        q.addedSecToday = addedSec(events, t.id, day);
        q.max = EndTier.maxCount(tier, p.lightMax);
        q.capMin = q.hasLeft()
                ? EndTier.capMin(q.baseMin, q.used + 1, tier, p.capPct)
                : 0;
        return q;
    }

    /** 预算口径的已用秒：重复任务按（基线后）今日已用；非重复按累计已用。 */
    public static long usedSecForBudget(Context c, TaskItem t) {
        if (t == null) return 0;
        long ms = t.isRecurring()
                ? SessionLog.todayMsForTaskSince(c, t.id, StartBaseline.sinceMs(c, t.id))
                : SessionLog.totalMsForTask(c, t.id);
        return ms / 1000;
    }

    /** 预算口径的已加秒：重复任务按逻辑日；非重复按所有天累计。 */
    public static int addedSecForBudget(Context c, TaskItem t) {
        if (t == null) return 0;
        JSONArray events = ZhiPage.eventsCache(c);
        return addedSec(events, t.id, t.isRecurring() ? Rollover.logicalToday(c) : null);
    }

    /** 现算剩余秒（可为负）：原计划＋已加−已用。 */
    public static long remainingSec(Context c, TaskItem t) {
        if (t == null) return 0;
        return baseMin(c, t) * 60L + addedSecForBudget(c, t) - usedSecForBudget(c, t);
    }

    /**
     * 记一次加时（汇点校验通过后调）：写 extend 事件并回读本地缓存确认落盘；
     * ZhiPage.recordEventExternal 吞异常，这里回读不到就记日志＋TimerState 事件，
     * 不静默（PITFALLS 二）。返回是否确认落盘。
     */
    public static boolean commit(Context c, TaskItem t, int n, int addSec, int capMin, String tier) {
        String day = Rollover.logicalToday(c);
        String value = "add_sec=" + addSec + ";n=" + n + ";cap_min=" + capMin
                + ";tier=" + EndTier.norm(tier) + ";day=" + day;
        return event(c, t.id, KIND_EXTEND, value, "加时");
    }

    /** 该任务历次不定型的实际分钟数（open_actual 事件，旧→新），供 OpenEstimate 回算建议。 */
    public static java.util.List<Integer> openActualHistory(Context c, String taskId) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        if (taskId == null) return out;
        JSONArray events = ZhiPage.eventsCache(c);
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (!isEvent(e, taskId, KIND_OPEN_ACTUAL, null)) continue;
            try {
                int m = Integer.parseInt(parseKv(e.optString("value", ""))
                        .getOrDefault("actual_min", "0"));
                if (m > 0) out.add(m);
            } catch (Exception ignored) { }
        }
        return out;
    }

    /** 通用事件写入＋回读确认（缓存条数增长或已含同键事件视为落盘）。 */
    public static boolean event(Context c, String taskId, String kind, String value, String source) {
        if (taskId == null || taskId.isEmpty()) return false;
        int before = ZhiPage.eventsCache(c).length();
        ZhiPage.recordEventExternal(c, ZhiPage.T_TASK, taskId, kind, value, source);
        JSONArray after = ZhiPage.eventsCache(c);
        boolean ok = after.length() > before || containsKind(after, taskId, kind, value);
        if (!ok) {
            Log.w(TAG, "event not persisted: kind=" + kind + " task=" + taskId);
            TimerState.logEvent(c, "记账失败（事件未落盘）：" + kind);
        }
        return ok;
    }

    private static boolean containsKind(JSONArray events, String taskId, String kind, String value) {
        for (int i = 0; i < events.length(); i++) {
            JSONObject e = events.optJSONObject(i);
            if (e == null) continue;
            if (taskId.equals(e.optString("subject_id", ""))
                    && kind.equals(e.optString("kind", ""))
                    && value.equals(e.optString("value", ""))) return true;
        }
        return false;
    }
}
