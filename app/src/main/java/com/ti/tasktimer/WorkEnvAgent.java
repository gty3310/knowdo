package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工作环境页给底部 AI 聊天框登记的东西（{@link PageAgent}）。动作里只调 {@link WorkEnv}
 * 那几个方法——和手点勾选走的是同一条路，锁和跟账号走都在里面。
 */
final class WorkEnvAgent implements PageAgent.Page {

    /** 页面那一边。 */
    interface Host {
        /** 打开着的环境；在列表上回 null。 */
        String env();

        int tab();

        /** 写之前：把「一句话」框里刚打的字先存下。 */
        void beforeWrite();

        /** 写完：翻到这个环境的这一页重画。 */
        void show(String env, int tab);
    }

    /** 给 AI 编了号的一个软件。 */
    private static final class App {
        final String id, label;
        final boolean mac;

        App(String id, String label, boolean mac) {
            this.id = id;
            this.label = label;
            this.mac = mac;
        }
    }

    private static final String[] PREFIXES =
            {WorkEnv.PREFIX_APP, WorkEnv.PREFIX_MAC, WorkEnv.PREFIX_WEB, WorkEnv.PREFIX_MACWEB};

    private final Context c;
    private final Host host;
    /** 编号 → 软件。手机上的是 1、2…，电脑上的是 m1、m2… */
    private volatile Map<String, App> refs = new LinkedHashMap<>();

    WorkEnvAgent(Context c, Host host) {
        this.c = c.getApplicationContext();
        this.host = host;
    }

    @Override
    public String title() {
        return "工作环境（每个环境是一份软件和网页名单，做这类任务时名单里的打开不拦）";
    }

    private Set<String> envNames() {
        Set<String> names = new LinkedHashSet<>(WorkEnv.names(c));
        names.addAll(new TaskStore(c).allScenarios());
        names.remove(ForceMode.TAG);
        return names;
    }

    @Override
    public String state() {
        Map<String, String> phone = new LinkedHashMap<>();
        for (AppLister.AppInfo a : AppLister.launchableApps(c)) phone.put(a.pkg, a.label);
        Map<String, String> mac = WorkEnv.macApps(c);
        Map<String, App> numbered = new LinkedHashMap<>();
        StringBuilder phoneList = new StringBuilder();
        StringBuilder macList = new StringBuilder();
        int n = 0;
        for (Map.Entry<String, String> a : phone.entrySet()) {
            String ref = String.valueOf(++n);
            numbered.put(ref, new App(a.getKey(), a.getValue(), false));
            phoneList.append(ref).append(' ').append(a.getValue()).append('；');
        }
        n = 0;
        for (Map.Entry<String, String> a : mac.entrySet()) {
            String ref = "m" + (++n);
            numbered.put(ref, new App(a.getKey(), a.getValue(), true));
            macList.append(ref).append(' ').append(a.getValue()).append('；');
        }
        refs = numbered;

        String open = host.env();
        StringBuilder sb = new StringBuilder();
        sb.append("所有环境：").append(String.join("、", envNames())).append('\n');
        if (open == null) {
            sb.append("现在停在环境列表，还没打开哪个环境。用户没说环境名又要改名单时，问一句是哪个。\n");
        } else {
            sb.append("打开着的环境：").append(open).append("（正在看")
                    .append(Strings.workEnvTab(host.tab(), 0)).append("那一页）\n")
                    .append("它的一句话说明：").append(WorkEnv.use(c, open)).append('\n');
            String[] names = {"手机软件", "电脑软件", "手机网页", "电脑网页"};
            for (int i = 0; i < PREFIXES.length; i++) {
                List<String> items = new ArrayList<>();
                for (String id : WorkEnv.itemsOf(c, PREFIXES[i], open)) {
                    String label = i == 0 ? phone.get(id) : i == 1 ? mac.get(id) : null;
                    items.add(label == null ? id : label);
                }
                sb.append("里面的").append(names[i]).append("：").append(String.join("、", items)).append('\n');
            }
        }
        if (GuardWhitelist.locked(c)) sb.append("现在锁定中：只能移除，不能添加，也不能改说明。\n");
        sb.append("手机上装的软件（编号 名字）：").append(phoneList).append('\n');
        sb.append("电脑上装的软件（编号 名字）：")
                .append(macList.length() == 0 ? "电脑还没传清单上来" : macList).append('\n');
        return sb.toString();
    }

    @Override
    public List<PageAgent.Action> actions() {
        return Arrays.asList(
                new PageAgent.Action("tick_apps",
                        "{\"env\":\"环境名\",\"apps\":[\"编号\"]} 把软件勾进环境（m 开头的是电脑软件）",
                        (args, done) -> apps(args, true, done)),
                new PageAgent.Action("untick_apps",
                        "{\"env\":\"环境名\",\"apps\":[\"编号\"]} 把软件从环境里去掉",
                        (args, done) -> apps(args, false, done)),
                new PageAgent.Action("add_sites",
                        "{\"env\":\"环境名\",\"where\":\"phone 或 mac\",\"sites\":[\"网址或软件名\"]} "
                                + "加进网页名单；不知道网址就给名字，会联网查，不要自己编网址",
                        this::addSites),
                new PageAgent.Action("remove_sites",
                        "{\"env\":\"环境名\",\"where\":\"phone 或 mac\",\"sites\":[\"网页名单里的网址\"]} 从网页名单去掉",
                        this::removeSites),
                new PageAgent.Action("set_use",
                        "{\"env\":\"环境名\",\"text\":\"说明\"} 改这个环境的一句话说明（整句换掉）",
                        this::setUse),
                new PageAgent.Action("open_env",
                        "{\"env\":\"环境名\"} 打开一个环境（没有的名字＝新建）",
                        (args, done) -> {
                            String env = envOf(args);
                            if (env == null) {
                                done.on(Strings.pageChatWhichEnv(), null);
                                return;
                            }
                            host.beforeWrite();
                            host.show(env, WorkEnvActivity.PHONE_APPS);
                            done.on(Strings.pageChatOpened(env), null);
                        }));
    }

    /** 参数里的环境名，没给就是打开着的那个；都没有回 null。 */
    private String envOf(JSONObject args) {
        String env = args.optString("env", "").trim().replace('|', '/');
        if (env.isEmpty()) env = host.env();
        return env == null || env.isEmpty() || ForceMode.TAG.equals(env) ? null : env;
    }

    private void apps(JSONObject args, boolean add, PageAgent.Done done) {
        String env = envOf(args);
        if (env == null) {
            done.on(Strings.pageChatWhichEnv(), null);
            return;
        }
        List<String> phone = new ArrayList<>(), mac = new ArrayList<>();
        Map<String, String> labels = new LinkedHashMap<>();
        for (String ref : PageAgent.strings(args, "apps")) {
            App a = refs.get(ref);
            if (a == null) continue;
            (a.mac ? mac : phone).add(a.id);
            labels.put(a.id, a.label);
        }
        if (labels.isEmpty()) {
            done.on(Strings.pageChatNoApp(), null);
            return;
        }
        host.beforeWrite();
        List<String[]> changed = new ArrayList<>(); // {前缀, 标识}
        List<String> names = new ArrayList<>(), skipped = new ArrayList<>();
        boolean fresh = add && !envNames().contains(env);
        boolean locked = false;
        for (int kind = 0; kind < 2; kind++) {
            String prefix = PREFIXES[kind];
            Set<String> in = WorkEnv.itemsOf(c, prefix, env);
            for (String id : kind == 0 ? phone : mac) {
                if (in.contains(id) == add) {
                    skipped.add(labels.get(id));
                } else if (!add) {
                    WorkEnv.remove(c, prefix, env, id);
                    changed.add(new String[]{prefix, id});
                    names.add(labels.get(id));
                } else if (WorkEnv.add(c, prefix, env, id)) {
                    changed.add(new String[]{prefix, id});
                    names.add(labels.get(id));
                } else {
                    locked = true;
                }
            }
        }
        int tab = phone.isEmpty() ? WorkEnvActivity.MAC_APPS : WorkEnvActivity.PHONE_APPS;
        host.show(env, tab);
        List<String> lines = new ArrayList<>();
        if (!names.isEmpty()) {
            lines.add(add ? Strings.pageChatTicked(env, fresh, String.join("、", names))
                    : Strings.pageChatUnticked(env, String.join("、", names)));
        }
        if (!skipped.isEmpty()) {
            lines.add(Strings.pageChatAlready(add, String.join("、", skipped)));
        }
        if (locked) lines.add(Strings.workEnvLocked());
        done.on(String.join("\n", lines), changed.isEmpty() ? null : () -> revert(env, tab, changed, add));
    }

    /** 撤销：加过的去掉，去掉的加回来（锁上了加不回，回 false）。 */
    private boolean revert(String env, int tab, List<String[]> changed, boolean added) {
        host.beforeWrite();
        boolean all = true;
        for (String[] it : changed) {
            if (added) WorkEnv.remove(c, it[0], env, it[1]);
            else all &= WorkEnv.add(c, it[0], env, it[1]);
        }
        host.show(env, tab);
        return all;
    }

    private boolean onMac(JSONObject args) {
        String where = args.optString("where", "");
        if (!where.isEmpty()) return "mac".equalsIgnoreCase(where);
        return host.tab() == WorkEnvActivity.MAC_APPS || host.tab() == WorkEnvActivity.MAC_SITES;
    }

    private void addSites(JSONObject args, PageAgent.Done done) {
        final String env = envOf(args);
        if (env == null) {
            done.on(Strings.pageChatWhichEnv(), null);
            return;
        }
        final boolean mac = onMac(args);
        final List<String> hosts = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        for (String s : PageAgent.strings(args, "sites")) {
            String h = BrowserSite.hostOf(s);
            if (h.isEmpty()) names.add(s);
            else hosts.add(h);
        }
        if (hosts.isEmpty() && names.isEmpty()) {
            done.on(Strings.pageChatNoSite(), null);
            return;
        }
        // 锁着就别费联网次数了
        if (GuardWhitelist.locked(c)) {
            done.on(Strings.workEnvLocked(), null);
            return;
        }
        if (names.isEmpty()) {
            putSites(env, mac, hosts, new ArrayList<>(), null, done);
            return;
        }
        SiteFinder.find(c, names, (found, missed, why) -> {
            hosts.addAll(found.values());
            putSites(env, mac, hosts, missed, why, done);
        });
    }

    private void putSites(String env, boolean mac, List<String> hosts, List<String> missed,
                          String why, PageAgent.Done done) {
        String prefix = mac ? WorkEnv.PREFIX_MACWEB : WorkEnv.PREFIX_WEB;
        int tab = mac ? WorkEnvActivity.MAC_SITES : WorkEnvActivity.PHONE_SITES;
        host.beforeWrite();
        Set<String> in = WorkEnv.itemsOf(c, prefix, env);
        List<String[]> changed = new ArrayList<>();
        List<String> added = new ArrayList<>(), skipped = new ArrayList<>();
        boolean fresh = !envNames().contains(env);
        boolean locked = false;
        for (String h : new LinkedHashSet<>(hosts)) {
            if (in.contains(h)) {
                skipped.add(h);
            } else if (WorkEnv.add(c, prefix, env, h)) {
                changed.add(new String[]{prefix, h});
                added.add(h);
            } else {
                locked = true;
            }
        }
        host.show(env, tab);
        List<String> lines = new ArrayList<>();
        if (!added.isEmpty()) {
            lines.add(Strings.pageChatSitesAdded(env, fresh, mac, String.join("、", added)));
        }
        if (!skipped.isEmpty()) lines.add(Strings.pageChatAlready(true, String.join("、", skipped)));
        if (!missed.isEmpty()) lines.add(Strings.pageChatSitesMissed(String.join("、", missed), why));
        if (locked) lines.add(Strings.workEnvLocked());
        // 整个浏览器都放行着的话，网页名单不起作用，得说一声
        if (!mac && !added.isEmpty()) {
            for (String pkg : WorkEnv.appsOf(c, env)) {
                if (BrowserSite.known(pkg)) {
                    lines.add(Strings.workEnvSiteBrowserOpen());
                    break;
                }
            }
        }
        done.on(String.join("\n", lines), changed.isEmpty() ? null : () -> revert(env, tab, changed, true));
    }

    private void removeSites(JSONObject args, PageAgent.Done done) {
        String env = envOf(args);
        if (env == null) {
            done.on(Strings.pageChatWhichEnv(), null);
            return;
        }
        boolean mac = onMac(args);
        String prefix = mac ? WorkEnv.PREFIX_MACWEB : WorkEnv.PREFIX_WEB;
        int tab = mac ? WorkEnvActivity.MAC_SITES : WorkEnvActivity.PHONE_SITES;
        host.beforeWrite();
        Set<String> in = WorkEnv.itemsOf(c, prefix, env);
        List<String[]> changed = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        for (String s : PageAgent.strings(args, "sites")) {
            String h = BrowserSite.hostOf(s);
            if (in.remove(h)) {
                WorkEnv.remove(c, prefix, env, h);
                changed.add(new String[]{prefix, h});
                removed.add(h);
            }
        }
        if (changed.isEmpty()) {
            done.on(Strings.pageChatNoSite(), null);
            return;
        }
        host.show(env, tab);
        done.on(Strings.pageChatUnticked(env, String.join("、", removed)),
                () -> revert(env, tab, changed, false));
    }

    private void setUse(JSONObject args, PageAgent.Done done) {
        String env = envOf(args);
        if (env == null) {
            done.on(Strings.pageChatWhichEnv(), null);
            return;
        }
        String text = args.optString("text", "").trim();
        host.beforeWrite();
        String old = WorkEnv.use(c, env);
        if (!WorkEnv.setUse(c, env, text)) {
            done.on(Strings.workEnvLocked(), null);
            return;
        }
        host.show(env, host.tab());
        done.on(Strings.pageChatUseSet(env, text), () -> {
            host.beforeWrite();
            boolean ok = WorkEnv.setUse(c, env, old);
            host.show(env, host.tab());
            return ok;
        });
    }
}
