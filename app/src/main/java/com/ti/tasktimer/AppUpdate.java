package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Base64;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 软件内自动更新（v1.27.0）：新版不再靠人去 Drive 手动下载安装包，软件自己查、
 * 自己下、下完只等用户点一下系统安装框。
 *
 * 发布形态（Jarvis 侧执行，App 按此契约读）：每个版本在 Gitee 私有仓
 * knowdo-resources 建一个 release（tag＝v{versionName}），APK 切成约 5MB 的
 * 二进制分片作附件（knowdo-{versionName}.apk.partNN）；仓库 update/ 目录放
 * update.json（contents API 小文件）：{versionCode, versionName, releaseTag,
 * apkSize, apkMd5, shards:[{name,size,md5}], notes}。
 *
 * 下载走实测过的通道：先按 tag 查 release、列 attach_files 对名取 id，再经
 * GET /releases/{id}/attach_files/{fid}/download（带只读令牌、跟随 302 到
 * Gitee 文件 CDN）整片下载——网页直链对仓库令牌是 403、不可用。逐片验
 * size＋md5（已下好的分片校验通过就跳过，断了能续），拼合后验整件
 * size＋md5，全对才进入「待安装」。令牌与模型下载共用（ModelManager.token）。
 *
 * 呈现纪律（用户 UI 定案：安静）：自动检查以实时新版信号为主路（v1.45.0），
 * 冷启动 30 分钟、回前台/重连 15 分钟节流兜底；
 * 下载只在设置页的更新行显示进度，不弹全屏、不出声；下好后一个普通对话框
 * 「新版 X 已下载好」＋安装按钮，或在设置页直接点安装。
 * v2.18.0 起（用户亲定）：安装弹框带内容——顶部是待装版的更新说明（清单
 * notes 随待装记录落盘）、一行版本对照（当前版→待安装，朱砂红只点在
 * 「待安装」标记上）、其下过去 5 版更新日志；复弹口径改为：首次下完弹一次，
 * 点「先不装」后隔 24 小时可再弹，同一版本最多 3 次，满 3 次不再主动弹
 * （计数只存本地，是弹窗节律、不是用户设置）。
 * 是否自动下载由 UpdatePrefs 决定：下载网络＝仅 Wi-Fi 时，流量下只记下
 * 「有新版」，等用户到设置页手动点下载。
 *
 * v1.53.0 下载后台化（用户报障：点下载后切去别的软件，再回来就报
 * 「Connection reset」整单作废）：以前下载跑在裸线程上，切后台进程被
 * 冻结/回收连接即断。现在检查决定要下载时把清单存进状态、启
 * UpdateDownloadService（dataSync 前台服务）保活下载（服务起不来才回落
 * 本线程兜底）；单片内支持 Range 断点续传（重定向手动跟随、每跳带 Range，
 * 服务端回 206 才续写、200 则整片重下），单片瞬时网络失败自动重试至多
 * 3 次；一次下载中断后，下次打开软件/信号补查时按 maybeAutoResume 的
 * 条件自动接着下。下完时人不在软件里则发「已下载好」通知，点通知回
 * 主界面走既有安装弹窗。失败原文只存状态备查，设置行改说人话。
 *
 * 全部网络/文件方法为阻塞 IO，只能在后台线程调用（状态读取除外）。
 */
public final class AppUpdate {
    private static final String OWNER = "gty3310";
    private static final String REPO = "knowdo-resources";
    private static final String API = "https://gitee.com/api/v5/repos/" + OWNER + "/" + REPO;
    private static final String MANIFEST_PATH = "update/update.json";
    private static final String PREF = "app_update";
    private static final long STARTUP_THROTTLE_MS = 30L * 60 * 1000; // 冷启动兜底：距上次检查超 30 分钟才查（v1.45.0，原 20 小时）
    private static final long RESUME_THROTTLE_MS = 15L * 60 * 1000;  // 回前台/重连兜底：距上次检查超 15 分钟才查（v1.45.0）

    public static final int ST_NONE = 0;        // 没查过/已是最新
    public static final int ST_CHECKING = 1;
    public static final int ST_AVAILABLE = 2;   // 有新版，未下载（网络策略不允许自动下/等手动）
    public static final int ST_DOWNLOADING = 3;
    public static final int ST_READY = 4;       // 已下载并整件校验通过，待安装
    public static final int ST_ERROR = 5;

    /** 状态变化监听（设置页注册，用来刷新更新行；回调在主线程）。 */
    public interface Listener { void onUpdateStateChanged(); }

    private static volatile Listener listener;
    private static volatile boolean working; // 查/下载进行中（防并发重复触发）
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AppUpdate() {}

    public static void setListener(Listener l) { listener = l; }

    private static void notifyChanged() {
        MAIN.post(() -> {
            Listener l = listener;
            if (l != null) {
                try { l.onUpdateStateChanged(); } catch (Exception ignored) { }
            }
        });
    }

    // ---------------- 状态存储 ----------------

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static int state(Context c) { return sp(c).getInt("state", ST_NONE); }

    private static void setState(Context c, int st) {
        sp(c).edit().putInt("state", st).apply();
        notifyChanged();
    }

    public static String pendingName(Context c) { return sp(c).getString("pending_name", ""); }
    public static int pendingCode(Context c) { return sp(c).getInt("pending_code", 0); }

    /**
     * 陈旧口径（v1.44.0，全类单一出处）：待安装包只有 pendingCode 大于当前
     * 版本才算有效新版；小于等于当前版本的一律陈旧——多半是人在旧版时下好、
     * 后来从 Drive 等外部渠道装上了同版或更高版，App 内的待安装记录没人清。
     * 陈旧包不得显示可安装、不得拦住检查入口、不得弹窗、不得被失败检查
     * 恢复成 READY：所有入口统一先过 pendingReady()／clearStalePending()，
     * 不许各处自己判断。
     */
    private static boolean pendingStale(Context c) {
        int pc = pendingCode(c);
        return pc > 0 && pc <= currentCode(c);
    }

    /** 清掉陈旧待安装记录（只清记录不删文件，与 doCheck 既有清理口径一致）。 */
    private static void clearStalePending(Context c) {
        if (!pendingStale(c)) return;
        sp(c).edit().remove("pending_code").remove("pending_name")
                .remove("pending_notes").remove("prompt_vc")
                .remove("prompt_count").remove("prompt_last_ms").apply();
        if (state(c) == ST_READY) setState(c, ST_NONE);
    }
    /** 待装版的更新说明（清单 notes，置待装时随记录落盘；没有为空串）。 */
    public static String pendingNotes(Context c) { return sp(c).getString("pending_notes", ""); }
    public static long dlDone(Context c) { return sp(c).getLong("dl_done", 0); }
    public static long dlTotal(Context c) { return sp(c).getLong("dl_total", 0); }
    public static String lastError(Context c) { return sp(c).getString("last_error", ""); }
    public static long lastCheckMs(Context c) { return sp(c).getLong("last_check_ms", 0); }

    public static boolean isWorking() { return working; }

    public static int currentCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return (int) pi.getLongVersionCode();
        } catch (Exception e) {
            return 0;
        }
    }

    public static String currentName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return BuildInfo.VERSION_NAME;
        }
    }

    private static File updatesDir(Context c) {
        File d = new File(c.getFilesDir(), "updates");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    private static File pendingApk(Context c) {
        String n = pendingName(c);
        return n.isEmpty() ? null : new File(updatesDir(c), "knowdo-" + n + ".apk");
    }

    /** 待安装的新版是否就绪（文件在且大小对得上；md5 在下载完成时已验并落状态，这里不重算大文件）。 */
    public static boolean pendingReady(Context c) {
        if (pendingStale(c)) return false;
        if (state(c) != ST_READY) return false;
        File f = pendingApk(c);
        return f != null && f.exists() && f.length() == sp(c).getLong("pending_size", -1);
    }

    /** 设置页更新行的一行状态话。 */
    public static String statusText(Context c) {
        boolean en = Strings.en();
        int st = state(c);
        // 陈旧待安装包不显示「已下载好」（v1.44.0）：按未查态呈现，等入口清理/检查接管
        if (st == ST_READY && pendingStale(c)) st = ST_NONE;
        String name = pendingName(c);
        switch (st) {
            case ST_CHECKING: return en ? "Checking…" : "正在检查…";
            case ST_AVAILABLE:
                return en ? "New version " + name + " is available — tap Check for updates to download"
                        : "有新版 " + name + " 可用——点「检查更新」下载";
            case ST_DOWNLOADING: {
                long t = dlTotal(c), d = dlDone(c);
                int pct = t > 0 ? (int) (d * 100 / t) : 0;
                return en ? "Downloading new version… " + pct + "%"
                        : "正在下载新版… " + pct + "%";
            }
            case ST_READY:
                return en ? "New version " + name + " is downloaded — tap to install"
                        : "新版 " + name + " 已下载好——点这里安装";
            case ST_ERROR: {
                // 原始异常（如 Connection reset）只存状态备查，不上 UI（v1.53.0）
                int totalShards = sp(c).getInt("dl_shards_total", 0);
                int doneShards = sp(c).getInt("dl_shards_done", 0);
                if (totalShards > 0 && !name.isEmpty()) {
                    return en ? "Download stopped — " + doneShards + " of " + totalShards
                            + " parts done. It resumes automatically when you open KnowDo"
                            : "上次下载中断，下好 " + doneShards + " 片/共 " + totalShards
                            + " 片，打开软件会自动接着下";
                }
                return en ? "Update didn't finish — it retries automatically"
                        : "更新没成，打开软件会自动再试";
            }
            default:
                return en ? "You're on the latest version" : "已是最新版";
        }
    }

    // ---------------- 触发点 ----------------

    /** 启动时自动检查（MainActivity.onCreate 调）：开关开 + 距上次检查超 30 分钟才查（v1.45.0 节流改版，原 20 小时）。 */
    public static void checkOnStartup(Context c) {
        // 先清陈旧待安装记录（v1.44.0）：纯本地清理、不联网，不受自动检查
        // 开关与节流约束——不清除，设置行的假「已下载好」会一直挂着；
        // 自动检查本身仍按节流走，手动入口本来就不节流。
        clearStalePending(c);
        if (!UpdatePrefs.autoCheck(c)) return;
        if (maybeAutoResume(c)) return; // 上次下载中断的先续下（v1.53.0，条件见该方法）
        if (working) return;
        if (System.currentTimeMillis() - lastCheckMs(c) < STARTUP_THROTTLE_MS) return;
        startCheck(c.getApplicationContext(), false);
    }

    /** 回前台兜底检查（MainActivity.onResume 调，v1.45.0）：实时信号是主路，
     * 这里补信号没到（没登录、断线漏掉）的情况：距上次检查超 15 分钟才查。 */
    public static void checkOnResume(Context c) {
        clearStalePending(c);
        if (!UpdatePrefs.autoCheck(c)) return;
        if (maybeAutoResume(c)) return; // 上次下载中断的先续下（v1.53.0，条件见该方法）
        if (working) return;
        if (System.currentTimeMillis() - lastCheckMs(c) < RESUME_THROTTLE_MS) return;
        startCheck(c.getApplicationContext(), false);
    }

    /** Realtime（重）连成功后的补查（SyncService 的 onJoined 调，v1.45.0）：
     * 断线期间新版信号同样到不了，重连后按回前台同一节流补一次，防连接抖动反复查。 */
    public static void checkOnReconnect(Context c) {
        if (!UpdatePrefs.autoCheck(c)) return;
        if (maybeAutoResume(c)) return; // 上次下载中断的先续下（v1.53.0，条件见该方法）
        if (working) return;
        if (System.currentTimeMillis() - lastCheckMs(c) < RESUME_THROTTLE_MS) return;
        startCheck(c.getApplicationContext(), false);
    }

    /**
     * 新版信号（v1.45.0）：app_release 单行被 bump 到新版本时，由 SupaRealtime
     * 订阅经 SyncService 回调到这里。信号只是「去查一眼」的扳机：查与下都走
     * 既有 doCheck、以 Gitee 清单为准，绝不凭信号里的版本号拼下载地址。
     * 信号不比当前版本新 → 忽略；自动检查开关关着 → 不查不下不弹（用户之后
     * 手动点「检查更新」照常）。信号路不设时间节流（即时是它的本分），防并发
     * 靠 working 标记；doCheck 落的 last_check_ms 戳也让紧随其后的兜底检查跳过。
     */
    public static void onReleaseSignal(Context c, int signalCode) {
        if (signalCode <= currentCode(c)) return;
        if (!UpdatePrefs.autoCheck(c)) return;
        if (working) return;
        startCheck(c.getApplicationContext(), false);
    }

    /** 设置页「检查更新」：手动查；查到新版且网络策略不允许自动下时，也由这次点击直接下。 */
    public static void checkManual(Context c) {
        if (working) return;
        startCheck(c.getApplicationContext(), true);
    }

    /** 设置行在「待安装」态被点：直接走安装（包含无授权时的一次性引导）。 */
    public static void onSettingsRowTapped(Activity a) {
        // 陈旧包先清掉再分流（v1.44.0）：不清，它会永远冒充新版拦住真正的检查
        clearStalePending(a);
        if (pendingReady(a)) {
            launchInstall(a);
        } else {
            checkManual(a);
        }
    }

    private static final long RESUME_ATTEMPT_GAP_MS = 10L * 60 * 1000; // 自动续下两次尝试的最小间隔（v1.53.0）

    /**
     * 上次下载中断后的自动续下（v1.53.0）：全部条件满足才触发——自动检查开着、
     * 状态是失败、待安装版本仍比当前版本新、该版本的分片目录还在（有未下完的
     * 分片）、整包未就绪、当前网络策略允许下载、距上次自动续下尝试已超 10 分钟。
     * 触发后走 startCheck 既有路径：清单以 Gitee 为准，已下好的分片自然跳过、
     * 单片从断点续传，不要求用户手点；10 分钟间隔＋触发即记戳保证不会空转。
     * 触发了返回 true（调用方不再走普通检查）。
     */
    private static boolean maybeAutoResume(Context c) {
        if (!UpdatePrefs.autoCheck(c)) return false;
        if (working) return false;
        if (state(c) != ST_ERROR) return false;
        if (pendingCode(c) <= currentCode(c)) return false;
        String n = pendingName(c);
        if (n.isEmpty()) return false;
        if (pendingReady(c)) return false;
        File dir = new File(updatesDir(c), "shards-" + n);
        if (!dir.isDirectory()) return false;
        if (!downloadAllowed(c)) return false;
        long now = System.currentTimeMillis();
        if (now - sp(c).getLong("dl_resume_last_ms", 0) < RESUME_ATTEMPT_GAP_MS) return false;
        sp(c).edit().putLong("dl_resume_last_ms", now).apply();
        startCheck(c.getApplicationContext(), false);
        return true;
    }

    private static void startCheck(final Context app, final boolean manual) {
        working = true;
        setState(app, ST_CHECKING);
        new Thread(() -> {
            boolean handedOff = false; // 下载已交给前台服务时，working 由服务收尾时清
            try {
                handedOff = doCheck(app, manual);
            } catch (Exception e) {
                fail(app, e);
            } finally {
                if (!handedOff) {
                    working = false;
                    notifyChanged();
                }
            }
        }).start();
    }

    static void fail(Context c, Exception e) {
        String msg = e.getMessage();
        sp(c).edit().putString("last_error", msg == null ? String.valueOf(e) : msg).apply();
        // 已下载好的待安装版本不被一次失败的检查抹掉
        if (pendingReady(c)) {
            setState(c, ST_READY);
        } else {
            setState(c, ST_ERROR);
        }
        ErrorReporter.report(c, Strings.en() ? "App update" : "软件更新", 0,
                ErrorReporter.summarize(e));
    }

    // ---------------- 检查与下载（后台线程） ----------------

    static final class Manifest {
        int versionCode;
        String versionName = "";
        String releaseTag = "";
        long apkSize;
        String apkMd5 = "";
        String notes = ""; // 本版更新说明（v2.18.0 接回：发版时写进清单，弹框顶部用）
        final List<String[]> shards = new ArrayList<>(); // {name, size, md5}

        /** 清单存进状态交给前台服务下载用（v1.53.0）。 */
        String toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("versionCode", versionCode);
                o.put("versionName", versionName);
                o.put("releaseTag", releaseTag);
                o.put("apkSize", apkSize);
                o.put("apkMd5", apkMd5);
                o.put("notes", notes);
                JSONArray sh = new JSONArray();
                for (String[] s : shards) {
                    JSONObject x = new JSONObject();
                    x.put("name", s[0]);
                    x.put("size", Long.parseLong(s[1]));
                    x.put("md5", s[2]);
                    sh.put(x);
                }
                o.put("shards", sh);
                return o.toString();
            } catch (Exception e) {
                return "";
            }
        }

        static Manifest fromJson(JSONObject o) {
            Manifest m = new Manifest();
            m.versionCode = o.optInt("versionCode", 0);
            m.versionName = o.optString("versionName", "");
            m.releaseTag = o.optString("releaseTag", "");
            m.apkSize = o.optLong("apkSize", 0);
            m.apkMd5 = o.optString("apkMd5", "");
            m.notes = o.optString("notes", "");
            JSONArray sh = o.optJSONArray("shards");
            if (sh != null) {
                for (int i = 0; i < sh.length(); i++) {
                    JSONObject s = sh.optJSONObject(i);
                    if (s == null) continue;
                    m.shards.add(new String[]{s.optString("name", ""),
                            String.valueOf(s.optLong("size", 0)), s.optString("md5", "")});
                }
            }
            return m;
        }
    }

    /** 前台服务从状态里取回检查阶段存下的清单（v1.53.0）；没有/坏了返回 null。 */
    static Manifest storedManifest(Context c) {
        String j = sp(c).getString("dl_manifest", "");
        if (j == null || j.isEmpty()) return null;
        try {
            Manifest m = Manifest.fromJson(new JSONObject(j));
            return (m.versionCode > 0 && !m.shards.isEmpty() && !m.releaseTag.isEmpty()) ? m : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 前台服务无活可干时的兜底清标记（v1.53.0）。 */
    static void clearWorking() { working = false; }

    /** 前台服务（UpdateDownloadService）的下载执行体：收尾纪律与检查线程一致（v1.53.0）。 */
    static void runDownload(Context app, Manifest m) {
        try {
            downloadAndAssemble(app, m);
        } catch (Exception e) {
            fail(app, e);
        } finally {
            working = false;
            notifyChanged();
        }
    }

    /** 返回 true 表示下载已交给前台服务（working 标记由服务收尾时清）。 */
    private static boolean doCheck(Context c, boolean manual) throws Exception {
        sp(c).edit().putLong("last_check_ms", System.currentTimeMillis()).apply();
        if (ModelManager.token().isEmpty()) {
            throw new Exception(Strings.en() ? "update source is not configured in this build"
                    : "这个安装包没有配置更新源");
        }
        Manifest m = fetchManifest();
        if (m.versionCode <= currentCode(c)) {
            // 已是最新：若存着更旧的待安装包，清掉状态（不删文件，下次同名会复验）
            if (pendingCode(c) <= currentCode(c)) {
                sp(c).edit().remove("pending_code").remove("pending_name")
                        .remove("pending_notes").remove("prompt_vc")
                        .remove("prompt_count").remove("prompt_last_ms").apply();
                setState(c, ST_NONE);
            } else {
                setState(c, ST_READY);
            }
            return false;
        }
        boolean samePending = pendingCode(c) == m.versionCode && pendingName(c).equals(m.versionName);
        sp(c).edit().putInt("pending_code", m.versionCode)
                .putString("pending_name", m.versionName)
                .putString("pending_notes", m.notes)
                .putLong("pending_size", m.apkSize).apply();
        if (samePending && pendingReady(c)) {
            setState(c, ST_READY);
            return false;
        }
        boolean mayDownload = manual || downloadAllowed(c);
        if (!mayDownload) {
            setState(c, ST_AVAILABLE);
            return false;
        }
        // 要下载：清单存进状态，交给前台服务在后台下（切走/锁屏不被掐断，v1.53.0）；
        // 服务起不来（系统后台启动受限等）才回落当前线程兜底，行为与旧版一致。
        sp(c).edit().putString("dl_manifest", m.toJson()).apply();
        if (UpdateDownloadService.start(c.getApplicationContext())) {
            return true;
        }
        downloadAndAssemble(c, m);
        return false;
    }

    /** 自动下载的网络策略：Wi-Fi 就下；流量只有在用户选了「Wi-Fi 与流量」时才下。 */
    private static boolean downloadAllowed(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm == null ? null : cm.getActiveNetwork();
            NetworkCapabilities cap = n == null || cm == null ? null : cm.getNetworkCapabilities(n);
            if (cap != null && cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return true;
            if (cap != null && cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return true;
        } catch (Exception ignored) { }
        return !UpdatePrefs.wifiOnly(c);
    }

    private static Manifest fetchManifest() throws Exception {
        String text = fetchContentsText(MANIFEST_PATH);
        JSONObject o = new JSONObject(text);
        Manifest m = new Manifest();
        m.versionCode = o.optInt("versionCode", 0);
        m.versionName = o.optString("versionName", "");
        m.releaseTag = o.optString("releaseTag", "");
        m.apkSize = o.optLong("apkSize", 0);
        m.apkMd5 = o.optString("apkMd5", "");
        m.notes = o.optString("notes", "");
        JSONArray sh = o.optJSONArray("shards");
        if (sh != null) {
            for (int i = 0; i < sh.length(); i++) {
                JSONObject s = sh.optJSONObject(i);
                if (s == null) continue;
                m.shards.add(new String[]{s.optString("name", ""),
                        String.valueOf(s.optLong("size", 0)), s.optString("md5", "")});
            }
        }
        if (m.versionCode <= 0 || m.shards.isEmpty() || m.releaseTag.isEmpty()) {
            throw new Exception(Strings.en() ? "the update manifest is incomplete"
                    : "更新清单不完整，暂时下不了");
        }
        return m;
    }

    /** 经 contents API 取一个小文本文件（与 ModelManager 同一条已验证形态）。 */
    private static String fetchContentsText(String path) throws Exception {
        String url = API + "/contents/" + URLEncoder.encode(path, "UTF-8").replace("+", "%20")
                + "?access_token=" + URLEncoder.encode(ModelManager.token(), "UTF-8");
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(15_000);
        con.setReadTimeout(30_000);
        con.setRequestProperty("User-Agent", "KnowDo-Android");
        int code = con.getResponseCode();
        if (code != 200) {
            con.disconnect();
            throw new Exception("HTTP " + code + "（取更新清单）");
        }
        String body = TaskStore.readAll(con.getInputStream());
        con.disconnect();
        JSONObject o = new JSONObject(body);
        String b64 = o.optString("content", "");
        if (b64.isEmpty()) throw new Exception("更新清单响应里没有内容");
        return new String(Base64.decode(b64, Base64.DEFAULT), StandardCharsets.UTF_8);
    }

    static void downloadAndAssemble(Context c, Manifest m) throws Exception {
        setState(c, ST_DOWNLOADING);
        long total = m.apkSize;
        sp(c).edit().putLong("dl_total", total).putLong("dl_done", 0)
                .putInt("dl_shards_total", m.shards.size()).putInt("dl_shards_done", 0).apply();
        notifyChanged();

        // 1) 按 tag 查 release id
        long releaseId = findReleaseId(m.releaseTag);
        // 2) 列附件，对名取 id
        JSONArray files = getJsonArray(API + "/releases/" + releaseId + "/attach_files");
        java.util.Map<String, Long> ids = new java.util.HashMap<>();
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f != null) ids.put(f.optString("name", ""), f.optLong("id", 0));
        }
        // 3) 逐片下载＋校验（已下好且校验过的分片跳过，断点续下）
        File shardDir = new File(updatesDir(c), "shards-" + m.versionName);
        //noinspection ResultOfMethodCallIgnored
        shardDir.mkdirs();
        long done = 0;
        List<File> parts = new ArrayList<>();
        for (String[] s : m.shards) {
            String name = s[0];
            long size = Long.parseLong(s[1]);
            String md5 = s[2];
            Long fid = ids.get(name);
            if (fid == null || fid == 0) {
                throw new Exception((Strings.en() ? "shard missing on the server: " : "服务器上少了分片：") + name);
            }
            File dest = new File(shardDir, name);
            boolean ok = dest.exists() && dest.length() == size
                    && (md5.isEmpty() || md5.equals(ModelManager.md5OfFile(dest)));
            if (!ok) {
                downloadShardWithRetry(c, releaseId, fid, dest, size, done);
                if (!dest.exists() || dest.length() != size) {
                    throw new Exception((Strings.en() ? "shard size mismatch: " : "分片大小不对：") + name);
                }
                if (!md5.isEmpty() && !md5.equals(ModelManager.md5OfFile(dest))) {
                    //noinspection ResultOfMethodCallIgnored
                    dest.delete();
                    throw new Exception((Strings.en() ? "shard check failed: " : "分片校验没过：") + name);
                }
            }
            parts.add(dest);
            done += size;
            sp(c).edit().putLong("dl_done", done).putInt("dl_shards_done", parts.size()).apply();
            notifyChanged();
        }
        // 4) 拼合＋整件校验
        File apk = new File(updatesDir(c), "knowdo-" + m.versionName + ".apk");
        File tmp = new File(updatesDir(c), "knowdo-" + m.versionName + ".apk.tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        byte[] buf = new byte[256 * 1024];
        for (File p : parts) {
            FileInputStream in = new FileInputStream(p);
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
        }
        out.close();
        if (tmp.length() != m.apkSize) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new Exception(Strings.en() ? "assembled size mismatch" : "拼好的安装包大小不对");
        }
        if (!m.apkMd5.isEmpty() && !m.apkMd5.equals(ModelManager.md5OfFile(tmp))) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new Exception(Strings.en() ? "assembled file check failed" : "拼好的安装包校验没过");
        }
        //noinspection ResultOfMethodCallIgnored
        if (apk.exists()) apk.delete();
        if (!tmp.renameTo(apk)) throw new Exception("保存安装包失败");
        sp(c).edit().putLong("pending_size", m.apkSize).apply();
        setState(c, ST_READY);
        // 人在软件里走既有对话框；不在（切走了/锁屏）发通知，点通知回主界面补弹（v1.53.0）
        if (KnowDoApp.resumedActivity() != null) {
            promptInstallIfForeground(c);
        } else {
            notifyDownloadReady(c, m.versionName);
        }
    }

    /** 下载完成且软件不在前台时的一声招呼（v1.53.0）：点通知打开主界面，
     *  onResume 的既有 maybePromptInstall 会接着弹安装框。 */
    static void notifyDownloadReady(Context c, String versionName) {
        try {
            AlertHelper.createChannels(c);
            Intent open = new Intent(c, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, AlertHelper.NOTIF_UPDATE_READY, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            boolean en = Strings.en();
            Notification n = new Notification.Builder(c, AlertHelper.CHANNEL_UPDATE_READY)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(en ? "KnowDo " + versionName + " is downloaded"
                            : "知行 " + versionName + " 已下载好")
                    .setContentText(en ? "Tap to install" : "点这里安装")
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            NotificationManager nm =
                    (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(AlertHelper.NOTIF_UPDATE_READY, n);
        } catch (Exception ignored) { }
    }

    /** 单片下载的瞬时网络失败自动重试（v1.53.0）：只对 IO 类失败（连接重置/超时等）
     *  至多重试 3 次、短退避；每次重试都从已落盘的字节续传。HTTP 错误等非 IO
     *  异常不重试、直接上抛。 */
    private static void downloadShardWithRetry(Context c, long releaseId, long fileId,
                                               File dest, long size, long baseDone) throws Exception {
        int attempt = 0;
        while (true) {
            try {
                downloadShard(c, releaseId, fileId, dest, size, baseDone);
                return;
            } catch (java.io.IOException e) {
                attempt++;
                if (attempt > 3) throw e;
                try {
                    Thread.sleep(1500L * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private static long findReleaseId(String tag) throws Exception {
        try {
            JSONObject o = getJsonObject(API + "/releases/tags/"
                    + URLEncoder.encode(tag, "UTF-8").replace("+", "%20"));
            long id = o.optLong("id", 0);
            if (id > 0) return id;
        } catch (Exception ignored) { }
        JSONArray arr = getJsonArray(API + "/releases?per_page=50");
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && tag.equals(o.optString("tag_name", ""))) {
                long id = o.optLong("id", 0);
                if (id > 0) return id;
            }
        }
        throw new Exception(Strings.en() ? "release not found: " + tag : "找不到这个版本的发行版：" + tag);
    }

    private static JSONObject getJsonObject(String urlNoToken) throws Exception {
        return new JSONObject(getApiText(urlNoToken));
    }

    private static JSONArray getJsonArray(String urlNoToken) throws Exception {
        return new JSONArray(getApiText(urlNoToken));
    }

    private static String getApiText(String urlNoToken) throws Exception {
        String sep = urlNoToken.contains("?") ? "&" : "?";
        String url = urlNoToken + sep + "access_token="
                + URLEncoder.encode(ModelManager.token(), "UTF-8");
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(15_000);
        con.setReadTimeout(30_000);
        con.setRequestProperty("User-Agent", "KnowDo-Android");
        int code = con.getResponseCode();
        if (code != 200) {
            con.disconnect();
            throw new Exception("HTTP " + code);
        }
        String body = TaskStore.readAll(con.getInputStream());
        con.disconnect();
        return body;
    }

    /**
     * 一片附件：经 API /download 端点流式落盘（v1.53.0 起支持分片内断点续传）。
     * 本地已有部分字节（0＜长度＜目标）时带 Range 续下：重定向手动跟随、每一跳
     * 都重新带上 Range（自动跟随会把 Range 弄丢）；服务端回 206 才以 append
     * 续写，回 200 说明不支持续传、整片重下；回 416 多半是本地残片比服务端
     * 对象还长，删掉整片重下一次。baseDone 是此前已完成分片的字节总和，
     * 只用来让进度（dl_done）在单片内也往前走。
     */
    private static void downloadShard(Context c, long releaseId, long fileId, File dest,
                                      long expectedSize, long baseDone) throws Exception {
        boolean restarted416 = false;
        while (true) {
            long have = dest.exists() ? dest.length() : 0;
            if (expectedSize > 0 && have > expectedSize) {
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                have = 0;
            }
            if (expectedSize > 0 && have == expectedSize) return;
            String url = API + "/releases/" + releaseId + "/attach_files/" + fileId + "/download"
                    + "?access_token=" + URLEncoder.encode(ModelManager.token(), "UTF-8");
            HttpURLConnection con = openShard(url, have);
            int code = con.getResponseCode();
            int hops = 0;
            while (code >= 300 && code < 400 && hops < 5) {
                String loc = con.getHeaderField("Location");
                if (loc == null || loc.isEmpty()) break;
                String next = new URL(new URL(url), loc).toString();
                con.disconnect();
                url = next;
                con = openShard(url, have);
                code = con.getResponseCode();
                hops++;
            }
            if (have > 0 && code == 416 && !restarted416) {
                con.disconnect();
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                restarted416 = true;
                continue;
            }
            if (have > 0 && code == 206) {
                copyShardBody(c, con, dest, true, baseDone, have);
            } else if (code == 200) {
                copyShardBody(c, con, dest, false, baseDone, 0);
            } else {
                con.disconnect();
                throw new Exception("HTTP " + code + "（下载分片）");
            }
            return;
        }
    }

    /** 开一条分片连接：不自动跟随重定向（要手动逐跳带 Range），续传时带 Range 头。 */
    private static HttpURLConnection openShard(String url, long have) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(20_000);
        con.setReadTimeout(120_000);
        con.setRequestProperty("User-Agent", "KnowDo-Android");
        con.setInstanceFollowRedirects(false);
        if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
        return con;
    }

    /** 把响应体写进分片文件（append＝续写），每 256KB 更新一次总体进度。 */
    private static void copyShardBody(Context c, HttpURLConnection con, File dest,
                                      boolean append, long baseDone, long have) throws Exception {
        InputStream in = con.getInputStream();
        FileOutputStream out = new FileOutputStream(dest, append);
        byte[] buf = new byte[256 * 1024];
        long copied = 0;
        long nextMark = 256 * 1024;
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            copied += n;
            if (copied >= nextMark) {
                nextMark += 256 * 1024;
                sp(c).edit().putLong("dl_done", baseDone + have + copied).apply();
                notifyChanged();
            }
        }
        out.close();
        in.close();
        con.disconnect();
    }

    // ---------------- 安装 ----------------

    /** 下载完成时若正有前台页面，顺手弹一次「已下载好」对话框（复弹口径见 maybePromptInstall）。 */
    private static void promptInstallIfForeground(final Context c) {
        final Activity a = KnowDoApp.resumedActivity();
        if (a == null) return;
        MAIN.post(() -> maybePromptInstall(a));
    }

    /** 同一版本安装弹框最多主动弹几次（首次计入，v2.18.0 用户亲定）。 */
    private static final int PROMPT_MAX = 3;
    /** 点过「先不装」后，隔多久可再弹（24 小时，v2.18.0 用户亲定）。 */
    private static final long PROMPT_GAP_MS = 24L * 60 * 60 * 1000;
    /** 待安装标记的朱砂红（UI 三基色唯一点缀，本弹框只用在这一处）。 */
    private static final int ACCENT = 0xFFD94B3A;

    /**
     * 有已下载好的新版时弹安装提示框（安装／先不装）。MainActivity.onResume
     * 也调它：下载在后台完成、人当时不在软件里时，回主界面补弹。
     * 复弹口径（v2.18.0，用户亲定，取代旧 prompted_vc 每版只弹一次）：
     * 首次下完弹一次；点「先不装」后隔 24 小时可再弹；同一版本最多弹
     * {@link #PROMPT_MAX} 次（首次计入），满了不再主动弹——设置页更新行
     * 常驻入口照旧可手动装。计数（prompt_vc/prompt_count/prompt_last_ms）
     * 只存本地：这是弹窗节律、不是用户设置，不上云；待装版本一变计数重置。
     */
    public static void maybePromptInstall(final Activity a) {
        if (a.isFinishing()) return;
        clearStalePending(a); // 陈旧包不弹窗（v1.44.0），顺手清掉记录
        if (!pendingReady(a)) return;
        int vc = pendingCode(a);
        SharedPreferences p = sp(a);
        int count = p.getInt("prompt_vc", 0) == vc ? p.getInt("prompt_count", 0) : 0;
        if (count >= PROMPT_MAX) return;
        long now = System.currentTimeMillis();
        if (count > 0 && now - p.getLong("prompt_last_ms", 0) < PROMPT_GAP_MS) return;
        p.edit().putInt("prompt_vc", vc).putInt("prompt_count", count + 1)
                .putLong("prompt_last_ms", now).apply();
        final boolean en = Strings.en();
        android.widget.TextView tv = new android.widget.TextView(a);
        float d = a.getResources().getDisplayMetrics().density;
        int padX = (int) (22 * d), padY = (int) (14 * d);
        tv.setPadding(padX, padY, padX, padY);
        tv.setTextSize(15);
        tv.setText(buildInstallPromptText(a), android.widget.TextView.BufferType.SPANNABLE);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(tv);
        new AlertDialog.Builder(a)
                .setTitle(en ? "New version downloaded" : "新版已下载好")
                .setView(sv)
                .setPositiveButton(en ? "Install" : "安装", (dg, w) -> launchInstall(a))
                .setNegativeButton(en ? "Later" : "稍后", null)
                .show();
    }

    /**
     * 安装弹框正文（v2.18.0）：版本对照行（高亮）→ 待装版更新说明 →
     * 过去 5 版更新日志。自上而下：
     * - 对照行整行加粗：「当前 v{现版}（当前版本）→ 待安装 v{新版}（待安装）」，
     *   朱砂红只落在「待安装」标记这一处；
     * - 待装版内容来自清单 notes（随待装记录落盘，下完没网也能显示）；
     *   notes 为空时退化为一句话，只点明待装版本号；
     * - 过去 5 版复用 Changelog 数据（包内最近 5 条，渲染与 WhatsNew 同路数），
     *   当前版那条在版本行后带「（当前版本）」记号。连同待装版共 6 个版本块。
     */
    private static CharSequence buildInstallPromptText(Activity a) {
        final boolean en = Strings.en();
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        String cur = currentName(a);
        String nw = pendingName(a);
        // 1) 版本对照行
        String curSeg = (en ? "Current v" : "当前 v") + cur
                + (en ? " (" : "（") + Strings.updateCurrentTag() + (en ? ")" : "）");
        String arrow = " → ";
        String pendSeg = (en ? "To install v" : "待安装 v") + nw
                + (en ? " (" : "（") + Strings.updatePendingTag() + (en ? ")" : "）");
        int lineStart = sb.length();
        sb.append(curSeg).append(arrow);
        int tagStart = sb.length() + pendSeg.indexOf(en ? "(" : "（");
        sb.append(pendSeg).append("\n\n");
        sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                lineStart, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.ForegroundColorSpan(ACCENT),
                tagStart, tagStart + (en ? "(to install)" : "（待安装）").length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        // 2) 待装版更新说明（notes 为空时退化为一句话）
        boldLine(sb, Strings.updateWhatsIn());
        String notes = pendingNotes(a);
        if (notes != null && !notes.trim().isEmpty()) {
            sb.append(notes.trim()).append("\n");
        } else {
            sb.append(en ? "KnowDo " + nw + " is ready to install. "
                            + "Installing keeps all your data"
                    : "知行 " + nw + " 已经下载好，点「安装」就会跳到系统安装确认。"
                    + "覆盖安装，你的数据都还在").append("\n");
        }
        // 3) 过去 5 版（Changelog 最近 5 条，当前版带记号）
        sb.append("\n");
        boldLine(sb, Strings.updatePastTitle());
        java.util.List<Changelog.Entry> entries = Changelog.entries();
        int n = Math.min(5, entries.size());
        for (int i = 0; i < n; i++) {
            Changelog.Entry e = entries.get(i);
            if (i > 0) sb.append("\n");
            int start = sb.length();
            sb.append(e.version).append(" · ").append(e.date);
            if (e.version.equals("v" + cur)) {
                sb.append(en ? " (current version)" : "（当前版本）");
            }
            sb.append("\n");
            sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    start, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.RelativeSizeSpan(1.12f),
                    start, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            for (Changelog.Group g : e.groups) {
                boldLine(sb, g.cat + (en ? "" : "："));
                for (String item : g.items) sb.append("• ").append(item).append("\n");
            }
            if (e.why != null) {
                boldLine(sb, en ? "Why: " : "为什么：");
                sb.append(e.why).append("\n");
            }
            if (e.tryIt != null) {
                boldLine(sb, en ? "Try it: " : "怎么试：");
                sb.append(e.tryIt).append("\n");
            }
        }
        return sb;
    }

    private static void boldLine(android.text.SpannableStringBuilder sb, String text) {
        int start = sb.length();
        sb.append(text);
        sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                start, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /**
     * 拉起系统安装：先查「安装未知应用」授权——没授权时给一次性引导（去系统设置
     * 为知行打开），授权回来后用户在设置页更新行点一下即装。有授权时经
     * FileProvider 分享 APK 拉起系统安装框，用户亲手点「安装」（安卓硬规矩，
     * 普通应用不能静默安装）。
     */
    public static void launchInstall(final Activity a) {
        final boolean en = Strings.en();
        // 真要装了，把「已下载好」通知撤掉，免得装完还挂在通知栏（v1.53.0）
        try {
            NotificationManager nm =
                    (NotificationManager) a.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(AlertHelper.NOTIF_UPDATE_READY);
        } catch (Exception ignored) { }
        File apk = pendingApk(a);
        if (!pendingReady(a) || apk == null) {
            Toast.makeText(a, en ? "The new version isn't downloaded yet"
                    : "新版还没下载好", Toast.LENGTH_LONG).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a)
                    .setTitle(en ? "One permission needed" : "需要一个授权")
                    .setMessage(en ? "To install updates it downloads itself, KnowDo needs "
                                    + "\"Install unknown apps\" allowed once. Tap below, turn it on "
                                    + "for KnowDo, then come back and tap Install again."
                            : "知行自己下载的新版要装上，需要先给它一次「安装未知应用」的许可。"
                            + "点下面去系统设置里为知行打开，回来再点一次安装就行，只用授权这一次")
                    .setPositiveButton(en ? "Open settings" : "去授权", (d, w) -> {
                        try {
                            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + a.getPackageName()));
                            a.startActivity(i);
                        } catch (Exception e) {
                            Toast.makeText(a, en ? "Couldn't open that settings page"
                                    : "那个设置页没打开，去系统设置里手动找一下", Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton(en ? "Later" : "稍后", null)
                    .show();
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".fileprovider", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, en ? "Couldn't start the installer"
                    : "安装框没拉起来，去设置页再点一次", Toast.LENGTH_LONG).show();
            ErrorReporter.report(a, en ? "App update install" : "软件更新安装", 0,
                    ErrorReporter.summarize(e));
        }
    }
}
