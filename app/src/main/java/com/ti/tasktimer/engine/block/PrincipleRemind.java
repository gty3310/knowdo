package com.ti.tasktimer.engine.block;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * 一条文字心法（原来的原则）的「让它自己提醒我」：就是一条普通的积木心法——每天某个时刻弹一张卡，
 * 卡上是这条心法的话；靠多出来的 {@link #FIELD} 认回那条文字。只选一个时间，别的不问。
 * 跟着心法云端表同步，不用改表；公开到集市时（MarketSpec 按白名单重拼）和复制时不带这个字段。纯 Java。
 */
public final class PrincipleRemind {

    public static final String FIELD = "principle_id";
    /** 大窗标题那一格最多这么长（ui.card 的 title）。 */
    static final int TITLE_MAX = 20;

    private PrincipleRemind() {}

    public static String make(String id, String principleId, String name, String body, String at,
                              String button) throws SpecException {
        try {
            JSONObject card = new JSONObject().put("title", clip(name)).put("body", "{body}").put("button", button);
            return new JSONObject().put("v", XinfaSpec.FORMAT).put("id", id).put("name", name)
                    .put("body", body).put("mode", XinfaSpec.MODE_LIVE).put("rev", 0)
                    .put(FIELD, principleId)
                    .put("triggers", new JSONArray().put(new JSONObject().put("id", "t1").put("b", "trigger.daily")
                            .put("p", new JSONObject().put("at", at))))
                    .put("steps", new JSONArray().put(new JSONObject().put("id", "s1").put("b", "ui.card")
                            .put("t", card)))
                    .toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    /** 这条心法是哪条文字的提醒；不是回空串。 */
    public static String principleOf(XinfaSpec s) {
        Object v = s.field(FIELD);
        return v instanceof String ? (String) v : "";
    }

    /** 还是「每天几点弹一张卡」的简单样子时回那个时刻；被「改做法」改过回 null。 */
    public static String timeOf(XinfaSpec s) {
        List<SpecStep> triggers = s.triggers();
        if (triggers.size() != 1 || s.steps().size() != 1) return null;
        if (!"trigger.daily".equals(triggers.get(0).block()) || !"ui.card".equals(s.steps().get(0).block())) {
            return null;
        }
        try {
            JSONObject p = new JSONObject(s.toJson()).getJSONArray("triggers").getJSONObject(0).optJSONObject("p");
            return p == null || p.optString("at", "").isEmpty() ? null : p.getString("at");
        } catch (JSONException e) {
            return null;
        }
    }

    /** 只换时刻；只用在 {@link #timeOf} 认得的样子上。 */
    public static String withTime(XinfaSpec s, String at) throws SpecException {
        try {
            JSONObject o = new JSONObject(s.toJson());
            o.getJSONArray("triggers").getJSONObject(0).put("p", new JSONObject().put("at", at));
            return o.toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    /** 文字改了跟着改；大窗标题用户自己改过的不动。 */
    public static String withText(XinfaSpec s, String name, String body) throws SpecException {
        try {
            JSONObject o = new JSONObject(s.toJson());
            JSONArray steps = o.optJSONArray("steps");
            for (int i = 0; steps != null && i < steps.length(); i++) {
                JSONObject t = steps.getJSONObject(i).optJSONObject("t");
                if (t != null && clip(s.name()).equals(t.optString("title"))) t.put("title", clip(name));
            }
            o.put("name", name).put("body", body);
            return o.toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    static String clip(String s) {
        if (s.length() <= TITLE_MAX) return s;
        int end = Character.isHighSurrogate(s.charAt(TITLE_MAX - 1)) ? TITLE_MAX - 1 : TITLE_MAX;
        return s.substring(0, end);
    }
}
