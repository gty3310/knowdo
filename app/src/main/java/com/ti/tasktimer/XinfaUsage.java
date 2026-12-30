package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Locale;
import java.util.Map;

/**
 * 每条心法调 AI 花了多少钱、付费查了几次网页（2026-12-30）。
 * 钱来自 OpenRouter 回复流末尾的 usage.cost（实际扣的额度，单位美元），不记价目表、不改云端；
 * 中文界面按 {@link #CNY_PER_USD} 折成人民币（约数），英文界面显示美元。
 * 网页查询走 Exa，云端函数不回价钱，这里只记次数，用来注明「不含」。
 *
 * 存法：每台设备只写自己那一格 {@code d_<设备号>} = {"<心法id>": {"c":美元,"w":查询次数}}，
 * 每一格各自跟账号同步（{@link SettingsCatalog}），显示时各格相加，所以两台手机不会互相盖掉。
 * 这一格改了不单独催一次同步（见 {@link SettingsSync#watch}），搭下一次平常的同步走，省流量。
 */
final class XinfaUsage {

    static final String PREF = "xinfa_usage";
    /** 1 美元折多少人民币（2026-12-30 查的市场价约 6.63）。汇率变多了只改这一行。 */
    static final double CNY_PER_USD = 6.63;
    private static final String PREFIX = "d_";
    private static final String SHOW_PREF = "xinfa_prefs";
    private static final String SHOW = "show_usage";

    private XinfaUsage() {}

    static final class Sum {
        double usd;
        long web;

        void add(Sum o) {
            usd += o.usd;
            web += o.web;
        }

        boolean empty() {
            return usd <= 0 && web <= 0;
        }
    }

    static boolean shown(Context c) {
        return c.getSharedPreferences(SHOW_PREF, Context.MODE_PRIVATE).getBoolean(SHOW, false);
    }

    static void setShown(Context c, boolean on) {
        c.getSharedPreferences(SHOW_PREF, Context.MODE_PRIVATE).edit().putBoolean(SHOW, on).apply();
    }

    static void addAi(Context c, String xinfaId, Sum used) {
        add(c, xinfaId, used);
    }

    static void addWeb(Context c, String xinfaId) {
        Sum s = new Sum();
        s.web = 1;
        add(c, xinfaId, s);
    }

    private static synchronized void add(Context c, String xinfaId, Sum used) {
        if (xinfaId == null || xinfaId.isEmpty() || used == null || used.empty()) return;
        SharedPreferences p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String mine = PREFIX + SbTimerSync.deviceId(c);
        p.edit().putString(mine, added(p.getString(mine, null), xinfaId, used)).apply();
    }

    /** 这条心法在所有设备上一共用了多少（并排试跑的影子版算在本条头上）。 */
    static Sum total(Context c, String xinfaId) {
        return total(c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getAll(), xinfaId);
    }

    // ---------------- 纯函数（可单测） ----------------

    /** 回复流里的一块；带 usage 的回它用掉的量，别的回 null。 */
    static Sum usageIn(JSONObject chunk) {
        JSONObject u = chunk == null ? null : chunk.optJSONObject("usage");
        if (u == null) return null;
        Sum s = new Sum();
        double cost = u.optDouble("cost", 0);
        s.usd = cost > 0 ? cost : 0;
        return s;
    }

    static String added(String json, String xinfaId, Sum used) {
        JSONObject o;
        try {
            o = json == null ? new JSONObject() : new JSONObject(json);
        } catch (Exception e) {
            o = new JSONObject();
        }
        Sum s = read(o.optJSONObject(xinfaId));
        s.add(used);
        try {
            o.put(xinfaId, new JSONObject().put("c", s.usd).put("w", s.web));
        } catch (Exception ignored) { }
        return o.toString();
    }

    static Sum total(Map<String, ?> cells, String xinfaId) {
        Sum sum = new Sum();
        for (Map.Entry<String, ?> e : cells.entrySet()) {
            if (!e.getKey().startsWith(PREFIX) || !(e.getValue() instanceof String)) continue;
            try {
                JSONObject o = new JSONObject((String) e.getValue());
                sum.add(read(o.optJSONObject(xinfaId)));
                sum.add(read(o.optJSONObject(xinfaId + "_shadow")));
            } catch (Exception ignored) {
                // 坏的一格不算
            }
        }
        return sum;
    }

    /** 带币种的金额：中文折人民币，英文美元。免费的写 0，零头很小的也看得出不是 0。 */
    static String money(double usd, boolean en) {
        String sign = en ? "$" : "¥";
        double v = en ? usd : usd * CNY_PER_USD;
        if (v <= 0) return sign + "0";
        if (v < 0.0001) return "<" + sign + "0.0001";
        return sign + String.format(Locale.US, v < 1 ? "%.4f" : "%.2f", v);
    }

    private static Sum read(JSONObject o) {
        Sum s = new Sum();
        if (o == null) return s;
        s.usd = o.optDouble("c", 0);
        s.web = o.optLong("w", 0);
        return s;
    }
}
