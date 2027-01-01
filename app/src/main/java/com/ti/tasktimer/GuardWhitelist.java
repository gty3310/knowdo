package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 必要工具（原「守卫白名单」，用户 2026-12-31 定、2027-01-01 改名）：名单里的软件
 * 屏幕内容守卫与专注守卫都不看、不问、不拦（黄图也不查，与任务主软件的豁免同口径）。
 * 电话、短信、相机、计算器、启用着的输入法默认就在名单里，用户可以自己取消；
 * 被他放进某个工作环境的软件不再按默认算（亲手配的名单优先）。
 *
 * 和「任务软件名单」（按任务生成）、全屏锁白名单（{@link AppClass}）各是各的。
 *
 * 一个软件一个键 screenguard/wl_包名（false＝用户取消了默认勾上的）：跟账号走时
 * 按软件逐个合并，两台手机各加一个不会互相盖掉（见 {@link SettingsCatalog}）。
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
        if (pkg == null || pkg.isEmpty()) return false;
        Map<String, ?> all = prefs(c).getAll();
        Object stored = all.get(PREFIX + pkg);
        if (stored != null) return Boolean.TRUE.equals(stored);
        return presets(c).contains(pkg) && !inAnyEnv(WorkEnv.appsIn(all), pkg);
    }

    static Set<String> all(Context c) {
        Map<String, ?> all = prefs(c).getAll();
        Set<String> out = packagesIn(all);
        Map<String, Set<String>> envs = WorkEnv.appsIn(all);
        for (String pkg : presets(c)) {
            if (!all.containsKey(PREFIX + pkg) && !inAnyEnv(envs, pkg)) out.add(pkg);
        }
        return out;
    }

    static boolean inAnyEnv(Map<String, Set<String>> envs, String pkg) {
        for (Set<String> apps : envs.values()) {
            if (apps.contains(pkg)) return true;
        }
        return false;
    }

    /** 从整份偏好里挑出亲手勾进名单的包名。 */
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

    /** 新装软件那一问里选了「不归类」：记一笔不是必要工具，别的手机不用再问。 */
    static void decline(Context c, String pkg) {
        prefs(c).edit().putBoolean(PREFIX + pkg, false).apply();
    }

    static void remove(Context c, String pkg) {
        // 默认勾上的要记下「取消了」，光删键下次又回来
        if (presets(c).contains(pkg)) prefs(c).edit().putBoolean(PREFIX + pkg, false).apply();
        else prefs(c).edit().remove(PREFIX + pkg).apply();
    }

    private static final long PRESET_TTL_MS = 10 * 60 * 1000L;
    private static Set<String> presets;
    private static long presetsAt;

    /** 这台手机上默认算必要工具的软件：默认电话、默认短信、系统相机、计算器、日历、相册、VPN、启用着的输入法。 */
    static synchronized Set<String> presets(Context c) {
        long now = System.currentTimeMillis();
        if (presets != null && now - presetsAt < PRESET_TTL_MS) return presets;
        Set<String> out = new TreeSet<>();
        try {
            String dialer = LockPass.dialer(c);
            if (dialer != null) out.add(dialer);
        } catch (Exception e) {
            android.util.Log.w("GuardWhitelist", "read dialer failed", e);
        }
        try {
            String sms = android.provider.Telephony.Sms.getDefaultSmsPackage(c);
            if (sms != null) out.add(sms);
        } catch (Exception e) {
            android.util.Log.w("GuardWhitelist", "read sms app failed", e);
        }
        try {
            android.content.Intent shot = new android.content.Intent(
                    android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            for (android.content.pm.ResolveInfo r : c.getPackageManager().queryIntentActivities(shot, 0)) {
                String pkg = r.activityInfo.packageName;
                if (SysPkgs.isSystemApp(c, pkg)) out.add(pkg); // 第三方拍照软件不算
            }
            for (AppLister.AppInfo a : AppLister.launchableApps(c)) {
                if (a.pkg.contains("calculator") && SysPkgs.isSystemApp(c, a.pkg)) out.add(a.pkg);
            }
        } catch (Exception e) {
            android.util.Log.w("GuardWhitelist", "find camera or calculator failed", e);
        }
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            for (String category : new String[]{android.content.Intent.CATEGORY_APP_CALENDAR,
                    android.content.Intent.CATEGORY_APP_GALLERY}) {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_MAIN)
                        .addCategory(category);
                for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                    String pkg = r.activityInfo.packageName;
                    if (SysPkgs.isSystemApp(c, pkg)) out.add(pkg);
                }
            }
            Set<String> browsers = new TreeSet<>();
            android.content.Intent web = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("http://example.com"))
                    .addCategory(android.content.Intent.CATEGORY_BROWSABLE);
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(web,
                    android.content.pm.PackageManager.MATCH_ALL)) {
                browsers.add(r.activityInfo.packageName);
            }
            // 带 VPN 功能的浏览器不算：浏览器里的内容照查
            for (android.content.pm.ResolveInfo r : pm.queryIntentServices(
                    new android.content.Intent("android.net.VpnService"), 0)) {
                if (!browsers.contains(r.serviceInfo.packageName)) out.add(r.serviceInfo.packageName);
            }
        } catch (Exception e) {
            android.util.Log.w("GuardWhitelist", "find calendar, gallery or vpn failed", e);
        }
        try {
            // 只认用户启用着的输入法：有些大软件里带一个没启用的输入法，不能整个放过
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                    c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                for (android.view.inputmethod.InputMethodInfo i : imm.getEnabledInputMethodList()) {
                    out.add(i.getPackageName());
                }
            }
        } catch (Exception e) {
            android.util.Log.w("GuardWhitelist", "list input methods failed", e);
        }
        presets = out;
        presetsAt = now;
        return out;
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
