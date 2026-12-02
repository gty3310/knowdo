package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.List;

/**
 * 熄屏时提醒策略（v2.17.0）：用户在设置「提醒」页里定熄屏时能不能出声、
 * 能不能震动；所有提醒出口统一问本类，不各处散写判断。
 *
 * 决策表（decide，纯函数可单测）：
 * - 亮屏：全按现状，能声能震，不拦
 * - 熄屏＋任务自己设了「声音」（alarmMode=sound，用户拿它当闹钟）：必须出声，震动照常
 * - 熄屏＋普通任务：按两个开关——允许声音（默认关）、允许震动（默认开）
 *
 * 设置只存本地 prefs，本版不做云端同步。
 * 另管一条动态线：熄屏那一刻停掉正在播的非例外铃声（响铃方开播时向本类
 * 登记 MediaPlayer＋是否例外，停播时注销）；例外（闹钟）的铃不许停。
 * 再亮屏不自动续响。
 */
public final class ScreenOffPolicy {

    private static final String PREFS = "screen_off_policy";
    private static final String KEY_SOUND = "sound_allowed";
    private static final String KEY_VIBRATE = "vibrate_allowed";

    /** 一次提醒的裁决：能不能出声、能不能震动。 */
    public static final class Decision {
        public final boolean sound;
        public final boolean vibrate;
        Decision(boolean sound, boolean vibrate) {
            this.sound = sound;
            this.vibrate = vibrate;
        }
    }

    /** 纯决策：亮屏不拦；熄屏看例外与开关。 */
    public static Decision decide(boolean screenOn, boolean soundAllowed,
                                  boolean vibrateAllowed, boolean taskSoundException) {
        if (screenOn) return new Decision(true, true);
        if (taskSoundException) return new Decision(true, true);
        return new Decision(soundAllowed, vibrateAllowed);
    }

    private ScreenOffPolicy() { }

    // ---------------- 设置存取（本地 prefs） ----------------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean soundAllowed(Context c) {
        return prefs(c).getBoolean(KEY_SOUND, false);
    }

    public static boolean vibrateAllowed(Context c) {
        return prefs(c).getBoolean(KEY_VIBRATE, true);
    }

    public static void setSoundAllowed(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_SOUND, on).apply();
    }

    public static void setVibrateAllowed(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_VIBRATE, on).apply();
    }

    // ---------------- 现场裁决 ----------------

    public static boolean isScreenOff(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm == null || !pm.isInteractive();
    }

    /** 按当下屏幕状态＋设置＋例外给一次裁决。 */
    public static Decision forNow(Context c, boolean taskSoundException) {
        return decide(!isScreenOff(c), soundAllowed(c), vibrateAllowed(c), taskSoundException);
    }

    /** 任务是否属「设了声音」的闹钟例外：alarmMode 恰为 sound 才算。 */
    public static boolean isSoundException(Context c, String taskId) {
        if (taskId == null) return false;
        try {
            TaskItem t = new TaskStore(c).byId(taskId);
            return t != null && TaskItem.ALARM_SOUND.equals(t.alarmMode);
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------- 正在播的铃声登记（供熄屏动态停声） ----------------

    private static final class RingEntry {
        final MediaPlayer player;
        final boolean exception;
        RingEntry(MediaPlayer p, boolean ex) { player = p; exception = ex; }
    }

    private static final List<RingEntry> RINGS = new ArrayList<>();

    /** 响铃方开播成功后登记；停播/释放时务必注销。 */
    public static synchronized void registerRing(MediaPlayer player, boolean exception) {
        if (player == null) return;
        for (RingEntry e : RINGS) if (e.player == player) return;
        RINGS.add(new RingEntry(player, exception));
    }

    public static synchronized void unregisterRing(MediaPlayer player) {
        if (player == null) return;
        for (int i = RINGS.size() - 1; i >= 0; i--) {
            if (RINGS.get(i).player == player) RINGS.remove(i);
        }
    }

    /**
     * 熄屏那一刻（FloatService 的 SCREEN_OFF 接收转交）：停掉非例外的在播铃声。
     * AlarmRing 与 IdleStage 的铃没有任务声音例外，一律停；登记表里的
     * TaskAlarmActivity / AlarmOverlay 铃声只停非例外的。
     */
    public static void onScreenOff(Context c) {
        if (AlarmRing.isRinging()) AlarmRing.stop(c);
        List<RingEntry> snapshot;
        synchronized (ScreenOffPolicy.class) { snapshot = new ArrayList<>(RINGS); }
        for (RingEntry e : snapshot) {
            if (e.exception) continue;
            try { e.player.stop(); } catch (Exception ignored) { }
        }
    }
}
