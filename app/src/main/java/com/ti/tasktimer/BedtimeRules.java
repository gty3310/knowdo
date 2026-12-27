package com.ti.tasktimer;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 心法「到点睡觉」（id=bedtime）的规则——从心法「触发时机」文字里读出来（同 OneVideoRules 的做法）。
 *
 * 认得的说法（数字可写阿拉伯数字或一二两三…十）：
 * - 「晚上 10:30 问」/「晚上十点半问」：几点问今晚几点睡（默认 22:30）
 * - 「最多再推 120 分钟」/「最多再推 2 小时」：到点后那一次改时间最多往后推多久（默认 120 分钟，用户 2026-12-27 定；写 0 ＝ 不许改；上限 180）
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

    public static final BedtimeRules DEFAULT = new BedtimeRules(22 * 60 + 30, 120, 6 * 60);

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

    /**
     * 测试快进用的这一晚（只在测试者模式按「快进」后有效）：问点＝快进时定的那一刻，
     * 到点＝问点之后第一次出现 bedMin 的那一分钟（所以卡上选的时间真的决定几点到点，和手机上的时钟一致），
     * 解除＝到点后 12 分钟。纯函数，可单测。
     */
    static Plan testPlan(long askAtMs, int bedMin) {
        long askMin = askAtMs / 60_000L;
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(askAtMs);
        int askOfDay = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        int bm = ((bedMin % 1440) + 1440) % 1440;
        long gap = ((bm - askOfDay) % 1440 + 1440) % 1440;
        if (gap > 12 * 60) gap = 0; // 选的时间比问点早：和正式规则一样，问完就到点
        long bedAt = (askMin + gap) * 60_000L;
        return new Plan(askAtMs, bedAt, bedAt + 12 * 60_000L);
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
     * 选「哪一晚」。日界一律用全 App 的逻辑日（Rollover.logicalToday），不再自设分界：
     * today＝当前逻辑日；若已存的是上一个逻辑日那一晚、且还没到那一晚的解锁点，就仍算那一晚
     * （例如日界 04:00、解锁 06:00 时，04:00–06:00 仍在昨晚的锁里）。
     */
    public static String pickNight(String today, String prev, String stored, long storedUnlockAt, long nowMs) {
        return prev != null && prev.equals(stored) && nowMs < storedUnlockAt ? prev : today;
    }

    /** 逻辑日（yyyy-MM-dd）当天 00:00；格式坏退回今天 00:00。 */
    public static Calendar dayStart(String day) {
        Calendar c = Calendar.getInstance();
        try {
            String[] p = day.split("-");
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
        } catch (Exception ignored) {
            // 坏格式：用今天
        }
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

    /**
     * 时钟/闹钟：已知包名精确匹配（不再用子串，防止包名里带 clock 的第三方应用整段逃逸）。
     * 名单外的时钟应用会被盖住；以后按真机反馈补。
     */
    static final java.util.Set<String> CLOCK_PKGS = new java.util.HashSet<>(java.util.Arrays.asList(
            "com.android.deskclock", "com.google.android.deskclock", "com.android.alarmclock",
            "com.sec.android.app.clockpackage", "com.coloros.alarmclock", "com.oplus.alarmclock",
            "com.oneplus.deskclock", "com.android.BBKClock", "com.hihonor.deskclock",
            "com.huawei.deskclock", "com.zte.deskclock", "com.lenovo.deskclock"));

    /**
     * 系统电话：拨号、来电界面、通话服务、紧急呼叫，已知包名精确匹配。
     * 名单外的拨号应用会被盖住；来电与通话中另有通话让位（GuardDispatch.inCall），锁屏紧急呼叫不受影响。
     */
    static final java.util.Set<String> PHONE_PKGS = new java.util.HashSet<>(java.util.Arrays.asList(
            "com.android.phone", "com.android.dialer", "com.google.android.dialer",
            "com.android.incallui", "com.android.server.telecom", "com.android.emergency",
            "com.android.contacts", "com.samsung.android.dialer", "com.samsung.android.incallui",
            "com.oneplus.dialer", "com.oplus.dialer", "com.huawei.contacts", "com.hihonor.contacts",
            "com.vivo.contacts", "com.miui.contacts"));

    /**
     * 名单外的手机厂商时钟/电话：包名像时钟或电话。只和「系统预装」一起用（BedtimeLock 里判），
     * 单独用会被第三方仿冒。
     */
    static boolean looksLikeClockOrPhone(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase();
        return p.contains("clock") || p.contains("alarm") || p.contains("dialer") || p.contains("incall")
                || p.contains("telecom") || p.contains("contacts") || p.contains("phone")
                || p.contains("emergency");
    }

    static boolean isClockPkg(String pkg) {
        return pkg != null && CLOCK_PKGS.contains(pkg);
    }

    static boolean isPhonePkg(String pkg) {
        return pkg != null && PHONE_PKGS.contains(pkg);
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
