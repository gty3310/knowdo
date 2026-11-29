package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 陪修四件（点头像页 · 陪修签）：用户立的规矩、小王阳明陪着一起守的事。
 * 每件一个「暂停」开关，只存本机 SharedPreferences（peixiu），缺省未暂停。
 *
 * 接线现状（v2.16.0 开发口径，诚实分层）：
 * - sleep：真接——SleepRetry 排程/触发前先查 isPaused，暂停时不排不补读；
 * - morning：真接——MorningGate.engageCountdown 起表前先查，暂停时不起倒计时
 *   （晨间页照常能填，只是不再自动起表催）；
 * - evening / audit：触发在心法引擎/服务端周审侧，本版只存开关，待那两侧
 *   落地时来读。
 */
public final class Peixiu {

    public static final String KEY_EVENING = "evening";
    public static final String KEY_MORNING = "morning";
    public static final String KEY_SLEEP = "sleep";
    public static final String KEY_AUDIT = "audit";

    public static final String[] KEYS = {
            KEY_EVENING, KEY_MORNING, KEY_SLEEP, KEY_AUDIT };

    private static final String PREF = "peixiu";

    private Peixiu() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean isPaused(Context c, String key) {
        return prefs(c).getBoolean("paused_" + key, false);
    }

    public static void setPaused(Context c, String key, boolean paused) {
        prefs(c).edit().putBoolean("paused_" + key, paused).apply();
    }
}
