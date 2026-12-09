package com.ti.tasktimer;

import android.accessibilityservice.AccessibilityService;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.PendingIntent;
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

import java.util.Calendar;

/**
 * 心法「到点睡觉」（id=bedtime）的真触发。
 *
 * 一晚的流程（时间点从心法「触发时机」文字读，见 BedtimeRules）：
 * 1. 晚上 10:30：全屏问「今晚几点睡」，默认值是今晚的上床目标（HealthStore.tonightBedMin，
 *    晨间页「今晚上床」同一个数），±15 分钟调好后确认；确认的时间写回 HealthStore 今晚覆盖。
 * 2. 到了睡觉点：全屏再问一次——「现在就睡」直接锁；或「改一次」，最多往后推 N 分钟，改完不能再改。
 *    改过一次的，到新时间直接锁、不再问。
 * 3. 锁定时段（睡觉点 → 早上解除点）：前台不是放行页面（微信聊天/微信通话、系统电话）就全屏盖住，
 *    不停地盖，直到早上解除。通话中（含微信通话、来电响铃）一律让位。
 *    卡上「锁屏去睡」走无障碍锁屏；「回微信消息」打开微信。
 * 4. 锁定时段里心法开关和这条心法的编辑都被禁用（用户事先给自己立的约束）。
 *
 * 实现：无障碍服务的 TYPE_ACCESSIBILITY_OVERLAY（不需要悬浮窗权限，不受悬浮窗开关影响）。
 * 驱动：精确闹钟（下一个时间点）＋无障碍窗口事件＋在 22:30 到解除之间每 2 秒巡查一次。
 * 状态存 prefs「bedtime_lock」，按「哪一晚」（BedtimeRules.nightOf，中午前算前一晚）分；
 * 晚上开始那一刻把规则快照进状态，锁定中改文字不影响今晚。只存本机。
 */
public final class BedtimeLock {

    public static final String XINFA_ID = "bedtime";
    public static final String ACTION = "com.ti.tasktimer.BEDTIME";
    private static final int REQ = 7311;
    private static final long POLL_MS = 2000;
    private static final int STEP_MIN = 15;

    // stage
    private static final int ST_NONE = 0;      // 还没问
    private static final int ST_SET = 1;       // 已定今晚时间
    private static final int ST_CHANGED = 2;   // 到点时改过一次（不能再改）
    private static final int ST_LOCKED = 3;    // 已锁

    private static final int UI_NONE = 0, UI_ASK = 1, UI_CONFIRM = 2, UI_LOCK = 3;

    private static Handler mainH;
    private static boolean polling;
    private static View card;
    private static int cardUi = UI_NONE;
    private static String fgPkg;
    private static String wechatCls;
    private static int pickMin = -1;     // 卡上正在调的分钟数（一天中的分钟）
    private static boolean changing;     // 到点卡上点了「改一次」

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

    private static Night night(Context c, long now) {
        Calendar n0 = BedtimeRules.nightOf(now);
        String key = DayUtil.fmt(n0);
        SharedPreferences p = sp(c);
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
        BedtimeRules snap = new BedtimeRules(p.getInt("ask_min", BedtimeRules.DEFAULT.askMin),
                nt.maxDelay, p.getInt("unlock_min", BedtimeRules.DEFAULT.unlockMin));
        nt.plan = snap.plan(n0, nt.bedMin);
        return nt;
    }

    private static int defaultBedMin(Context c) {
        try {
            return HealthStore.tonightBedMin(HealthStore.load(c), Rollover.logicalToday(c));
        } catch (Exception e) {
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

    // ---------------- 驱动入口 ----------------

    /** 无障碍事件（主线程）：记前台，再评估一次。 */
    static void onEvent(AccessibilityService svc, AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (pkg.equals(svc.getPackageName()) || pkg.equals("com.android.systemui")
                || pkg.contains("inputmethod") || pkg.contains(".ime")) return;
        fgPkg = pkg;
        if (BedtimeRules.WECHAT.equals(pkg)) {
            String cls = e.getClassName() == null ? null : e.getClassName().toString();
            if (BedtimeRules.looksLikeScreen(cls)) wechatCls = cls;
        }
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

        if (now < pl.askAt || now >= pl.unlockAt) { hide(svc); stopPolling(); return; }
        startPolling(svc);

        boolean screenOk = screenUsable(svc);
        boolean inCall = GuardDispatch.inCall(svc);

        if (now < pl.bedAt) {
            // 问几点睡（只问一次；没答之前每次亮屏都问）
            if (nt.stage == ST_NONE && screenOk && !inCall) show(svc, UI_ASK, nt);
            else if (cardUi != UI_ASK || nt.stage != ST_NONE) hide(svc);
            return;
        }

        // 到点之后
        if (nt.stage < ST_LOCKED && nt.stage != ST_CHANGED && nt.maxDelay > 0) {
            if (screenOk && !inCall && !BedtimeRules.allowed(fgPkg, wechatCls)) show(svc, UI_CONFIRM, nt);
            else hide(svc);
            return;
        }
        if (nt.stage != ST_LOCKED) {
            sp(svc).edit().putInt("stage", ST_LOCKED).apply();
            try { TimerState.logEvent(svc, Strings.bedtimeLogLocked(BedtimeRules.hhmm(nt.bedMin))); } catch (Exception ignored) { }
        }
        if (screenOk && !inCall && !BedtimeRules.allowed(fgPkg, wechatCls)) show(svc, UI_LOCK, nt);
        else hide(svc);
    }

    private static boolean screenUsable(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        return pm != null && pm.isInteractive() && (kg == null || !kg.isKeyguardLocked());
    }

    private static void startPolling(final AccessibilityService svc) {
        if (polling) return;
        polling = true;
        main().postDelayed(new Runnable() {
            @Override public void run() {
                if (!polling) return;
                AccessibilityService s = KnowDoAccessibilityService.get();
                if (s == null) { polling = false; return; }
                try {
                    android.view.accessibility.AccessibilityNodeInfo root = s.getRootInActiveWindow();
                    if (root != null && root.getPackageName() != null) {
                        String p = root.getPackageName().toString();
                        if (!p.equals(s.getPackageName()) && !p.equals("com.android.systemui")) fgPkg = p;
                    }
                } catch (Exception ignored) { }
                evaluate(s);
                if (polling) main().postDelayed(this, POLL_MS);
            }
        }, POLL_MS);
    }

    private static void stopPolling() {
        polling = false;
    }

    // ---------------- 闹钟：只订下一个时间点 ----------------

    private static void scheduleNext(Context c) {
        try {
            long now = System.currentTimeMillis();
            Night nt = night(c, now);
            long next;
            if (now < nt.plan.askAt) next = nt.plan.askAt;
            else if (now < nt.plan.bedAt) next = nt.plan.bedAt;
            else if (now < nt.plan.unlockAt) next = nt.plan.unlockAt;
            else {
                // 这一晚过了：算明晚的问点
                Calendar n1 = BedtimeRules.nightOf(now);
                n1.add(Calendar.DAY_OF_MONTH, 1);
                Xinfa.Item it = Xinfa.byId(XINFA_ID);
                BedtimeRules r = it == null ? BedtimeRules.DEFAULT : BedtimeRules.of(Xinfa.trigger(c, it));
                next = BedtimeRules.at(n1, 0, r.askMin);
            }
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, BedtimeReceiver.class).setAction(ACTION);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getBroadcast(c, REQ, i, flags);
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
            } catch (SecurityException se) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
            }
        } catch (Exception ignored) { }
    }

    // ---------------- 卡片 ----------------

    private static void show(final AccessibilityService svc, int ui, Night nt) {
        if (card != null && cardUi == ui) return;
        hide(svc);
        WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        Xinfa.Item it = Xinfa.byId(XINFA_ID);
        Strings.init(svc);

        LinearLayout root = new LinearLayout(svc);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(247, 243, 236));
        int pad = dp(svc, 28);
        root.setPadding(pad, dp(svc, 72), pad, pad);
        root.setClickable(true);

        String head;
        if (ui == UI_ASK) head = Strings.bedtimeAskHead();
        else if (ui == UI_CONFIRM) head = Strings.bedtimeConfirmHead(BedtimeRules.hhmm(nt.bedMin));
        else head = Strings.bedtimeLockHead(BedtimeRules.hhmm(nt.bedMin));
        root.addView(text(svc, head, 30, Color.rgb(31, 47, 42), 0));
        if (it != null) root.addView(text(svc, Xinfa.body(svc, it), 18, Color.rgb(31, 47, 42), dp(svc, 16)));

        if (ui == UI_ASK) {
            pickMin = nt.bedMin;
            changing = false;
            addPicker(svc, root, Integer.MIN_VALUE, Integer.MAX_VALUE);
            root.addView(button(svc, Strings.bedtimeAskOk(), true, v -> {
                int m = ((pickMin % 1440) + 1440) % 1440;
                sp(svc).edit().putInt("bed_min", m).putInt("stage", ST_SET).apply();
                try { HealthStore.setTonightBedMin(svc, Rollover.logicalToday(svc), m); } catch (Exception ignored) { }
                try { TimerState.logEvent(svc, Strings.bedtimeLogSet(BedtimeRules.hhmm(m))); } catch (Exception ignored) { }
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
            changeBox.addView(button(svc, Strings.bedtimeChangeOk(), true, v -> {
                int m = ((pickMin % 1440) + 1440) % 1440;
                sp(svc).edit().putInt("bed_min", m).putInt("stage", ST_CHANGED).apply();
                try { HealthStore.setTonightBedMin(svc, Rollover.logicalToday(svc), m); } catch (Exception ignored) { }
                try { TimerState.logEvent(svc, Strings.bedtimeLogChanged(BedtimeRules.hhmm(base), BedtimeRules.hhmm(m))); } catch (Exception ignored) { }
                hide(svc);
                evaluate(svc);
            }));
            final Button sleepNow = button(svc, Strings.bedtimeSleepNow(), true, v -> lockNow(svc));
            final Button change = button(svc, Strings.bedtimeChangeOnce(maxDelay), false, null);
            change.setOnClickListener(v -> {
                change.setVisibility(View.GONE);
                changeBox.setVisibility(View.VISIBLE);
            });
            root.addView(sleepNow);
            root.addView(change);
            root.addView(changeBox);
            root.addView(text(svc, Strings.bedtimeAllowNote(), 13, Color.rgb(117, 117, 117), dp(svc, 16)));
        } else {
            root.addView(text(svc, Strings.bedtimeAllowNote(), 14, Color.rgb(117, 117, 117), dp(svc, 12)));
            root.addView(button(svc, Strings.bedtimeLockScreen(), true, v -> {
                if (Build.VERSION.SDK_INT >= 28) svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
                else svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            }));
            root.addView(button(svc, Strings.bedtimeOpenWechat(), false, v -> {
                try {
                    Intent li = svc.getPackageManager().getLaunchIntentForPackage(BedtimeRules.WECHAT);
                    if (li != null) {
                        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        svc.startActivity(li);
                    }
                } catch (Exception ignored) { }
            }));
        }

        android.widget.ScrollView sv = new android.widget.ScrollView(svc);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Color.rgb(247, 243, 236));
        sv.addView(root);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE);
        lp.gravity = Gravity.CENTER;
        try {
            wm.addView(sv, lp);
            card = sv;
            cardUi = ui;
        } catch (Exception ignored) {
            card = null;
            cardUi = UI_NONE;
        }
    }

    private static void lockNow(AccessibilityService svc) {
        sp(svc).edit().putInt("stage", ST_LOCKED).apply();
        try { TimerState.logEvent(svc, Strings.bedtimeLogSleepNow()); } catch (Exception ignored) { }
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
        final TextView shown = text(c, BedtimeRules.hhmm(pickMin), 44, Color.rgb(31, 47, 42), 0);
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

    private static void hide(Context c) {
        if (card == null) return;
        try {
            AccessibilityService svc = KnowDoAccessibilityService.get();
            WindowManager wm = (WindowManager) (svc != null ? svc : c).getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeViewImmediate(card);
        } catch (Exception ignored) { }
        card = null;
        cardUi = UI_NONE;
    }

    /** 服务解绑时调。 */
    static void shutdown(Context c) {
        stopPolling();
        hide(c);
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
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(primary ? Color.rgb(217, 75, 58) : Color.rgb(90, 90, 90));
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
