package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * 结束难度的全局设置（issue #24）：轻档次数/上限＋不定型娱乐停留阈值，一份全局、
 * 跟云端同步。云端存 user_state.end_prefs：
 * {"light_max":3,"light_cap_pct":0,"open_dwell_min":6,"set_at":毫秒}
 * 合并口径照 XinfaPrefs：set_at 新者整份胜出；本地缺省值不带 set_at，不得覆盖云端。
 * light_cap_pct＝0 表示不限；可选 25/50/75/100/0（UI 用 chips，不做自由输入）。
 */
public final class EndPrefs {

    public static final int DEF_LIGHT_MAX = 3;
    public static final int DEF_CAP_PCT = 0;
    public static final int DEF_DWELL_MIN = 6;

    private static final String PREF = "end_prefs";
    private static final String KEY = "cloud_prefs";

    private EndPrefs() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean hasLocal(Context c) {
        return prefs(c).contains(KEY);
    }

    public static JSONObject load(Context c) {
        try {
            String s = prefs(c).getString(KEY, null);
            return s == null ? null : new JSONObject(s);
        } catch (Exception e) {
            android.util.Log.w("EndPrefs", "bad local prefs", e);
            return null;
        }
    }

    public static void adopt(Context c, JSONObject o) {
        if (o != null) prefs(c).edit().putString(KEY, o.toString()).apply();
    }

    /** 不可变快照（纯值，供 EndTier 计算与单测）。 */
    public static final class Snapshot {
        public final int lightMax;
        public final int capPct;
        public final int dwellMin;
        Snapshot(int lightMax, int capPct, int dwellMin) {
            this.lightMax = lightMax;
            this.capPct = capPct;
            this.dwellMin = dwellMin;
        }
    }

    public static Snapshot snapshot(Context c) {
        JSONObject o = load(c);
        return new Snapshot(lightMaxOf(o), capPctOf(o), dwellOf(o));
    }

    /** 写一份新设置（带新 set_at），本地先行落盘，同步层随后推云端。 */
    public static void save(Context c, int lightMax, int capPct, int dwellMin) {
        JSONObject o = new JSONObject();
        try {
            o.put("light_max", clampLightMax(lightMax));
            o.put("light_cap_pct", clampCapPct(capPct));
            o.put("open_dwell_min", clampDwell(dwellMin));
            o.put("set_at", System.currentTimeMillis());
        } catch (Exception ignored) { }
        adopt(c, o);
    }

    // ---------------- 纯函数（可单测） ----------------

    static int clampLightMax(int v) { return Math.max(1, Math.min(5, v)); }

    static int clampCapPct(int v) {
        if (v <= 0) return 0;
        int[] allowed = {25, 50, 75, 100};
        int best = 100;
        for (int a : allowed) if (Math.abs(a - v) < Math.abs(best - v)) best = a;
        return best;
    }

    static int clampDwell(int v) {
        int[] allowed = {3, 6, 10};
        int best = DEF_DWELL_MIN;
        for (int a : allowed) if (Math.abs(a - v) < Math.abs(best - v)) best = a;
        return best;
    }

    static int lightMaxOf(JSONObject o) {
        return o == null ? DEF_LIGHT_MAX : clampLightMax(o.optInt("light_max", DEF_LIGHT_MAX));
    }

    static int capPctOf(JSONObject o) {
        return o == null ? DEF_CAP_PCT : clampCapPct(o.optInt("light_cap_pct", DEF_CAP_PCT));
    }

    static int dwellOf(JSONObject o) {
        return o == null ? DEF_DWELL_MIN : clampDwell(o.optInt("open_dwell_min", DEF_DWELL_MIN));
    }

    /** set_at 新者胜出；一边为空取另一边；一样新取本地（与 XinfaPrefs.merge 同式）。 */
    static JSONObject merge(JSONObject local, JSONObject remote) {
        if (local == null) return remote;
        if (remote == null) return local;
        return remote.optLong("set_at", 0) > local.optLong("set_at", 0) ? remote : local;
    }

    static boolean sameAs(JSONObject a, JSONObject b) {
        if (a == null || b == null) return a == b;
        return lightMaxOf(a) == lightMaxOf(b) && capPctOf(a) == capPctOf(b)
                && dwellOf(a) == dwellOf(b) && a.optLong("set_at", 0) == b.optLong("set_at", 0);
    }
}
