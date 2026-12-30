package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * 「做事换时间」（B7）挂在某条心法锁上的提议：做什么、换几分钟。锁定页多一个按钮；一把锁只换一次。
 * 不是唯一出口：回桌面、「我需要用」照旧在。
 */
final class XinfaEarn {

    private static final String PREF = "xinfa_earn";

    static final class Offer {
        final String task;
        final int minutes;

        Offer(String task, int minutes) {
            this.task = task;
            this.minutes = minutes;
        }
    }

    private XinfaEarn() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 这条心法有锁或盖着才挂得上。 */
    static boolean put(Context c, String xinfa, String task, int minutes) {
        // grant(0) 不放开任何东西，只用来问「这条心法现在有没有自己的锁」
        if (!XinfaLock.grant(c, xinfa, 0) || used(c, xinfa)) return false;
        try {
            sp(c).edit().putString(xinfa, new JSONObject().put("task", task).put("minutes", minutes).toString())
                    .apply();
        } catch (Exception e) {
            return false;
        }
        return true;
    }

    static Offer offer(Context c, String xinfa) {
        String raw = sp(c).getString(xinfa, null);
        if (raw == null || "used".equals(raw)) return null;
        try {
            JSONObject o = new JSONObject(raw);
            return new Offer(o.getString("task"), o.getInt("minutes"));
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean used(Context c, String xinfa) {
        return "used".equals(sp(c).getString(xinfa, null));
    }

    /** 这把锁已经换过一次：记住，积木再跑一次也不再挂。 */
    static void markUsed(Context c, String xinfa) {
        sp(c).edit().putString(xinfa, "used").apply();
    }

    static void clear(Context c, String xinfa) {
        sp(c).edit().remove(xinfa).apply();
    }
}
