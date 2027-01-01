package com.ti.tasktimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 装了新软件就问归哪一类（用户 2027-01-01 提）：必要工具、某个工作环境，或不归类。
 *
 * 两条路：无障碍服务在跑时听系统的安装广播（安卓 8 起清单里登记收不到，只能
 * 运行时登记）；打开知行时再比一遍已装清单兜底。归类结果写进必要工具／工作
 * 环境的键，跟账号走，别的手机装同一个软件不再问。待问清单只在本机。
 * 锁定中不弹（也加不了），解锁后打开知行再问。
 */
final class NewApps {
    private static final String PREF = "new_app_prompt";
    private static final String TAG = "NewApps";
    private static BroadcastReceiver receiver;

    private NewApps() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 清单里没见过的软件；第一次（known 为 null）一个都不算新。 */
    static Set<String> fresh(Set<String> known, Set<String> installed) {
        Set<String> out = new TreeSet<>();
        if (known == null) return out;
        for (String p : installed) if (!known.contains(p)) out.add(p);
        return out;
    }

    /** 归过类没有：在某个环境里，或在必要工具上表过态（勾上或取消都算）。 */
    static boolean classified(Map<String, ?> guardPrefs, String pkg) {
        return guardPrefs.containsKey(GuardWhitelist.PREFIX + pkg)
                || GuardWhitelist.inAnyEnv(WorkEnv.appsIn(guardPrefs), pkg);
    }

    static synchronized Set<String> pending(Context c) {
        return new TreeSet<>(prefs(c).getStringSet("pending", new HashSet<String>()));
    }

    static synchronized void done(Context c, String pkg) {
        Set<String> s = pending(c);
        if (s.remove(pkg)) prefs(c).edit().putStringSet("pending", s).apply();
    }

    /** 和上次见过的清单比一遍，新的记进待问清单，然后弹。在后台线程跑。 */
    static void sweep(Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                Set<String> installed = new TreeSet<>();
                for (AppLister.AppInfo a : AppLister.launchableApps(app)) installed.add(a.pkg);
                if (!installed.isEmpty()) note(app, installed);
                show(app);
            } catch (Exception e) {
                android.util.Log.w(TAG, "sweep failed", e);
            }
        }).start();
    }

    private static synchronized void note(Context c, Set<String> installed) {
        SharedPreferences p = prefs(c);
        Set<String> known = p.getStringSet("known", null);
        Set<String> added = fresh(known, installed);
        Set<String> nextKnown = new HashSet<>(installed);
        if (known != null) nextKnown.addAll(known);
        Map<String, ?> guard = c.getSharedPreferences("screenguard", Context.MODE_PRIVATE).getAll();
        Set<String> wait = pending(c);
        for (String pkg : added) if (!classified(guard, pkg)) wait.add(pkg);
        p.edit().putStringSet("known", nextKnown).putStringSet("pending", wait).apply();
    }

    /** 卸载了就忘掉，重装时再问。 */
    private static synchronized void forget(Context c, String pkg) {
        SharedPreferences p = prefs(c);
        Set<String> known = p.getStringSet("known", null);
        if (known != null) {
            Set<String> next = new HashSet<>(known);
            next.remove(pkg);
            p.edit().putStringSet("known", next).apply();
        }
        done(c, pkg);
    }

    static void show(Context c) {
        if (pending(c).isEmpty() || GuardWhitelist.locked(c)) return;
        try {
            c.startActivity(new Intent(c, NewAppActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            android.util.Log.w(TAG, "show failed", e);
        }
    }

    /** 无障碍服务连上时调。 */
    static synchronized void listen(Context service) {
        if (receiver != null) return;
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (i.getData() == null || i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
                String pkg = i.getData().getSchemeSpecificPart();
                if (Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction())) forget(c, pkg);
                else sweep(c);
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addDataScheme("package");
        try {
            service.registerReceiver(receiver, f);
        } catch (Exception e) {
            android.util.Log.w(TAG, "register failed", e);
            receiver = null;
        }
    }

    static synchronized void stopListening(Context service) {
        if (receiver == null) return;
        try {
            service.unregisterReceiver(receiver);
        } catch (Exception e) {
            android.util.Log.w(TAG, "unregister failed", e);
        }
        receiver = null;
    }
}
