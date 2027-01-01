package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.provider.AlarmClock;
import android.telecom.TelecomManager;

import com.ti.tasktimer.engine.Foreground;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 全屏锁该不该让开：读系统信息后交给 {@link LockRules} 判。 */
final class LockPass {

    private static final String TAG = "LockPass";
    private static final long HOME_TTL_MS = 60_000L;
    private static final String KEY_PICKED = "lock_picked";

    private static Set<String> homes;
    private static String dialer;
    private static long readAt;

    private LockPass() {}

    /** 这个前台不盖：知行自己的页面开着，或规则放行。 */
    static boolean passes(Context c, Foreground fg) {
        if (KnowDoApp.ownActivityVisible()) return true;
        String pkg = fg.pkg();
        if (pkg == null) return false;
        refresh(c);
        return LockRules.passes(pkg, fg.screenClass(BedtimeRules.WECHAT), homes, dialer,
                AppClass.ALLOW.equals(AppClass.of(c, pkg)));
    }

    /** 强制模式的放行：环境里的软件、always、系统电话与时钟。桌面不放行。 */
    static boolean passesForced(Context c, String pkg, Set<String> apps, Set<String> always) {
        if (KnowDoApp.ownActivityVisible()) return true;
        refresh(c);
        return LockRules.passesForced(pkg, c.getPackageName(), apps, always);
    }

    /** 有来电在响（系统电话或网络通话的铃声）：强制模式这时什么都不盖，保证接得到。 */
    static boolean phoneRinging(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            if (am.getMode() == AudioManager.MODE_RINGTONE) return true;
            for (AudioPlaybackConfiguration p : am.getActivePlaybackConfigurations()) {
                if (p.getAudioAttributes().getUsage() == AudioAttributes.USAGE_NOTIFICATION_RINGTONE) return true;
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "read ringing failed", e);
        }
        return false;
    }

    /** 有闹钟声音在响：锁屏像来电一样让开（第三方闹钟没进白名单也能按掉）。 */
    static boolean alarmRinging(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            for (AudioPlaybackConfiguration p : am.getActivePlaybackConfigurations()) {
                if (p.getAudioAttributes().getUsage() == AudioAttributes.USAGE_ALARM) return true;
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "read playback failed", e);
        }
        return false;
    }

    /** 默认电话应用；读不到回 null。 */
    static String dialer(Context c) {
        refresh(c);
        return dialer;
    }

    private static synchronized void refresh(Context c) {
        long now = System.currentTimeMillis();
        if (homes != null && now - readAt < HOME_TTL_MS) return;
        String def = null;
        List<String> all = new ArrayList<>();
        try {
            PackageManager pm = c.getPackageManager();
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo r = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            if (r != null && r.activityInfo != null) def = r.activityInfo.packageName;
            for (ResolveInfo x : pm.queryIntentActivities(home, 0)) all.add(x.activityInfo.packageName);
        } catch (Exception e) {
            android.util.Log.w(TAG, "read home failed", e);
        }
        homes = LockRules.homes(def, all);
        try {
            TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            dialer = tm == null ? null : tm.getDefaultDialerPackage();
        } catch (Exception e) {
            android.util.Log.w(TAG, "read dialer failed", e);
        }
        readAt = now;
    }

    /** 登记了「设闹钟／看闹钟」的软件（多数闹钟应用）：白名单里默认勾上。 */
    static Set<String> alarmApps(Context c) {
        Set<String> out = new HashSet<>();
        for (String action : new String[]{AlarmClock.ACTION_SET_ALARM, AlarmClock.ACTION_SHOW_ALARMS}) {
            try {
                for (ResolveInfo x : c.getPackageManager().queryIntentActivities(new Intent(action), 0)) {
                    out.add(x.activityInfo.packageName);
                }
            } catch (Exception e) {
                android.util.Log.w(TAG, "read alarm apps failed", e);
            }
        }
        return out;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("app_class", Context.MODE_PRIVATE);
    }

    /** 用户自己在白名单弹窗里点过确认没有。 */
    static boolean picked(Context c) {
        return prefs(c).getBoolean(KEY_PICKED, false);
    }

    static void setPicked(Context c) {
        prefs(c).edit().putBoolean(KEY_PICKED, true).apply();
    }
}
