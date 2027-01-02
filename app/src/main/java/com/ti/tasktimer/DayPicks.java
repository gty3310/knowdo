package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * 今天安排页当天的选择：挑中的最重要几件、拖出来的顺序、昨天剩下的哪些已经定过。
 * 三样都带日期、隔天自动作废，跟账号走（见 {@link SettingsCatalog#PREFS}）。
 */
final class DayPicks {
    private static final String PREF = "day_picks";
    private static final String KEY_PICKS = "picks";
    private static final String KEY_ORDER = "order";
    private static final String KEY_DECIDED = "decided";
    /** 最重要一件必选，第二、第三可选。 */
    static final int MAX = 3;

    private DayPicks() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static String encode(String date, List<String> ids) {
        return date + "|" + String.join(",", ids);
    }

    /** 只认同一天的记录，别的日子的当作没有。 */
    static List<String> decode(String raw, String date) {
        List<String> out = new ArrayList<>();
        if (raw == null || date == null || !raw.startsWith(date + "|")) return out;
        for (String id : raw.substring(date.length() + 1).split(",")) {
            if (!id.isEmpty()) out.add(id);
        }
        return out;
    }

    static List<String> picks(Context c, String date) {
        return decode(sp(c).getString(KEY_PICKS, null), date);
    }

    static void setPicks(Context c, String date, List<String> ids) {
        if (date != null) sp(c).edit().putString(KEY_PICKS, encode(date, ids)).apply();
    }

    static List<String> order(Context c, String date) {
        return decode(sp(c).getString(KEY_ORDER, null), date);
    }

    static void setOrder(Context c, String date, List<String> ids) {
        if (date != null) sp(c).edit().putString(KEY_ORDER, encode(date, ids)).apply();
    }

    static List<String> decided(Context c, String date) {
        return decode(sp(c).getString(KEY_DECIDED, null), date);
    }

    static void setDecided(Context c, String date, List<String> ids) {
        if (date != null) sp(c).edit().putString(KEY_DECIDED, encode(date, ids)).apply();
    }
}
