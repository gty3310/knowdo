package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Locale;
import java.util.Map;

/**
 * 每条心法调 AI 用了多少 token、花了多少钱、付费查了几次网页（2026-12-30）。
 * token 和钱来自 OpenRouter 回复流末尾的 usage（cost 是实际扣的额度，单位美元），不记价目表、不改云端；
 * 网页查询走 Exa，云端函数不回价钱，这里只记次数。
 *
 * 存法：每台设备只写自己那一格 {@code d_<设备号>} = {"<心法id>": {"t":token,"c":美元,"w":查询次数}}，
 * 每一格各自跟账号同步（{@link SettingsCatalog}），显示时各格相加，所以两台手机不会互相盖掉。
 * 这一格改了不单独催一次同步（见 {@link SettingsSync#watch}），搭下一次平常的同步走，省流量。
 */
final class XinfaUsage {

    static final String PREF = "xinfa_usage";
    private static final String PREFIX = "d_";
    private static final String SHOW_PREF = "xinfa_prefs";
    private static final String SHOW = "show_usage";

    private XinfaUsage() {}

    static final class Sum {
        long tokens;
        double usd;
        long web;

        void add(Sum o) {
            tokens += o.tokens;
            usd += o.usd;
            web += o.web;
        }

        boolean empty() {
            return tokens <= 0 && usd <= 0 && web <= 0;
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
        s.tokens = u.optLong("total_tokens", 0);
        if (s.tokens <= 0) s.tokens = u.optLong("prompt_tokens", 0) + u.optLong("completion_tokens", 0);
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
            o.put(xinfaId, new JSONObject().put("t", s.tokens).put("c", s.usd).put("w", s.web));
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

    /** 美元数字：免费的写 0，零头很小的也看得出不是 0。 */
    static String money(double usd) {
        if (usd <= 0) return "0";
        if (usd < 0.0001) return "<0.0001";
        return String.format(Locale.US, usd < 1 ? "%.4f" : "%.2f", usd);
    }

    private static Sum read(JSONObject o) {
        Sum s = new Sum();
        if (o == null) return s;
        s.tokens = o.optLong("t", 0);
        s.usd = o.optDouble("c", 0);
        s.web = o.optLong("w", 0);
        return s;
    }
}
