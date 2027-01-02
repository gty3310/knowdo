package com.ti.tasktimer;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 记下「进程上次是怎么没的」。卡死无响应（ANR）、原生库崩溃、内存不足被杀，
 * 都不经过 Java 的未捕获异常 handler，CrashReporter 原先一条也记不到；系统自己
 * 记着这些（安卓 11 起可查），启动时读出来交给 CrashReporter，走同一条上传路。
 * 卡死的附上主线程卡在哪几行（只有代码位置，没有用户内容）。
 * 和崩溃上报一样，只在测试者模式下动作。
 */
public final class ExitReasons {
    private static final String PREF = "exit_reasons";
    private static final String KEY_LAST_TS = "last_ts";
    private static final int MAX_STACK_LINES = 40;

    private ExitReasons() { }

    /** 进程启动时调一次；读系统记录放后台线程。 */
    public static void collectAsync(final Context app) {
        if (Build.VERSION.SDK_INT < 30) return;
        new Thread(() -> {
            try { collect(app); } catch (Throwable ignored) { }
        }, "knowdo-exit-reasons").start();
    }

    private static void collect(Context c) {
        if (!ScreenGuardPrefs.diagMode(c)) return;
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        SharedPreferences p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        long lastSeen = p.getLong(KEY_LAST_TS, 0);
        long newest = lastSeen;
        List<ApplicationExitInfo> infos = am.getHistoricalProcessExitReasons(null, 0, 16);
        // 系统给的是新→旧；倒着记，本地封顶时先丢的是旧的
        for (int i = infos.size() - 1; i >= 0; i--) {
            ApplicationExitInfo info = infos.get(i);
            long ts = info.getTimestamp();
            if (ts <= lastSeen) continue;
            newest = Math.max(newest, ts);
            String kind = kindOf(info.getReason());
            if (kind == null) continue;
            String stack = info.getReason() == ApplicationExitInfo.REASON_ANR
                    ? mainStack(info) : "";
            String msg = String.valueOf(info.getDescription())
                    + " · importance " + info.getImportance()
                    + " · rss " + (info.getRss() / 1024) + "MB";
            CrashReporter.recordExit(c, kind, msg, stack, ts);
        }
        if (newest > lastSeen) p.edit().putLong(KEY_LAST_TS, newest).apply();
    }

    /** 只记异常的死法；用户划掉、系统升级、自己正常退出不算。Java 崩溃已由 handler 记。 */
    private static String kindOf(int reason) {
        switch (reason) {
            case ApplicationExitInfo.REASON_ANR: return "anr";
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "native-crash";
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "low-memory";
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "excessive-usage";
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "init-failure";
            case ApplicationExitInfo.REASON_SIGNALED: return "signaled";
            default: return null;
        }
    }

    /** ANR 记录里主线程那一段（从 "main" 起到空行止）。 */
    private static String mainStack(ApplicationExitInfo info) {
        try (InputStream in = info.getTraceInputStream()) {
            if (in == null) return "";
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            String line;
            int lines = 0;
            while ((line = r.readLine()) != null) {
                if (lines == 0 && !line.startsWith("\"main\"")) continue;
                if (line.trim().isEmpty()) break;
                String t = line.trim();
                // 只留线程头和调用栈帧
                if (lines == 0 || t.startsWith("at ") || t.startsWith("- ")) {
                    out.append(t).append('\n');
                }
                if (++lines >= MAX_STACK_LINES) break;
            }
            return out.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }
}
