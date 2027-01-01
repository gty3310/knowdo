package com.ti.tasktimer.engine.block;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 历史退回（XINFA-BLOCKS 11.14，4c）：和现在差在哪、退回成什么样。纯 Java。
 *
 * - 差在哪用两版回读比，一行一句；名字和正文不在回读里，单列两行放在最前
 * - 比之前把旧版的开关状态换成现在的：退回不改开着关着，状态那一行不该算差别
 * - 退回只是拿旧版的内容存一个新版：id、开关、rev 用现在的，照样要校验和过门（由保存那一步做）
 */
public final class SpecHistory {

    /** 正文在比较里最多显示几个字，太长的截断。 */
    static final int BODY_PREVIEW = 40;

    public enum Kind { SAME, ADDED, REMOVED }

    public static final class Line {
        public final Kind kind;
        public final String text;

        Line(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }

        @Override public String toString() {
            return (kind == Kind.ADDED ? "+ " : kind == Kind.REMOVED ? "- " : "  ") + text;
        }
    }

    private SpecHistory() {}

    /** 拿来比的那几行：名字、正文开头、回读。 */
    public static List<String> lines(SpecReadback rb, XinfaSpec s, boolean en) {
        List<String> out = new ArrayList<>();
        out.add((en ? "Name: " : "名字：") + s.name());
        String body = s.body().trim().replace('\n', ' ');
        if (body.length() > BODY_PREVIEW) body = body.substring(0, BODY_PREVIEW) + "…";
        out.add((en ? "Text: " : "正文：") + (body.isEmpty() ? (en ? "(empty)" : "（空）") : body));
        out.addAll(rb.lines(s));
        return out;
    }

    /** 现在 now 退回到旧版 old 会差在哪：ADDED＝退回后会多出来的行，REMOVED＝退回后会没有的行。 */
    public static List<Line> diff(SpecReadback rb, XinfaSpec now, XinfaSpec old, boolean en) throws SpecException {
        XinfaSpec back = XinfaSpec.parse(revertJson(old, now));
        return diff(lines(rb, now, en), lines(rb, back, en));
    }

    /** 逐行比（最长公共子序列）。行数很少（几十行），平方的做法够用。 */
    public static List<Line> diff(List<String> from, List<String> to) {
        int n = from.size();
        int m = to.size();
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                lcs[i][j] = from.get(i).equals(to.get(j)) ? lcs[i + 1][j + 1] + 1
                        : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }
        List<Line> out = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < n && j < m) {
            if (from.get(i).equals(to.get(j))) {
                out.add(new Line(Kind.SAME, from.get(i)));
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                out.add(new Line(Kind.REMOVED, from.get(i++)));
            } else {
                out.add(new Line(Kind.ADDED, to.get(j++)));
            }
        }
        while (i < n) out.add(new Line(Kind.REMOVED, from.get(i++)));
        while (j < m) out.add(new Line(Kind.ADDED, to.get(j++)));
        return out;
    }

    /**
     * 退回到 old 会不会真改东西：比存着的内容（id、开关、rev 换成现在的，键按字母排），不比回读。
     * 回读里看不出提示词、卡片正文和按钮、正文 40 字以后，只比回读会说「和现在一样」、不给退回。
     */
    public static boolean sameContent(XinfaSpec now, XinfaSpec old) throws SpecException {
        try {
            return canon(new JSONObject(revertJson(old, now))).equals(canon(new JSONObject(now.toJson())));
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    /** JSON 的规范写法：对象的键排好序，数组照原顺序，数字按值写。 */
    static String canon(Object v) throws JSONException {
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            List<String> keys = new ArrayList<>();
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) keys.add(it.next());
            java.util.Collections.sort(keys);
            StringBuilder b = new StringBuilder("{");
            for (String k : keys) {
                if (b.length() > 1) b.append(',');
                b.append(JSONObject.quote(k)).append(':').append(canon(o.get(k)));
            }
            return b.append('}').toString();
        }
        if (v instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) v;
            StringBuilder b = new StringBuilder("[");
            for (int i = 0; i < a.length(); i++) {
                if (i > 0) b.append(',');
                b.append(canon(a.get(i)));
            }
            return b.append(']').toString();
        }
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            return d == Math.rint(d) && !Double.isInfinite(d) ? String.valueOf((long) d) : String.valueOf(d);
        }
        if (v instanceof String) return JSONObject.quote((String) v);
        return String.valueOf(v);
    }

    /** 两版有没有差别（只看比较的那几行）。 */
    public static boolean differs(List<Line> d) {
        for (Line l : d) if (l.kind != Kind.SAME) return true;
        return false;
    }

    /**
     * 退回成的 JSON：旧版的内容，现在的 id、开关和 rev（保存时再加一）。
     * 不认识的字段跟着旧版走：那一版本来就是这样存的。
     */
    public static String revertJson(XinfaSpec old, XinfaSpec now) throws SpecException {
        try {
            JSONObject o = new JSONObject(old.toJson());
            o.put("id", now.id()).put("mode", now.mode()).put("rev", now.rev());
            return o.toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    /** 历史里「为什么改」的大白话。不认识的原样不显示，只说「改过」。 */
    public static String why(String why, boolean en) {
        if (why == null) why = "";
        switch (why) {
            case "seed": return en ? "first set up by the app" : "软件第一次放进来";
            case "user_edit": return en ? "edited in the editor" : "在编辑器里改";
            case "revert": return en ? "rolled back to an earlier version" : "退回到以前的一版";
            case "restore": return en ? "restored from recently deleted" : "从最近删除恢复";
            case "market": return en ? "taken from the market" : "从心法集市拿来";
            case "user_delete": return en ? "deleted" : "删掉";
            case "conflict_mine": return en ? "edited elsewhere at the same time; this copy wasn't used"
                    : "两边同时改过，这一份当时没用上";
            case "user_switch": return en ? "switched on or off in the list" : "在列表上开关";
            case "user_knob": return en ? "a number changed in the list" : "在列表上改数字";
            default: return en ? "changed" : "改过";
        }
    }
}
