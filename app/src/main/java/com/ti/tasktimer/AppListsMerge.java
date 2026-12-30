package com.ti.tasktimer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 任务软件名单跨手机合并（纯函数，可单测）。一个任务一份，按任务合；手改过的软件
 * 带自己的时间，两台各改各的软件都留下。这台手机没装的软件照样留在名单里。
 */
final class AppListsMerge {

    /** 云端最多留多少个任务的名单（手改过的不算在内），免得这一列越长越费流量。 */
    static final int CLOUD_CAP = 150;

    private AppListsMerge() {}

    static JSONObject merge(JSONObject local, JSONObject remote) {
        JSONObject out = new JSONObject();
        Set<String> ids = new LinkedHashSet<>();
        addKeys(ids, remote);
        addKeys(ids, local);
        for (String id : ids) {
            JSONObject l = local == null ? null : local.optJSONObject(id);
            JSONObject r = remote == null ? null : remote.optJSONObject(id);
            JSONObject v = l == null ? r : r == null ? l : entry(l, r);
            if (v != null) SettingsMerge.put(out, id, v);
        }
        return out;
    }

    private static JSONObject entry(JSONObject l, JSONObject r) {
        boolean localNewer = l.optLong("at", 0) > r.optLong("at", 0);
        JSONObject newer = localNewer ? l : r;
        JSONObject older = localNewer ? r : l;
        try {
            JSONObject out = new JSONObject(newer.toString());
            JSONObject apps = out.optJSONObject("apps");
            JSONObject oldApps = older.optJSONObject("apps");
            if (oldApps == null) return out;
            if (apps == null) { apps = new JSONObject(); out.put("apps", apps); }
            Iterator<String> it = oldApps.keys();
            while (it.hasNext()) {
                String pkg = it.next();
                JSONObject old = oldApps.optJSONObject(pkg);
                if (old == null || !old.has("at")) continue; // 只有手改的带时间
                JSONObject cur = apps.optJSONObject(pkg);
                if (cur != null && cur.optLong("at", 0) >= old.optLong("at", 0)) continue;
                apps.put(pkg, old);
                JSONArray mp = out.optJSONArray("manualPkgs");
                if (mp == null) { mp = new JSONArray(); out.put("manualPkgs", mp); }
                boolean has = false;
                for (int i = 0; i < mp.length(); i++) has |= pkg.equals(mp.optString(i));
                if (!has) mp.put(pkg);
                out.put("manual", true);
            }
            return out;
        } catch (Exception e) {
            return newer;
        }
    }

    /** 要传上云的那部分：删掉的任务不传，太多时只留最近的和手改过的。 */
    static JSONObject forCloud(JSONObject all, Set<String> deletedTasks) {
        List<String> ids = new ArrayList<>();
        Set<String> keys = new LinkedHashSet<>();
        addKeys(keys, all);
        for (String id : keys) if (!deletedTasks.contains(id)) ids.add(id);
        Collections.sort(ids, (a, b) -> {
            int c = Long.compare(at(all, b), at(all, a));
            return c != 0 ? c : a.compareTo(b);
        });
        JSONObject out = new JSONObject();
        int n = 0;
        for (String id : ids) {
            JSONObject e = all.optJSONObject(id);
            if (e == null) continue;
            if (!e.optBoolean("manual", false) && n++ >= CLOUD_CAP) continue;
            SettingsMerge.put(out, id, e);
        }
        return out;
    }

    private static long at(JSONObject all, String id) {
        JSONObject e = all.optJSONObject(id);
        return e == null ? 0 : e.optLong("at", 0);
    }

    private static void addKeys(Set<String> out, JSONObject o) {
        if (o == null) return;
        Iterator<String> it = o.keys();
        while (it.hasNext()) out.add(it.next());
    }
}
