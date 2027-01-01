package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.provider.Telephony;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import com.ti.tasktimer.engine.block.LockClock;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 强制模式（用户 2027-01-01 定）：任务勾了「强制模式」，开始计时后在计划时长内只能开
 * 这个任务工作环境里的软件；电话、短信、闹钟照常打断。用心法那套锁（{@link XinfaLock}）：
 * 停表、划掉知行、重启都不解开，出口是盖屏上的「我要用一下」。只锁点开始的这台手机。
 *
 * 开关记在任务的环境标签里（{@link #TAG}），跟任务一起同步，不用加云端列。
 */
final class ForceMode {
    static final String TAG = "强制";
    static final String ID_PREFIX = "force:";

    private ForceMode() {}

    static boolean forced(List<String> scenarios) {
        return scenarios != null && scenarios.contains(TAG);
    }

    /** 任务所在各环境的软件合起来。 */
    static Set<String> allowed(Map<String, Set<String>> envs, List<String> scenarios) {
        Set<String> out = new TreeSet<>();
        if (scenarios == null) return out;
        for (String s : scenarios) {
            Set<String> apps = envs.get(s);
            if (!TAG.equals(s) && apps != null) out.addAll(apps);
        }
        return out;
    }

    /** 开始计时（或计时中刚勾上强制）时调：锁 sec 秒。不是强制任务什么也不做。 */
    static void onStarted(Context c, TaskItem task, long sec) {
        if (task == null || !forced(task.scenarios) || sec <= 0) return;
        if (XinfaLock.isLocking(c, ID_PREFIX + task.id)) return;
        if (allowed(WorkEnv.all(c), task.scenarios).isEmpty()) {
            toast(c, Strings.forceNoApps());
            TimerState.logEvent(c, "强制模式没开：「" + task.title + "」的环境里没有软件");
            return;
        }
        long end = System.currentTimeMillis() + Math.min(sec * 1000L, LockClock.MAX_MS);
        if (ForceExit.NONE.equals(ForceExit.method(c))) {
            // 不能解锁：开锁前让他看着到几点，点了才锁
            try {
                c.startActivity(new Intent(c, ForceStartActivity.class)
                        .putExtra(ForceStartActivity.EXTRA_TASK, task.id)
                        .putExtra(ForceStartActivity.EXTRA_END, end)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                android.util.Log.w("ForceMode", "open confirm failed", e);
                toast(c, Strings.forceNotConfirmed());
            }
            return;
        }
        lock(c, task, end);
    }

    /** 上锁，到 end 为止。 */
    static void lock(Context c, TaskItem task, long end) {
        long ms = end - System.currentTimeMillis();
        Set<String> apps = allowed(WorkEnv.all(c), task.scenarios);
        if (ms <= 0 || apps.isEmpty()) return;
        String until = hhmm(end);
        String why = XinfaLock.lockToApps(c, ID_PREFIX + task.id, task.title, until, apps, ms);
        if (why != null) {
            toast(c, Strings.forceRefused());
            TimerState.logEvent(c, "强制模式没开：" + why);
            return;
        }
        if (KnowDoAccessibilityService.get() == null) toast(c, Strings.forceNoService());
        TimerState.logEvent(c, "强制模式：「" + task.title + "」锁到 " + until);
    }

    static String hhmm(long at) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(at));
    }

    /** 计时中改了任务（勾上强制、AI 刚挑好环境）：按剩下的时间补锁。 */
    static void applyIfRunning(Context c, TaskItem task) {
        if (task == null || !forced(task.scenarios) || !TimerState.isRunning(c)
                || !task.id.equals(TimerState.taskId(c))
                || XinfaLock.isLocking(c, ID_PREFIX + task.id)) return;
        long sec = TimerState.isOpen(c) ? task.durationMinutes * 60L
                : (TimerState.endAt(c) - System.currentTimeMillis()) / 1000L;
        onStarted(c, task, sec);
    }

    /** 强制时除环境软件外还放行的：电话、短信、闹钟、输入法（没它打不了字）。 */
    static Set<String> always(Context c) {
        Set<String> out = new HashSet<>(LockPass.alarmApps(c));
        String dialer = LockPass.dialer(c);
        if (dialer != null) out.add(dialer);
        try {
            String sms = Telephony.Sms.getDefaultSmsPackage(c);
            if (sms != null) out.add(sms);
        } catch (Exception e) {
            android.util.Log.w("ForceMode", "read sms app failed", e);
        }
        try {
            InputMethodManager im = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) {
                for (InputMethodInfo i : im.getEnabledInputMethodList()) out.add(i.getPackageName());
            }
        } catch (Exception e) {
            android.util.Log.w("ForceMode", "read keyboards failed", e);
        }
        return out;
    }

    /** 盖屏上列哪些：电话、短信、闹钟在前（永远能用），再是环境里的软件和知行自己。 */
    static List<String> shown(Context c, Set<String> apps) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String dialer = LockPass.dialer(c);
        if (dialer != null) out.add(dialer);
        try {
            String sms = Telephony.Sms.getDefaultSmsPackage(c);
            if (sms != null) out.add(sms);
        } catch (Exception e) {
            android.util.Log.w("ForceMode", "read sms app failed", e);
        }
        out.addAll(LockPass.alarmApps(c));
        out.addAll(apps);
        out.add(c.getPackageName());
        return new ArrayList<>(out);
    }

    /**
     * 强制模式里也一直能开的必要工具（盖屏上收在「必要工具」里）。系统设置除外：
     * 能进设置就能把知行关掉，强制就不成立了。
     */
    static Set<String> tools(Context c) {
        Set<String> out = new TreeSet<>(GuardWhitelist.all(c));
        out.remove("com.android.settings");
        try {
            for (ResolveInfo r : c.getPackageManager()
                    .queryIntentActivities(new Intent(Settings.ACTION_SETTINGS), 0)) {
                out.remove(r.activityInfo.packageName);
            }
        } catch (Exception e) {
            android.util.Log.w("ForceMode", "find settings failed", e);
        }
        return out;
    }

    private static void toast(Context c, String s) {
        Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_LONG).show();
    }
}
