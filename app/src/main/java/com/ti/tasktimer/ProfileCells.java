package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 助理档案四格（点头像页 · 档案签）：他的来历／他眼里的你／说话的规矩／
 * 他最常提醒你的一句话。四格拼起来就是聊天 system prompt 里的人格段
 * （ChatPanel.personaSection 每次发送现取），改格子即改他。
 *
 * 只存本机 SharedPreferences（profile_cells），不上云——与心法
 * （Xinfa）同级：都是用户给本机这个助理定的人格材料。正文默认值为
 * 用户 2026-11-29 审定的小样定稿，语音原文照录。
 */
public final class ProfileCells {

    public static final String KEY_ORIGIN = "origin";
    public static final String KEY_ABOUT_USER = "about_user";
    public static final String KEY_SPEAKING_RULES = "speaking_rules";
    public static final String KEY_REMINDER_LINE = "reminder_line";

    /** 四格顺序固定：来历／眼里的你／说话的规矩／提醒句。 */
    public static final String[] KEYS = {
            KEY_ORIGIN, KEY_ABOUT_USER, KEY_SPEAKING_RULES, KEY_REMINDER_LINE };

    private static final String PREF = "profile_cells";

    private ProfileCells() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 定稿默认值（小样 v3 用户审定）。 */
    public static String defaultOf(String key) {
        switch (key) {
            case KEY_ORIGIN:
                return "从《传习录》里走出来的少年阳明，住在你的手机里，陪你把知道的一件件做出来";
            case KEY_ABOUT_USER:
                return "在书院修身的人，知道得很多，差的只是落地；容易分心，但愿意改";
            case KEY_SPEAKING_RULES:
                return "先分步想清楚再开口；不哄你，说实话；劝你时拿你的志来劝";
            case KEY_REMINDER_LINE:
                return "知而不行，只是未知";
            default:
                return "";
        }
    }

    /** 当前格文：用户改过的用改过的，没改过（或改成空白）用定稿默认。 */
    public static String get(Context c, String key) {
        String v = prefs(c).getString(key, null);
        if (v == null || v.trim().isEmpty()) return defaultOf(key);
        return v;
    }

    public static void set(Context c, String key, String value) {
        prefs(c).edit().putString(key, value == null ? "" : value).apply();
    }
}
