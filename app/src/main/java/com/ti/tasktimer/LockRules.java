package com.ti.tasktimer;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * 锁屏时「哪个前台不盖」的规则（纯 Java，可在 JVM 上单测）：
 * 手机桌面、默认电话、系统电话与时钟、用户白名单、微信聊天与通话。
 */
final class LockRules {

    private LockRules() {}

    /**
     * @param wechatCls   微信最近一个页面类名（不在微信时忽略）
     * @param homes       桌面包名
     * @param dialer      默认电话应用包名，没有传 null
     * @param userAllowed 软件分类里归「放行」
     */
    static boolean passes(String pkg, String wechatCls, Set<String> homes, String dialer,
                          boolean userAllowed) {
        if (pkg == null) return false;
        if (userAllowed || pkg.equals(dialer) || (homes != null && homes.contains(pkg))) return true;
        return BedtimeRules.allowed(pkg, wechatCls);
    }

    /**
     * 任务强制模式下哪个前台不盖：不认微信聊天和放行分类，只认这个任务环境里的软件。
     * 桌面也盖，盖屏上列着能用的软件。
     */
    static boolean passesForced(String pkg, String self, Set<String> apps, Set<String> always) {
        if (pkg == null) return false;
        return pkg.equals(self) || apps.contains(pkg) || always.contains(pkg)
                || BedtimeRules.isPhonePkg(pkg) || BedtimeRules.isClockPkg(pkg);
    }

    /**
     * 这个页面是不是微信、WhatsApp、Messenger、Signal 的通话页（来电、通话中）。只认通话页本身，
     * 聊天页、首页都不算，接电话不能顺便进聊天。
     */
    static boolean isCallScreen(String pkg, String cls) {
        if (pkg == null || cls == null) return false;
        String c = cls.toLowerCase();
        if ("com.tencent.mm".equals(pkg)) return c.contains("voip") || c.contains("multitalk");
        if ("com.whatsapp".equals(pkg) || "com.whatsapp.w4b".equals(pkg)) return c.contains("voip");
        if ("com.facebook.orca".equals(pkg)) return c.contains(".rtc.") || c.contains("incall");
        if ("org.thoughtcrime.securesms".equals(pkg)) return c.contains("webrtc") || c.contains("callactivity");
        return false;
    }

    /**
     * 哪些包算桌面：有默认桌面就只认它；没选默认（系统回的是选择器 "android"）才认全部候选。
     * 系统设置也登记了一个兜底桌面（FallbackHome），不能算，不然锁屏时能进设置把知行关掉。
     */
    static Set<String> homes(String defaultHome, Collection<String> candidates) {
        if (usableHome(defaultHome)) return Collections.singleton(defaultHome);
        Set<String> out = new HashSet<>();
        if (candidates != null) {
            for (String p : candidates) if (usableHome(p)) out.add(p);
        }
        return out;
    }

    private static boolean usableHome(String p) {
        return p != null && !"android".equals(p) && !"com.android.settings".equals(p);
    }
}
