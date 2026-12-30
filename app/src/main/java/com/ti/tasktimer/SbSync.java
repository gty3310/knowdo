package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Supabase 同步引擎（v1.7.0）：与 Drive 桥时代完全同一套合并纪律——
 * 按任务 id 对齐、updated_at 新者胜、删除墓碑参与比较不复活、本地字段保全。
 * - 首次登录且云端为空：本机任务全量 upsert 成该用户的数据（播种），然后拉取合并，本地数据不丢。
 * - 之后：拉取云端全量 → 合并进本地 → 把本地胜出的差异 upsert 回云端（state-diff 即离线队列：
 *   断网时差异留在本地与签名之间，下次 syncNow 先推后拉自动收敛）。
 * - user_state 一行：schedule/gcal 只读缓存（与桥时代同一个本地缓存口，CalendarActivity 无感），
 *   guard_events 双向合并，timer_state 交给 SbTimerSync；
 *   v1.12.0 加 self_checks 同纪律合并与 aspiration 单键合并（两列均先探测再碰）。
 * 全部方法只能在后台线程调用。
 */
public final class SbSync {
    private static final String PREF = "sbsync";
    private static final AtomicBoolean SYNCING = new AtomicBoolean(false);
    private static final Object STORE_LOCK = new Object();

    private SbSync() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static boolean isSyncing() { return SYNCING.get(); }

    /** 最近一次同步成功完成的时间（任何入口触发的都算），0＝从没成功过。 */
    static long lastSyncAt(Context c) { return prefs(c).getLong("last_sync_at", 0); }

    // ---------------- 状态行 ----------------
    public static String statusText(Context c, TaskStore store) {
        if (!Supa.isLoggedIn(c)) return "Supabase：未登录（点「账号」登录）";
        if (SYNCING.get()) return "Supabase：同步中…";
        int n = pendingCount(c, store);
        if (n > 0) return "Supabase：待同步 " + n + " 条";
        long last = prefs(c).getLong("last_sync_at", 0);
        if (last > 0) {
            String hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(last));
            return "Supabase：已同步 " + hm;
        }
        return "Supabase：已登录，等待首次同步";
    }

    /** 待同步条数：本地比上次已知云端签名更新的任务数（外加一条待写的计时状态）。 */
    public static int pendingCount(Context c, TaskStore store) {
        Map<String, Long> sig = loadSig(c);
        int n = 0;
        for (TaskItem t : store.tasks) {
            Long s = sig.get(t.id);
            if (s == null || t.updatedAtMs > s) n++;
        }
        if (SbTimerSync.pendingJson(c) != null) n++;
        return n;
    }

    // ---------------- 主同步 ----------------
    public static String syncNow(Context c, TaskStore store) {
        if (!Supa.isLoggedIn(c)) return "未登录 Supabase：点「账号」登录后自动同步";
        if (!SYNCING.compareAndSet(false, true)) return "同步中…";
        try {
            return doSync(c, store);
        } catch (Supa.Err e) {
            // v1.24.1：失败口径不变，只在测试者模式下另经 ErrorReporter 亮出状态码/原因
            String em = e.getMessage();
            ErrorReporter.report(c, Strings.en() ? "Sync" : "同步", e.network ? 0 : e.status,
                    e.network
                            ? (Strings.en() ? "Network error" : "网络错误")
                                    + (em == null || em.isEmpty() ? "" : "：" + em)
                            : (em == null ? "" : em));
            if (e.network) return "离线：本地变更已保留，联网后自动同步（待同步 "
                    + pendingCount(c, store) + " 条）";
            if (e.status == 401 || e.status == 403) return "Supabase 登录已过期或无权限，"
                    + "请到「账号」重新登录（待同步 " + pendingCount(c, store) + " 条）";
            String m = e.getMessage();
            return "Supabase 同步失败（" + e.status + "）：" + (m == null ? "" : m.substring(0, Math.min(120, m.length())));
        } catch (Exception e) {
            ErrorReporter.report(c, Strings.en() ? "Sync" : "同步", 0,
                    ErrorReporter.summarize(e));
            return "Supabase 同步失败：" + e.getMessage();
        } finally {
            SYNCING.set(false);
        }
    }

    private static String doSync(Context c, TaskStore store) throws Exception {
        String uid = Supa.userId(c);
        boolean hasExtra = probeExtraCols(c);
        boolean hasAlarm = probeAlarmCols(c);
        boolean hasSub = probeSubtaskCols(c);
        boolean hasAlarmMode = probeAlarmModeCol(c);
        boolean hasAi = probeAiCols(c);
        boolean hasSkip = probeSkipCol(c);
        boolean hasWeekdays = probeWeekdaysCol(c);
        boolean hasDescription = probeDescriptionCol(c);
        boolean hasEndTier = probeEndTierCol(c);
        boolean hasNoGuard = probeNoGuardCol(c);

        // 1) 拉云端任务：整份或只拉改动部分（省流量，2026-12-28）。
        //    增量只在确认服务端每次修改都自动更新 updated_at 之后才启用，每天至少整份一次，
        //    判定见 SyncThrottle.needFullTasks；增量模式下没拉到的行以本机签名（上次已知
        //    云端时间）代替云端快照，推送判断与签名语义保持不变。
        long now0 = System.currentTimeMillis();
        Map<String, Long> sigBefore = loadSig(c);
        boolean fullPull = SyncThrottle.needFullTasks(serverBumps(c), bumpsConfirmedAt(c),
                prefs(c).getLong("tasks_cursor_" + uid, 0),
                prefs(c).getLong("tasks_full_at_" + uid, 0), sigBefore.isEmpty(), now0);
        Map<String, TaskItem> remote = new HashMap<>();
        Map<String, Long> remoteMs = new HashMap<>();
        long seenMax = pullTasks(c, store, remote, remoteMs,
                fullPull ? null : SyncThrottle.sinceIso(prefs(c).getLong("tasks_cursor_" + uid, 0)));
        if (!fullPull) {
            Map<String, Long> base = new HashMap<>(sigBefore);
            base.putAll(remoteMs);
            remoteMs = base;
        }

        // 2) 首次登录且云端为空 → 播种：本机全量 upsert 成本人数据，再拉一次拿权威快照
        //    （只在整份拉取时判断：增量拉到零行是常态，不代表云端为空）
        if (fullPull && remote.isEmpty() && !prefs(c).getBoolean("seeded_" + uid, false)) {
            if (!store.tasks.isEmpty()) {
                JSONArray payload = new JSONArray();
                for (TaskItem t : store.tasks) payload.put(SbMapper.toRow(t, uid, hasExtra, hasAlarm, hasSub, hasAlarmMode, hasAi, hasSkip, hasWeekdays, hasDescription, hasEndTier, hasNoGuard));
                JSONArray back = Supa.restUpsert(c, "tasks", "id", payload);
                synchronized (STORE_LOCK) {
                    store.load(); // 先拿磁盘最新状态再对齐时间戳，别用旧快照整表盖盘（v1.14.0 修复）
                    adoptServerTimes(back, store, null);
                    store.save();
                }
            }
            prefs(c).edit().putBoolean("seeded_" + uid, true).apply();
            remote.clear();
            remoteMs.clear();
            seenMax = pullTasks(c, store, remote, remoteMs, null);
        }

        // 3) 合并（新者胜、墓碑参与）→ 本地落盘
        //    v1.14.0 修复「完成被弹回」根因：合并前必须在锁内先 store.load() 重读磁盘——
        //    本轮同步从拉取到此已经历多次网络往返（数秒），用户在这段时间里的本地改动
        //    （如点完成）只在磁盘上；拿同步开始时的内存快照合并再整表 save，会把改动盖回旧值，
        //    且第 4 步的差异比较也基于旧快照，完成根本推不上云。
        Map<String, TaskItem> merged;
        Map<String, String> noteBase = loadNoteBase(c);
        Map<String, String> remoteNotes = new HashMap<>();
        for (Map.Entry<String, TaskItem> e : remote.entrySet()) {
            remoteNotes.put(e.getKey(), nz(e.getValue().note));
        }
        synchronized (STORE_LOCK) {
            store.load();
            Map<String, TaskItem> localById = new HashMap<>();
            for (TaskItem t : store.tasks) localById.put(t.id, t);
            merged = mergeTasks(remote, store.tasks);
            // 两台都改过同一个任务：逐项合（改名字和改时间都留下），合出来的会在下一步推上去
            JSONObject taskBases = SyncBase.taskBases(c, uid);
            Map<String, TaskItem> seed = new HashMap<>();
            for (TaskItem t : store.tasks) {
                TaskItem rem = remote.get(t.id);
                if (rem == null) {
                    // 这轮没拉到、本机也没有待推的改动：本机这份就是云端的样子
                    Long s0 = sigBefore.get(t.id);
                    if (!taskBases.has(t.id) && s0 != null && s0 == t.updatedAtMs) seed.put(t.id, t);
                    continue;
                }
                TaskItem both = SyncBase.mergeTask(taskBases.optJSONObject(t.id), t, rem);
                if (both != null) merged.put(t.id, both);
            }
            // 基线记「云端现在的样子」；本机多出来的部分就是还没推上去的改动
            seed.putAll(remote);
            SyncBase.putTaskBases(c, uid, seed.values());
            // F5 字段级防冲（v1.74.0）：整行胜者之上再叠一层——ai_state 以云端
            // 为准回拉、note 三方合并，云端巡查追加的结果段与用户在手机上改的
            // 其他字段互不覆盖（整行覆盖正是这里要防的，见 mergeAiFields）
            for (Map.Entry<String, TaskItem> e : merged.entrySet()) {
                TaskItem local = localById.get(e.getKey());
                TaskItem rem = remote.get(e.getKey());
                if (local != null && rem != null) {
                    mergeAiFields(e.getValue(), local, rem, noteBase.get(e.getKey()));
                }
            }
            store.tasks.clear();
            store.tasks.addAll(merged.values());
            store.save();
        }

        // 4) 差异推送：本地胜出且比云端快照新的，一批 upsert；回读服务端 updated_at 对齐本地
        java.util.List<TaskItem> toPush = new java.util.ArrayList<>();
        Map<String, Long> pushedMs = new HashMap<>();
        for (TaskItem t : merged.values()) {
            Long r = remoteMs.get(t.id);
            if (r == null || t.updatedAtMs > r) { toPush.add(t); pushedMs.put(t.id, t.updatedAtMs); }
        }
        if (!toPush.isEmpty()) {
            JSONArray payload = new JSONArray();
            for (TaskItem t : toPush) payload.put(SbMapper.toRow(t, uid, hasExtra, hasAlarm, hasSub, hasAlarmMode, hasAi, hasSkip, hasWeekdays, hasDescription, hasEndTier, hasNoGuard));
            JSONArray back = Supa.restUpsert(c, "tasks", "id", payload);
            SyncBase.putTaskBases(c, uid, toPush);
            synchronized (STORE_LOCK) {
                store.load(); // 同上：对齐前先重读，且仅当条目未被更新的本地改动动过时才对齐
                adoptServerTimes(back, store, pushedMs);
                store.save();
                for (TaskItem t : toPush) {
                    TaskItem cur = store.byId(t.id);
                    if (cur != null) remoteMs.put(t.id, cur.updatedAtMs); // 签名记对齐后的值
                }
            }
        }
        saveSig(c, remoteMs);
        // 增量游标：只记服务端时间（本轮拉到的最大 updated_at），只进不退
        {
            SharedPreferences.Editor ed = prefs(c).edit();
            long cur = prefs(c).getLong("tasks_cursor_" + uid, 0);
            if (fullPull) {
                ed.putLong("tasks_cursor_" + uid, seenMax);
                ed.putLong("tasks_full_at_" + uid, now0);
            } else if (seenMax > cur) {
                ed.putLong("tasks_cursor_" + uid, seenMax);
            }
            ed.apply();
        }
        // note 基线随收敛推进（F5）：本轮推上云的以推送值为准（服务端即将持有
        // 它），没推的以拉取时的云端原文为准——基线永远是「已知的云端 note」，
        // 本地独有的追加留在本地 note 里、靠前缀规则在下轮合并中继续存活
        {
            Set<String> pushedIds = new HashSet<>();
            for (TaskItem t : toPush) pushedIds.add(t.id);
            for (Map.Entry<String, TaskItem> e : merged.entrySet()) {
                String id = e.getKey();
                noteBase.put(id, SyncThrottle.nextNoteBase(pushedIds.contains(id),
                        remoteNotes.containsKey(id), nz(e.getValue().note),
                        remoteNotes.get(id), noteBase.get(id)));
            }
            saveNoteBase(c, noteBase);
        }

        // 4.5) no_guard 列刚上线时的回填（issue #27）：列就绪前用户在本地勾的
        // 任务，updated_at 已与云端对齐、差异推送不会再推，云端会一直是
        // false——逐条只 PATCH no_guard 一列并回读，全成才记完成标记
        maybeBackfillNoGuard(c, store, uid, hasNoGuard);

        // 5) user_state：schedule/gcal 缓存、guard_events 合并、timer_state 对账与补写
        syncUserState(c, uid);

        // 5.2) 心法云端表（4g）：表还没建就只用本机；自己兜住异常，不影响任务同步
        XinfaCloudSync.run(c, uid);

        // 5.5) 崩溃上报（v1.98.1）：随本轮同步节奏顺带上传（测试者模式才有
        // 数据、无新数据时零请求；失败留本地等下一轮，内部全兜底不抛）
        CrashReporter.flushUpload(c, uid);
        CrashReporter.crumb("sync_ok");

        prefs(c).edit().putLong("last_sync_at", System.currentTimeMillis()).apply();
        StartReminder.reschedule(c, store);
        AlarmScheduler.rescheduleAll(c, store);

        // 6) autoStart 消费（合并之后，与桥时代同一语义）
        handleAutoStart(c, store);

        int visible = 0;
        for (TaskItem t : store.tasks) if (!t.deleted) visible++;
        return "Supabase 同步完成：共 " + visible + " 个任务（" + TaskItem.nowIso() + "）";
    }

    /**
     * 拉云端任务。sinceIso 为 null＝整份；否则只拉 updated_at 晚于它的行（增量）。
     * 返回本次拉到的最大服务端 updated_at（毫秒，没有行时返回 0）。
     */
    private static long pullTasks(Context c, TaskStore store,
                                  Map<String, TaskItem> remote, Map<String, Long> remoteMs,
                                  String sinceIso) throws Exception {
        String path = sinceIso == null ? "tasks?select=*"
                : "tasks?select=*&updated_at=gt." + sinceIso;
        JSONArray rows = Supa.restGet(c, path);
        long max = 0;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            TaskItem t = SbMapper.fromRow(row, store.byId(row.optString("id", "")));
            remote.put(t.id, t);
            remoteMs.put(t.id, t.updatedAtMs);
            long srv = SbMapper.parseIsoMs(row.optString("updated_at", ""));
            if (srv > max) max = srv;
        }
        return max;
    }

    // ---------------- 服务端是否自动更新 updated_at（省流量的前提） ----------------
    /**
     * 增量拉取与 user_state 本地副本都依赖「服务端每次修改都自动更新 updated_at」
     * （数据库触发器，见 docs/migrations/2026-12-28-auto-updated-at.sql）。App 不假设它
     * 存在：每次写 user_state 后比较写前写后的 updated_at（SyncThrottle.observeServerBump），
     * 变新了才记为已确认；某次没变（触发器被拿掉等）立即撤销确认，回到整份拉取。
     */
    static boolean serverBumps(Context c) {
        return prefs(c).getBoolean("srv_bumps_" + Supa.userId(c), false);
    }

    private static long bumpsConfirmedAt(Context c) {
        return prefs(c).getLong("srv_bumps_at_" + Supa.userId(c), 0);
    }

    private static void noteServerBump(Context c, String beforeIso, JSONArray back) {
        try {
            if (back == null || back.length() == 0) return;
            long before = SbMapper.parseIsoMs(beforeIso);
            long after = SbMapper.parseIsoMs(back.getJSONObject(0).optString("updated_at", ""));
            Boolean v = SyncThrottle.observeServerBump(before, after);
            if (v == null) return;
            String uid = Supa.userId(c);
            boolean was = serverBumps(c);
            if (v && !was) {
                prefs(c).edit().putBoolean("srv_bumps_" + uid, true)
                        .putLong("srv_bumps_at_" + uid, System.currentTimeMillis()).apply();
                TimerState.logEvent(c, "同步：云端已自动更新修改时间，开始只拉改动部分");
            } else if (!v && was) {
                prefs(c).edit().putBoolean("srv_bumps_" + uid, false)
                        .remove("srv_bumps_at_" + uid).apply();
                UserStateCache.clear(c, uid);
                TimerState.logEvent(c, "同步：云端没有自动更新修改时间，改回整份同步");
            }
        } catch (Exception e) {
            android.util.Log.w("SbSync", "noteServerBump failed", e);
        }
    }

    /**
     * upsert 返回的 representation 里带服务端 updated_at：对齐本地，避免下一轮把自己刚写的又当新版。
     * expected 非空时（第 4 步差异推送）只对齐「updatedAtMs 仍等于本次推送值」的条目——
     * 推送往返期间用户又改过的条目，本地时间戳更新，不许被服务端时间倒灌（v1.14.0）。
     * 调用方必须已在 STORE_LOCK 内 store.load() 过。
     */
    private static void adoptServerTimes(JSONArray back, TaskStore store, Map<String, Long> expected) {
        if (back == null) return;
        for (int i = 0; i < back.length(); i++) {
            JSONObject row = back.optJSONObject(i);
            if (row == null) continue;
            TaskItem t = store.byId(row.optString("id", ""));
            if (t == null) continue;
            if (expected != null) {
                Long exp = expected.get(t.id);
                if (exp == null || t.updatedAtMs != exp) continue;
            }
            long ms = SbMapper.parseIsoMs(row.optString("updated_at", ""));
            if (ms > t.updatedAtMs) t.updatedAtMs = ms;
        }
    }

    private static Map<String, TaskItem> mergeTasks(Map<String, TaskItem> base, Iterable<TaskItem> others) {
        Map<String, TaskItem> merged = new HashMap<>(base);
        for (TaskItem t : others) {
            TaskItem r = merged.get(t.id);
            if (r == null || t.updatedAtMs >= r.updatedAtMs) merged.put(t.id, t);
        }
        return merged;
    }

    // ---------------- user_state ----------------
    /**
     * user_state 显式列清单（v1.84.0）：现行全部列除 app_lists 外的 23 列。
     * 名单本地化后同步层永不读 app_lists——select=* 会把整包名单（曾达 71 份
     * 约 562KB）每次同步整包拉回，是 Supabase 出流量的最大单一来源，故本类
     * 所有 user_state 拉取一律走这份清单（app_list_request 在清单内，供信箱
     * 取件）。列增减时同步改这里。
     * v1.85.0：加 today_advice（AI 建议，云端写、App 只读），共 24 列。
     * v1.98.1：移出 reschedule_request，共 23 列——该列自 v1.26.0 起 App 已
     * 撤除接线，现改作崩溃上报落点（CrashReporter 只写不读），留在拉取清单
     * 里会把崩溃明细每轮同步整包拉回、白烧出流量，故移出。
     */
    private static final String USER_STATE_COLS =
            "user_id,updated_at,schedule,gcal,guard_events,timer_state,aspiration,"
            + "self_checks,idle_nag,habit_data,guard_rules,app_list_request,app_rulings,"
            + "prompt_repop,update_prefs,habit_display,accountability,day_avail,"
            + "weekly_data,cloud_patch,diary_titles,diary_importance,"
            + "today_advice";

    private static String userStateUrl() { return "user_state?select=" + USER_STATE_COLS; }

    /**
     * 日程写入口（拖拽改块/拖入新块/自动排程/提案落盘/快速重排/撤销）读与回读
     * 只需要 schedule 一列：原先走 userStateUrl() 整份 23 列，每写一次日程就把
     * 习惯/守卫记录/自查等大列白拉两遍，只换成单列，语义不变。
     */
    private static final String SCHEDULE_URL = "user_state?select=schedule";

    /**
     * 写回带版本号：读到的那版已经被别人改过（另一台手机刚写完）就不写，重新拉、合好再写。
     */
    private static void syncUserState(Context c, String uid) throws Exception {
        for (int attempt = 0; attempt < 3; attempt++) {
            if (syncUserStateOnce(c, uid)) return;
        }
        android.util.Log.w("SbSync", "user_state kept changing, will retry next sync");
    }

    /** 回 false＝写的时候发现云端换过版本了，什么都没写进去。 */
    private static boolean syncUserStateOnce(Context c, String uid) throws Exception {
        // 省流量（2026-12-28）：服务端 updated_at 与本机副本一字不差就用副本，不整份重拉；
        // 判定见 SyncThrottle.userStateCacheUsable，副本见 UserStateCache
        long nowUs = System.currentTimeMillis();
        boolean bumps = serverBumps(c);
        UserStateCache.Entry cache = bumps ? UserStateCache.load(c, uid) : null;
        boolean fromCache = false;
        if (cache != null) {
            JSONArray t = Supa.restGet(c, "user_state?select=updated_at");
            String srv = t.length() > 0 ? t.getJSONObject(0).optString("updated_at", "") : "";
            fromCache = SyncThrottle.userStateCacheUsable(true, cache.updatedAt, srv, cache.savedAt, nowUs);
        }
        JSONObject urow;
        if (fromCache) {
            urow = new JSONObject(cache.main.toString());
        } else {
            JSONArray us = Supa.restGet(c, userStateUrl());
            urow = us.length() > 0 ? us.getJSONObject(0) : null;
            cache = null;
            if (bumps && urow != null && !urow.optString("updated_at", "").isEmpty()) {
                cache = new UserStateCache.Entry();
                cache.updatedAt = urow.optString("updated_at", "");
                cache.savedAt = nowUs;
                cache.main = new JSONObject(urow.toString());
            }
        }
        final UserStateCache.Entry usCache = cache;
        final boolean usFromCache = fromCache;
        String urowUpdatedAt = urow == null ? "" : urow.optString("updated_at", "");
        noteUserStateSeen(c, urowUpdatedAt);
        JSONObject write = new JSONObject();
        write.put("user_id", uid);
        boolean needWrite = false;
        // v1.12.0 两列（aspiration / self_checks）按附加列同法探测：列未就绪就不碰这两个键，
        // 免得整行 upsert 因未知列被服务端拒掉、连累 timer_state 等既有回写
        boolean hasAsp = probeUserStateCol(c, "aspiration");
        boolean hasSc = probeUserStateCol(c, "self_checks");
        boolean hasNag = probeUserStateCol(c, "idle_nag"); // v1.14.0：列未就绪只用本地，绝不碰此键
        boolean hasHabit = probeUserStateCol(c, "habit_data"); // v1.16.0：习惯系统整份数据，同纪律
        boolean hasRules = probeUserStateCol(c, "guard_rules"); // v1.24.3：用户纪律，列未就绪只用本地、绝不碰此键
        // 任务软件名单自 v1.84.0 起只存本地：本类不再探测/读/写 app_lists 列，
        // 新名单改走 app_list_request 信箱（下方取件段），拉取列清单亦已排除该列
        boolean hasRepop = probeUserStateCol(c, "prompt_repop"); // v1.26.3：提示页重弹间隔，列未就绪只用本地、绝不碰此键
        boolean hasUpd = probeUserStateCol(c, "update_prefs"); // v1.27.0：更新下载网络，列未就绪只用本地、绝不碰此键
        boolean hasDisp = probeUserStateCol(c, "habit_display"); // v1.28.0：习惯显示口径（总设置），列未就绪只用本地、绝不碰此键
        boolean hasAcc = probeUserStateCol(c, "accountability"); // v1.28.0：黄图问责邮件设置，列未就绪只用本地、绝不碰此键
        boolean hasDayAvail = probeUserStateCol(c, "day_avail"); // v1.28.0 feature 9：今天安排时段（睡眠/锁时/可支配），列未就绪只用本地、绝不碰此键
        boolean hasWeekly = probeUserStateCol(c, "weekly_data"); // v1.47.0：每周目标反思专属数据（周目标＋每日反省），列未就绪只用本地、绝不碰此键
        boolean hasDiaryTitles = probeUserStateCol(c, "diary_titles"); // v1.61.0：日记标题（日期→标题），列未就绪只用本地、绝不碰此键
        boolean hasPatch = probeUserStateCol(c, "cloud_patch"); // v1.52.0：云端补丁（云端协助整理的数据改动落地用），列未就绪不读、行为与旧版一字不差
        boolean hasAdvice = probeUserStateCol(c, "today_advice"); // v1.85.0：AI 建议（云端写、App 只读），列未就绪不碰此键
        boolean hasHealth = probeUserStateCol(c, "health_data"); // v2.0.0：健康汇总（设置/今晚/话语/每日汇总），列未就绪只用本地、绝不碰此键；该列暂不进 USER_STATE_COLS——列由发版流程在服务端新建，未就绪时进拉取清单会让整份 user_state 拉取被服务端拒掉，故本列单独探测＋单独拉取（见下方合并段）
        boolean hasActDoc = probeUserStateCol(c, "act_doc"); // v2.20.0：行页便签文档段落表，同 health_data 纪律——单独探测＋单独拉取，列未就绪只用本地、绝不碰此键
        boolean hasXinfaPrefs = probeUserStateCol(c, "xinfa_prefs"); // 心法总设置（严格度），同 act_doc 纪律——单独探测＋单独拉取，列未就绪只用本地、绝不碰此键
        boolean hasEndPrefs = probeUserStateCol(c, "end_prefs"); // issue #24：结束难度全局设置，同 xinfa_prefs 纪律——单独探测＋单独拉取，列未就绪只用本地、绝不碰此键
        // 注：reschedule_request 的 App 侧接线已于 v1.26.0 撤除（日历页「问 AI 重排」
        // 按钮下线，重排改由用户在对话里直接吩咐＋本地自动排程），本方法不再碰
        // 该列；v1.98.1 起该列改作崩溃上报落点，由 CrashReporter 在 doSync 里
        // 只写不读（已移出拉取清单）。

        // 设置跟账号走：必须在下面各列合并之前，先把别的手机改过的新值落到本机（见 SettingsSync）
        JSONObject updColumn = urow == null || urow.isNull("update_prefs")
                ? null : urow.optJSONObject("update_prefs");
        JSONObject syncedSettings = null;
        if (hasUpd) {
            try {
                syncedSettings = SettingsSync.merge(c, uid, updColumn);
            } catch (Exception e) {
                android.util.Log.w("SbSync", "settings sync failed", e);
            }
        }

        if (urow != null) {
            JSONObject sch = urow.isNull("schedule") ? null : urow.optJSONObject("schedule");
            if (sch != null) SyncManager.cacheSchedule(c, sch);
            // 信箱取件（v1.84.0）：云端巡查把生成好的名单放进 app_list_request
            // 的 result 字段并置 status=done；这里取走存本地（AppLists.ingestLocal，
            // 本地手改过的按 manual 纪律保护），清该任务 pending，并把信箱字段级
            // 清空（write 里只动 app_list_request 一列），云端不留存。解析/存储
            // 异常时不清信箱、保持 pending 语义，下一轮同步重试；result 缺失
            // （巡查还没生成/旧巡查未切换）时什么都不做，不报错、不重复请求。
            if (!urow.isNull("app_list_request")) {
                JSONObject reqBox = urow.optJSONObject("app_list_request");
                if (reqBox != null && "done".equals(reqBox.optString("status", ""))) {
                    JSONObject result = reqBox.optJSONObject("result");
                    String rTaskId = reqBox.optString("taskId", "");
                    if (result != null && !rTaskId.isEmpty()
                            && AppLists.ingestLocal(c, rTaskId, result)) {
                        AppLists.clearPending(c, rTaskId);
                        write.put("app_list_request", new JSONObject());
                        needWrite = true;
                    }
                }
            }
            // AI 建议（v1.85.0）：云端是唯一写方，这里只 adopt 进本机缓存
            // （TodayAdvice），永不回写；云端为 null 时本机一并清掉，今天页
            // 据 date 与逻辑今天比对决定显不显示
            if (hasAdvice) {
                TodayAdvice.adopt(c, urow.isNull("today_advice")
                        ? null : urow.optJSONObject("today_advice"));
            }
            JSONObject g = urow.isNull("gcal") ? null : urow.optJSONObject("gcal");
            if (g != null) SyncManager.cacheGcal(c, g);
            JSONArray remoteEv = urow.isNull("guard_events") ? null : urow.optJSONArray("guard_events");
            JSONArray mergedEv = GuardEvents.merge(c, remoteEv);
            if (!eventKeys(mergedEv).equals(eventKeys(remoteEv))) {
                write.put("guard_events", mergedEv);
                needWrite = true;
            }
            if (hasRules) {
                // 用户纪律合并（v1.24.3）：按 id 并集、墓碑不复活（GuardRules.merge），
                // 合并签名与云端不同才回写，只动 guard_rules 一个键
                JSONArray remoteRules = urow.isNull("guard_rules") ? null : urow.optJSONArray("guard_rules");
                JSONArray mergedRules = GuardRules.merge(c, remoteRules);
                if (!GuardRules.keys(mergedRules).equals(GuardRules.keys(remoteRules))) {
                    write.put("guard_rules", mergedRules);
                    needWrite = true;
                }
            }
            if (hasSc) {
                JSONArray remoteSc = urow.isNull("self_checks") ? null : urow.optJSONArray("self_checks");
                JSONArray mergedSc = SelfChecks.merge(c, remoteSc);
                if (!SelfChecks.keys(mergedSc).equals(SelfChecks.keys(remoteSc))) {
                    write.put("self_checks", mergedSc);
                    needWrite = true;
                }
            }
            if (hasAsp) {
                // 立志合并：本机为空且云端有值→采用云端（Jarvis 预填/另一台设备所写）；
                // 本机有值且与云端不同→回写本机值。两种情况都只动 aspiration 一个键。
                String remoteAsp = Aspiration.fromCloudRow(urow);
                String localAsp = Aspiration.get(c);
                if (!Aspiration.hasLocal(c) && !remoteAsp.isEmpty()) {
                    Aspiration.setLocal(c, remoteAsp);
                } else if (Aspiration.hasLocal(c) && !localAsp.equals(remoteAsp)) {
                    write.put("aspiration", localAsp);
                    needWrite = true;
                }
            }
            if (hasNag) {
                // 空档催促设置合并（v1.14.0，与立志同口径）：本机从未存过且云端有值→采用云端；
                // 本机有值且与云端不同→回写本机值。只动 idle_nag 一个键。
                JSONObject remoteNag = urow.isNull("idle_nag") ? null : urow.optJSONObject("idle_nag");
                if (!IdleNag.hasLocal(c) && remoteNag != null) {
                    IdleNag.adoptCloud(c, remoteNag);
                    IdleAlarm.reevaluate(c);
                    EndNag.reevaluate(c);
                } else if (IdleNag.hasLocal(c) && !IdleNag.cloudEquals(c, remoteNag)) {
                    write.put("idle_nag", IdleNag.toCloudJson(c));
                    needWrite = true;
                }
            }
            if (hasRepop) {
                // 提示页重弹间隔合并（v1.26.3，与 idle_nag 同口径，只动 prompt_repop 一个键）：
                // 本机从未存过且云端有值→采用云端；本机有值且与云端不同→回写本机值。
                JSONObject remoteRepop = urow.isNull("prompt_repop") ? null : urow.optJSONObject("prompt_repop");
                if (!PromptRepop.hasLocal(c) && remoteRepop != null) {
                    PromptRepop.adoptCloud(c, remoteRepop);
                } else if (PromptRepop.hasLocal(c) && !PromptRepop.cloudEquals(c, remoteRepop)) {
                    write.put("prompt_repop", PromptRepop.toCloudJson(c));
                    needWrite = true;
                }
            }
            if (hasUpd) {
                // 更新下载网络合并（v1.27.0，与 prompt_repop 同口径，只动 update_prefs 一个键）；
                // 测试者模式也记在这一列里（TesterModeSync），按改动时间新者胜
                JSONObject remoteUpd = urow.isNull("update_prefs") ? null : urow.optJSONObject("update_prefs");
                if (!UpdatePrefs.hasLocal(c) && remoteUpd != null) {
                    UpdatePrefs.adoptCloud(c, remoteUpd);
                }
                JSONObject upd = TesterModeSync.cloudValue(remoteUpd,
                        UpdatePrefs.hasLocal(c) ? UpdatePrefs.wifiOnly(c) : null,
                        ScreenGuardPrefs.mergeDiagMode(c, remoteUpd));
                if (upd != null) {
                    write.put("update_prefs", upd);
                    needWrite = true;
                }
            }
            if (hasDisp) {
                // 习惯显示口径合并（v1.28.0，与 update_prefs 同口径，只动 habit_display 一个键）
                JSONObject remoteDisp = urow.isNull("habit_display") ? null : urow.optJSONObject("habit_display");
                if (!HabitDisplay.hasLocal(c) && remoteDisp != null) {
                    HabitDisplay.adoptCloud(c, remoteDisp);
                } else if (HabitDisplay.hasLocal(c) && !HabitDisplay.cloudEquals(c, remoteDisp)) {
                    write.put("habit_display", HabitDisplay.toCloudJson(c));
                    needWrite = true;
                }
            }
            if (hasAcc) {
                // 黄图问责设置合并（v1.28.0，与 habit_display 同口径，只动 accountability 一个键）
                JSONObject remoteAcc = urow.isNull("accountability") ? null : urow.optJSONObject("accountability");
                if (!Accountability.hasLocal(c) && remoteAcc != null) {
                    Accountability.adoptCloud(c, remoteAcc);
                } else if (Accountability.hasLocal(c) && !Accountability.cloudEquals(c, remoteAcc)) {
                    write.put("accountability", Accountability.toCloudJson(c));
                    needWrite = true;
                }
            }
            if (hasDayAvail) {
                // 今天安排时段合并（v1.28.0 feature 9，与 habit_display 同口径，只动 day_avail 一个键）
                JSONObject remoteDa = urow.isNull("day_avail") ? null : urow.optJSONObject("day_avail");
                if (!DayAvail.hasLocal(c) && remoteDa != null) {
                    DayAvail.adoptCloud(c, remoteDa);
                } else if (DayAvail.hasLocal(c) && !DayAvail.cloudEquals(c, remoteDa)) {
                    write.put("day_avail", DayAvail.toCloudJson(c));
                    needWrite = true;
                }
            }
            if (hasHabit) {
                // 习惯数据合并（v1.16.0，与 idle_nag 同一套探测纪律，只动 habit_data 一个键）：
                // 本机从未存过且云端有值→整份采用；本机有值→HabitData.merge 并集（本机优先），
                // 合并结果变了先落本地、与云端不同才回写。
                JSONObject remoteHabit = urow.isNull("habit_data") ? null : urow.optJSONObject("habit_data");
                // 云端补丁（v1.52.0）：随行读出，只读不写；列未就绪/为 null 时为 null，下面两处应用自动跳过
                JSONObject cloudPatch = (hasPatch && !urow.isNull("cloud_patch"))
                        ? urow.optJSONObject("cloud_patch") : null;
                if (!HabitData.hasLocal(c) && remoteHabit != null) {
                    SyncBase.merge(c, uid, "habit_data", null, remoteHabit, HabitData::merge, null);
                    HabitData.adopt(c, applyCloudPatch(c, new JSONObject(remoteHabit.toString()), cloudPatch, true));
                    HabitReminder.rescheduleAll(c);
                } else if (HabitData.hasLocal(c)) {
                    JSONObject localHabit = HabitData.load(c);
                    JSONObject mergedHabit = SyncBase.merge(c, uid, "habit_data", localHabit, remoteHabit,
                            HabitData::merge, DocMerge.habitCounter(localHabit, remoteHabit));
                    mergedHabit = applyCloudPatch(c, mergedHabit, cloudPatch, false); // 合并后、落本地/回写前应用补丁（v1.52.0）
                    if (!HabitData.contentEquals(mergedHabit, localHabit)) {
                        HabitData.saveQuiet(c, mergedHabit);
                        HabitReminder.rescheduleAll(c);
                    }
                    if (!HabitData.contentEquals(mergedHabit, remoteHabit)) {
                        write.put("habit_data", mergedHabit);
                        needWrite = true;
                    }
                }
            }
            if (hasWeekly) {
                // 每周目标反思数据合并（v1.47.0，与 habit_data 同一套探测纪律，只动 weekly_data 一个键）：
                // 本机从未存过且云端有值→整份采用；本机有值→WeeklyData.merge 并集（本机优先），
                // 合并结果变了先落本地、与云端不同才回写。
                JSONObject remoteW = urow.isNull("weekly_data") ? null : urow.optJSONObject("weekly_data");
                if (!WeeklyData.hasLocal(c) && remoteW != null) {
                    WeeklyData.adopt(c, SyncBase.merge(c, uid, "weekly_data", null, remoteW, WeeklyData::merge, null));
                } else if (WeeklyData.hasLocal(c)) {
                    JSONObject localW = WeeklyData.load(c);
                    JSONObject mergedW = SyncBase.merge(c, uid, "weekly_data", localW, remoteW, WeeklyData::merge, null);
                    if (!HabitData.contentEquals(mergedW, localW)) {
                        WeeklyData.saveQuiet(c, mergedW);
                    }
                    if (!HabitData.contentEquals(mergedW, remoteW)) {
                        write.put("weekly_data", mergedW);
                        needWrite = true;
                    }
                }
            }
            if (hasDiaryTitles) {
                // 日记标题合并（v1.61.0，与 weekly_data 同一套探测纪律，只动 diary_titles 一个键）：
                // 本机从未存过且云端有值→整份采用；本机有值→DiaryTitles.merge 并集（本机优先），
                // 合并结果变了先落本地、与云端不同才回写。
                JSONObject remoteT = urow.isNull("diary_titles") ? null : urow.optJSONObject("diary_titles");
                if (!DiaryTitles.hasLocal(c) && remoteT != null) {
                    DiaryTitles.adopt(c, SyncBase.merge(c, uid, "diary_titles", null, remoteT, DiaryTitles::merge, null));
                } else if (DiaryTitles.hasLocal(c)) {
                    JSONObject localT = DiaryTitles.load(c);
                    JSONObject mergedT = SyncBase.merge(c, uid, "diary_titles", localT, remoteT, DiaryTitles::merge, null);
                    if (!HabitData.contentEquals(mergedT, localT)) {
                        DiaryTitles.saveQuiet(c, mergedT);
                    }
                    if (!HabitData.contentEquals(mergedT, remoteT)) {
                        write.put("diary_titles", mergedT);
                        needWrite = true;
                    }
                }
            }
            if (hasHealth) {
                // 健康数据合并（v2.0.0，与 weekly_data 同一套探测纪律，只动 health_data 一个键）：
                // 单独拉这一列（不在 USER_STATE_COLS 里，理由见上方探测处注释）；
                // 本机从未存过且云端有值→整份采用；本机有值→HealthStore.merge 键级
                // 并集（本机优先），合并结果变了先落本地、与云端不同才回写。
                JSONObject remoteHealth = null;
                try {
                    JSONArray hArr = usColumn(c, usCache, usFromCache, "health_data");
                    if (hArr.length() > 0 && !hArr.getJSONObject(0).isNull("health_data")) {
                        remoteHealth = hArr.getJSONObject(0).optJSONObject("health_data");
                    }
                } catch (Exception ignored) { }
                if (!HealthStore.hasLocal(c) && remoteHealth != null) {
                    HealthStore.adopt(c, SyncBase.merge(c, uid, "health_data", null, remoteHealth, HealthStore::merge, null));
                } else if (HealthStore.hasLocal(c)) {
                    JSONObject localHealth = HealthStore.load(c);
                    JSONObject mergedHealth = SyncBase.merge(c, uid, "health_data", localHealth, remoteHealth,
                            HealthStore::merge, null);
                    if (!HabitData.contentEquals(mergedHealth, localHealth)) {
                        HealthStore.saveQuiet(c, mergedHealth);
                    }
                    if (!HabitData.contentEquals(mergedHealth, remoteHealth)) {
                        write.put("health_data", mergedHealth);
                        needWrite = true;
                    }
                }
            }
            if (hasActDoc) {
                // 行页便签文档段落表合并（v2.20.0，同 health_data 纪律，只动 act_doc 一个键）：
                // 单独拉这一列（不在 USER_STATE_COLS 里，理由见上方探测处注释）；
                // 本机从未存过且云端有值→整份采用；本机有值→ActDoc.merge 按
                // updated_at 新者整份胜出（单用户单文档，见 ActDoc 类头）；结果
                // 变了先落本地、与云端不同才回写。任务本体在 tasks 表，这里只存
                // 非任务行与顺序，绝不碰任务行。
                JSONObject remoteDoc = null;
                try {
                    JSONArray dArr = usColumn(c, usCache, usFromCache, "act_doc");
                    if (dArr.length() > 0 && !dArr.getJSONObject(0).isNull("act_doc")) {
                        remoteDoc = dArr.getJSONObject(0).optJSONObject("act_doc");
                    }
                } catch (Exception ignored) { }
                if (!ActDoc.hasLocal(c) && remoteDoc != null) {
                    ActDoc.adopt(c, remoteDoc);
                } else if (ActDoc.hasLocal(c)) {
                    JSONObject localDoc = ActDoc.load(c);
                    JSONObject mergedDoc = ActDoc.merge(localDoc, remoteDoc);
                    if (!HabitData.contentEquals(mergedDoc, localDoc)) {
                        ActDoc.saveQuiet(c, mergedDoc);
                    }
                    if (!HabitData.contentEquals(mergedDoc, remoteDoc)) {
                        write.put("act_doc", mergedDoc);
                        needWrite = true;
                    }
                }
            }
            if (!urow.isNull("timer_state")) {
                SbTimerSync.onRemoteState(c, urow.optJSONObject("timer_state"));
            }
        } else {
            JSONArray local = GuardEvents.loadArray(c);
            if (local.length() > 0) {
                write.put("guard_events", local);
                needWrite = true;
            }
            if (hasRules) {
                JSONArray localRules = GuardRules.loadArray(c);
                if (localRules.length() > 0) {
                    write.put("guard_rules", localRules);
                    needWrite = true;
                }
            }
            if (hasSc) {
                JSONArray localSc = SelfChecks.loadArray(c);
                if (localSc.length() > 0) {
                    write.put("self_checks", localSc);
                    needWrite = true;
                }
            }
            if (hasAsp) {
                String localAsp = Aspiration.get(c);
                if (!localAsp.isEmpty()) {
                    write.put("aspiration", localAsp);
                    needWrite = true;
                }
            }
            if (hasNag && IdleNag.hasLocal(c)) {
                write.put("idle_nag", IdleNag.toCloudJson(c));
                needWrite = true;
            }
            if (hasRepop && PromptRepop.hasLocal(c)) {
                write.put("prompt_repop", PromptRepop.toCloudJson(c));
                needWrite = true;
            }
            if (hasUpd) {
                JSONObject upd = TesterModeSync.cloudValue(null,
                        UpdatePrefs.hasLocal(c) ? UpdatePrefs.wifiOnly(c) : null,
                        ScreenGuardPrefs.diagModeValue(c));
                if (upd != null) {
                    write.put("update_prefs", upd);
                    needWrite = true;
                }
            }
            if (hasDisp && HabitDisplay.hasLocal(c)) {
                write.put("habit_display", HabitDisplay.toCloudJson(c));
                needWrite = true;
            }
            if (hasAcc && Accountability.hasLocal(c)) {
                write.put("accountability", Accountability.toCloudJson(c));
                needWrite = true;
            }
            if (hasDayAvail && DayAvail.hasLocal(c)) {
                write.put("day_avail", DayAvail.toCloudJson(c));
                needWrite = true;
            }
            if (hasHabit && HabitData.hasLocal(c)) {
                write.put("habit_data", HabitData.load(c));
                needWrite = true;
            }
            if (hasWeekly && WeeklyData.hasLocal(c)) {
                write.put("weekly_data", WeeklyData.load(c));
                needWrite = true;
            }
            if (hasDiaryTitles && DiaryTitles.hasLocal(c)) {
                write.put("diary_titles", DiaryTitles.load(c));
                needWrite = true;
            }
            if (hasHealth && HealthStore.hasLocal(c)) {
                write.put("health_data", HealthStore.load(c));
                needWrite = true;
            }
            if (hasActDoc && ActDoc.hasLocal(c)) {
                write.put("act_doc", ActDoc.load(c));
                needWrite = true;
            }
        }
        if (hasXinfaPrefs) {
            // 心法总设置合并（只动 xinfa_prefs 一个键）：单独拉这一列；set_at 新者整份胜出
            // （云端改了带新 set_at 就采用）；结果变了先落本地、与云端不同才回写。
            JSONObject remoteXp = null;
            boolean fetched = false;
            try {
                JSONArray xArr = usColumn(c, usCache, usFromCache, "xinfa_prefs");
                fetched = true;
                if (xArr.length() > 0 && !xArr.getJSONObject(0).isNull("xinfa_prefs")) {
                    remoteXp = xArr.getJSONObject(0).optJSONObject("xinfa_prefs");
                }
            } catch (Exception e) {
                android.util.Log.w("SbSync", "fetch xinfa_prefs failed", e);
            }
            if (fetched) {
                Xinfa.seedCloudOn(c); // 旧心法的开关也跟着这一列走（4g）：亲手开关过的先记进来
                JSONObject localXp = XinfaPrefs.load(c);
                JSONObject mergedXp = XinfaPrefs.merge(localXp, remoteXp);
                if (mergedXp != null && !XinfaPrefs.sameAs(mergedXp, localXp)) XinfaPrefs.adopt(c, mergedXp);
                try {
                    Xinfa.applyCloudOn(c);
                } catch (Exception e) {
                    android.util.Log.w("SbSync", "apply xinfa on failed", e);
                }
                if (mergedXp != null && !XinfaPrefs.sameAs(mergedXp, remoteXp)) {
                    write.put("xinfa_prefs", mergedXp);
                    needWrite = true;
                }
            }
        }
        if (hasEndPrefs) {
            // 结束难度全局设置合并（只动 end_prefs 一个键）：单独拉这一列；set_at 新者整份胜出
            JSONObject remoteEp = null;
            boolean fetchedEp = false;
            try {
                JSONArray eArr = usColumn(c, usCache, usFromCache, "end_prefs");
                fetchedEp = true;
                if (eArr.length() > 0 && !eArr.getJSONObject(0).isNull("end_prefs")) {
                    remoteEp = eArr.getJSONObject(0).optJSONObject("end_prefs");
                }
            } catch (Exception e) {
                android.util.Log.w("SbSync", "fetch end_prefs failed", e);
            }
            if (fetchedEp) {
                JSONObject localEp = EndPrefs.load(c);
                JSONObject mergedEp = EndPrefs.merge(localEp, remoteEp);
                if (mergedEp != null && !EndPrefs.sameAs(mergedEp, localEp)) EndPrefs.adopt(c, mergedEp);
                if (mergedEp != null && !EndPrefs.sameAs(mergedEp, remoteEp)) {
                    write.put("end_prefs", mergedEp);
                    needWrite = true;
                }
            }
        }
        if (syncedSettings != null) {
            SettingsSync.putInto(write, updColumn, syncedSettings);
            needWrite = true;
        }
        // 任务软件名单（放在信箱取件之后，刚到手的名单这一轮就传上去）
        if (hasUpd && probeUserStateCol(c, "app_lists")) {
            try {
                JSONObject lists = AppListsSync.merge(c, uid, updColumn);
                if (lists != null) {
                    AppListsSync.putInto(write, updColumn, lists);
                    needWrite = true;
                }
            } catch (Exception e) {
                android.util.Log.w("SbSync", "app list sync failed", e);
            }
        }
        JSONObject pendingTimer = SbTimerSync.pendingJson(c);
        if (pendingTimer != null) {
            write.put("timer_state", pendingTimer);
            needWrite = true;
        }
        if (usCache != null) UserStateCache.save(c, uid, usCache);
        if (needWrite) {
            for (String col : MERGED_DOCS) {
                if (write.has(col)) SyncBase.pending(c, uid, col, write.opt(col));
            }
            JSONArray back;
            if (urow != null && !urowUpdatedAt.isEmpty()) {
                back = Supa.restPatch(c, "user_state?user_id=eq." + uid + "&updated_at=eq."
                        + java.net.URLEncoder.encode(urowUpdatedAt, "UTF-8"), write);
                if (back.length() == 0) return false;
            } else {
                back = Supa.restUpsertOne(c, "user_state", "user_id", write);
            }
            for (String col : MERGED_DOCS) {
                if (write.has(col)) SyncBase.pushed(c, uid, col, write.opt(col));
            }
            AppListsSync.pushed(c, uid, write);
            noteUserStateSeen(c, back);
            if (pendingTimer != null) SbTimerSync.clearPending(c, pendingTimer.optLong("updated_at", 0));
            // 写后看服务端有没有自动更新 updated_at（增量拉取与本机副本的前提）
            noteServerBump(c, urowUpdatedAt, back);
        }
        return true;
    }

    private static void applyRemoteDocs(Context c, JSONObject row) {
        String uid = Supa.userId(c);
        JSONObject rh = row.isNull("habit_data") ? null : row.optJSONObject("habit_data");
        if (rh != null) {
            JSONObject local = HabitData.hasLocal(c) ? HabitData.load(c) : null;
            JSONObject merged = SyncBase.merge(c, uid, "habit_data", local, rh,
                    HabitData::merge, DocMerge.habitCounter(local, rh));
            if (local == null) HabitData.adopt(c, merged);
            else if (!HabitData.contentEquals(merged, local)) HabitData.saveQuiet(c, merged);
            try { HabitReminder.rescheduleAll(c); } catch (Exception ignored) { }
        }
        JSONObject rw = row.isNull("weekly_data") ? null : row.optJSONObject("weekly_data");
        if (rw != null) {
            JSONObject local = WeeklyData.hasLocal(c) ? WeeklyData.load(c) : null;
            JSONObject merged = SyncBase.merge(c, uid, "weekly_data", local, rw, WeeklyData::merge, null);
            if (local == null) WeeklyData.adopt(c, merged);
            else if (!HabitData.contentEquals(merged, local)) WeeklyData.saveQuiet(c, merged);
        }
        JSONObject rt = row.isNull("diary_titles") ? null : row.optJSONObject("diary_titles");
        if (rt != null) {
            JSONObject local = DiaryTitles.hasLocal(c) ? DiaryTitles.load(c) : null;
            JSONObject merged = SyncBase.merge(c, uid, "diary_titles", local, rt, DiaryTitles::merge, null);
            if (local == null) DiaryTitles.adopt(c, merged);
            else if (!HabitData.contentEquals(merged, local)) DiaryTitles.saveQuiet(c, merged);
            WikiLinks.noteDiaryChanged(c);   // 标题变了，已打开的编辑面重渲染显示名
        }
    }

    /** 整份读写、要三方合并的几列。 */
    private static final String[] MERGED_DOCS = {"habit_data", "weekly_data", "diary_titles", "health_data"};

    /** 见过的最新版本时间：比它旧的 Realtime 推送不拿来合整份数据（乱序会把新的合回旧的）。 */
    private static void noteUserStateSeen(Context c, JSONArray rows) {
        JSONObject row = rows == null ? null : rows.optJSONObject(0);
        if (row != null) noteUserStateSeen(c, row.optString("updated_at", ""));
    }

    private static synchronized void noteUserStateSeen(Context c, String iso) {
        long ms = SbMapper.parseIsoMs(iso);
        String k = "us_seen_" + Supa.userId(c);
        if (ms > prefs(c).getLong(k, 0)) prefs(c).edit().putLong(k, ms).apply();
    }

    /**
     * 单独拉的 user_state 列（health_data/act_doc/xinfa_prefs/end_prefs）：本轮用副本时从
     * 副本取，副本里没有就照旧向服务端拉一次并记进副本。返回与原来 restGet 一样的形状
     * （零或一行、只含这一列），调用方的合并代码一字不改。
     */
    private static JSONArray usColumn(Context c, UserStateCache.Entry cache, boolean fromCache,
                                      String col) throws Exception {
        if (cache != null && fromCache && cache.cols.has(col)) {
            JSONArray a = new JSONArray();
            JSONObject row = cache.cols.optJSONObject(col);
            if (row != null) a.put(new JSONObject(row.toString()));
            return a;
        }
        JSONArray a = Supa.restGet(c, "user_state?select=" + col);
        if (cache != null) {
            cache.cols.put(col, a.length() > 0 ? new JSONObject(a.getJSONObject(0).toString())
                    : JSONObject.NULL);
        }
        return a;
    }

    /**
     * 云端补丁（v1.52.0）：把 user_state.cloud_patch 应用到刚合并出的 habit_data 上，
     * 随后走既有路径（变了先落本地、与云端不同才回写），不新增写通道。
     * 背景：HabitData.merge 是定案的本机优先——同 id 习惯定义、同日期日记都以本机为准，
     * 所以从云端直改的习惯 type、往已有日期续写的日记都会被下一次合并覆盖回滚；补丁在
     * 合并之后改 merged，merged 一落本机即成本机新值，此后合并天然保持。
     * 结构：{habit_types:{habitId:type}, diary_appends:[{date,marker,text}],
     *        habit_texts:{habitId:全文}}（habit_texts 为 v1.73.0 第三类）。
     * 幂等：type 是赋值、重复应用无副作用；日记续写以 marker 子串判重，已含则跳过；
     * habit_texts 防冲掉用户手改——同一 habitId 的同一份补丁文本只应用一次：
     * 本地 SharedPreferences 记 habitId→已应用文本的 SHA-256，补丁文本与标记一致
     * 则跳过（用户之后的手改不被冲掉），补丁文本变了（新内容）才再应用一次并
     * 更新标记；本机 remindText 已与补丁文本相同时只补标记、不动数据；本机没有
     * 该习惯则跳过、不新建。这是「本机主动接受补丁」，本机优先口径不变。
     * 任何异常静默跳过（返回原 merged），绝不阻断正常同步；cloud_patch 列只读不写。
     *
     * freshAdopt（issue #32，2026-12-27）：本机没有习惯数据、整份采用云端时为 true（新装、
     * 卸载重装、清数据）。「已应用」标记只存在本机，重装后标记丢了，旧补丁会被当成新补丁
     * 再应用一次，把云端里用户之后改过的新全文盖回补丁里的旧文，随后回写云端，新文就此丢失
     * （用户 2026-12-27 重装后自读全文变回旧版即此路径）。所以整份采用时：云端全文非空、
     * 与补丁不同、且本机没有标记 → 视为补丁早已在别处应用过、用户后来又改过，只补标记、
     * 不动全文。
     */
    private static JSONObject applyCloudPatch(Context c, JSONObject merged, JSONObject patch,
                                              boolean freshAdopt) {
        if (merged == null || patch == null) return merged;
        try {
            JSONObject types = patch.optJSONObject("habit_types");
            if (types != null && types.length() > 0) {
                JSONArray habits = merged.optJSONArray("habits");
                if (habits != null) {
                    for (int i = 0; i < habits.length(); i++) {
                        JSONObject h = habits.optJSONObject(i);
                        if (h == null) continue;
                        String want = types.optString(h.optString("id", ""), "");
                        if (!want.isEmpty() && !want.equals(h.optString("type", ""))) {
                            h.put("type", want); // 只改 type 一个字段，其余（名/目标/全文等）一律不动
                        }
                    }
                }
            }
            JSONArray appends = patch.optJSONArray("diary_appends");
            if (appends != null && appends.length() > 0) {
                JSONObject diary = merged.optJSONObject("diary");
                for (int i = 0; i < appends.length(); i++) {
                    JSONObject a = appends.optJSONObject(i);
                    if (a == null) continue;
                    String date = a.optString("date", "");
                    String text = a.optString("text", "");
                    if (date.isEmpty() || text.isEmpty()) continue;
                    if (diary == null) { diary = new JSONObject(); merged.put("diary", diary); }
                    String cur = diary.optString(date, "");
                    String marker = a.optString("marker", "");
                    boolean already = marker.isEmpty() ? cur.contains(text) : cur.contains(marker);
                    if (already) continue;
                    diary.put(date, cur.isEmpty() ? text : cur + "\n\n" + text);
                }
            }
            JSONObject texts = patch.optJSONObject("habit_texts");
            if (texts != null && texts.length() > 0) {
                JSONArray habitsArr = merged.optJSONArray("habits");
                if (habitsArr != null) {
                    for (int i = 0; i < habitsArr.length(); i++) {
                        JSONObject h = habitsArr.optJSONObject(i);
                        if (h == null) continue;
                        String hid = h.optString("id", "");
                        if (hid.isEmpty() || !texts.has(hid) || texts.isNull(hid)) continue;
                        String want = texts.optString(hid, "");
                        String wantHash = textHash(want);
                        if (want.equals(h.optString("remindText", ""))) {
                            // 本机已是这份文本：只补已应用标记，不动数据
                            if (!wantHash.equals(appliedTextHash(c, hid))) {
                                saveAppliedTextHash(c, hid, wantHash);
                            }
                            continue;
                        }
                        // 这份补丁文本已经应用过一次：用户之后的手改不许再被它冲掉
                        if (wantHash.equals(appliedTextHash(c, hid))) continue;
                        // 重装后整份采用云端：标记丢了也不许拿旧补丁盖掉云端里更新过的全文
                        if (freshAdopt && appliedTextHash(c, hid).isEmpty()
                                && !h.optString("remindText", "").trim().isEmpty()) {
                            saveAppliedTextHash(c, hid, wantHash);
                            continue;
                        }
                        h.put("remindText", want); // 只改 remindText 一个字段，其余一律不动
                        saveAppliedTextHash(c, hid, wantHash);
                    }
                }
            }
        } catch (Exception ignored) { }
        return merged;
    }

    // habit_texts 已应用标记（v1.73.0）：SharedPreferences 存 habitId→已应用补丁文本的哈希
    private static final String PREF_PATCH_APPLIED = "cloud_patch_applied";

    private static String textHash(String s) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "h" + s.hashCode() + ":" + s.length();
        }
    }

    private static String appliedTextHash(Context c, String habitId) {
        return c.getSharedPreferences(PREF_PATCH_APPLIED, Context.MODE_PRIVATE)
                .getString("habit_text_" + habitId, "");
    }

    private static void saveAppliedTextHash(Context c, String habitId, String hash) {
        c.getSharedPreferences(PREF_PATCH_APPLIED, Context.MODE_PRIVATE)
                .edit().putString("habit_text_" + habitId, hash).apply();
    }

    /** Realtime 推来的 user_state 行：缓存 schedule/gcal、合并守卫事件、应用计时状态。不在这里回写。 */
    public static void applyRemoteUserState(Context c, JSONObject row) {
        try {
            if (!row.isNull("schedule")) {
                JSONObject sch = row.optJSONObject("schedule");
                if (sch != null) SyncManager.cacheSchedule(c, sch);
            }
            if (!row.isNull("gcal")) {
                JSONObject g = row.optJSONObject("gcal");
                if (g != null) SyncManager.cacheGcal(c, g);
            }
            if (!row.isNull("guard_events")) {
                GuardEvents.merge(c, row.optJSONArray("guard_events"));
            }
            // 设置跟账号走：先落别的手机改过的新值；回写留给全量同步
            if (!row.isNull("update_prefs")) {
                SettingsSync.merge(c, Supa.userId(c), row.optJSONObject("update_prefs"));
            }
            // 用户纪律（v1.24.3）：推来时按 id 并集合并进本地（墓碑不复活），不在这里回写；
            // 列不存在时行里没有这个键，自然不碰
            if (!row.isNull("guard_rules")) {
                GuardRules.merge(c, row.optJSONArray("guard_rules"));
            }
            // 软件名单自 v1.84.0 起只存本地：Realtime 推来的行里即使带 app_lists
            // 也不再合并（名单改走 app_list_request 信箱，在全量同步时取件）
            // AI 建议（v1.85.0）：云端写、App 只读——推来什么就 adopt 什么，
            // 不在这里回写（与全量同步同一口径）
            if (!row.isNull("today_advice")) {
                JSONObject ra = row.optJSONObject("today_advice");
                if (ra != null) TodayAdvice.adopt(c, ra);
            }
            if (!row.isNull("self_checks")) {
                SelfChecks.merge(c, row.optJSONArray("self_checks"));
            }
            // 立志：本机还没写过时才采用云端推来的值（与全量同步同一口径），不在这里回写
            String remoteAsp = Aspiration.fromCloudRow(row);
            if (!remoteAsp.isEmpty() && !Aspiration.hasLocal(c)) {
                Aspiration.setLocal(c, remoteAsp);
            }
            // 空档催促设置：本机从未存过时才采用云端推来的值（同口径），不在这里回写
            if (!row.isNull("idle_nag") && !IdleNag.hasLocal(c)) {
                JSONObject rn = row.optJSONObject("idle_nag");
                if (rn != null) {
                    IdleNag.adoptCloud(c, rn);
                    IdleAlarm.reevaluate(c);
                    EndNag.reevaluate(c);
                }
            }
            // 提示页重弹间隔（v1.26.3）：本机从未存过时才采用云端推来的值（与 idle_nag 同口径），不在这里回写；
            // 各重弹链排下一拍时现读本值，故采用后下一拍起即按新间隔走
            if (!row.isNull("prompt_repop") && !PromptRepop.hasLocal(c)) {
                JSONObject rp = row.optJSONObject("prompt_repop");
                if (rp != null) PromptRepop.adoptCloud(c, rp);
            }
            // 更新下载网络（v1.27.0）：本机从未存过时才采用云端推来的值（与 prompt_repop 同口径），不在这里回写
            // 测试者模式同在这一列，按改动时间采用
            if (!row.isNull("update_prefs")) {
                JSONObject ru = row.optJSONObject("update_prefs");
                if (ru != null) {
                    if (!UpdatePrefs.hasLocal(c)) UpdatePrefs.adoptCloud(c, ru);
                    ScreenGuardPrefs.mergeDiagMode(c, ru);
                }
            }
            // 习惯显示口径（v1.28.0）：本机从未存过时才采用云端推来的值（与 update_prefs 同口径），不在这里回写；
            // 习惯页每次 refresh 现读本值，采用后下次进习惯页即按新口径显示
            if (!row.isNull("habit_display") && !HabitDisplay.hasLocal(c)) {
                JSONObject rd = row.optJSONObject("habit_display");
                if (rd != null) HabitDisplay.adoptCloud(c, rd);
            }
            // 黄图问责设置（v1.28.0）：本机从未存过时才采用云端推来的值（与 habit_display 同口径），不在这里回写
            if (!row.isNull("accountability") && !Accountability.hasLocal(c)) {
                JSONObject ra = row.optJSONObject("accountability");
                if (ra != null) Accountability.adoptCloud(c, ra);
            }
            // 今天安排时段（v1.28.0 feature 9）：本机从未存过时才采用云端推来的值（与 accountability 同口径），不在这里回写
            if (!row.isNull("day_avail") && !DayAvail.hasLocal(c)) {
                JSONObject rda = row.optJSONObject("day_avail");
                if (rda != null) DayAvail.adoptCloud(c, rda);
            }
            // 整份读写的几样（习惯、每周目标、日记标题）：三方合并进本地，不在这里回写；
            // 比已经见过的版本还旧的推送不拿来合
            long rowMs = SbMapper.parseIsoMs(row.optString("updated_at", ""));
            if (rowMs >= prefs(c).getLong("us_seen_" + Supa.userId(c), 0)) {
                applyRemoteDocs(c, row);
                noteUserStateSeen(c, row.optString("updated_at", ""));
            }
            if (!row.isNull("timer_state")) {
                SbTimerSync.onRemoteState(c, row.optJSONObject("timer_state"));
            }
        } catch (Exception ignored) { }
    }

    /**
     * 日历页拖拽改时间（Supabase 模式下的 schedule 唯一写入口，纪律与桥时代一致）：
     * 读云端最新 user_state → 只改命中的那个块（taskId＋oldStart 双中）→ upsert → 回读校验。
     * 返回 null 表示成功，否则是可读的失败原因。
     */
    public static String updateScheduleBlock(Context c, String taskId, String oldStart,
                                             String newStart, String newEnd) {
        if (!Supa.isLoggedIn(c)) return "未登录 Supabase，无法保存新时间";
        try {
            JSONArray us = Supa.restGet(c, SCHEDULE_URL);
            if (us.length() == 0) return "云端还没有日程";
            JSONObject sch = us.getJSONObject(0).optJSONObject("schedule");
            if (sch == null) return "云端现在没有日程";
            if (!TaskItem.today().equals(sch.optString("date", ""))) return "云端日程不是今天的，先在日历页点「AI 重排」排一版今天的";
            JSONArray blocks = sch.optJSONArray("blocks");
            if (blocks == null) return "日程里没有时段块";
            boolean hit = false;
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject o = blocks.optJSONObject(i);
                if (o == null) continue;
                if (taskId.equals(o.optString("taskId", ""))
                        && oldStart.equals(o.optString("start", ""))) {
                    o.put("start", newStart);
                    o.put("end", newEnd);
                    o.put("manual", true); // v1.27.0：用户亲手拖定的块，快速重排绕开（「拖过的块固定」）
                    hit = true;
                    break;
                }
            }
            if (!hit) return "那个时段在云端已经变了，页面刷新后请重新拖一次";
            sch.put("updatedAtMs", System.currentTimeMillis());
            sch.put("updatedBy", "KnowDo App（用户在日历页拖拽）");
            SyncManager.cacheSchedule(c, sch);
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("schedule", sch);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            // 回读校验
            JSONArray chk = Supa.restGet(c, SCHEDULE_URL);
            boolean ok = false;
            if (chk.length() > 0) {
                JSONObject s2 = chk.getJSONObject(0).optJSONObject("schedule");
                JSONArray cb = s2 == null ? null : s2.optJSONArray("blocks");
                if (cb != null) for (int i = 0; i < cb.length(); i++) {
                    JSONObject o = cb.optJSONObject(i);
                    if (o == null) continue;
                    if (taskId.equals(o.optString("taskId", ""))
                            && newStart.equals(o.optString("start", ""))
                            && newEnd.equals(o.optString("end", ""))) { ok = true; break; }
                }
            }
            return ok ? null : "已写回但回读没看到新时间，请刷新页面确认";
        } catch (Supa.Err e) {
            if (e.network) return "离线，暂时存不了新时间，联网后再拖一次";
            return "保存新时间失败（" + e.status + "）";
        } catch (Exception e) {
            return "保存新时间失败：" + e.getMessage();
        }
    }

    /**
     * 「跳过今天」删块（v1.79.0）：把某任务今日在云端日程里的块全部摘掉。
     * 纪律与 updateScheduleBlock 一致：读云端最新 schedule → 只摘这个任务的块
     * （不整表覆盖别人的改动）→ 写回本地缓存 → upsert → 回读校验。后台线程
     * 调用；返回 null＝成功、或本来就没有它的块，否则是可读的失败原因。
     */
    public static String removeTaskBlocksToday(Context c, String taskId, String updatedBy) {
        if (!Supa.isLoggedIn(c)) return "未登录 Supabase，删块未上云";
        try {
            JSONArray us = Supa.restGet(c, SCHEDULE_URL);
            if (us.length() == 0) return null;
            JSONObject sch = us.getJSONObject(0).optJSONObject("schedule");
            if (sch == null) return null;
            if (!TaskItem.today().equals(sch.optString("date", ""))) return null;
            JSONArray blocks = sch.optJSONArray("blocks");
            if (blocks == null) return null;
            JSONArray kept = new JSONArray();
            boolean hit = false;
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject o = blocks.optJSONObject(i);
                if (o == null) continue;
                if (taskId.equals(o.optString("taskId", ""))) { hit = true; continue; }
                kept.put(o);
            }
            if (!hit) return null;
            sch.put("blocks", kept);
            sch.put("updatedAtMs", System.currentTimeMillis());
            sch.put("updatedBy", updatedBy);
            SyncManager.cacheSchedule(c, sch);
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("schedule", sch);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            JSONArray chk = Supa.restGet(c, SCHEDULE_URL);
            if (chk.length() > 0) {
                JSONObject s2 = chk.getJSONObject(0).optJSONObject("schedule");
                JSONArray cb = s2 == null ? null : s2.optJSONArray("blocks");
                if (cb != null) for (int i = 0; i < cb.length(); i++) {
                    JSONObject o = cb.optJSONObject(i);
                    if (o != null && taskId.equals(o.optString("taskId", ""))) {
                        return "已写回但回读还看到这个任务的块";
                    }
                }
            }
            return null;
        } catch (Supa.Err e) {
            if (e.network) return "离线，日程块还没删掉";
            return "删日程块失败（" + e.status + "）";
        } catch (Exception e) {
            return "删日程块失败：" + e.getMessage();
        }
    }

    /**
     * 不属于当天的自动块清理（issue #30 存量清理）：云端 schedule 里自动排进去、但按
     * TodayScope.schedulableOn 不属于那一天的块（截止在未来的一次性任务、那天不出现的
     * 每周任务、无截止的非必做）摘掉。用户亲手拖定的、已完成的、计时中的块保留。
     * 纪律与 removeTaskBlocksToday 一致：读云端最新 schedule → 只摘命中的块（只写
     * schedule 一列）→ 写回本地缓存 → 回读校验。后台线程调用；返回 null＝成功或本来
     * 就干净，否则是可读的失败原因（调用方负责留痕，不许静默）。
     */
    public static String purgeNotTodayBlocks(Context c, TaskStore store, String updatedBy) {
        if (!Supa.isLoggedIn(c)) return null; // 未登录只有本地缓存，本地那份调用方已清
        try {
            JSONArray us = Supa.restGet(c, "user_state?select=schedule");
            if (us.length() == 0) return null;
            JSONObject sch = us.getJSONObject(0).optJSONObject("schedule");
            String runningId = TimerState.isRunning(c) ? TimerState.taskId(c) : null;
            JSONObject cleaned = TodayScope.purgeNotOnDay(sch, tasksById(store), runningId);
            if (cleaned == null) return null;
            cleaned.put("updatedAtMs", System.currentTimeMillis());
            cleaned.put("updatedBy", updatedBy);
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("schedule", cleaned);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            SyncManager.cacheSchedule(c, cleaned);
            JSONArray chk = Supa.restGet(c, "user_state?select=schedule");
            JSONObject s2 = chk.length() > 0 ? chk.getJSONObject(0).optJSONObject("schedule") : null;
            JSONArray cb = s2 == null ? null : s2.optJSONArray("blocks");
            JSONArray want = cleaned.optJSONArray("blocks");
            if (cb == null || want == null || cb.length() != want.length()) {
                return "已写回但回读块数对不上";
            }
            return null;
        } catch (Supa.Err e) {
            if (e.network) return "离线，云端日程里的非今天块还没清";
            return "清理云端日程失败（" + e.status + "）";
        } catch (Exception e) {
            return "清理云端日程失败：" + e.getMessage();
        }
    }

    /** 本地日程缓存的同口径清理（同步执行，不发网络）；有块被摘返回 true。 */
    public static boolean purgeNotTodayBlocksLocal(Context c, TaskStore store) {
        try {
            String runningId = TimerState.isRunning(c) ? TimerState.taskId(c) : null;
            JSONObject cleaned = TodayScope.purgeNotOnDay(SyncManager.latestSchedule(c),
                    tasksById(store), runningId);
            if (cleaned == null) return false;
            cleaned.put("updatedAtMs", System.currentTimeMillis());
            cleaned.put("updatedBy", "KnowDo App（清理非今天的自动块）");
            SyncManager.cacheSchedule(c, cleaned);
            return true;
        } catch (Exception e) {
            ErrorReporter.report(c, Strings.en() ? "Schedule cleanup" : "日程清理", 0,
                    ErrorReporter.summarize(e));
            return false;
        }
    }

    private static java.util.Map<String, TaskItem> tasksById(TaskStore store) {
        java.util.Map<String, TaskItem> m = new java.util.HashMap<>();
        if (store != null) for (TaskItem t : store.tasks) if (t.id != null) m.put(t.id, t);
        return m;
    }

    /**
     * 日历页把任务拖进日历（Supabase 模式下的 schedule 唯一写入口之二，纪律与桥时代一致）：
     * 读云端最新 user_state → 只往 blocks 加这一块 → upsert → 回读校验。
     * 云端还没有今天的日程时，就地为今天新建一份只含这一块的日程（拖入即是给今天排）。
     * 返回 null 表示成功，否则是可读的失败原因。
     */
    public static String addScheduleBlock(Context c, String taskId, String newStart, String newEnd) {
        if (!Supa.isLoggedIn(c)) return "未登录 Supabase，无法保存计划块";
        try {
            JSONArray us = Supa.restGet(c, SCHEDULE_URL);
            JSONObject sch = null;
            if (us.length() > 0) sch = us.getJSONObject(0).optJSONObject("schedule");
            if (sch == null || !TaskItem.today().equals(sch.optString("date", ""))) {
                sch = new JSONObject();
                sch.put("date", TaskItem.today());
                sch.put("blocks", new JSONArray());
            }
            JSONArray blocks = sch.optJSONArray("blocks");
            if (blocks == null) { blocks = new JSONArray(); sch.put("blocks", blocks); }
            JSONObject nb = new JSONObject();
            nb.put("taskId", taskId);
            nb.put("start", newStart);
            nb.put("end", newEnd);
            nb.put("manual", true); // v1.27.0：用户亲手拖进日历定的块，同 updateScheduleBlock 口径
            blocks.put(nb);
            sch.put("updatedAtMs", System.currentTimeMillis());
            sch.put("updatedBy", "KnowDo App（用户把任务拖进日历）");
            SyncManager.cacheSchedule(c, sch);
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("schedule", sch);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            // 回读校验：新块确实已在云端
            JSONArray chk = Supa.restGet(c, SCHEDULE_URL);
            boolean ok = false;
            if (chk.length() > 0) {
                JSONObject s2 = chk.getJSONObject(0).optJSONObject("schedule");
                JSONArray cb = s2 == null ? null : s2.optJSONArray("blocks");
                if (cb != null) for (int i = 0; i < cb.length(); i++) {
                    JSONObject o = cb.optJSONObject(i);
                    if (o == null) continue;
                    if (taskId.equals(o.optString("taskId", ""))
                            && newStart.equals(o.optString("start", ""))
                            && newEnd.equals(o.optString("end", ""))) { ok = true; break; }
                }
            }
            return ok ? null : "已写回但回读没看到新块，请刷新页面确认";
        } catch (Supa.Err e) {
            if (e.network) return "离线，暂时存不了计划块，联网后再拖一次";
            return "保存计划块失败（" + e.status + "）";
        } catch (Exception e) {
            return "保存计划块失败：" + e.getMessage();
        }
    }

    /**
     * 本地自动排程落盘（Supabase 模式，写入口之三的云端实现，纪律与桥模式一致）：
     * 先读云端最新 user_state.schedule 当底 → 只往空档加新块 → upsert → 更新本地缓存。
     * 未登录/网络失败时只按本地缓存算计划、written=false，不落盘，等下一次触发再试。
     */
    public static LocalAutoScheduler.Plan autoFillSchedule(
            Context c, List<LocalAutoScheduler.Candidate> cands, String updatedBy) {
        String today = TaskItem.today();
        int nowMin = DayAccount.nowMinutes();
        String logicToday = Rollover.logicalToday(c);
        // 凌晨换日缝（2026-12-28）：逻辑日还没换（默认 4 点前）不往日历上新一天的日程里自动排
        if (TodayScope.beforeDayStart(today, logicToday)) return new LocalAutoScheduler.Plan();
        // v1.28.0 feature 9 硬约束：锁时段与睡眠段必须避开（本地缓存口径，离线也算数）
        List<int[]> blocked = DayAvail.blockedWall(c, logicToday);
        LocalAutoScheduler.Plan fallback = LocalAutoScheduler.plan(cands,
                LocalAutoScheduler.blocksOf(SyncManager.latestSchedule(c), today), nowMin,
                logicToday, blocked);
        if (!Supa.isLoggedIn(c)) return fallback;
        try {
            JSONArray us = Supa.restGet(c, SCHEDULE_URL);
            JSONObject sch = us.length() > 0 ? us.getJSONObject(0).optJSONObject("schedule") : null;
            List<LocalAutoScheduler.Block> base = LocalAutoScheduler.blocksOf(sch, today);
            LocalAutoScheduler.Plan plan = LocalAutoScheduler.plan(cands, base, nowMin,
                    logicToday, blocked);
            if (plan.additions.isEmpty()) return plan;
            List<LocalAutoScheduler.Block> merged = new ArrayList<>(base);
            merged.addAll(plan.additions);
            JSONObject nsch = LocalAutoScheduler.scheduleJson(today, merged);
            nsch.put("updatedAtMs", System.currentTimeMillis());
            nsch.put("updatedBy", updatedBy);
            SyncManager.cacheSchedule(c, nsch);
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("schedule", nsch);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            plan.written = true;
            return plan;
        } catch (Exception e) {
            // 写回失败静默回落本地计划的口径不变；测试者模式下亮出原因（v1.24.1）
            ErrorReporter.report(c, Strings.en() ? "Auto-schedule" : "自动排程",
                    e instanceof Supa.Err ? ((Supa.Err) e).status : 0,
                    ErrorReporter.summarize(e));
            return fallback;
        }
    }

    /**
     * 聊天排程提案卡点「应用」落盘（Supabase 模式，写入口之四的云端实现）：
     * 读云端最新 schedule → mergeProposal 合并（已过去/已完成的块保留，其余按卡落盘）
     * → upsert → 回读校验块数。返回 null 表示成功，否则是可读的失败原因。
     */
    public static String applyScheduleProposal(Context c, TaskStore store,
                                               List<LocalAutoScheduler.Block> cardBlocks,
                                               String updatedBy) {
        if (!Supa.isLoggedIn(c)) return "未登录 Supabase，无法保存排程";
        String today = TaskItem.today();
        try {
            JSONArray us = Supa.restGet(c, SCHEDULE_URL);
            JSONObject sch = us.length() > 0 ? us.getJSONObject(0).optJSONObject("schedule") : null;
            List<LocalAutoScheduler.Block> base = LocalAutoScheduler.blocksOf(sch, today);
            List<LocalAutoScheduler.Block> merged = LocalAutoScheduler.mergeProposal(
                    base, cardBlocks, store, DayAccount.nowMinutes());
            JSONObject nsch = LocalAutoScheduler.scheduleJson(today, merged);
            nsch.put("updatedAtMs", System.currentTimeMillis());
            nsch.put("updatedBy", updatedBy);
            SyncManager.cacheSchedule(c, nsch);
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("schedule", nsch);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            JSONArray chk = Supa.restGet(c, SCHEDULE_URL);
            List<LocalAutoScheduler.Block> got = chk.length() > 0
                    ? LocalAutoScheduler.blocksOf(chk.getJSONObject(0).optJSONObject("schedule"), today)
                    : new ArrayList<>();
            return got.size() == merged.size() ? null : "已写回但回读块数对不上，请刷新日历确认";
        } catch (Supa.Err e) {
            if (e.network) return "离线，暂时存不了排程，联网后再点一次应用";
            return "保存排程失败（" + e.status + "）";
        } catch (Exception e) {
            return "保存排程失败：" + e.getMessage();
        }
    }

    /**
     * 快速重排落盘（v1.27.0，纯算法、点下立即生效）：读云端最新 schedule 为底 →
     * LocalAutoScheduler.computeReschedule 算锁定块＋重排 → 整表写回 → 回读校验。
     * 生效前的 schedule 原文放在 outcome.previousSchedule 里，调用方（日历页）
     * 存为撤销快照。后台线程调用；outcome.error 非 null 即失败原因。
     */
    public static LocalAutoScheduler.RescheduleOutcome applyQuickReschedule(
            Context c, TaskStore store, String updatedBy) {
        LocalAutoScheduler.RescheduleOutcome o = new LocalAutoScheduler.RescheduleOutcome();
        if (!Supa.isLoggedIn(c)) {
            o.error = "未登录 Supabase，无法保存排程";
            return o;
        }
        String today = TaskItem.today();
        if (TodayScope.beforeDayStart(today, Rollover.logicalToday(c))) {
            // 凌晨换日缝：逻辑日还没换，重排会把昨天的任务排进日历上新一天的日程
            o.error = Strings.en() ? "It still counts as yesterday until the new day starts; try again then"
                    : "新的一天还没开始（还算昨天），到点后再重排";
            return o;
        }
        try {
            JSONArray us = Supa.restGet(c, SCHEDULE_URL);
            JSONObject sch = us.length() > 0 ? us.getJSONObject(0).optJSONObject("schedule") : null;
            o.previousSchedule = sch;
            List<LocalAutoScheduler.Block> base = LocalAutoScheduler.blocksOf(sch, today);
            String runningId = TimerState.isRunning(c) ? TimerState.taskId(c) : null;
            String logicTodayQ = Rollover.logicalToday(c);
            LocalAutoScheduler.RescheduleOutcome calc = LocalAutoScheduler.computeReschedule(
                    LocalAutoScheduler.snapshot(store, logicTodayQ), base, DayAccount.nowMinutes(),
                    logicTodayQ, runningId, DayAvail.blockedWall(c, logicTodayQ));
            o.locked.addAll(calc.locked);
            o.additions.addAll(calc.additions);
            o.overflow.addAll(calc.overflow);
            List<LocalAutoScheduler.Block> merged = o.merged();
            JSONObject nsch = LocalAutoScheduler.scheduleJson(today, merged);
            nsch.put("updatedAtMs", System.currentTimeMillis());
            nsch.put("updatedBy", updatedBy);
            SyncManager.cacheSchedule(c, nsch);
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("schedule", nsch);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            JSONArray chk = Supa.restGet(c, SCHEDULE_URL);
            List<LocalAutoScheduler.Block> got = chk.length() > 0
                    ? LocalAutoScheduler.blocksOf(chk.getJSONObject(0).optJSONObject("schedule"), today)
                    : new ArrayList<>();
            if (got.size() != merged.size()) {
                o.error = "已写回但回读块数对不上，请刷新日历确认";
            }
            return o;
        } catch (Supa.Err e) {
            o.error = e.network ? "离线，暂时存不了排程，联网后再点一次" : "保存排程失败（" + e.status + "）";
            return o;
        } catch (Exception e) {
            o.error = "保存排程失败：" + e.getMessage();
            return o;
        }
    }

    /**
     * 撤销快速重排：把快照的 schedule 原样写回（只换 updatedAtMs/updatedBy）。
     * 后台线程调用；null＝成功。
     */
    public static String restoreScheduleSnapshot(Context c, JSONObject snapshot, String updatedBy) {
        if (!Supa.isLoggedIn(c)) return "未登录 Supabase，无法恢复排程";
        try {
            JSONObject sch = new JSONObject(snapshot.toString());
            sch.put("updatedAtMs", System.currentTimeMillis());
            sch.put("updatedBy", updatedBy);
            SyncManager.cacheSchedule(c, sch);
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("schedule", sch);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            return null;
        } catch (Supa.Err e) {
            if (e.network) return "离线，暂时恢复不了，联网后再点一次撤销";
            return "恢复排程失败（" + e.status + "）";
        } catch (Exception e) {
            return "恢复排程失败：" + e.getMessage();
        }
    }

    // ---------------- Realtime 单行合并 ----------------
    /** Realtime 推来的 tasks 行变更：按同一合并纪律并入本地。返回本地是否发生变化。 */
    public static boolean applyRemoteTaskRow(Context c, JSONObject row, String type) {
        try {
            TaskStore store = new TaskStore(c);
            synchronized (STORE_LOCK) {
                if ("DELETE".equals(type)) {
                    String id = row.optString("id", "");
                    TaskItem t = store.byId(id);
                    if (t != null && !t.deleted) {
                        t.deleted = true;
                        t.touch();
                        store.save();
                        return true;
                    }
                    return false;
                }
                TaskItem local = store.byId(row.optString("id", ""));
                TaskItem remote = SbMapper.fromRow(row, local);
                TaskItem both = local == null ? null : SyncBase.mergeTask(
                        SyncBase.taskBases(c, Supa.userId(c)).optJSONObject(local.id), local, remote);
                if (local == null) {
                    store.tasks.add(remote);
                } else if (both != null) {
                    // 两边都改过：逐项合，比两边都新，下次同步推上去
                    mergeAiFields(both, local, remote, loadNoteBase(c).get(local.id));
                    store.tasks.set(store.tasks.indexOf(local), both);
                    store.save();
                    SyncBase.putTaskBases(c, Supa.userId(c), java.util.Collections.singletonList(remote));
                    Map<String, String> nbm = loadNoteBase(c);
                    nbm.put(remote.id, nz(row.optString("note", "")));
                    saveNoteBase(c, nbm);
                    AlarmScheduler.rescheduleAll(c, store);
                    return true;
                } else if (remote.updatedAtMs >= local.updatedAtMs) {
                    // 待确认写守卫（v1.14.0）：本地 updatedAtMs 比已知云端签名新＝有一笔本地
                    // 改动还没被云端确认；此时到达的远端行若并不比本地新（同戳回声/旧快照），
                    // 不许替换本地——本地时钟与服务端时钟混比时同戳回滚正是「完成被弹回」的帮凶。
                    Map<String, Long> sig0 = loadSig(c);
                    Long s0 = sig0.get(local.id);
                    if (s0 != null && local.updatedAtMs > s0 && remote.updatedAtMs <= local.updatedAtMs) {
                        return false;
                    }
                    // F5（v1.74.0）：整行替换前先做字段级合并——云端刚推进的
                    // ai_state 与追加的 note 结果段不得被本地旧值冲回，本地对
                    // note 的未同步追加也不得被整行替换吞掉（与全量同步同口径）
                    Map<String, String> nb0 = loadNoteBase(c);
                    mergeAiFields(remote, local, remote, nb0.get(local.id));
                    store.tasks.set(store.tasks.indexOf(local), remote);
                } else {
                    return false;
                }
                store.save();
                SyncBase.putTaskBases(c, Supa.userId(c), java.util.Collections.singletonList(remote));
                Map<String, Long> sig = loadSig(c);
                sig.put(remote.id, remote.updatedAtMs);
                saveSig(c, sig);
                // note 基线跟上这行已落地的云端原文（合并增量靠前缀规则在本地存活）
                Map<String, String> nb = loadNoteBase(c);
                nb.put(remote.id, nz(row.optString("note", "")));
                saveNoteBase(c, nb);
            }
            // 远端可能刚改了某任务的闹钟：按合并后的本地状态重排一次
            AlarmScheduler.rescheduleAll(c, store);
            if (remoteAutoStart(row)) handleAutoStart(c, new TaskStore(c));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean remoteAutoStart(JSONObject row) {
        return row.optBoolean("auto_start", false);
    }

    // ---------------- autoStart 消费（与 SyncService 桥时代同一语义） ----------------
    public static void handleAutoStart(Context c, TaskStore store) {
        // v1.16.1 定案：远程触发的开始也是直接切换——有任务在计时就直接切过去
        // （原任务停表落盘、不进暂停态），不再「等空闲轮次」把标记晾着。
        boolean hasExtra = prefs(c).getBoolean("has_extra", false);
        boolean hasAlarm = prefs(c).getBoolean("has_alarm", false);
        boolean hasSub = prefs(c).getBoolean("has_subtasks", false);
        boolean hasAlarmMode = prefs(c).getBoolean("has_alarm_mode", false);
        for (TaskItem t : store.tasks) {
            if (t.deleted || !t.autoStart) continue;
            if (t.isAi()) {
                // 给 AI 做的任务永不计时（v1.74.0）：云端误置 auto_start 时只清标记、
                // 回写收工，绝不进 startTimer——与其它入口的不可开始口径一致
                SyncManager.markAutoStartHandled(c, t.id);
                t.autoStart = false;
                t.touch();
                store.save();
                pushOneQuiet(c, store, t, hasExtra, hasAlarm, hasSub);
                continue;
            }
            if (SyncManager.autoStartHandled(c, t.id)) {
                // 已处理过但云端标记还在（另一端可能写回旧版）：清掉防反复
                t.autoStart = false;
                t.touch();
                store.save();
                pushOneQuiet(c, store, t, hasExtra, hasAlarm, hasSub);
                continue;
            }
            SyncManager.markAutoStartHandled(c, t.id);
            t.autoStart = false;
            t.touch();
            store.save();
            TimerService.startTimer(c, Math.max(1, t.durationMinutes) * 60, t.id, t.title);
            TimerState.logEvent(c, "Supabase 同步：自动开始计时[" + t.title + "] " + t.durationMinutes + " 分钟");
            pushOneQuiet(c, store, t, hasExtra, hasAlarm, hasSub); // 立刻把清掉的标记回写云端，防另一端重复启动
            break; // 一次只启动一个
        }
    }

    private static void pushOneQuiet(Context c, TaskStore store, TaskItem t,
                                     boolean hasExtra, boolean hasAlarm, boolean hasSub) {
        // v1.14.0 起统一走定向校验写（原实现同样有「拿旧快照 adopt+save 盖盘」的隐患）
        pushOneVerified(c, store, t.id);
    }

    /**
     * 定向单条校验写（v1.14.0，完成弹回 bug 的主修法）——只能在后台线程调用：
     * 锁内重读磁盘拿该任务的最新本地状态 → 先读云端最新行 → 按内容（status/done_dates/
     * auto_start）判断：云端已一致就只对齐签名收工；不一致就整行 upsert（本地这份是
     * 刚从磁盘重读的最新版，不会盖掉别人的新改动）→ 回读校验 status/done_dates，
     * 对不上重写一次（自愈）；两次都不过就留给下轮全量同步兜底。
     * 时间戳是手机时钟与服务器时钟混比、不可靠，所以「要不要推」按内容定，不按时间定。
     * v1.74.0（F5）：upsert 前先与云端最新行做字段级合并（mergeAiFields）——
     * 一致性判断与回读校验的字段集同步扩到 ai_state/note，云端巡查的推进不被整行盖回。
     */
    public static void pushOneVerified(Context c, TaskStore store, String taskId) {
        if (!Supa.isLoggedIn(c) || taskId == null) return;
        boolean hasExtra = prefs(c).getBoolean("has_extra", false);
        boolean hasAlarm = prefs(c).getBoolean("has_alarm", false);
        boolean hasSub = prefs(c).getBoolean("has_subtasks", false);
        boolean hasAlarmMode = prefs(c).getBoolean("has_alarm_mode", false);
        boolean hasAi = prefs(c).getBoolean("has_ai_cols", false);
        boolean hasSkip = prefs(c).getBoolean("has_skip_col", false);
        boolean hasWeekdays = prefs(c).getBoolean("has_repeat_weekdays", false);
        boolean hasDescription = prefs(c).getBoolean("has_description", false);
        boolean hasEndTier = prefs(c).getBoolean("has_end_tier", false);
        boolean hasNoGuard = prefs(c).getBoolean("has_no_guard", false);
        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                TaskItem local;
                synchronized (STORE_LOCK) {
                    store.load();
                    local = store.byId(taskId);
                }
                if (local == null) return;
                JSONArray rows = Supa.restGet(c, "tasks?select=*&id=eq." + taskId);
                if (rows.length() > 0) {
                    // 另一台刚改过这个任务（比如改了名字）：先逐项合进本机，再整行推
                    TaskItem both = SyncBase.mergeTask(
                            SyncBase.taskBases(c, Supa.userId(c)).optJSONObject(taskId),
                            local, SbMapper.fromRow(rows.getJSONObject(0), local));
                    if (both != null) {
                        synchronized (STORE_LOCK) {
                            store.load();
                            TaskItem cur = store.byId(taskId);
                            if (cur != null) {
                                store.tasks.set(store.tasks.indexOf(cur), both);
                                store.save();
                                local = both;
                            }
                        }
                    }
                    TaskItem remote = SbMapper.fromRow(rows.getJSONObject(0), null);
                    // F5（v1.74.0）：整行 upsert 之前先把云端最新行与本地做字段级
                    // 合并再落盘——本地这次只想推 status/done_dates，云端巡查刚
                    // 推进的 ai_state 与追加的 note 结果段不得被本地旧行盖掉；
                    // 合并结果写回本地后，upsert 的就是收敛后的行
                    if (remote != null) {
                        Map<String, String> nb1 = loadNoteBase(c);
                        String beforeNote = nz(local.note);
                        String beforeState = local.aiState;
                        mergeAiFields(local, local, remote, nb1.get(taskId));
                        if (!nz(local.note).equals(beforeNote)
                                || !eqStr(local.aiState, beforeState)) {
                            synchronized (STORE_LOCK) {
                                store.load();
                                TaskItem cur = store.byId(taskId);
                                if (cur != null) {
                                    cur.note = local.note;
                                    cur.aiState = local.aiState;
                                    cur.assignee = local.assignee;
                                    store.save();
                                }
                            }
                        }
                    }
                    if (remote != null && eqStr(remote.status, local.status)
                            && remote.autoStart == local.autoStart
                            && remote.doneDates.equals(local.doneDates)
                            && remote.skippedDates.equals(local.skippedDates)
                            && eqStr(remote.aiState, local.aiState)
                            && nz(remote.note).equals(nz(local.note))) {
                        alignSigAndTime(c, store, local, rows.getJSONObject(0));
                        Map<String, String> nb2 = loadNoteBase(c);
                        nb2.put(taskId, nz(remote.note));
                        saveNoteBase(c, nb2);
                        return; // 云端已是这份内容，收工
                    }
                }
                JSONArray payload = new JSONArray();
                payload.put(SbMapper.toRow(local, Supa.userId(c), hasExtra, hasAlarm, hasSub, hasAlarmMode, hasAi, hasSkip, hasWeekdays, hasDescription, hasEndTier, hasNoGuard));
                Supa.restUpsert(c, "tasks", "id", payload);
                // 回读校验
                JSONArray chk = Supa.restGet(c, "tasks?select=*&id=eq." + taskId);
                if (chk.length() > 0) {
                    TaskItem back = SbMapper.fromRow(chk.getJSONObject(0), null);
                    if (back != null && eqStr(back.status, local.status)
                            && back.doneDates.equals(local.doneDates)
                            && back.skippedDates.equals(local.skippedDates)) {
                        alignSigAndTime(c, store, local, chk.getJSONObject(0));
                        SyncBase.putTaskBases(c, Supa.userId(c), java.util.Collections.singletonList(local));
                        // 推送成功：云端 note 已是本地（合并后）这份，基线跟上
                        Map<String, String> nb3 = loadNoteBase(c);
                        nb3.put(taskId, nz(local.note));
                        saveNoteBase(c, nb3);
                        return;
                    }
                }
                // 校验不过 → 循环重写一次（自愈）
            }
        } catch (Exception ignored) { }
    }

    /** 定向写确认后：把服务端 updated_at 对齐进本地（仍是推送值才对齐）并更新签名。 */
    private static void alignSigAndTime(Context c, TaskStore store, TaskItem pushed, JSONObject serverRow) {
        long serverMs = SbMapper.parseIsoMs(serverRow.optString("updated_at", ""));
        long sigVal = pushed.updatedAtMs;
        synchronized (STORE_LOCK) {
            store.load();
            TaskItem cur = store.byId(pushed.id);
            if (cur != null && cur.updatedAtMs == pushed.updatedAtMs && serverMs > cur.updatedAtMs) {
                cur.updatedAtMs = serverMs;
                sigVal = serverMs;
                store.save();
            }
        }
        Map<String, Long> sig = loadSig(c);
        sig.put(pushed.id, sigVal);
        saveSig(c, sig);
    }

    private static boolean eqStr(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /** 完成/取消完成落盘后调用：后台线程把这一条立刻定向写上云并回读确认（约 1 秒内）。 */
    public static void pushDoneAsync(final Context c, final String taskId) {
        if (!Supa.isLoggedIn(c) || taskId == null) return;
        final Context app = c.getApplicationContext();
        new Thread(() -> pushOneVerified(app, new TaskStore(app), taskId)).start();
    }

    // ---------------- 任务软件名单生成请求（v1.26.0） ----------------
    /**
     * 开始计时一个还没有名单的任务时（AppLists.maybeRequest 收口），把
     * user_state.app_list_request 写成 pending：{status, taskId, taskTitle, note,
     * apps[至多 100], requestedAt}。云端巡查分类后把结果放回同一请求的 result
     * 字段并置 status=done（信箱），由 syncUserState 的信箱取件存本地
     * （AppLists.ingestLocal）后清空信箱；名单不再写 app_lists 列（v1.84.0）。
     * 列（app_list_request）未就绪时按既有纪律完全不碰、静默返回（功能走本地兜底名单）。
     * 必须在后台线程调用；写成功才给该任务落 pending 标记（AppLists.markPending），
     * 失败不标记，下次开始同一任务再试。
     */
    public static void requestAppList(Context c, String taskId, String taskTitle,
                                      String note, JSONArray apps) {
        try {
            if (!Supa.isLoggedIn(c)) return;
            if (!probeUserStateCol(c, "app_list_request")) return;
            JSONObject req = new JSONObject();
            req.put("status", "pending");
            req.put("taskId", taskId);
            req.put("taskTitle", taskTitle == null ? "" : taskTitle);
            req.put("note", note == null ? "" : note);
            req.put("apps", apps == null ? new JSONArray() : apps);
            req.put("requestedAt", TaskItem.nowIso());
            JSONObject write = new JSONObject();
            write.put("user_id", Supa.userId(c));
            write.put("app_list_request", req);
            Supa.restUpsertOne(c, "user_state", "user_id", write);
            AppLists.markPending(c, taskId);
            TimerState.logEvent(c, "软件名单：已为「" + taskTitle + "」发出生成请求，名单到达前用通用名单兜底");
        } catch (Exception ignored) { }
    }

    // ---------------- 签名与探测 ----------------
    private static Map<String, Long> loadSig(Context c) {
        Map<String, Long> sig = new HashMap<>();
        String uid = Supa.userId(c);
        String s = prefs(c).getString("sig_" + uid, null);
        if (s == null) return sig;
        try {
            JSONObject o = new JSONObject(s);
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                sig.put(k, o.optLong(k, 0));
            }
        } catch (Exception ignored) { }
        return sig;
    }

    private static void saveSig(Context c, Map<String, Long> sig) {
        try {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, Long> e : sig.entrySet()) o.put(e.getKey(), e.getValue());
            prefs(c).edit().putString("sig_" + Supa.userId(c), o.toString()).apply();
        } catch (Exception ignored) { }
    }

    // ---------------- F5 字段级防冲（v1.74.0） ----------------
    /**
     * 「上次同步时云端已知的 note」基线（与 sig 同存 prefs，键 note_base_<uid>，
     * id→note 原文）。整行新者胜的合并分不清「用户改了 note」与「云端（Muse
     * 巡查给 AI 任务追加结果段）改了 note」，三方合并必须有一份基线做锚：
     * 本地与基线比＝用户动没动过，远端与基线比＝云端动没动过。基线在每次
     * 全量同步收敛后、定向写成功后、Realtime 行落地后随之更新为收敛值。
     */
    private static Map<String, String> loadNoteBase(Context c) {
        Map<String, String> base = new HashMap<>();
        String s = prefs(c).getString("note_base_" + Supa.userId(c), null);
        if (s == null) return base;
        try {
            JSONObject o = new JSONObject(s);
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                base.put(k, o.optString(k, ""));
            }
        } catch (Exception ignored) { }
        return base;
    }

    private static void saveNoteBase(Context c, Map<String, String> base) {
        try {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, String> e : base.entrySet()) {
                o.put(e.getKey(), e.getValue() == null ? "" : e.getValue());
            }
            prefs(c).edit().putString("note_base_" + Supa.userId(c), o.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /**
     * note 三方合并：base＝上次同步基线、local＝本地现值、remote＝云端现值。
     * 返回合并结果；两边都改写且拼不出（真分叉改写）返回 null，调用方回退
     * 整行胜者口径。规则：一边没动→取另一边；一边是另一边的前缀→取长者
     * （纯追加）；两边都只在基线后追加→基线＋云端增量＋本地增量（都不丢）。
     */
    static String mergeNote3Way(String base, String local, String remote) {
        String b = nz(base), l = nz(local), r = nz(remote);
        if (l.equals(r)) return l;
        if (l.equals(b)) return r;      // 本地没动 note → 云端说了算
        if (r.equals(b)) return l;      // 云端没动 note → 本地说了算
        if (r.startsWith(l)) return r;  // 一边是另一边前缀：追加关系，取长者
        if (l.startsWith(r)) return l;
        if (!b.isEmpty() && r.startsWith(b) && l.startsWith(b)) {
            String rs = r.substring(b.length()), ls = l.substring(b.length());
            if (rs.contains(ls)) return r;
            if (ls.contains(rs)) return l;
            return b + rs + (rs.endsWith("\n") || rs.isEmpty() ? "" : "\n") + ls;
        }
        return null;
    }

    /**
     * AI 两字段的字段级合并（整行胜者之上叠加，winner 被原地修正）：
     * - assignee 本地刚翻过（与云端不同）＝用户的主动改动未上云：assignee /
     *   ai_state / note 三样都以本地为准（状态由 F1 口径在编辑层已置好）。
     * - 否则 ai_state 以云端为准（状态只由云端巡查推进，本地旧值不得冲回），
     *   note 走三方合并（云端追加的结果段与用户改的其他字段互不覆盖）。
     */
    private static void mergeAiFields(TaskItem winner, TaskItem local, TaskItem remote,
                                      String baseNote) {
        if (winner == null || local == null || remote == null) return;
        if (!eqStr(nz(local.assignee), nz(remote.assignee))) {
            winner.assignee = local.assignee;
            winner.aiState = local.aiState;
            winner.note = local.note;
            return;
        }
        winner.aiState = remote.aiState;
        String merged = mergeNote3Way(baseNote, local.note, remote.note);
        if (merged != null) winner.note = merged;
    }

    /** 服务端有没有 deadline_time / actual_minutes 两列（每次全量同步探一次，开销一行 limit=0）。 */
    private static boolean probeExtraCols(Context c) {
        boolean has = probeCached(c, "tasks?select=deadline_time&limit=0");
        prefs(c).edit().putBoolean("has_extra", has).apply();
        return has;
    }

    /** 服务端有没有闹钟两列 alarm_at / alarm_on_timer_end（v1.9.0，与附加列同法探测）。 */
    private static boolean probeAlarmCols(Context c) {
        boolean has = probeCached(c, "tasks?select=alarm_at&limit=0");
        prefs(c).edit().putBoolean("has_alarm", has).apply();
        return has;
    }

    /** user_state 有没有某列（v1.12.0 的 aspiration / self_checks 用，与附加列同法探测）。 */
    private static boolean probeUserStateCol(Context c, String col) {
        return probeCached(c, "user_state?select=" + col + "&limit=0");
    }

    /**
     * 列探测按 App 版本缓存（2026-12-28，省流量）：原先每轮同步约 28 次 limit=0 探测，
     * 每小时上千次请求。列在＝24 小时内不再探；服务端明确说列不存在＝1 小时后再探；
     * 换 App 版本全部重探（新列随新版上线）。判定见 SyncThrottle.probeCacheValid。
     * 网络、登录过期等其它错误不缓存，按旧口径当作「没有」返回（本轮主拉取多半也会失败）。
     */
    private static boolean probeCached(Context c, String path) {
        try {
            return probeCachedStrict(c, path);
        } catch (Exception ignored) {
            return false;
        }
    }

    /** 同上，但网络等非「列不存在」错误向上抛（no_guard 的严格口径）。 */
    private static boolean probeCachedStrict(Context c, String path) throws Exception {
        SharedPreferences sp = prefs(c);
        String k = "probe|" + path;
        int vc = appVersionCode(c);
        long now = System.currentTimeMillis();
        if (sp.contains(k) && SyncThrottle.probeCacheValid(sp.getBoolean(k, false),
                sp.getLong(k + "|at", 0), sp.getInt(k + "|vc", -1), vc, now)) {
            return sp.getBoolean(k, false);
        }
        boolean present;
        try {
            Supa.restGet(c, path);
            present = true;
        } catch (Supa.Err e) {
            if (!SyncThrottle.isMissingColumn(e.network, e.status, e.getMessage())) throw e;
            present = false;
        }
        sp.edit().putBoolean(k, present).putLong(k + "|at", now).putInt(k + "|vc", vc).apply();
        return present;
    }

    private static volatile int sVersionCode = -1;

    private static int appVersionCode(Context c) {
        int v = sVersionCode;
        if (v >= 0) return v;
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            v = android.os.Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            v = 0;
        }
        sVersionCode = v;
        return v;
    }

    /** 服务端有没有任务级 alarm 模式列 alarm_mode（v1.20.0，与附加列同法探测）。 */
    private static boolean probeAlarmModeCol(Context c) {
        boolean has = probeCached(c, "tasks?select=alarm_mode&limit=0");
        prefs(c).edit().putBoolean("has_alarm_mode", has).apply();
        return has;
    }

    /** 服务端有没有谁来做两列 assignee / ai_state（v1.74.0，与附加列同法探测）。 */
    private static boolean probeAiCols(Context c) {
        boolean has = probeCached(c, "tasks?select=assignee,ai_state&limit=0");
        prefs(c).edit().putBoolean("has_ai_cols", has).apply();
        return has;
    }

    /** 服务端有没有跳过日期列 skipped_dates（v1.79.0，与附加列同法探测）。 */
    private static boolean probeSkipCol(Context c) {
        boolean has = probeCached(c, "tasks?select=skipped_dates&limit=0");
        prefs(c).edit().putBoolean("has_skip_col", has).apply();
        return has;
    }

    /** 服务端有没有每周重复列 repeat_weekdays。列尚未上线时不写入，本机值由 fromRow 保全。 */
    private static boolean probeWeekdaysCol(Context c) {
        boolean has = probeCached(c, "tasks?select=repeat_weekdays&limit=0");
        prefs(c).edit().putBoolean("has_repeat_weekdays", has).apply();
        return has;
    }

    /** 服务端有没有任务说明列 description。列尚未上线时不写入，本机值由 fromRow 保全。 */
    private static boolean probeDescriptionCol(Context c) {
        boolean has = probeCached(c, "tasks?select=description&limit=0");
        prefs(c).edit().putBoolean("has_description", has).apply();
        return has;
    }


    /** 服务端有没有结束难度列 end_tier（issue #24）。列尚未上线时不写入，本机值由 fromRow 保全。 */
    private static boolean probeEndTierCol(Context c) {
        boolean has = probeCached(c, "tasks?select=end_tier&limit=0");
        prefs(c).edit().putBoolean("has_end_tier", has).apply();
        return has;
    }

    /**
     * 服务端有没有「不需要监测分神」列 no_guard（issue #27）。与旧探测不同：
     * 只在服务端明确回「列不存在」（400 且错误体带 42703/PGRST204）时记
     * false；网络失败、402 限流等其它异常向上抛、让本轮同步整体失败下轮
     * 再来——若误判成「列不存在」，本轮 toRow 不写该列却照推 updated_at，
     * 云端旧值会以同一时间戳回来，跨端改同行时可能出现时间戳错乱。
     */
    private static boolean probeNoGuardCol(Context c) throws Exception {
        boolean has = probeCachedStrict(c, "tasks?select=no_guard&limit=0");
        prefs(c).edit().putBoolean("has_no_guard", has).apply();
        return has;
    }

    /**
     * no_guard 回填（issue #27）：列 false→true 的上线后，把本地已勾选的
     * 任务逐条字段级 PATCH（只动 no_guard 一列）并回读确认；全部成功才
     * 置完成标记，任一条失败不置标记、下轮重试，失败留一行日志不静默。
     */
    private static void maybeBackfillNoGuard(Context c, TaskStore store, String uid,
                                               boolean hasNoGuard) {
        if (!hasNoGuard) return;
        String key = "no_guard_backfilled_" + uid;
        if (prefs(c).getBoolean(key, false)) return;
        try {
            java.util.List<TaskItem> local;
            synchronized (STORE_LOCK) {
                store.load();
                local = new java.util.ArrayList<>(store.tasks);
            }
            for (TaskItem t : local) {
                if (t == null || !t.noGuard || t.id == null) continue;
                JSONObject body = new JSONObject();
                body.put("no_guard", true);
                Supa.restPatch(c, "tasks?id=eq." + t.id + "&user_id=eq." + uid, body);
                JSONArray back = Supa.restGet(c,
                        "tasks?select=no_guard&id=eq." + t.id);
                if (back.length() == 0 || !back.getJSONObject(0).optBoolean("no_guard", false)) {
                    android.util.Log.w("SbSync", "no_guard 回填回读不一致 taskId=" + t.id);
                    return;
                }
            }
            prefs(c).edit().putBoolean(key, true).apply();
            TimerState.logEvent(c, "同步：no_guard 列已上线，本地免监测标记已回填云端");
        } catch (Exception e) {
            android.util.Log.w("SbSync", "no_guard 回填失败，下轮重试", e);
        }
    }

    /** 服务端有没有子任务列 subtasks（jsonb，v1.11.0，与附加列同法探测）。 */
    private static boolean probeSubtaskCols(Context c) {
        boolean has = probeCached(c, "tasks?select=subtasks&limit=0");
        prefs(c).edit().putBoolean("has_subtasks", has).apply();
        return has;
    }

    private static Set<String> eventKeys(JSONArray arr) {
        Set<String> keys = new HashSet<>();
        if (arr == null) return keys;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            // v1.24.3：键带误报标记——只标了 overturned 也算内容变了，要触发回写把标记送上云
            keys.add(o.optLong("ts", 0) + "|" + o.optString("category", "") + "|" + o.optString("taskId", "")
                    + (o.optBoolean("overturned", false) ? "|ov" : ""));
        }
        return keys;
    }
}
