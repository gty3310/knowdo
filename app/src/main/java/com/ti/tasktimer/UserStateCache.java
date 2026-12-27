package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * user_state 的本地副本（2026-12-28，省 Supabase 出流量）：SbSync 整份拉到 user_state
 * 后把这一行（显式列清单那 23 列，加上单独拉的几列）连同它的 updated_at 存在本机；
 * 下一轮同步先只问服务端 updated_at（几十字节），一字不差且副本不过期才用副本，
 * 否则照旧整份拉。只在确认服务端会自动更新 updated_at 后才启用
 * （SyncThrottle.userStateCacheUsable）。副本只是「上次读到的云端原文」，合并、
 * 回写口径一概不变；坏了、读不出来就当没有，整份重拉。
 */
final class UserStateCache {
    private UserStateCache() {}

    /** 副本：main＝显式列清单那一行；cols＝单独拉的列（列名→该列所在的一行对象）。 */
    static final class Entry {
        String updatedAt = "";
        long savedAt = 0;
        JSONObject main = null;
        JSONObject cols = new JSONObject();
    }

    private static File file(Context c, String uid) {
        String safe = uid == null ? "" : uid.replaceAll("[^A-Za-z0-9-]", "");
        return new File(c.getFilesDir(), "user_state_cache_" + safe + ".json");
    }

    static Entry load(Context c, String uid) {
        File f = file(c, uid);
        if (!f.exists()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = Supa.readAllBytes(in);
            JSONObject o = new JSONObject(new String(b, StandardCharsets.UTF_8));
            Entry e = new Entry();
            e.updatedAt = o.optString("updated_at", "");
            e.savedAt = o.optLong("saved_at", 0);
            e.main = o.optJSONObject("main");
            JSONObject cols = o.optJSONObject("cols");
            if (cols != null) e.cols = cols;
            if (e.main == null || e.updatedAt.isEmpty()) return null;
            return e;
        } catch (Exception ex) {
            android.util.Log.w("UserStateCache", "load failed, will refetch", ex);
            return null;
        }
    }

    static void save(Context c, String uid, Entry e) {
        if (e == null || e.main == null || e.updatedAt == null || e.updatedAt.isEmpty()) return;
        File f = file(c, uid);
        File tmp = new File(f.getPath() + ".tmp");
        try {
            JSONObject o = new JSONObject();
            o.put("updated_at", e.updatedAt);
            o.put("saved_at", e.savedAt);
            o.put("main", e.main);
            o.put("cols", e.cols);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(o.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) {
                android.util.Log.w("UserStateCache", "rename failed");
                tmp.delete();
            }
        } catch (Exception ex) {
            android.util.Log.w("UserStateCache", "save failed", ex);
            tmp.delete();
        }
    }

    static void clear(Context c, String uid) {
        File f = file(c, uid);
        if (f.exists() && !f.delete()) android.util.Log.w("UserStateCache", "clear failed");
    }
}
