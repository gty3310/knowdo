package com.ti.tasktimer;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 心法「一次只看一个」的检测规则——从心法的「触发时机」文字里读出来。
 *
 * 用户改这段文字就是改检测逻辑：认得出的说法换了数字，规则跟着变；某条说法删掉或认不出，
 * 那一条退回默认值（开关类说法删掉＝关掉那一条）。编辑页实时显示 {@link #summary()}，
 * 让用户看到「现在生效」的是什么，不靠猜。
 *
 * 认得的说法（数字可写阿拉伯数字或一二两三…十）：
 * - 「…放行」：朋友发来的、搜出来的视频第一个直接放行（删掉这两个字＝每个都问）
 * - 「N 秒没问过」：视频号自动播下一个时，隔多久也再问
 * - 「连续 N 次「只是想看看」」：升到中档
 * - 「连着 N 个不到 M 秒」：快划升到中档
 * - 「等 N 秒」：中档按钮等待
 * - 「满 N 分钟」：这一趟连刷多久升到重档
 * - 「正在计时」：计时做事时直接重档（删掉＝不看计时）
 * - 「呼吸 N 秒」：重档先呼吸多久
 *
 * 纯 Java，无 Android 依赖，可在 JVM 上单测。以后可以换成让 AI 读这段话出结构化规则，接口不变。
 */
public final class OneVideoRules {

    public final boolean passPurposeful;
    public final int reaskS;
    public final int justLookStreak;
    public final int fastStreak;
    public final int fastS;
    public final int midWaitS;
    public final int heavyMin;
    public final boolean heavyWhenTimer;
    public final int breathS;

    public static final OneVideoRules DEFAULT =
            new OneVideoRules(true, 300, 2, 3, 10, 5, 10, true, 10);

    OneVideoRules(boolean passPurposeful, int reaskS, int justLookStreak, int fastStreak, int fastS,
                  int midWaitS, int heavyMin, boolean heavyWhenTimer, int breathS) {
        this.passPurposeful = passPurposeful;
        this.reaskS = reaskS;
        this.justLookStreak = justLookStreak;
        this.fastStreak = fastStreak;
        this.fastS = fastS;
        this.midWaitS = midWaitS;
        this.heavyMin = heavyMin;
        this.heavyWhenTimer = heavyWhenTimer;
        this.breathS = breathS;
    }

    private static final String NUM = "([0-9]+|[一二两三四五六七八九十]+)";
    private static final Pattern P_REASK = Pattern.compile(NUM + "\\s*秒\\s*没问");
    private static final Pattern P_JUSTLOOK = Pattern.compile("连续\\s*" + NUM + "\\s*次\\s*[「“\"]?\\s*只是想看看");
    private static final Pattern P_FAST = Pattern.compile("连着\\s*" + NUM + "\\s*个[^，。,;；]{0,6}?不到\\s*" + NUM + "\\s*秒");
    private static final Pattern P_WAIT = Pattern.compile("等\\s*" + NUM + "\\s*秒");
    private static final Pattern P_HEAVY = Pattern.compile("满\\s*" + NUM + "\\s*分钟");
    private static final Pattern P_BREATH = Pattern.compile("呼吸\\s*" + NUM + "\\s*秒");

    private static String cachedText;
    private static OneVideoRules cached = DEFAULT;

    /** 带缓存的解析（触发文字没变就不重算）。 */
    public static synchronized OneVideoRules of(String text) {
        if (text != null && text.equals(cachedText)) return cached;
        cached = parse(text);
        cachedText = text;
        return cached;
    }

    public static OneVideoRules parse(String text) {
        if (text == null || !text.matches("(?s).*[\\u4e00-\\u9fff].*")) return DEFAULT; // 英文界面的文字暂不解析，按默认
        OneVideoRules d = DEFAULT;
        int[] fast = two(P_FAST, text);
        return new OneVideoRules(
                text.contains("放行"),
                one(P_REASK, text, d.reaskS, 10, 3600),
                one(P_JUSTLOOK, text, d.justLookStreak, 1, 50),
                fast == null ? d.fastStreak : clamp(fast[0], 1, 50, d.fastStreak),
                fast == null ? d.fastS : clamp(fast[1], 1, 600, d.fastS),
                one(P_WAIT, text, d.midWaitS, 0, 120),
                one(P_HEAVY, text, d.heavyMin, 1, 600),
                text.contains("正在计时"),
                one(P_BREATH, text, d.breathS, 0, 300));
    }

    private static int one(Pattern p, String text, int def, int lo, int hi) {
        Matcher m = p.matcher(text);
        if (!m.find()) return def;
        return clamp(num(m.group(1)), lo, hi, def);
    }

    private static int[] two(Pattern p, String text) {
        Matcher m = p.matcher(text);
        if (!m.find()) return null;
        return new int[] {num(m.group(1)), num(m.group(2))};
    }

    private static int clamp(int v, int lo, int hi, int def) {
        if (v < 0) return def;
        return Math.max(lo, Math.min(hi, v));
    }

    /** 阿拉伯数字或简单中文数字（一～九十九）；认不出返回 -1。 */
    static int num(String s) {
        if (s == null || s.isEmpty()) return -1;
        if (Character.isDigit(s.charAt(0))) {
            try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
        }
        String digits = "零一二三四五六七八九";
        int total = 0, cur = 0;
        for (char ch : s.toCharArray()) {
            if (ch == '两') { cur = 2; continue; }
            int d = digits.indexOf(ch);
            if (d >= 0) { cur = d; continue; }
            if (ch == '十') { total += (cur == 0 ? 1 : cur) * 10; cur = 0; continue; }
            return -1;
        }
        return total + cur;
    }

    /** 编辑页「现在生效」一行。 */
    public String summary() {
        return Strings.oneVideoRulesSummary(passPurposeful, reaskS, justLookStreak, fastStreak, fastS,
                midWaitS, heavyMin, heavyWhenTimer, breathS);
    }
}
