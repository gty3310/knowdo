package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 强制页把哪些软件排在前面（用户 2027-01-02）：这个任务里用过的最靠前，不够的按整台手机
 * 用得最多的补，都只从现在能开的软件里挑。任务里用过什么只记在这台手机上，不同步。
 */
final class ForceUse {
    private static final String PREF = "force_used";
    private static final int KEEP = 15;

    private ForceUse() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 这把锁（一个任务一把）里用过的软件，最近用的在前。 */
    static List<String> recent(Context c, String lockId) {
        String s = sp(c).getString(lockId, "");
        return s.isEmpty() ? new ArrayList<String>() : new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    /** 记一次：用了或在强制页上点了这个软件。知行自己和没有图标的不记。 */
    static void note(Context c, String lockId, String pkg) {
        if (pkg == null || pkg.equals(c.getPackageName())) return;
        List<String> now = recent(c, lockId);
        if (!now.isEmpty() && now.get(0).equals(pkg)) return; // 一直在用同一个：不用再写
        if (c.getPackageManager().getLaunchIntentForPackage(pkg) == null) return;
        sp(c).edit().putString(lockId, String.join("\n", push(now, pkg, KEEP))).apply();
    }

    /** 把 pkg 提到最前，只留 keep 个（纯函数，可单测）。 */
    static List<String> push(List<String> recent, String pkg, int keep) {
        List<String> out = new ArrayList<>();
        out.add(pkg);
        for (String p : recent) if (!p.equals(pkg) && out.size() < keep) out.add(p);
        return out;
    }

    /** 能开的软件里最靠前的 n 个：本任务用过的（最近的在前），再按前台时长补（纯函数，可单测）。 */
    static List<String> rank(Collection<String> openable, List<String> recent, Map<String, Long> time, int n) {
        List<String> out = new ArrayList<>();
        for (String p : recent) if (openable.contains(p) && out.size() < n) out.add(p);
        List<String> others = new ArrayList<>(openable);
        others.removeAll(out);
        out.addAll(ForceMode.mostUsed(others, time, n - out.size()));
        return out;
    }
}
