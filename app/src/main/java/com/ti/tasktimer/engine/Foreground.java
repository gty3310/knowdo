package com.ti.tasktimer.engine;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 感知层（P3 最小子集）：前台是哪个软件、每个软件最近一个「像页面」的窗口类名。
 * 心法共用一份，不再各自记。只记包名和类名，不读屏幕内容。
 *
 * 喂数据：无障碍窗口事件（onWindow）和巡查时读到的活动窗口包名（onRoot）。
 * 被忽略的包（知行自己、系统界面、输入法——输入法弹出不算换了软件）由 setIgnore 设。
 * 读写都很轻，可在任意线程调。
 */
public final class Foreground {

    public interface Ignore { boolean ignore(String pkg); }

    /** 前台换了软件（已去重：同一软件连续的窗口事件不再通知）。在喂数据的线程上调，实现要轻。 */
    public interface Change { void onChange(String from, String to, long now); }

    private volatile String pkg;
    private volatile long changedAt;
    private final Map<String, String> screenCls = new ConcurrentHashMap<>();
    private volatile Ignore ignore = p -> false;
    private volatile Change change;

    public void setIgnore(Ignore i) { if (i != null) ignore = i; }

    public void setOnChange(Change c) { change = c; }

    /** 窗口切换事件。返回 false＝被忽略（不改前台）。 */
    public boolean onWindow(String p, String cls, long now) {
        if (p == null || ignore.ignore(p)) return false;
        set(p, now);
        if (looksLikeScreen(cls)) screenCls.put(p, cls);
        return true;
    }

    /** 巡查读到的活动窗口包名（没有类名）。 */
    public void onRoot(String p, long now) {
        if (p == null || ignore.ignore(p)) return;
        set(p, now);
    }

    private synchronized void set(String p, long now) {
        String from = pkg;
        if (p.equals(from)) return;
        changedAt = now;
        pkg = p;
        Change c = change;
        if (c != null) c.onChange(from, p, now);
    }

    public String pkg() { return pkg; }

    /** 前台换到现在这个软件的时刻（epoch ms）。 */
    public long changedAt() { return changedAt; }

    /** 这个软件最近一个「像页面」的类名（对话框、View 不算）；没有回 null。 */
    public String screenClass(String p) { return p == null ? null : screenCls.get(p); }

    /** 类名像不像一个页面：以 UI 结尾或含 Activity。对话框/普通 View 不改变「在哪一页」的判断。 */
    public static boolean looksLikeScreen(String cls) {
        if (cls == null) return false;
        String c = cls.toLowerCase();
        return c.endsWith("ui") || c.contains("activity");
    }
}
