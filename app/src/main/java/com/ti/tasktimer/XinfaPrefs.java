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
 * 云端存在 user_state.xinfa_prefs：{"strictness":"strict","set_at":毫秒,"on":{...}}。合并口径：严格度 set_at 新者胜出，
 * 所以在云端改了（带新 set_at）手机下次同步就采用。
 *
 * "on"（4g，用户 2026-12-30）：三条旧心法（分神提醒、一次只看一个、到点睡觉）开没开，{"<id>":{"on":true,"at":毫秒}}，
 * 每条各按自己的 at 新者胜出，所以同一账号在哪台设备上开关，别的设备下次同步就一样。积木心法的开关在它自己的
 * JSON 里（mode），跟着心法云端表同步（XinfaCloudSync）。不用改表：这一列早就在同步。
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
        JSONObject base = remote.optLong("set_at", 0) > local.optLong("set_at", 0) ? remote : local;
        // 开关逐条合：严格度谁赢都不影响每条心法各自最新的开关
        JSONObject on = mergeOn(local.optJSONObject(ON), remote.optJSONObject(ON));
        if (on == null || sameOn(on, base.optJSONObject(ON))) return base;
        try {
            JSONObject out = new JSONObject(base.toString());
            out.put(ON, on);
            return out;
        } catch (Exception e) {
            return base;
        }
    }

    static boolean sameAs(JSONObject a, JSONObject b) {
        if (a == null || b == null) return a == b;
        return strictnessOf(a).equals(strictnessOf(b)) && a.optLong("set_at", 0) == b.optLong("set_at", 0)
                && sameOn(a.optJSONObject("on"), b.optJSONObject("on"));
    }

    // ---------------- 旧心法的开关（4g） ----------------

    private static final String ON = "on";

    /** 用户在这台设备上开关了一条旧心法：记下开没开和时刻，下次同步带上去。 */
    public static synchronized void noteOn(Context c, String id, boolean on) {
        JSONObject o = load(c);
        try {
            if (o == null) o = new JSONObject().put("strictness", LENIENT).put("set_at", 0);
            JSONObject m = o.optJSONObject(ON);
            if (m == null) {
                m = new JSONObject();
                o.put(ON, m);
            }
            m.put(id, new JSONObject().put("on", on).put("at", System.currentTimeMillis()));
        } catch (Exception e) {
            android.util.Log.w("XinfaPrefs", "note on failed", e);
            return;
        }
        adopt(c, o);
    }

    /**
     * 第一次带上开关之前：这台设备上用户亲手开关过的（有 on_<id> 这个键）先按很旧的时刻记进来，
     * 云端有更新的就听云端的；没碰过的（新装的默认值）不记，免得盖掉另一台设备上的选择。
     */
    public static synchronized void seedOn(Context c, String id, boolean touched, boolean on) {
        if (!touched) return;
        JSONObject o = load(c);
        JSONObject m = o == null ? null : o.optJSONObject(ON);
        if (m != null && m.has(id)) return;
        try {
            if (o == null) o = new JSONObject().put("strictness", LENIENT).put("set_at", 0);
            if (m == null) {
                m = new JSONObject();
                o.put(ON, m);
            }
            m.put(id, new JSONObject().put("on", on).put("at", 1));
        } catch (Exception e) {
            return;
        }
        adopt(c, o);
    }

    /** 云端合并后这一条该开还是关；没记过返回 null（用本机的）。 */
    public static Boolean onOf(JSONObject o, String id) {
        JSONObject m = o == null ? null : o.optJSONObject(ON);
        JSONObject e = m == null ? null : m.optJSONObject(id);
        return e == null ? null : e.optBoolean("on", false);
    }

    /** 两边的开关逐条按 at 新者胜出（一样新取本地）。 */
    static JSONObject mergeOn(JSONObject local, JSONObject remote) {
        if (local == null) return remote;
        if (remote == null) return local;
        JSONObject out = new JSONObject();
        try {
            java.util.Iterator<String> it = local.keys();
            while (it.hasNext()) {
                String k = it.next();
                out.put(k, local.get(k));
            }
            it = remote.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject r = remote.optJSONObject(k);
                JSONObject l = local.optJSONObject(k);
                if (r == null) continue;
                if (l == null || r.optLong("at", 0) > l.optLong("at", 0)) out.put(k, r);
            }
        } catch (Exception e) {
            return local;
        }
        return out;
    }

    static boolean sameOn(JSONObject a, JSONObject b) {
        if (a == null || b == null) return (a == null || a.length() == 0) && (b == null || b.length() == 0);
        if (a.length() != b.length()) return false;
        java.util.Iterator<String> it = a.keys();
        while (it.hasNext()) {
            String k = it.next();
            JSONObject x = a.optJSONObject(k), y = b.optJSONObject(k);
            if (x == null || y == null) return false;
            if (x.optBoolean("on") != y.optBoolean("on") || x.optLong("at") != y.optLong("at")) return false;
        }
        return true;
    }
}
