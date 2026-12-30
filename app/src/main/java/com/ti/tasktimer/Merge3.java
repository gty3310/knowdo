package com.ti.tasktimer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 三方合并（纯函数，可单测）：base＝上次同步时云端的样子，local＝这台手机，remote＝云端现在。
 * 两台手机同时改，只有改到同一处才算撞上，别的各留各的。
 *
 * - 只有一边改过的地方，用改过的那边（删掉也算改）。
 * - 两边都改了：对象逐键、带 id 的列表逐条、字符串列表按增删往下合。
 * - 改到同一个值上：后同步的（本机）为准；一边删一边改，留改的那份。
 * - 记次数的格子（{@code counter} 指出路径）：两边各加的都算上，不互相盖。
 */
final class Merge3 {

    private Merge3() {}

    static JSONObject merge(JSONObject base, JSONObject local, JSONObject remote,
                            Predicate<List<String>> counter) {
        if (local == null) return remote;
        if (remote == null) return local;
        Object out = node(base == null ? new JSONObject() : base, local, remote,
                new ArrayList<>(), counter == null ? p -> false : counter);
        return out instanceof JSONObject ? (JSONObject) out : new JSONObject();
    }

    /** null＝这里没有这个键。 */
    private static Object node(Object b, Object l, Object r, List<String> path,
                               Predicate<List<String>> counter) {
        if (l == JSONObject.NULL && r == JSONObject.NULL) return l;
        if (counter.test(path) && isCount(l) && isCount(r) && isCount(b)) {
            boolean lc = !SettingsMerge.same(l, b);
            boolean rc = !SettingsMerge.same(r, b);
            if (lc && rc) {
                long v = Math.max(0, num(l) + num(r) - num(b));
                return v == 0 ? null : (Object) v;
            }
            return lc ? l : r;
        }
        // 两边都是对象（或一边整个没了）：逐键往下合。记次数的格子藏在里面，两边看着一样也要走
        if (isObj(l) && isObj(r) && (l != null || r != null) && isObj(b)) {
            boolean lc = !SettingsMerge.same(l, b);
            boolean rc = !SettingsMerge.same(r, b);
            if (!(lc && rc)) return lc ? l : r;
            return object((JSONObject) b, (JSONObject) l, (JSONObject) r, path, counter);
        }
        if (SettingsMerge.same(l, r)) return l;
        if (SettingsMerge.same(l, b)) return r;
        if (SettingsMerge.same(r, b)) return l;
        if (l == null) return r;
        if (r == null) return l;
        if (l instanceof JSONObject && r instanceof JSONObject) {
            return object(b instanceof JSONObject ? (JSONObject) b : null,
                    (JSONObject) l, (JSONObject) r, path, counter);
        }
        if (l instanceof JSONArray && r instanceof JSONArray) {
            JSONArray base = b instanceof JSONArray ? (JSONArray) b : new JSONArray();
            if (allStrings((JSONArray) l) && allStrings((JSONArray) r)) {
                return strings(base, (JSONArray) l, (JSONArray) r);
            }
            if (allIds((JSONArray) l) && allIds((JSONArray) r)) {
                return byId(base, (JSONArray) l, (JSONArray) r, path, counter);
            }
        }
        return l;
    }

    private static Object object(JSONObject b, JSONObject l, JSONObject r, List<String> path,
                                 Predicate<List<String>> counter) {
        Set<String> keys = new LinkedHashSet<>();
        addKeys(keys, r);
        addKeys(keys, l);
        addKeys(keys, b);
        JSONObject out = new JSONObject();
        for (String k : keys) {
            path.add(k);
            Object v = node(opt(b, k), opt(l, k), opt(r, k), path, counter);
            path.remove(path.size() - 1);
            if (v != null) SettingsMerge.put(out, k, v);
        }
        // 一边整个删掉、合完又是空的：就是删掉了
        if (out.length() == 0 && (l == null || r == null)) return null;
        return out;
    }

    private static JSONArray byId(JSONArray b, JSONArray l, JSONArray r, List<String> path,
                                  Predicate<List<String>> counter) {
        Map<String, JSONObject> bm = index(b), lm = index(l), rm = index(r);
        Set<String> ids = new LinkedHashSet<>(rm.keySet());
        ids.addAll(lm.keySet());
        JSONArray out = new JSONArray();
        for (String id : ids) {
            JSONObject bo = bm.get(id), lo = lm.get(id), ro = rm.get(id);
            Object v;
            if (lo == null || ro == null) {
                // 一边没有这条：另一边没动过就是删掉了，动过（或是新加的）就整条留下
                JSONObject have = lo != null ? lo : ro;
                v = bo != null && SettingsMerge.same(have, bo) ? null : have;
            } else {
                path.add(id);
                v = node(bo == null ? new JSONObject() : bo, lo, ro, path, counter);
                path.remove(path.size() - 1);
            }
            if (v != null) out.put(v);
        }
        return out;
    }

    private static JSONArray strings(JSONArray b, JSONArray l, JSONArray r) {
        Set<String> bs = set(b), ls = set(l), out = set(r);
        for (String s : ls) if (!bs.contains(s)) out.add(s);
        for (String s : bs) if (!ls.contains(s)) out.remove(s);
        JSONArray a = new JSONArray();
        for (String s : out) a.put(s);
        return a;
    }

    private static Set<String> set(JSONArray a) {
        Set<String> s = new LinkedHashSet<>();
        for (int i = 0; i < a.length(); i++) s.add(a.optString(i));
        return s;
    }

    private static Map<String, JSONObject> index(JSONArray a) {
        Map<String, JSONObject> m = new LinkedHashMap<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) m.put(o.optString("id"), o);
        }
        return m;
    }

    private static boolean allStrings(JSONArray a) {
        for (int i = 0; i < a.length(); i++) if (!(a.opt(i) instanceof String)) return false;
        return true;
    }

    private static boolean allIds(JSONArray a) {
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || o.optString("id").isEmpty()) return false;
        }
        return true;
    }

    private static boolean isObj(Object o) { return o == null || o instanceof JSONObject; }

    private static boolean isCount(Object o) { return o == null || o instanceof Number; }

    private static long num(Object o) { return o instanceof Number ? ((Number) o).longValue() : 0; }

    private static Object opt(JSONObject o, String k) { return o == null ? null : o.opt(k); }

    private static void addKeys(Set<String> out, JSONObject o) {
        if (o == null) return;
        Iterator<String> it = o.keys();
        while (it.hasNext()) out.add(it.next());
    }
}
