package com.ti.tasktimer;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 浏览器眼下开的是哪个网站：用无障碍读地址栏，给工作环境的「手机网页」名单用。
 * 只在本机比对，网址不存盘、不上传、不进日志。
 *
 * 地址栏读不到（往下滑收起来了、切标签页）时沿用上一次读到的。正在地址栏里打字不算换了网站。
 * 不认得的浏览器一律按「没开名单里的网页」算。
 */
final class BrowserSite {

    enum State { LISTED, TYPING, OTHER }

    /** 点强制页上的网址按钮后，浏览器切过去要一会儿，这段时间先放行。 */
    private static final long OPENING_MS = 3_000L;

    /** 认得地址栏的浏览器：包名 → 地址栏控件名。 */
    private static final Map<String, String> BARS = new LinkedHashMap<>();

    static {
        BARS.put("com.android.chrome", "url_bar");
        BARS.put("com.chrome.beta", "url_bar");
        BARS.put("com.chrome.dev", "url_bar");
        BARS.put("com.microsoft.emmx", "url_bar");
        BARS.put("com.brave.browser", "url_bar");
        BARS.put("com.vivaldi.browser", "url_bar");
        BARS.put("com.kiwibrowser.browser", "url_bar");
        BARS.put("com.sec.android.app.sbrowser", "location_bar_edit_text");
        BARS.put("org.mozilla.firefox", "mozac_browser_toolbar_url_view");
        BARS.put("com.opera.browser", "url_field");
    }

    private static final Map<String, String> LAST = new ConcurrentHashMap<>();
    private static volatile String openingPkg = "";
    private static volatile long openingUntil;

    private BrowserSite() {}

    // ---------------- 纯函数（可单测） ----------------

    static boolean known(String pkg) {
        return pkg != null && BARS.containsKey(pkg);
    }

    /**
     * 地址栏文字或用户填的网址里的域名：小写，去掉协议、www.、端口和路径。
     * 不是网址（搜索词、提示语）回空串。
     */
    static String hostOf(String text) {
        if (text == null) return "";
        String s = text.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || s.indexOf(' ') >= 0) return "";
        int scheme = s.indexOf("://");
        if (scheme >= 0) {
            String p = s.substring(0, scheme);
            if (!p.equals("http") && !p.equals("https")) return "";
            s = s.substring(scheme + 3);
        }
        for (char cut : new char[]{'/', '?', '#'}) {
            int i = s.indexOf(cut);
            if (i >= 0) s = s.substring(0, i);
        }
        // 「好网站@别的网站」开的是后面那个
        s = s.substring(s.lastIndexOf('@') + 1);
        int port = s.indexOf(':');
        if (port >= 0) s = s.substring(0, port);
        if (s.startsWith("www.")) s = s.substring(4);
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        if (s.indexOf('.') <= 0 || s.indexOf('|') >= 0) return "";
        return s;
    }

    /** 名单里有这个域名，或它的上一级（名单写 zhihu.com，zhuanlan.zhihu.com 也算）。 */
    static boolean covers(Set<String> sites, String host) {
        if (sites == null || host == null || host.isEmpty()) return false;
        for (String s : sites) {
            if (host.equals(s) || host.endsWith("." + s)) return true;
        }
        return false;
    }

    // ---------------- 读地址栏 ----------------

    /** 上一次读到的域名；没读到过或不是网页回空串。 */
    static String host(String pkg) {
        String h = pkg == null ? null : LAST.get(pkg);
        return h == null ? "" : h;
    }

    /** 这个浏览器眼下开的网页在不在名单里。 */
    static State state(String pkg, Set<String> sites) {
        return state(pkg, null, sites);
    }

    /** @param root 这个浏览器窗口的根节点；没有传 null，自己去找 */
    static State state(String pkg, AccessibilityNodeInfo root, Set<String> sites) {
        if (!known(pkg) || sites == null || sites.isEmpty()) return State.OTHER;
        if (pkg.equals(openingPkg) && SystemClock.elapsedRealtime() < openingUntil) return State.LISTED;
        try {
            if (root == null) root = rootOf(pkg);
            if (root != null) {
                AccessibilityNodeInfo bar = first(root, pkg + ":id/" + BARS.get(pkg));
                if (bar != null) {
                    if (bar.isFocused()) return State.TYPING;
                    CharSequence t = bar.getText();
                    LAST.put(pkg, hostOf(t == null ? null : t.toString()));
                } else if (first(root, pkg + ":id/search_box_text") != null) {
                    LAST.put(pkg, ""); // 新标签页：没开任何网页
                }
            }
        } catch (Exception e) {
            android.util.Log.w("BrowserSite", "read address bar failed", e);
        }
        return covers(sites, host(pkg)) ? State.LISTED : State.OTHER;
    }

    private static AccessibilityNodeInfo first(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByViewId(id);
        if (found == null) return null;
        for (AccessibilityNodeInfo n : found) {
            if (n != null && n.isVisibleToUser()) return n;
        }
        return null;
    }

    private static AccessibilityNodeInfo rootOf(String pkg) {
        AccessibilityService svc = KnowDoAccessibilityService.get();
        if (svc == null) return null;
        for (AccessibilityWindowInfo w : svc.getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root != null && root.getPackageName() != null
                    && pkg.equals(root.getPackageName().toString())) return root;
        }
        return null;
    }

    // ---------------- 打开网页 ----------------

    /** 用哪个浏览器开：默认浏览器认得就用它，否则用装着的第一个认得的；一个都没有回 null。 */
    static String opener(Context c) {
        PackageManager pm = c.getPackageManager();
        try {
            ComponentName def = new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"))
                    .resolveActivity(pm);
            if (def != null && known(def.getPackageName())) return def.getPackageName();
        } catch (Exception e) {
            android.util.Log.w("BrowserSite", "find default browser failed", e);
        }
        for (String pkg : BARS.keySet()) {
            if (pm.getLaunchIntentForPackage(pkg) != null) return pkg;
        }
        return null;
    }

    static void open(Context c, String pkg, String site) {
        openingPkg = pkg;
        openingUntil = SystemClock.elapsedRealtime() + OPENING_MS;
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://" + site))
                    .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            android.util.Log.w("BrowserSite", "open site failed", e);
        }
    }
}
