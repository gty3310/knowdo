package com.ti.tasktimer;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import java.lang.ref.WeakReference;

/**
 * 进程级登记（v1.10.0）：本应用是否有 Activity 处于 started（前台可见）状态。
 * 任务衔接守卫的 FloatService 巡检用它避让本应用自己的页面：
 * 用户正在知行里（主页/设置/日历…）时不从巡检拉守卫页——主页由它自己的
 * onResume 钩子负责，设置等页面则根本不该被巡检打断。
 * v1.24.1 起另记最近 resumed 的 Activity（弱引用）：测试者模式的报错悬浮窗
 * 在无悬浮窗权限时回落挂到它上面展示。
 */
public class KnowDoApp extends Application {
    private static int startedCount = 0;
    private static WeakReference<Activity> resumedRef;

    /** 最近处于 resumed 的 Activity（没有返回 null）；软件更新下载完弹「已下载好」对话框用（v1.27.0）。 */
    public static Activity resumedActivity() {
        return resumedRef == null ? null : resumedRef.get();
    }

    @Override public void onCreate() {
        super.onCreate();
        // 崩溃上报（v1.98.1）：装未捕获异常 handler（内部链回原 handler）＋
        // 面包屑起点；测试者模式关着时记录侧全程空操作
        CrashReporter.install(this);
        CrashReporter.crumb("app_start");
        // 上次进程是卡死、原生崩溃还是被系统杀掉的：从系统记录里补记
        ExitReasons.collectAsync(getApplicationContext());
        // 设置一改就记时间，跨手机按时间新的胜（见 SettingsSync）
        SettingsSync.watch(this);
        // 新任务自动挑工作环境（任务清单一变就看一眼）
        final android.content.Context envCtx = getApplicationContext();
        TaskStore.addChangeListener(() -> WorkEnvPicker.schedule(envCtx));
        // 完成状态亲手切换 → 该任务聊天场未读清零（v2.13.1，用户亲定）：
        // 钩子挂在 TaskItem.markDone/markUndone 唯一变更点上，全部完成
        // 入口自动生效；清零走 ChatStore.markSeen 唯一写点，列表行、
        // 页签角标、悬浮角标经已看广播随之更新
        final android.content.Context appCtx = getApplicationContext();
        TaskItem.setDoneToggleListener((t, done) -> {
            if (t != null && t.id != null && !t.id.isEmpty()) {
                ChatStore.markSeen(appCtx, t.id);
            }
        });
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity a) { startedCount++; }
            @Override public void onActivityStopped(Activity a) {
                if (startedCount > 0) startedCount--;
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityResumed(Activity a) {
                resumedRef = new WeakReference<>(a);
            }
            @Override public void onActivityPaused(Activity a) {
                if (resumedRef != null && resumedRef.get() == a) resumedRef = null;
            }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) {
                if (resumedRef != null && resumedRef.get() == a) resumedRef = null;
            }
        });
    }

    /** 本应用任意 Activity 正在前台（含主页、设置、日历与各全屏页）。 */
    public static boolean ownActivityVisible() { return startedCount > 0; }

    /** 最近 resumed 的本应用 Activity（可能已销毁/为 null，调用方须判空）。 */
    public static Activity currentActivity() {
        return resumedRef == null ? null : resumedRef.get();
    }
}
