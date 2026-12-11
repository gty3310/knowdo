package com.ti.tasktimer;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 包名判断的小工具（无障碍心法共用）：是不是输入法、是不是系统预装应用。结果按包名缓存。
 * 只看包名与系统给的应用标志，不读任何屏幕内容。
 */
final class SysPkgs {

    private static Set<String> imes;
    private static long imesAt;
    private static final long IME_TTL_MS = 10 * 60 * 1000L;
    private static final Map<String, Boolean> system = new HashMap<>();

    private SysPkgs() {}

    /** 输入法弹出时前台事件会报输入法的包名，这不算「离开当前 App」。 */
    static boolean isIme(Context c, String pkg) {
        if (pkg == null) return false;
        if (pkg.contains("inputmethod") || pkg.contains(".ime") || pkg.contains("keyboard")
                || pkg.contains("honeyboard") || pkg.startsWith("com.baidu.input")) return true;
        long now = System.currentTimeMillis();
        if (imes == null || now - imesAt > IME_TTL_MS) {
            Set<String> s = new HashSet<>();
            try {
                InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) for (InputMethodInfo i : imm.getInputMethodList()) s.add(i.getPackageName());
            } catch (Exception e) {
                android.util.Log.w("SysPkgs", "list input methods failed", e);
            }
            imes = s;
            imesAt = now;
        }
        return imes.contains(pkg);
    }

    /** 系统预装（含更新过的预装）应用。第三方应用无法冒充。 */
    static boolean isSystemApp(Context c, String pkg) {
        if (pkg == null) return false;
        Boolean v = system.get(pkg);
        if (v != null) return v;
        boolean r = false;
        try {
            ApplicationInfo ai = c.getPackageManager().getApplicationInfo(pkg, 0);
            r = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } catch (Exception e) {
            android.util.Log.w("SysPkgs", "app info failed: " + pkg, e);
        }
        system.put(pkg, r);
        return r;
    }
}
