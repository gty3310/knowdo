package com.ti.tasktimer;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.Random;
import java.util.concurrent.Executor;

/**
 * 屏幕内容守卫的唯一截图通道：无障碍一次性截图（v1.21.0 起为首选通道，
 * v1.26.0 起录屏回退通道整套移除，只剩这一条路）。
 * 为什么只走无障碍：录屏授权一份只够一次（安卓 14+）、锁屏即停、进程被杀
 * 不可自愈，真机上回退被反复触发、反复弹系统授权框；无障碍服务由系统托管，
 * 进程被杀后系统会重新绑定续跑，且 takeScreenshot() 是一次性截图，不需要
 * 每次计时重新授权。无障碍没开启/截图拿不到时，按既有降级语义静默跳过
 * 该帧（测试者模式有一行诊断），永不再拉起任何录屏授权。
 * 本服务同时是正式守卫的采样宿主：守卫开 + 计时中时，采样循环跑在这里
 * （15–45 秒随机一张，平均 30 秒），分析与判定走 PipelineAnalyzer 与
 * VerdictEngine。隐私红线不变：截图只在内存里分析、分析完立刻 recycle，
 * 从不落盘、从不上传。
 * 另提供节点文字读取（getRootInActiveWindow）给管线做零成本预筛，
 * 以及 captureFrame 给守卫测试模式借帧（测试模式只显示、从不处置）。
 */
public class KnowDoAccessibilityService extends AccessibilityService {
    /** 通用失败哨兵：公开 SDK 没有 ERROR_TAKE_SCREENSHOT_FAILED 常量，内部异常用它回报。 */
    public static final int ERR_GENERIC = -2;

    private static volatile KnowDoAccessibilityService instance;

    private HandlerThread thread;
    private Handler handler;
    private Executor handlerExecutor;
    private final Random random = new Random();
    private final PipelineAnalyzer analyzer = new PipelineAnalyzer();
    {
        analyzer.throttleEnv = true;
    }
    private volatile boolean guardActive;
    private boolean graceStartPending; // 开机宽限延后首发待发标记（v1.37.0）：首发到点时补记「开始采样」
    private boolean guardRetryUsed;
    private long lastHash;
    private boolean hasLastHash;
    private long lastInvisibleLogAt;
    private boolean noAccessLogged;
    private volatile String lastFgPkg;

    // ---------- 对外状态 ----------
    /** 服务已绑定、可立即截图（takeScreenshot 需 API 30+）。 */
    public static boolean isReady() {
        return instance != null && Build.VERSION.SDK_INT >= 30;
    }

    /** 系统设置里本服务是否处于开启状态（已绑定或已登记）。 */
    public static boolean isEnabled(Context c) {
        if (instance != null) return true;
        try {
            String enabled = Settings.Secure.getString(
                    c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            String flat = new ComponentName(c, KnowDoAccessibilityService.class).flattenToString();
            for (String s : enabled.split(":")) {
                if (flat.equalsIgnoreCase(s.trim())) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    public static KnowDoAccessibilityService get() { return instance; }

    // ---------- 生命周期 ----------
    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        // 装了新软件问归哪一类
        NewApps.listen(this);
        NewApps.sweep(this);
        try { BedtimeLock.onAlarm(this); } catch (Exception ignored) { }
        // 心法积木锁着的（重启、进程被杀后）接着锁（4f）
        try { XinfaLock.onConnected(this); } catch (Exception ignored) { }
        thread = new HandlerThread("knowdo-a11y-guard");
        thread.start();
        handler = new Handler(thread.getLooper());
        handlerExecutor = r -> handler.post(r);
        // 绑定时若守卫开着且正在计时（进程被杀后系统重绑、或计时中途刚开启无障碍），
        // 无缝续上采样；暂停中同理（v1.96.0 暂停期守卫继续采样）
        if (ScreenGuardPrefs.enabled(this)
                && (TimerState.isRunning(this) || TimerState.isPaused(this))) {
            startGuardSampling();
        }
        // 测试模式开关还开着的话，把测试采样也续上
        if (ScreenGuardPrefs.testMode(this)) {
            GuardTestMode.start(this);
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        guardActive = false;
        NewApps.stopListening(this);
        try { WechatVideoWatch.shutdown(this); } catch (Exception ignored) { }
        try { BedtimeLock.shutdown(this); } catch (Exception ignored) { }
        if (handler != null) handler.removeCallbacksAndMessages(null);
        if (instance == this) instance = null;
        if (thread != null) { thread.quitSafely(); thread = null; }
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 心法引擎感知层：先记前台（心法们从这里读），再分给各心法
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getPackageName() != null) {
            try {
                com.ti.tasktimer.engine.Engine.get(this).foreground().onWindow(
                        event.getPackageName().toString(),
                        event.getClassName() == null ? null : event.getClassName().toString(),
                        System.currentTimeMillis());
            } catch (Exception e) {
                android.util.Log.w("KnowDoA11y", "engine sense failed", e);
            }
        }
        // 心法「一次只看一个」：微信视频号/公众号逐个视频问一下
        try { WechatVideoWatch.onEvent(this, event); } catch (Exception ignored) { }
        // 心法「到点睡觉」：记前台、按需问几点睡或盖屏
        try { BedtimeLock.onEvent(this, event); } catch (Exception ignored) { }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && event.getPackageName() != null) {
            String pkg = event.getPackageName().toString();
            // 键盘和必要工具里的悬浮窗浮在别的软件上面，不算换了软件
            if (!floatsOver(event, pkg)) lastFgPkg = pkg;
            // 分神处置盖住（v1.80.0）：前台回到被盖软件→拉起盖屏；切去别的软件→收起盖屏
            try { AppBlock.checkForeground(this, pkg); } catch (Exception ignored) { }
            // 心法积木的盖住和锁定（4f）：自己一份状态，和上面的分神盖屏各管各的
            try { XinfaLock.onWindow(this); } catch (Exception ignored) { }
            // 「给 AI 回复」待填（v1.85.0）：目标软件窗口出现时把文字填入输入框
            try { tryFillPending(pkg); } catch (Exception ignored) { }
        } else if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                && event.getPackageName() != null) {
            // 输入框可能晚于窗口出现（对方首屏渲染慢）：内容变化时再补试一次
            try { tryFillPending(event.getPackageName().toString()); } catch (Exception ignored) { }
        }
    }

    /** 这个窗口事件是不是浮层：只看输入法和必要工具里的软件，再按窗口类型确认。 */
    private boolean floatsOver(AccessibilityEvent event, String pkg) {
        try {
            boolean keyboard = SysPkgs.isIme(this, pkg);
            if (!keyboard && !GuardWhitelist.has(this, pkg)) return false;
            for (AccessibilityWindowInfo w : getWindows()) {
                if (w.getId() == event.getWindowId()) {
                    return w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION;
                }
            }
            return keyboard; // 查不到窗口时，只有输入法按浮层算
        } catch (Exception e) {
            android.util.Log.w("KnowDoA11y", "window type check failed", e);
            return false;
        }
    }

    /**
     * 「给 AI 回复」的自动填入（v1.85.0）：有待填、且前台正是目标软件时，
     * 找它的输入框写入待填文字，写成功即销账；找不到/写不进就留着等下一次
     * 事件，过了有效期由 AiReplyFill.pendingText 自动销账（剪贴板兜底已在
     * 发起时备好）。只写文字，永不点发送钮。
     */
    private void tryFillPending(String fgPkg) {
        if (fgPkg == null || fgPkg.isEmpty()) return;
        String text = AiReplyFill.pendingText(this);
        if (text == null) return;
        if (!fgPkg.equals(AiReplyFill.pendingPkg(this))) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        AccessibilityNodeInfo edit = findEditable(root);
        if (edit == null) return;
        try {
            android.os.Bundle args = new android.os.Bundle();
            args.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            if (edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                AiReplyFill.clearPending(this);
            }
        } finally {
            edit.recycle();
        }
    }

    /** 找输入框：优先聚焦中的可编辑节点，其次任意可见的可编辑节点。 */
    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable() && node.isFocused()) return node;
        AccessibilityNodeInfo found = null;
        if (node.isEditable() && node.isVisibleToUser()) found = node;
        for (int i = 0; found == null && i < node.getChildCount(); i++) {
            AccessibilityNodeInfo ch = node.getChild(i);
            if (ch == null) continue;
            AccessibilityNodeInfo r = findEditable(ch);
            if (r != null) found = r; else ch.recycle();
        }
        if (found != node) node.recycle();
        return found;
    }

    @Override
    public void onInterrupt() { }

    /** 最近一次窗口切换事件的前台包（测试模式显示应用名用；拿不到时回退节点根包名）。 */
    public String foregroundPackage() {
        if (lastFgPkg != null) return lastFgPkg;
        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root != null && root.getPackageName() != null) {
                return root.getPackageName().toString();
            }
        } catch (Exception ignored) {
        } finally {
            if (root != null) root.recycle();
        }
        return null;
    }

    // ---------- 一次性截图 ----------
    public interface ShotCallback {
        /** 成功：软件位图（ARGB_8888），用完由调用方 recycle。 */
        void onBitmap(Bitmap bmp);
        /** 失败：errorCode 为系统 ERROR_TAKE_SCREENSHOT_* 之一（或 -1 表示版本过低）。 */
        void onError(int errorCode);
    }

    /**
     * 截一帧：HardwareBuffer 必须 wrap 后立刻拷贝成软件位图再关闭——
     * ML Kit 与 ONNX 读不了硬件位图，buffer 本身也只许短暂持有。
     * 回调在 executor 指定的线程上执行。
     */
    public void captureFrame(Executor executor, ShotCallback cb) {
        if (Build.VERSION.SDK_INT < 30) {
            executor.execute(() -> cb.onError(-1));
            return;
        }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, executor, new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult result) {
                    Bitmap copy = null;
                    HardwareBuffer hb = result.getHardwareBuffer();
                    if (hb != null) {
                        Bitmap wrapped = null;
                        try {
                            ColorSpace cs = result.getColorSpace();
                            wrapped = cs != null
                                    ? Bitmap.wrapHardwareBuffer(hb, cs)
                                    : Bitmap.wrapHardwareBuffer(hb, ColorSpace.get(ColorSpace.Named.SRGB));
                            if (wrapped != null) {
                                copy = wrapped.copy(Bitmap.Config.ARGB_8888, false);
                            }
                        } catch (Exception ignored) {
                        } finally {
                            if (wrapped != null) wrapped.recycle();
                            try { hb.close(); } catch (Exception ignored) { }
                        }
                    }
                    if (copy != null) cb.onBitmap(copy);
                    else cb.onError(ERR_GENERIC);
                }

                @Override
                public void onFailure(int errorCode) {
                    cb.onError(errorCode);
                }
            });
        } catch (Exception e) {
            executor.execute(() -> cb.onError(ERR_GENERIC));
        }
    }

    /** 失败码的人话说明（测试模式显示用）。 */
    public static String errorText(int errorCode) {
        if (errorCode == ERR_GENERIC) return "截图失败";
        if (errorCode == -1) return "系统版本低于安卓 11，无障碍截图不可用";
        if (errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) return "截图太频繁被系统限流";
        if (errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) return "安全窗口不可见";
        if (errorCode == ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS) return "无障碍截图能力不可用（服务可能未完整开启）";
        if (errorCode == ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY) return "显示无效";
        if (errorCode == ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR) return "系统内部错误";
        return "截图失败（错误码 " + errorCode + "）";
    }

    // ---------- 节点文字（零成本预筛） ----------
    /** 收集当前窗口可见文字（节点 text + contentDescription），上限约 6000 字；拿不到返回空串。 */
    public String collectVisibleText() {
        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root == null) return "";
            StringBuilder sb = new StringBuilder();
            ArrayDeque<AccessibilityNodeInfo> stack = new ArrayDeque<>();
            stack.push(root);
            int visited = 0;
            while (!stack.isEmpty() && sb.length() < 6000 && visited < 3000) {
                AccessibilityNodeInfo node = stack.pop();
                visited++;
                try {
                    CharSequence t = node.getText();
                    if (t == null || t.length() == 0) t = node.getContentDescription();
                    if (t != null && t.length() > 0) sb.append(t).append('\n');
                    for (int i = node.getChildCount() - 1; i >= 0; i--) {
                        AccessibilityNodeInfo child = node.getChild(i);
                        if (child != null) stack.push(child);
                    }
                } catch (Exception ignored) {
                } finally {
                    if (node != root) node.recycle();
                }
            }
            while (!stack.isEmpty()) {
                AccessibilityNodeInfo n = stack.pop();
                if (n != root) n.recycle();
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        } finally {
            if (root != null) root.recycle();
        }
    }

    // ---------- 正式守卫采样（宿主在本服务内） ----------
    public static void startGuardSampling() {
        KnowDoAccessibilityService s = instance;
        if (s != null) s.startLoop();
    }

    public static void stopGuardSampling() {
        KnowDoAccessibilityService s = instance;
        if (s != null) s.stopLoop();
    }

    // ---------- 计时分流入口（v1.26.0：截图只走无障碍一条通道） ----------
    /**
     * 计时开始时由 TimerService 调用：守卫开着且无障碍就绪 → 开始采样；
     * 无障碍没就绪 → 静默跳过本次计时的采样、只在运行日志里记一次
     * （VerdictEngine.noteNoA11yOnce），永不拉起任何录屏授权——录屏通道
     * 已于 v1.26.0 整套移除，本方法是唯一的采样启动口。
     */
    public static void onTimerStarted(Context c) {
        if (!ScreenGuardPrefs.enabled(c)) return;
        if (isReady()) {
            startGuardSampling();
        } else {
            VerdictEngine.noteNoA11yOnce(c);
        }
    }

    /** 计时停止时调：停采样（无障碍未就绪时为无-op）。 */
    public static void onTimerStopped(Context c) {
        stopGuardSampling();
    }

    /**
     * 计时暂停时调（v1.96.0）：暂停期守卫不下班——采样循环不停（已在跑就是
     * 无-op），转由 sampleOnce/currentTask 按暂停目的合成哨兵任务判定；
     * 恢复/开始新任务时 onTimerStarted 照旧接回。无障碍没就绪时静默跳过。
     */
    public static void onTimerPaused(Context c) {
        if (!ScreenGuardPrefs.enabled(c)) return;
        if (isReady()) {
            startGuardSampling();
        }
    }

    private void startLoop() {
        if (handler == null || guardActive) return;
        guardActive = true;
        hasLastHash = false;
        noAccessLogged = false;
        // 开机宽限（v1.37.0）：刚开机头 3 分钟先不采样、不加载本地 AI 模型，
        // 首发延到宽限结束（且不早于原有 6 秒）；计时本身不受影响。
        // 延后期间停表走 stopLoop 的 removeCallbacks(guardLoop) 撤掉待发首发，
        // 且 guardLoop 首行有 guardActive 检查，不会在宽限后误启动。
        long grace = BootGrace.remainingGraceMs();
        if (grace > 0) {
            graceStartPending = true;
            handler.postDelayed(guardLoop, Math.max(6_000L, grace));
            TimerState.logEvent(this, "屏幕内容守卫：刚开机，先等一会儿再开始采样");
        } else {
            handler.postDelayed(guardLoop, 6_000L); // 首张稍等几秒，让用户先切到要用的应用
            TimerState.logEvent(this, "屏幕内容守卫：开始随机采样（无障碍通道，15–45 秒一张）");
        }
    }

    private void stopLoop() {
        guardActive = false;
        graceStartPending = false;
        if (handler != null) handler.removeCallbacks(guardLoop);
    }

    private final Runnable guardLoop = new Runnable() {
        @Override public void run() {
            if (!guardActive) return;
            if (graceStartPending) {
                graceStartPending = false;
                TimerState.logEvent(KnowDoAccessibilityService.this,
                        "屏幕内容守卫：开始随机采样（无障碍通道，15–45 秒一张）");
            }
            try { sampleOnce(false); } catch (Exception ignored) { }
            if (guardActive) handler.postDelayed(this, 10_000L + random.nextInt(10_001));
        }
    };

    private void sampleOnce(boolean isRetry) {
        // 计时中或暂停中都采样（v1.96.0 暂停期守卫）；两者皆非才收循环
        if (!TimerState.isRunning(this) && !TimerState.isPaused(this)) { stopLoop(); return; }
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (pm == null || !pm.isInteractive()) return;         // 熄屏不截
        if (kg != null && kg.isKeyguardLocked()) return;       // 锁屏不截
        if (handler == null) return;
        guardRetryUsed = isRetry;
        captureFrame(handlerExecutor, new ShotCallback() {
            @Override public void onBitmap(Bitmap bmp) { onFrame(bmp); }

            @Override public void onError(int errorCode) { onShotError(errorCode); }
        });
    }

    private void onFrame(Bitmap bmp) {
        try {
            if (FrameUtil.isBlackFrame(bmp)) {
                noteInvisible();
                return;
            }
            long h = FrameUtil.aHash(bmp);
            if (hasLastHash && h == lastHash) return; // 画面未变，跳过分析省电
            lastHash = h;
            hasLastHash = true;
            TaskItem task = currentTask();
            String fg = new UsageStatsDetector().foregroundPackage(this);
            if (fg == null) fg = foregroundPackage();
            String nodeText = collectVisibleText();
            ContentAnalyzer.Result r = analyzer.analyze(this, bmp, task, fg, nodeText);
            VerdictEngine.onResult(this, r, task, bmp); // bmp 仍归本方法：分析后在 finally 里照旧 recycle
        } catch (Throwable t) {
            // 兜底：这里跑在后台线程，异常一旦漏出去就会崩掉整个进程；无障碍服务崩过一次，
            // 系统就不再自动拉起它（要用户去设置里关了再开），睡前锁、一次只看一个会一起失效。
            // 所以这一帧放弃，记一条非致命报错，服务继续活着。
            android.util.Log.w("KnowDoA11y", "guard frame failed", t);
            try { CrashReporter.recordReported(this, "守卫帧", 0, ErrorReporter.summarize(t)); } catch (Throwable ignored) { }
        } finally {
            bmp.recycle(); // 原图只活在内存里，分析完立刻销毁，从不落盘
        }
    }

    private void onShotError(int errorCode) {
        if (errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
            // 限流：退避一次重试，还不行就等下一轮采样周期
            if (!guardRetryUsed && guardActive && handler != null) {
                handler.postDelayed(() -> { if (guardActive) sampleOnce(true); }, 1_500L);
            }
            return;
        }
        if (errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) {
            noteInvisible();
            return;
        }
        if (errorCode == ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS) {
            if (!noAccessLogged) {
                noAccessLogged = true;
                TimerState.logEvent(this, "屏幕内容守卫：无障碍截图能力不可用，本次计时停止采样");
            }
            stopLoop();
        }
    }

    private void noteInvisible() {
        long now = System.currentTimeMillis();
        if (now - lastInvisibleLogAt > 5 * 60_000L) {
            lastInvisibleLogAt = now;
            TimerState.logEvent(this, "屏幕内容守卫：当前界面不可见（安全窗口），不判定");
        }
    }

    private TaskItem currentTask() {
        if (!TimerState.isRunning(this) && TimerState.isPaused(this)) {
            // 暂停期（v1.96.0）：合成哨兵任务当判定参照——标题＝暂停目的完整
            // 描述；目的还没填（按下暂停到填完目的卡的空窗）时标题为空，
            // PipelineAnalyzer 按底线模式短路、只让黄图出结论
            TaskItem t = new TaskItem();
            t.id = TaskItem.PAUSE_GUARD_ID;
            String reason = TimerState.pauseReason(this);
            t.title = reason == null ? "" : reason;
            t.pauseGuard = true;
            return t;
        }
        String id = TimerState.taskId(this);
        if (id == null || id.isEmpty()) return null;
        return new TaskStore(this).byId(id);
    }
}
