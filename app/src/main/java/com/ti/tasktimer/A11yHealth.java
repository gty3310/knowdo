package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

/**
 * 无障碍服务「开着却没在跑」的提醒。
 *
 * Android 的规矩：无障碍服务所在进程崩过一次，系统就把它记成「出了问题」，不再自动拉起，
 * 设置里仍显示开着，要用户关了再开（或重装）才恢复。这时到点睡觉、一次只看一个会悄悄失效。
 * 打开知行时（MainActivity.onResume）等 3 秒再看：会用到无障碍的心法开着、设置里服务开着、
 * 但服务实例不在 → 弹一次，带「去设置」按钮。同一次打开只弹一次，记账本 a11y_dead。
 */
final class A11yHealth {

    private static long lastShownAt;
    private static final long COOLDOWN_MS = 10 * 60 * 1000L;

    private A11yHealth() {}

    static void check(final Activity a) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            if (!needsService(a)) return;
            if (KnowDoAccessibilityService.get() != null) return;      // 在跑
            if (!KnowDoAccessibilityService.isEnabled(a)) return;      // 本来就没开：由权限页管
            long now = System.currentTimeMillis();
            if (now - lastShownAt < COOLDOWN_MS) return;
            lastShownAt = now;
            try {
                com.ti.tasktimer.engine.Engine.get(a).log("a11y_dead", null, null, null);
            } catch (Exception e) {
                android.util.Log.w("A11yHealth", "ledger log failed", e);
            }
            new AlertDialog.Builder(a)
                    .setTitle(Strings.a11yDeadTitle())
                    .setMessage(Strings.a11yDeadMsg())
                    .setNegativeButton(Strings.a11yDeadLater(), null)
                    .setPositiveButton(Strings.a11yDeadGo(), (d, w) -> {
                        try {
                            a.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        } catch (Exception e) {
                            android.util.Log.w("A11yHealth", "open settings failed", e);
                        }
                    })
                    .show();
        }, 3000);
    }

    private static boolean needsService(Activity a) {
        Xinfa.Item bed = Xinfa.byId(BedtimeLock.XINFA_ID);
        Xinfa.Item vid = Xinfa.byId(WechatVideoWatch.XINFA_ID);
        return (bed != null && Xinfa.isOn(a, bed)) || (vid != null && Xinfa.isOn(a, vid));
    }
}
