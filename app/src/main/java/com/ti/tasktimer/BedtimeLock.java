package com.ti.tasktimer;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ti.tasktimer.engine.Arbiter;
import com.ti.tasktimer.engine.ArbiterPolicy;
import com.ti.tasktimer.engine.Engine;
import com.ti.tasktimer.engine.XIntent;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.List;

/**
 * 心法「到点睡觉」（id=bedtime）的真触发。
 *
 * 一晚的流程（时间点从心法「触发时机」文字读，见 BedtimeRules）：
 * 1. 晚上 10:30：全屏问「今晚几点睡」，默认值是今晚的上床目标（HealthStore.tonightBedMin，
 *    晨间页「今晚上床」同一个数），±15 分钟调好后确认；确认的时间写回 HealthStore 今晚覆盖。
 * 2. 到了睡觉点：全屏再问一次——「现在就睡」直接锁；或「改一次」，最多往后推 N 分钟，改完不能再改。
 *    改过一次的，到新时间直接锁、不再问。
 * 3. 锁定时段（睡觉点 → 早上解除点）：前台不是放行页面（桌面、电话、闹钟、白名单、微信聊天与通话，
 *    见 LockRules）就全屏盖住。通话中（含微信通话、来电响铃）和闹钟响着时一律让位。
 *    卡上「锁屏去睡」走无障碍锁屏；「回微信消息」打开微信；另有「回桌面」「改白名单」。
 *    用户还没选过白名单时，第一次要盖屏先出白名单弹窗（LockPicker）。
 * 4. 锁定时段里心法开关和这条心法的编辑都被禁用（用户事先给自己立的约束）。
 *
 * 实现：无障碍服务的 TYPE_ACCESSIBILITY_OVERLAY（不需要悬浮窗权限，不受悬浮窗开关影响）。
 * 驱动：无障碍窗口事件＋在 22:30 到解除之间每 2 秒巡查一次＋下一个时间点。
 * v3 第 2b 步：前台软件改从引擎感知层（engine.Foreground）取；该出哪张卡改由纯函数 BedtimeDecision 判；
 * 2 秒巡查改由引擎心跳的进程内重复任务驱动。行为与 2a 一样。
 *
 * v3 第 2 步（竖切）：接到新心法引擎上——
 * - 三张卡不再自己直接出，而是作为意图（硬规矩档）交给仲裁层，仲裁层再回调本类的界面出卡/收卡；
 * - 下一个时间点排在引擎心跳的时间表上（引擎只订一个系统闹钟）；
 * - 定时间、改时间、现在就睡、开始锁定、每次盖住哪个软件，都记进引擎账本；
 * - 锁定时段向引擎报告「睡觉中」，仲裁层据此压住其他软提醒。
 * 卡片内容、放行名单、时间规则与第 1 步之前完全一样。
 * 状态存 prefs「bedtime_lock」，按「哪一晚」分：日界用全 App 的逻辑日（Rollover.logicalToday），
 * 上一晚没到解锁点前仍算上一晚（BedtimeRules.pickNight）；
 * 晚上开始那一刻把规则快照进状态，锁定中改文字不影响今晚。只存本机。
 */
public final class BedtimeLock {

    public static final String XINFA_ID = "bedtime";
    private static final String TAG = "BedtimeLock";
    private static final long SLOW_MS = 50;
    private static final long POLL_MS = 2000;
    private static final int STEP_MIN = 15;

    // stage
    private static final int ST_NONE = 0;      // 还没问
    private static final int ST_SET = 1;       // 已定今晚时间
    private static final int ST_CHANGED = 2;   // 到点时改过一次（不能再改）
    private static final int ST_LOCKED = 3;    // 已锁

    private static final int UI_NONE = BedtimeDecision.NONE, UI_ASK = BedtimeDecision.ASK,
            UI_CONFIRM = BedtimeDecision.CONFIRM, UI_LOCK = BedtimeDecision.LOCK,
            UI_PICK = BedtimeDecision.PICK;

    private static final String KEY_POLL = "bedtime.poll";

    private static Handler mainH;
    private static boolean polling;
    private static View card;
    private static int cardUi = UI_NONE;
    private static int wantUi = UI_NONE;  // 已交给仲裁层、希望显示的卡
    private static Context appCtx;
    private static String fgPkg;          // 最近一次评估时的前台（从引擎感知层取，记账用）
    private static int pickMin = -1;     // 卡上正在调的分钟数（一天中的分钟）
    private static boolean changing;     // 到点卡上点了「改一次」
    private static boolean forcePick;    // 盖屏卡上点了「改白名单」

    private BedtimeLock() {}

    private static Handler main() {
        if (mainH == null) mainH = new Handler(Looper.getMainLooper());
        return mainH;
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("bedtime_lock", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        Xinfa.Item it = Xinfa.byId(XINFA_ID);
        return it != null && Xinfa.isOn(c, it);
    }

    // ---------------- 今晚状态 ----------------

    private static final class Night {
        String key;
        int stage;
        int bedMin;        // 一天中的分钟
        int maxDelay;
        BedtimeRules.Plan plan;
    }

    private static BedtimeRules snapshot(SharedPreferences p) {
        return new BedtimeRules(p.getInt("ask_min", BedtimeRules.DEFAULT.askMin),
                p.getInt("max_delay", BedtimeRules.DEFAULT.maxDelayMin),
                p.getInt("unlock_min", BedtimeRules.DEFAULT.unlockMin));
    }

    private static Night night(Context c, long now) {
        SharedPreferences p = sp(c);
        String today = Rollover.logicalToday(c);
        String prev = DayUtil.addDays(today, -1);
        String stored = p.getString("night", "");
        long storedUnlock = 0;
        if (stored.equals(prev)) {
            storedUnlock = snapshot(p).plan(BedtimeRules.dayStart(prev),
                    p.getInt("bed_min", 23 * 60 + 30)).unlockAt;
        }
        String key = BedtimeRules.pickNight(today, prev, stored, storedUnlock, now);
        Calendar n0 = BedtimeRules.dayStart(key);
        Night nt = new Night();
        nt.key = key;
        if (!key.equals(p.getString("night", ""))) {
            // 新的一晚：快照规则，上床默认取今晚目标
            Xinfa.Item it = Xinfa.byId(XINFA_ID);
            BedtimeRules r = it == null ? BedtimeRules.DEFAULT : BedtimeRules.of(Xinfa.trigger(c, it));
            int bed = defaultBedMin(c);
            p.edit().putString("night", key).putInt("stage", ST_NONE).putInt("bed_min", bed)
                    .putInt("ask_min", r.askMin).putInt("max_delay", r.maxDelayMin)
                    .putInt("unlock_min", r.unlockMin).apply();
        }
        nt.stage = p.getInt("stage", ST_NONE);
        nt.bedMin = p.getInt("bed_min", defaultBedMin(c));
        nt.maxDelay = p.getInt("max_delay", BedtimeRules.DEFAULT.maxDelayMin);
        nt.plan = snapshot(p).plan(n0, nt.bedMin);
        // 测试快进（只有测试者模式能设）：这一晚的问点换成快进时定的；到点由卡上选的时间决定（BedtimeRules.testPlan），
        // 所以卡上显示的时间、手机时钟、真正到点三者一致。结束后把测试前的真实状态放回去
        long tAsk = p.getLong("test_ask_at", 0);
        if (tAsk > 0) {
            if (key.equals(p.getString("test_night", ""))) {
                BedtimeRules.Plan tp = BedtimeRules.testPlan(tAsk, nt.bedMin);
                if (now < tp.unlockAt) {
                    nt.plan = tp;
                } else {
                    endTest(p);
                    return night(c, now);
                }
            } else {
                endTest(p); // 换了新的一晚，测试作废
                return night(c, now);
            }
        }
        return nt;
    }

    private static int defaultBedMin(Context c) {
        try {
            return HealthStore.tonightBedMin(HealthStore.load(c), Rollover.logicalToday(c));
        } catch (Exception e) {
            fail(c, "default_bed", e);
            return 23 * 60 + 30;
        }
    }

    /** 锁定时段中（到点卡或锁卡在管）：心法页用它禁用开关与编辑。 */
    public static boolean lockedNow(Context c) {
        if (!enabled(c)) return false;
        long now = System.currentTimeMillis();
        Night nt = night(c, now);
        return now >= nt.plan.bedAt && now < nt.plan.unlockAt;
    }

    // ---------------- 接引擎 ----------------

    private static final String KEY_NEXT = "bedtime.next";

    /** 引擎新建时调（EngineModules）：登记界面与局面来源，排下一个时间点。 */
    static void attach(Context c, Engine e) {
        appCtx = c.getApplicationContext();
        e.registerSurface(XINFA_ID, SURFACE);
        e.addSituationSource(() -> lockedNow(appCtx) ? ArbiterPolicy.SITUATION_SLEEPING : null);
        scheduleNext(appCtx);
    }

    private static String intentId(int ui) {
        return ui == UI_ASK ? "bedtime.ask" : ui == UI_CONFIRM ? "bedtime.confirm"
                : ui == UI_PICK ? "bedtime.pick" : "bedtime.lock";
    }

    private static int uiOf(String id) {
        if ("bedtime.ask".equals(id)) return UI_ASK;
        if ("bedtime.confirm".equals(id)) return UI_CONFIRM;
        if ("bedtime.lock".equals(id)) return UI_LOCK;
        if ("bedtime.pick".equals(id)) return UI_PICK;
        return UI_NONE;
    }

    /** 仲裁层的回调（心跳线程）→ 切主线程真正出卡/收卡。 */
    private static final Arbiter.Surface SURFACE = new Arbiter.Surface() {
        @Override public void show(final XIntent x) {
            main().post(() -> {
                int ui = uiOf(x.id);
                if (ui == UI_NONE || ui != wantUi) return; // 过时的：随后的 dismiss 会收掉
                AccessibilityService svc = KnowDoAccessibilityService.get();
                if (svc != null) render(svc, ui, night(svc, System.currentTimeMillis()));
                if (card == null || cardUi != ui) {
                    // 出不来（服务断了等）：撤回意图，下次评估重交
                    wantUi = UI_NONE;
                    Context c = svc != null ? svc : appCtx;
                    if (c != null) Engine.get(c).dismiss(x.id);
                }
            });
        }
        @Override public void hide(final XIntent x) {
            main().post(() -> {
                if (cardUi == uiOf(x.id)) {
                    AccessibilityService svc = KnowDoAccessibilityService.get();
                    removeCard(svc != null ? svc : appCtx);
                }
            });
        }
        @Override public void merge(XIntent showing, XIntent extra) { }
    };

    private static void log(Context c, String type, String pkg, JSONObject data) {
        try {
            Engine.get(c).log(type, pkg, XINFA_ID, data);
        } catch (Exception e) {
            android.util.Log.w(TAG, "ledger log failed: " + type, e);
        }
    }

    /** 失败留痕：系统日志＋引擎账本 bedtime_fail（where＝哪一步）。 */
    private static void fail(Context c, String where, Throwable t) {
        android.util.Log.w(TAG, "bedtime " + where + " failed", t);
        if (c != null) log(c, "bedtime_fail", null, kv("where", where, "error", String.valueOf(t)));
    }

    /** 到点睡觉关掉那一刻的「触发时机」文字：关着时改了数字再打开要过门。存在 xinfa_prefs。 */
    static final String SNAPSHOT_KEY = "bed_gate_snapshot";

    /**
     * 把到点睡觉关掉：开着时先记下这一刻的规则文字。开关和锁定中的逃生口都走这里，
     * 免得从哪条路关掉之后改数字再打开能绕过门。
     */
    static void switchOff(Context c) {
        Xinfa.Item it = Xinfa.byId(XINFA_ID);
        if (it == null) return;
        if (Xinfa.isOn(c, it)) {
            c.getSharedPreferences("xinfa_prefs", Context.MODE_PRIVATE).edit()
                    .putString(SNAPSHOT_KEY, Xinfa.trigger(c, it)).apply();
        }
        Xinfa.setOn(c, it, false);
    }

    /**
     * 锁定中的逃生口（XinfaActivity 关开关、过了 XinfaGate 那道门后调；how＝ai/override/offline）：
     * 关掉心法、收卡、停巡查，记账本 bedtime_escape。
     */
    static void escape(Context c, String reason, String how) {
        switchOff(c);
        log(c, "bedtime_escape", null, kv("reason", reason, "how", how));
        try { TimerState.logEvent(c, Strings.bedtimeLogEscape(reason)); } catch (Exception e) { fail(c, "log_escape", e); }
        main().post(() -> {
            stopPolling();
            hide(c);
            removeCard(c);
        });
    }

    /**
     * 测试快进（测试面板用，只在测试者模式下出现）：1 分钟后问几点睡、3 分钟后到点、15 分钟后解除。
     * 只改这一晚、只存本机；过了解除点自动失效。记账本 bedtime_test_soon。
     */
    static void testSoon(Context c) {
        long now = System.currentTimeMillis();
        Night nt = night(c, now);
        SharedPreferences p = sp(c);
        SharedPreferences.Editor e = p.edit();
        // 第一次快进才存测试前的真实状态；连按不覆盖
        if (!testActive(c)) {
            e.putInt("test_prev_stage", nt.stage).putInt("test_prev_bed", nt.bedMin);
        }
        e.putString("test_night", nt.key)
                .putLong("test_ask_at", now + 60_000L)
                .putInt("stage", ST_NONE)
                .putInt("bed_min", minuteOfDay(now + 3 * 60_000L))
                .apply();
        log(c, "bedtime_test_soon", null, null);
        scheduleNext(c);
    }

    static boolean testActive(Context c) {
        return sp(c).getLong("test_ask_at", 0) > 0;
    }

    /** 测试结束：放回测试前的真实状态（今晚的进度和上床时间）。 */
    private static void endTest(SharedPreferences p) {
        p.edit().putInt("stage", p.getInt("test_prev_stage", ST_NONE))
                .putInt("bed_min", p.getInt("test_prev_bed", 23 * 60 + 30))
                .remove("test_ask_at").remove("test_night")
                .remove("test_prev_stage").remove("test_prev_bed").apply();
    }

    private static int minuteOfDay(long ms) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(ms);
        return k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
    }

    private static JSONObject kv(String k1, Object v1, String k2, Object v2) {
        JSONObject o = new JSONObject();
        try {
            if (k1 != null) o.put(k1, v1);
            if (k2 != null) o.put(k2, v2);
        } catch (Exception ignored) { }
        return o;
    }

    /** 心法编辑页诊断：引擎账本里这条心法最近的记录。 */
    static String diagText(Context c) {
        StringBuilder b = new StringBuilder(Strings.bedtimeEngineDiagHead());
        try {
            List<String> rows = Engine.get(c).ledger().recent(XINFA_ID, 15);
            if (rows.isEmpty()) b.append("\n—");
            for (String r : rows) b.append('\n').append(r);
        } catch (Exception e) {
            b.append("\n").append(e);
        }
        return b.toString();
    }

    // ---------------- 驱动入口 ----------------

    /** 无障碍事件（主线程）：记前台，再评估一次。 */
    static void onEvent(AccessibilityService svc, AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        // 心法关着：什么都不做（卡片若还在，由 evaluate 收掉一次）
        if (!enabled(svc)) {
            if (card != null || wantUi != UI_NONE || polling) evaluate(svc);
            return;
        }
        long t0 = android.os.SystemClock.uptimeMillis();
        handleEvent(svc, e);
        long dt = android.os.SystemClock.uptimeMillis() - t0;
        if (dt > SLOW_MS) log(svc, "slow_event", null, kv("ms", dt, null, null));
    }

    private static void handleEvent(AccessibilityService svc, AccessibilityEvent e) {
        // 前台已由服务先喂进引擎感知层（KnowDoAccessibilityService.sense）；被忽略的包（自己、系统界面、
        // 输入法）不触发评估，与搬家前一致
        String pkg = e.getPackageName().toString();
        if (!pkg.equals(Engine.get(svc).foreground().pkg())) return;
        evaluate(svc);
    }

    /** 闹钟到点、开机、服务连上时调。 */
    static void onAlarm(Context c) {
        AccessibilityService svc = KnowDoAccessibilityService.get();
        if (svc != null) evaluate(svc);
        else scheduleNext(c);
    }

    static void ensureScheduled(Context c) {
        scheduleNext(c);
    }

    private static void evaluate(AccessibilityService svc) {
        long now = System.currentTimeMillis();
        if (!enabled(svc)) { hide(svc); stopPolling(); return; }
        Night nt = night(svc, now);
        BedtimeRules.Plan pl = nt.plan;
        scheduleNext(svc);

        com.ti.tasktimer.engine.Foreground fg = Engine.get(svc).foreground();
        fgPkg = fg.pkg();
        boolean inWin = now >= pl.askAt && now < pl.unlockAt;
        // 只在窗口里才去问屏幕/通话/放行，窗口外不碰系统服务
        BedtimeDecision d = BedtimeDecision.decide(now, pl.askAt, pl.bedAt, pl.unlockAt,
                nt.stage, nt.maxDelay,
                inWin && screenUsable(svc),
                inWin && (GuardDispatch.inCall(svc) || LockPass.alarmRinging(svc)),
                inWin && LockPass.passes(svc, fg), cardUi == UI_ASK,
                inWin && !LockPass.picked(svc)
                        && (forcePick || !nt.key.equals(sp(svc).getString("pick_skipped", ""))));
        if (!d.inWindow) { hide(svc); stopPolling(); return; }
        startPolling(svc);
        if (d.markLocked) {
            sp(svc).edit().putInt("stage", ST_LOCKED).apply();
            try { TimerState.logEvent(svc, Strings.bedtimeLogLocked(BedtimeRules.hhmm(nt.bedMin))); } catch (Exception e) { fail(svc, "log_locked", e); }
            log(svc, "bedtime_locked", null, kv("bed", BedtimeRules.hhmm(nt.bedMin), null, null));
        }
        if (d.ui == BedtimeDecision.KEEP) return;
        if (d.ui == BedtimeDecision.NONE) hide(svc);
        else show(svc, d.ui, nt);
    }

    private static boolean screenUsable(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        return pm != null && pm.isInteractive() && (kg == null || !kg.isKeyguardLocked());
    }

    /** 窗口里每 2 秒巡查一次：由引擎心跳的进程内重复任务驱动（不订系统闹钟），到点切主线程读活动窗口再评估。 */
    private static void startPolling(final AccessibilityService svc) {
        if (polling) return;
        polling = true;
        Engine.get(svc).repeat(KEY_POLL, POLL_MS, () -> main().post(BedtimeLock::pollOnce));
    }

    private static void pollOnce() {
        if (!polling) return;
        AccessibilityService s = KnowDoAccessibilityService.get();
        if (s == null) { stopPolling(); return; }
        try {
            android.view.accessibility.AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root != null && root.getPackageName() != null) {
                Engine.get(s).foreground().onRoot(root.getPackageName().toString(), System.currentTimeMillis());
            }
        } catch (Exception e) { android.util.Log.w(TAG, "poll root failed", e); }
        evaluate(s);
    }

    private static void stopPolling() {
        if (!polling) return;
        polling = false;
        Context c = appCtx != null ? appCtx : KnowDoAccessibilityService.get();
        if (c != null) Engine.get(c).stopRepeat(KEY_POLL);
    }

    // ---------------- 下一个时间点 ----------------

    private static void scheduleNext(Context c) {
        try {
            long now = System.currentTimeMillis();
            Night nt = night(c, now);
            long next;
            if (now < nt.plan.askAt) next = nt.plan.askAt;
            else if (now < nt.plan.bedAt) next = nt.plan.bedAt;
            else if (now < nt.plan.unlockAt) next = nt.plan.unlockAt;
            else {
                // 这一晚过了：算下一晚的问点
                Calendar n1 = BedtimeRules.dayStart(nt.key);
                n1.add(Calendar.DAY_OF_MONTH, 1);
                Xinfa.Item it = Xinfa.byId(XINFA_ID);
                BedtimeRules r = it == null ? BedtimeRules.DEFAULT : BedtimeRules.of(Xinfa.trigger(c, it));
                next = BedtimeRules.at(n1, 0, r.askMin);
            }
            // 排在引擎心跳上（引擎只订一个系统闹钟）；到点切主线程评估
            final Context app = c.getApplicationContext();
            Engine.get(app).schedule(KEY_NEXT, next, () -> main().post(() -> onAlarm(app)));
        } catch (Exception e) {
            fail(c, "schedule_next", e);
        }
    }

    // ---------------- 卡片 ----------------

    /** 想显示某张卡：交给仲裁层（硬规矩档、全屏）。同一张已交过就不重复交。 */
    private static void show(AccessibilityService svc, int ui, Night nt) {
        if (wantUi == ui) return;
        Engine e = Engine.get(svc);
        if (wantUi != UI_NONE) e.dismiss(intentId(wantUi));
        wantUi = ui;
        e.submit(XIntent.builder(intentId(ui), XINFA_ID, System.currentTimeMillis())
                .kind(ui == UI_LOCK || ui == UI_PICK ? XIntent.Kind.BLOCK : XIntent.Kind.ASK)
                .level(XIntent.Level.HEAVY)
                .priority(XIntent.PRI_HARD_RULE)
                .reason(ui == UI_LOCK ? "locked_app:" + fgPkg : "bed " + BedtimeRules.hhmm(nt.bedMin))
                .build());
        if (ui == UI_LOCK) log(svc, "bedtime_block", fgPkg, null);
    }

    /** 不想显示卡了：从仲裁层撤回（仲裁层回调收卡）。 */
    private static void hide(Context c) {
        forcePick = false;
        if (wantUi == UI_NONE) {
            if (card != null) removeCard(c);
            return;
        }
        int was = wantUi;
        wantUi = UI_NONE;
        try { Engine.get(c).dismiss(intentId(was)); } catch (Exception e) { removeCard(c); }
    }

    /** 真正把卡加到屏幕上（主线程，仲裁层回调里调）。 */
    private static void render(final AccessibilityService svc, int ui, Night nt) {
        XinfaTry.closeAll(); // 正式的弹窗优先（11.10）
        if (card != null && cardUi == ui) return;
        removeCard(svc);
        WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        Xinfa.Item it = Xinfa.byId(XINFA_ID);
        Strings.init(svc);
        if (ui == UI_PICK) {
            attach(svc, wm, picker(svc, nt.key), ui);
            return;
        }

        LinearLayout root = new LinearLayout(svc);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(240, 236, 226));
        int pad = dp(svc, 28);
        root.setPadding(pad, dp(svc, 72), pad, pad);
        root.setClickable(true);

        String head;
        if (ui == UI_ASK) head = XinfaTexts.get(svc, XinfaTexts.BED_ASK_HEAD);
        else if (ui == UI_CONFIRM) head = XinfaTexts.get(svc, XinfaTexts.BED_CONFIRM_HEAD, "time", BedtimeRules.hhmm(nt.bedMin));
        else head = XinfaTexts.get(svc, XinfaTexts.BED_LOCK_HEAD, "time", BedtimeRules.hhmm(nt.bedMin));
        root.addView(text(svc, head, 30, Color.rgb(29, 29, 27), 0));
        if (it != null) root.addView(text(svc, Xinfa.body(svc, it), 18, Color.rgb(29, 29, 27), dp(svc, 16)));

        if (ui == UI_ASK) {
            pickMin = nt.bedMin;
            changing = false;
            addPicker(svc, root, Integer.MIN_VALUE, Integer.MAX_VALUE);
            root.addView(button(svc, XinfaTexts.get(svc, XinfaTexts.BED_ASK_OK), true, v -> {
                int m = ((pickMin % 1440) + 1440) % 1440;
                sp(svc).edit().putInt("bed_min", m).putInt("stage", ST_SET).apply();
                if (!testActive(svc)) {
                    try { HealthStore.setTonightBedMin(svc, Rollover.logicalToday(svc), m); } catch (Exception e) { fail(svc, "health_set", e); }
                }
                try { TimerState.logEvent(svc, Strings.bedtimeLogSet(BedtimeRules.hhmm(m))); } catch (Exception e) { fail(svc, "log_set", e); }
                log(svc, "bedtime_set", null, kv("bed", BedtimeRules.hhmm(m), null, null));
                hide(svc);
                evaluate(svc);
            }));
        } else if (ui == UI_CONFIRM) {
            final int base = nt.bedMin;
            final int maxDelay = nt.maxDelay;
            final LinearLayout changeBox = new LinearLayout(svc);
            changeBox.setOrientation(LinearLayout.VERTICAL);
            changeBox.setVisibility(View.GONE);
            pickMin = base;
            addPicker(svc, changeBox, base, base + maxDelay);
            changeBox.addView(button(svc, XinfaTexts.get(svc, XinfaTexts.BED_CHANGE_OK), true, v -> {
                int m = ((pickMin % 1440) + 1440) % 1440;
                sp(svc).edit().putInt("bed_min", m).putInt("stage", ST_CHANGED).apply();
                if (!testActive(svc)) {
                    try { HealthStore.setTonightBedMin(svc, Rollover.logicalToday(svc), m); } catch (Exception e) { fail(svc, "health_change", e); }
                }
                try { TimerState.logEvent(svc, Strings.bedtimeLogChanged(BedtimeRules.hhmm(base), BedtimeRules.hhmm(m))); } catch (Exception e) { fail(svc, "log_change", e); }
                log(svc, "bedtime_changed", null, kv("from", BedtimeRules.hhmm(base), "to", BedtimeRules.hhmm(m)));
                hide(svc);
                evaluate(svc);
            }));
            final Button sleepNow = button(svc, XinfaTexts.get(svc, XinfaTexts.BED_SLEEP_NOW), true, v -> lockNow(svc));
            final Button change = button(svc, XinfaTexts.get(svc, XinfaTexts.BED_CHANGE_ONCE, "n", String.valueOf(maxDelay)), false, null);
            change.setOnClickListener(v -> {
                change.setVisibility(View.GONE);
                changeBox.setVisibility(View.VISIBLE);
            });
            root.addView(sleepNow);
            root.addView(change);
            root.addView(changeBox);
            addWayOut(svc, root);
            root.addView(text(svc, Strings.bedtimeAllowNote(), 13, Color.rgb(117, 117, 117), dp(svc, 16)));
        } else {
            root.addView(text(svc, Strings.bedtimeAllowNote(), 14, Color.rgb(117, 117, 117), dp(svc, 12)));
            root.addView(button(svc, XinfaTexts.get(svc, XinfaTexts.BED_LOCK_SCREEN), true, v -> {
                if (Build.VERSION.SDK_INT >= 28) svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
                else svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            }));
            root.addView(button(svc, XinfaTexts.get(svc, XinfaTexts.BED_OPEN_WECHAT), false, v -> {
                try {
                    Intent li = svc.getPackageManager().getLaunchIntentForPackage(BedtimeRules.WECHAT);
                    if (li != null) {
                        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        svc.startActivity(li);
                    }
                } catch (Exception e) { fail(svc, "open_wechat", e); }
            }));
            addWayOut(svc, root);
        }

        android.widget.ScrollView sv = new android.widget.ScrollView(svc);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Color.rgb(240, 236, 226));
        sv.addView(root);
        attach(svc, wm, sv, ui);
    }

    private static void attach(AccessibilityService svc, WindowManager wm, View v, int ui) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE);
        lp.gravity = Gravity.CENTER;
        try {
            wm.addView(v, lp);
            card = v;
            cardUi = ui;
        } catch (Exception e) {
            card = null;
            cardUi = UI_NONE;
            fail(svc, "add_card", e);
        }
    }

    /** 到点卡和锁卡底下的两个出口。 */
    private static void addWayOut(final AccessibilityService svc, LinearLayout root) {
        root.addView(button(svc, Strings.lockGoHome(), false, v -> goHome(svc)));
        root.addView(button(svc, Strings.lockEditAllow(), false, v -> editAllowList(svc)));
    }

    private static void goHome(AccessibilityService svc) {
        hide(svc);
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
    }

    /**
     * 没选过：当场出白名单弹窗。选过了：去软件分类页改——锁定中把软件改成放行要过 XinfaGate 那道门。
     */
    private static void editAllowList(AccessibilityService svc) {
        if (!LockPass.picked(svc)) {
            hide(svc);
            forcePick = true;
            evaluate(svc);
            return;
        }
        try {
            svc.startActivity(new Intent(svc, XinfaActivity.class)
                    .putExtra(XinfaActivity.EXTRA_ITEM, XINFA_ID)
                    .putExtra(XinfaActivity.EXTRA_APPS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            hide(svc);
        } catch (Exception e) { fail(svc, "open_app_list", e); }
    }

    private static View picker(final AccessibilityService svc, final String night) {
        return LockPicker.build(svc, new LockPicker.Done() {
            @Override public void confirmed() {
                log(svc, "lock_picked", null, null);
                hide(svc);
                evaluate(svc);
            }
            @Override public void home() {
                goHome(svc);
            }
            @Override public void timedOut() {
                sp(svc).edit().putString("pick_skipped", night).apply();
                log(svc, "lock_pick_timeout", null, null);
                hide(svc);
                evaluate(svc);
            }
        });
    }

    private static void lockNow(AccessibilityService svc) {
        sp(svc).edit().putInt("stage", ST_LOCKED).apply();
        try { TimerState.logEvent(svc, Strings.bedtimeLogSleepNow()); } catch (Exception e) { fail(svc, "log_sleep_now", e); }
        log(svc, "bedtime_sleep_now", null, null);
        hide(svc);
        if (Build.VERSION.SDK_INT >= 28) svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
        evaluate(svc);
    }

    /** ±15 分钟的时间调节器；lo/hi 是允许范围（一天中的分钟，可超过 1440 表示过午夜）。 */
    private static void addPicker(Context c, LinearLayout parent, final int lo, final int hi) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(c, 24), 0, dp(c, 8));
        final TextView shown = text(c, BedtimeRules.hhmm(pickMin), 44, Color.rgb(29, 29, 27), 0);
        shown.setGravity(Gravity.CENTER);
        shown.setPadding(dp(c, 20), 0, dp(c, 20), 0);
        Button minus = new Button(c);
        minus.setText("−" + STEP_MIN);
        minus.setAllCaps(false);
        minus.setOnClickListener(v -> {
            if (pickMin - STEP_MIN >= lo) { pickMin -= STEP_MIN; shown.setText(BedtimeRules.hhmm(pickMin)); }
        });
        Button plus = new Button(c);
        plus.setText("+" + STEP_MIN);
        plus.setAllCaps(false);
        plus.setOnClickListener(v -> {
            if (pickMin + STEP_MIN <= hi) { pickMin += STEP_MIN; shown.setText(BedtimeRules.hhmm(pickMin)); }
        });
        row.addView(minus);
        row.addView(shown);
        row.addView(plus);
        parent.addView(row);
    }

    private static void removeCard(Context c) {
        if (card == null) return;
        try {
            AccessibilityService svc = KnowDoAccessibilityService.get();
            WindowManager wm = (WindowManager) (svc != null ? svc : c).getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeViewImmediate(card);
        } catch (Exception e) { android.util.Log.w(TAG, "remove card failed", e); }
        card = null;
        cardUi = UI_NONE;
    }

    /** 服务解绑时调。 */
    static void shutdown(Context c) {
        stopPolling();
        hide(c);
        removeCard(c);
    }

    private static TextView text(Context c, String s, int sp, int color, int topPad) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(0, topPad, 0, 0);
        return t;
    }

    private static Button button(Context c, String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setTextSize(18);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.rgb(29, 29, 27) : Color.WHITE);
        b.setBackgroundColor(primary ? Color.rgb(234, 230, 220) : Color.rgb(90, 90, 90));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 56));
        lp.topMargin = dp(c, 14);
        b.setLayoutParams(lp);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
