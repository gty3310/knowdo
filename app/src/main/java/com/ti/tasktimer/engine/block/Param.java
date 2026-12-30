package com.ti.tasktimer.engine.block;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 积木的一个旋钮（设计 XINFA-BLOCKS 第 2 节）：名字、类型、默认值、范围、步长。
 * 编辑器按类型画控件；校验器用 check 判越界；回读用 display 把值说成大白话。
 *
 * 值在心法 JSON 里的样子：
 * INT / MINUTES / SECONDS / PERCENT 是整数；TIME 是 "HH:mm"；BOOL 是布尔；
 * CHOICE 是选项值；WEEKDAYS 是 "1234567" 这样的数字串（1＝周一）；TEXT / VAR 是字符串。
 *
 * 纯 Java，不碰 Android。
 */
public final class Param {

    public enum Type { INT, TIME, MINUTES, SECONDS, PERCENT, BOOL, CHOICE, WEEKDAYS, TEXT, VAR }

    private static final Pattern HHMM = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final Pattern DAYS = Pattern.compile("^[1-7]{1,7}$");
    private static final String[] DAY_ZH = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
    private static final String[] DAY_EN = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

    public final String name;
    public final Type type;
    public final String zh;
    public final String en;
    /** 默认值，类型同 JSON 里的值（Integer / String / Boolean）。 */
    public final Object def;
    public final int min;
    public final int max;
    public final int step;
    /** CHOICE 的选项：每项 {值, 中文, 英文}；其他类型为空数组。 */
    private final String[][] choices;

    private Param(String name, Type type, String zh, String en, Object def,
                  int min, int max, int step, String[][] choices) {
        this.name = name;
        this.type = type;
        this.zh = zh;
        this.en = en;
        this.def = def;
        this.min = min;
        this.max = max;
        this.step = step;
        this.choices = choices == null ? new String[0][] : choices;
    }

    public static Param integer(String name, String zh, String en, int def, int min, int max) {
        return new Param(name, Type.INT, zh, en, def, min, max, 1, null);
    }

    /** 时长，单位分钟。 */
    public static Param minutes(String name, String zh, String en, int def, int min, int max, int step) {
        return new Param(name, Type.MINUTES, zh, en, def, min, max, step, null);
    }

    public static Param seconds(String name, String zh, String en, int def, int min, int max) {
        return new Param(name, Type.SECONDS, zh, en, def, min, max, 1, null);
    }

    public static Param percent(String name, String zh, String en, int def) {
        return new Param(name, Type.PERCENT, zh, en, def, 0, 100, 5, null);
    }

    /** 时刻 "HH:mm"，步长单位分钟（只给编辑器用）。 */
    public static Param time(String name, String zh, String en, String def) {
        return new Param(name, Type.TIME, zh, en, def, 0, 0, 5, null);
    }

    public static Param bool(String name, String zh, String en, boolean def) {
        return new Param(name, Type.BOOL, zh, en, def, 0, 0, 0, null);
    }

    /** choices 每项 {值, 中文, 英文}。 */
    public static Param choice(String name, String zh, String en, String def, String[][] choices) {
        return new Param(name, Type.CHOICE, zh, en, def, 0, 0, 0, choices);
    }

    public static Param weekdays(String name, String zh, String en, String def) {
        return new Param(name, Type.WEEKDAYS, zh, en, def, 0, 0, 0, null);
    }

    /** 文字旋钮，max 是字数上限，min 是最少字数。 */
    public static Param text(String name, String zh, String en, String def, int minLen, int maxLen) {
        return new Param(name, Type.TEXT, zh, en, def, minLen, maxLen, 0, null);
    }

    /** 心法自己的数字的名字。 */
    public static Param var(String name, String zh, String en, String def) {
        return new Param(name, Type.VAR, zh, en, def, 1, 20, 0, null);
    }

    public int choiceCount() { return choices.length; }

    public String choiceValue(int i) { return choices[i][0]; }

    /** 值合不合这个旋钮：合格回 null，不合格回一句英文原因（给账本和排错看）。 */
    public String check(Object v) {
        if (v == null) return "missing";
        switch (type) {
            case INT:
            case MINUTES:
            case SECONDS:
            case PERCENT: {
                Integer n = asInt(v);
                if (n == null) return "not an integer";
                if (n < min || n > max) return "out of range " + min + ".." + max;
                return null;
            }
            case TIME:
                return v instanceof String && HHMM.matcher((String) v).matches() ? null : "not HH:mm";
            case BOOL:
                return v instanceof Boolean ? null : "not a boolean";
            case CHOICE:
                if (!(v instanceof String)) return "not a choice";
                for (String[] c : choices) if (c[0].equals(v)) return null;
                return "unknown choice";
            case WEEKDAYS:
                if (!(v instanceof String) || !DAYS.matcher((String) v).matches()) return "not weekdays";
                return hasDup((String) v) ? "repeated weekday" : null;
            case TEXT: {
                if (!(v instanceof String)) return "not text";
                int len = ((String) v).codePointCount(0, ((String) v).length());
                if (len < min) return "shorter than " + min;
                if (len > max) return "longer than " + max;
                return null;
            }
            case VAR: {
                if (!(v instanceof String)) return "not a name";
                String s = ((String) v).trim();
                int len = s.codePointCount(0, s.length());
                if (len < min || len > max) return "name length " + min + ".." + max;
                if (s.indexOf('{') >= 0 || s.indexOf('}') >= 0 || s.indexOf('.') >= 0) return "bad character";
                // _ 开头的是引擎自己用的（上次出手的时刻、今天建了几个任务）：写了就能把冷却、上限清零（#46 复查）
                if (s.startsWith("_")) return "internal name";
                return null;
            }
            default:
                return "unknown type";
        }
    }

    /** 回读用：把值说成大白话。值为 null 时用默认值。 */
    public String display(Object v, boolean en) {
        Object x = v == null ? def : v;
        switch (type) {
            case INT: {
                Integer n = asInt(x);
                return n == null ? String.valueOf(x) : String.valueOf(n);
            }
            case MINUTES: {
                Integer n = asInt(x);
                return n == null ? String.valueOf(x) : duration(n, en);
            }
            case SECONDS: {
                Integer n = asInt(x);
                return n == null ? String.valueOf(x) : (en ? n + " s" : n + " 秒");
            }
            case PERCENT: {
                Integer n = asInt(x);
                return n == null ? String.valueOf(x) : n + "%";
            }
            case BOOL:
                return Boolean.TRUE.equals(x) ? (en ? "on" : "开") : (en ? "off" : "关");
            case CHOICE:
                for (String[] c : choices) if (c[0].equals(x)) return en ? c[2] : c[1];
                return String.valueOf(x);
            case WEEKDAYS:
                return x instanceof String ? days((String) x, en) : String.valueOf(x);
            case TIME:
            case TEXT:
            case VAR:
            default:
                return x == null ? "" : String.valueOf(x);
        }
    }

    /** "30 分钟" / "1 小时" / "1 小时 30 分钟"。 */
    public static String duration(int min, boolean en) {
        if (min < 60) return en ? min + " min" : min + " 分钟";
        int h = min / 60;
        int m = min % 60;
        if (m == 0) return en ? h + " h" : h + " 小时";
        return en ? h + " h " + m + " min" : h + " 小时 " + m + " 分钟";
    }

    /** "1234567"→每天，"12345"→周一到周五，"67"→周六、周日。 */
    static String days(String s, boolean en) {
        boolean[] on = new boolean[8];
        for (int i = 0; i < s.length(); i++) {
            int d = s.charAt(i) - '0';
            if (d >= 1 && d <= 7) on[d] = true;
        }
        int count = 0;
        for (int d = 1; d <= 7; d++) if (on[d]) count++;
        if (count == 7) return en ? "every day" : "每天";
        if (count == 5 && on[1] && on[2] && on[3] && on[4] && on[5]) return en ? "weekdays" : "周一到周五";
        if (count == 2 && on[6] && on[7]) return en ? "weekends" : "周六、周日";
        StringBuilder b = new StringBuilder();
        for (int d = 1; d <= 7; d++) {
            if (!on[d]) continue;
            if (b.length() > 0) b.append(en ? ", " : "、");
            b.append(en ? DAY_EN[d - 1] : DAY_ZH[d - 1]);
        }
        return b.toString();
    }

    private static boolean hasDup(String s) {
        boolean[] seen = new boolean[8];
        for (int i = 0; i < s.length(); i++) {
            int d = s.charAt(i) - '0';
            if (seen[d]) return true;
            seen[d] = true;
        }
        return false;
    }

    /** JSON 里的整数可能被读成 Integer / Long / Double；只收整值。 */
    public static Integer asInt(Object v) {
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof Long) {
            long l = (Long) v;
            return l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE ? (int) l : null;
        }
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) <= Integer.MAX_VALUE) return (int) d;
        }
        return null;
    }

    @Override public String toString() {
        return String.format(Locale.US, "Param(%s:%s)", name, type);
    }
}
