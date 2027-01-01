package com.ti.tasktimer;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

/**
 * 全屏提醒的统一出口。两种状态走同一个 CheckActivity，页面保证一模一样：
 * 亮屏未锁 + 已授予“上层显示”权限 -> 直接启动页面（官方后台启动豁免），不经通知；
 * 熄屏/锁屏 -> FullScreenIntent 通知拉起（已在用户真机验证通过）；
 * 其余情况 -> FSI 通知兜底（亮屏时降级为横幅，不会静默失败）。
 */
public final class AlertHelper {
    public static final String CHANNEL_RUNNING = "timer_running";
    public static final String CHANNEL_ALERTS = "timer_alerts";
    // 熄屏策略专用渠道（v2.17.0）：安卓渠道的声音/震动建后不可改，故按组合另建——
    // 只震不出声、无声无震；发送那一刻由 alertsChannel 按策略选
    public static final String CHANNEL_ALERTS_VIB = "timer_alerts_vib";
    public static final String CHANNEL_ALERTS_MUTE = "timer_alerts_mute";
    public static final String CHANNEL_HABIT = "habit_remind";
    public static final String CHANNEL_UPDATE_DL = "update_download";
    public static final String CHANNEL_UPDATE_READY = "update_ready";
    public static final int NOTIF_RUNNING = 100;
    public static final int NOTIF_ALERT = 200;

    public static final int TYPE_HALF = 1;
    public static final int TYPE_END = 2;
    public static final int TYPE_SUB = 3;
    /** 不定型到大致时间的安静提示（issue #24）：走 CHANNEL_OPEN_QUIET，不响铃不长震。 */
    public static final int TYPE_OPEN = 4;
    public static final String CHANNEL_OPEN_QUIET = "timer_open_quiet";
    public static final int NOTIF_OPEN = 209;
    public static final int NOTIF_FORCE = 210;
    public static final int NOTIF_GUARD = 201;
    public static final int NOTIF_BLOCK = 208;
    public static final int NOTIF_TASK_ALARM = 203;
    public static final int NOTIF_NEXT_TASK = 204;
    public static final int NOTIF_RESUME_SILENT = 205;
    public static final int NOTIF_MORNING = 206;
    public static final int NOTIF_THANKS = 207;
    public static final int NOTIF_UPDATE_DL = 300;
    public static final int NOTIF_UPDATE_READY = 301;

    private AlertHelper() {}

    public static void createChannels(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel running = new NotificationChannel(
                CHANNEL_RUNNING, "计时进行中", NotificationManager.IMPORTANCE_LOW);
        running.setDescription("倒计时常驻通知");
        nm.createNotificationChannel(running);

        NotificationChannel alerts = new NotificationChannel(
                CHANNEL_ALERTS, "计时提醒（全屏）", NotificationManager.IMPORTANCE_HIGH);
        alerts.setDescription("过半与结束时的全屏提醒");
        alerts.enableVibration(true);
        alerts.setVibrationPattern(new long[]{0, 400, 200, 400});
        alerts.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(alerts);

        NotificationChannel alertsVib = new NotificationChannel(
                CHANNEL_ALERTS_VIB, "计时提醒（全屏，只震动）", NotificationManager.IMPORTANCE_HIGH);
        alertsVib.setDescription("过半与结束时的全屏提醒，熄屏只震不出声时走这条");
        alertsVib.enableVibration(true);
        alertsVib.setVibrationPattern(new long[]{0, 400, 200, 400});
        alertsVib.setSound(null, null);
        alertsVib.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(alertsVib);

        NotificationChannel alertsMute = new NotificationChannel(
                CHANNEL_ALERTS_MUTE, "计时提醒（全屏，无声无震）", NotificationManager.IMPORTANCE_HIGH);
        alertsMute.setDescription("过半与结束时的全屏提醒，熄屏无声无震时走这条");
        alertsMute.enableVibration(false);
        alertsMute.setSound(null, null);
        alertsMute.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(alertsMute);

        // 不定型安静提示（issue #24）：高优先保证全屏意图可用，但无声、只短震一下
        NotificationChannel openQuiet = new NotificationChannel(
                CHANNEL_OPEN_QUIET, "不定型到时提示（安静）", NotificationManager.IMPORTANCE_HIGH);
        openQuiet.setDescription("不定型任务到大致时间时的安静全屏提示，不响铃");
        openQuiet.setSound(null, null);
        openQuiet.enableVibration(true);
        openQuiet.setVibrationPattern(new long[]{0, 80});
        openQuiet.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(openQuiet);

        // 习惯提醒（v1.16.0）：每习惯独立提醒时间的本地通知，普通横幅即可
        NotificationChannel habit = new NotificationChannel(
                CHANNEL_HABIT, "习惯提醒", NotificationManager.IMPORTANCE_DEFAULT);
        habit.setDescription("每个习惯自己设的提醒时间到了，通知你记一下");
        nm.createNotificationChannel(habit);

        // 软件更新下载进度（v1.53.0）：前台服务的常驻进度通知，安静低优先
        NotificationChannel updateDl = new NotificationChannel(
                CHANNEL_UPDATE_DL, "软件更新下载", NotificationManager.IMPORTANCE_LOW);
        updateDl.setDescription("下载新版时的进度通知，下完自动撤下");
        nm.createNotificationChannel(updateDl);

        // 软件更新已下好（v1.53.0）：人在别的软件时提醒点开安装，普通横幅即可
        NotificationChannel updateReady = new NotificationChannel(
                CHANNEL_UPDATE_READY, "软件更新已下好", NotificationManager.IMPORTANCE_DEFAULT);
        updateReady.setDescription("新版下载完成时提醒你安装");
        nm.createNotificationChannel(updateReady);
    }

    /**
     * 本次提醒走哪条渠道（v2.17.0）：发送那一刻按熄屏策略选——能出声（亮屏／
     * 任务声音例外／熄屏许声）走原渠道；熄屏不许声按震动开关走只震或无声无震。
     */
    static String alertsChannel(Context c, boolean taskSoundException) {
        ScreenOffPolicy.Decision d = ScreenOffPolicy.forNow(c, taskSoundException);
        if (d.sound) return CHANNEL_ALERTS;
        return d.vibrate ? CHANNEL_ALERTS_VIB : CHANNEL_ALERTS_MUTE;
    }

    public static boolean canUseFullScreen(Context c) {
        if (Build.VERSION.SDK_INT >= 34) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm != null && nm.canUseFullScreenIntent();
        }
        return true; // Android 13 及以下声明权限即生效
    }

    public static boolean canDrawOverlays(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    public static void fire(Context c, int type) {
        // 计时结束且该任务开了「结束时响铃」：先响铃，点「知道了」后响铃页再拉起检查页
        if (type == TYPE_END && fireTaskAlarmIfNeeded(c)) return;
        // 结束页催促（v1.21.1）：结束页去向已定（直达检查页），顺手给它武装
        // 「60 秒无回应→先震后响循环催」的升级链；走响铃页的那条在上面已 return，
        // 改由检查页实际展示时 EndNag.noteEndPageShown 武装（锚点取展示时刻）
        if (type == TYPE_END) EndNag.arm(c);
        createChannels(c);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        String label = type == TYPE_HALF ? "过半" : type == TYPE_SUB ? "子任务" : "结束";
        if (interactive && !locked && canDrawOverlays(c)) {
            // 大窗批二（Issue #6）：优先 99% 大窗（划不走）；大窗没接管（悬浮窗关着
            // 或本应用页面在前台）才直拉原页；锁屏/无权限保持全屏通知＋原页不变
            if (BigOverlay.requestCheck(c, type)) {
                TimerState.logEvent(c, "已弹出[" + label + "]检查页（99% 大窗路径）");
                return;
            }
            try {
                Intent direct = new Intent(c, CheckActivity.class);
                direct.putExtra(CheckActivity.EXTRA_TYPE, type);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(direct);
                TimerState.logEvent(c, "已直接弹出[" + label + "]全屏页（亮屏路径，未经通知）");
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "亮屏直接启动失败，退回通知路径：" + e.getClass().getSimpleName());
            }
        }
        fireViaNotification(c, type);
    }

    /** 发出带 FullScreenIntent 的提醒通知。无 FSI 权限时系统自动降级为横幅，不会静默失败。 */
    private static void fireViaNotification(Context c, int type) {
        Intent intent = new Intent(c, CheckActivity.class);
        intent.putExtra(CheckActivity.EXTRA_TYPE, type);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, type, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = type == TYPE_HALF ? "时间过了一半了" : type == TYPE_SUB ? "子任务时间到" : "时间到了";
        String text = type == TYPE_HALF
                ? "剩下的时间还够你做完吗？点开确认"
                : type == TYPE_SUB
                ? "这个子任务做完了吗？点开确认，或开始下一个"
                : "做完了吗？点开确认，或给自己加一点时间";

        Notification.Builder b = new Notification.Builder(c,
                alertsChannel(c, ScreenOffPolicy.isSoundException(c, TimerState.taskId(c))))
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ALERT, b.build());
        TimerState.logEvent(c, type == TYPE_HALF ? "已发出[过半]全屏提醒（通知路径）"
                : type == TYPE_SUB ? "已发出[子任务]全屏提醒（通知路径）" : "已发出[结束]全屏提醒（通知路径）");
    }

    /**
     * 不定型到大致时间的安静全屏提示（issue #24 二次修订口径）：不响闹钟、不长震——
     * 亮屏未锁时直接拉起 CheckActivity 的 TYPE_OPEN 变体页；熄屏时只短震一下，
     * 并留一条全屏意图通知，亮屏时点开即是提示页。不武装 EndNag、不走响铃页。
     */
    public static void fireOpenQuiet(Context c) {
        createChannels(c);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        if (interactive && !locked) {
            try {
                Intent direct = new Intent(c, CheckActivity.class);
                direct.putExtra(CheckActivity.EXTRA_TYPE, TYPE_OPEN);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(direct);
                TimerState.logEvent(c, "已弹出[不定型]安静提示页（亮屏路径）");
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "不定型提示页直接启动失败，退回通知路径："
                        + e.getClass().getSimpleName());
            }
        } else if (!interactive) {
            // 熄屏：只短震一下，页面等亮屏后经通知点开
            try {
                android.os.Vibrator v = (android.os.Vibrator)
                        c.getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null && v.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        v.vibrate(android.os.VibrationEffect.createOneShot(
                                80, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
                    } else {
                        v.vibrate(80);
                    }
                }
            } catch (Exception ignored) { }
        }
        Intent intent = new Intent(c, CheckActivity.class);
        intent.putExtra(CheckActivity.EXTRA_TYPE, TYPE_OPEN);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_OPEN, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, CHANNEL_OPEN_QUIET)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(Strings.openPromptTitle())
                .setContentText(Strings.openPromptText())
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_OPEN, b.build());
        TimerState.logEvent(c, "已发出[不定型]安静提示（通知路径）");
    }

    /** 撤下不定型安静提示通知（用户已在页内处置/已加时顺延时调）。 */
    public static void cancelOpenPrompt(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_OPEN);
    }

    /**
     * 静音暂停到点的亮屏通知（v1.11.0）：普通通知（不全屏、不出声），点开进叫回页处理。
     * 与普通叫回的 FSI 路径互斥——静音分支由 ResumeReceiver 分流，只走这里。
     */
    public static void notifySilentResume(Context c, String taskTitle) {
        createChannels(c);
        Intent intent = new Intent(c, ResumeRemindActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_RESUME_SILENT, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, CHANNEL_RUNNING)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("⏸ 暂停时间到")
                .setContentText("该继续「" + taskTitle + "」了，点开处理")
                .setContentIntent(pi)
                .setPriority(Notification.PRIORITY_DEFAULT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_RESUME_SILENT, b.build());
    }

    public static void cancelSilentResume(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_RESUME_SILENT);
    }

    /**
     * 当前计时任务是否要求结束响铃：是则先拉起响铃页（thenCheck），检查页随后。
     * 任务级 alarm 模式（v1.20.0）在此裁决：silent/off → 结束不出声（即使开了结束响铃）；
     * sound → 结束必响（即使没开结束响铃开关）；follow → 按 alarmOnTimerEnd 旧口径。
     */
    private static boolean fireTaskAlarmIfNeeded(Context c) {
        try {
            if (!wantsTimerEndAlarm(c)) return false;
            String tid = TimerState.taskId(c);
            TaskItem t = tid == null ? null : new TaskStore(c).byId(tid);
            if (t == null) return false;
            fireTaskAlarm(c, t.id, t.title, true);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 当前计时任务到点时是否应先走响铃页（与 fireTaskAlarmIfNeeded 同一套裁决）。 */
    static boolean wantsTimerEndAlarm(Context c) {
        try {
            String tid = TimerState.taskId(c);
            if (tid == null) return false;
            TaskItem t = new TaskStore(c).byId(tid);
            if (t == null || t.deleted) return false;
            if (t.alarmMuted()) return false;
            return t.alarmOnTimerEnd || TaskItem.ALARM_SOUND.equals(t.alarmMode);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 到点待确认时，计时通知应打开的页面：
     * 尚未进入检查页且该任务要先响铃 → 响铃页（随后转检查页）；否则直接结束检查页。
     */
    public static Intent endPendingContentIntent(Context c) {
        Intent i;
        if (!EndNag.isArmed(c) && wantsTimerEndAlarm(c)) {
            i = new Intent(c, TaskAlarmActivity.class);
            i.putExtra(TaskAlarmActivity.EXTRA_TASK_ID, TimerState.taskId(c));
            i.putExtra(TaskAlarmActivity.EXTRA_TASK_TITLE, TimerState.taskTitle(c));
            i.putExtra(TaskAlarmActivity.EXTRA_THEN_CHECK, true);
        } else {
            i = new Intent(c, CheckActivity.class);
            i.putExtra(CheckActivity.EXTRA_TYPE, TYPE_END);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    /**
     * 任务闹钟响铃页的统一出口（v1.9.0）：亮屏未锁 + 悬浮权限 -> 直接启动；
     * 否则 FullScreenIntent 通知拉起（与检查页同一策略）。铃声由响铃页本身播放
     * （USAGE_ALARM 通道），通知不带声音。
     */
    public static void fireTaskAlarm(Context c, String taskId, String title, boolean thenCheck) {
        createChannels(c);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        if (interactive && !locked && canDrawOverlays(c)) {
            // 大窗批二（Issue #6）：优先 99% 大窗；没接管才直拉原页；锁屏/无权限走下面 FSI 不变
            if (BigOverlay.requestAlarm(c, taskId, title, thenCheck)) {
                TimerState.logEvent(c, "已弹出任务闹钟响铃页（99% 大窗路径）");
                return;
            }
            try {
                Intent direct = new Intent(c, TaskAlarmActivity.class);
                direct.putExtra(TaskAlarmActivity.EXTRA_TASK_ID, taskId);
                direct.putExtra(TaskAlarmActivity.EXTRA_TASK_TITLE, title);
                direct.putExtra(TaskAlarmActivity.EXTRA_THEN_CHECK, thenCheck);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(direct);
                TimerState.logEvent(c, "已直接弹出任务闹钟响铃页（亮屏路径，未经通知）");
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "响铃页直接启动失败，退回通知路径：" + e.getClass().getSimpleName());
            }
        }
        Intent intent = new Intent(c, TaskAlarmActivity.class);
        intent.putExtra(TaskAlarmActivity.EXTRA_TASK_ID, taskId);
        intent.putExtra(TaskAlarmActivity.EXTRA_TASK_TITLE, title);
        intent.putExtra(TaskAlarmActivity.EXTRA_THEN_CHECK, thenCheck);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_TASK_ALARM, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c,
                alertsChannel(c, ScreenOffPolicy.isSoundException(c, taskId)))
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("⏰ " + title)
                .setContentText(thenCheck ? "计时结束了，点开停铃" : "闹钟时间到了，点开停铃")
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_TASK_ALARM, b.build());
        TimerState.logEvent(c, "已发出任务闹钟全屏提醒（通知路径）");
    }

    public static void cancelTaskAlarm(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_TASK_ALARM);
    }

    /**
     * 任务衔接守卫页的统一出口（v1.10.0）：与检查页同一策略——
     * 亮屏未锁 + 悬浮权限 -> 直接启动；否则 FullScreenIntent 通知拉起。
     */
    public static void fireNextTask(Context c) {
        createChannels(c);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        if (interactive && !locked && canDrawOverlays(c)) {
            try {
                Intent direct = MainActivity.xingIntent(c);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                c.startActivity(direct);
                TimerState.logEvent(c, "已直接打开行页选下一件（亮屏路径，未经通知）");
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "衔接守卫页直接启动失败，退回通知路径：" + e.getClass().getSimpleName());
            }
        }
        Intent intent = MainActivity.xingIntent(c);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_NEXT_TASK, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, alertsChannel(c, false))
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("接下来干什么？")
                .setContentText("现在没有任务在计时，点开定下一个任务")
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_NEXT_TASK, b.build());
        TimerState.logEvent(c, "已发出衔接守卫全屏提醒（通知路径）");
    }

    public static void cancelNextTask(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_NEXT_TASK);
    }

    /**
     * 晨间页的统一出口（v1.17.0）：与衔接守卫页同一策略——
     * 亮屏未锁 + 悬浮权限 -> 直接启动；否则 FullScreenIntent 通知拉起。
     * 供晨间门首触（MorningGate）与「暂停一会儿」到点（MorningReceiver）共用；
     * 拉起的是门模式晨间页（无 extra），页内再按 shouldShowMorning 自行把关。
     */
    public static void fireMorning(Context c) {
        createChannels(c);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        if (interactive && !locked && canDrawOverlays(c)) {
            try {
                Intent direct = new Intent(c, MorningActivity.class);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(direct);
                TimerState.logEvent(c, "已直接弹出晨间页（亮屏路径，未经通知）");
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "晨间页直接启动失败，退回通知路径：" + e.getClass().getSimpleName());
            }
        }
        Intent intent = new Intent(c, MorningActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_MORNING, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, alertsChannel(c, false))
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("先填晨间页，开启今天")
                .setContentText("昨日习惯＋昨日小报＋晨间日记，填完才算开启今天")
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_MORNING, b.build());
        TimerState.logEvent(c, "已发出晨间页全屏提醒（通知路径）");
    }

    /**
     * 致谢页的统一出口（v1.19.0）：与晨间页同一策略——亮屏未锁 + 悬浮权限 -> 直接启动；
     * 否则 FullScreenIntent 通知拉起。供 GuardDispatch 在路人静音待致谢时调用。
     */
    public static void fireThanks(Context c) {
        createChannels(c);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        if (interactive && !locked && canDrawOverlays(c)) {
            // 大窗批二（Issue #6）：优先 99% 大窗；没接管才直拉原页；锁屏/无权限走下面 FSI 不变
            if (BigOverlay.requestThanks(c)) {
                TimerState.logEvent(c, "已弹出致谢页（99% 大窗路径）");
                return;
            }
            try {
                Intent direct = new Intent(c, ThanksActivity.class);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(direct);
                TimerState.logEvent(c, "已直接弹出致谢页（亮屏路径，未经通知）");
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "致谢页直接启动失败，退回通知路径：" + e.getClass().getSimpleName());
            }
        }
        Intent intent = new Intent(c, ThanksActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_THANKS, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, alertsChannel(c, false))
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("之前有人帮助你关掉消息了")
                .setContentText("点开继续你的任务")
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_THANKS, b.build());
        TimerState.logEvent(c, "已发出致谢页全屏提醒（通知路径）");
    }

    public static void cancelMorning(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_MORNING);
    }

    public static void cancelAlert(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_ALERT);
    }

    /** 专注守卫问询页的统一出口：与计时提醒同一策略（亮屏直接启动，锁屏走 FSI 通知）。 */
    public static void fireGuard(Context c, String fgPkg) {
        fireGuard(c, fgPkg, null);
    }

    /**
     * 带一句理由的问询（v1.26.0，任务软件名单黑名单命中时用）：reason 是给用户看的
     * 一句完整的话（如「你打开了「抖音」，它在「读经典」的黑名单里」），经
     * GuardActivity.EXTRA_REASON 带到问询页副文案；为 null 时走原文案。
     */
    public static void fireGuard(Context c, String fgPkg, String reason) {
        // 出口兜底（issue #27）：免监测任务不出问询并留日志——这行日志
        // 出现即说明有入口漏判 GuardGate，终审查漏靠它
        if (GuardGate.suppressed(c)) {
            TimerState.logEvent(c, "免监测任务计时中，拦下一次问询（来源未在源头拦住）");
            return;
        }
        createChannels(c);
        // 未决问询落盘（v1.97.0）：进程被杀后由 GuardPending 在服务重启时重出
        GuardPending.save(c, false, fgPkg, "", "", reason, false);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        if (interactive && !locked && canDrawOverlays(c)) {
            // 大窗收尾（Issue #6）：优先 99% 大窗（划不走）；大窗没接管（悬浮窗
            // 关着或本应用页面在前台）才直拉原页；锁屏/无权限保持全屏通知＋原页
            if (BigOverlay.requestGuard(c, false, fgPkg, null, null, reason)) {
                TimerState.logEvent(c, "已弹出专注守卫问询（99% 大窗路径）");
                return;
            }
            try {
                Intent direct = new Intent(c, GuardActivity.class);
                direct.putExtra(GuardActivity.EXTRA_PKG, fgPkg);
                if (reason != null) direct.putExtra(GuardActivity.EXTRA_REASON, reason);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(direct);
                TimerState.logEvent(c, "已直接弹出专注守卫页（亮屏路径）");
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "守卫页直接启动失败，退回通知路径：" + e.getClass().getSimpleName());
            }
        }
        Intent intent = new Intent(c, GuardActivity.class);
        intent.putExtra(GuardActivity.EXTRA_PKG, fgPkg);
        if (reason != null) intent.putExtra(GuardActivity.EXTRA_REASON, reason);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_GUARD, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, alertsChannel(c, false))
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("你是在做正确的任务吗？")
                .setContentText("检测到你打开了「" + AppLister.labelOf(c, fgPkg) + "」，点开确认")
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_GUARD, b.build());
    }

    public static void cancelGuard(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_GUARD);
    }

    /**
     * 分神处置盖屏的统一出口（v1.80.0）：与守卫问询页同一策略（亮屏且可
     * 悬浮时直接启动，锁屏走全屏通知）。通知文案与盖屏同题，不解释功能。
     * 大窗批一（Issue #6）：亮屏未锁＋有悬浮权限时优先 99% 大窗（划不走），
     * 大窗没接管（悬浮窗关着）才直拉原页；锁屏或无权限保持全屏通知＋原页。
     */
    public static void fireBlock(Context c) {
        createChannels(c);
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        if (interactive && !locked && canDrawOverlays(c)) {
            if (BigOverlay.requestBlock(c)) return;
            try {
                Intent direct = new Intent(c, BlockActivity.class);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(direct);
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "盖屏直接启动失败，退回通知路径：" + e.getClass().getSimpleName());
            }
        }
        String pkg = AppBlock.activePkg(c);
        String appName = pkg == null ? "" : AppLister.labelOf(c, pkg);
        Intent intent = new Intent(c, BlockActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_BLOCK, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, alertsChannel(c, false))
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(Strings.blockTitle(appName))
                .setContentText(Strings.blockTaskLine(TimerState.taskTitle(c)))
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_BLOCK, b.build());
    }

    public static void cancelBlock(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_BLOCK);
    }

    /** 屏幕内容守卫问询页的统一出口：复用 GuardActivity（content 模式），策略与应用级守卫一致。 */
    public static void fireGuardContent(Context c, String category, String detail) {
        // 出口兜底（issue #27）：同 fireGuard；suppressed 本身暂停期恒假，
        // 暂停期问询（哨兵）不受影响
        if (GuardGate.suppressed(c)) {
            TimerState.logEvent(c, "免监测任务计时中，拦下一次内容问询（来源未在源头拦住）");
            return;
        }
        createChannels(c);
        // 未决问询落盘（v1.97.0）：暂停期标记与 GuardActivity 的判定同表达式
        GuardPending.save(c, true, "", category, detail, "",
                TimerState.isPaused(c) && !TimerState.isRunning(c));
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean interactive = pm != null && pm.isInteractive();
        boolean locked = kg != null && kg.isKeyguardLocked();
        String label = ContentAnalyzer.label(category);
        if (interactive && !locked && canDrawOverlays(c)) {
            // 大窗收尾（Issue #6）：优先 99% 大窗（划不走）；没接管才直拉原页
            if (BigOverlay.requestGuard(c, true, null, category, detail, null)) {
                TimerState.logEvent(c, "已弹出屏幕内容守卫问询（99% 大窗路径）");
                return;
            }
            try {
                Intent direct = new Intent(c, GuardActivity.class);
                direct.putExtra(GuardActivity.EXTRA_SOURCE, "content");
                direct.putExtra(GuardActivity.EXTRA_CATEGORY, category);
                direct.putExtra(GuardActivity.EXTRA_DETAIL, detail);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(direct);
                TimerState.logEvent(c, "已直接弹出屏幕内容守卫页（亮屏路径）");
                return;
            } catch (Exception e) {
                TimerState.logEvent(c, "内容守卫页直接启动失败，退回通知路径：" + e.getClass().getSimpleName());
            }
        }
        Intent intent = new Intent(c, GuardActivity.class);
        intent.putExtra(GuardActivity.EXTRA_SOURCE, "content");
        intent.putExtra(GuardActivity.EXTRA_CATEGORY, category);
        intent.putExtra(GuardActivity.EXTRA_DETAIL, detail);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_GUARD, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, alertsChannel(c, false))
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("屏幕内容守卫：检测到「" + label + "」")
                .setContentText(detail + " 点开确认")
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_GUARD, b.build());
    }

    /** 别的设备开始了「不能解锁」的强制任务：等本人在这台手机上点开确认，确认了才锁。 */
    static void notifyForceConfirm(Context c, String taskId, String title, long end) {
        PendingIntent pi = PendingIntent.getActivity(c, NOTIF_FORCE,
                ForceStartActivity.intent(c, taskId, end),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(c, alertsChannel(c, false))
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(Strings.forceConfirmTitle(title, ForceMode.hhmm(end)))
                .setContentText(Strings.forceConfirmNotice())
                .setContentIntent(pi)
                .setTimeoutAfter(Math.max(1_000L, end - System.currentTimeMillis()))
                .setAutoCancel(true);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_FORCE, b.build());
    }

    static void cancelForceConfirm(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_FORCE);
    }
}
