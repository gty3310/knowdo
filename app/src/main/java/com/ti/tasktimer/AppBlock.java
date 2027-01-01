package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.HashSet;
import java.util.Set;

/**
 * 分神处置「盖住 3 分钟」（v1.80.0）：宽限到点且处置方式＝盖住时，把触发
 * 的那个软件盖住固定 3 分钟。状态存 prefs「screenguard_state」（与内容
 * 守卫的宽限状态同处）：block_pkg／block_until。盖屏是 BlockActivity：
 * 前台检测链（无障碍窗口事件＋FocusGuard 每拍）发现前台回到 block_pkg
 * 就拉起它、离开就收起；到点由 BlockEnforcer 的精确闹钟清状态（盖屏
 * 自己的倒计时也会收尾）。本包永远不封。时长是常量、不做设置项
 * （用户定案：固定 3 分钟）。
 */
public final class AppBlock {
    /** 盖住时长：固定 3 分钟（用户定案，不做设置项）。 */
    public static final long BLOCK_MS = 3 * 60_000L;
    private static final String PREF = "screenguard_state";

    private AppBlock() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean isActive(Context c) {
        SharedPreferences p = prefs(c);
        return p.getString("block_pkg", null) != null
                && p.getLong("block_until", 0) > System.currentTimeMillis();
    }

    /** 正在被盖的包名；没在盖时为 null。 */
    public static String activePkg(Context c) {
        return isActive(c) ? prefs(c).getString("block_pkg", null) : null;
    }

    public static long until(Context c) {
        return prefs(c).getLong("block_until", 0);
    }

    /**
     * 开始盖住：记状态、排到点清状态的闹钟，并立刻尝试拉起盖屏（调用方
     * 已复查过前台仍停在该软件；用户切走再切回时由前台检测链再拉起）。
     */
    public static void start(Context c, String pkg) {
        start(c, pkg, "", false);
    }

    /** content=true 时带上内容守卫的类别，盖屏上点误判才能按「这一类」放行。 */
    public static void start(Context c, String pkg, String category, boolean content) {
        if (pkg == null || pkg.equals(c.getPackageName())) return; // 本包永远不封
        if (GuardGate.suppressed(c)) {
            // 出口兜底（issue #27）：源头漏判时在这里拦下并留日志，日志
            // 出现即说明有入口没判闸，终审查漏靠它
            TimerState.logEvent(c, "免监测任务计时中，拦下一次盖屏（来源未在源头拦住）");
            return;
        }
        if (GuardWhitelist.has(c, pkg)) {
            TimerState.logEvent(c, "盖屏：「" + AppLister.labelOf(c, pkg) + "」在守卫白名单里，不盖");
            return;
        }
        if (isBlockExempt(c, pkg)) {
            // 申诉放行过的软件（issue #28，用户 2026-12-21 定 B2）：本次计时
            // 内不再盖、也不再问询，留一行日志可查，不静默吞掉这次盖屏请求
            TimerState.logEvent(c, "盖屏：已申诉放行过「" + AppLister.labelOf(c, pkg)
                    + "」，本次计时不再盖");
            return;
        }
        prefs(c).edit()
                .putString("block_pkg", pkg)
                .putString("block_category", category == null ? "" : category)
                .putBoolean("block_content", content)
                .putLong("block_until", System.currentTimeMillis() + BLOCK_MS)
                .apply();
        BlockEnforcer.schedule(c);
        show(c);
    }

    public static String category(Context c) {
        return prefs(c).getString("block_category", "");
    }

    public static boolean isContent(Context c) {
        return prefs(c).getBoolean("block_content", false);
    }

    /** 清掉盖住状态（到点／设置页提前解封共用）：撤闹钟、收盖屏、撤通知。申诉标记与草稿一并清。 */
    public static void clear(Context c) {
        prefs(c).edit().remove("block_pkg").remove("block_until")
                .remove("block_category").remove("block_content")
                .remove("appeal_until").remove("appeal_draft").apply();
        BlockEnforcer.cancel(c);
        BlockActivity.dismissCurrent();
        BigOverlay.dismissBlock(c);
        AlertHelper.cancelBlock(c);
    }

    // ---- 误判申诉进行中标记（issue #28）：三条前台链统一经本类认 ----

    /** 进入申诉态：标记有效到盖屏结束为止（时间戳而非布尔，进程被杀后不会永久卡住）。 */
    public static void beginAppeal(Context c) {
        if (!isActive(c)) return;
        prefs(c).edit().putLong("appeal_until", until(c)).apply();
    }

    /** 退出申诉态（用户点「回到任务」离开）：只清标记，盖屏本身照旧。 */
    public static void endAppeal(Context c) {
        prefs(c).edit().remove("appeal_until").apply();
    }

    /** 申诉是否进行中：标记未到期且盖屏仍在身（clear 后残留键不会误判）。 */
    public static boolean appealing(Context c) {
        return isActive(c)
                && prefs(c).getLong("appeal_until", 0) > System.currentTimeMillis();
    }

    /** 申诉草稿保全：申诉页被收起/重建时不丢用户写了一半的解释。 */
    public static void saveDraft(Context c, String text) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (text == null || text.isEmpty()) e.remove("appeal_draft");
        else e.putString("appeal_draft", text);
        e.apply();
    }

    public static String draft(Context c) {
        return prefs(c).getString("appeal_draft", null);
    }

    // ---- 申诉放行后的按包豁免（issue #28，用户 2026-12-21 定 B2） ----
    // 本次计时内同一软件不再盖、也不再问询；集合在 VerdictEngine.reset
    // （每次计时开始）里清，跨任务不带。

    public static void addBlockExempt(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        Set<String> s = new HashSet<>(prefs(c).getStringSet("block_exempt_pkgs", new HashSet<>()));
        s.add(pkg);
        prefs(c).edit().putStringSet("block_exempt_pkgs", s).apply();
    }

    public static boolean isBlockExempt(Context c, String pkg) {
        if (pkg == null) return false;
        return prefs(c).getStringSet("block_exempt_pkgs", new HashSet<>()).contains(pkg);
    }

    public static void clearBlockExempt(Context c) {
        prefs(c).edit().remove("block_exempt_pkgs").apply();
    }

    /**
     * 前台变化时调用（无障碍窗口事件与 FocusGuard 每拍各一条链路）：
     * 返回 true 表示本次前台已被盖住逻辑接管，调用方不要再触发问询。
     * 盖住已过期→清状态；前台正是被盖软件→拉起盖屏；前台是别的软件
     * （不是本包自己的页面）→收起盖屏。
     */
    public static boolean checkForeground(Context c, String fg) {
        SharedPreferences p = prefs(c);
        String pkg = p.getString("block_pkg", null);
        if (pkg == null) return false;
        if (p.getLong("block_until", 0) <= System.currentTimeMillis()) {
            clear(c);
            return false;
        }
        // 免监测任务（issue #27）：盖屏不该在身，清掉并交还调用方
        if (GuardGate.suppressed(c)) {
            clear(c);
            return false;
        }
        if (fg == null) return false;
        if (fg.equals(pkg)) {
            show(c);
            return true;
        }
        // 本包／输入法／系统界面不收盖屏（issue #28 疑因 4）：申诉时点输入框，
        // 前台短暂变成输入法包，旧逻辑会把申诉原页收掉、微信回前台又重盖，
        // 形成「点了就跳回」的死循环。这三类前台什么都不做
        if (fg.equals(c.getPackageName())
                || fg.equals("com.android.systemui") || fg.equals("android")
                || GuardActions.isImePackage(c, fg)) {
            return false;
        }
        BlockActivity.dismissCurrent();
        BigOverlay.dismissBlock(c); // 大窗版盖屏同口径：用户切去别的软件就收起
        return false;
    }

    /** 拉起盖屏（已在显示则不重复拉）：走 AlertHelper 的全屏出口。 */
    public static void show(Context c) {
        if (BlockActivity.isShowing()) return;
        if (appealing(c)) {
            // 申诉进行中（issue #28）：回到被盖软件要回的是带输入区的申诉
            // 原页，不是没有输入区的大窗，否则用户又得从头点一遍
            try {
                Intent i = new Intent(c, BlockActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                i.putExtra(BlockActivity.EXTRA_OPEN_APPEAL, true);
                c.startActivity(i);
            } catch (Exception e) {
                Log.w("AppBlock", "申诉中拉起盖屏原页失败", e);
            }
            return;
        }
        AlertHelper.fireBlock(c);
    }
}
