package com.ti.tasktimer;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 同步省流量的纯判定（2026-12-28，Supabase 出流量超免费额度后收紧）：
 * 只做「该不该」的计算，不碰网络、不碰存储，便于 JVM 单测。
 *
 * 背景（实测 2026-12-27 一天的网关日志）：SyncService 每 30 秒跑一次整份对账，
 * 每小时约 95 次，每次约 35 个请求、约 640KB（全部任务＋大半份 user_state＋
 * 4 列单独再拉＋约 28 次列探测），一天约 1.5GB，远超免费档每月 5GB。
 * 收紧后的口径：
 * - 对账节奏：平时靠 Realtime 推送收改动，对账只做兜底——推送连着时 15 分钟一次，
 *   推送断开时 3 分钟一次；失败后至少隔 1 分钟再试。
 * - 列探测：结果按 App 版本缓存（列在＝24 小时内不再探；服务端明确说列不存在＝
 *   1 小时后再探；网络等其它错误不缓存），换版本即全部重探。
 * - 任务增量拉取：只有确认服务端会在每次修改时自动更新 updated_at 之后才启用；
 *   每天至少整份拉一次兜底；确认之前、或确认之后还没整份拉过，一律整份拉。
 */
final class SyncThrottle {
    private SyncThrottle() {}

    static final long MIN = 60_000L;
    static final long HOUR = 60 * MIN;
    static final long DAY = 24 * HOUR;

    /** Realtime 连着时的兜底对账间隔。 */
    static final long RECONCILE_JOINED_MS = 15 * MIN;
    /** Realtime 断开时的兜底对账间隔（推送收不到，靠对账补）。 */
    static final long RECONCILE_OFFLINE_MS = 3 * MIN;
    /** 两次对账尝试的最小间隔（失败重试也不更密）。 */
    static final long RECONCILE_MIN_GAP_MS = MIN;

    static final long PROBE_TTL_PRESENT_MS = DAY;
    static final long PROBE_TTL_MISSING_MS = HOUR;

    /** 增量拉取向前多看的重叠窗口：覆盖事务提交先后与毫秒截断。 */
    static final long INCREMENTAL_OVERLAP_MS = 5 * MIN;
    /** 至少多久整份拉一次任务（兜底：漏掉的、被硬删的、本机丢的）。 */
    static final long FULL_TASKS_EVERY_MS = DAY;
    /** user_state 本地副本最长可信多久（过期就整份重拉一次）。 */
    static final long USER_STATE_CACHE_MAX_AGE_MS = DAY;

    /**
     * SyncService 的 30 秒心跳里，这一下该不该跑对账。
     * @param lastOkAt 最近一次成功同步完成的时间（任何入口触发的都算），0＝从没成功过
     * @param lastAttemptAt 本服务最近一次发起对账的时间，0＝还没发起过
     */
    static boolean reconcileDue(long now, long lastOkAt, long lastAttemptAt, boolean realtimeJoined) {
        if (lastAttemptAt > 0 && now >= lastAttemptAt && now - lastAttemptAt < RECONCILE_MIN_GAP_MS) {
            return false;
        }
        if (lastOkAt <= 0 || now < lastOkAt) return true; // 从没成功过，或时钟被往回拨
        long gap = realtimeJoined ? RECONCILE_JOINED_MS : RECONCILE_OFFLINE_MS;
        return now - lastOkAt >= gap;
    }

    /**
     * Realtime（重）连上时要不要补一次对账：刚同步过（1 分钟内）就不必，
     * 否则补一次，把断线期间漏掉的推送收回来。
     */
    static boolean reconcileOnJoin(long now, long lastOkAt) {
        if (lastOkAt <= 0 || now < lastOkAt) return true;
        return now - lastOkAt >= RECONCILE_MIN_GAP_MS;
    }

    /** 缓存的列探测结果还能不能用。 */
    static boolean probeCacheValid(boolean present, long probedAt, int cachedVersion,
                                   int currentVersion, long now) {
        if (probedAt <= 0 || cachedVersion != currentVersion) return false;
        if (now < probedAt) return false;
        long ttl = present ? PROBE_TTL_PRESENT_MS : PROBE_TTL_MISSING_MS;
        return now - probedAt < ttl;
    }

    /** 服务端是否明确回答「这一列不存在」（只有这种结果才缓存为 false）。 */
    static boolean isMissingColumn(boolean network, int status, String body) {
        if (network || status != 400 || body == null) return false;
        return body.contains("42703") || body.contains("PGRST204");
    }

    /**
     * 这一轮任务要不要整份拉。
     * @param serverBumps 已确认服务端每次修改都会自动更新 updated_at
     * @param bumpsConfirmedAt 确认的时间（0＝未确认）
     * @param cursorMs 已见过的最大服务端 updated_at（0＝没有）
     * @param lastFullAt 最近一次整份拉取的时间（0＝没有）
     * @param sigEmpty 本机还没有云端签名（新装、换号）
     */
    static boolean needFullTasks(boolean serverBumps, long bumpsConfirmedAt, long cursorMs,
                                 long lastFullAt, boolean sigEmpty, long now) {
        if (!serverBumps || bumpsConfirmedAt <= 0) return true;
        if (sigEmpty || cursorMs <= 0 || lastFullAt <= 0) return true;
        if (lastFullAt < bumpsConfirmedAt) return true; // 确认前的整份可能漏了没自动更新时间的改动
        if (now < lastFullAt) return true;
        return now - lastFullAt >= FULL_TASKS_EVERY_MS;
    }

    /** 增量拉取的起点（UTC ISO，含重叠窗口）。 */
    static String sinceIso(long cursorMs) {
        long since = Math.max(0, cursorMs - INCREMENTAL_OVERLAP_MS);
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(since));
    }

    /**
     * user_state 本地副本能不能代替整份拉取：服务端已确认会自动更新 updated_at、
     * 副本不太旧、且副本记下的 updated_at 与服务端此刻的一字不差。
     */
    static boolean userStateCacheUsable(boolean serverBumps, String cachedUpdatedAt,
                                        String serverUpdatedAt, long savedAt, long now) {
        if (!serverBumps) return false;
        if (cachedUpdatedAt == null || cachedUpdatedAt.isEmpty()) return false;
        if (serverUpdatedAt == null || serverUpdatedAt.isEmpty()) return false;
        if (savedAt <= 0 || now < savedAt || now - savedAt >= USER_STATE_CACHE_MAX_AGE_MS) return false;
        return cachedUpdatedAt.equals(serverUpdatedAt);
    }

    /**
     * 写 user_state 后，从「写前已知的 updated_at」与「写后服务端回传的 updated_at」
     * 判断服务端会不会自动更新：变新了＝会（TRUE），没变＝不会（FALSE），
     * 任一缺失或解析不了＝说不准（null，不改已有结论）。
     */
    static Boolean observeServerBump(long beforeMs, long afterMs) {
        if (beforeMs <= 0 || afterMs <= 0) return null;
        if (afterMs > beforeMs) return Boolean.TRUE;
        if (afterMs == beforeMs) return Boolean.FALSE;
        return null;
    }

    /**
     * 本轮同步后某任务的 note 基线（F5 三方合并的锚）该是什么：
     * 推上云的＝推送值；本轮拉到了的＝云端原文；本轮没拉到（增量模式下没变的行）
     * 且已有基线＝原基线不动；都没有＝本地值。
     */
    static String nextNoteBase(boolean pushed, boolean pulled, String localNote,
                               String remoteNote, String oldBase) {
        if (pushed) return localNote;
        if (pulled) return remoteNote;
        if (oldBase != null) return oldBase;
        return localNote;
    }
}
