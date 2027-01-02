package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.provider.Telephony;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import com.ti.tasktimer.engine.block.LockClock;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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
 * 这个任务工作环境里的手机软件和手机网页；电话、短信、闹钟照常打断。用心法那套锁（{@link XinfaLock}）：
 * 停表、划掉知行、重启都不解开，怎么解锁见 {@link ForceExit}。别的设备开始的强制任务，这台手机也锁；
 * 任务提前结束（不管在哪台结束）锁照样到点才开。
 *
 * 开关记在任务的环境标签里（{@link #TAG}），跟任务一起同步，不用加云端列。
 */
final class ForceMode {
    static final String TAG = "强制";
    static final String ID_PREFIX = "force:";

    private static final String KEY_RUN_TASK = "force_run_task";
    private static final String KEY_RUN_END = "force_run_end";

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

    /** 这台手机开始计时（或计时中刚勾上强制）时调：锁 sec 秒。不是强制任务什么也不做。 */
    static void onStarted(Context c, TaskItem task, long sec) {
        start(c, task, sec, false);
    }

    /**
     * 别的设备开始或继续了任务。同一轮只处理一次：对账回声、那边暂停后继续、这边点过
     * 「这次不锁」，都不再来一遍。环境还没同步到时先不记，等任务同步过来再看。
     *
     * @param resumed 这台手机上原本记着这个任务是暂停中
     */
    static void onMirrored(Context c, TaskItem task, long sec, boolean resumed) {
        if (task == null || !forced(task.scenarios) || sec <= 0) return;
        SharedPreferences p = run(c);
        if (handled(task.id, p.getString(KEY_RUN_TASK, ""), p.getLong(KEY_RUN_END, 0),
                System.currentTimeMillis(), resumed)) return;
        if (nothingAllowed(c, task)) return;
        start(c, task, sec, true);
    }

    /** 镜像计时中任务同步过来有变化（新建的任务晚到、那边刚勾上强制）：再看一次要不要锁。 */
    static void onMirrorTasksChanged(Context c, String taskId) {
        final Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (!TimerState.isRunning(app) || !taskId.equals(TimerState.taskId(app))) return;
            TaskItem t = new TaskStore(app).byId(taskId);
            if (t != null) onMirrored(app, t, remainingSec(app, t), false);
        });
    }

    /** 计时结束（不是暂停）：这一轮作废，下次开始重新算。已经上的锁不动。 */
    static void onStopped(Context c) {
        run(c).edit().remove(KEY_RUN_TASK).remove(KEY_RUN_END).apply();
        AlertHelper.cancelForceConfirm(c);
    }

    /** 这一轮这个任务处理过没有（纯函数，可单测）。 */
    static boolean handled(String taskId, String runTask, long runEnd, long now, boolean resumed) {
        return taskId.equals(runTask) && (resumed || now < runEnd);
    }

    /** 镜像或本机计时里这个任务还剩几秒；不定型按计划时长。 */
    static long remainingSec(Context c, TaskItem task) {
        if (TimerState.isOpen(c) || EndTier.OPEN.equals(task.tier())) return task.durationMinutes * 60L;
        return (TimerState.endAt(c) - System.currentTimeMillis()) / 1000L;
    }

    private static SharedPreferences run(Context c) {
        return c.getApplicationContext().getSharedPreferences("xinfa_lock", Context.MODE_PRIVATE);
    }

    private static void start(Context c, TaskItem task, long sec, boolean remote) {
        if (task == null || !forced(task.scenarios) || sec <= 0) return;
        if (XinfaLock.isLocking(c, ID_PREFIX + task.id)) return;
        if (nothingAllowed(c, task)) {
            toast(c, Strings.forceNoApps());
            TimerState.logEvent(c, "强制模式没开：「" + task.title + "」的环境里没有手机软件和网页");
            return;
        }
        long end = System.currentTimeMillis() + Math.min(sec * 1000L, LockClock.MAX_MS);
        run(c).edit().putString(KEY_RUN_TASK, task.id).putLong(KEY_RUN_END, end).apply();
        if (ForceExit.NONE.equals(ForceExit.method(c))) {
            // 不能解锁：开锁前让他看着到几点，点了才锁。别的设备开始的，这时手机多半在后台，
            // 再发一条通知，弹页被系统拦下时从通知点进去
            if (remote) AlertHelper.notifyForceConfirm(c, task.id, task.title, end);
            try {
                c.startActivity(ForceStartActivity.intent(c, task.id, end));
            } catch (Exception e) {
                android.util.Log.w("ForceMode", "open confirm failed", e);
                if (!remote) toast(c, Strings.forceNotConfirmed());
            }
            return;
        }
        lock(c, task, end);
    }

    /** 上锁，到 end 为止。 */
    static void lock(Context c, TaskItem task, long end) {
        long ms = end - System.currentTimeMillis();
        if (ms <= 0 || nothingAllowed(c, task)) return;
        String until = hhmm(end);
        String why = XinfaLock.lockToApps(c, ID_PREFIX + task.id, task.title, until,
                allowed(WorkEnv.all(c), task.scenarios), WorkEnv.sitesFor(c, task), ms);
        if (why != null) {
            toast(c, Strings.forceRefused());
            TimerState.logEvent(c, "强制模式没开：" + why);
            return;
        }
        if (KnowDoAccessibilityService.get() == null) toast(c, Strings.forceNoService());
        TimerState.logEvent(c, "强制模式：「" + task.title + "」锁到 " + until);
    }

    private static boolean nothingAllowed(Context c, TaskItem task) {
        return allowed(WorkEnv.all(c), task.scenarios).isEmpty() && WorkEnv.sitesFor(c, task).isEmpty();
    }

    /** 候选里用得最久的前 n 个；没用过的不算（纯函数，可单测）。 */
    static List<String> mostUsed(Collection<String> candidates, Map<String, Long> time, int n) {
        List<String> out = new ArrayList<>();
        for (String pkg : candidates) {
            Long t = time.get(pkg);
            if (t != null && t > 0) out.add(pkg);
        }
        Collections.sort(out, (a, b) -> Long.compare(time.get(b), time.get(a)));
        return out.size() > n ? new ArrayList<>(out.subList(0, n)) : out;
    }

    static String hhmm(long at) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(at));
    }

    /** 计时中改了任务（勾上强制、AI 刚挑好环境）：按剩下的时间补锁。 */
    static void applyIfRunning(Context c, TaskItem task) {
        if (task == null || !forced(task.scenarios) || !TimerState.isRunning(c)
                || !task.id.equals(TimerState.taskId(c))
                || XinfaLock.isLocking(c, ID_PREFIX + task.id)) return;
        onStarted(c, task, remainingSec(c, task));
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
