package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import java.util.HashSet;
import java.util.Set;

/**
 * 专注守卫状态机（轻量版）：
 * 计时进行中每 2 秒检测一次前台应用（ForegroundDetector，可替换实现）；
 * 违反当前任务的专注规则 → 弹全屏问询页（GuardActivity）；
 * 用户选宽限 30/60 秒 → 到期仍在分神应用里 → GuardActions 跳回应该用的软件；
 * 用户自己离开分神应用 → 宽限自动作废；选“误判放行” → 本次计时内不再拦该应用。
 */
public final class FocusGuard {
    private static final ForegroundDetector DETECTOR = new UsageStatsDetector();
    private static long lastEvalMs = 0;
    /** 环境里有网页名单时，刚切到浏览器先给这么久把网页打开，再问。 */
    private static final long SITE_OPEN_MS = 20_000L;
    private static String browser;
    private static long browserSince;

    private FocusGuard() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("guard", Context.MODE_PRIVATE);
    }

    public static boolean detectorReady(Context c) { return DETECTOR.isReady(c); }

    /** 新计时开始时清掉上一场的守卫状态。 */
    public static void reset(Context c) {
        prefs(c).edit()
                .remove("grace_pkg").remove("grace_until")
                .remove("cooldown_until")
                .remove("last_popup_pkg").remove("last_popup_at")
                .remove("list_popup_pkg").remove("list_popup_at").remove("list_popup_task")
                .remove("session_allow")
                .apply();
    }

    // ---- 「回到 Muse」的目标应用（用户在手机上选一次） ----
    public static String musePackage(Context c) {
        return prefs(c).getString("muse_pkg", null);
    }

    public static void setMusePackage(Context c, String pkg) {
        prefs(c).edit().putString("muse_pkg", pkg).apply();
    }

    // ---- GuardActivity 的三个选择 ----
    public static void chooseImmediate(Context c) {
        TaskItem t = currentTask(c);
        clearGrace(c);
        prefs(c).edit().putLong("cooldown_until", System.currentTimeMillis() + 8_000L).apply();
        GuardActions.redirectToTask(c, t);
    }

    public static void chooseGrace(Context c, String pkg, int seconds) {
        // 排超延迟（v1.93.0）：今天排超且过节流时先不落宽限——请求存 OverPlanGate
        // 待生效槽并弹安排今日任务页，用户离开安排页时再经 applyGraceNow 按原口径
        // 生效（宽限从离开那一刻开始算）；未超/被节流时照旧立即生效
        if (OverPlanGate.deferGrace(c, OverPlanGate.KIND_LIST, pkg, null, seconds)) return;
        applyGraceNow(c, pkg, seconds);
    }

    /** 宽限立即生效（v1.93.0 前的 chooseGrace 本体，口径不变）：写 grace_pkg/grace_until 并记日志。 */
    public static void applyGraceNow(Context c, String pkg, int seconds) {
        prefs(c).edit()
                .putString("grace_pkg", pkg)
                .putLong("grace_until", System.currentTimeMillis() + seconds * 1000L)
                .apply();
        TimerState.logEvent(c, "专注守卫：用户给「" + AppLister.labelOf(c, pkg) + "」宽限 " + seconds + " 秒");
    }

    /** 「马上封」（v1.80.0）：宽限 0——不等下一拍，立刻按处置设置执行（与宽限到点同一份实现）。 */
    public static void chooseGraceImmediate(Context c, String pkg) {
        prefs(c).edit().putLong("cooldown_until", System.currentTimeMillis() + 8_000L).apply();
        applyListEnforcement(c, pkg, currentTask(c));
    }

    /** 名单模式宽限到点（或马上封）的处置执行：三档与内容模式共用同一份设置（ScreenGuardPrefs.graceAction）。 */
    static void applyListEnforcement(Context c, String pkg, TaskItem task) {
        String act = ScreenGuardPrefs.graceAction(c);
        String appName = AppLister.labelOf(c, pkg);
        if (ScreenGuardPrefs.ACTION_BLOCK.equals(act)) {
            AppBlock.start(c, pkg, "", false);
            TimerState.logEvent(c, "专注守卫：宽限到点，仍在用「" + appName + "」，已暂停软件 3 分钟");
        } else if (ScreenGuardPrefs.ACTION_BACKGROUND.equals(act)) {
            boolean homed = GuardActions.pressHome(c);
            TimerState.logEvent(c, "专注守卫：宽限到点，仍在用「" + appName + "」，已只放到后台"
                    + (homed ? "" : "（无障碍不可用，未能执行）"));
        } else {
            TimerState.logEvent(c, "专注守卫：宽限到期，仍在用「" + appName + "」，执行跳回");
            GuardActions.redirectToTask(c, task);
        }
    }

    public static void chooseAllow(Context c, String pkg) {
        Set<String> s = new HashSet<>(prefs(c).getStringSet("session_allow", new HashSet<>()));
        s.add(pkg);
        prefs(c).edit().putStringSet("session_allow", s).apply();
        clearGrace(c);
        TimerState.logEvent(c, "专注守卫：用户放行「" + AppLister.labelOf(c, pkg) + "」（本次计时内不再拦）");
    }

    private static void clearGrace(Context c) {
        prefs(c).edit().remove("grace_pkg").remove("grace_until").apply();
    }

    private static TaskItem currentTask(Context c) {
        String id = TimerState.taskId(c);
        if (id == null || id.isEmpty()) return null;
        return new TaskStore(c).byId(id);
    }

    // ---- 主循环：由 TimerService 每拍调用，内部节流到 2 秒一次 ----
    public static void tick(Context c) {
        long now = System.currentTimeMillis();
        if (now - lastEvalMs < 2_000L) return;
        lastEvalMs = now;
        if (!TimerState.isRunning(c) || TimerState.endFired(c)) return;
        TaskItem task = currentTask(c);
        if (task == null) return;
        if (task.noGuard) {
            // 免监测任务（issue #27）：名单问询/宽限/盖屏链整拍不跑；顺带
            // 惰性自愈——计时中途被改成免监测时，在身的盖屏在这里收掉
            if (AppBlock.isActive(c)) AppBlock.clear(c);
            return;
        }
        if (!DETECTOR.isReady(c)) return;

        String fg = DETECTOR.foregroundPackage(c);
        if (fg == null) return;
        if (!fg.equals(browser)) {
            browser = BrowserSite.known(fg) ? fg : null;
            browserSince = now;
        }

        // 盖住期间（v1.80.0）：前台正是被盖的软件→盖屏接管，本拍不再问询；
        // 前台已离开被盖软件时，checkForeground 顺手收起盖屏
        if (AppBlock.checkForeground(c, fg)) return;

        SharedPreferences p = prefs(c);
        String gracePkg = p.getString("grace_pkg", null);
        long graceUntil = p.getLong("grace_until", 0);

        if (isExempt(c, fg, task)) {
            // 回到了正经应用：若宽限针对的是别的包，说明用户已自行离开分神应用，宽限作废
            if (gracePkg != null && !gracePkg.equals(fg)) clearGrace(c);
            return;
        }
        if (p.getStringSet("session_allow", new HashSet<>()).contains(fg)) return;

        // 工作环境里的软件和网页：打开不拦（内容另由屏幕内容守卫看）
        if (WorkEnv.allowsOpening(c, task, fg)) {
            if (gracePkg != null) clearGrace(c);
            return;
        }

        // 任务软件名单·白（v1.26.0）：当前任务名单里放行的软件，本次计时内
        // 不再触发专注规则问询（与 session_allow 同位，排在宽限处理之前）
        if (AppLists.TIER_WHITE.equals(AppLists.tierFor(c, task.id, fg))) {
            if (gracePkg != null && !gracePkg.equals(fg)) clearGrace(c);
            return;
        }

        if (gracePkg != null) {
            if (gracePkg.equals(fg)) {
                if (now >= graceUntil) {
                    clearGrace(c);
                    p.edit().putLong("cooldown_until", now + 8_000L).apply();
                    // 心法积木「宽限到期」旁听（XINFA 11.16）：软件名单那一路的宽限
                    try {
                        com.ti.tasktimer.engine.Engine.event(c, com.ti.tasktimer.engine.EngineEvents.GRACE_END, null,
                                new org.json.JSONObject().put("acted", true));
                    } catch (org.json.JSONException ignored) {
                        // put 不会失败
                    }
                    applyListEnforcement(c, fg, task);
                }
                return; // 宽限内不重复弹窗
            }
            clearGrace(c); // 换了个别的分神应用，按新违规处理
        }

        // v1.94.0：名单黑分支已删除（名单只有白、灰两档，tierFor 永不返回 black）。
        // 灰名单与未分类：不新增打扰，落回既有专注规则判定

        if (task.focusMode == null || "off".equals(task.focusMode)) return;
        if (!isViolation(task, fg)) return;
        if (fg.equals(browser) && now - browserSince < SITE_OPEN_MS
                && !WorkEnv.sitesFor(c, task).isEmpty()) return;
        if (now < p.getLong("cooldown_until", 0)) return;
        String lastPkg = p.getString("last_popup_pkg", null);
        long lastAt = p.getLong("last_popup_at", 0);
        if (fg.equals(lastPkg) && now - lastAt < PromptRepop.millis(c)) return; // 问询页正在打开/刚打开；划走未解决的重拉间隔（v1.26.3，原固定 12 秒）

        p.edit().putString("last_popup_pkg", fg).putLong("last_popup_at", now).apply();
        TimerState.logEvent(c, "专注守卫：检测到分神应用「" + AppLister.labelOf(c, fg) + "」，弹出问询页");
        FloatingWindow.setSuppressed(true);
        AlertHelper.fireGuard(c, fg);
    }

    private static boolean isViolation(TaskItem task, String fg) {
        if ("block".equals(task.focusMode)) return task.blockedApps.contains(fg);
        if ("allow".equals(task.focusMode)) return !task.allowedApps.contains(fg);
        return false;
    }

    private static boolean isExempt(Context c, String fg, TaskItem task) {
        if (fg.equals(c.getPackageName())) return true;
        if (GuardWhitelist.has(c, fg)) return true; // 必要工具
        if (fg.equals("com.android.systemui") || fg.equals("android")) return true;
        String launcher = AppLister.launcherPackage(c);
        if (launcher != null && fg.equals(launcher)) return true;
        String mp = musePackage(c);
        if (mp != null && fg.equals(mp)) return true; // 与 Muse 对话算元操作，不拦
        if (task.primaryApp != null && fg.equals(task.primaryApp)) return true;
        // 当前输入法不算分神
        try {
            String ime = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null) {
                int slash = ime.indexOf('/');
                String imePkg = slash > 0 ? ime.substring(0, slash) : ime;
                if (fg.equals(imePkg)) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }
}
