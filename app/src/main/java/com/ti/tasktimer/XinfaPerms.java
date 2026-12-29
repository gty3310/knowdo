package com.ti.tasktimer;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.SpecScope;
import com.ti.tasktimer.engine.block.XinfaSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * 心法用到的系统权限（XINFA-BLOCKS 11.14）：缺了照样能存能开，卡片上写「现在不起作用」，点一下去开。
 * 「日历」不是系统权限，日程由同步带来，这里不查。
 */
final class XinfaPerms {

    private XinfaPerms() {}

    static boolean granted(Context c, String perm) {
        switch (perm) {
            case "accessibility":
                return KnowDoAccessibilityService.isEnabled(c);
            case "overlay":
                return AlertHelper.canDrawOverlays(c);
            case "float_window":
                // 不是系统权限：解锁事件靠悬浮小窗的服务收（早上第一次解锁，4d）
                return FloatingWindow.enabled(c);
            case "notification": {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                return nm == null || nm.areNotificationsEnabled();
            }
            default:
                return true;
        }
    }

    /** 这条心法还缺哪些权限。 */
    static List<String> missing(Context c, XinfaSpec s) {
        List<String> out = new ArrayList<>();
        for (String p : SpecScope.permissions(BlockRegistry.standard(), s)) {
            if (!granted(c, p)) out.add(p);
        }
        return out;
    }

    /** 「悬浮窗、无障碍」。 */
    static String names(List<String> perms) {
        StringBuilder b = new StringBuilder();
        for (String p : perms) {
            if (b.length() > 0) b.append(Strings.en() ? ", " : "、");
            b.append(Strings.xinfaPermName(p));
        }
        return b.toString();
    }

    /** 打开系统里对应的那一页。 */
    static void open(Activity a, String perm) {
        Intent i;
        if ("accessibility".equals(perm)) {
            i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        } else if ("float_window".equals(perm)) {
            i = new Intent(a, SettingsActivity.class);
        } else if ("overlay".equals(perm)) {
            i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + a.getPackageName()));
        } else {
            i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName());
        }
        try {
            a.startActivity(i);
        } catch (Exception e) {
            CrashReporter.crumb("xinfa_perm_open_fail:" + perm + ":" + Build.VERSION.SDK_INT);
            a.startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }
}
