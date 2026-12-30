package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.ti.tasktimer.engine.BlockStore;
import com.ti.tasktimer.engine.Engine;
import com.ti.tasktimer.engine.block.SpecSync;
import com.ti.tasktimer.engine.block.SpecValidator;
import com.ti.tasktimer.engine.block.XinfaSpec;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 心法的云端同步（4g，XINFA-BLOCKS 11.17）：积木心法（课前自勉、晚间收束、自建的）整份 JSON 连同开关（mode）
 * 存在云端表 xinfa_specs，同一账号的每台设备上一样。怎么合见 SpecSync。
 *
 * - 跟着现有同步（SbSync.doSync）一起跑，不另加定时
 * - 先探测表在不在：不在（还没建）就只用本机，不报错；建好后下一次同步自动补推
 * - 推：只推本机改过的（synced=0），软件自己种的、隐藏的影子心法、要更新软件才认得的不推；改已有的行带条件
 *   「updated_at 还是我上次看到的」，落空就拉下来合并再推，最多 3 次；新行普通插入，撞上已有的同样先拉再合
 * - 拉：updated_at 晚于上次游标（往回多 5 分钟）的；拉来的照样校验，不过就不换上、不跑、不回写；
 *   正锁着的先存进 spec_pending，解开后再换上；两边都改过，输的那版进历史，卡片上说「另一台设备也改过，可以退回」
 * - 同步标记跟着账号走：换了账号，不把上一个人的心法推到这个账号上
 * 数字、笔记、运行、历史版本都不推。整个过程自己兜住异常，绝不让任务同步失败。
 */
final class XinfaCloudSync {

    private static final String TAG = "XinfaCloudSync";
    private static final String TABLE = "xinfa_specs";
    private static final String PREF = "xinfa_cloud";
    private static final String COLS = "id,json,rev,edited_at,updated_at,deleted_at";
    /** 表不在时多久再探一次。 */
    private static final long PROBE_MISSING_MS = 6 * 60 * 60_000L;

    private XinfaCloudSync() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 跟着 SbSync 跑一轮。uid 是现在登录的账号。 */
    static void run(Context c, String uid) {
        if (uid == null || uid.isEmpty()) return;
        try {
            if (!tableReady(c)) return;
            BlockStore store = Engine.get(c).blockStore();
            String was = sp(c).getString("account", "");
            if (!was.isEmpty() && !was.equals(uid)) {
                // 换了账号：本机已有的不推到新账号上，从头拉新账号的
                store.resetSyncForNewAccount();
                sp(c).edit().remove("cursor").apply();
                Engine.get(c).log("xinfa_sync_account", null, null, null);
            }
            sp(c).edit().putString("account", uid).apply();
            pull(c, store);
            applyPending(c, store);
            push(c, store);
        } catch (Exception e) {
            Log.w(TAG, "sync failed", e);
            CrashReporter.crumb("xinfa_sync_fail");
        }
    }

    // ---------------- 表在不在 ----------------

    private static boolean tableReady(Context c) {
        SharedPreferences p = sp(c);
        long missingAt = p.getLong("missing_at", 0);
        if (missingAt > 0 && System.currentTimeMillis() - missingAt < PROBE_MISSING_MS) return false;
        try {
            Supa.restGet(c, TABLE + "?select=id&limit=1");
            p.edit().remove("missing_at").apply();
            return true;
        } catch (Supa.Err e) {
            if (!e.network && isMissingTable(e.status, e.getMessage())) {
                p.edit().putLong("missing_at", System.currentTimeMillis()).apply();
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /** PostgREST 说没这张表：404，或带 PGRST205 / 42P01。 */
    static boolean isMissingTable(int status, String body) {
        if (status == 404) return true;
        return body != null && (body.contains("PGRST205") || body.contains("42P01"));
    }

    // ---------------- 拉 ----------------

    private static void pull(Context c, BlockStore store) throws Exception {
        long cursor = sp(c).getLong("cursor", 0);
        long from = SpecSync.pullFrom(cursor);
        String path = TABLE + "?select=" + COLS + "&order=updated_at.asc"
                + (from > 0 ? "&updated_at=gt." + enc(SbMapper.isoFromMs(from)) : "");
        JSONArray rows = Supa.restGet(c, path);
        long max = cursor;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null) continue;
            String cloudAt = r.optString("updated_at", null);
            max = Math.max(max, SbMapper.parseIsoMs(cloudAt));
            try {
                merge(c, store, r);
            } catch (Exception e) {
                Log.w(TAG, "merge failed: " + r.optString("id"), e);
            }
        }
        if (max > cursor) sp(c).edit().putLong("cursor", max).apply();
    }

    /** 拉来的一行跟本机合。 */
    private static void merge(Context c, BlockStore store, JSONObject r) throws Exception {
        String id = r.optString("id", "");
        if (id.isEmpty()) return;
        SpecSync.Remote remote = remote(r);
        String cloudAt = r.optString("updated_at", null);
        BlockStore.SyncRow row = store.syncRow(id);
        SpecSync.Local local = local(row);
        boolean valid = remote.deletedAt > 0 || valid(id, remote.json);
        boolean locked = row != null && !row.deleted && lockedNow(c, id, row.json);
        SpecSync.Decision d = SpecSync.decide(local, remote, valid, locked);
        switch (d.action) {
            case TAKE:
                store.applyRemote(id, remote.json, remote.rev, remote.editedAt, cloudAt, d.conflict ? "cloud_conflict" : "cloud");
                if (d.conflict) noteConflict(c, id);
                XinfaBlocks.reschedule(c, id);
                Engine.get(c).log("xinfa_sync_take", null, id, null);
                break;
            case DELETE_LOCAL:
                store.applyRemoteDelete(id, remote.deletedAt, cloudAt);
                XinfaBlocks.reschedule(c, id);
                Engine.get(c).log("xinfa_sync_delete", null, id, null);
                break;
            case DEFER:
                store.putPending(id, remote.json, remote.rev, remote.deletedAt > 0 ? remote.deletedAt : remote.editedAt,
                        cloudAt, remote.deletedAt > 0);
                break;
            case NONE:
                // 内容一样：本机这版也算对上了，记下云端时刻
                if (row != null) store.markSynced(id, row.editedAt, cloudAt);
                break;
            case PUSH_LOCAL:
            case SKIP:
            default:
                // 本机的留着等推（推的时候带上云端这次的时刻当条件）；校验不过的不换上、不回写
                if (row != null && d.action == SpecSync.Action.PUSH_LOCAL) {
                    if (d.conflict) noteConflict(c, id);
                    if (!remote.json.isEmpty()) store.addRev(id, remote.rev, remote.json, "cloud_lost");
                    setCloudAt(store, id, cloudAt);
                }
                break;
        }
    }

    /** 锁着时存着的：解开了就换上。 */
    private static void applyPending(Context c, BlockStore store) {
        for (String[] p : store.pending()) {
            String id = p[0];
            BlockStore.SyncRow row = store.syncRow(id);
            if (row != null && !row.deleted && lockedNow(c, id, row.json)) continue;
            try {
                if ("1".equals(p[5])) store.applyRemoteDelete(id, Long.parseLong(p[3]), p[4]);
                else if (valid(id, p[1])) store.applyRemote(id, p[1], Integer.parseInt(p[2]), Long.parseLong(p[3]), p[4], "cloud_after_lock");
                store.clearPending(id);
                XinfaBlocks.reschedule(c, id);
            } catch (Exception e) {
                Log.w(TAG, "apply pending failed: " + id, e);
            }
        }
    }

    // ---------------- 推 ----------------

    private static void push(Context c, BlockStore store) throws Exception {
        List<BlockStore.SyncRow> rows = store.syncRows();
        for (BlockStore.SyncRow row : rows) {
            SpecSync.Local local = local(row);
            boolean hidden = false;
            boolean needsUpdate = false;
            if (!row.deleted) {
                try {
                    XinfaSpec s = XinfaSpec.parse(row.json);
                    hidden = s.hidden();
                    SpecValidator.Result v = XinfaBlocks.check(s);
                    needsUpdate = v.needsUpdate();
                } catch (Exception e) {
                    needsUpdate = true; // 读不出来的不推
                }
            }
            if (!SpecSync.shouldPush(local, hidden, needsUpdate)) continue;
            if (row.json != null && row.json.getBytes(StandardCharsets.UTF_8).length > SpecSync.MAX_JSON_BYTES) continue;
            pushOne(c, store, row);
        }
    }

    private static void pushOne(Context c, BlockStore store, BlockStore.SyncRow row) throws Exception {
        for (int attempt = 0; attempt < SpecSync.MAX_PUSH_TRIES; attempt++) {
            BlockStore.SyncRow cur = store.syncRow(row.xinfa);
            if (cur == null || cur.synced) return;
            JSONObject body = new JSONObject()
                    .put("json", cur.json == null ? "" : cur.json)
                    .put("rev", cur.rev)
                    .put("edited_at", SbMapper.isoFromMs(cur.editedAt))
                    .put("deleted_at", cur.deleted ? SbMapper.isoFromMs(cur.deletedAt > 0 ? cur.deletedAt : cur.editedAt) : JSONObject.NULL);
            JSONArray back;
            if (cur.cloudAt == null) {
                body.put("id", cur.xinfa);
                try {
                    back = Supa.restInsert(c, TABLE + "?select=" + COLS, new JSONArray().put(body));
                } catch (Supa.Err e) {
                    if (e.network || e.status != 409) throw e;
                    back = new JSONArray(); // 别的设备先建了这一行：拉下来合并再推
                }
            } else {
                back = Supa.restPatch(c, TABLE + "?id=eq." + enc(cur.xinfa) + "&updated_at=eq." + enc(cur.cloudAt)
                        + "&select=" + COLS, body);
            }
            if (back.length() > 0) {
                store.markSynced(cur.xinfa, cur.editedAt, back.optJSONObject(0).optString("updated_at", null));
                return;
            }
            // 落空：别人先改了。拉这一行下来合并，合完还要推就带着新时刻再试
            JSONArray now = Supa.restGet(c, TABLE + "?select=" + COLS + "&id=eq." + enc(cur.xinfa));
            if (now.length() == 0) {
                setCloudAt(store, cur.xinfa, null);
                continue;
            }
            merge(c, store, now.getJSONObject(0));
        }
        Log.w(TAG, "push gave up: " + row.xinfa);
    }

    // ---------------- 小工具 ----------------

    /** 只改 cloud_at，不动 synced：本机这版还要推。 */
    private static void setCloudAt(BlockStore store, String id, String cloudAt) {
        store.setCloudAt(id, cloudAt);
    }

    private static SpecSync.Remote remote(JSONObject r) {
        SpecSync.Remote x = new SpecSync.Remote();
        x.json = r.optString("json", "");
        x.rev = r.optInt("rev", 0);
        x.editedAt = SbMapper.parseIsoMs(r.optString("edited_at", null));
        x.deletedAt = r.isNull("deleted_at") ? 0 : SbMapper.parseIsoMs(r.optString("deleted_at", null));
        return x;
    }

    private static SpecSync.Local local(BlockStore.SyncRow row) {
        if (row == null) return null;
        SpecSync.Local l = new SpecSync.Local();
        l.json = row.json == null ? "" : row.json;
        l.rev = row.rev;
        l.editedAt = row.editedAt;
        l.deleted = row.deleted;
        l.synced = row.synced;
        l.seeded = row.seeded;
        return l;
    }

    /** 云端这版过不过得了本机的校验（id 对得上、认得每块积木、能存）。 */
    private static boolean valid(String id, String json) {
        try {
            XinfaSpec s = XinfaSpec.parse(json);
            if (!id.equals(s.id())) return false;
            SpecValidator.Result r = XinfaBlocks.check(s);
            return r.ok() || (!r.needsUpdate() && XinfaSpec.MODE_DRAFT.equals(s.mode()));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean lockedNow(Context c, String id, String json) {
        return XinfaBlocks.lockedNow(json) || XinfaLock.isLocking(c, id);
    }

    /** 卡片上说「另一台设备也改过，可以退回」：记下时刻，用户打开历史就清掉。 */
    private static void noteConflict(Context c, String id) {
        sp(c).edit().putLong("conflict_" + id, System.currentTimeMillis()).apply();
    }

    static boolean hadConflict(Context c, String id) {
        return sp(c).getLong("conflict_" + id, 0) > 0;
    }

    static void clearConflict(Context c, String id) {
        sp(c).edit().remove("conflict_" + id).apply();
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }
}
