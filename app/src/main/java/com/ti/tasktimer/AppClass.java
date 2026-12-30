package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 软件分类（到点睡觉等会盖住软件的心法共用）：放行 / 微信 / 普通。
 *
 * - 放行：锁定时段也能用（闹钟、电话、输入法这类）。
 * - 微信：只有微信本身；聊天和通话能用，视频号、公众号、朋友圈不能用（BedtimeRules 判页面）。
 * - 普通：锁定时段盖住。
 *
 * 判定顺序：用户手动改过的 → 自动分好的 → 现场按系统信息判（新装的软件走这条，分类页标「新」）。
 * 自动分类：先看系统信息（系统预装且包名像时钟/电话的、输入法 → 放行），剩下的只把「软件名」发给 AI
 * 问哪些是安全必需的；AI 不应答就全按普通，用户随时可在分类页改。
 * 系统电话与已知时钟（BedtimeRules 精确名单）永远放行，不受分类影响（安全底线）。
 * 只存本机，不上云。
 */
public final class AppClass {

    public static final String ALLOW = "allow";
    public static final String WECHAT = "wechat";
    public static final String NORMAL = "normal";

    private static final String PREF = "app_class";
    private static final String TAG = "AppClass";

    private AppClass() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 这个软件现在归哪类。 */
    public static String of(Context c, String pkg) {
        if (pkg == null) return NORMAL;
        if (BedtimeRules.WECHAT.equals(pkg)) return WECHAT;
        SharedPreferences p = prefs(c);
        String m = p.getString("m_" + pkg, null);
        if (m != null) return m;
        String a = p.getString("a_" + pkg, null);
        if (a != null) return a;
        return bySystem(c, pkg);
    }

    public static boolean isManual(Context c, String pkg) {
        return prefs(c).contains("m_" + pkg);
    }

    /** 新装的、自动分类时还没有的软件（分类页标「新」）。 */
    public static boolean isNew(Context c, String pkg) {
        SharedPreferences p = prefs(c);
        return p.getBoolean("auto_done", false) && !p.contains("a_" + pkg) && !p.contains("m_" + pkg);
    }

    public static void setManual(Context c, String pkg, String cls, String reason) {
        prefs(c).edit().putString("m_" + pkg, cls).apply();
        try {
            JSONObject d = new JSONObject();
            d.put("to", cls);
            if (reason != null) d.put("reason", reason);
            com.ti.tasktimer.engine.Engine.get(c).log("app_class_set", pkg, BedtimeLock.XINFA_ID, d);
        } catch (Exception e) {
            android.util.Log.w(TAG, "ledger log failed", e);
        }
    }

    /** 只看系统信息：输入法、系统预装且像时钟/电话 → 放行；其余普通。 */
    static String bySystem(Context c, String pkg) {
        if (BedtimeRules.isPhonePkg(pkg) || BedtimeRules.isClockPkg(pkg)) return ALLOW;
        if (SysPkgs.isIme(c, pkg)) return ALLOW;
        if (BedtimeRules.looksLikeClockOrPhone(pkg) && SysPkgs.isSystemApp(c, pkg)) return ALLOW;
        return NORMAL;
    }

    // ---------------- 手机上的软件 ----------------

    public static final class App {
        public final String pkg, label;
        App(String pkg, String label) { this.pkg = pkg; this.label = label; }
    }

    /** 桌面上能打开的软件（不含知行自己），按名字排。 */
    public static List<App> launchable(Context c) {
        List<App> out = new ArrayList<>();
        try {
            PackageManager pm = c.getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            Set<String> seen = new HashSet<>();
            for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(c.getPackageName()) || !seen.add(pkg)) continue;
                out.add(new App(pkg, String.valueOf(r.loadLabel(pm))));
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "list apps failed", e);
        }
        Collections.sort(out, (a, b) -> a.label.compareTo(b.label));
        return out;
    }

    // ---------------- 自动分类 ----------------

    public static boolean autoDone(Context c) {
        return prefs(c).getBoolean("auto_done", false);
    }

    public interface Done { void onDone(int allowed, boolean aiAnswered); }

    /**
     * 自动分类所有还没分过的软件。先按系统信息分；其余只把名字发给 AI。
     * 回调在主线程。done 可为 null。
     */
    public static void autoClassify(Context c, Done done) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<App> all = launchable(app);
            final SharedPreferences.Editor ed = prefs(app).edit();
            final List<App> ask = new ArrayList<>();
            int allowed = 0;
            for (App a : all) {
                if (prefs(app).contains("a_" + a.pkg) || prefs(app).contains("m_" + a.pkg)) continue;
                if (BedtimeRules.WECHAT.equals(a.pkg)) continue;
                String sys = bySystem(app, a.pkg);
                if (ALLOW.equals(sys)) {
                    ed.putString("a_" + a.pkg, ALLOW);
                    allowed++;
                } else {
                    ask.add(a);
                }
            }
            if (ask.isEmpty()) {
                ed.putBoolean("auto_done", true).apply();
                final int n = allowed;
                if (done != null) main.post(() -> done.onDone(n, false));
                return;
            }
            final int sysAllowed = allowed;
            main.post(() -> askAi(app, ask, idx -> {
                int n = sysAllowed;
                for (int k = 0; k < ask.size(); k++) {
                    boolean ok = idx != null && idx.contains(k + 1);
                    if (ok) n++;
                    ed.putString("a_" + ask.get(k).pkg, ok ? ALLOW : NORMAL);
                }
                ed.putBoolean("auto_done", true).apply();
                try {
                    JSONObject d = new JSONObject();
                    d.put("asked", ask.size());
                    d.put("allowed", n);
                    d.put("ai", idx != null);
                    com.ti.tasktimer.engine.Engine.get(app).log("app_class_auto", null, BedtimeLock.XINFA_ID, d);
                } catch (Exception e) {
                    android.util.Log.w(TAG, "ledger log failed", e);
                }
                if (done != null) done.onDone(n, idx != null);
            }));
        }).start();
    }

    interface Picked { void on(Set<Integer> indexes); }

    /** 只发编号＋软件名，不发包名、不发任何使用记录。AI 失败回 null。 */
    private static void askAi(Context c, List<App> apps, Picked cb) {
        StringBuilder list = new StringBuilder();
        for (int k = 0; k < apps.size(); k++) {
            list.append(k + 1).append(". ").append(apps.get(k).label).append('\n');
        }
        JSONArray msgs = new JSONArray();
        try {
            msgs.put(new JSONObject().put("role", "system").put("content",
                    "你帮用户给手机软件分类。用户睡前会锁手机，锁定时段里只放行安全必需的软件："
                    + "闹钟/时钟、电话/通讯录、紧急求助、输入法、读屏等无障碍辅助、计算器这类工具。"
                    + "其余（社交、视频、购物、浏览器、游戏、新闻、阅读等）都不放行。拿不准就不放行。"
                    + "只回一行 JSON：{\"allow\":[编号,...]}，不要别的字。"));
            msgs.put(new JSONObject().put("role", "user").put("content", list.toString()));
        } catch (Exception ignored) { }
        ChatClient.sendRouted(c, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) { cb.on(AiReply.allow(fullText, apps.size())); }
            @Override public void onError(String friendlyMsg) { cb.on(null); }
        }, false, BedtimeLock.XINFA_ID);
    }
}
