package com.ti.tasktimer;

import org.json.JSONObject;

/**
 * 测试者模式跟账号走（2026-12-29）：原先只存本机，卸载重装就变回关，测试清单
 * 悬浮窗也跟着不见。现在顺路记在云端 user_state.update_prefs 里（不改表、不多拉一列）：
 * {"wifi_only": bool, "diag_mode": {"on": bool, "set_at": 毫秒}}。
 *
 * 合并口径同心法总设置：set_at 新者胜。旧版 App 回写 update_prefs 时会丢掉
 * diag_mode 这个键，新版下次同步按本机值补回。
 *
 * 这里只放纯函数（可单测）；读写本机在 ScreenGuardPrefs。
 */
final class TesterModeSync {

    static final String KEY = "diag_mode";
    private static final String WIFI = "wifi_only";

    private TesterModeSync() {}

    static JSONObject value(boolean on, long setAt) {
        JSONObject o = new JSONObject();
        try {
            o.put("on", on);
            o.put("set_at", setAt);
        } catch (Exception ignored) { }
        return o;
    }

    /** 云端 update_prefs 里的测试者模式；没有或格式不对回 null。 */
    static JSONObject from(JSONObject updatePrefs) {
        JSONObject o = updatePrefs == null ? null : updatePrefs.optJSONObject(KEY);
        return o != null && o.has("on") ? o : null;
    }

    /**
     * set_at 新者胜；一边为空取另一边；一样新取云端。
     * 一样新不能取本机：升级前改过开关的手机没有时间（都是 0），两台不一样时各自守着自己的、
     * 每次同步都回写，永远停不下来。取云端就是先写上去的那台胜出，别的跟着走。
     */
    static JSONObject merge(JSONObject local, JSONObject remote) {
        if (local == null) return remote;
        if (remote == null) return local;
        return remote.optLong("set_at", 0) >= local.optLong("set_at", 0) ? remote : local;
    }

    static boolean sameAs(JSONObject a, JSONObject b) {
        if (a == null || b == null) return a == b;
        return a.optBoolean("on") == b.optBoolean("on") && a.optLong("set_at", 0) == b.optLong("set_at", 0);
    }

    /**
     * 要回写的 update_prefs：在云端现值上改本机有的键，别的键原样保留。
     * wifiOnly / tester 传 null 表示本机没有这项。和云端一致时回 null（不用写）。
     */
    static JSONObject cloudValue(JSONObject remote, Boolean wifiOnly, JSONObject tester) {
        boolean wifiDiffers = wifiOnly != null
                && (remote == null || !remote.has(WIFI) || remote.optBoolean(WIFI) != wifiOnly);
        boolean testerDiffers = tester != null && !sameAs(tester, from(remote));
        if (!wifiDiffers && !testerDiffers) return null;
        try {
            JSONObject out = remote == null ? new JSONObject() : new JSONObject(remote.toString());
            if (wifiOnly != null) out.put(WIFI, wifiOnly.booleanValue());
            if (tester != null) out.put(KEY, tester);
            return out;
        } catch (Exception e) {
            return null;
        }
    }
}
