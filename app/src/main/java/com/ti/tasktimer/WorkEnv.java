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
 * 锁定中只许移除软件，不许添加、不许改说明、不许给任务换上带名单的环境。
 */
final class WorkEnv {
    private static final String PREF = "screenguard";
    static final String PREFIX_APP = "envapp_";
    static final String PREFIX_USE = "envuse_";

    private WorkEnv() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ---------------- 纯函数（可单测） ----------------

    /** 整份偏好里挑出：环境名 → 名单里的包名。 */
    static Map<String, Set<String>> appsIn(Map<String, ?> all) {
        Map<String, Set<String>> out = new TreeMap<>();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            if (!k.startsWith(PREFIX_APP) || !Boolean.TRUE.equals(e.getValue())) continue;
            int cut = k.lastIndexOf('|');
            if (cut <= PREFIX_APP.length() || cut == k.length() - 1) continue;
            String name = k.substring(PREFIX_APP.length(), cut);
            Set<String> s = out.get(name);
            if (s == null) {
                s = new TreeSet<>();
                out.put(name, s);
            }
            s.add(k.substring(cut + 1));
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
        Set<String> s = all(c).get(name);
        return s == null ? new TreeSet<String>() : s;
    }

    /** 这个软件在这个任务的工作环境里吗。 */
    static boolean contains(Context c, TaskItem task, String pkg) {
        return task != null && !matching(all(c), task.scenarios, pkg).isEmpty();
    }

    /** 打开这个软件要不要放行（不弹问询）：在环境里，且任务没有亲手把它拉黑。 */
    static boolean allowsOpening(Context c, TaskItem task, String pkg) {
        if (!contains(c, task, pkg)) return false;
        return !("block".equals(task.focusMode) && task.blockedApps.contains(pkg));
    }

    /** 判内容时带上的一段话：软件所在环境的名字和用户写的那句说明。 */
    static String purpose(Context c, TaskItem task, String pkg) {
        StringBuilder sb = new StringBuilder();
        for (String name : matching(all(c), task.scenarios, pkg)) {
            String use = use(c, name);
            sb.append("这个软件属于工作环境「").append(name).append("」，");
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

    /** 往环境里加软件；锁定中不加，回 false。 */
    static boolean add(Context c, String name, String pkg) {
        if (name == null || name.isEmpty() || pkg == null || pkg.isEmpty()
                || GuardWhitelist.locked(c)) return false;
        prefs(c).edit().putBoolean(PREFIX_APP + name + "|" + pkg, true).apply();
        return true;
    }

    static void remove(Context c, String name, String pkg) {
        prefs(c).edit().remove(PREFIX_APP + name + "|" + pkg).apply();
    }

    /** 任务编辑里保存情景时过一道锁：挡下的回一句提示，没挡回原样。 */
    static List<String> checkedScenarios(Context c, List<String> before, List<String> wanted) {
        if (!GuardWhitelist.locked(c)) return wanted;
        List<String> kept = keepUnderLock(all(c).keySet(), before, wanted);
        if (kept.size() != wanted.size()) {
            android.widget.Toast.makeText(c, Strings.workEnvLocked(),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
        return kept;
    }

    /** 多选情景时的显示文字：配了软件的标上个数。返回顺序与 names 一致。 */
    static String[] labels(Context c, List<String> names) {
        Map<String, Set<String>> envs = all(c);
        String[] out = new String[names.size()];
        for (int i = 0; i < out.length; i++) {
            Set<String> apps = envs.get(names.get(i));
            out[i] = ForceMode.TAG.equals(names.get(i)) ? Strings.forceOption()
                    : apps == null ? names.get(i)
                    : names.get(i) + Strings.workEnvAppCount(apps.size());
        }
        return out;
    }
}
