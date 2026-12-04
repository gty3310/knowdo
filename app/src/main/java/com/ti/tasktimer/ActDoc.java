package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 行页「便签」文档（v2.20.0）：一份段落序列就是这页文档的全部账——标题、
 * 纯文字、圆点条目、任务引用。任务本体永远以 tasks 表（TaskStore）为唯一
 * 事实源，本文档只存「非任务行＋任务在文档里的顺序」；渲染时按任务现行
 * 状态出：任务被删/不在本页可见集里的引用自动剔除，没进文档的任务兜底
 * 追加到末尾（reconcile），不许丢任务。
 *
 * 本地先行：存 files/act_doc.json；云端走 user_state.act_doc（jsonb），
 * 由 SbSync 按探列降级纪律单独探测/拉取/回写——列未就绪只用本地，绝不
 * 报错、绝不进 USER_STATE_COLS。合并口径（用户定案）：单用户单文档，
 * updated_at 新者整份胜出，写回只动 act_doc 一列；tasks 本体不在此列。
 *
 * 本类的段落/解析/对账/绑定逻辑都是纯函数（只依赖 org.json），桌面 JVM
 * 单测 ActDocTest 钉住往返与边界。
 */
public final class ActDoc {

    private ActDoc() { }

    // ---- 段落类型（JSON 里 "t" 字段的取值） ----
    public static final String T_H1 = "h1";
    public static final String T_H2 = "h2";
    public static final String T_TEXT = "tx";
    public static final String T_BULLET = "b";
    public static final String T_TASK = "task";

    /** 一段文档。task 段用 taskId 引用任务；其余段用 text 存原文。 */
    public static final class Seg {
        public String type;
        public String text;    // h1/h2/text/bullet 的原文
        public String taskId;  // task 段的任务 id
        // 下面四项只在 parseMarkdown 的产物里有意义（编辑态退出时解析出的
        // 任务行字段），落盘 JSON 不带它们：
        public String pTitle;      // 任务行标题（标记已剥）
        public String pPriority;   // "must"/"important"/"leisure"；null＝行里没标（＝次要）
        public int pDuration = -1; // [N分] 解析值；-1＝行里没标
        public boolean pDone;      // [x] 为 true

        public Seg(String type) { this.type = type; }
        static Seg text(String type, String text) { Seg s = new Seg(type); s.text = text; return s; }
        static Seg task(String taskId) { Seg s = new Seg(T_TASK); s.taskId = taskId; return s; }
    }

    /** 任务的文档侧快照：生成 Markdown 与绑定算法只看这五样，不依赖 TaskItem。 */
    public static final class TaskLine {
        public final String id, title, priority;
        public final int duration;
        public final boolean done;
        public TaskLine(String id, String title, String priority, int duration, boolean done) {
            this.id = id; this.title = title; this.priority = priority;
            this.duration = duration; this.done = done;
        }
    }

    // ================= 纯逻辑：文档生成 =================

    /** 初版文档：只有任务引用，按给定的可见顺序排。 */
    public static List<Seg> fromTaskIds(List<String> idsInOrder) {
        List<Seg> out = new ArrayList<>();
        for (String id : idsInOrder) out.add(Seg.task(id));
        return out;
    }

    /**
     * 对账：剔除引用了已删/不在可见集任务的段；把还没进文档的可见任务
     * 按可见顺序追加到文档末尾；非任务段原样保留、相对顺序不动。
     */
    public static List<Seg> reconcile(List<Seg> segs, List<String> visibleIdsInOrder) {
        Set<String> visible = new HashSet<>(visibleIdsInOrder);
        Set<String> kept = new HashSet<>();
        List<Seg> out = new ArrayList<>();
        for (Seg s : segs) {
            if (T_TASK.equals(s.type)) {
                if (s.taskId == null || !visible.contains(s.taskId)) continue;
                if (!kept.add(s.taskId)) continue; // 同一任务在文档里只出现一次
                out.add(s);
            } else {
                out.add(s);
            }
        }
        for (String id : visibleIdsInOrder) {
            if (kept.add(id)) out.add(Seg.task(id));
        }
        return out;
    }

    /** 段落序列是否逐段相同（类型＋文本＋任务 id），给渲染期「变了才落盘」用。 */
    public static boolean segsEqual(List<Seg> a, List<Seg> b) {
        if (a == b) return true;
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Seg x = a.get(i), y = b.get(i);
            if (!eq(x.type, y.type) || !eq(x.text, y.text) || !eq(x.taskId, y.taskId)) return false;
        }
        return true;
    }

    private static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }

    /** 一行任务的 Markdown 形：- [ ] 标题 [必] [30分]（标记往返保真，见 parseTaskTail）。 */
    public static String taskLineText(String title, String priority, int duration, boolean done) {
        StringBuilder sb = new StringBuilder();
        sb.append(done ? "- [x] " : "- [ ] ");
        sb.append(title == null ? "" : title);
        if ("must".equals(priority)) sb.append(" [必]");
        else if ("important".equals(priority)) sb.append(" [重要]");
        else if ("leisure".equals(priority)) sb.append(" [休息]");
        if (duration > 0) sb.append(" [").append(duration).append("分]");
        return sb.toString();
    }

    /** 段落序列 → 编辑态原文（一行一段）。byId 给任务段的现行字段。 */
    public static String toMarkdown(List<Seg> segs, java.util.Map<String, TaskLine> byId) {
        StringBuilder sb = new StringBuilder();
        for (Seg s : segs) {
            if (sb.length() > 0) sb.append('\n');
            switch (s.type) {
                case T_H1: sb.append("# ").append(s.text == null ? "" : s.text); break;
                case T_H2: sb.append("## ").append(s.text == null ? "" : s.text); break;
                case T_BULLET: sb.append("- ").append(s.text == null ? "" : s.text); break;
                case T_TASK: {
                    TaskLine tl = byId.get(s.taskId);
                    if (tl == null) sb.append("- [ ] ");
                    else sb.append(taskLineText(tl.title, tl.priority, tl.duration, tl.done));
                    break;
                }
                default: sb.append(s.text == null ? "" : s.text); break;
            }
        }
        return sb.toString();
    }

    // ================= 纯逻辑：解析 =================

    private static final java.util.regex.Pattern TASK_LINE =
            java.util.regex.Pattern.compile("^-\\s*\\[( |x|X)\\]\\s?(.*)$");
    private static final java.util.regex.Pattern BULLET_LINE =
            java.util.regex.Pattern.compile("^[-*•]\\s+(.*)$");
    private static final java.util.regex.Pattern TAIL_MARK =
            java.util.regex.Pattern.compile("\\s*\\[(必|重要|休息|休闲|\\d{1,4}分钟|\\d{1,4}分)\\]\\s*$");

    /**
     * 剥任务行尾部的标记段：从行尾反复剥 [必]/[重要]/[休息]/[N分]，
     * 剥不动的方括号原样留在标题里（不许吞字）。返回 {标题, priority 或 null, duration 或 -1}。
     */
    public static Object[] parseTaskTail(String raw) {
        String title = raw == null ? "" : raw;
        String pri = null;
        int dur = -1;
        for (;;) {
            java.util.regex.Matcher m = TAIL_MARK.matcher(title);
            if (!m.find()) break;
            String g = m.group(1);
            if ("必".equals(g)) { if (pri == null) pri = "must"; }
            else if ("重要".equals(g)) { if (pri == null) pri = "important"; }
            else if ("休息".equals(g) || "休闲".equals(g)) { if (pri == null) pri = "leisure"; }
            else {
                if (dur < 0) {
                    String num = g.replace("分钟", "").replace("分", "");
                    try { dur = Integer.parseInt(num); } catch (Exception ignored) { }
                }
            }
            title = title.substring(0, m.start());
        }
        return new Object[]{title.trim(), pri, dur};
    }

    /** 编辑态全文 → 段落序列。空行不入段（文档模型一行一段）。 */
    public static List<Seg> parseMarkdown(String md) {
        List<Seg> out = new ArrayList<>();
        if (md == null) return out;
        for (String line : md.split("\n", -1)) {
            String s = line;
            if (s.trim().isEmpty()) continue;
            if (s.startsWith("## ")) { out.add(Seg.text(T_H2, s.substring(3))); continue; }
            if (s.startsWith("# ")) { out.add(Seg.text(T_H1, s.substring(2))); continue; }
            if (s.startsWith("##")) { out.add(Seg.text(T_H2, s.substring(2).trim())); continue; }
            if (s.startsWith("#")) { out.add(Seg.text(T_H1, s.substring(1).trim())); continue; }
            java.util.regex.Matcher tm = TASK_LINE.matcher(s);
            if (tm.matches()) {
                Seg seg = new Seg(T_TASK);
                seg.pDone = !" ".equals(tm.group(1));
                Object[] tail = parseTaskTail(tm.group(2));
                seg.pTitle = (String) tail[0];
                seg.pPriority = (String) tail[1];
                seg.pDuration = (Integer) tail[2];
                out.add(seg);
                continue;
            }
            java.util.regex.Matcher bm = BULLET_LINE.matcher(s);
            if (bm.matches()) { out.add(Seg.text(T_BULLET, bm.group(1))); continue; }
            out.add(Seg.text(T_TEXT, s));
        }
        return out;
    }

    /**
     * 绑定：把解析出的任务段逐个认回旧文档里的任务。
     * 第一遍按标题精确匹配（保住改序/改标记）；第二遍「改名」认领要过相似度
     * 闸——按文档顺序找第一个与新标题相像的旧任务认下。没有相似度闸的话，
     * 「删掉一行＋另加一行」会被误判成改名、把旧任务的计时历史串给新任务；
     * 认不下的解析段＝新任务（返回 null），没被认领的旧任务脱离文档（本体
     * 不删，reconcile 会按可见集把它兜底排回末尾，用户看得见、改得掉）。
     * 空标题的任务行不绑定（写回时整行跳过）。
     * 返回与 parsed 等长：元素是 task 段绑定的任务 id，非 task 段与新任务为 null。
     */
    public static List<String> bindTasks(List<Seg> parsed, List<TaskLine> oldDocTasksInOrder) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < parsed.size(); i++) out.add(null);
        List<TaskLine> pool = new ArrayList<>(oldDocTasksInOrder);
        // 第一遍：标题精确匹配
        for (int i = 0; i < parsed.size(); i++) {
            Seg s = parsed.get(i);
            if (!T_TASK.equals(s.type) || s.pTitle == null || s.pTitle.isEmpty()) continue;
            for (int j = 0; j < pool.size(); j++) {
                if (pool.get(j).title != null && pool.get(j).title.equals(s.pTitle)) {
                    out.set(i, pool.get(j).id);
                    pool.remove(j);
                    break;
                }
            }
        }
        // 第二遍：改名认领（相似度闸）
        for (int i = 0; i < parsed.size(); i++) {
            Seg s = parsed.get(i);
            if (!T_TASK.equals(s.type) || out.get(i) != null) continue;
            if (s.pTitle == null || s.pTitle.isEmpty()) continue;
            for (int j = 0; j < pool.size(); j++) {
                if (titleSimilar(s.pTitle, pool.get(j).title)) {
                    out.set(i, pool.get(j).id);
                    pool.remove(j);
                    break;
                }
            }
        }
        return out;
    }

    /** 标题相似：互为子串、最长公共子串 ≥2 字、或编辑距离相似度 ≥0.45，任一成立。 */
    public static boolean titleSimilar(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        if (a.contains(b) || b.contains(a)) return true;
        if (longestCommonSubstring(a, b) >= 2) return true;
        int max = Math.max(a.length(), b.length());
        return max > 0 && 1.0 - (double) levenshtein(a, b) / max >= 0.45;
    }

    private static int longestCommonSubstring(String a, String b) {
        int best = 0;
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                if (a.charAt(i - 1) == b.charAt(j - 1)) {
                    dp[i][j] = dp[i - 1][j - 1] + 1;
                    if (dp[i][j] > best) best = dp[i][j];
                }
            }
        }
        return best;
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev; prev = cur; cur = tmp;
        }
        return prev[b.length()];
    }

    // ================= JSON（落盘与云端同一形状） =================

    public static JSONObject toJson(List<Seg> segs, long updatedAtMs) {
        JSONObject root = new JSONObject();
        try {
            root.put("v", 1);
            root.put("updated_at", updatedAtMs);
            JSONArray arr = new JSONArray();
            for (Seg s : segs) {
                JSONObject o = new JSONObject();
                o.put("t", s.type);
                if (T_TASK.equals(s.type)) o.put("id", s.taskId == null ? "" : s.taskId);
                else o.put("x", s.text == null ? "" : s.text);
                arr.put(o);
            }
            root.put("segments", arr);
        } catch (Exception ignored) { }
        return root;
    }

    public static List<Seg> fromJson(JSONObject root) {
        List<Seg> out = new ArrayList<>();
        if (root == null) return out;
        JSONArray arr = root.optJSONArray("segments");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String t = o.optString("t", "");
            switch (t) {
                case T_H1: case T_H2: case T_TEXT: case T_BULLET:
                    out.add(Seg.text(t, o.optString("x", "")));
                    break;
                case T_TASK: {
                    String id = o.optString("id", "");
                    if (!id.isEmpty()) out.add(Seg.task(id));
                    break;
                }
                default: break;
            }
        }
        return out;
    }

    /** 合并（单用户单文档口径）：updated_at 新者整份胜出；同刻或本地无刻取本地。 */
    public static JSONObject merge(JSONObject local, JSONObject remote) {
        if (local == null) return remote;
        if (remote == null) return local;
        long lt = local.optLong("updated_at", 0);
        long rt = remote.optLong("updated_at", 0);
        return rt > lt ? remote : local;
    }

    // ================= 本地存储（files/act_doc.json，镜像 HealthStore 纪律） =================

    private static final String FILE = "act_doc.json";
    private static final String PREF = "act_doc_store";
    private static JSONObject cache;
    private static long cacheUpdatedAt = -1;

    private static File file(Context c) { return new File(c.getFilesDir(), FILE); }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean hasLocal(Context c) { return prefs(c).getBoolean("has_local", false); }

    public static synchronized JSONObject load(Context c) {
        if (cache != null) return cache;
        JSONObject root = null;
        try {
            File f = file(c);
            if (f.exists()) {
                String s = TaskStore.readAll(new FileInputStream(f));
                if (s != null && !s.trim().isEmpty()) root = new JSONObject(s);
            }
        } catch (Exception ignored) { }
        if (root == null) root = toJson(new ArrayList<>(), 0);
        cache = root;
        cacheUpdatedAt = root.optLong("updated_at", 0);
        return root;
    }

    /** 当前段落（渲染/编辑用）。 */
    public static synchronized List<Seg> loadSegs(Context c) { return fromJson(load(c)); }

    /** 落盘并更新 updated_at（用户编辑/对账变更走这里）。 */
    public static synchronized void saveSegs(Context c, List<Seg> segs) {
        JSONObject root = toJson(segs, System.currentTimeMillis());
        writeFile(c, root);
        cache = root;
        cacheUpdatedAt = root.optLong("updated_at", 0);
        prefs(c).edit().putBoolean("has_local", true).apply();
    }

    /** 云端合并结果落本地：不改 updated_at（saveQuiet 语义同 HealthStore）。 */
    public static synchronized void saveQuiet(Context c, JSONObject root) {
        if (root == null) return;
        writeFile(c, root);
        cache = root;
        cacheUpdatedAt = root.optLong("updated_at", 0);
        prefs(c).edit().putBoolean("has_local", true).apply();
    }

    /** 本机从未存过、采用云端整份。 */
    public static synchronized void adopt(Context c, JSONObject remote) {
        if (remote == null) return;
        try { saveQuiet(c, new JSONObject(remote.toString())); } catch (Exception ignored) { }
    }

    public static JSONObject toCloudJson(Context c) { return load(c); }

    private static void writeFile(Context c, JSONObject root) {
        try {
            FileOutputStream out = new FileOutputStream(file(c));
            out.write(root.toString().getBytes("UTF-8"));
            out.close();
        } catch (Exception ignored) { }
    }
}
