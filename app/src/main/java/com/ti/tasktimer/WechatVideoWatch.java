package com.ti.tasktimer;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 心法「一次只看一个」（id=one_video）的真触发：在微信里刷视频号、看公众号时，
 * 「看一个视频就是一个视频」——每个视频都先问一句「重要，还是只是想看看」，
 * 不靠禁止，靠让每一次看都成为自己的一个决定；越像在刷，拦得越重，但重要的始终能看。
 *
 * 判断方式（启发式，依赖微信版本，需真机核对）：
 * - 微信（com.tencent.mm）窗口切换时看 Activity 类名：含 finder → 视频号；
 *   含 webviewui / tmplwebview → 公众号文章（也可能是普通链接网页，按文章算）。
 * - 入口：进视频号前一屏是聊天（chatting）或搜一搜（fts/search）→ 带着目的来，第一个视频直接放行；
 *   从发现页等其它地方进 → 随便划进来，一进来先问「你来是为了看什么」。
 * - 在视频号里收到滚动事件：列表项序号变了就算新视频；拿不到序号时，两次滚动隔 2 秒以上算一个。
 *   每 3 秒巡查一次前台，离开微信就收工；90 秒没问过也再问（视频号会自动播下一个）。
 *
 * 三档（数字不写死：从心法「触发时机」文字里读，见 OneVideoRules；下面是默认值）：
 * - 轻：问「这个视频对你重要吗」——重要 / 只是想看看 / 回去做正事。
 * - 中：连续两次选「只是想看看」，或连着 3 个视频都不到 10 秒就划走（快划＝在找刺激）：
 *   亮出已看个数、时长、平均几秒一个，前两个按钮要等 5 秒才能点。
 * - 重：这一趟连刷满 10 分钟，或正在计时做事：先跟着呼吸 10 秒，之后要继续得写一句
 *   「我要看这个，因为……」；「回去做正事」任何时候都能点。
 *
 * 每次的选择按逻辑日计数（重要 / 只是想看看 / 最长一趟），每趟结束和每条「因为……」写进使用记录，
 * 心法编辑页能看到今天的小结，用于事后复盘。
 *
 * 问卡用 TYPE_ACCESSIBILITY_OVERLAY，挂在无障碍服务名下，不需要额外悬浮窗权限；卡片盖满屏、挡住滑动。
 * 只看类名和滚动序号，不读屏幕文字、不截图、不上传；数据只存本机。
 */
public final class WechatVideoWatch {

    public static final String XINFA_ID = "one_video";
    private static final String TAG = "WechatVideoWatch";
    static final String WECHAT = "com.tencent.mm";

    private static final int NONE = 0, FINDER = 1, ARTICLE = 2;
    static final int LIGHT = 0, MID = 1, HEAVY = 2;
    private static final long POLL_MS = 3000;
    private static final long SCROLL_GAP_MS = 2000;
    private static final int REASON_MIN_CHARS = 4;
    private static final int DIAG_MAX = 15;

    private static Handler mainH;

    private static Handler main() {
        if (mainH == null) mainH = new Handler(Looper.getMainLooper());
        return mainH;
    }
    private static volatile int mode = NONE;
    private static boolean purposeful = false;
    private static String lastScreen = "";
    private static long sessionStart = 0;
    private static volatile int videoCount = 0;
    private static int sessionImportant = 0, sessionJustLook = 0;
    private static volatile int fastStreak = 0, justLookStreak = 0;
    // 心法积木旁听用（XINFA 11.16）：给「进视频号或公众号」单独记一份，关着「一次只看一个」也要知道进出；
    // 这一趟是不是从聊天里点进来的（朋友发来的视频）
    private static int feedMode = NONE;
    private static volatile boolean fromChat = false;
    private static long videoStartAt = 0;
    private static int lastIndex = -1;
    private static long lastAskAt = 0;
    private static long lastScrollAt = 0;
    // 换视频判断：当前视频标题的校验码（原文不留）；最近一次读到标题的时间
    private static String lastTitle;
    private static long titleSeenAt = 0;
    private static final long TITLE_FRESH_MS = 10_000;
    private static final long TITLE_CHECK_DELAY_MS = 800;
    private static final int MAX_NODES = 300;
    private static View card;
    private static boolean polling = false;

    private WechatVideoWatch() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("wechat_watch", Context.MODE_PRIVATE);
    }

    /** 当前规则：从心法「触发时机」文字读出（用户改文字＝改逻辑）。 */
    static OneVideoRules rules(Context c) {
        Xinfa.Item it = Xinfa.byId(XINFA_ID);
        return it == null ? OneVideoRules.DEFAULT : OneVideoRules.of(Xinfa.trigger(c, it));
    }

    private static boolean enabled(Context c) {
        Xinfa.Item it = Xinfa.byId(XINFA_ID);
        return it != null && Xinfa.isOn(c, it);
    }

    /** 纯函数，便于单测：按 Activity 类名分类。不像 Activity 的（对话框、View）返回 -1 表示「不改变状态」。 */
    static int classify(String className) {
        if (className == null) return -1;
        String c = className.toLowerCase();
        boolean looksLikeScreen = c.endsWith("ui") || c.contains("activity");
        if (c.contains("finder")) return looksLikeScreen ? FINDER : -1;
        if (c.contains("tmplwebview") || c.contains("webviewui")) return ARTICLE;
        return looksLikeScreen ? NONE : -1;
    }

    /** 纯函数：进视频号前一屏是聊天或搜一搜 → 带着目的来。 */
    static boolean purposefulFrom(String prevScreen) {
        if (prevScreen == null) return false;
        String c = prevScreen.toLowerCase();
        return c.contains("chatting") || c.contains("fts") || c.contains("search");
    }

    /** 纯函数：按这一趟的状态定档。 */
    static int tierFor(OneVideoRules r, long sessionMs, boolean timerRunning, int fastStreak, int justLookStreak) {
        if (sessionMs >= r.heavyMin * 60_000L || (timerRunning && r.heavyWhenTimer)) return HEAVY;
        if (fastStreak >= r.fastStreak || justLookStreak >= r.justLookStreak) return MID;
        return LIGHT;
    }

    /** 由 KnowDoAccessibilityService.onAccessibilityEvent 调（主线程）。 */
    static void onEvent(AccessibilityService svc, AccessibilityEvent e) {
        if (e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        int type = e.getEventType();

        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (card != null) {
                // 卡片在屏上：用户正在填卡（点输入框、弹输入法、微信页面抖动都会来事件），
                // 这期间不判断进出、不出新卡；只有真的切到别的应用才收卡
                if (!WECHAT.equals(pkg) && !ignorable(svc, pkg)) leave(svc);
                return;
            }
            if (WECHAT.equals(pkg)) {
                String cls = e.getClassName() == null ? null : e.getClassName().toString();
                noteDiag(svc, cls);
                noteFeed(svc, classify(cls));
                if (!enabled(svc)) { leave(svc); return; }
                int m = classify(cls);
                if (m < 0) return;
                enter(svc, m);
                if (m != FINDER) lastScreen = cls;
            } else if (!ignorable(svc, pkg)) {
                feedMode = NONE;
                leave(svc);
            }
            return;
        }

        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && mode == FINDER && WECHAT.equals(pkg)) {
            if (card != null) return;
            long now = SystemClock.elapsedRealtime();
            if (titleSeenAt > 0 && now - titleSeenAt < TITLE_FRESH_MS) {
                // 标题读得到：划完稍等一下再看标题变没变，不靠滚动序号猜
                lastScrollAt = now;
                main().postDelayed(() -> checkTitle(svc), TITLE_CHECK_DELAY_MS);
                return;
            }
            int idx = e.getFromIndex();
            boolean newVideo;
            if (idx >= 0) {
                newVideo = lastIndex >= 0 && idx != lastIndex;
                lastIndex = idx;
            } else {
                newVideo = now - lastScrollAt > SCROLL_GAP_MS && now - lastAskAt > SCROLL_GAP_MS;
            }
            lastScrollAt = now;
            if (newVideo) nextVideo(svc);
        }
    }

    /** 自家浮窗、系统栏、输入法这些不算「离开微信」。输入法按系统已装输入法列表判（百度、三星键盘等包名里不带 inputmethod）。 */
    private static boolean ignorable(Context c, String pkg) {
        return pkg.equals(c.getPackageName())
                || pkg.equals("com.android.systemui")
                || SysPkgs.isIme(c, pkg);
    }

    private static void enter(AccessibilityService svc, int m) {
        int prev = mode;
        if (m == NONE) {
            // 在微信里回到聊天列表等：这一趟视频号/文章结束
            if (prev != NONE) endSession(svc);
            mode = NONE;
            stopPolling();
            hideCard(svc);
            return;
        }
        mode = m;
        startPolling(svc);
        long now = SystemClock.elapsedRealtime();
        if (m == FINDER && prev != FINDER) {
            purposeful = rules(svc).passPurposeful && purposefulFrom(lastScreen);
            fromChat = fromChat(lastScreen);
            sessionStart = now;
            videoCount = 1;
            sessionImportant = 0;
            sessionJustLook = 0;
            fastStreak = 0;
            justLookStreak = 0;
            videoStartAt = now;
            lastIndex = -1;
            lastAskAt = now;
            titleSeenAt = 0;
            lastTitle = readTitle(svc);
            bumpDay(svc, "total");
            // 朋友发来的、搜出来的：第一个直接放行；随便划进来的：先问来意
            if (!purposeful) ask(svc, true);
        } else if (m == ARTICLE) {
            if (prev != ARTICLE && prev != FINDER) sessionStart = now;
            bumpDay(svc, "total");
            ask(svc, false);
        }
    }

    /** 视频号里划到（或自动播到）下一个视频。 */
    private static void nextVideo(AccessibilityService svc) {
        long now = SystemClock.elapsedRealtime();
        long dwell = now - videoStartAt;
        if (dwell < rules(svc).fastS * 1000L) fastStreak++; else fastStreak = 0;
        videoCount++;
        videoStartAt = now;
        bumpDay(svc, "total");
        // 心法积木「换到新视频」：只说换了，不带标题（账本不记视频标题，11.16）
        if (mode == FINDER) com.ti.tasktimer.engine.Engine.event(svc, com.ti.tasktimer.engine.EngineEvents.NEW_VIDEO, WECHAT, new org.json.JSONObject());
        ask(svc, false);
    }

    /** 心法积木「进视频号或公众号」：从别处进到视频号或文章页时发一次事件。不管「一次只看一个」开没开。 */
    private static void noteFeed(Context c, int m) {
        if (m < 0 || m == feedMode) return;
        feedMode = m;
        if (m == NONE) return;
        try {
            com.ti.tasktimer.engine.Engine.event(c, com.ti.tasktimer.engine.EngineEvents.WECHAT_FEED, WECHAT,
                    new org.json.JSONObject().put("kind", m == FINDER ? "finder" : "article"));
        } catch (org.json.JSONException ignored) {
            // put 不会失败
        }
    }

    /** 纯函数：进视频号前一屏是聊天 → 朋友发来的（搜一搜不算）。 */
    static boolean fromChat(String prevScreen) {
        return prevScreen != null && prevScreen.toLowerCase().contains("chatting");
    }

    /** 心法积木读（任意线程）：在视频号里时，连续几次选了「只是想看看」；不在视频号是 -1（没有记录）。 */
    static int justLookStreak() {
        return mode == FINDER ? justLookStreak : -1;
    }

    /** 心法积木读（任意线程）：现在看的是不是朋友从聊天里发来的那个视频（这一趟的第一个）。 */
    static boolean sharedVideo() {
        return mode == FINDER && fromChat && videoCount <= 1;
    }

    /** 心法积木读：「一次只看一个」开着没有。关着时上面两个都读不到。 */
    static boolean watching(Context c) {
        return enabled(c);
    }

    private static void leave(Context c) {
        if (mode == NONE && card == null) return;
        if (mode != NONE) endSession(c);
        mode = NONE;
        lastIndex = -1;
        stopPolling();
        hideCard(c);
    }

    /** 一趟结束：记最长一趟，写一行使用记录。 */
    private static void endSession(Context c) {
        if (sessionStart <= 0) return;
        long ms = SystemClock.elapsedRealtime() - sessionStart;
        int min = (int) (ms / 60_000);
        String day = Rollover.logicalToday(c);
        SharedPreferences p = prefs(c);
        if (min > p.getInt(day + "_longest", -1)) {
            String at = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(System.currentTimeMillis() - ms));
            p.edit().putInt(day + "_longest", min).putString(day + "_longestAt", at).apply();
        }
        if (mode == FINDER) {
            try {
                TimerState.logEvent(c, Strings.oneVideoLogSession(min, videoCount, sessionImportant, sessionJustLook));
            } catch (Exception e) { android.util.Log.w(TAG, "log session failed", e); }
        }
        sessionStart = 0;
    }

    private static void startPolling(final AccessibilityService svc) {
        if (polling) return;
        polling = true;
        main().postDelayed(new Runnable() {
            @Override public void run() {
                if (!polling) return;
                if (mode == NONE || !enabled(svc)) { leave(svc); return; }
                String fg = null;
                try {
                    AccessibilityNodeInfo root = svc.getRootInActiveWindow();
                    if (root != null && root.getPackageName() != null) fg = root.getPackageName().toString();
                } catch (Exception e) { android.util.Log.w(TAG, "poll root failed", e); }
                if (fg != null && !WECHAT.equals(fg) && !ignorable(svc, fg)) { leave(svc); return; }
                if (mode == FINDER && card == null) {
                    long now = SystemClock.elapsedRealtime();
                    checkTitle(svc);
                    // 兜底：读不到标题（界面改版等）时，按「多少秒没问过再问」
                    boolean titleLost = titleSeenAt == 0 || now - titleSeenAt > TITLE_FRESH_MS;
                    if (card == null && titleLost && now - lastAskAt > rules(svc).reaskS * 1000L) {
                        nextVideo(svc);
                    }
                }
                main().postDelayed(this, POLL_MS);
            }
        }, POLL_MS);
    }

    private static void stopPolling() {
        polling = false;
    }

    /** 看当前视频标题变没变；变了就算换了一个视频。 */
    private static void checkTitle(AccessibilityService svc) {
        if (mode != FINDER || card != null) return;
        String h = readTitle(svc);
        if (h == null) return;
        if (lastTitle == null) {
            lastTitle = h;
        } else if (!h.equals(lastTitle)) {
            lastTitle = h;
            nextVideo(svc);
        }
    }

    /**
     * 读屏幕下半部可见文字里「像标题」的一段，立刻转成校验码返回；读不到返回 null。
     * 原文只在这个方法里短暂存在，不保存、不记录、不上传、不打日志。
     */
    private static String readTitle(AccessibilityService svc) {
        AccessibilityNodeInfo root;
        try {
            root = svc.getRootInActiveWindow();
        } catch (Exception e) {
            return null;
        }
        if (root == null || root.getPackageName() == null || !WECHAT.equals(root.getPackageName().toString())) return null;
        int screenH = svc.getResources().getDisplayMetrics().heightPixels;
        java.util.List<String> texts = new java.util.ArrayList<>();
        java.util.ArrayDeque<AccessibilityNodeInfo> q = new java.util.ArrayDeque<>();
        q.add(root);
        android.graphics.Rect r = new android.graphics.Rect();
        int seen = 0;
        while (!q.isEmpty() && seen < MAX_NODES) {
            AccessibilityNodeInfo n = q.poll();
            seen++;
            try {
                if (n.isVisibleToUser()) {
                    n.getBoundsInScreen(r);
                    if (r.top > screenH * 0.4) {
                        CharSequence t = n.getText();
                        if (t == null) t = n.getContentDescription();
                        if (t != null) texts.add(t.toString());
                    }
                }
                for (int i = 0; i < n.getChildCount(); i++) {
                    AccessibilityNodeInfo ch = n.getChild(i);
                    if (ch != null) q.add(ch);
                }
            } catch (Exception ignoredNode) {
                // 节点在遍历中失效：跳过这个节点
            }
        }
        String h = VideoTitle.hash(VideoTitle.pick(texts));
        if (h != null) titleSeenAt = SystemClock.elapsedRealtime();
        return h;
    }

    private static void bumpDay(Context c, String key) {
        String k = Rollover.logicalToday(c) + "_" + key;
        SharedPreferences p = prefs(c);
        p.edit().putInt(k, p.getInt(k, 0) + 1).apply();
    }

    /** 用户在卡上做了选择。important=true 是「重要」（或写了理由），false 是「只是想看看」。 */
    private static void chose(AccessibilityService svc, boolean important, String reason) {
        if (important) {
            sessionImportant++;
            justLookStreak = 0;
            bumpDay(svc, "important");
        } else {
            sessionJustLook++;
            justLookStreak++;
            bumpDay(svc, "justlook");
        }
        if (reason != null && !reason.isEmpty()) {
            try { TimerState.logEvent(svc, Strings.oneVideoLogReason(reason)); } catch (Exception e) { android.util.Log.w(TAG, "log reason failed", e); }
        }
        long now = SystemClock.elapsedRealtime();
        lastAskAt = now;
        videoStartAt = now; // 停留时间从收卡算起，不把读卡的时间算进「看了多久」
        hideCard(svc);
        String h = readTitle(svc);
        if (h != null) lastTitle = h;
    }

    private static void ask(final AccessibilityService svc, boolean entry) {
        lastAskAt = SystemClock.elapsedRealtime();
        if (card != null) return;
        // 睡觉锁定时段由「到点睡觉」的盖屏接管，不再叠一张视频卡
        try { if (BedtimeLock.lockedNow(svc)) return; } catch (Exception e) { android.util.Log.w(TAG, "bedtime check failed", e); }
        Xinfa.Item it = Xinfa.byId(XINFA_ID);
        if (it == null) return;
        final WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        XinfaTry.closeAll(); // 正式的弹窗优先（11.10）

        final boolean finder = mode == FINDER;
        boolean running = false;
        try { running = TimerState.isRunning(svc); } catch (Exception e) { android.util.Log.w(TAG, "timer check failed", e); }
        long sessionMs = SystemClock.elapsedRealtime() - sessionStart;
        final OneVideoRules r = rules(svc);
        final int tier = finder ? tierFor(r, sessionMs, running, fastStreak, justLookStreak) : LIGHT;

        LinearLayout root = new LinearLayout(svc);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xCC000000);
        final int pad = dp(svc, 24);
        root.setPadding(pad, pad, pad, pad);

        final LinearLayout box = new LinearLayout(svc);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.bg(svc));
        bg.setCornerRadius(dp(svc, 18));
        box.setBackground(bg);
        box.setPadding(pad, pad, pad, pad);

        String headText;
        if (!finder) headText = XinfaTexts.get(svc, XinfaTexts.OV_HEAD_ARTICLE);
        else if (tier == HEAVY) headText = XinfaTexts.get(svc, XinfaTexts.OV_HEAD_HEAVY);
        else if (tier == MID) headText = XinfaTexts.get(svc, XinfaTexts.OV_HEAD_MID);
        else if (entry) headText = XinfaTexts.get(svc, XinfaTexts.OV_HEAD_ENTRY);
        else headText = XinfaTexts.get(svc, XinfaTexts.OV_HEAD_FINDER, "n", String.valueOf(videoCount));
        box.addView(text(svc, headText, 14, Ui.accent(svc), 0));

        if (finder && tier != LIGHT) {
            int min = (int) (sessionMs / 60_000);
            int avg = videoCount > 1 ? (int) (sessionMs / 1000 / (videoCount - 1)) : 0;
            box.addView(text(svc, Strings.oneVideoStats(videoCount - 1, min, avg), 13, Ui.sub(svc), dp(svc, 6)));
        }

        box.addView(text(svc, Xinfa.body(svc, it), 20, Ui.text(svc), dp(svc, 12)));

        final Button back = button(svc, XinfaTexts.get(svc, XinfaTexts.OV_BACK));
        back.setOnClickListener(v -> {
            hideCard(svc);
            leave(svc);
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        });

        boolean focusable = false;
        if (tier == HEAVY) {
            focusable = true;
            final TextView breath = text(svc, Strings.oneVideoBreath(r.breathS), 16, Ui.text(svc), dp(svc, 16));
            box.addView(breath);
            final EditText reason = new EditText(svc);
            reason.setHint(XinfaTexts.get(svc, XinfaTexts.OV_REASON_HINT));
            reason.setTextSize(16);
            reason.setTextColor(Ui.text(svc));
            reason.setHintTextColor(Ui.sub(svc));
            reason.setVisibility(View.GONE);
            box.addView(reason);
            final Button go = button(svc, XinfaTexts.get(svc, XinfaTexts.OV_REASON_GO));
            go.setEnabled(false);
            go.setVisibility(View.GONE);
            go.setOnClickListener(v -> chose(svc, true, reason.getText().toString().trim()));
            reason.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) {
                    go.setEnabled(s.toString().trim().length() >= REASON_MIN_CHARS);
                }
            });
            box.addView(back);
            box.addView(go);
            final View self = root;
            final int[] left = {r.breathS};
            main().postDelayed(new Runnable() {
                @Override public void run() {
                    if (card != self) return;
                    left[0]--;
                    if (left[0] > 0) {
                        breath.setText(Strings.oneVideoBreath(left[0]));
                        main().postDelayed(this, 1000);
                    } else {
                        breath.setText(XinfaTexts.get(svc, XinfaTexts.OV_BREATH_DONE));
                        reason.setVisibility(View.VISIBLE);
                        go.setVisibility(View.VISIBLE);
                    }
                }
            }, 1000);
        } else {
            box.addView(text(svc, finder ? XinfaTexts.get(svc, XinfaTexts.OV_ASK) : XinfaTexts.get(svc, XinfaTexts.OV_ASK_ARTICLE),
                    15, Ui.sub(svc), 0));
            final Button important = button(svc, XinfaTexts.get(svc, XinfaTexts.OV_IMPORTANT));
            important.setOnClickListener(v -> chose(svc, true, null));
            final Button justLook = button(svc, XinfaTexts.get(svc, XinfaTexts.OV_JUST_LOOK));
            justLook.setOnClickListener(v -> chose(svc, false, null));
            box.addView(important);
            box.addView(justLook);
            box.addView(back);
            if (tier == MID) {
                important.setEnabled(false);
                justLook.setEnabled(false);
                final View self = root;
                final int[] left = {r.midWaitS};
                important.setText(XinfaTexts.get(svc, XinfaTexts.OV_IMPORTANT) + "  " + left[0]);
                justLook.setText(XinfaTexts.get(svc, XinfaTexts.OV_JUST_LOOK) + "  " + left[0]);
                main().postDelayed(new Runnable() {
                    @Override public void run() {
                        if (card != self) return;
                        left[0]--;
                        if (left[0] > 0) {
                            important.setText(XinfaTexts.get(svc, XinfaTexts.OV_IMPORTANT) + "  " + left[0]);
                            justLook.setText(XinfaTexts.get(svc, XinfaTexts.OV_JUST_LOOK) + "  " + left[0]);
                            main().postDelayed(this, 1000);
                        } else {
                            important.setText(XinfaTexts.get(svc, XinfaTexts.OV_IMPORTANT));
                            justLook.setText(XinfaTexts.get(svc, XinfaTexts.OV_JUST_LOOK));
                            important.setEnabled(true);
                            justLook.setEnabled(true);
                        }
                    }
                }, 1000);
            }
        }

        root.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (!focusable) flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        if (focusable) lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        try {
            wm.addView(root, lp);
            card = root;
            // 出卡成功才计数
            prefs(svc).edit().putInt("asked_total", prefs(svc).getInt("asked_total", 0) + 1).apply();
        } catch (Exception e) {
            card = null;
            android.util.Log.w(TAG, "add card failed", e);
        }
    }

    private static TextView text(Context c, String s, int sp, int color, int topPad) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, topPad, 0, dp(c, 8));
        return t;
    }

    private static Button button(Context c, String s) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        return b;
    }

    private static void hideCard(Context c) {
        if (card == null) return;
        try {
            // 必须用挂卡时的同一个 WindowManager（无障碍服务的），按服务实例取
            AccessibilityService svc = KnowDoAccessibilityService.get();
            WindowManager wm = (WindowManager) (svc != null ? svc : c).getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeViewImmediate(card);
        } catch (Exception e) { android.util.Log.w(TAG, "remove card failed", e); }
        card = null;
    }

    /** 服务解绑时调：收卡、停巡查。 */
    static void shutdown(Context c) {
        leave(c);
        hideCard(c);
    }

    private static void noteDiag(Context c, String cls) {
        if (cls == null || cls.isEmpty()) return;
        String short_ = cls.substring(cls.lastIndexOf('.') + 1);
        String old = prefs(c).getString("diag", "");
        if (old.startsWith(short_ + "\n") || old.equals(short_)) return;
        String joined = old.isEmpty() ? short_ : short_ + "\n" + old;
        String[] lines = joined.split("\n");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length && i < DIAG_MAX; i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines[i]);
        }
        prefs(c).edit().putString("diag", sb.toString()).apply();
    }

    /** 心法编辑页展示用：最近见到的微信窗口类名（新的在上）+ 累计问过几次。 */
    static String diagText(Context c) {
        String d = prefs(c).getString("diag", "");
        int n = prefs(c).getInt("asked_total", 0);
        String day = Rollover.logicalToday(c);
        SharedPreferences p = prefs(c);
        String today = Strings.oneVideoToday(p.getInt(day + "_total", 0), p.getInt(day + "_important", 0),
                p.getInt(day + "_justlook", 0), p.getInt(day + "_longest", 0), p.getString(day + "_longestAt", ""));
        return today + "\n\n" + Strings.oneVideoDiag(n, d.isEmpty() ? "—" : d);
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
