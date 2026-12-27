package com.ti.tasktimer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Calendar;

/**
 * 后台分神巡查（用户 2026-12-06 亲定）：每半小时回看一次活动流水
 * （ActivityStream）＋当前任务＋自检口径，本地确定性统计判定是否分神，
 * 过线时经 BigOverlay 弹 99% 大窗提醒。这是心法「分神提醒」（Xinfa
 * id=distract）的真触发：心法关了不弹，正文以用户现行值为准。
 *
 * 定案口径（不许改）：
 * - 门槛：近半小时主线占比 &lt;50%，或近半小时被判分神落段 ≥2 次，任一
 *   满足即触发；近半小时采样覆盖不足 5 分钟时占比不可信，不用占比触发
 * - 弹窗的话由 AI 自己说：活动小结＋当前任务＋心法正文走 chat-proxy
 *   快线生成 1–3 句；生成失败/没网兜底固定句（Strings.patrolFallback）
 * - 冷却：真弹过一次后至少 60 分钟不再弹（last_pop_ms 落盘，重启不失效；
 *   这一轮出不了窗的不计冷却，下一轮再看）
 * - 没任务在跑、守卫没开、夜间 23:00–06:00、心法被关——都不巡查不弹窗
 * - 判定与浓缩全是本地确定性算法，不为巡查新起任何模型调用（生成提醒
 *   话的那一次快线调用除外）；活动数据只存本地不上云
 *
 * 排期仿 IdleAlarm：精确闹钟＋状态落盘，进程/开机后 ensureScheduled 续排。
 */
public final class BgPatrol {
    private static final String PREF = "bg_patrol_state";
    private static final int REQ = 784;
    public static final String ACTION = "com.ti.tasktimer.BG_PATROL";
    static final long INTERVAL_MS = 30 * 60_000L;
    static final long COOLDOWN_MS = 60 * 60_000L;
    private static final long HALF_HOUR_MS = 30 * 60_000L;
    private static final long MIN_SAMPLE_MS = 5 * 60_000L;

    private BgPatrol() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ---------------- 排期 ----------------

    /** 进程/服务起来、开机后调：没排过就从现在起排第一轮，排过就按落盘时刻续上。 */
    public static void ensureScheduled(Context c) {
        long at = sp(c).getLong("next_at", 0);
        long now = System.currentTimeMillis();
        if (at == 0) {
            schedule(c, now + INTERVAL_MS);
        } else {
            setExact(c, Math.max(at, now + 1_000));
        }
    }

    private static void schedule(Context c, long at) {
        sp(c).edit().putLong("next_at", at).apply();
        setExact(c, at);
    }

    private static void setExact(Context c, long at) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c));
            } catch (SecurityException se) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c));
            }
        } catch (Exception ignored) { }
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, BgPatrolReceiver.class).setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(c, REQ, i, flags);
    }

    // ---------------- 到点巡查 ----------------

    static void onAlarmFired(final Context ctx) {
        final Context c = ctx.getApplicationContext();
        // 先排下一轮，保证链不断（后面任何一步失败都不影响周期）
        schedule(c, System.currentTimeMillis() + INTERVAL_MS);

        if (!ScreenGuardPrefs.enabled(c)) return;
        if (!TimerState.isRunning(c)) return;
        if (GuardGate.suppressed(c)) return; // 免监测任务不巡查（issue #27）
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour >= 23 || hour < 6) return;

        Xinfa.Item xf = Xinfa.byId("distract");
        if (xf == null || !Xinfa.isOn(c, xf)) return;

        long now = System.currentTimeMillis();
        if (now - sp(c).getLong("last_pop_ms", 0) < COOLDOWN_MS) return;

        ActivityStream.condenseExpired(c);
        long sampled = ActivityStream.sampledMs(c, HALF_HOUR_MS);
        double ratio = ActivityStream.mainlineRatio(c, HALF_HOUR_MS);
        int off = ActivityStream.offSegCount(c, HALF_HOUR_MS);
        boolean byRatio = sampled >= MIN_SAMPLE_MS && ratio < 0.5;
        boolean byOff = off >= 2;
        if (!byRatio && !byOff) return;

        final String taskId = TimerState.taskId(c);
        String taskTitle = TimerState.taskTitle(c);
        StringBuilder d = new StringBuilder();
        d.append("当前任务「").append(taskTitle == null ? "" : taskTitle).append("」");
        if (byRatio) d.append("；近半小时主线占比").append(Math.round(ratio * 100)).append("%");
        if (byOff) d.append("；近半小时被判分神落段").append(off).append("次");
        final String detail = d.toString();
        generateAndShow(c, xf, taskId, taskTitle, detail);
    }

    /** 请 AI 按心法正文＋活动小结生成提醒话；失败/空回复一律兜底固定句。 */
    private static void generateAndShow(final Context c, Xinfa.Item xf, final String taskId,
                                        String taskTitle, final String detail) {
        String activity = ActivityStream.renderForChat(c);
        String system = "你是知行 KnowDo 里的 AI 伙伴，陪用户修身、把知道的做到。"
                + "现在发现他可能分神了，你要说一句提醒把他拉回来。"
                + "要求：只输出提醒本身，1 到 3 句，语气是教练和伙伴，温和而坚定，"
                + "指向回到修身；结合他刚才的活动小结具体地说，不要泛泛说教，"
                + "不要提系统、巡查、数据这些词。";
        StringBuilder u = new StringBuilder();
        u.append("心法「分神提醒」的正文（他亲手定的提醒口径，按它的意思说，不要照抄）：「")
                .append(Xinfa.body(c, xf)).append("」\n");
        u.append("当前任务：「").append(taskTitle == null ? "" : taskTitle).append("」\n");
        if (!activity.isEmpty()) u.append(activity).append("\n");
        u.append("巡查依据：").append(detail);
        JSONArray msgs;
        try {
            msgs = ChatClient.toMessagesJson(system, new ArrayList<ChatStore.Msg>(), u.toString());
        } catch (Exception e) {
            show(c, taskId, Strings.patrolFallback(), detail);
            return;
        }
        ChatClient.sendRouted(c, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) {
                String t = fullText == null ? "" : fullText.trim();
                if (t.length() > 200) t = t.substring(0, 200);
                show(c, taskId, t.isEmpty() ? Strings.patrolFallback() : t, detail);
            }
            @Override public void onError(String friendlyMsg) {
                show(c, taskId, Strings.patrolFallback(), detail);
            }
        }, false);
    }

    /** 真出窗才记冷却；任务已经换了/停了就作罢，这一轮不算弹过。 */
    private static void show(Context c, String taskId, String text, String detail) {
        if (!TimerState.isRunning(c)) return;
        if (GuardGate.suppressed(c)) return; // 生成期间可能已切到免监测任务（issue #27）
        String cur = TimerState.taskId(c);
        if (taskId != null && !taskId.isEmpty() && !taskId.equals(cur)) return;
        if (BigOverlay.requestPatrol(c, text, detail)) {
            sp(c).edit().putLong("last_pop_ms", System.currentTimeMillis()).apply();
        }
    }
}
