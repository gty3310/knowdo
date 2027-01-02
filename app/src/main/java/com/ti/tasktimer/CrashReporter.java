package com.ti.tasktimer;

import android.content.Context;

import com.google.firebase.FirebaseApp;
import com.google.firebase.crashlytics.FirebaseCrashlytics;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 崩溃与非致命错误上报（Firebase Crashlytics，含 Java + NDK 原生崩溃）。
 *
 * 演进说明：v1.98.1 曾将崩溃落本地 crash_reports.json 并随 SbSync 写 Supabase
 * user_state.reschedule_request；该路径漏抓 C/C++ 原生闪退与 ANR，且消耗 Supabase
 * 免费额度。现全面切至 Firebase Crashlytics（所有用户默认开启，零 Supabase 流量）：
 * - Fatal（Java 未捕获异常 + NDK 原生闪退 + ANR）：由 Crashlytics SDK 自动捕获并上报；
 * - 面包屑（crumb）：全仓既有关键事件埋点经脱敏截断后写入 Crashlytics log；
 * - Non-fatal（recordReported / recordException）：后台守卫帧与 ErrorReporter 报错经
 *   脱敏后调用 recordException 上报，不弹用户界面。
 *
 * 隐私边界：只传技术堆栈、提交短号、页面类名与脱敏后的简短摘要（复用 SemanticJudge.minimize），
 * 绝不传任务标题、日记、聊天原文或截图内容，也不传用户邮箱/账号 ID。
 *
 * 无配置降级：公开仓不提交 app/google-services.json。未放入配置构建出的包（如 CI 或本地试编）
 * 在运行时 FirebaseApp 未初始化，本类自动降级为安全空操作，绝不抛异常。
 */
public final class CrashReporter {
    static final int MAX_CRUMB_CHARS = 160;
    static final int MAX_MSG_CHARS = 200;
    private static final String LEGACY_FILE = "crash_reports.json";

    interface Backend {
        void setEnabled(boolean enabled);
        void log(String message);
        void setCustomKey(String key, String value);
        void setCustomKey(String key, boolean value);
        void recordException(Throwable t);
    }

    /** ErrorReporter 转发的非致命错误包装异常（剥离上报器自身栈帧以便按真实调用点聚合）。 */
    static final class ReportedErrorException extends RuntimeException {
        ReportedErrorException(String message) {
            super(message);
        }
    }

    private static volatile Backend backend;
    private static volatile boolean installed;

    private CrashReporter() { }

    /** KnowDoApp.onCreate 调一次：接入 Crashlytics、写版本自定义键、清理旧版遗留文件。 */
    public static void install(Context app) {
        try {
            if (installed || app == null) return;
            installed = true;
            Context appCtx = app.getApplicationContext();
            if (appCtx == null) appCtx = app;
            cleanupLegacyFile(appCtx);
            if (backend == null) {
                backend = createFirebaseBackend(appCtx);
            }
            Backend b = backend;
            if (b != null) {
                b.setEnabled(true);
                b.setCustomKey("git_short", safeStr(BuildInfo.GIT_SHORT));
                b.setCustomKey("version_name", safeStr(BuildInfo.VERSION_NAME));
                b.setCustomKey("diag_mode", ScreenGuardPrefs.diagMode(appCtx));
            }
        } catch (Throwable ignored) {
            // 上报通道绝不能成为新的崩溃源
        }
    }

    /** 是否已接入可用的 Crashlytics 后端（缺少 google-services.json 时为 false）。 */
    public static boolean isReady() {
        return backend != null;
    }

    /** 记一条极简脱敏面包屑（全用户生效，零用户内容）。 */
    public static void crumb(String event) {
        try {
            Backend b = backend;
            if (b == null || event == null || event.isEmpty()) return;
            String clean = sanitize(event, MAX_CRUMB_CHARS);
            if (!clean.isEmpty()) b.log(clean);
        } catch (Throwable ignored) { }
    }

    /** 更新当前前台页面类名（仅 Activity 类名，无用户内容）。 */
    public static void setPage(String pageName) {
        try {
            Backend b = backend;
            if (b == null) return;
            b.setCustomKey("current_page", sanitize(pageName, 64));
        } catch (Throwable ignored) { }
    }

    /** 测试者模式开关变更时同步更新自定义键，便于在控制台区分测试流量。 */
    public static void setDiagMode(boolean on) {
        try {
            Backend b = backend;
            if (b == null) return;
            b.setCustomKey("diag_mode", on);
        } catch (Throwable ignored) { }
    }

    /** 记录一条 ErrorReporter 转发的非致命错误（无原始异常对象时按真实调用点聚合）。 */
    public static void recordReported(Context c, String source, int httpStatus, String detailText) {
        try {
            Backend b = backend;
            if (b == null) return;
            String msg = formatReportedMessage(source, httpStatus, detailText);
            ReportedErrorException ex = new ReportedErrorException(msg);
            ex.setStackTrace(stripReporterFrames(ex.getStackTrace()));
            b.recordException(ex);
        } catch (Throwable ignored) { }
    }

    /** 记录带真实堆栈的非致命异常（例如无障碍服务兜底捕获的异常）。 */
    public static void recordException(Context c, String source, Throwable t) {
        try {
            Backend b = backend;
            if (b == null || t == null) return;
            String src = sanitize(source, 48);
            if (!src.isEmpty()) b.log("nonfatal:" + src);
            b.recordException(t);
        } catch (Throwable ignored) { }
    }

    /** 仅测试者模式「触发测试崩溃」按钮调用：故意抛未捕获异常验证控制台上报链路。 */
    public static void triggerTestCrash() {
        crumb("manual_test_crash");
        throw new RuntimeException("KnowDo Crashlytics test crash ("
                + safeStr(BuildInfo.GIT_SHORT) + ")");
    }

    // ---------------- 纯逻辑辅助（JVM 单测直接覆盖） ----------------

    static String formatReportedMessage(String source, int httpStatus, String detailText) {
        String src = sanitize(source, 48);
        if (src.isEmpty()) src = "error";
        String detail = sanitize(detailText, MAX_MSG_CHARS);
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(src).append(']');
        if (httpStatus > 0) sb.append(" HTTP ").append(httpStatus);
        if (!detail.isEmpty()) sb.append(' ').append(detail);
        return sb.toString();
    }

    static String sanitize(String raw, int maxLen) {
        if (raw == null) return "";
        String flat = raw.replaceAll("[\\r\\n\\t]+", " ").replaceAll(" {2,}", " ").trim();
        if (flat.isEmpty()) return "";
        return SemanticJudge.minimize(flat, maxLen);
    }

    static StackTraceElement[] stripReporterFrames(StackTraceElement[] frames) {
        if (frames == null || frames.length == 0) return new StackTraceElement[0];
        List<StackTraceElement> kept = new ArrayList<>(frames.length);
        boolean stripping = true;
        for (StackTraceElement f : frames) {
            String cls = f == null ? "" : f.getClassName();
            if (stripping && (cls.equals(CrashReporter.class.getName())
                    || cls.startsWith(CrashReporter.class.getName() + "$")
                    || cls.equals(ErrorReporter.class.getName())
                    || cls.startsWith(ErrorReporter.class.getName() + "$"))) {
                continue;
            }
            stripping = false;
            kept.add(f);
        }
        return kept.isEmpty() ? frames : kept.toArray(new StackTraceElement[0]);
    }

    private static String safeStr(String s) {
        return s == null ? "" : s;
    }

    private static void cleanupLegacyFile(Context app) {
        try {
            File legacy = new File(app.getFilesDir(), LEGACY_FILE);
            if (legacy.exists()) {
                //noinspection ResultOfMethodCallIgnored
                legacy.delete();
            }
        } catch (Throwable ignored) { }
    }

    // ---------------- Firebase 后端（无 google-services.json 时返回 null） ----------------

    private static Backend createFirebaseBackend(Context app) {
        try {
            if (FirebaseApp.getApps(app).isEmpty()) {
                if (FirebaseApp.initializeApp(app) == null) return null;
            }
            final FirebaseCrashlytics fc = FirebaseCrashlytics.getInstance();
            return new Backend() {
                @Override public void setEnabled(boolean enabled) {
                    try { fc.setCrashlyticsCollectionEnabled(enabled); } catch (Throwable ignored) { }
                }
                @Override public void log(String message) {
                    try { fc.log(message); } catch (Throwable ignored) { }
                }
                @Override public void setCustomKey(String key, String value) {
                    try { fc.setCustomKey(key, value == null ? "" : value); } catch (Throwable ignored) { }
                }
                @Override public void setCustomKey(String key, boolean value) {
                    try { fc.setCustomKey(key, value); } catch (Throwable ignored) { }
                }
                @Override public void recordException(Throwable t) {
                    try { fc.recordException(t); } catch (Throwable ignored) { }
                }
            };
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---------------- 测试注入钩子（仅 package-private 供 JVM 单测使用） ----------------

    static void setBackendForTest(Backend b) {
        backend = b;
        installed = (b != null);
    }

    static void resetForTest() {
        backend = null;
        installed = false;
    }
}
