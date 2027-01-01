package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 工作环境（用户 2027-01-01 定）：任务上原有的「情景」标签，配上一份软件名单
 * 就是一个工作环境。做带这个标签的任务时，名单里的软件打开不拦，只看里面
 * 在做什么／聊什么（屏幕内容照查）。没配软件的情景还是普通标签。
 *
 * 和「必要工具」（{@link GuardWhitelist}，永远不看）是两回事。先后：必要工具 ＞
 * 任务自己的黑名单 ＞ 工作环境 ＞ 照旧。
 *
 * 存在 screenguard：envapp_环境名|包名（一个软件一个键，跟账号走时两台手机
 * 各加一个不互相盖掉）、envuse_环境名（一句说明：做什么、要注意什么，可不填，判内容时一起带上）。
 *
 * 一个环境两边共用名字，下面分四类（用户 2027-01-01 定）：手机软件 envapp_、手机网页
 * envweb_环境名|域名（{@link BrowserSite}）、电脑软件 envmac_环境名|bundleId、电脑网页
 * envmacweb_环境名|域名。macapp_bundleId＝软件名，是 Mac 端传上来的已装清单，手机上挑
 * 电脑软件时用。手机只照手机那两类放行。
 * 锁定中只许移除软件，不许添加、不许改说明、不许给任务换上带名单的环境。
 */
final class WorkEnv {
    private static final String PREF = "screenguard";
    static final String PREFIX_APP = "envapp_";
    static final String PREFIX_USE = "envuse_";
    static final String PREFIX_WEB = "envweb_";
    static final String PREFIX_MAC = "envmac_";
    static final String PREFIX_MACWEB = "envmacweb_";
    static final String PREFIX_MACAPP = "macapp_";

    private WorkEnv() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ---------------- 纯函数（可单测） ----------------

    /** 整份偏好里挑出：环境名 → 名单里的包名。 */
    static Map<String, Set<String>> appsIn(Map<String, ?> all) {
        return itemsIn(all, PREFIX_APP);
    }

    /** 某一类名单：环境名 → 名单里的项（包名、域名或 bundleId）。 */
    static Map<String, Set<String>> itemsIn(Map<String, ?> all, String prefix) {
        Map<String, Set<String>> out = new TreeMap<>();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            if (!k.startsWith(prefix) || !Boolean.TRUE.equals(e.getValue())) continue;
            int cut = k.lastIndexOf('|');
            if (cut <= prefix.length() || cut == k.length() - 1) continue;
            String name = k.substring(prefix.length(), cut);
            Set<String> s = out.get(name);
            if (s == null) {
                s = new TreeSet<>();
                out.put(name, s);
            }
            s.add(k.substring(cut + 1));
        }
        return out;
    }

    /** 四类里有任何一类配了东西的环境名。 */
    static Set<String> namesIn(Map<String, ?> all) {
        Set<String> out = new TreeSet<>();
        for (String prefix : new String[]{PREFIX_APP, PREFIX_WEB, PREFIX_MAC, PREFIX_MACWEB}) {
            out.addAll(itemsIn(all, prefix).keySet());
        }
        return out;
    }

    /** 一个环境里 {软件数, 网页数}，手机电脑加在一起。 */
    static int[] countsIn(Map<String, ?> all, String name) {
        return new int[]{
                size(itemsIn(all, PREFIX_APP), name) + size(itemsIn(all, PREFIX_MAC), name),
                size(itemsIn(all, PREFIX_WEB), name) + size(itemsIn(all, PREFIX_MACWEB), name)};
    }

    private static int size(Map<String, Set<String>> envs, String name) {
        Set<String> s = envs.get(name);
        return s == null ? 0 : s.size();
    }

    /** Mac 端传上来的已装软件：bundleId → 软件名。 */
    static Map<String, String> macAppsIn(Map<String, ?> all) {
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            if (k.startsWith(PREFIX_MACAPP) && k.length() > PREFIX_MACAPP.length()
                    && e.getValue() instanceof String) {
                out.put(k.substring(PREFIX_MACAPP.length()), (String) e.getValue());
            }
        }
        return out;
    }

    /** 任务的情景里，哪些环境的名单含这个软件。 */
    static List<String> matching(Map<String, Set<String>> envs, List<String> scenarios, String pkg) {
        List<String> out = new ArrayList<>();
        if (scenarios == null || pkg == null) return out;
        for (String s : scenarios) {
            Set<String> apps = envs.get(s);
            if (apps != null && apps.contains(pkg)) out.add(s);
        }
        return out;
    }

    /** 锁定中改任务的情景：带名单的新环境不许加上去，其余照改。 */
    static List<String> keepUnderLock(Set<String> envNames, List<String> before, List<String> wanted) {
        List<String> out = new ArrayList<>();
        for (String s : wanted) {
            if (before.contains(s) || !envNames.contains(s)) out.add(s);
        }
        return out;
    }

    // ---------------- 读写 ----------------

    static Map<String, Set<String>> all(Context c) {
        return appsIn(prefs(c).getAll());
    }

    static Set<String> appsOf(Context c, String name) {
        return itemsOf(c, PREFIX_APP, name);
    }

    static Set<String> itemsOf(Context c, String prefix, String name) {
        Set<String> s = itemsIn(prefs(c).getAll(), prefix).get(name);
        return s == null ? new TreeSet<String>() : s;
    }

    static Set<String> names(Context c) {
        return namesIn(prefs(c).getAll());
    }

    static int[] counts(Context c, String name) {
        return countsIn(prefs(c).getAll(), name);
    }

    static Map<String, String> macApps(Context c) {
        return macAppsIn(prefs(c).getAll());
    }

    /** 手机网页名单：环境名 → 域名。 */
    static Map<String, Set<String>> sites(Context c) {
        return itemsIn(prefs(c).getAll(), PREFIX_WEB);
    }

    /** 任务所在各环境的手机网页合起来。 */
    static Set<String> sitesFor(Context c, TaskItem task) {
        return task == null ? new TreeSet<String>() : ForceMode.allowed(sites(c), task.scenarios);
    }

    /** 前台是浏览器、眼下开的网页在这个任务环境的网页名单里（正在地址栏打字也算）。 */
    private static boolean siteOpen(Context c, TaskItem task, String pkg) {
        if (!BrowserSite.known(pkg)) return false;
        Set<String> sites = sitesFor(c, task);
        return !sites.isEmpty() && BrowserSite.state(pkg, sites) != BrowserSite.State.OTHER;
    }

    /** 这个软件（或浏览器眼下开的网页）在这个任务的工作环境里吗。 */
    static boolean contains(Context c, TaskItem task, String pkg) {
        return task != null && (!matching(all(c), task.scenarios, pkg).isEmpty()
                || siteOpen(c, task, pkg));
    }

    /** 打开这个软件要不要放行（不弹问询）：在环境里，且任务没有亲手把它拉黑。 */
    static boolean allowsOpening(Context c, TaskItem task, String pkg) {
        if (!contains(c, task, pkg)) return false;
        return !("block".equals(task.focusMode) && task.blockedApps.contains(pkg));
    }

    /** 判内容时带上的一段话：软件所在环境的名字和用户写的那句说明。 */
    static String purpose(Context c, TaskItem task, String pkg) {
        StringBuilder sb = new StringBuilder();
        List<String> names = matching(all(c), task.scenarios, pkg);
        String what = "软件";
        if (names.isEmpty() && BrowserSite.known(pkg)) {
            what = "网页";
            String host = BrowserSite.host(pkg);
            Map<String, Set<String>> sites = sites(c);
            if (task.scenarios != null) {
                for (String s : task.scenarios) {
                    if (BrowserSite.covers(sites.get(s), host)) names.add(s);
                }
            }
        }
        for (String name : names) {
            String use = use(c, name);
            sb.append("这个").append(what).append("属于工作环境「").append(name).append("」，");
            if (use.isEmpty()) sb.append("在里面做跟这个环境有关的事算正事");
            else sb.append("用户对这个环境的说明（什么算正事、要注意什么）：").append(use);
            sb.append('\n');
        }
        return sb.toString();
    }

    static String use(Context c, String name) {
        Object v = prefs(c).getAll().get(PREFIX_USE + name);
        return v instanceof String ? (String) v : "";
    }

    /** 改说明；锁定中不改（写一句「什么都行」等于放开），回 false。 */
    static boolean setUse(Context c, String name, String text) {
        String t = text == null ? "" : text.trim();
        if (t.equals(use(c, name))) return true;
        if (GuardWhitelist.locked(c)) return false;
        if (t.isEmpty()) prefs(c).edit().remove(PREFIX_USE + name).apply();
        else prefs(c).edit().putString(PREFIX_USE + name, t).apply();
        return true;
    }

    /** 往环境里加手机软件；锁定中不加，回 false。 */
    static boolean add(Context c, String name, String pkg) {
        return add(c, PREFIX_APP, name, pkg);
    }

    /** 往环境的某一类名单里加一项；锁定中不加，回 false。 */
    static boolean add(Context c, String prefix, String name, String item) {
        if (name == null || name.isEmpty() || item == null || item.isEmpty()
                || GuardWhitelist.locked(c)) return false;
        prefs(c).edit().putBoolean(prefix + name + "|" + item, true).apply();
        return true;
    }

    static void remove(Context c, String name, String pkg) {
        remove(c, PREFIX_APP, name, pkg);
    }

    static void remove(Context c, String prefix, String name, String item) {
        prefs(c).edit().remove(prefix + name + "|" + item).apply();
    }

    /** 任务编辑里保存情景时过一道锁：挡下的回一句提示，没挡回原样。 */
    static List<String> checkedScenarios(Context c, List<String> before, List<String> wanted) {
        if (!GuardWhitelist.locked(c)) return wanted;
        List<String> kept = keepUnderLock(names(c), before, wanted);
        if (kept.size() != wanted.size()) {
            android.widget.Toast.makeText(c, Strings.workEnvLocked(),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
        return kept;
    }

    /** 多选情景时的显示文字：配了名单的标上个数。返回顺序与 names 一致。 */
    static String[] labels(Context c, List<String> names) {
        Map<String, ?> all = prefs(c).getAll();
        String[] out = new String[names.size()];
        for (int i = 0; i < out.length; i++) {
            int[] n = countsIn(all, names.get(i));
            out[i] = ForceMode.TAG.equals(names.get(i)) ? Strings.forceOption()
                    : names.get(i) + Strings.workEnvCounts(n[0], n[1]);
        }
        return out;
    }
}
