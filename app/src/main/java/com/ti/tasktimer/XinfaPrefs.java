package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * 心法的总设置（跟云端同步的那一小份）：目前只有「严格度」。
 *
 * - lenient（宽松，默认）：锁定中想关心法/改分类，先跟 AI 说理由；AI 不认可也可以坚持，坚持会记进账本。
 * - strict（严格）：AI 认可了才行。
 * - 断网或 AI 不应答时两档都退回「写理由＋等 30 秒」。
 * - 严格改宽松只能在锁定时段外改（XinfaActivity 判）。
 *
 * 云端存在 user_state.xinfa_prefs：{"strictness":"strict","set_at":毫秒}。合并口径：set_at 新者整份胜出，
 * 所以在云端改了（带新 set_at）手机下次同步就采用。
 */
public final class XinfaPrefs {

    public static final String LENIENT = "lenient";
    public static final String STRICT = "strict";

    private static final String PREF = "xinfa_prefs";
    private static final String KEY = "cloud_prefs";

    private XinfaPrefs() {}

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
            android.util.Log.w("XinfaPrefs", "bad local prefs", e);
            return null;
        }
    }

    public static void adopt(Context c, JSONObject o) {
        if (o != null) prefs(c).edit().putString(KEY, o.toString()).apply();
    }

    public static String strictness(Context c) {
        return strictnessOf(load(c));
    }

    public static boolean isStrict(Context c) {
        return STRICT.equals(strictness(c));
    }

    public static void setStrictness(Context c, String mode) {
        JSONObject o = new JSONObject();
        try {
            o.put("strictness", STRICT.equals(mode) ? STRICT : LENIENT);
            o.put("set_at", System.currentTimeMillis());
        } catch (Exception ignored) { }
        adopt(c, o);
    }

    // ---------------- 纯函数（可单测） ----------------

    static String strictnessOf(JSONObject o) {
        return o != null && STRICT.equals(o.optString("strictness")) ? STRICT : LENIENT;
    }

    /** set_at 新者胜出；一边为空取另一边；一样新取本地。 */
    static JSONObject merge(JSONObject local, JSONObject remote) {
        if (local == null) return remote;
        if (remote == null) return local;
        return remote.optLong("set_at", 0) > local.optLong("set_at", 0) ? remote : local;
    }

    static boolean sameAs(JSONObject a, JSONObject b) {
        if (a == null || b == null) return a == b;
        return strictnessOf(a).equals(strictnessOf(b)) && a.optLong("set_at", 0) == b.optLong("set_at", 0);
    }
}
