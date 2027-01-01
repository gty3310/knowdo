package com.ti.tasktimer.engine.block;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 软件自带、由积木拼成的心法（设计 11.1–11.3）。第一次装上时写进本机库（SpecStore），
 * 之后以库里的为准，用户改过的不会被这里的新默认值盖掉。
 *
 * - preclass 课前自勉：日历里标题含「张老师」的课开始前 10 分钟弹大窗（标题待用户确认，可改）
 * - night 晚间收束：每天 22:00 弹聊天框商量今晚，最多 3 轮；只商量，不锁软件
 * - distract_shadow：分神提醒的新版，只记录、不出现在列表里，由 BgPatrol 到点时同刻带着跑，
 *   和旧逻辑比「该不该弹」
 * 三条都默认不生效：前两条默认关（11.4），第三条是只记录。纯 Java。
 */
public final class BuiltinSpecs {

    public static final String PRECLASS = "preclass";
    public static final String NIGHT = "night";
    public static final String DISTRACT_SHADOW = "distract_shadow";

    /** 由谁带着跑（不自己排时）：值为 "bg_patrol" 时只在 BgPatrol 巡查那一刻跑。 */
    public static final String FIELD_DRIVEN_BY = "driven_by";
    public static final String FIELD_HIDDEN = "hidden";
    /** 用户在旧界面改过的触发文字，原样显示，不参与执行（11.4）。 */
    public static final String FIELD_TRIGGER_NOTE = "trigger_note";
    public static final String DRIVEN_BY_PATROL = "bg_patrol";
    /**
     * 写死提示词里要不要带晚间收束那几句（只商量、不锁软件、到点睡觉开着时别问几点睡）。
     * 自带的晚间收束靠 id 认；从模板拷出来的换了 id，就靠这个字段，值为 CHAT_GUARD_NIGHT。
     */
    public static final String FIELD_CHAT_GUARD = "chat_guard";
    public static final String CHAT_GUARD_NIGHT = "night";

    /** 课前自勉日历标题关键词的默认值（待用户确认日历里怎么写）。 */
    public static final String PRECLASS_TITLE = "张老师";

    private BuiltinSpecs() {}

    public static String[] ids() {
        return new String[] {PRECLASS, NIGHT, DISTRACT_SHADOW};
    }

    /** 自带心法的初始 JSON；body 传 null 用 defaultBody。 */
    public static JSONObject template(String id, String body) throws JSONException {
        switch (id) {
            case PRECLASS: return preclass(body);
            case NIGHT: return night(body);
            case DISTRACT_SHADOW: return distractShadow();
            default: return null;
        }
    }

    /** 新建的空白心法：草稿，rev 0（还没存过）。 */
    public static String blank(String id, String name) throws SpecException {
        try {
            return head(id, name, "", XinfaSpec.MODE_DRAFT).put("rev", 0)
                    .put("triggers", new JSONArray()).put("steps", new JSONArray()).toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    /** 复制一条：换 id 和名字，变成草稿、rev 0；只属于原来那条的内部字段不带过去。 */
    public static String copyOf(XinfaSpec s, String id, String name) throws SpecException {
        try {
            JSONObject o = new JSONObject(s.toJson());
            o.put("id", id).put("name", name).put("mode", XinfaSpec.MODE_DRAFT).put("rev", 0);
            o.remove(FIELD_HIDDEN);
            o.remove(FIELD_DRIVEN_BY);
            o.remove(FIELD_TRIGGER_NOTE);
            o.remove(PrincipleRemind.FIELD); // 复制出来的是单独一条，不再算那条文字的提醒
            return o.toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    private static JSONObject head(String id, String name, String body, String mode) throws JSONException {
        return new JSONObject().put("v", XinfaSpec.FORMAT).put("id", id).put("name", name)
                .put("body", body == null ? "" : body).put("mode", mode).put("rev", 1);
    }

    private static JSONObject step(String id, String b) throws JSONException {
        return new JSONObject().put("id", id).put("b", b);
    }

    private static JSONObject preclass(String body) throws JSONException {
        JSONObject o = head(PRECLASS, "课前自勉", body, XinfaSpec.MODE_OFF);
        o.put("triggers", new JSONArray().put(step("t1", "trigger.calendar")
                .put("p", new JSONObject().put("before", 10).put("title", PRECLASS_TITLE))));
        o.put("steps", new JSONArray().put(step("s1", "ui.card")
                .put("t", new JSONObject().put("title", "上课之前").put("body", "{body}")
                        .put("button", "好，去上课"))));
        return o;
    }

    private static JSONObject night(String body) throws JSONException {
        JSONObject o = head(NIGHT, "晚间收束", body, XinfaSpec.MODE_OFF);
        o.put("triggers", new JSONArray().put(step("t1", "trigger.daily")
                .put("p", new JSONObject().put("at", "22:00"))));
        JSONArray steps = new JSONArray();
        steps.put(step("s1", "ui.chat")
                .put("p", new JSONObject().put("rounds", 3))
                .put("t", new JSONObject().put("opening", "今晚怎么收束").put("skip", "今晚不聊"))
                .put("prompt", "{body}"));
        steps.put(step("s2", "flow.if")
                .put("when", new JSONObject().put("ref", "s1.ok").put("op", "==").put("value", true))
                .put("then", new JSONArray().put(step("s3", "write.ledger")
                        .put("p", new JSONObject().put("type", "night_talked"))))
                .put("else", new JSONArray().put(step("s4", "write.ledger")
                        .put("p", new JSONObject().put("type", "night_skipped")))));
        o.put("steps", steps);
        o.put("limits", new JSONObject().put("max_per_day", 1));
        return o;
    }

    private static JSONObject distractShadow() throws JSONException {
        JSONObject o = head(DISTRACT_SHADOW, "分神提醒（并排对比）", "", XinfaSpec.MODE_SHADOW);
        o.put(FIELD_HIDDEN, true).put(FIELD_DRIVEN_BY, DRIVEN_BY_PATROL);
        o.put("triggers", new JSONArray().put(step("t1", "trigger.every")
                .put("p", new JSONObject().put("minutes", 30))));
        JSONArray steps = new JSONArray();
        steps.put(step("s1", "flow.cooldown").put("p", new JSONObject().put("minutes", 60)));
        steps.put(step("s2", "cond.when").put("p", new JSONObject()
                .put("days", "1234567").put("from", "06:00").put("to", "23:00")));
        steps.put(step("s3", "cond.timer_running"));
        steps.put(step("s4", "cond.focus_ratio").put("p", new JSONObject().put("percent", 50).put("window", 30)));
        steps.put(step("s5", "flow.if")
                .put("when", new JSONObject().put("ref", "s4.ok").put("op", "==").put("value", true))
                .put("then", new JSONArray().put(step("s6", "ui.card")))
                .put("else", new JSONArray()
                        .put(step("s7", "cond.drift_count").put("p", new JSONObject().put("count", 2).put("window", 30)))
                        .put(step("s8", "ui.card"))));
        o.put("steps", steps);
        return o;
    }

    /**
     * 写死在代码里的那段提示词（设计 6.2：固定部分在代码里拼到最后，用户写的只是数据）。
     * bedtimeNote 是「到点睡觉」开着时要告诉 AI 的话（11.2），没开传 null。
     */
    public static String fixedChatPrompt(String xinfaId, int rounds, String bedtimeNote) {
        return fixedChatPrompt(NIGHT.equals(xinfaId), rounds, bedtimeNote);
    }

    /** 同上，按整条心法认：自带的晚间收束，或带着 chat_guard=night 的（从晚间收束模板拷出来的）。 */
    public static String fixedChatPrompt(XinfaSpec s, int rounds, String bedtimeNote) {
        return fixedChatPrompt(NIGHT.equals(s.id()) || CHAT_GUARD_NIGHT.equals(s.field(FIELD_CHAT_GUARD)),
                rounds, bedtimeNote);
    }

    private static String fixedChatPrompt(boolean night, int rounds, String bedtimeNote) {
        StringBuilder b = new StringBuilder();
        b.append("你是知行 KnowDo 里的 AI 伙伴，按上面这条心法的意思跟他聊。")
                .append("每次只说一到三句，口语，温和而坚定。")
                .append("最多 ").append(rounds).append(" 个来回，最后一个来回要给一句结论。");
        if (night) {
            b.append("这次聊天只商量，不会锁软件，也改不了睡觉时间；不许说「我会帮你锁」这类话。");
            if (bedtimeNote != null && !bedtimeNote.isEmpty()) {
                b.append(bedtimeNote).append("所以这次不要问他几点睡，只商量睡前要做完什么。");
            }
        }
        return b.toString();
    }
}
