package com.ti.tasktimer;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.AlarmClock;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * 心法积木动手机的那几样（B7）：定闹钟、铃声静音、勿扰、读电量网络。
 * 静音和勿扰：改之前记住原状态，到时间恢复；期间用户自己又改过就不动他的。电话和闹钟照常响。
 * 返回值：成了回 null，没做回原因。
 */
final class XinfaPhone {

    private static final String PREF = "xinfa_phone";
    private static final String TAG = "XinfaPhone";

    private XinfaPhone() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static String alarm(Context c, String hhmm, String name) {
        int m = com.ti.tasktimer.engine.block.Schedule.minuteOfDay(hhmm);
        if (m < 0) return "bad_time";
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, m / 60)
                .putExtra(AlarmClock.EXTRA_MINUTES, m % 60)
                .putExtra(AlarmClock.EXTRA_MESSAGE, name)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return null;
        } catch (Exception e) {
            Log.w(TAG, "set alarm failed", e);
            return "no_alarm_app";
        }
    }

    /**
     * 只调成振动，不做完全静音：安卓里完全静音会连带打开勿扰、电话闹钟可能一起哑掉。
     * 静音和勿扰同一时间只做一样，免得两边互相认错状态、恢复不了。
     */
    static String silent(Context c, long until) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (am == null || nm == null || !XinfaPerms.granted(c, "dnd")) return "no_permission";
        SharedPreferences p = sp(c);
        if (p.getLong("dnd_until", 0) > 0) return "already_quiet";
        long old = p.getLong("silent_until", 0);
        boolean ours = old > 0 && am.getRingerMode() == AudioManager.RINGER_MODE_VIBRATE;
        if (!ours && (am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL
                || nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL)) {
            p.edit().remove("silent_until").commit(); // 用户自己改过了：从现在的状态算起，不动它
            return "already_quiet";
        }
        p.edit().putLong("silent_until", ours ? Math.max(old, until) : until).commit(); // 先记下再改
        am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
        return null;
    }

    static String dnd(Context c, long until) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || !nm.isNotificationPolicyAccessGranted()) return "no_permission";
        SharedPreferences p = sp(c);
        if (p.getLong("silent_until", 0) > 0) return "already_quiet";
        long old = p.getLong("dnd_until", 0);
        boolean ours = old > 0 && nm.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_PRIORITY;
        if (!ours) {
            // 用户自己开着勿扰：不动
            if (nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL) {
                p.edit().remove("dnd_until").commit();
                return "already_quiet";
            }
            NotificationManager.Policy was = nm.getNotificationPolicy();
            SharedPreferences.Editor e = p.edit().putInt("dnd_cat", was.priorityCategories)
                    .putInt("dnd_call", was.priorityCallSenders).putInt("dnd_msg", was.priorityMessageSenders)
                    .putInt("dnd_fx", was.suppressedVisualEffects);
            if (Build.VERSION.SDK_INT >= 30) e.putInt("dnd_conv", was.priorityConversationSenders);
            e.commit();
        }
        // 记录先落盘再改系统设置：中途出错或被杀，也有得恢复
        p.edit().putLong("dnd_until", ours ? Math.max(old, until) : until).commit();
        int cat = NotificationManager.Policy.PRIORITY_CATEGORY_CALLS
                | NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS;
        if (Build.VERSION.SDK_INT >= 28) {
            cat |= NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS
                    | NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA;
        }
        nm.setNotificationPolicy(new NotificationManager.Policy(cat,
                NotificationManager.Policy.PRIORITY_SENDERS_ANY, NotificationManager.Policy.PRIORITY_SENDERS_ANY));
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        return null;
    }

    static long pendingUntil(Context c, String block) {
        return sp(c).getLong("phone.dnd".equals(block) ? "dnd_until" : "silent_until", 0);
    }

    /** 到时间的恢复原状。期间用户自己改过（现在不是我们设的那样）就只清记录。 */
    static void restoreDue(Context c) {
        SharedPreferences p = sp(c);
        long now = System.currentTimeMillis();
        try {
            long silent = p.getLong("silent_until", 0);
            if (silent > 0 && now >= silent - 1000) {
                AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                // 只有原来是响铃才会调它，恢复就是回到响铃；现在不是振动＝用户自己改过，不动
                if (am != null && am.getRingerMode() == AudioManager.RINGER_MODE_VIBRATE) {
                    am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
                }
                p.edit().remove("silent_until").apply();
            }
            long dnd = p.getLong("dnd_until", 0);
            if (dnd > 0 && now >= dnd - 1000) {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && nm.isNotificationPolicyAccessGranted()) {
                    if (nm.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
                    }
                    int cat = p.getInt("dnd_cat", 0);
                    int call = p.getInt("dnd_call", 0);
                    int msg = p.getInt("dnd_msg", 0);
                    int fx = p.getInt("dnd_fx", 0);
                    nm.setNotificationPolicy(Build.VERSION.SDK_INT >= 30
                            ? new NotificationManager.Policy(cat, call, msg, fx, p.getInt("dnd_conv", 0))
                            : new NotificationManager.Policy(cat, call, msg, fx));
                }
                p.edit().remove("dnd_until").apply();
            }
        } catch (Exception e) {
            // 权限被收回等：记录留着，下次引擎启动再试
            Log.w(TAG, "restore failed", e);
        }
    }

    static void device(Context c, JSONObject out) throws JSONException {
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        boolean has = level >= 0 && scale > 0;
        out.put("has", has);
        if (has) {
            out.put("battery", level * 100 / scale);
            out.put("charging", b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
        }
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkCapabilities n = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
        out.put("online", n != null && n.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET));
        out.put("wifi", n != null && n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
    }
}
