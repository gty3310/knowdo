package com.ti.tasktimer.engine.block;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * 时刻类触发的时间计算（每天几点、每隔多久、某段时间、星期几）。全用本机钟点，跨零点按钟点算；
 * 「今天第几次」这类按逻辑日的计数不在这里（用 Rollover）。纯 Java，时区由调用方给。
 */
public final class Schedule {

    private static final long MIN_MS = 60_000L;

    private Schedule() {}

    /** "HH:mm" → 一天里的第几分钟；格式不对回 -1。 */
    public static int minuteOfDay(String hhmm) {
        if (hhmm == null || hhmm.length() != 5 || hhmm.charAt(2) != ':') return -1;
        try {
            int h = Integer.parseInt(hhmm.substring(0, 2));
            int m = Integer.parseInt(hhmm.substring(3));
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static int minuteOfDay(long ms, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(ms);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** 1＝周一 … 7＝周日。 */
    public static int weekday(long ms, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(ms);
        int d = c.get(Calendar.DAY_OF_WEEK); // 周日＝1
        return d == Calendar.SUNDAY ? 7 : d - 1;
    }

    /** 某天（ms 所在那天）第 minute 分钟的时刻。 */
    public static long at(long dayMs, int minute, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(dayMs);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.MINUTE, minute);
        return c.getTimeInMillis();
    }

    /** 严格晚于 after 的下一个「每天 HH:mm」。 */
    public static long nextDaily(String hhmm, long after, TimeZone tz) {
        int m = minuteOfDay(hhmm);
        if (m < 0) return -1;
        long t = at(after, m, tz);
        if (t <= after) {
            Calendar c = Calendar.getInstance(tz);
            c.setTimeInMillis(after);
            c.add(Calendar.DAY_OF_MONTH, 1);
            t = at(c.getTimeInMillis(), m, tz);
        }
        return t;
    }

    /**
     * 严格晚于 after 的下一个「每隔 N 分钟」：以本地零点为起点对齐（0:00、0:30、1:00…），
     * 不依赖上一次什么时候跑，进程被杀重启也算得出同一串时刻。
     */
    public static long nextEvery(int minutes, long after, TimeZone tz) {
        if (minutes <= 0) return -1;
        long midnight = at(after, 0, tz);
        long step = minutes * MIN_MS;
        long k = (after - midnight) / step + 1;
        long t = midnight + k * step;
        long nextMidnight = nextDaily("00:00", after, tz);
        return t > nextMidnight ? nextMidnight : t;
    }

    /** now 在不在 [from, to) 时段里；to 早于 from 表示跨零点。起止相同不算在里面。 */
    public static boolean inWindow(String from, String to, long now, TimeZone tz) {
        int a = minuteOfDay(from);
        int b = minuteOfDay(to);
        if (a < 0 || b < 0 || a == b) return false;
        int m = minuteOfDay(now, tz);
        return a < b ? m >= a && m < b : m >= a || m < b;
    }

    /** 时段这一次开始的时刻（now 在时段里时）；不在时段里回下一次开始。 */
    public static long windowStart(String from, String to, long now, TimeZone tz) {
        int a = minuteOfDay(from);
        if (a < 0) return -1;
        if (!inWindow(from, to, now, tz)) return nextDaily(from, now, tz);
        long t = at(now, a, tz);
        if (t > now) {
            Calendar c = Calendar.getInstance(tz);
            c.setTimeInMillis(now);
            c.add(Calendar.DAY_OF_MONTH, -1);
            t = at(c.getTimeInMillis(), a, tz);
        }
        return t;
    }

    /** 严格晚于 after 的下一个「每周 days 的 HH:mm」（4d）。days 一天都没有回 -1。 */
    public static long nextWeekly(String days, String hhmm, long after, TimeZone tz) {
        if (days == null || minuteOfDay(hhmm) < 0) return -1;
        long t = after;
        for (int i = 0; i < 8; i++) {
            t = nextDaily(hhmm, t, tz);
            if (onDay(days, t, tz)) return t;
        }
        return -1;
    }

    /** 不晚于 at 的上一个「每周 days 的 HH:mm」（补弹用，4d）；没有回 -1。 */
    public static long prevWeekly(String days, String hhmm, long at, TimeZone tz) {
        int m = minuteOfDay(hhmm);
        if (days == null || m < 0) return -1;
        Calendar c = Calendar.getInstance(tz);
        c.setTimeInMillis(at);
        for (int i = 0; i < 8; i++) {
            long t = at(c.getTimeInMillis(), m, tz);
            if (t <= at && onDay(days, t, tz)) return t;
            c.add(Calendar.DAY_OF_MONTH, -1);
        }
        return -1;
    }

    /** days 是 "1234567" 这样的串（1＝周一）。 */
    public static boolean onDay(String days, long now, TimeZone tz) {
        if (days == null) return false;
        return days.indexOf((char) ('0' + weekday(now, tz))) >= 0;
    }
}
