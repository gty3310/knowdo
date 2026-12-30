package com.ti.tasktimer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BinaryOperator;
import java.util.function.Predicate;

/**
 * 整份存取的几样数据（习惯、每周目标、日记标题、健康）怎么合（纯函数部分，可单测）。
 *
 * 两处要防盖掉：
 * 1. 两台手机之间——{@link #merge}，base 是上次同步时云端的样子，见 {@link SyncBase}。
 * 2. 同一台手机里，页面拿着打开时的那份慢慢改、同步在后台换过盘——{@link #remember}
 *    记下读出来时的样子，存回去时 {@link #rebase} 只把页面真正改过的地方盖上去。
 */
final class DocMerge {

    private DocMerge() {}

    /** 只有「自读遍数」是一次次加上去的；别的格子是填的数和是否，后写为准。 */
    static Predicate<List<String>> habitCounter(JSONObject a, JSONObject b) {
        Set<String> read = new HashSet<>();
        addReadHabits(read, a);
        addReadHabits(read, b);
        return p -> p.size() == 3 && p.get(0).equals("logs") && read.contains(p.get(2));
    }

    private static void addReadHabits(Set<String> out, JSONObject root) {
        JSONArray a = root == null ? null : root.optJSONArray("habits");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject h = a.optJSONObject(i);
            if (h != null && "read".equals(h.optString("type"))) out.add(h.optString("id"));
        }
    }

    /**
     * 本机＋云端合成一份。没有 base（这台第一次同步），或本机那份像是丢了（读坏了、被清空），
     * 就走原来的并集合并——宁可多留，不能拿空的去删云端。
     */
    static JSONObject merge(JSONObject base, JSONObject local, JSONObject remote,
                            BinaryOperator<JSONObject> union, Predicate<List<String>> counter) {
        if (local == null) return remote;
        if (remote == null) return local;
        if (base == null || wiped(base, local)) return union.apply(local, remote);
        return Merge3.merge(base, local, remote, counter);
    }

    static boolean wiped(JSONObject base, JSONObject local) {
        return hasContent(base) && !hasContent(local);
    }

    private static boolean hasContent(JSONObject o) {
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (k.equals("morning")) continue; // 空壳里也有默认的晨间设置
            Object v = o.opt(k);
            if (v instanceof JSONObject && ((JSONObject) v).length() > 0) return true;
            if (v instanceof JSONArray && ((JSONArray) v).length() > 0) return true;
        }
        return false;
    }

    /** 整份写盘：先写临时文件再改名，写到一半进程没了也不会留下半份。 */
    static void writeWhole(File f, String content) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) throw new IOException("rename failed: " + f.getName());
    }

    // ---------------- 页面拿着旧的一份存回来 ----------------

    private static final WeakHashMap<JSONObject, String> SEEN = new WeakHashMap<>();

    /** 读出来的这份，记下当时的样子。 */
    static synchronized void remember(JSONObject root) {
        if (root != null) SEEN.put(root, root.toString());
    }

    /** root 是从 was 合出来的。 */
    static synchronized void rememberAs(JSONObject root, JSONObject was) {
        if (root != null && was != null) SEEN.put(root, was.toString());
    }

    /**
     * 要把 root 写盘了，而盘上现在是 file：盘上从 root 读出之后换过的话，
     * 只把 root 这边改过的合上去，结果就地写回 root。
     */
    static synchronized void rebase(JSONObject root, JSONObject file, Predicate<List<String>> counter) {
        String seen = SEEN.get(root);
        if (seen == null || file == null) return;
        try {
            JSONObject was = new JSONObject(seen);
            if (SettingsMerge.same(was, file) || wiped(was, file)) return;
            JSONObject merged = Merge3.merge(was, root, file, counter);
            java.util.List<String> keys = new java.util.ArrayList<>();
            java.util.Iterator<String> it = root.keys();
            while (it.hasNext()) keys.add(it.next());
            for (String k : keys) root.remove(k);
            it = merged.keys();
            while (it.hasNext()) {
                String k = it.next();
                root.put(k, merged.get(k));
            }
        } catch (Exception ignored) { }
    }
}
