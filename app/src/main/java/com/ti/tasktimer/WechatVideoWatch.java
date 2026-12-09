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
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 心法「一次只看一个」（id=one_video）的真触发：在微信里刷视频号、看公众号时，
 * 「看一个视频就是一个视频」——每划到一个新视频、每点开一篇公众号文章，都先盖一张卡问一下。
 *
 * 判断方式（启发式，依赖微信版本，需真机核对）：
 * - 微信（com.tencent.mm）窗口切换时看 Activity 类名：含 finder → 视频号；
 *   含 webviewui / tmplwebview → 公众号文章（也可能是普通链接网页，按文章算）。
 * - 在视频号里收到滚动事件：列表项序号变了就算新视频；拿不到序号时，两次滚动隔 2 秒以上算一个。
 * - 在视频号/文章里时每 3 秒快速巡查一次前台；离开微信就收工。就算没划，连续 90 秒没问过也再问一次
 *   （视频号会自动播下一个）。
 * - 最近见到的微信窗口类名留在 prefs（diag），心法编辑页能看到，方便真机上核对规则对不对。
 *
 * 问卡用 TYPE_ACCESSIBILITY_OVERLAY，挂在无障碍服务名下，不需要额外悬浮窗权限；
 * 卡片盖满屏、挡住滑动，必须二选一：「回去做正事」→ 回桌面；「就看这一个」→ 收卡，下个视频再问。
 * 只看类名和滚动序号，不读屏幕文字、不截图、不上传。
 */
public final class WechatVideoWatch {

    public static final String XINFA_ID = "one_video";
    static final String WECHAT = "com.tencent.mm";

    private static final int NONE = 0, FINDER = 1, ARTICLE = 2;
    private static final long POLL_MS = 3000;
    private static final long REASK_MS = 90_000;
    private static final long SCROLL_GAP_MS = 2000;
    private static final int DIAG_MAX = 15;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static int mode = NONE;
    private static int videoCount = 0;
    private static int lastIndex = -1;
    private static long lastAskAt = 0;
    private static long lastScrollAt = 0;
    private static View card;
    private static boolean polling = false;

    private WechatVideoWatch() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("wechat_watch", Context.MODE_PRIVATE);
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

    /** 由 KnowDoAccessibilityService.onAccessibilityEvent 调（主线程）。 */
    static void onEvent(AccessibilityService svc, AccessibilityEvent e) {
        if (e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        int type = e.getEventType();

        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (WECHAT.equals(pkg)) {
                String cls = e.getClassName() == null ? null : e.getClassName().toString();
                noteDiag(svc, cls);
                if (!enabled(svc)) { leave(svc); return; }
                int m = classify(cls);
                if (m < 0) return;
                enter(svc, m);
            } else if (!ignorable(svc, pkg)) {
                leave(svc);
            }
            return;
        }

        if (type == AccessibilityEvent.TYPE_VIEW_SCROLLED && mode == FINDER && WECHAT.equals(pkg)) {
            if (card != null) return;
            long now = SystemClock.elapsedRealtime();
            int idx = e.getFromIndex();
            boolean newVideo;
            if (idx >= 0) {
                newVideo = lastIndex >= 0 && idx != lastIndex;
                lastIndex = idx;
            } else {
                newVideo = now - lastScrollAt > SCROLL_GAP_MS && now - lastAskAt > SCROLL_GAP_MS;
            }
            lastScrollAt = now;
            if (newVideo) {
                videoCount++;
                ask(svc);
            }
        }
    }

    /** 自家浮窗、系统栏、输入法这些不算「离开微信」。 */
    private static boolean ignorable(Context c, String pkg) {
        return pkg.equals(c.getPackageName())
                || pkg.equals("com.android.systemui")
                || pkg.contains("inputmethod")
                || pkg.contains(".ime");
    }

    private static void enter(AccessibilityService svc, int m) {
        int prev = mode;
        mode = m;
        if (m == NONE) { stopPolling(); hideCard(svc); return; }
        startPolling(svc);
        if (m == FINDER && prev != FINDER) {
            videoCount = 1;
            lastIndex = -1;
            ask(svc);
        } else if (m == ARTICLE) {
            // 每次进入文章窗口算一篇
            ask(svc);
        }
    }

    private static void leave(Context c) {
        if (mode == NONE && card == null) return;
        mode = NONE;
        lastIndex = -1;
        stopPolling();
        hideCard(c);
    }

    private static void startPolling(final AccessibilityService svc) {
        if (polling) return;
        polling = true;
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (!polling) return;
                if (mode == NONE || !enabled(svc)) { leave(svc); return; }
                String fg = null;
                try {
                    AccessibilityNodeInfo root = svc.getRootInActiveWindow();
                    if (root != null && root.getPackageName() != null) fg = root.getPackageName().toString();
                } catch (Exception ignored) { }
                if (fg != null && !WECHAT.equals(fg) && !ignorable(svc, fg)) { leave(svc); return; }
                if (mode == FINDER && card == null
                        && SystemClock.elapsedRealtime() - lastAskAt > REASK_MS) {
                    videoCount++;
                    ask(svc);
                }
                main.postDelayed(this, POLL_MS);
            }
        }, POLL_MS);
    }

    private static void stopPolling() {
        polling = false;
    }

    private static void ask(final AccessibilityService svc) {
        lastAskAt = SystemClock.elapsedRealtime();
        if (card != null) return;
        Xinfa.Item it = Xinfa.byId(XINFA_ID);
        if (it == null) return;
        final WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        prefs(svc).edit().putInt("asked_total", prefs(svc).getInt("asked_total", 0) + 1).apply();

        LinearLayout root = new LinearLayout(svc);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xCC000000);
        int pad = dp(svc, 24);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout box = new LinearLayout(svc);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.bg(svc));
        bg.setCornerRadius(dp(svc, 18));
        box.setBackground(bg);
        box.setPadding(pad, pad, pad, pad);

        TextView head = new TextView(svc);
        head.setText(mode == FINDER
                ? Strings.oneVideoHeadFinder(videoCount)
                : Strings.oneVideoHeadArticle());
        head.setTextSize(14);
        head.setTextColor(Ui.accent(svc));
        box.addView(head);

        TextView body = new TextView(svc);
        body.setText(Xinfa.body(svc, it));
        body.setTextSize(20);
        body.setTextColor(Ui.text(svc));
        body.setPadding(0, dp(svc, 12), 0, dp(svc, 20));
        box.addView(body);

        Button back = new Button(svc);
        back.setText(Strings.oneVideoBack());
        back.setAllCaps(false);
        back.setOnClickListener(v -> {
            hideCard(svc);
            leave(svc);
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        });
        box.addView(back);

        Button stay = new Button(svc);
        stay.setText(mode == FINDER ? Strings.oneVideoStay() : Strings.oneVideoStayArticle());
        stay.setAllCaps(false);
        stay.setOnClickListener(v -> {
            lastAskAt = SystemClock.elapsedRealtime();
            hideCard(svc);
        });
        box.addView(stay);

        root.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        try {
            wm.addView(root, lp);
            card = root;
        } catch (Exception ignored) {
            card = null;
        }
    }

    private static void hideCard(Context c) {
        if (card == null) return;
        try {
            // 必须用挂卡时的同一个 WindowManager（无障碍服务的），按服务实例取
            AccessibilityService svc = KnowDoAccessibilityService.get();
            WindowManager wm = (WindowManager) (svc != null ? svc : c).getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeViewImmediate(card);
        } catch (Exception ignored) { }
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
        return Strings.oneVideoDiag(n, d.isEmpty() ? "—" : d);
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
