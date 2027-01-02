package com.ti.tasktimer.engine.block;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 模板库（XINFA-BLOCKS 11.14，4c）：模板是写好的 XinfaSpec。新建时拷一份、换新 id、默认草稿、rev 0。
 *
 * - 首批：课前自勉、晚间收束、刷久了提醒、任务到点收尾、每周回顾（4d 后）、到点放下手机（4f 后）
 * - 用到的积木没登记或没做好（BlockDef.ready），那个模板不出现；拷出来校验不过的也不出现
 * - 每周回顾、到点放下手机用的积木 4d / 4f 才有，id 按设计 11.16 先写上，到时候单测会核对它们真能校验通过
 *
 * 纯 Java。名字和说明自带中英两份，界面按语言取。
 */
public final class SpecTemplates {

    public static final String PRECLASS = "preclass";
    public static final String NIGHT = "night";
    public static final String LONG_SCROLL = "long_scroll";
    public static final String TASK_WRAP = "task_wrap";
    public static final String WEEKLY = "weekly";
    public static final String PHONE_DOWN = "phone_down";
    public static final String CALL_ON_DRIFT = "call_on_drift";

    public static final class Template {
        public final String key;
        public final String zh;
        public final String en;
        public final String descZh;
        public final String descEn;

        Template(String key, String zh, String en, String descZh, String descEn) {
            this.key = key;
            this.zh = zh;
            this.en = en;
            this.descZh = descZh;
            this.descEn = descEn;
        }

        public String name(boolean english) {
            return english ? en : zh;
        }

        public String desc(boolean english) {
            return english ? descEn : descZh;
        }
    }

    private static final List<Template> ALL;

    static {
        List<Template> a = new ArrayList<>();
        a.add(new Template(PRECLASS, "课前自勉", "Before class",
                "日历里的课开始前 10 分钟，弹一张卡读一读自勉的话",
                "10 minutes before a class on the calendar, a card with your own words"));
        a.add(new Template(NIGHT, "晚间收束", "Evening wrap-up",
                "每天 22:00 和 AI 聊几句，商量今晚怎么收",
                "At 22:00, a short chat with AI about how to wind down"));
        a.add(new Template(LONG_SCROLL, "刷久了提醒", "Scrolled too long",
                "白天用普通软件连着 20 分钟，问自己一句这件事重要吗",
                "After 20 minutes in an ordinary app, ask yourself whether it matters"));
        a.add(new Template(TASK_WRAP, "任务到点收尾", "Wrap up when time is up",
                "任务到点时弹一张卡，停一停想想做到哪、下一步做什么",
                "When a task's time is up, a card to pause and think where you got to and what's next"));
        a.add(new Template(WEEKLY, "每周回顾", "Weekly review",
                "每周日晚上和 AI 聊聊这一周",
                "On Sunday evening, a chat with AI about the week"));
        a.add(new Template(PHONE_DOWN, "到点放下手机", "Put the phone down",
                "到点以后锁住普通软件",
                "Lock ordinary apps from a set time"));
        a.add(new Template(CALL_ON_DRIFT, "加时又分神就打给我（实验）", "Call me after add-time and drifts (experiment)",
                "一个任务加时两次以后又分神三次，任务名看着是一个人在做，就打给你",
                "After two extensions and then three drifts, if the task name says you're alone, it calls"));
        ALL = Collections.unmodifiableList(a);
    }

    private SpecTemplates() {}

    /** 全部模板，含现在还用不了的。 */
    public static List<Template> all() {
        return ALL;
    }

    public static Template byKey(String key) {
        for (Template t : ALL) if (t.key.equals(key)) return t;
        return null;
    }

    /** 现在能用的：用到的积木都登记了、都做好了，拷出来能校验通过。 */
    public static List<Template> available(BlockRegistry reg) {
        List<Template> out = new ArrayList<>();
        for (Template t : ALL) if (usable(reg, t)) out.add(t);
        return out;
    }

    static boolean usable(BlockRegistry reg, Template t) {
        try {
            XinfaSpec s = XinfaSpec.parse(make(t.key, "probe", t.zh, null));
            List<SpecStep> all = new ArrayList<>(s.triggers());
            all.addAll(s.allSteps());
            for (SpecStep st : all) {
                BlockDef d = reg.get(st.block());
                if (d == null || !d.ready) return false;
            }
            return new SpecValidator(reg, Integer.MAX_VALUE).validate(s).ok();
        } catch (SpecException e) {
            return false;
        }
    }

    /**
     * 拷一份模板：id、名字用传进来的，草稿、rev 0。body 传 null 用模板自带的那句；
     * 课前自勉、晚间收束可以传软件里那两条的正文，和自带的一样。
     */
    public static String make(String key, String id, String name, String body) throws SpecException {
        try {
            JSONObject o;
            switch (key) {
                case PRECLASS:
                    o = BuiltinSpecs.template(BuiltinSpecs.PRECLASS, body != null ? body : "上课是为了把心收回来。");
                    break;
                case NIGHT:
                    o = BuiltinSpecs.template(BuiltinSpecs.NIGHT, body != null ? body : "今天做完的放下，没做完的记下，到点就睡。");
                    // 换了 id 也要带上晚间收束那几句写死的话（只商量、不锁软件）
                    o.put(BuiltinSpecs.FIELD_CHAT_GUARD, BuiltinSpecs.CHAT_GUARD_NIGHT);
                    break;
                case LONG_SCROLL:
                    o = longScroll(body);
                    break;
                case TASK_WRAP:
                    o = taskWrap(body);
                    break;
                case WEEKLY:
                    o = weekly(body);
                    break;
                case PHONE_DOWN:
                    o = phoneDown(body);
                    break;
                case CALL_ON_DRIFT:
                    o = callOnDrift(body);
                    break;
                default:
                    throw new SpecException("no template " + key);
            }
            o.put("id", id).put("name", name).put("mode", XinfaSpec.MODE_DRAFT).put("rev", 0);
            o.remove(BuiltinSpecs.FIELD_HIDDEN);
            o.remove(BuiltinSpecs.FIELD_DRIVEN_BY);
            o.remove(BuiltinSpecs.FIELD_TRIGGER_NOTE);
            return o.toString();
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    private static JSONObject head(String body, String dflt) throws JSONException {
        return new JSONObject().put("v", XinfaSpec.FORMAT).put("id", "")
                .put("name", "").put("body", body != null ? body : dflt)
                .put("mode", XinfaSpec.MODE_DRAFT).put("rev", 0);
    }

    private static JSONObject step(String id, String b) throws JSONException {
        return new JSONObject().put("id", id).put("b", b);
    }

    /** 被判分神时 → 加时后又分神 → 看任务名是不是一个人 → 打给我；一小时内只打一次。 */
    private static JSONObject callOnDrift(String body) throws JSONException {
        JSONObject o = head(body, "加了时还一直分神，多半是卡住了，聊一聊怎么回事。");
        o.put("triggers", new JSONArray().put(step("t1", "trigger.drift")));
        o.put("steps", new JSONArray()
                .put(step("s1", "cond.extend_then_drift"))
                .put(step("s2", "ai.task_solo"))
                .put(step("s3", "ui.call")
                        .put("t", new JSONObject().put("opening", "这件事加了几次时间了，是卡在哪儿了？"))
                        .put("prompt", "他在做「{task}」，已经加过几次时间，后来又连着分神。"
                                + "像朋友打电话一样问问怎么回事，帮他决定接下来怎么办")));
        o.put("limits", new JSONObject().put("cooldown_min", 60));
        return o;
    }

    /** 时段 → 正在用普通软件 → 已持续 20 分钟 → 自问一句；半小时内只问一次。 */
    private static JSONObject longScroll(String body) throws JSONException {
        JSONObject o = head(body, "刷久了，停一下问问自己。");
        o.put("triggers", new JSONArray().put(step("t1", "trigger.window")
                .put("p", new JSONObject().put("from", "08:00").put("to", "22:00"))));
        o.put("steps", new JSONArray()
                .put(step("s1", "cond.using_class").put("p", new JSONObject().put("class", "normal")))
                .put(step("s2", "cond.lasted").put("p", new JSONObject().put("minutes", 20)))
                .put(step("s3", "ui.self_ask")));
        o.put("limits", new JSONObject().put("cooldown_min", 30));
        return o;
    }

    /** 任务到点 → 一张卡：停一停想想做到哪、下一步做什么（卡上没有输入框，所以不叫人写）。 */
    private static JSONObject taskWrap(String body) throws JSONException {
        JSONObject o = head(body, "到点了，先停一停：做到哪了，下一步是什么，想清楚再走。");
        o.put("triggers", new JSONArray().put(step("t1", "trigger.task_due")
                .put("p", new JSONObject().put("scope", "any"))));
        o.put("steps", new JSONArray().put(step("s1", "ui.card")
                .put("t", new JSONObject().put("title", "到点了").put("body", "{body}").put("button", "收尾"))));
        return o;
    }

    /** 每周日晚上聊这一周（trigger.weekly 是 4d 的积木）。 */
    private static JSONObject weekly(String body) throws JSONException {
        JSONObject o = head(body, "这一周做成了什么，哪里知而未行，下周先做哪一件。");
        o.put("triggers", new JSONArray().put(step("t1", "trigger.weekly")));
        o.put("steps", new JSONArray().put(step("s1", "ui.chat")
                .put("t", new JSONObject().put("opening", "这一周过得怎么样"))
                .put("prompt", "{body}")));
        o.put("limits", new JSONObject().put("max_per_day", 1));
        return o;
    }

    /** 到点锁住普通软件（锁定类积木是 4f 的，id 按 11.16 先写上）。 */
    private static JSONObject phoneDown(String body) throws JSONException {
        JSONObject o = head(body, "到点就放下手机。");
        o.put("triggers", new JSONArray().put(step("t1", "trigger.daily")
                .put("p", new JSONObject().put("at", "22:30"))));
        o.put("steps", new JSONArray().put(step("s1", "act.lock_until")));
        return o;
    }
}
