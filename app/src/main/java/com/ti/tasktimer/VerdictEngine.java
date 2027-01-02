package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;

import java.util.HashSet;
import java.util.Set;

/**
 * 屏幕内容守卫的判定层：
 * 单张命中只记“嫌疑”；同一类连续命中 2 张才触发问询页（nsfw 可在设置里改成一张即触发）。
 * 触发后：记 GuardEvents（同步进桥）、复用 GuardActivity（content 模式）、
 * 冷却一轮「提示页重弹间隔」（PromptRepop，v1.26.3；原固定 60 秒）不再重复触发。用户在问询页的选择：
 * 立即回到任务 → GuardActions 跳回；选「最后再看多久」→ 该类宽限，并同时选定
 * 到点处理方式（退掉／只放后台／盖住 3 分钟，ScreenGuardPrefs 记选择）；到点由
 * GraceEnforcer 的精确闹钟主动复查前台执行（不等再次命中），若到期前采样
 * 再次命中同类也走同一个 applyEnforcement；误判放行 → 本次计时内不再判该类。
 */
public final class VerdictEngine {
    private static final String PREF = "screenguard_state";
    /** 问询触发/解除后的冷却（重拉间隔）：v1.26.3 起读 PromptRepop 统一设置，原固定 60 秒。 */
    private static long cooldownMs(Context c) { return PromptRepop.millis(c); }

    private VerdictEngine() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 新计时开始时调用：清掉上一场的连续命中、宽限、放行与未授权提示标记。 */
    /**
     * 最近一次屏幕内容判定（心法积木 ai.screen_drift 读，4e）：{判定时刻毫秒, 类别}，类别空串＝没分神；
     * 从没判过返回 null。只读已有的结果，不为它截图。
     */
    public static String[] lastVerdict(Context c) {
        SharedPreferences p = prefs(c);
        long at = p.getLong("xb_verdict_at", 0);
        if (at <= 0) return null;
        return new String[] {String.valueOf(at), p.getString("xb_verdict_cat", "")};
    }

    public static void reset(Context c) {
        GraceEnforcer.cancel(c); // 上一场的宽限闹钟一并作废
        AppBlock.clearBlockExempt(c); // 申诉放行的按包豁免只限本次计时（issue #28）
        prefs(c).edit()
                .remove("last_cat").remove("streak")
                .remove("grace_cat").remove("grace_until").remove("grace_pkg")
                .remove("inquiry_pkg").remove("inquiry_event_ts")
                .remove("inquiry_leniency")
                .remove("cooldown_until")
                .remove("session_allow_cats")
                .remove("noauth_logged")
                .remove("patrol_muted")
                .apply();
    }

    /**
     * 本次计时无障碍截图通道没就绪时记一次日志即可，别刷屏（v1.26.0 改名改口径：
     * 录屏授权通道已移除，拿不到截图的唯一原因是无障碍没开/不可用——静默
     * 跳过本次采样，不弹任何授权框）。
     */
    public static void noteNoA11yOnce(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean("noauth_logged", false)) return;
        p.edit().putBoolean("noauth_logged", true).apply();
        TimerState.logEvent(c, "屏幕内容守卫：无障碍截图通道未就绪，本次计时不采样（去权限页开启无障碍后即恢复）");
    }

    /** 最近一次问询是否由语义判定在降级状态下触发（GuardActivity 诊断行用）。 */
    public static boolean lastInquirySemanticDegraded(Context c) {
        return prefs(c).getBoolean("inquiry_semantic_degraded", false);
    }

    /**
     * 最近一次问询的生效宽松档（v1.98.0）：trigger 时经 LeniencyGate 把关后
     * 落 prefs，问询页（大窗/原页）据此选形态——2＝极简、0＝全额停稳、
     * 1/-1＝现行标准形态。名单模式不写此值（恒 -1，标准形态）。
     */
    public static int lastInquiryLeniency(Context c) {
        return prefs(c).getInt("inquiry_leniency", -1);
    }

    /** 最近一次问询触发时捕获的前台包名（GuardPending 进程重启重出时核对前台用）。 */
    public static String inquiryPkg(Context c) {
        return prefs(c).getString("inquiry_pkg", null);
    }

    public static void onResult(Context c, ContentAnalyzer.Result r, TaskItem task, Bitmap frame) {
        // 深呼吸门进行中（v1.83.0）：呼吸页在前台，采样一律不触发新问询，
        // 免得呼吸页与问询页互拉（名单模式那侧靠本包豁免，本侧靠这道标记）
        if (GuardBreath.active(c)) return;
        // 申诉放行过的软件（issue #28，用户 2026-12-21 定 B2）：本次计时内
        // 同一软件连问询一并豁免——前台正是它时不再判、不再问
        String fgExempt = currentForeground(c);
        if (fgExempt != null && AppBlock.isBlockExempt(c, fgExempt)) return;
        SharedPreferences p = prefs(c);
        // 心法积木「屏幕内容是不是分神」只读这一条（4e）：最近一次判定的时刻和类别（空＝没分神）
        if (r != null) {
            p.edit().putLong("xb_verdict_at", System.currentTimeMillis())
                    .putString("xb_verdict_cat", r.category == null ? "" : r.category).apply();
        }
        if (r == null || r.category == null) {
            p.edit().remove("last_cat").remove("streak").apply();
            return;
        }
        String cat = r.category;
        long now = System.currentTimeMillis();

        Set<String> allowed = p.getStringSet("session_allow_cats", new HashSet<>());
        if (allowed.contains(cat)) return;

        // 盖住期间（v1.80.0）：前台正是被盖住的那个软件时，不再触发问询（盖屏管着它）
        if (AppBlock.isActive(c)) {
            String fgNow = currentForeground(c);
            if (fgNow != null && fgNow.equals(AppBlock.activePkg(c))) return;
        }

        String graceCat = p.getString("grace_cat", null);
        if (cat.equals(graceCat)) {
            if (now < p.getLong("grace_until", 0)) return; // 宽限内，不打扰
            // 宽限到期仍命中同类：不再弹窗，按所选方式直接处理（与闹钟到点同一份实现）
            p.edit().putLong("cooldown_until", now + cooldownMs(c)).apply();
            TimerState.logEvent(c, "屏幕内容守卫：宽限到期后再次命中「" + ContentAnalyzer.label(cat) + "」");
            applyEnforcement(c);
            return;
        }

        if (now < p.getLong("cooldown_until", 0)) return;

        // 缓存复用保险（用户亲批）：云端 verdict 来自 5 分钟缓存时不是一次新的独立
        // 判定，不增不减连续命中计数、直接不触发；节流记一条日志说明原因
        if (r.semanticFromCache) {
            long lastSkipLog = p.getLong("last_cache_skip_log", 0);
            if (now - lastSkipLog >= 60_000L) {
                p.edit().putLong("last_cache_skip_log", now).apply();
                TimerState.logEvent(c, "屏幕内容守卫：缓存判定复用，不重复计确认");
            }
            return;
        }

        boolean oneShot = ContentAnalyzer.CAT_NSFW.equals(cat) && ScreenGuardPrefs.nsfwOneShot(c);
        if (!oneShot) {
            String lastCat = p.getString("last_cat", null);
            int streak = cat.equals(lastCat) ? p.getInt("streak", 0) + 1 : 1;
            p.edit().putString("last_cat", cat).putInt("streak", streak).apply();
            if (streak < 2) {
                TimerState.logEvent(c, "屏幕内容守卫：嫌疑「" + ContentAnalyzer.label(cat)
                        + "」（第 1 张命中，等下一张确认）" + r.detail);
                return;
            }
        }
        trigger(c, r, task, now, frame);
    }

    private static void trigger(Context c, ContentAnalyzer.Result r, TaskItem task, long now, Bitmap frame) {
        // 记下触发这一问询时的前台包名：用户若选宽限，宽限状态连它一起存，
        // 到点复查「是不是还停在当时那个分神应用」就靠它比对
        String fg = currentForeground(c);
        // 宽松四档（v1.98.0）：云端原始 leniency 先过本地硬护栏（LeniencyGate，
        // 只封顶不加严）；原始 L0 记入本地历史供护栏数「近 1 小时已判 L0」。
        // 无 leniency（-1：服务端未部署/本地兜底）时 effLen=-1，走下面标准
        // 路径，行为与 v1.97.0 逐字节一致。
        int rawLen = r.judgeLeniency;
        int effLen = LeniencyGate.effective(c, rawLen);
        if (rawLen == LeniencyGate.L0) ActivityStream.noteL0(c);
        Float score = Float.isNaN(r.semanticScore) ? null : r.semanticScore;
        String cloud = SemanticJudge.lastCloud.isEmpty() ? null : SemanticJudge.lastCloud;

        if (effLen == LeniencyGate.L3 || effLen == LeniencyGate.L2) {
            // 假分神：不记分神——留痕走备注事件（备注不计分神是 ZhixingCalc
            // 既有口径），不写 self_checks、不惊动陪聊。L3 不弹窗直接放行；
            // L2 弹极简问询（一个大按钮放行）。两档都把当前流水段标成
            // 临时任务段（假分神＝临时换了一个任务）。
            GuardEvents.addNoteTraced(c, task, r.category, r.confidence,
                    r.detail + "（宽松 L" + effLen + "：判假分神，"
                            + (effLen == LeniencyGate.L3 ? "不弹窗放行" : "极简问询") + "）",
                    r.semanticSource, score, cloud, effLen);
            ActivityStream.markCurrentTempTask(c);
            SharedPreferences.Editor e = prefs(c).edit().remove("last_cat").remove("streak")
                    .putLong("cooldown_until", now + cooldownMs(c));
            if (effLen == LeniencyGate.L2) e.putInt("inquiry_leniency", effLen);
            else e.remove("inquiry_leniency");
            if (fg != null) e.putString("inquiry_pkg", fg); else e.remove("inquiry_pkg");
            e.apply();
            TimerState.logEvent(c, "屏幕内容守卫：宽松 L" + effLen + " 判假分神「"
                    + ContentAnalyzer.label(r.category) + "」，" + r.detail);
            if (effLen == LeniencyGate.L2) {
                FloatingWindow.setSuppressed(true);
                AlertHelper.fireGuardContent(c, r.category, r.detail);
            }
            return;
        }

        // 判定留痕（v1.69.0）：语义层出过结论的事件带 src/score/cloud；纯粗判
        // （包名/关键词硬规则）标 src=rules；黄色类由看图模型定、照旧不带 src。
        // 既有字段（category/confidence/detail）取值一律不动。v1.98.0 起云端
        // 判定带 leniency 时只增一个 leniency 字段（记生效档），其余不变。
        if (r.semanticSource != null) {
            if (effLen >= 0) {
                GuardEvents.addTraced(c, task, r.category, r.confidence, r.detail,
                        r.semanticSource, score, cloud, effLen);
            } else {
                GuardEvents.addTraced(c, task, r.category, r.confidence, r.detail,
                        r.semanticSource, score, cloud);
            }
        } else if (!ContentAnalyzer.CAT_NSFW.equals(r.category)) {
            GuardEvents.addTraced(c, task, r.category, r.confidence, r.detail,
                    "rules", null, null);
        } else {
            GuardEvents.add(c, task, r.category, r.confidence, r.detail);
        }
        // 黄图问责邮件的唯一挂点（v1.28.0 feature 7）：只有走到这里才算「终判」
        // ——连续命中确认或黄色一张即触发，问询确实要弹。仅黄色类、且问责开关
        // 打开时，AccountabilityMailer 才会把这一帧当场在内存里打码发送；
        // 开关判断在它内部第一行，关着时不碰截图。宽限到期处理 applyEnforcement
        // 不是新判定，不在这里；测试模式不走 VerdictEngine，天然不触发。
        if (ContentAnalyzer.CAT_NSFW.equals(r.category)) {
            AccountabilityMailer.onNsfwConfirmed(c, frame, task);
        }
        SharedPreferences.Editor e = prefs(c).edit().remove("last_cat").remove("streak")
                .putLong("cooldown_until", now + cooldownMs(c))
                // 本次问询是否「语义判定触发且当时在降级」（v1.21.4）：只供
                // diag_mode 开启时问询页底部显示诊断行，普通用户永远看不到
                .putBoolean("inquiry_semantic_degraded", "degraded".equals(r.semanticSource));
        // 本次问询的生效宽松档（v1.98.0）：0＝全额停稳形态、1＝标准形态；
        // 无 leniency 时清掉旧值，问询页按标准形态走
        if (effLen >= 0) e.putInt("inquiry_leniency", effLen); else e.remove("inquiry_leniency");
        if (fg != null) e.putString("inquiry_pkg", fg); else e.remove("inquiry_pkg");
        e.apply();
        // 主动陪聊（v1.24.0）：分神确认的落账点就在这里——确认一次分神，AI 就往
        // 聊天主线发一条陪聊消息（同一计时会话最多一条，冷却在 ChatHooks 里把关）。
        // 只加落账，不改任何判定/触发行为。
        // 暂停期例外（v1.96.0）：哨兵任务触发不算计时中的分神确认，不惊动陪聊；
        // GuardEvents 留痕与问询照常（暂停期口径：只留痕、不写 self_checks）。
        if (task == null || !task.pauseGuard) {
            ChatHooks.onDistractionConfirmed(c, task);
        }
        TimerState.logEvent(c, "屏幕内容守卫：判定分神「" + ContentAnalyzer.label(r.category)
                + "」（置信 " + String.format(java.util.Locale.US, "%.2f", r.confidence) + "）" + r.detail);
        FloatingWindow.setSuppressed(true);
        AlertHelper.fireGuardContent(c, r.category, r.detail);
    }

    /** 巡查提醒被说清楚过（AI 认可）：本次计时内不再巡查提醒。 */
    static void mutePatrol(Context c) {
        prefs(c).edit().putBoolean("patrol_muted", true).apply();
    }

    static boolean patrolMuted(Context c) {
        return prefs(c).getBoolean("patrol_muted", false);
    }

    // ---- GuardActivity（content 模式）的三个选择 ----
    public static void contentImmediate(Context c) {
        // 立即回到任务：未决的宽限（若有）一并作废，闹钟取消
        GraceEnforcer.cancel(c);
        prefs(c).edit().remove("grace_cat").remove("grace_until").remove("grace_pkg")
                .remove("inquiry_pkg")
                .putLong("cooldown_until", System.currentTimeMillis() + 8_000L).apply();
        TaskItem t = currentTask(c);
        GuardActions.redirectToTask(c, t);
    }

    public static void contentGrace(Context c, String cat, int seconds) {
        // 排超延迟（v1.93.0）：与名单模式同口径——先经 OverPlanGate 判定，排超且
        // 过节流时把请求（连同此刻的 inquiry_pkg）存待生效槽并弹安排今日任务页，
        // 离开安排页时经 applyDeferredContentGrace 按原口径生效；否则立即生效
        String pkg = prefs(c).getString("inquiry_pkg", null);
        if (OverPlanGate.deferGrace(c, OverPlanGate.KIND_CONTENT, pkg, cat, seconds)) return;
        applyContentGraceNow(c, cat, seconds);
    }

    /** 宽限立即生效（v1.93.0 前的 contentGrace 本体，口径不变）。 */
    public static void applyContentGraceNow(Context c, String cat, int seconds) {
        SharedPreferences p = prefs(c);
        String pkg = p.getString("inquiry_pkg", null);
        SharedPreferences.Editor e = p.edit().putString("grace_cat", cat)
                .putLong("grace_until", System.currentTimeMillis() + seconds * 1000L)
                .remove("inquiry_pkg");
        if (pkg != null) e.putString("grace_pkg", pkg); else e.remove("grace_pkg");
        e.apply();
        // 到点主动处理：把闹钟排到 grace_until，不再等采样再次命中（v1.21.3）
        GraceEnforcer.schedule(c);
        String act = ScreenGuardPrefs.graceAction(c);
        String actText = ScreenGuardPrefs.ACTION_BLOCK.equals(act) ? "暂停软件 3 分钟"
                : ScreenGuardPrefs.ACTION_QUIT.equals(act) ? "退掉该软件并跳回任务" : "只放到后台";
        TimerState.logEvent(c, "屏幕内容守卫：用户给「" + ContentAnalyzer.label(cat) + "」宽限 " + seconds
                + " 秒，到点处理：" + actText);
    }

    /**
     * 排超延迟宽限到期生效（v1.93.0，OverPlanGate 回调）：把问询时捕获的前台包
     * 放回 inquiry_pkg，再走 applyContentGraceNow 原口径（grace_until 从这一刻起算）。
     */
    public static void applyDeferredContentGrace(Context c, String cat, int seconds, String pkg) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (pkg != null) e.putString("inquiry_pkg", pkg); else e.remove("inquiry_pkg");
        e.apply();
        applyContentGraceNow(c, cat, seconds);
    }

    /**
     * 「马上封」（v1.80.0）：宽限 0——把宽限状态按刚选完的样子写好，立刻走
     * 同一份 applyEnforcement（assumeOnPkg：用户正在问询页上答这条，
     * 前台复查时自家页面在最前，不能按「已离开」误判跳过）。
     */
    public static void contentEnforceNow(Context c, String cat) {
        SharedPreferences p = prefs(c);
        String pkg = p.getString("inquiry_pkg", null);
        SharedPreferences.Editor e = p.edit().putString("grace_cat", cat)
                .putLong("grace_until", System.currentTimeMillis())
                .remove("inquiry_pkg");
        if (pkg != null) e.putString("grace_pkg", pkg); else e.remove("grace_pkg");
        e.apply();
        applyEnforcement(c, true);
    }

    public static void contentAllow(Context c, String cat) {
        SharedPreferences p = prefs(c);
        Set<String> s = new HashSet<>(p.getStringSet("session_allow_cats", new HashSet<>()));
        s.add(cat);
        p.edit().putStringSet("session_allow_cats", s).remove("inquiry_pkg").apply();
        TimerState.logEvent(c, "屏幕内容守卫：用户放行「" + ContentAnalyzer.label(cat) + "」（本次计时内不再判该类）");
    }

    // ---- 宽限到点处理（v1.21.3）：闹钟到点与「到期再命中」共用这一份 ----

    /**
     * 复查前台并按问询时选定的方式处理：仍停在触发宽限的那个分神应用才动手——
     * 「退掉」＝无障碍 HOME 把它切到后台＋跳回任务软件；「只放后台」＝只 HOME。
     * 已不在那个应用（或拿不到前台）则什么都不做。无论动不动手，宽限状态
     * 与闹钟都在这里清掉，一次宽限只处理一次。处理发生时记 GuardEvents
     * （注明方式）＋任务日志，用户事后看得见。
     */
    public static void applyEnforcement(Context c) {
        applyEnforcement(c, false);
    }

    /**
     * @param assumeOnPkg true 时（问询页「马上封」当场调用）不做「已不在
     *        该软件就跳过」的复查：用户正对着问询页答这条，前台是自家
     *        页面，关掉问询页底下就是当时那个分神软件，按 grace_pkg 执行。
     */
    private static void applyEnforcement(Context c, boolean assumeOnPkg) {
        // 免监测任务（issue #27）：宽限到点也不处置，清掉宽限状态即可
        if (GuardGate.suppressed(c)) {
            prefs(c).edit().remove("grace_cat").remove("grace_until")
                    .remove("grace_pkg").apply();
            GraceEnforcer.cancel(c);
            TimerState.logEvent(c, "屏幕内容守卫：当前任务免监测，宽限到点不处置");
            return;
        }
        SharedPreferences p = prefs(c);
        String cat = p.getString("grace_cat", null);
        String pkg = p.getString("grace_pkg", null);
        if (cat == null) { GraceEnforcer.cancel(c); return; }
        String act = ScreenGuardPrefs.graceAction(c);
        p.edit().remove("grace_cat").remove("grace_until").remove("grace_pkg").apply();
        GraceEnforcer.cancel(c);

        String fg = currentForeground(c);
        TaskItem task = currentTask(c);
        boolean left = !assumeOnPkg && pkg != null && (fg == null || !pkg.equals(fg));
        // 心法积木「宽限到期」旁听（XINFA 11.16）：原来的处理照旧
        try {
            com.ti.tasktimer.engine.Engine.event(c, com.ti.tasktimer.engine.EngineEvents.GRACE_END, null,
                    new org.json.JSONObject().put("acted", !left));
        } catch (Exception ignored) {
            // put 不会失败
        }
        if (left) {
            TimerState.logEvent(c, "屏幕内容守卫：宽限到点，复查发现已不在「"
                    + AppLister.labelOf(c, pkg) + "」，不处理");
            return;
        }
        String target = pkg != null ? pkg : fg;
        if (target == null) {
            TimerState.logEvent(c, "屏幕内容守卫：宽限到点，但拿不到当前前台应用，不处理");
            return;
        }
        String appName = AppLister.labelOf(c, target);
        // 宽限途中被加进守卫白名单：到点不处置
        if (GuardWhitelist.has(c, target)) {
            TimerState.logEvent(c, "屏幕内容守卫：宽限到点，「" + appName + "」在必要工具里，不处理");
            return;
        }
        if (ScreenGuardPrefs.ACTION_BLOCK.equals(act)) {
            // 盖住 3 分钟（v1.80.0）：不回家、不跳回，盖屏拉起来盖住它即可
            AppBlock.start(c, target, cat, true);
            GuardEvents.add(c, task, cat, 1f, "宽限到点处理（盖住 3 分钟）：仍停留在「" + appName
                    + "」，blocked 3m");
            TimerState.logEvent(c, "屏幕内容守卫：宽限到点，仍在「" + appName + "」，已暂停软件 3 分钟");
            return;
        }
        boolean homed = GuardActions.pressHome(c);
        if (ScreenGuardPrefs.ACTION_QUIT.equals(act)) {
            GuardActions.redirectToTask(c, task);
            GuardEvents.add(c, task, cat, 1f, "宽限到点处理（退掉软件）：仍停留在「" + appName
                    + "」，已切到后台并跳回任务" + (homed ? "" : "（无障碍不可用，仅完成跳回）"));
            TimerState.logEvent(c, "屏幕内容守卫：宽限到点，仍在「" + appName + "」，已退掉该软件并跳回任务");
        } else {
            GuardEvents.add(c, task, cat, 1f, "宽限到点处理（只放后台）：仍停留在「" + appName
                    + "」，已切到后台" + (homed ? "" : "（无障碍不可用，未能切后台）"));
            TimerState.logEvent(c, "屏幕内容守卫：宽限到点，仍在「" + appName + "」，已只放到后台"
                    + (homed ? "" : "（无障碍不可用，未能执行）"));
        }
    }

    /** 当前前台包名：优先无障碍服务的活动窗口，回落使用情况统计（与测试模式同口径）。 */
    private static String currentForeground(Context c) {
        KnowDoAccessibilityService svc = KnowDoAccessibilityService.get();
        if (svc != null && KnowDoAccessibilityService.isReady()) {
            String fg = svc.foregroundPackage();
            if (fg != null) return fg;
        }
        try {
            return new UsageStatsDetector().foregroundPackage(c);
        } catch (Exception e) {
            return null;
        }
    }

    private static TaskItem currentTask(Context c) {
        String id = TimerState.taskId(c);
        if (id == null || id.isEmpty()) return null;
        return new TaskStore(c).byId(id);
    }
}
