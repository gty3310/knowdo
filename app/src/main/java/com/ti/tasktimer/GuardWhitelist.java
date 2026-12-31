package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 守卫白名单（用户 2026-12-31 定）：用户自己挑的软件，屏幕内容守卫与专注守卫
 * 都不看、不问、不拦（黄图也不查，与任务主软件的豁免同口径）。
 *
 * 和「任务软件名单」（按任务生成）、全屏锁白名单（{@link AppClass}）各是各的。
 *
 * 一个软件一个键 screenguard/wl_包名：跟账号走时按软件逐个合并，两台手机各加
 * 一个不会互相盖掉（见 {@link SettingsCatalog}）。
 *
 * 锁定中（到点睡觉、心法积木锁、盖住 3 分钟）只许移除、不许添加，不留后门。
 */
final class GuardWhitelist {
    private static final String PREF = "screenguard";
    static final String PREFIX = "wl_";

    private GuardWhitelist() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static boolean has(Context c, String pkg) {
        return pkg != null && !pkg.isEmpty() && Boolean.TRUE.equals(prefs(c).getAll().get(PREFIX + pkg));
    }

    static Set<String> all(Context c) {
        return packagesIn(prefs(c).getAll());
    }

    /** 从整份偏好里挑出白名单里的包名。 */
    static Set<String> packagesIn(Map<String, ?> all) {
        Set<String> out = new TreeSet<>();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            if (k.startsWith(PREFIX) && k.length() > PREFIX.length() && Boolean.TRUE.equals(e.getValue())) {
                out.add(k.substring(PREFIX.length()));
            }
        }
        return out;
    }

    /** 加进白名单；锁定中不加，回 false。 */
    static boolean add(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || locked(c)) return false;
        prefs(c).edit().putBoolean(PREFIX + pkg, true).apply();
        return true;
    }

    static void remove(Context c, String pkg) {
        prefs(c).edit().remove(PREFIX + pkg).apply();
    }

    /** 现在有没有锁着：锁着就不许往白名单里加。 */
    static boolean locked(Context c) {
        return AppBlock.isActive(c) || BedtimeLock.lockedNow(c) || XinfaLock.anyActive(c);
    }

    /** 眼前正在用的是不是白名单里的软件（巡查弹窗用：别盖在放行的软件上）。 */
    static boolean foregroundListed(Context c) {
        String fg = null;
        KnowDoAccessibilityService svc = KnowDoAccessibilityService.get();
        if (svc != null) fg = svc.foregroundPackage();
        if (fg == null) {
            try {
                fg = new UsageStatsDetector().foregroundPackage(c);
            } catch (Exception e) {
                android.util.Log.w("GuardWhitelist", "read foreground failed", e);
            }
        }
        return has(c, fg);
    }
}
