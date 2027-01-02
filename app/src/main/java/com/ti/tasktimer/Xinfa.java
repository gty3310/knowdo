package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 心法（v2.5.0 demo）：给知行里的 AI 助理预装的行为法则。
 *
 * 本版只做 demo：条目可看、可改文字、可演示弹出样子；真触发（定时、
 * 分神联动）、真锁软件、云端同步都不在本版。编辑只存本地
 * SharedPreferences（xinfa_prefs），不上云。
 *
 * 例外（后台分神巡查版）：「分神提醒」（id=distract）已接真触发——
 * BgPatrol 每半小时巡查、过线时按本条现行正文请 AI 生成提醒话弹大窗。
 * 开关存 on_<id>（默认开），关了巡查不弹。
 * 「一次只看一个」（id=one_video）也已接真触发：WechatVideoWatch（无障碍服务）在微信视频号/公众号里
 * 逐个视频盖卡问一下，同样读 on_<id> 开关。
 * 「到点睡觉」（id=bedtime）也已接真触发：BedtimeLock 22:30 问几点睡、到点可改一次、之后锁到早上。
 * 「课前自勉」（preclass）和「晚间收束」（night）从心法积木第 2 步起改由积木跑（XinfaBlocks）：
 * 正文、开关存在本机库 specs（XINFA-BLOCKS 11.4），旧的 xinfa_prefs 只在第一次迁入时读、之后照写一份备着；
 * 其余三条仍读 xinfa_prefs、行为不变。
 *
 * 正文是用户 2026-11-28 逐字给定的话，语音转写存疑处照录不改。
 */
public final class Xinfa {

    public static final class Item {
        public final String id;
        public final String nameZh, nameEn;
        public final String descZh, descEn;      // 一句话说明（默认值）
        public final String triggerZh, triggerEn; // 触发时机（默认值）
        public final String bodyZh;               // 正文（用户原文，中英同文）
        public final boolean lockDefault;         // 是否锁软件（默认）
        public final boolean onDefault;           // 启用开关默认值：会真出手的新心法一律默认关
        /**
         * 不是积木跑的旧心法，自己声明用没用到屏幕监测（看前台软件、屏幕内容或守卫的分神判定）。
         * 积木心法不看这里，从积木定义里认（NoGuardXinfa / ScreenWatch）。
         */
        private boolean watchesScreen;

        Item(String id, String nameZh, String nameEn, String descZh, String descEn,
             String triggerZh, String triggerEn, String bodyZh, boolean lockDefault) {
            this(id, nameZh, nameEn, descZh, descEn, triggerZh, triggerEn, bodyZh, lockDefault, true);
        }

        Item(String id, String nameZh, String nameEn, String descZh, String descEn,
             String triggerZh, String triggerEn, String bodyZh, boolean lockDefault, boolean onDefault) {
            this.id = id;
            this.nameZh = nameZh; this.nameEn = nameEn;
            this.descZh = descZh; this.descEn = descEn;
            this.triggerZh = triggerZh; this.triggerEn = triggerEn;
            this.bodyZh = bodyZh;
            this.lockDefault = lockDefault;
            this.onDefault = onDefault;
        }

        /** 只在下面 STARTERS 里建条目时用：这条旧心法看屏幕。 */
        Item screen() { watchesScreen = true; return this; }

        /** 旧心法自己声明的「看屏幕」；积木心法一律 false，要问 NoGuardXinfa.usesScreen。 */
        public boolean watchesScreen() { return watchesScreen; }
    }

    public static final Item[] STARTERS = {
        new Item("distract",
            "分神提醒", "Distraction reminder",
            "分神时，提醒我回到动机至善", "When I drift, call me back to a pure motive",
            "每半小时后台巡查：近半小时主线占比不到一半，或被判分神落段两次以上时",
            "Every 30 min in the background: when the last half hour is mostly off-track, or drift was flagged twice or more",
            "你有没有做到动机至善，自心了无",
            false).screen(), // 读守卫的主线占比和分神落段
        new Item("preclass",
            "课前自勉", "Before class",
            "上张老师的课之前，先自勉一段", "A few words to myself before Teacher Zhang's class",
            "每次上张老师的课之前", "Before each of Teacher Zhang's classes",
            "相同的自己得不到不同的未来\n"
                + "想一想张老师会如何安排我今天的学习\n"
                + "我今天愿意像 40 岁的张老师一样去学习\n"
                + "发乎人情，了无私心，与课堂不符的一切，敢然放下",
            false),
        new Item("night",
            "晚间收束", "Evening wind-down",
            "晚上下课后，先商量今晚怎么收束", "After evening class, plan the wind-down together",
            "每天晚上下课（约 22:00）", "Every evening after class (about 22:00)",
            "先问我今晚打算几点睡、睡觉之前打算完成什么事，提醒我「早上比晚上要好」，"
                + "一起商量哪些事必须晚上干完；到了我设的睡觉点，购物、聊天、视频、"
                + "浏览器这类软件全部列入 blacklist、打开就被 block",
            true),
        new Item(WechatVideoWatch.XINFA_ID,
            "一次只看一个", "One video at a time",
            "刷视频号、看公众号时，每一个都先问我：重要，还是只是想看看", "In WeChat Channels and articles, ask me each time: important, or just looking?",
            TriggerKnobs.ONE_VIDEO_ZH,
            "When I open WeChat Channels or an official-account article; on every new video (judged by its title, compared on the phone only, never stored or sent), and when the title can't be read, again after 300 s without asking. "
                + "A video a friend sent or I searched for plays its first one freely. "
                + "After 2 \"just looking\" in a row, or 3 videos skipped in under 10 s: show the count and time, wait 5 s. "
                + "After 10 minutes in one go, or while a task timer runs: breathe 10 s first, then write \"I'm watching this because…\" to go on",
            "看一个视频就是一个视频。每看完一个，先问问自己：这个对我重要吗，还是只是想看看？",
            false, false).screen(), // 读微信视频号、公众号的屏幕
        new Item(BedtimeLock.XINFA_ID,
            "到点睡觉", "Bedtime lock",
            "说好几点睡就几点睡，到点只留微信急事", "Sleep when I said I would; at bedtime only urgent WeChat stays",
            TriggerKnobs.BEDTIME_ZH,
            "Every night at 10:30 pm ask what time I'll sleep; at bedtime ask once more, I may change it once, "
                + "at most 120 minutes later, then no more delays. After that every app is covered full screen, "
                + "except WeChat chats, WeChat calls and phone calls, until 6:00 am",
            "说好几点睡就几点睡。到点放下手机，除了微信里的急事，什么都不碰",
            true, false),
    };

    private static final String PREF = "xinfa_prefs";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static Item byId(String id) {
        for (Item it : STARTERS) if (it.id.equals(id)) return it;
        return null;
    }

    /**
     * 任何一条心法的名字：预装的按界面语言；用户自建的从 specs 取（11.13，Xinfa.byId 认不出它们）。
     * 都找不到回 null。
     */
    public static String nameOf(Context c, String id) {
        Item it = byId(id);
        if (it != null) return Strings.en() ? it.nameEn : it.nameZh;
        com.ti.tasktimer.engine.block.XinfaSpec sp = XinfaBlocks.spec(c, id);
        return sp == null || sp.name().isEmpty() ? null : sp.name();
    }

    /** 任何一条心法的正文（给 AI 看、给卡片用）；用户自建的从 specs 取。找不到回空串。 */
    public static String bodyOf(Context c, String id) {
        Item it = byId(id);
        if (it != null) return body(c, it);
        com.ti.tasktimer.engine.block.XinfaSpec sp = XinfaBlocks.spec(c, id);
        return sp == null ? "" : sp.body();
    }

    /** 当前正文：用户改过的用改过的，没改过用预装原文。 */
    public static String body(Context c, Item it) {
        if (XinfaBlocks.isBlockXinfa(it.id)) {
            com.ti.tasktimer.engine.block.XinfaSpec sp = XinfaBlocks.spec(c, it.id);
            if (sp != null) return sp.body();
        }
        String v = prefs(c).getString("body_" + it.id, null);
        return v == null ? it.bodyZh : v;
    }

    /** 当前触发时机文字：用户改过的用改过的。 */
    public static String trigger(Context c, Item it) {
        if (XinfaBlocks.isBlockXinfa(it.id)) {
            // 积木心法：触发说明由积木回读生成，说的就是会执行的（设计 7 节第 2 条）
            com.ti.tasktimer.engine.block.XinfaSpec sp = XinfaBlocks.spec(c, it.id);
            if (sp != null) {
                // 编辑器里可以把触发删光、换掉：没有就明说，不能拿旧文字充数
                if (sp.triggers().isEmpty()) return Strings.xinfaNoTrigger();
                return new com.ti.tasktimer.engine.block.SpecReadback(
                        com.ti.tasktimer.engine.block.BlockRegistry.standard(), Strings.en())
                        .step(sp.triggers().get(0), sp);
            }
        }
        String v = prefs(c).getString("trigger_" + it.id, null);
        if (v != null) return v;
        return Strings.en() ? it.triggerEn : it.triggerZh;
    }

    /** 列表上的一句话说明：正文被改过时取正文首行，没改过用预装说明。 */
    public static String desc(Context c, Item it) {
        String v = XinfaBlocks.isBlockXinfa(it.id) ? body(c, it) : prefs(c).getString("body_" + it.id, null);
        if (v != null && v.equals(it.bodyZh)) v = null;
        if (v == null) return Strings.en() ? it.descEn : it.descZh;
        String t = v.trim();
        int nl = t.indexOf('\n');
        if (nl >= 0) t = t.substring(0, nl);
        return t;
    }

    public static boolean lockApps(Context c, Item it) {
        return prefs(c).getBoolean("lock_" + it.id, it.lockDefault);
    }

    /** 条目启用开关。默认值看条目：分神提醒默认开（沿用）；一次只看一个、到点睡觉默认关，用户主动打开才生效。 */
    public static boolean isOn(Context c, Item it) {
        if (XinfaBlocks.isBlockXinfa(it.id)) {
            // 这两条从来没有开关（11.4），isOn 的旧默认值不算用户的选择：以库里的 mode 为准，默认关
            com.ti.tasktimer.engine.block.XinfaSpec sp = XinfaBlocks.spec(c, it.id);
            return sp != null && com.ti.tasktimer.engine.block.XinfaSpec.MODE_LIVE.equals(sp.mode());
        }
        return prefs(c).getBoolean("on_" + it.id, it.onDefault);
    }

    /**
     * 三条旧心法的开关。积木心法（课前自勉、晚间收束、自建的）的开关可能要过门、可能锁着、可能没填好，
     * 必须走 XinfaSaver.setMode 把结果告诉用户，不能走这里悄悄失败（#41 复查）。
     */
    public static void setOn(Context c, Item it, boolean on) {
        if (XinfaBlocks.isBlockXinfa(it.id)) throw new IllegalArgumentException("use XinfaSaver: " + it.id);
        prefs(c).edit().putBoolean("on_" + it.id, on).apply();
        // 同一账号的每台设备上一样（4g，用户 2026-12-30）：记下开关和时刻，跟着 user_state.xinfa_prefs 同步
        XinfaPrefs.noteOn(c, it.id, on);
    }

    /** 同步前：这台设备上亲手开关过、还没记进同步那份的旧心法，先按很旧的时刻记进去（XinfaPrefs.seedOn）。 */
    static void seedCloudOn(Context c) {
        for (Item it : STARTERS) {
            if (XinfaBlocks.isBlockXinfa(it.id)) continue;
            SharedPreferences p = prefs(c);
            XinfaPrefs.seedOn(c, it.id, p.contains("on_" + it.id), p.getBoolean("on_" + it.id, it.onDefault));
        }
    }

    /**
     * 同步后：按合并好的开关改本机的。正锁着的「到点睡觉」不在这时被另一台设备关掉，解开后下一次同步再换上
     * （和心法云端表的锁定中先存着同一个道理，11.17）。返回改了几条。
     */
    static int applyCloudOn(Context c) {
        org.json.JSONObject o = XinfaPrefs.load(c);
        int changed = 0;
        for (Item it : STARTERS) {
            if (XinfaBlocks.isBlockXinfa(it.id)) continue;
            Boolean want = XinfaPrefs.onOf(o, it.id);
            if (want == null || want == isOn(c, it)) continue;
            if (!want && BedtimeLock.XINFA_ID.equals(it.id) && BedtimeLock.lockedNow(c)) continue;
            prefs(c).edit().putBoolean("on_" + it.id, want).apply();
            changed++;
        }
        return changed;
    }

    /** 三条旧心法的保存；积木心法走编辑器（XinfaSaver.save），理由同上。 */
    public static void save(Context c, Item it, String body, String trigger, boolean lock) {
        if (XinfaBlocks.isBlockXinfa(it.id)) throw new IllegalArgumentException("use XinfaSaver: " + it.id);
        prefs(c).edit()
            .putString("body_" + it.id, body)
            .putString("trigger_" + it.id, trigger)
            .putBoolean("lock_" + it.id, lock)
            .apply();
    }

    private Xinfa() {}
}
