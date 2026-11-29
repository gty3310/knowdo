package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 聊天记录（v1.22.0）：只存本机 SharedPreferences，永不上云（v1 口径）。
 * 按对话分键存：任务对话 key＝任务 id，通用对话 key＝"general"。
 * 每条消息：role（user/assistant）、text（展示正文，提案块已剥离）、
 * proposal（提案 JSON 原文，可空）、propKind（提案类型：task / schedule，v1.23.0 加，
 * 旧记录无此键一律按 task 读）、propState（0 无提案 / 1 待决定 / 2 已应用 / 3 已忽略）。
 * 提案状态随消息一起存，历史重开时卡片按存下时的状态渲染，应用过的不再重复应用。
 * v1.24.0：聊天升为底部页签「聊聊」，记录改为统一一条主线（key＝"main"）——页签、
 * 任务入口、结束页内嵌聊天区共用同一条；AI 主动消息（分神/超时）也落这条，带
 * origin 标记（distraction / overtime）在气泡旁小字标来源。v1.22/v1.23 的按任务
 * 分键旧记录不迁移、不删除，原样留在 prefs 里。propKind 再加 setting（设置提案）。
 */
public final class ChatStore {
    private static final String PREF = "chat_history";
    public static final String GENERAL = "general";
    /** 统一聊天主线（v1.24.0）：「聊聊」页签展示的就是这一条。 */
    public static final String MAIN = "main";

    /** 主动消息来源标记（Msg.origin）。 */
    public static final String ORIGIN_DISTRACTION = "distraction";
    public static final String ORIGIN_OVERTIME = "overtime";

    /** 主线变更监听：主动消息在别的组件落账时，打开着的聊天界面跟着刷新。 */
    public interface ChangeListener { void onMainChanged(); }

    private static final List<ChangeListener> LISTENERS = new ArrayList<>();

    public static void addChangeListener(ChangeListener l) {
        if (!LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void removeChangeListener(ChangeListener l) { LISTENERS.remove(l); }

    private static void notifyMainChanged() {
        for (ChangeListener l : new ArrayList<>(LISTENERS)) {
            try { l.onMainChanged(); } catch (Exception ignored) { }
        }
        notifyKeyChanged(MAIN);
    }

    // ---------------- 场次变更监听（v2.12.0：按 key） ----------------

    private static final java.util.Map<String, List<ChangeListener>> KEY_LISTENERS =
            new java.util.HashMap<>();

    /** 监听某一条分键历史的落账（任务场面板用）；主线请用 addChangeListener。 */
    public static void addKeyListener(String key, ChangeListener l) {
        List<ChangeListener> ls = KEY_LISTENERS.get(key);
        if (ls == null) { ls = new ArrayList<>(); KEY_LISTENERS.put(key, ls); }
        if (!ls.contains(l)) ls.add(l);
    }

    public static void removeKeyListener(String key, ChangeListener l) {
        List<ChangeListener> ls = KEY_LISTENERS.get(key);
        if (ls != null) ls.remove(l);
    }

    private static void notifyKeyChanged(String key) {
        List<ChangeListener> ls = KEY_LISTENERS.get(key);
        if (ls == null) return;
        for (ChangeListener l : new ArrayList<>(ls)) {
            try { l.onMainChanged(); } catch (Exception ignored) { }
        }
    }

    // ---------------- 已看状态变更广播（v2.13.1） ----------------
    // markSeen 是「某场未读清零」的唯一写点（打开场、手动切换任务完成状态
    // 都汇到这里）；显示未读的宿主（场次列表、页签角标、悬浮角标）订阅本
    // 广播统一刷新，不再逐入口补——以前列表行数字不跟上就是缺了这一路。

    private static final List<ChangeListener> SEEN_LISTENERS = new ArrayList<>();

    public static void addSeenListener(ChangeListener l) {
        if (!SEEN_LISTENERS.contains(l)) SEEN_LISTENERS.add(l);
    }

    public static void removeSeenListener(ChangeListener l) { SEEN_LISTENERS.remove(l); }

    private static void notifySeenChanged() {
        for (ChangeListener l : new ArrayList<>(SEEN_LISTENERS)) {
            try { l.onMainChanged(); } catch (Exception ignored) { }
        }
    }

    /** 主动消息来源的小字标签（没有来源返回 null）。 */
    public static String originLabel(String origin) {
        if (ORIGIN_DISTRACTION.equals(origin)) return Strings.en() ? "While distracted" : "分神时";
        if (ORIGIN_OVERTIME.equals(origin)) return Strings.en() ? "At time-up" : "超时时";
        return null;
    }

    public static final int PROP_NONE = 0;
    public static final int PROP_PENDING = 1;
    public static final int PROP_APPLIED = 2;
    public static final int PROP_DISMISSED = 3;

    private ChatStore() { }

    public static final class Msg {
        public String role = "user";   // user / assistant
        public String text = "";
        public String proposal;        // 提案 JSON 原文；null＝无提案
        public String propKind = "task"; // 提案类型：task / schedule / setting（v1.24.0 加 setting）
        public int propState = PROP_NONE;
        public String origin;          // 主动消息来源（v1.24.0）：distraction / overtime；普通消息为 null
        public boolean propFailed;     // 围栏出现但没解析成提案（v2.13.2）：正文尾行明说＋渲染「重新生成」钮

        public Msg() { }
        public Msg(String role, String text) { this.role = role; this.text = text; }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("r", role);
            o.put("t", text);
            if (proposal != null) o.put("p", proposal);
            if (!"task".equals(propKind)) o.put("k", propKind);
            o.put("s", propState);
            if (origin != null) o.put("o", origin);
            if (propFailed) o.put("f", true);
            return o;
        }

        static Msg fromJson(JSONObject o) {
            Msg m = new Msg();
            m.role = o.optString("r", "user");
            m.text = o.optString("t", "");
            m.proposal = o.isNull("p") ? null : o.optString("p", null);
            if (m.proposal != null && m.proposal.isEmpty()) m.proposal = null;
            m.propKind = o.optString("k", "task");
            m.propState = o.optInt("s", m.proposal == null ? PROP_NONE : PROP_PENDING);
            m.origin = o.isNull("o") ? null : o.optString("o", null);
            if (m.origin != null && m.origin.isEmpty()) m.origin = null;
            m.propFailed = o.optBoolean("f", false);
            return m;
        }
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static List<Msg> load(Context c, String key) {
        List<Msg> out = new ArrayList<>();
        String s = sp(c).getString("hist_" + key, null);
        if (s == null || s.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) out.add(Msg.fromJson(arr.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    public static void save(Context c, String key, List<Msg> msgs) {
        try {
            JSONArray arr = new JSONArray();
            for (Msg m : msgs) arr.put(m.toJson());
            sp(c).edit().putString("hist_" + key, arr.toString()).apply();
        } catch (Exception ignored) { }
        if (!MAIN.equals(key)) notifyKeyChanged(key);
    }

    /** 现有历史键清单（v2.12.0 场次发现用）：hist_ 前缀且内容非空的键。 */
    public static List<String> historyKeys(Context c) {
        List<String> out = new ArrayList<>();
        for (String k : sp(c).getAll().keySet()) {
            if (!k.startsWith("hist_")) continue;
            String key = k.substring("hist_".length());
            if (!load(c, key).isEmpty()) out.add(key);
        }
        return out;
    }

    /** 往任意一场尾部追加一条（v2.12.0）：主线走 appendToMain 原路，其余读最新、追加、裁 120、存盘并通知该场监听。 */
    public static synchronized void appendToKey(Context c, String key, Msg m) {
        if (MAIN.equals(key)) { appendToMain(c, m); return; }
        List<Msg> ms = load(c, key);
        ms.add(m);
        while (ms.size() > 120) ms.remove(0);
        save(c, key, ms);
    }

    // ---------------- 统一主线（v1.24.0） ----------------

    public static List<Msg> loadMain(Context c) { return load(c, MAIN); }

    /** 存主线并广播变更（写方自己也会收到，靠内容比对认出是自己写的不重画）。 */
    public static void saveMain(Context c, List<Msg> msgs) {
        save(c, MAIN, msgs);
        notifyMainChanged();
    }

    /** 往主线尾部追加一条（主动消息落账走这里）：读最新、追加、裁到最近 120 条、存盘广播。 */
    public static synchronized void appendToMain(Context c, Msg m) {
        List<Msg> ms = load(c, MAIN);
        ms.add(m);
        while (ms.size() > 120) ms.remove(0);
        save(c, MAIN, ms);
        notifyMainChanged();
    }

    /** 删掉某一条分键历史（v2.6.0：demo 场次删除走这里）。 */
    public static void deleteHistory(Context c, String key) {
        sp(c).edit().remove("hist_" + key).apply();
    }

    /** 设置里的一键清除：删掉全部对话记录（所有任务的 + 通用的 + 主线）。 */
    public static void clearAll(Context c) {
        SharedPreferences.Editor e = sp(c).edit();
        for (String k : sp(c).getAll().keySet()) {
            if (k.startsWith("hist_")) e.remove(k);
            if (k.startsWith("seen_")) e.remove(k);
        }
        e.remove(KEY_SEEN_MAIN);
        e.apply();
        notifyMainChanged();
        notifySeenChanged();
    }

    // ---------------- 主线未读（v1.27.0：聊聊页签红点角标） ----------------

    /** 已看到的主线消息条数（下标口径：seen 之前都看过）。只存本机，不必上云。 */
    private static final String KEY_SEEN_MAIN = "seen_main_count";

    /**
     * 主线里还没看的 AI 消息条数：下标 ≥ seen 的 assistant 消息。
     * 第一次算时（从未记过 seen）以当前全量为已看——不给历史消息补挂红点；
     * 列表被裁短/清过导致 seen 超界时就地收敛到当前长度。
     */
    public static int unreadMainCount(Context c) {
        List<Msg> ms = load(c, MAIN);
        SharedPreferences p = sp(c);
        if (!p.contains(KEY_SEEN_MAIN)) {
            p.edit().putInt(KEY_SEEN_MAIN, ms.size()).apply();
            return 0;
        }
        int seen = p.getInt(KEY_SEEN_MAIN, 0);
        if (seen > ms.size()) {
            seen = ms.size();
            p.edit().putInt(KEY_SEEN_MAIN, seen).apply();
        }
        int n = 0;
        for (int i = seen; i < ms.size(); i++) {
            if ("assistant".equals(ms.get(i).role)) n++;
        }
        return n;
    }

    /** 标记主线全部已看（进入聊聊页签时调用，红点清零）。 */
    public static void markMainSeen(Context c) {
        sp(c).edit().putInt(KEY_SEEN_MAIN, load(c, MAIN).size()).apply();
        notifySeenChanged();
    }

    // ---------------- 按场未读（v2.12.0） ----------------

    /**
     * 某一场的未看 AI 消息条数。主线沿用 unreadMainCount 的既有口径与存储键；
     * 其余场用 seen_<key> 记已看条数，第一次算时以当前全量为已看（不给历史补挂红点），
     * 列表被裁短导致 seen 超界时就地收敛。
     */
    public static int unreadCount(Context c, String key) {
        if (MAIN.equals(key)) return unreadMainCount(c);
        List<Msg> ms = load(c, key);
        SharedPreferences p = sp(c);
        String sk = "seen_" + key;
        if (!p.contains(sk)) {
            p.edit().putInt(sk, ms.size()).apply();
            return 0;
        }
        int seen = p.getInt(sk, 0);
        if (seen > ms.size()) {
            seen = ms.size();
            p.edit().putInt(sk, seen).apply();
        }
        int n = 0;
        for (int i = seen; i < ms.size(); i++) {
            if ("assistant".equals(ms.get(i).role)) n++;
        }
        return n;
    }

    /** 标记某一场全部已看（打开该场时调用）。 */
    public static void markSeen(Context c, String key) {
        if (MAIN.equals(key)) { markMainSeen(c); return; }
        sp(c).edit().putInt("seen_" + key, load(c, key).size()).apply();
        notifySeenChanged();
    }
}
