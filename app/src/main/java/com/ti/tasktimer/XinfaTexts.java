package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 三条旧心法（到点睡觉、一次只看一个、分神提醒）开放给用户改的文字和提示词（XINFA-BLOCKS 11.9）。
 *
 * 存在原来的 xinfa_prefs，键 text_&lt;槽位&gt;；没存过就用默认；「恢复默认」是删掉那个键，不是存一份默认文字，
 * 所以默认文字以后改了，没动过的用户跟着变。
 *
 * 文字里的 {time}、{n} 由界面填；用户删掉变量也不会崩，只是不显示那个数。
 * 按钮只能改字、不能改作用；放行说明、锁定中关闭那几步的文字、XinfaGate 的提示词不开放。
 */
public final class XinfaTexts {

    public static final class Slot {
        public final String id;
        public final String xinfaId;
        final String labelZh, labelEn;
        final String defZh, defEn;
        public final boolean multiline;
        /** 最多几个字，超了不让存（11.9）：标题、问句、按钮 40，兜底句 200，提示词 800。 */
        public final int maxLen;

        Slot(String id, String xinfaId, String labelZh, String labelEn, String defZh, String defEn, boolean multiline) {
            this.id = id;
            this.xinfaId = xinfaId;
            this.labelZh = labelZh;
            this.labelEn = labelEn;
            this.defZh = defZh;
            this.defEn = defEn;
            this.multiline = multiline;
            this.maxLen = DI_PROMPT.equals(id) ? 800 : DI_FALLBACK.equals(id) ? 200 : 40;
        }

        public String label() { return Strings.en() ? labelEn : labelZh; }

        public String def() { return Strings.en() ? defEn : defZh; }
    }

    public static final String BED = BedtimeLock.XINFA_ID;
    public static final String VIDEO = WechatVideoWatch.XINFA_ID;
    public static final String DISTRACT = "distract";

    // 到点睡觉：问、到点、锁定三张卡
    public static final String BED_ASK_HEAD = "bed_ask_head";
    public static final String BED_ASK_OK = "bed_ask_ok";
    public static final String BED_CONFIRM_HEAD = "bed_confirm_head";
    public static final String BED_SLEEP_NOW = "bed_sleep_now";
    public static final String BED_CHANGE_ONCE = "bed_change_once";
    public static final String BED_CHANGE_OK = "bed_change_ok";
    public static final String BED_LOCK_HEAD = "bed_lock_head";
    public static final String BED_LOCK_SCREEN = "bed_lock_screen";
    public static final String BED_OPEN_WECHAT = "bed_open_wechat";

    // 一次只看一个：各档标题、问句、按钮字、理由框提示
    public static final String OV_HEAD_ENTRY = "ov_head_entry";
    public static final String OV_HEAD_FINDER = "ov_head_finder";
    public static final String OV_HEAD_MID = "ov_head_mid";
    public static final String OV_HEAD_HEAVY = "ov_head_heavy";
    public static final String OV_HEAD_ARTICLE = "ov_head_article";
    public static final String OV_ASK = "ov_ask";
    public static final String OV_ASK_ARTICLE = "ov_ask_article";
    public static final String OV_IMPORTANT = "ov_important";
    public static final String OV_JUST_LOOK = "ov_just_look";
    public static final String OV_BACK = "ov_back";
    public static final String OV_BREATH_DONE = "ov_breath_done";
    public static final String OV_REASON_HINT = "ov_reason_hint";
    public static final String OV_REASON_GO = "ov_reason_go";

    // 分神提醒：兜底句、两个按钮字、生成提醒话的那段说明
    public static final String DI_FALLBACK = "di_fallback";
    public static final String DI_RIGHT = "di_right";
    public static final String DI_GOT = "di_got";
    public static final String DI_PROMPT = "di_prompt";

    /** 分神提醒提示词的默认说明（用户可改的部分）。「只输出提醒本身」由代码拼在后面。 */
    static final String DISTRACT_PROMPT_DEFAULT = "你是知行 KnowDo 里的 AI 伙伴，陪用户修身、把知道的做到。"
            + "现在发现他可能分神了，你要说一句提醒把他拉回来。"
            + "要求：1 到 3 句，语气是教练和伙伴，温和而坚定，"
            + "指向回到修身；结合他刚才的活动小结具体地说，不要泛泛说教，"
            + "不要提系统、巡查、数据这些词。";

    /** 代码拼在说明后面、用户改不掉的那一句。 */
    static final String DISTRACT_PROMPT_FIXED = "\n只输出提醒本身。";

    public static final Slot[] SLOTS = {
        new Slot(BED_ASK_HEAD, BED, "问的那张卡：标题", "Ask card: title", "今晚几点睡", "What time will you sleep tonight", false),
        new Slot(BED_ASK_OK, BED, "问的那张卡：按钮", "Ask card: button", "就这个时间", "That's the time", false),
        new Slot(BED_CONFIRM_HEAD, BED, "到点那张卡：标题（{time}＝定的时间）", "Bedtime card: title ({time} = the time set)", "到点了 · {time}", "It's {time}", false),
        new Slot(BED_SLEEP_NOW, BED, "到点那张卡：现在就睡", "Bedtime card: sleep now", "现在就睡", "Sleep now", false),
        new Slot(BED_CHANGE_ONCE, BED, "到点那张卡：改一次（{n}＝最多推几分钟）", "Bedtime card: change once ({n} = max minutes)", "改一次（最多推 {n} 分钟，改完不能再改）", "Change once (up to {n} min, final)", false),
        new Slot(BED_CHANGE_OK, BED, "到点那张卡：改完确认", "Bedtime card: confirm the change", "定了，不再改", "Final, no more changes", false),
        new Slot(BED_LOCK_HEAD, BED, "锁定那张卡：标题（{time}＝定的时间）", "Lock card: title ({time} = the time set)", "该睡了 · {time}", "Time to sleep · {time}", false),
        new Slot(BED_LOCK_SCREEN, BED, "锁定那张卡：锁屏按钮", "Lock card: lock button", "锁屏去睡", "Lock and sleep", false),
        new Slot(BED_OPEN_WECHAT, BED, "锁定那张卡：微信按钮", "Lock card: WeChat button", "回微信急事", "Urgent WeChat", false),

        new Slot(OV_HEAD_ENTRY, VIDEO, "刚进视频号：标题", "Entering Channels: title", "视频号 · 你来是为了看什么", "Channels · what did you come for", false),
        new Slot(OV_HEAD_FINDER, VIDEO, "每个视频：标题（{n}＝第几个）", "Each video: title ({n} = which one)", "视频号 · 第 {n} 个视频", "Channels · video #{n}", false),
        new Slot(OV_HEAD_MID, VIDEO, "中档：标题", "Middle tier: title", "你可能在刷了", "You may be scrolling", false),
        new Slot(OV_HEAD_HEAVY, VIDEO, "重档：标题", "Heavy tier: title", "先停一下", "Pause first", false),
        new Slot(OV_HEAD_ARTICLE, VIDEO, "公众号：标题", "Articles: title", "公众号 · 新的一篇", "Official account · a new article", false),
        new Slot(OV_ASK, VIDEO, "问句（视频）", "Question (video)", "这个视频对你重要吗", "Does this video matter to you", false),
        new Slot(OV_ASK_ARTICLE, VIDEO, "问句（文章）", "Question (article)", "这篇对你重要吗", "Does this article matter to you", false),
        new Slot(OV_IMPORTANT, VIDEO, "按钮：重要", "Button: it matters", "重要", "It matters", false),
        new Slot(OV_JUST_LOOK, VIDEO, "按钮：只是想看看", "Button: just looking", "只是想看看", "Just looking", false),
        new Slot(OV_BACK, VIDEO, "按钮：回去", "Button: go back", "回去做正事", "Back to what matters", false),
        new Slot(OV_BREATH_DONE, VIDEO, "重档：呼吸完的那句", "Heavy tier: after breathing", "要继续，写一句为什么", "To go on, write why", false),
        new Slot(OV_REASON_HINT, VIDEO, "重档：理由框提示", "Heavy tier: reason box hint", "我要看这个，因为……", "I'm watching this because…", false),
        new Slot(OV_REASON_GO, VIDEO, "重档：继续按钮", "Heavy tier: go-on button", "继续看", "Go on", false),

        new Slot(DI_FALLBACK, DISTRACT, "AI 没回话时用的那句", "Line used when the AI doesn't answer", "不要分神了，你应该把主要的精力都花在修身上", "No more drifting — put your main energy back into your practice", true),
        new Slot(DI_RIGHT, DISTRACT, "按钮：没分神", "Button: not drifting", "我那并不是在分神", "I wasn't drifting", false),
        new Slot(DI_GOT, DISTRACT, "按钮：知道了", "Button: got it", "知道了", "Got it", false),
        new Slot(DI_PROMPT, DISTRACT, "给 AI 的说明（生成提醒话用）", "Instructions to the AI (for the reminder)", DISTRACT_PROMPT_DEFAULT, DISTRACT_PROMPT_DEFAULT, true),
    };

    private XinfaTexts() {}

    public static Slot slot(String id) {
        for (Slot s : SLOTS) if (s.id.equals(id)) return s;
        return null;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("xinfa_prefs", Context.MODE_PRIVATE);
    }

    /** 现在用的文字：改过的用改过的，没改过用默认（按界面语言）。 */
    public static String get(Context c, String id) {
        Slot s = slot(id);
        if (s == null) return "";
        String v = c == null ? null : prefs(c).getString("text_" + id, null);
        return v == null || v.trim().isEmpty() ? s.def() : v;
    }

    /** 带变量的文字：把 {name} 换成 value。用户删掉了变量就不换。 */
    public static String get(Context c, String id, String name, String value) {
        return fill(get(c, id), name, value);
    }

    public static boolean changed(Context c, String id) {
        return prefs(c).contains("text_" + id);
    }

    /** 存。跟默认一模一样就当恢复默认（删键），免得默认以后改了跟不上。 */
    public static void set(Context c, String id, String value) {
        Slot s = slot(id);
        if (s == null) return;
        if (value != null && value.length() > s.maxLen) return; // 超长不存（界面先拦）
        if (value == null || value.equals(s.defZh) || value.equals(s.defEn)) {
            reset(c, id);
            return;
        }
        prefs(c).edit().putString("text_" + id, value).apply();
    }

    public static void reset(Context c, String id) {
        prefs(c).edit().remove("text_" + id).apply();
    }

    /** 这条心法开放的文字槽位。 */
    public static java.util.List<Slot> of(String xinfaId) {
        java.util.List<Slot> out = new java.util.ArrayList<>();
        for (Slot s : SLOTS) if (s.xinfaId.equals(xinfaId)) out.add(s);
        return out;
    }

    static String fill(String tpl, String name, String value) {
        if (tpl == null) return "";
        return tpl.replace("{" + name + "}", value == null ? "" : value);
    }

    /** 分神提醒的系统提示：用户的说明＋固定那一句。说明被清空就用默认说明。 */
    static String distractSystem(Context c) {
        String p = get(c, DI_PROMPT).trim();
        if (p.isEmpty()) p = DISTRACT_PROMPT_DEFAULT;
        return p + DISTRACT_PROMPT_FIXED;
    }
}
