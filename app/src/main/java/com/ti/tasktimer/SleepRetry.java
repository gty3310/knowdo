package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 睡眠读取重试（用户 2026-11-29 实报后定案）：佳明数据经 Garmin Connect →
 * 健康数据共享同步有延迟，早上首读常只读到半截（无睡眠 / 无分期 / 分期不全），
 * 而旧调用点一天只自动读一次，半截数据就挂一整天。本类在每次 HealthStore
 * .refresh 收尾时判定「昨晚读全没有」，没读全就按节奏排重试：
 * 首读后 +30 分钟、再 +1 小时、之后每小时一次，直到读全；当天 22:00 收手。
 *
 * 状态存 prefs（sleep_retry）：目标夜（逻辑日）、已重试次数、下次重试时刻、
 * 状态（pending / complete / gaveup）。目标夜变了（跨过 04:00 逻辑日界）
 * 自动重置计数，不跨夜错位。触发点：SyncService 的 30 秒循环顺带检查
 * （进程活着时），MainActivity.onResume 补读（App 被杀后重开时若已过期
 * 立即补读并续排）。重试全程静默，不弹任何界面；读全后发一次
 * SyncService.ACTION_SYNC_UPDATED 广播，让今天页/晨间页走既有刷新路径
 * 更新数字。手动「重新读取」走同一个 HealthStore.refresh，其收尾同样
 * 过本类的完成判定，与自动重试共用一套口径。
 *
 * 完整性判据（nightComplete，任一不满足即「没读全」）：
 * 1. 昨晚汇总缺失（days 里没有该逻辑日）；
 * 2. 汇总里没有睡眠（startMs<=0 或 wakeMs<=startMs）；
 * 3. 无分期数据（deepMin<0——汇总只在主段带 stages 时才写得出 deepMin，
 *    佳明未同步完时先到的是无分期裸段，这一条是主判据）；
 * 4. 分期覆盖不全：本机原始数据（health_raw.json）里与汇总起止时刻对得上
 *    的那段，分期区间并集覆盖时长 < 主段时长的 85%（原始数据里找不到
 *    对应段时跳过这一条，不拦）。
 * 例外：manual 手填汇总视为读全——手填本就没有分期，重试也变不出来，
 * 不许拿自动重试跟用户手填的数据较劲。
 */
public final class SleepRetry {
    private static final String PREF = "sleep_retry";

    private static final int ST_PENDING = 0;
    private static final int ST_COMPLETE = 1;
    private static final int ST_GAVEUP = 2;

    /** 当天收手时刻：目标夜日期的 22:00（墙钟）。 */
    private static final long CUTOFF_HOUR_MS = 22L * 3600_000L;
    /** 安全上限：节奏本身被 22:00 截断，次数到不了这里，防状态损坏时无限转。 */
    private static final int MAX_ATTEMPTS = 24;
    private static final long FIRST_DELAY_MS = 30L * 60_000L;
    private static final long NEXT_DELAY_MS = 60L * 60_000L;
    private static final double STAGE_COVER_MIN = 0.85;

    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean(false);

    private SleepRetry() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static long cutoffMs(String targetDate) {
        return DayUtil.dayStartMs(targetDate) + CUTOFF_HOUR_MS;
    }

    // ---------------- 完整性判据（手动/自动共用） ----------------

    public static boolean nightComplete(Context c, JSONObject root, String date) {
        try {
            JSONObject day = HealthStore.daySummary(root, date);
            if (day == null) return false;
            if (day.optBoolean("manual", false)) return true;
            long start = day.optLong("startMs", 0);
            long wake = day.optLong("wakeMs", 0);
            if (start <= 0 || wake <= start) return false;
            if (day.optInt("deepMin", -1) < 0) return false;
            double cov = stageCoverage(c, start, wake);
            return !(cov >= 0 && cov < STAGE_COVER_MIN);
        } catch (Exception ignored) {
            return false;
        }
    }

    /** 原始段里起止与汇总一致的那段，分期覆盖率；找不到对应段返回 -1（不拦）。 */
    private static double stageCoverage(Context c, long startMs, long wakeMs) {
        try {
            String raw = HealthStore.readRaw(c);
            if (raw == null || raw.isEmpty()) return -1;
            JSONArray ss = new JSONObject(raw).optJSONArray("sessions");
            if (ss == null) return -1;
            for (int i = 0; i < ss.length(); i++) {
                JSONObject o = ss.optJSONObject(i);
                if (o == null) continue;
                if (o.optLong("startMs") != startMs || o.optLong("endMs") != wakeMs) continue;
                JSONArray stages = o.optJSONArray("stages");
                if (stages == null || stages.length() == 0) return -1;
                long[][] iv = new long[stages.length()][2];
                for (int j = 0; j < stages.length(); j++) {
                    JSONObject so = stages.optJSONObject(j);
                    if (so == null) return -1;
                    iv[j][0] = Math.max(startMs, so.optLong("startMs"));
                    iv[j][1] = Math.min(wakeMs, so.optLong("endMs"));
                }
                java.util.Arrays.sort(iv, (a, b) -> Long.compare(a[0], b[0]));
                long covered = 0, curS = -1, curE = -1;
                for (long[] p : iv) {
                    if (p[1] <= p[0]) continue;
                    if (curS < 0) { curS = p[0]; curE = p[1]; }
                    else if (p[0] <= curE) { curE = Math.max(curE, p[1]); }
                    else { covered += curE - curS; curS = p[0]; curE = p[1]; }
                }
                if (curS >= 0) covered += curE - curS;
                return (double) covered / (double) (wakeMs - startMs);
            }
        } catch (Exception ignored) { }
        return -1;
    }

    // ---------------- 状态机 ----------------

    /** 目标夜与当前逻辑日对齐：变了就整套重置（新的一晚重新来）。 */
    private static void alignTarget(Context c) {
        SharedPreferences p = prefs(c);
        String today = Rollover.logicalToday(c);
        if (!today.equals(p.getString("target_date", ""))) {
            p.edit().putString("target_date", today)
                    .putInt("attempts", 0)
                    .putLong("next_at", 0)
                    .putInt("state", ST_PENDING)
                    .putBoolean("was_incomplete", false)
                    .apply();
        }
    }

    /**
     * 每次 HealthStore.refresh 收尾都调（HealthStore 在 finally 里挂钩，
     * 成功/失败/无权限都到这）：读全 → 收工（此前排过重试的，发广播让
     * 页面更新数字）；没读全 → 还没排过或上一轮已到期才续排下一轮，
     * 已有未来时刻的保持不动（不让顺手刷新把节奏越推越远）；
     * 过了 22:00 → 收手，明天新的一晚由 alignTarget 重置。
     * 未连上（无权限/不可用）不排重试——那种情况重试也读不到，
     * 等用户处理好连接后任意一次刷新会重新武装。
     */
    public static void onRefreshDone(Context c) {
        try {
            final Context app = c.getApplicationContext();
            alignTarget(app);
            SharedPreferences p = prefs(app);
            if (p.getInt("state", ST_PENDING) != ST_PENDING) return;
            // 陪修签暂停了「睡眠补读」：不排新的重试；恢复后任意一次刷新重新武装
            if (Peixiu.isPaused(app, Peixiu.KEY_SLEEP)) {
                p.edit().putLong("next_at", 0).apply();
                return;
            }
            if (!HealthStore.CONN_OK.equals(HealthStore.connState(app))) {
                p.edit().putLong("next_at", 0).apply();
                return;
            }
            String target = p.getString("target_date", Rollover.logicalToday(app));
            long now = System.currentTimeMillis();
            if (nightComplete(app, HealthStore.load(app), target)) {
                boolean wasIncomplete = p.getBoolean("was_incomplete", false);
                p.edit().putInt("state", ST_COMPLETE)
                        .putLong("next_at", 0)
                        .putBoolean("was_incomplete", false)
                        .putString("last_result", "complete")
                        .putLong("last_check_at", now)
                        .apply();
                if (wasIncomplete) {
                    // 数字变了：走既有广播 → 主界面重画（今天页健康卡/晨间页同源数据）
                    app.sendBroadcast(new Intent(SyncService.ACTION_SYNC_UPDATED)
                            .setPackage(app.getPackageName()));
                }
                return;
            }
            // 没读全
            SharedPreferences.Editor e = p.edit()
                    .putBoolean("was_incomplete", true)
                    .putLong("last_check_at", now);
            long nextAt = p.getLong("next_at", 0);
            if (now >= cutoffMs(target) || p.getInt("attempts", 0) >= MAX_ATTEMPTS) {
                e.putInt("state", ST_GAVEUP).putLong("next_at", 0)
                        .putString("last_result", "gaveup");
            } else if (nextAt == 0 || nextAt <= now) {
                long delay = p.getInt("attempts", 0) == 0 ? FIRST_DELAY_MS : NEXT_DELAY_MS;
                e.putLong("next_at", now + delay).putString("last_result", "scheduled");
            } else {
                e.putString("last_result", "waiting");
            }
            e.apply();
        } catch (Exception ignored) { }
    }

    /** SyncService 30 秒循环顺带调：到期就静默补读一次。 */
    public static void tick(Context c) { maybeFire(c); }

    /** App 回前台/打开时调：被杀期间错过的重试在这里立即补上并续排。 */
    public static void checkOnOpen(Context c) { maybeFire(c); }

    private static void maybeFire(Context c) {
        try {
            final Context app = c.getApplicationContext();
            alignTarget(app);
            SharedPreferences p = prefs(app);
            if (p.getInt("state", ST_PENDING) != ST_PENDING) return;
            if (Peixiu.isPaused(app, Peixiu.KEY_SLEEP)) return; // 陪修签暂停中：不触发补读
            long nextAt = p.getLong("next_at", 0);
            if (nextAt == 0) return;
            long now = System.currentTimeMillis();
            if (now < nextAt) return;
            String target = p.getString("target_date", "");
            if (now >= cutoffMs(target) || p.getInt("attempts", 0) >= MAX_ATTEMPTS) {
                p.edit().putInt("state", ST_GAVEUP).putLong("next_at", 0)
                        .putString("last_result", "gaveup").apply();
                return;
            }
            if (!IN_FLIGHT.compareAndSet(false, true)) return;
            p.edit().putInt("attempts", p.getInt("attempts", 0) + 1)
                    .putLong("next_at", 0)
                    .putLong("last_check_at", now)
                    .putString("last_result", "fired")
                    .apply();
            // refresh 收尾自带 onRefreshDone 挂钩：读全收工、没读全续排
            HealthStore.refresh(app, () -> IN_FLIGHT.set(false));
        } catch (Exception ignored) {
            IN_FLIGHT.set(false);
        }
    }
}
