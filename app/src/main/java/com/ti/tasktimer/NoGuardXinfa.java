package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.ScreenWatch;
import com.ti.tasktimer.engine.block.XinfaSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * 免监测任务里的心法（用户 2027-01-02 定）：任务勾了「不需要监测分神」，计时中凡是用到屏幕监测的
 * 心法默认一起停；在任务编辑页长按齿轮，可以挑哪几条照常跑。
 *
 * 用没用到屏幕监测不靠手写名单：积木心法看它用的积木（{@link ScreenWatch}，积木定义上的
 * watchesScreen），三条不是积木跑的旧心法看条目自己的声明（{@link Xinfa.Item#watchesScreen()}）。
 * 只管动作、不看屏幕的（如到点睡觉按钟点锁、只盖住软件）不算，照常跑。
 *
 * 「保留」是账号设置：screenguard/ngkeep_心法id，跟着 update_prefs 同步到每台设备（铁律，
 * SettingsCatalog 登记）。默认不保留＝停。对所有免监测任务一样，不按任务分开记。
 */
public final class NoGuardXinfa {

    private static final String TAG = "NoGuardXinfa";
    static final String PREF = "screenguard";
    static final String KEEP = "ngkeep_";

    private NoGuardXinfa() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 这条心法免监测时是否照常跑（用户挑的）。 */
    public static boolean kept(Context c, String xinfaId) {
        return xinfaId != null && sp(c).getBoolean(KEEP + xinfaId, false);
    }

    public static void setKept(Context c, String xinfaId, boolean keep) {
        if (xinfaId == null || xinfaId.isEmpty()) return;
        sp(c).edit().putBoolean(KEEP + xinfaId, keep).apply();
    }

    /** 这条心法用没用到屏幕监测。读不出的积木心法按没用到算（不会因此被停）并留日志。 */
    public static boolean usesScreen(Context c, String xinfaId) {
        if (xinfaId == null || xinfaId.isEmpty()) return false;
        Xinfa.Item it = Xinfa.byId(xinfaId);
        if (it != null && !XinfaBlocks.isBlockXinfa(xinfaId)) return it.watchesScreen();
        XinfaSpec s = XinfaBlocks.spec(c, xinfaId);
        if (s == null) {
            Log.w(TAG, "spec unreadable, treated as not watching: " + xinfaId);
            return false;
        }
        return ScreenWatch.uses(s, BlockRegistry.standard());
    }

    /** 纯判定（供单测）：免监测任务计时中、用到屏幕、没被保留，才停。 */
    static boolean decide(boolean suppressed, boolean usesScreen, boolean kept) {
        return suppressed && usesScreen && !kept;
    }

    /** 现在这条心法该不该停（当前计时的任务勾了「不需要监测分神」时）。 */
    public static boolean paused(Context c, String xinfaId) {
        if (!GuardGate.suppressed(c)) return false; // 先判这个：平时零开销
        return decide(true, usesScreen(c, xinfaId), kept(c, xinfaId));
    }

    /** 列表里的一条：用到屏幕监测的心法。 */
    static final class Entry {
        final String id;
        final String name;
        final boolean on;
        boolean kept;

        Entry(String id, String name, boolean on, boolean kept) {
            this.id = id;
            this.name = name;
            this.on = on;
            this.kept = kept;
        }
    }

    /** 用到屏幕监测的全部心法（预装的在前，自建的按新建先后），开着没开都列。 */
    static List<Entry> entries(Context c) {
        List<Entry> out = new ArrayList<>();
        boolean en = Strings.en();
        for (Xinfa.Item it : Xinfa.STARTERS) {
            try {
                if (!usesScreen(c, it.id)) continue;
                out.add(new Entry(it.id, en ? it.nameEn : it.nameZh, Xinfa.isOn(c, it), kept(c, it.id)));
            } catch (Exception e) {
                Log.w(TAG, "starter check failed: " + it.id, e);
            }
        }
        for (XinfaSpec s : XinfaBlocks.userSpecs(c)) {
            if (!ScreenWatch.uses(s, BlockRegistry.standard())) continue;
            String name = s.name().isEmpty() ? s.id() : s.name();
            out.add(new Entry(s.id(), name, XinfaSpec.MODE_LIVE.equals(s.mode()), kept(c, s.id())));
        }
        return out;
    }

    /** 免监测任务计时时会被停下的那几条（开着的、没保留的）的名字。 */
    static List<String> pausedNames(Context c) {
        List<String> out = new ArrayList<>();
        for (Entry e : entries(c)) if (e.on && !e.kept) out.add(e.name);
        return out;
    }

    /** 免监测任务开始时留一条痕：停了哪几条、保留了哪几条。失败只记日志。 */
    static void logPaused(Context c, String why) {
        try {
            List<String> paused = new ArrayList<>();
            List<String> keptOn = new ArrayList<>();
            for (Entry e : entries(c)) {
                if (!e.on) continue;
                if (e.kept) keptOn.add(e.name); else paused.add(e.name);
            }
            if (paused.isEmpty() && keptOn.isEmpty()) return;
            TimerState.logEvent(c, "免监测任务" + why + "：停用心法 "
                    + (paused.isEmpty() ? "无" : String.join("、", paused))
                    + (keptOn.isEmpty() ? "" : "；照常 " + String.join("、", keptOn)));
        } catch (Exception e) {
            Log.w(TAG, "logPaused failed", e);
        }
    }
}
