package com.ti.tasktimer;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 心法「到点睡觉」（id=bedtime）的规则——从心法「触发时机」文字里读出来（同 OneVideoRules 的做法）。
 *
 * 认得的说法（数字可写阿拉伯数字或一二两三…十）：
 * - 「晚上 10:30 问」/「晚上十点半问」：几点问今晚几点睡（默认 22:30）
 * - 「最多再推 60 分钟」/「最多再推 1 小时」：到点后那一次改时间最多往后推多久（默认 60 分钟；写 0 ＝ 不许改）
 * - 「到早上 6:00 解除」/「早上六点解除」：锁到几点（默认 06:00）
 * 认不出的那一条退回默认值；英文界面的文字暂不解析。
 *
 * 放行名单不从文字读、写死在代码里（安全底线）：微信聊天与微信通话、系统电话、时钟闹钟。微信里的视频号、
 * 公众号文章、朋友圈、小程序不算放行。
 *
 * 纯 Java，无 Android 依赖，可在 JVM 上单测。
 */
public final class BedtimeRules {

    public final int askMin;      // 一天中的分钟数
    public final int maxDelayMin;
    public final int unlockMin;

    public static final BedtimeRules DEFAULT = new BedtimeRules(22 * 60 + 30, 60, 6 * 60);

    BedtimeRules(int askMin, int maxDelayMin, int unlockMin) {
        this.askMin = askMin;
        this.maxDelayMin = maxDelayMin;
        this.unlockMin = unlockMin;
    }

    private static final String NUM = "([0-9]+|[一二两三四五六七八九十]+)";
    private static final String MINPART = "(?:\\s*[:：点]\\s*([0-9]{1,2}|半)?)?";
    private static final Pattern P_ASK = Pattern.compile("晚上\\s*" + NUM + MINPART + "[^，。；;]{0,6}?问");
    private static final Pattern P_DELAY = Pattern.compile("最多再推\\s*" + NUM + "\\s*(分钟|分|小时|个小时)");
    private static final Pattern P_UNLOCK = Pattern.compile("早上\\s*" + NUM + MINPART + "\\s*解除");

    private static String cachedText;
    private static BedtimeRules cached = DEFAULT;

    public static synchronized BedtimeRules of(String text) {
        if (text != null && text.equals(cachedText)) return cached;
        cached = parse(text);
        cachedText = text;
        return cached;
    }

    public static BedtimeRules parse(String text) {
        if (text == null || !text.matches("(?s).*[\\u4e00-\\u9fff].*")) return DEFAULT;
        int ask = DEFAULT.askMin, delay = DEFAULT.maxDelayMin, unlock = DEFAULT.unlockMin;
        Matcher m = P_ASK.matcher(text);
        if (m.find()) {
            int h = OneVideoRules.num(m.group(1));
            int mi = minutePart(m.group(2));
            if (h >= 1 && h <= 12 && mi >= 0) ask = (h == 12 ? 0 : h + 12) * 60 + mi;
            else if (h >= 13 && h <= 23 && mi >= 0) ask = h * 60 + mi;
        }
        m = P_DELAY.matcher(text);
        if (m.find()) {
            int v = OneVideoRules.num(m.group(1));
            if (v >= 0) delay = Math.min(m.group(2).contains("时") ? v * 60 : v, 180);
        }
        m = P_UNLOCK.matcher(text);
        if (m.find()) {
            int h = OneVideoRules.num(m.group(1));
            int mi = minutePart(m.group(2));
            if (h >= 0 && h <= 11 && mi >= 0) unlock = h * 60 + mi;
        }
        return new BedtimeRules(ask, delay, unlock);
    }

    private static int minutePart(String s) {
        if (s == null || s.isEmpty()) return 0;
        if ("半".equals(s)) return 30;
        try {
            int v = Integer.parseInt(s);
            return v < 60 ? v : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // ---------------- 一晚的时间点 ----------------

    /** 一晚的三个时间点（epoch ms）。 */
    public static final class Plan {
        public final long askAt, bedAt, unlockAt;
        Plan(long askAt, long bedAt, long unlockAt) {
            this.askAt = askAt; this.bedAt = bedAt; this.unlockAt = unlockAt;
        }
    }

    /**
     * 算这一晚的时间点。nightStart＝这一晚所属那天的 00:00（本地时区）。
     * 上床分钟 &lt; 12:00 视为过了午夜（如 00:30），落到第二天；解除点取上床后的第一个该时刻。
     */
    public Plan plan(Calendar nightStart, int bedMin) {
        long day0 = nightStart.getTimeInMillis();
        long askAt = at(nightStart, 0, askMin);
        long bedAt = at(nightStart, bedMin < 12 * 60 ? 1 : 0, bedMin);
        long unlockAt = at(nightStart, 1, unlockMin);
        if (unlockAt <= bedAt) unlockAt = at(nightStart, 2, unlockMin);
        if (bedAt < askAt) bedAt = askAt; // 定的时间比问的时间还早：问完就到点
        return new Plan(askAt, bedAt, unlockAt);
    }

    static long at(Calendar nightStart, int plusDays, int minuteOfDay) {
        Calendar c = (Calendar) nightStart.clone();
        c.add(Calendar.DAY_OF_MONTH, plusDays);
        c.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
        c.set(Calendar.MINUTE, minuteOfDay % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /**
     * 这一晚归哪天：中午 12 点前算前一天的晚上（凌晨 1 点仍是「昨晚」）。
     * 返回那天 00:00 的 Calendar。这是「哪一晚」的口径，不是「今天」的口径，所以不走 Rollover。
     */
    public static Calendar nightOf(long nowMs) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(nowMs);
        if (c.get(Calendar.HOUR_OF_DAY) < 12) c.add(Calendar.DAY_OF_MONTH, -1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    // ---------------- 放行名单（写死） ----------------

    static final String WECHAT = "com.tencent.mm";

    /** 微信里不放行的页面：视频号、公众号文章/网页、朋友圈、小程序、直播、游戏。 */
    static boolean wechatPageBlocked(String cls) {
        if (cls == null) return false;
        String c = cls.toLowerCase();
        return c.contains("finder") || c.contains("webview") || c.contains("sns")
                || c.contains("appbrand") || c.contains("live") || c.contains("game")
                || c.contains("channels");
    }

    /** 微信的窗口类名像不像一个页面（不像的是对话框/View，不改变判断）。 */
    static boolean looksLikeScreen(String cls) {
        if (cls == null) return false;
        String c = cls.toLowerCase();
        return c.endsWith("ui") || c.contains("activity");
    }

    /** 时钟/闹钟（睡前要定早上的闹钟）。 */
    static boolean isClockPkg(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase();
        return p.contains("deskclock") || p.endsWith(".clock") || p.contains(".clock.")
                || p.contains("alarmclock") || p.contains("clockpackage");
    }

    /** 系统电话相关的包（拨号、来电界面、通话服务、紧急呼叫）。 */
    static boolean isPhonePkg(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase();
        return p.contains("dialer") || p.contains("incallui") || p.contains("telecom")
                || p.contains("emergency") || p.equals("com.android.phone");
    }

    /**
     * 锁定时段里这个前台放不放行。wechatCls 是微信最近一个「像页面」的类名（不在微信时忽略）。
     */
    static boolean allowed(String pkg, String wechatCls) {
        if (pkg == null) return false;
        if (isPhonePkg(pkg) || isClockPkg(pkg)) return true;
        if (WECHAT.equals(pkg)) return !wechatPageBlocked(wechatCls);
        return false;
    }

    /** 编辑页「现在生效」一行。 */
    public String summary() {
        return Strings.bedtimeRulesSummary(hhmm(askMin), maxDelayMin, hhmm(unlockMin));
    }

    static String hhmm(int min) {
        int m = ((min % 1440) + 1440) % 1440;
        return String.format(java.util.Locale.US, "%d:%02d", m / 60, m % 60);
    }
}
