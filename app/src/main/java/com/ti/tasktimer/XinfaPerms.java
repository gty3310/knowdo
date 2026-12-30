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
            case "one_video":
                // 不是系统权限：视频号里换没换、选了几次「只是想看看」是「一次只看一个」判的（4d）
                return KnowDoAccessibilityService.isEnabled(c) && WechatVideoWatch.watching(c);
            case "idle_nag":
                // 不是系统权限：空了多久是空档提醒算的（4d）
                return IdleGuard.enabled(c) && IdleNag.nagActive(c);
            case "notification": {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                return nm == null || nm.areNotificationsEnabled();
            }
            case "dnd": {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                return nm != null && nm.isNotificationPolicyAccessGranted();
            }
            case "notify_read": {
                String on = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
                return on != null && on.contains(c.getPackageName() + "/");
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
        } else if ("float_window".equals(perm) || "idle_nag".equals(perm)) {
            i = new Intent(a, SettingsActivity.class);
        } else if ("one_video".equals(perm)) {
            // 无障碍没开先去开无障碍；开了就是「一次只看一个」关着，回心法列表去开
            i = KnowDoAccessibilityService.isEnabled(a)
                    ? new Intent(a, XinfaActivity.class) : new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        } else if ("dnd".equals(perm)) {
            i = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
        } else if ("notify_read".equals(perm)) {
            i = new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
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
