package com.ti.tasktimer;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 心法集市的云端调用：只调数据库函数（docs/migrations/2026-12-30-xinfa-market.sql），不直接读写表。
 * 表还没建时函数不存在，一律当「集市还没开」。
 */
final class XinfaMarket {

    /** 一页多少条。 */
    static final int PAGE = 30;

    /** 自己正发布着的：本机心法 id → {id, nickname, tags, takes, hidden}。进程内缓存，列表页拉一次。 */
    static volatile Map<String, JSONObject> mine = new HashMap<>();
    private static volatile String mineUser = "";

    private XinfaMarket() { }

    static JSONArray list(Context c, String q, String tag, boolean newest, int offset) throws Exception {
        return new JSONArray(Supa.rpc(c, "xinfa_market_list", new JSONObject()
                .put("p_q", q).put("p_tag", tag).put("p_sort", newest ? "new" : "takes")
                .put("p_limit", PAGE).put("p_offset", offset)));
    }

    /** 撤下了回 null。 */
    static JSONObject get(Context c, String id) throws Exception {
        JSONArray a = new JSONArray(Supa.rpc(c, "xinfa_market_get", new JSONObject().put("p_id", id)));
        return a.length() == 0 ? null : a.getJSONObject(0);
    }

    static Map<String, JSONObject> loadMine(Context c) throws Exception {
        String user = Supa.userId(c);
        JSONArray a = new JSONArray(Supa.rpc(c, "xinfa_market_mine", new JSONObject()));
        Map<String, JSONObject> m = new HashMap<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            m.put(o.getString("source_id"), o);
        }
        mine = m;
        mineUser = user;
        return m;
    }

    /** 缓存里的；换了账号就不认。 */
    static JSONObject published(Context c, String localId) {
        if (!Supa.isLoggedIn(c) || !Supa.userId(c).equals(mineUser)) return null;
        return mine.get(localId);
    }

    static void publish(Context c, String localId, String nickname, String spec, List<String> tags) throws Exception {
        Supa.rpc(c, "xinfa_market_publish", new JSONObject().put("p_source_id", localId)
                .put("p_nickname", nickname).put("p_spec", spec).put("p_tags", new JSONArray(tags)));
    }

    static void unpublish(Context c, String localId) throws Exception {
        Supa.rpc(c, "xinfa_market_unpublish", new JSONObject().put("p_source_id", localId));
        Map<String, JSONObject> m = new HashMap<>(mine);
        m.remove(localId);
        mine = m;
    }

    static void take(Context c, String id) throws Exception {
        Supa.rpc(c, "xinfa_market_take", new JSONObject().put("p_id", id));
    }

    static void report(Context c, String id) throws Exception {
        Supa.rpc(c, "xinfa_market_report", new JSONObject().put("p_id", id));
    }

    /** 出错了对用户说什么。 */
    static String errorText(Exception e) {
        Log.w("XinfaMarket", "rpc failed", e);
        if (e instanceof Supa.Err) {
            Supa.Err x = (Supa.Err) e;
            if (x.network) return Strings.marketOffline();
            String m = String.valueOf(x.getMessage());
            if (x.status == 404 || m.contains("PGRST202")) return Strings.marketNotOpen();
            if (m.contains("too_many")) return Strings.marketTooMany();
            if (m.contains("nickname_taken")) return Strings.marketNickTaken();
            if (m.contains("bad_nickname")) return Strings.marketBadNick();
            if (m.contains("has_net")) return Strings.marketRefuseNet();
        }
        return Strings.marketFailed();
    }

    static String[] tags(JSONObject row) {
        JSONArray a = row.optJSONArray("tags");
        if (a == null) return new String[0];
        String[] out = new String[a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.optString(i);
        return out;
    }
}
