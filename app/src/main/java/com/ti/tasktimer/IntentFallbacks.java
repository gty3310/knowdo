package com.ti.tasktimer;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 离线意图管线的兜底一至六（v2.21.0）：与桌面验证第三轮定稿（S6 管线）
 * 逐条同口径移植自 run_eval_r2.py / run_eval_r3.py——
 * 兜底一 取第一个完整 JSON（评测里 grammar 约束在原生采样层，这里再兜一遍提取）；
 * 兜底二 名单模糊归一（精确→归一等值→拼音等值→子串→编辑距离）；
 * 兜底三 证据核查降级（原句里找不到任务名线索的硬猜一律降 low 摆清单）；
 * 兜底四 多候选并列降级（含嵌套名去重，只留最长命中）；
 * 兜底五 非指令句式降级（强标记优先于意愿词）；
 * 兜底六 分数词确定性解析覆盖 percent（取原句最后一个分数表达）。
 * 纯逻辑（只依赖 org.json），桌面 JVM 单测与 App 共用同一份实现。
 */
public final class IntentFallbacks {
    private IntentFallbacks() { }

    private static final String[] ACTIONS = {
            "add_time", "pause_current", "start_task", "list_tasks",
            "done_next", "stop_all", "unknown"};

    // ---------------- 兜底五词表（与 r3 附录逐字一致） ----------------
    public static final String[] STRONG_NONIMP = {
            "还没", "没想好", "未想好", "是不是", "还要多久", "要多久", "先做哪个"};
    public static final String[] QUESTION_MARKERS = {
            "吗", "？", "?", "来着", "哪个", "什么", "多少", "几"};
    public static final String[] VOLITION = {
            "开始", "换成", "换个", "换", "帮我", "我要", "我想", "想",
            "给我", "打开", "去", "先把", "先去", "先做", "接下来",
            "加", "暂停", "停", "选", "挑", "做"};

    public static boolean hasVolition(String s) {
        if (s == null) return false;
        for (String m : VOLITION) if (s.contains(m)) return true;
        return false;
    }

    /** 非指令句式判定（兜底五）：强标记命中即是；弱疑问标记须同时无意愿标记。 */
    public static boolean isNonImperative(String s) {
        if (s == null) return false;
        for (String m : STRONG_NONIMP) if (s.contains(m)) return true;
        boolean q = false;
        for (String m : QUESTION_MARKERS) if (s.contains(m)) { q = true; break; }
        return q && !hasVolition(s);
    }

    // ---------------- 兜底一：取第一个完整 JSON ----------------

    /** 大括号平衡扫描，只取第一个完整对象；解不出或 action 非法返回 null。 */
    public static JSONObject extractFirstJson(String text) {
        if (text == null) return null;
        int start = text.indexOf('{');
        if (start < 0) return null;
        int depth = 0;
        boolean inStr = false, esc = false;
        for (int i = start; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (ch == '\\') esc = true;
                else if (ch == '"') inStr = false;
                continue;
            }
            if (ch == '"') inStr = true;
            else if (ch == '{') depth++;
            else if (ch == '}') {
                depth--;
                if (depth == 0) {
                    try {
                        JSONObject o = new JSONObject(text.substring(start, i + 1));
                        String a = o.optString("action", "");
                        for (String ok : ACTIONS) if (ok.equals(a)) return o;
                    } catch (Exception ignored) { }
                    return null;
                }
            }
        }
        return null;
    }

    // ---------------- 兜底二：名单模糊归一 ----------------

    private static final class Match {
        String matched;
        final List<String> candidates = new ArrayList<>();
    }

    /** 与评测 match_task 同序：精确→归一等值→拼音等值→子串→编辑距离阈值。 */
    static Match matchTask(String query, List<String> tasks) {
        Match r = new Match();
        if (query == null) return r;
        if (tasks.contains(query)) { r.matched = query; return r; }
        String nq = IntentText.norm(query);
        if (nq.isEmpty()) return r;
        String pq = IntentText.pinyin(nq);
        List<String> nts = new ArrayList<>(tasks.size());
        List<String> pts = new ArrayList<>(tasks.size());
        for (String t : tasks) {
            String nt = IntentText.norm(t);
            nts.add(nt);
            pts.add(IntentText.pinyin(nt));
        }
        for (int pass = 0; pass < 2; pass++) {
            String q = pass == 0 ? nq : pq;
            List<String> hits = new ArrayList<>();
            for (int i = 0; i < tasks.size(); i++) {
                String v = pass == 0 ? nts.get(i) : pts.get(i);
                if (!q.isEmpty() && v.equals(q)) hits.add(tasks.get(i));
            }
            if (hits.size() == 1) { r.matched = hits.get(0); return r; }
            if (hits.size() > 1) { r.candidates.addAll(hits); return r; }
        }
        List<String> sub = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            String nt = nts.get(i);
            if (!nt.isEmpty() && (nq.contains(nt) || nt.contains(nq))) sub.add(tasks.get(i));
        }
        if (sub.size() == 1) { r.matched = sub.get(0); return r; }
        if (sub.size() > 1) { r.candidates.addAll(sub); return r; }
        int bestD = Integer.MAX_VALUE;
        List<String> within = new ArrayList<>();
        List<int[]> scored = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            int d = Math.min(IntentText.editDist(nq, nts.get(i)),
                    IntentText.editDist(pq, pts.get(i)));
            int thr = nts.get(i).length() <= 4 ? 1 : 2;
            scored.add(new int[]{d, i});
            if (d <= thr) {
                if (d < bestD) { bestD = d; within.clear(); }
                if (d == bestD) within.add(tasks.get(i));
            }
        }
        if (!within.isEmpty()) {
            if (within.size() == 1) { r.matched = within.get(0); return r; }
            r.candidates.addAll(within);
            return r;
        }
        // 与评测口径逐字对齐：按 (距离, 阈值, 标题字典序) 取最近两个当候选
        List<int[]> full = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            int d = Math.min(IntentText.editDist(nq, nts.get(i)),
                    IntentText.editDist(pq, pts.get(i)));
            int thr = nts.get(i).length() <= 4 ? 1 : 2;
            full.add(new int[]{d, thr, i});
        }
        full.sort((a, b) -> {
            if (a[0] != b[0]) return Integer.compare(a[0], b[0]);
            if (a[1] != b[1]) return Integer.compare(a[1], b[1]);
            return tasks.get(a[2]).compareTo(tasks.get(b[2]));
        });
        for (int i = 0; i < Math.min(2, full.size()); i++) {
            r.candidates.add(tasks.get(full.get(i)[2]));
        }
        return r;
    }

    // ---------------- 管线总装（S6） ----------------

    /**
     * 把模型原始输出跑完整条 S6 管线，得到最终意图。
     * raw 为空/解不出 → unknown。tasks 是本地候选任务名（原名，顺序即名单顺序）。
     */
    public static IntentResult runPipeline(String raw, String sentence, List<String> tasks) {
        IntentResult out = new IntentResult();
        JSONObject o = extractFirstJson(raw);
        if (o == null) return out;
        // clean_null：task 是字符串 "null"/"None"/空 → 置空
        String task = o.isNull("task") ? null : o.optString("task", null);
        if (task != null && (task.trim().equals("null") || task.trim().equals("None")
                || task.trim().isEmpty())) task = null;
        out.action = o.optString("action", "unknown");
        out.task = task;
        out.confidence = o.isNull("confidence") ? null : o.optString("confidence", null);
        if (o.has("minutes") && !o.isNull("minutes")) out.minutes = o.optInt("minutes");
        if (o.has("percent") && !o.isNull("percent")) out.percent = o.optInt("percent");
        if (o.has("candidates") && !o.isNull("candidates")) {
            try {
                org.json.JSONArray arr = o.getJSONArray("candidates");
                for (int i = 0; i < arr.length(); i++) out.candidates.add(arr.getString(i));
            } catch (Exception ignored) { }
        }
        applyFix2(out, tasks);
        applyFix3(out, sentence);
        applyFix4(out, sentence, tasks);
        applyFix5(out, sentence);
        applyFix6(out, sentence);
        return out;
    }

    /** 兜底二：start_task 的 task 对名单归一；归不到就降 low 并给候选。 */
    static void applyFix2(IntentResult o, List<String> tasks) {
        if (!"start_task".equals(o.action)) return;
        Match m = matchTask(o.task, tasks);
        if (m.matched != null) {
            o.task = m.matched;
            if (o.confidence == null) o.confidence = "low";
        } else {
            o.task = null;
            o.confidence = "low";
            if (!m.candidates.isEmpty()) {
                o.candidates.clear();
                o.candidates.addAll(m.candidates);
            }
        }
    }

    /** 兜底三：原句无证据的硬猜降级为摆清单。 */
    static void applyFix3(IntentResult o, String sentence) {
        if (!"start_task".equals(o.action) || o.task == null) return;
        if (IntentText.hasEvidence(sentence, o.task)) return;
        String from = o.task;
        o.task = null;
        o.confidence = "low";
        o.candidates.clear();
        o.candidates.add(from);
    }

    /** 强证据命中集合（兜底四用）：子串命中（原文/拼音）＋嵌套名去重只留最长。 */
    public static List<String> evidenceTasks(String sentence, List<String> tasks) {
        List<String> ev = new ArrayList<>();
        for (String t : tasks) if (IntentText.strongEvidence(sentence, t)) ev.add(t);
        List<String> kept = new ArrayList<>();
        for (String t : ev) {
            boolean nested = false;
            for (String u : ev) {
                if (u != t && IntentText.norm(u).contains(IntentText.norm(t))) {
                    nested = true;
                    break;
                }
            }
            if (!nested) kept.add(t);
        }
        return kept;
    }

    /** 兜底四：证据并列 ≥2 且模型独断 high → 降 low 摆清单。 */
    static void applyFix4(IntentResult o, String sentence, List<String> tasks) {
        if (!"start_task".equals(o.action) || o.task == null || !o.isHigh()) return;
        List<String> ev = evidenceTasks(sentence, tasks);
        if (ev.size() >= 2 && ev.contains(o.task)) {
            String from = o.task;
            o.task = null;
            o.confidence = "low";
            o.candidates.clear();
            o.candidates.addAll(ev);
            o.candidates.remove(from);
            o.candidates.add(0, from);
            // 候选按名单顺序（评测口径）：ev 本身即名单顺序，直接用 ev
            o.candidates.clear();
            o.candidates.addAll(ev);
        }
    }

    /** 兜底五：非指令句式——start_task 降摆清单，add_time 整体作废为 unknown。 */
    static void applyFix5(IntentResult o, String sentence) {
        if (!"start_task".equals(o.action) && !"add_time".equals(o.action)) return;
        if (!isNonImperative(sentence)) return;
        if ("start_task".equals(o.action)) {
            if (o.task == null && "low".equals(o.confidence)) return;
            String orig = o.task;
            o.task = null;
            o.confidence = "low";
            if (orig != null) {
                o.candidates.clear();
                o.candidates.add(orig);
            }
        } else {
            o.action = "unknown";
            o.minutes = null;
            o.percent = null;
        }
    }

    // ---------------- 兜底六：分数词确定性解析 ----------------

    private static final Pattern P_NUM_PCT = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*[%％]");
    private static final Pattern P_BAIFEN = Pattern.compile("百分之\\s*(\\d+|[一二两三四五六七八九十]+)");
    private static final Pattern P_FENZHI = Pattern.compile("([一二三四五六七八九十])分之([一二两三四五六七八九])");
    private static final Pattern P_CHENG = Pattern.compile("([一二三四五六七八九])成");

    static Integer cn2int(String s) {
        if (s == null || s.isEmpty()) return null;
        java.util.Map<Character, Integer> m = new java.util.HashMap<>();
        String digits = "一二三四五六七八九";
        for (int i = 0; i < digits.length(); i++) m.put(digits.charAt(i), i + 1);
        m.put('两', 2);
        m.put('十', 10);
        if (s.length() == 1) return m.get(s.charAt(0));
        if (s.length() == 2 && s.charAt(0) == '十') {
            Integer u = m.get(s.charAt(1));
            return u == null ? null : 10 + u;
        }
        if (s.length() == 2 && s.charAt(1) == '十') {
            Integer t = m.get(s.charAt(0));
            return t == null ? null : t * 10;
        }
        if (s.length() == 3 && s.charAt(1) == '十') {
            Integer t = m.get(s.charAt(0)), u = m.get(s.charAt(2));
            return (t == null || u == null) ? null : t * 10 + u;
        }
        return null;
    }

    private static int cnDigit(char ch) {
        switch (ch) {
            case '一': return 1;
            case '二': case '两': return 2;
            case '三': return 3;
            case '四': return 4;
            case '五': return 5;
            case '六': return 6;
            case '七': return 7;
            case '八': return 8;
            case '九': return 9;
            case '十': return 10;
            default: return -1;
        }
    }

    /** 取原句最后一个分数/百分比表达的值（改口取最后说法）；没有返回 null。 */
    public static Integer parsePercent(String sentence) {
        if (sentence == null) return null;
        List<double[]> hits = new ArrayList<>(); // [pos, value]
        Matcher m = P_NUM_PCT.matcher(sentence);
        while (m.find()) hits.add(new double[]{m.start(), Double.parseDouble(m.group(1))});
        m = P_BAIFEN.matcher(sentence);
        while (m.find()) {
            String v = m.group(1);
            Double val = null;
            if (v.matches("\\d+")) val = Double.parseDouble(v);
            else {
                Integer cv = cn2int(v);
                if (cv != null) val = (double) cv;
            }
            if (val != null) hits.add(new double[]{m.start(), val});
        }
        m = P_FENZHI.matcher(sentence);
        while (m.find()) {
            int den = cnDigit(m.group(1).charAt(0));
            int num = cnDigit(m.group(2).charAt(0));
            if (den > 0 && num > 0) hits.add(new double[]{m.start(), num * 100.0 / den});
        }
        int idx = sentence.indexOf("一半");
        while (idx >= 0) {
            hits.add(new double[]{idx, 50});
            idx = sentence.indexOf("一半", idx + 1);
        }
        m = P_CHENG.matcher(sentence);
        while (m.find()) {
            int d = cnDigit(m.group(1).charAt(0));
            if (d > 0) hits.add(new double[]{m.start(), d * 10.0});
        }
        if (hits.isEmpty()) return null;
        hits.sort((a, b) -> Double.compare(a[0], b[0]));
        return (int) Math.round(hits.get(hits.size() - 1)[1]);
    }

    /** 兜底六：add_time 的 percent 以确定性解析为准，抽到值就删 minutes。 */
    static void applyFix6(IntentResult o, String sentence) {
        if (!"add_time".equals(o.action)) return;
        Integer p = parsePercent(sentence);
        if (p == null) return;
        if (o.percent != null && o.percent.equals(p) && o.minutes == null) return;
        o.minutes = null;
        o.percent = p;
    }

    /** 候选去重保序（执行层摆清单时用）。 */
    public static List<String> dedup(List<String> in) {
        return new ArrayList<>(new LinkedHashSet<>(in));
    }
}
