package com.ti.tasktimer;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 设置跟账号走的合并规则（纯函数，可单测）。
 *
 * 云端一份：{"设置名": {"v": 值, "at": 毫秒}}。每台手机另记一份「上次同步时是什么」（base）。
 * 一项一项比：本机值和 base 不同＝用户在这台手机上改过，记上改的时间；和云端比，时间新的胜。
 * 时间一样听云端的（先写上去的那台胜，别的跟着走，不会两台来回互写）。
 * 这台手机第一次同步、云端已经有的项，一律用云端的。
 */
final class SettingsMerge {

    private SettingsMerge() {}

    /** 要落到本机的一项；value 为 null＝清掉（回到默认）。 */
    static final class Change {
        final String id;
        final Object value;
        final JSONObject entry;
        Change(String id, Object value, JSONObject entry) {
            this.id = id; this.value = value; this.entry = entry;
        }
    }

    static final class Plan {
        /** 合并后的云端整份。 */
        JSONObject cloud;
        /** 云端要不要回写。 */
        boolean upload;
        /** 要落到本机的项；落成了才能记进 base。 */
        final List<Change> apply = new ArrayList<>();
        /** 不用落本机的项已经记好的 base。 */
        JSONObject base;
    }

    /**
     * @param current 本机现值：设置名 → 值；没设置过的项不放进来
     * @param base    上次同步时本机的样子（{设置名:{v,at}}）
     * @param remote  云端那份；没有传 null
     * @param changed 本机记下的改动时间（设置名 → 毫秒），没记到的改动按 now 算
     * @param known   本版认识的设置名；不认识的原样留在云端
     */
    static Plan plan(JSONObject current, JSONObject base, JSONObject remote, JSONObject changed,
                     Predicate<String> known, long now) {
        Plan p = new Plan();
        p.cloud = copy(remote);
        p.base = copy(base);
        Set<String> ids = new LinkedHashSet<>();
        addKeys(ids, current);
        addKeys(ids, base);
        addKeys(ids, remote);
        for (String id : ids) {
            if (!known.test(id)) continue;
            Object cur = current.has(id) ? current.opt(id) : null;
            JSONObject b = p.base.optJSONObject(id);
            JSONObject r = remote == null ? null : remote.optJSONObject(id);
            JSONObject local = null;
            if (b != null) {
                if (same(cur, value(b))) {
                    local = b;
                } else {
                    long at = changed.optLong(id, now);
                    local = entry(cur, Math.max(at, b.optLong("at", 0) + 1));
                }
            } else if (r == null && cur != null) {
                // 这台手机从没同步过这项、云端也没有：传上去，时间记得尽量老
                local = entry(cur, changed.optLong(id, 1));
            }
            JSONObject win;
            if (local == null) win = r;
            else if (r == null) win = local;
            else win = r.optLong("at", 0) >= local.optLong("at", 0) ? r : local;
            // 两边都改了同一份整份设置（比如今天安排里不同的两天）：逐项合，不整份盖
            if (b != null && local != null && local != b && r != null
                    && !same(value(r), value(b)) && cur instanceof JSONObject
                    && value(r) instanceof JSONObject && value(b) instanceof JSONObject) {
                boolean localLater = local.optLong("at", 0) > r.optLong("at", 0);
                JSONObject l = (JSONObject) cur, o = (JSONObject) value(r);
                win = entry(Merge3.merge((JSONObject) value(b), localLater ? l : o, localLater ? o : l, null),
                        Math.max(local.optLong("at", 0), r.optLong("at", 0)) + 1);
            }
            if (win == null) continue;
            put(p.cloud, id, win);
            boolean adopted = b != null && b.optLong("at", 0) == win.optLong("at", 0) && same(cur, value(b));
            if (!adopted && !same(cur, value(win))) p.apply.add(new Change(id, value(win), win));
            else put(p.base, id, entry(cur, win.optLong("at", 0)));
        }
        p.upload = !HabitData.canonical(p.cloud).equals(HabitData.canonical(remote == null ? new JSONObject() : remote));
        return p;
    }

    static JSONObject entry(Object v, long at) {
        JSONObject o = new JSONObject();
        try {
            o.put("v", v == null ? JSONObject.NULL : v);
            o.put("at", at);
        } catch (Exception ignored) { }
        return o;
    }

    static Object value(JSONObject entry) {
        Object v = entry == null ? null : entry.opt("v");
        return v == JSONObject.NULL ? null : v;
    }

    /** 语义相等：对象键序、整数类型不同不算变。 */
    static boolean same(Object a, Object b) {
        if (a == null || b == null) return a == b;
        return HabitData.canonical(entry(a, 0)).equals(HabitData.canonical(entry(b, 0)));
    }

    private static void addKeys(Set<String> out, JSONObject o) {
        if (o == null) return;
        Iterator<String> it = o.keys();
        while (it.hasNext()) out.add(it.next());
    }

    private static JSONObject copy(JSONObject o) {
        try {
            return o == null ? new JSONObject() : new JSONObject(o.toString());
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static void put(JSONObject o, String key, Object v) {
        try {
            o.put(key, v);
        } catch (Exception ignored) { }
    }
}
