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

    static String silent(Context c, boolean fully, long until) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || !XinfaPerms.granted(c, "dnd")) return "no_permission";
        int want = fully ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_VIBRATE;
        SharedPreferences p = sp(c);
        boolean ours = p.getLong("silent_until", 0) > 0;
        if (!ours && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return "already_quiet";
        int prev = ours ? p.getInt("silent_prev", AudioManager.RINGER_MODE_NORMAL) : am.getRingerMode();
        am.setRingerMode(want);
        p.edit().putInt("silent_prev", prev).putInt("silent_set", am.getRingerMode())
                .putLong("silent_until", until).apply();
        return null;
    }

    static String dnd(Context c, long until) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || !nm.isNotificationPolicyAccessGranted()) return "no_permission";
        SharedPreferences p = sp(c);
        boolean ours = p.getLong("dnd_until", 0) > 0;
        if (!ours) {
            // 用户自己已经开着勿扰：不动
            if (nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL) return "already_quiet";
            NotificationManager.Policy old = nm.getNotificationPolicy();
            p.edit().putInt("dnd_cat", old.priorityCategories).putInt("dnd_call", old.priorityCallSenders)
                    .putInt("dnd_msg", old.priorityMessageSenders).putInt("dnd_fx", old.suppressedVisualEffects)
                    .apply();
        }
        int cat = NotificationManager.Policy.PRIORITY_CATEGORY_CALLS
                | NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS;
        if (Build.VERSION.SDK_INT >= 28) {
            cat |= NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS
                    | NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA;
        }
        nm.setNotificationPolicy(new NotificationManager.Policy(cat,
                NotificationManager.Policy.PRIORITY_SENDERS_ANY, NotificationManager.Policy.PRIORITY_SENDERS_ANY));
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        p.edit().putLong("dnd_until", until).apply();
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
                if (am != null && am.getRingerMode() == p.getInt("silent_set", -1)) {
                    am.setRingerMode(p.getInt("silent_prev", AudioManager.RINGER_MODE_NORMAL));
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
                    nm.setNotificationPolicy(new NotificationManager.Policy(p.getInt("dnd_cat", 0),
                            p.getInt("dnd_call", 0), p.getInt("dnd_msg", 0), p.getInt("dnd_fx", 0)));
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
