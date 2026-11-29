package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 聊天场次索引（v2.12.0「聊天按场存」）：ChatStore 只管每场的消息本体，
 * 这一层管场次元数据——标题、所属任务、创建/最后消息时间、星标。
 * 只存本机 prefs（chat_sessions），不上云，与聊天本体同一口径。
 *
 * 场次键约定（与 ChatStore 的 hist_ 键同名）：
 * - 主线场：key＝"main"，常驻，用户主动开的聊天都归这场，标题「随便聊聊」
 * - 任务场：key＝任务 id——与 v1.22/v1.23 按任务分键的旧记录同键，
 *   旧记录不迁移、不删除，sync 发现后直接就是该任务场的历史
 * - 旧通用场：key＝"general"（v1.22 时代的通用对话），有记录才出现
 * - 演示场：key＝demo_*，内容与删除归 DemoChats 管，这层只并入列表与星标
 *
 * sync 口径：每次读列表前轻量对齐一次——发现新键、剪掉历史已空的
 * 非主线真实场、任务场标题跟任务现名走；星标与时间一经写入不被 sync 覆盖。
 * 旧记录没有时间戳：被发现时 createdAt/lastAt 先记发现时刻，之后每次
 * 落账 touch 更新 lastAt，列表分组从此按真实活动时间走。
 */
public final class ChatSessions {
    private static final String PREF = "chat_sessions";
    private static final String KEY_INDEX = "index";

    public static final String KIND_MAIN = "main";
    public static final String KIND_TASK = "task";
    public static final String KIND_GENERAL = "general";
    public static final String KIND_DEMO = "demo";

    public static final class Session {
        public String key;
        public String kind;
        public String taskId;      // 任务场才有
        public String title;       // 缓存标题（任务场以任务现名为准，缓存只兜底）
        public long createdAt;
        public long lastAt;
        public boolean star;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("key", key);
            o.put("kind", kind);
            if (taskId != null) o.put("task", taskId);
            o.put("title", title == null ? "" : title);
            o.put("created", createdAt);
            o.put("last", lastAt);
            o.put("star", star);
            return o;
        }

        static Session fromJson(JSONObject o) {
            Session s = new Session();
            s.key = o.optString("key", "");
            s.kind = o.optString("kind", KIND_TASK);
            s.taskId = o.isNull("task") ? null : o.optString("task", null);
            if (s.taskId != null && s.taskId.isEmpty()) s.taskId = null;
            s.title = o.optString("title", "");
            s.createdAt = o.optLong("created", 0);
            s.lastAt = o.optLong("last", s.createdAt);
            s.star = o.optBoolean("star", false);
            return s;
        }
    }

    private ChatSessions() { }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static List<Session> loadRaw(Context c) {
        List<Session> out = new ArrayList<>();
        String s = sp(c).getString(KEY_INDEX, null);
        if (s == null || s.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) out.add(Session.fromJson(arr.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    private static void saveRaw(Context c, List<Session> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Session s : list) arr.put(s.toJson());
            sp(c).edit().putString(KEY_INDEX, arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static Session find(List<Session> list, String key) {
        for (Session s : list) if (s.key.equals(key)) return s;
        return null;
    }

    // ---------------- 对齐（发现/修剪/标题） ----------------

    /** 读列表前调：把索引与 ChatStore 现有历史、任务现名、demo 现状对齐。 */
    public static synchronized List<Session> sync(Context c) {
        DemoChats.ensureSeeded(c);
        TaskStore store = new TaskStore(c);
        long now = System.currentTimeMillis();
        List<Session> list = loadRaw(c);
        boolean dirty = false;

        // 主线场常驻
        if (find(list, ChatStore.MAIN) == null) {
            Session s = new Session();
            s.key = ChatStore.MAIN;
            s.kind = KIND_MAIN;
            s.title = Strings.chatMainTitle();
            s.createdAt = now;
            s.lastAt = now;
            list.add(s);
            dirty = true;
        }

        // 发现真实场次（旧分键记录直接成场）
        for (String key : ChatStore.historyKeys(c)) {
            if (ChatStore.MAIN.equals(key) || key.startsWith("demo_")) continue;
            if (find(list, key) != null) continue;
            Session s = new Session();
            s.key = key;
            s.createdAt = now;
            s.lastAt = now;
            if (ChatStore.GENERAL.equals(key)) {
                s.kind = KIND_GENERAL;
                s.title = Strings.chatLegacyGeneralTitle();
            } else {
                s.kind = KIND_TASK;
                s.taskId = key;
                TaskItem t = store.byId(key);
                s.title = t != null ? t.title : "";
            }
            list.add(s);
            dirty = true;
        }

        // demo 场次并入（星标初值取种子设定，之后以索引为准）
        for (DemoChats.Session d : DemoChats.visibleSessions(c)) {
            if (find(list, d.key) != null) continue;
            Session s = new Session();
            s.key = d.key;
            s.kind = KIND_DEMO;
            s.title = d.title();
            s.star = d.star;
            s.createdAt = now;
            s.lastAt = demoLastAt(d, now);
            list.add(s);
            dirty = true;
        }

        // 修剪与刷新
        List<Session> kept = new ArrayList<>();
        for (Session s : list) {
            if (KIND_DEMO.equals(s.kind)) {
                if (DemoChats.byKey(s.key) == null
                        || ChatStore.load(c, s.key).isEmpty()) { dirty = true; continue; }
                DemoChats.Session d = DemoChats.byKey(s.key);
                if (d != null && !d.title().equals(s.title)) { s.title = d.title(); dirty = true; }
            } else if (!KIND_MAIN.equals(s.kind)) {
                if (ChatStore.load(c, s.key).isEmpty()) { dirty = true; continue; }
                if (KIND_TASK.equals(s.kind) && s.taskId != null) {
                    TaskItem t = store.byId(s.taskId);
                    if (t != null && t.title != null && !t.title.equals(s.title)) {
                        s.title = t.title;
                        dirty = true;
                    }
                }
            }
            kept.add(s);
        }
        if (dirty || kept.size() != list.size()) saveRaw(c, kept);
        return kept;
    }

    /** demo 场次的列表时间：按种子标注的「今天/昨天/上周」折成近似时刻，只在建索引时用一次。 */
    private static long demoLastAt(DemoChats.Session d, long now) {
        String w = d.whenZh;
        long day = 24L * 3600 * 1000;
        if ("昨天".equals(w)) return now - day;
        if ("上周".equals(w)) return now - 3 * day;
        return now;
    }

    /** 展示用标题：任务场优先任务现名，主线固定口径，其余用缓存。 */
    public static String displayTitle(Context c, Session s) {
        if (KIND_MAIN.equals(s.kind)) return Strings.chatMainTitle();
        if (KIND_TASK.equals(s.kind) && s.taskId != null) {
            TaskItem t = new TaskStore(c).byId(s.taskId);
            if (t != null && t.title != null && !t.title.isEmpty()) return t.title;
            if (s.title != null && !s.title.isEmpty()) return s.title;
            return Strings.chatTaskGoneTitle();
        }
        return s.title == null || s.title.isEmpty() ? Strings.chatMainTitle() : s.title;
    }

    // ---------------- 写入（星标/活动时间/建场） ----------------

    public static synchronized void setStar(Context c, String key, boolean star) {
        List<Session> list = loadRaw(c);
        Session s = find(list, key);
        if (s == null) return;
        s.star = star;
        saveRaw(c, list);
    }

    public static synchronized boolean isStar(Context c, String key) {
        Session s = find(loadRaw(c), key);
        return s != null && s.star;
    }

    /** 某场有新落账时调：更新最后活动时间（场不存在则按任务场补建）。 */
    public static synchronized void touch(Context c, String key) {
        if (key == null || key.startsWith("demo_")) return;
        List<Session> list = loadRaw(c);
        Session s = find(list, key);
        long now = System.currentTimeMillis();
        if (s == null) {
            s = new Session();
            s.key = key;
            s.createdAt = now;
            if (ChatStore.MAIN.equals(key)) {
                s.kind = KIND_MAIN;
                s.title = Strings.chatMainTitle();
            } else if (ChatStore.GENERAL.equals(key)) {
                s.kind = KIND_GENERAL;
                s.title = Strings.chatLegacyGeneralTitle();
            } else {
                s.kind = KIND_TASK;
                s.taskId = key;
                TaskItem t = new TaskStore(c).byId(key);
                s.title = t != null ? t.title : "";
            }
            list.add(s);
        }
        s.lastAt = now;
        saveRaw(c, list);
    }

    /** 任务被聊起时建场（标题先记任务名，历史随后落账）。 */
    public static synchronized void ensureTaskSession(Context c, TaskItem t) {
        if (t == null || t.id == null) return;
        touch(c, t.id);
        List<Session> list = loadRaw(c);
        Session s = find(list, t.id);
        if (s != null && t.title != null && !t.title.equals(s.title)) {
            s.title = t.title;
            saveRaw(c, list);
        }
    }

    public static synchronized Session get(Context c, String key) {
        return find(sync(c), key);
    }

    /** 删掉一场索引（demo 删除时连带调；消息本体由 DemoChats 删）。 */
    public static synchronized void remove(Context c, String key) {
        List<Session> list = loadRaw(c);
        Session s = find(list, key);
        if (s == null) return;
        list.remove(s);
        saveRaw(c, list);
    }

    /** 全部场次未读之和（角标口径）：主线那份走 unreadMainCount 原函数。 */
    public static int totalUnread(Context c) {
        int n = 0;
        for (Session s : sync(c)) {
            if (KIND_DEMO.equals(s.kind)) continue;
            n += ChatStore.unreadCount(c, s.key);
        }
        return n;
    }

    /** 排序：星标在前，组内按最后活动时间倒序。 */
    public static List<Session> sorted(List<Session> list) {
        List<Session> out = new ArrayList<>(list);
        out.sort((a, b) -> {
            if (a.star != b.star) return a.star ? -1 : 1;
            return Long.compare(b.lastAt, a.lastAt);
        });
        return out;
    }

    /** 场次元数据快照（列表构建器用）：key → Session。 */
    public static Map<String, Session> byKey(List<Session> list) {
        Map<String, Session> m = new HashMap<>();
        for (Session s : list) m.put(s.key, s);
        return m;
    }
}
