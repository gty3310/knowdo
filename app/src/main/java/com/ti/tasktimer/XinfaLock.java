package com.ti.tasktimer;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ti.tasktimer.engine.Engine;
import com.ti.tasktimer.engine.block.LockClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 心法积木「盖住软件」「锁定到」「临时放行」的那份状态和那张盖屏（4f，XINFA-BLOCKS 11.16）。
 *
 * - 自己一份状态，不改也不共用 AppBlock 分神盖屏的 3 分钟：心法盖 30 分钟不会被它改短。两边同时要盖，
 *   各盖各的，晚结束的那个最后还在
 * - 盖住：只盖触发时正在用的那个软件。锁定到：盖住所有不在放行名单里的。电话、紧急呼叫、桌面、闹钟、
 *   放行的软件、知行自己永远能用（和到点睡觉同一套放行，LockPass）；通话中、闹钟在响、熄屏时都不盖
 * - 还没选过放行名单就先出选名单的页（和到点睡觉一样，不让人被锁在里面）
 * - 存盘，重启、进程被杀后接着锁；计时见 LockClock（改系统时间提前不了，也拖不长）
 * - 各条心法连着锁最长 12 小时，锁满必须解开，1 小时内不许再锁
 * - 盖屏上永远有出口：回桌面；「我要用一下」写理由过 XinfaGate（断网写理由加等 30 秒），过了就解开
 * - 和到点睡觉同时锁：各锁各的，都解除才算解除
 */
final class XinfaLock {

    private static final String TAG = "XinfaLock";
    private static final String PREF = "xinfa_lock";
    private static final String KEY_POLL = "xinfa.lock.poll";
    private static final long POLL_MS = 2_000L;

    static final String KIND_COVER = "cover";
    static final String KIND_LOCK = "lock";
    /** 任务的强制模式（{@link ForceMode}）：只放行这一把记下的软件和电话、短信、闹钟。 */
    static final String KIND_ENV = "env";

    private XinfaLock() {}

    /** 一把锁：哪条心法、盖住还是锁定、盖的哪个软件、计时、临时放行到几时。 */
    static final class Entry {
        String xinfa = "";
        String name = "";
        String kind = KIND_LOCK;
        String pkg = "";
        String until = "";
        LockClock.Timer timer = new LockClock.Timer();
        long grantUntil;
        Set<String> apps = new HashSet<>();
        /** 强制模式：上锁时的必要工具。 */
        Set<String> tools = new HashSet<>();
        /** 强制模式：上锁时环境里的手机网页（域名）。 */
        Set<String> sites = new HashSet<>();
        /** 强制模式：上锁那一刻记下的退法和它的数（{@link ForceExit}）。 */
        String exit = "";
        int exitParam;

        JSONObject toJson() throws Exception {
            return new JSONObject().put("xinfa", xinfa).put("name", name).put("kind", kind).put("pkg", pkg)
                    .put("until", until).put("timer", timer.toJson()).put("grant", grantUntil)
                    .put("apps", new JSONArray(apps)).put("tools", new JSONArray(tools)).put("sites", new JSONArray(sites))
                    .put("exit", exit).put("param", exitParam);
        }

        static Entry fromJson(JSONObject o) {
            Entry e = new Entry();
            e.xinfa = o.optString("xinfa", "");
            e.name = o.optString("name", "");
            e.kind = o.optString("kind", KIND_LOCK);
            e.pkg = o.optString("pkg", "");
            e.until = o.optString("until", "");
            e.timer = LockClock.Timer.fromJson(o.optJSONObject("timer"));
            e.grantUntil = o.optLong("grant", 0);
            e.exit = o.optString("exit", "");
            e.exitParam = o.optInt("param", 0);
            JSONArray apps = o.optJSONArray("apps");
            if (apps != null) for (int i = 0; i < apps.length(); i++) e.apps.add(apps.optString(i));
            JSONArray tools = o.optJSONArray("tools");
            if (tools != null) for (int i = 0; i < tools.length(); i++) e.tools.add(tools.optString(i));
            JSONArray sites = o.optJSONArray("sites");
            if (sites != null) for (int i = 0; i < sites.length(); i++) e.sites.add(sites.optString(i));
            return e;
        }
    }

    // ---------------- 存盘 ----------------

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static List<Entry> load(Context c) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("locks", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(Entry.fromJson(o));
            }
        } catch (Exception e) {
            Log.w(TAG, "load failed", e);
        }
        return out;
    }

    private static void save(Context c, List<Entry> list, LockClock.Chain chain) {
        try {
            JSONArray a = new JSONArray();
            for (Entry e : list) a.put(e.toJson());
            sp(c).edit().putString("locks", a.toString()).putString("chain", chain.toJson().toString()).apply();
        } catch (Exception e) {
            Log.w(TAG, "save failed", e);
        }
    }

    private static LockClock.Chain chain(Context c) {
        try {
            return LockClock.Chain.fromJson(new JSONObject(sp(c).getString("chain", "{}")));
        } catch (Exception e) {
            return new LockClock.Chain();
        }
    }

    /** 第几次开机：同一次开机按开机计时算，换了就按墙上时钟接着算（LockClock）。 */
    private static String boot(Context c) {
        try {
            return String.valueOf(Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT));
        } catch (Exception e) {
            // 拿不到开机次数：用开机时刻粗估（取到分钟，免得每次算出来差几毫秒）
            return "t" + ((System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000L);
        }
    }

    /** 去掉到时候的，所有锁都解开了就让这一段连续锁定收尾（锁满 12 小时开始 1 小时不许再锁）。 */
    private static List<Entry> live(Context c, LockClock.Chain ch) {
        List<Entry> all = load(c);
        List<Entry> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        long el = SystemClock.elapsedRealtime();
        String b = boot(c);
        boolean full = ch.full(now); // 连着锁满 12 小时：全部解开
        long lastEnd = 0;
        for (Entry e : all) {
            long left = e.timer.remaining(el, b, now);
            if (!full && left > 0) {
                out.add(e);
                continue;
            }
            // 真正解开的时刻：锁满就是那一段的 12 小时，到时候就往回推多算了的那一点（晚发现几秒不算首尾相接的错）
            long end = full ? ch.runStart + LockClock.MAX_MS : now - Math.max(0, e.timer.accountedMs - e.timer.durMs);
            lastEnd = Math.max(lastEnd, Math.min(now, end));
            log(c, "lock_ended", e.xinfa, full ? "full" : "time");
        }
        if (out.isEmpty() && !all.isEmpty()) ch.allEnded(lastEnd > 0 ? lastEnd : now);
        if (out.size() != all.size() || !all.isEmpty()) save(c, out, ch);
        return out;
    }

    // ---------------- 积木调用（心跳线程） ----------------

    /**
     * 盖住 pkg durMs 这么久。返回 null＝盖上了，否则是没盖的原因（NO 的 reason）。
     */
    static synchronized String cover(Context c, String xinfa, String name, String pkg, long durMs) {
        if (pkg == null || pkg.isEmpty()) return "no_app";
        if (pkg.equals(c.getPackageName())) return "own_app";
        return add(c, xinfa, name, KIND_COVER, pkg, "", null, null, durMs);
    }

    /** 锁定 durMs 这么久（已按 12 小时截过），untilLabel 是给盖屏看的「到几点」。 */
    static synchronized String lock(Context c, String xinfa, String name, String untilLabel, long durMs) {
        return add(c, xinfa, name, KIND_LOCK, "", untilLabel, null, null, durMs);
    }

    /**
     * 任务的强制模式：durMs 内只放行 apps，浏览器只放行 sites 里的网页。这个任务已经锁着就保持原样——时长、退法都按上锁
     * 那一刻的算，改任务再点开始改不动它。
     */
    static synchronized String lockToApps(Context c, String id, String name, String untilLabel,
                                          Set<String> apps, Set<String> sites, long durMs) {
        if (isLocking(c, id)) return null;
        return add(c, id, name, KIND_ENV, "", untilLabel, apps, sites, durMs);
    }

    /** 强制页要显示的东西。同时锁着两个强制任务时，只列两边都放行的。 */
    static final class Focus {
        String id = "";
        String name = "";
        String until = "";
        String exit = "";
        long leftMs;
        final Set<String> apps = new HashSet<>();
        final Set<String> tools = new HashSet<>();
        final Set<String> sites = new HashSet<>();
    }

    /** 现在生效中（没在临时解锁）的强制锁；没有回 null。 */
    static synchronized Focus focus(Context c) {
        Focus f = null;
        long now = System.currentTimeMillis();
        for (Entry e : live(c, chain(c))) {
            if (!KIND_ENV.equals(e.kind) || e.grantUntil > now) continue;
            if (f == null) {
                f = new Focus();
                f.id = e.xinfa;
                f.name = e.name;
                f.until = e.until;
                f.exit = e.exit;
                f.leftMs = e.timer.remaining(SystemClock.elapsedRealtime(), boot(c), now);
                f.apps.addAll(e.apps);
                f.tools.addAll(e.tools);
                f.sites.addAll(e.sites);
            } else {
                Set<String> both = new HashSet<>(e.apps);
                both.addAll(e.tools);
                f.apps.retainAll(both);
                f.tools.retainAll(both);
                f.sites.retainAll(e.sites);
            }
        }
        return f;
    }

    /** 这把强制锁的 {退法, 数}；没锁着回 null。 */
    static synchronized String[] exitOf(Context c, String id) {
        for (Entry e : live(c, chain(c))) {
            if (e.xinfa.equals(id) && KIND_ENV.equals(e.kind)) {
                return new String[]{e.exit, String.valueOf(e.exitParam)};
            }
        }
        return null;
    }

    private static String add(Context c, String xinfa, String name, String kind, String pkg, String until,
                              Set<String> apps, Set<String> sites, long durMs) {
        LockClock.Chain ch = chain(c);
        List<Entry> list = live(c, ch);
        long now = System.currentTimeMillis();
        long ms = ch.admit(now, durMs, !list.isEmpty());
        if (ms <= 0) return now < ch.pauseUntil ? "relock_pause" : "lock_full";
        // 同一条心法同一种锁再来一次：换成新的这一把
        for (int i = list.size() - 1; i >= 0; i--) {
            Entry e = list.get(i);
            if (e.xinfa.equals(xinfa) && e.kind.equals(kind) && e.pkg.equals(pkg)) list.remove(i);
        }
        Entry e = new Entry();
        e.xinfa = xinfa;
        e.name = name == null ? "" : name;
        e.kind = kind;
        e.pkg = pkg;
        e.until = until;
        if (apps != null) e.apps.addAll(apps);
        if (sites != null) e.sites.addAll(sites);
        if (KIND_ENV.equals(kind)) {
            e.tools.addAll(ForceMode.tools(c));
            e.exit = ForceExit.method(c);
            e.exitParam = ForceExit.param(c, e.exit);
        }
        e.timer = LockClock.Timer.start(ms, SystemClock.elapsedRealtime(), boot(c), now);
        list.add(e);
        save(c, list, ch);
        // 新的一把锁：上一次挂的、用过的「做事换时间」作废。同一条心法还有别的锁在时不清
        boolean other = false;
        for (Entry x : list) other |= x != e && x.xinfa.equals(xinfa);
        if (!other) XinfaEarn.clear(c, xinfa);
        log(c, KIND_COVER.equals(kind) ? "cover_start" : "lock_start", xinfa, String.valueOf(ms / 60_000L));
        refreshSoon();
        return null;
    }

    /** 临时放行：只放开这条心法自己盖住或锁定的（11.16）。没有它自己的锁就返回 false。 */
    static synchronized boolean grant(Context c, String xinfa, long ms) {
        LockClock.Chain ch = chain(c);
        List<Entry> list = live(c, ch);
        boolean any = false;
        long until = System.currentTimeMillis() + ms;
        for (Entry e : list) {
            if (!e.xinfa.equals(xinfa)) continue;
            e.grantUntil = Math.max(e.grantUntil, until);
            any = true;
        }
        if (any) {
            save(c, list, ch);
            log(c, "lock_grant", xinfa, String.valueOf(ms / 60_000L));
            refreshSoon();
        }
        return any;
    }

    /** 过了 XinfaGate 的出口：解开这条心法的锁。 */
    static synchronized void escape(Context c, String xinfa, String reason, String how) {
        LockClock.Chain ch = chain(c);
        List<Entry> list = live(c, ch);
        boolean had = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).xinfa.equals(xinfa)) {
                list.remove(i);
                had = true;
            }
        }
        if (list.isEmpty() && had) ch.allEnded(System.currentTimeMillis());
        save(c, list, ch);
        try {
            Engine.get(c).log("lock_escape", null, xinfa, new JSONObject().put("how", how)
                    .put("chars", reason == null ? 0 : reason.length()));
        } catch (Exception e) {
            Log.w(TAG, "log escape failed", e);
        }
        refreshSoon();
    }

    /** 这条心法现在有没有锁着（改它要过门，改松也过不去：XinfaBlocks.verdict）。 */
    static synchronized boolean isLocking(Context c, String xinfa) {
        for (Entry e : live(c, chain(c))) if (e.xinfa.equals(xinfa)) return true;
        return false;
    }

    /** 现在有没有任何一把锁（盖住或锁定）还在。 */
    static synchronized boolean anyActive(Context c) {
        return !live(c, chain(c)).isEmpty();
    }

    // ---------------- 盖屏（主线程） ----------------

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static View card;
    private static String cardFor = "";
    private static TextView cardLeft;
    private static boolean polling;
    /** 强制页：这次从什么时候开始该出页面、上次什么时候叫过它（elapsedRealtime）。 */
    private static long envSince;
    private static long envAskedAt;
    /** 响铃最长按这么久算：还没接通时系统不一定报「通话中」。 */
    private static final long RING_MS = 90_000L;
    private static String callPkg = "";
    private static long callSince;

    private static void refreshSoon() {
        MAIN.post(() -> {
            AccessibilityService s = KnowDoAccessibilityService.get();
            if (s != null) evaluate(s);
        });
    }

    /** 无障碍连上（开机、进程被杀后系统重绑）：接着锁。 */
    static void onConnected(AccessibilityService svc) {
        MAIN.post(() -> evaluate(svc));
    }

    /** 换了窗口（无障碍回调，主线程）。 */
    static void onWindow(AccessibilityService svc) {
        if (!polling && card == null && sp(svc).getString("locks", "[]").length() <= 2) return; // 没锁：不费事
        evaluate(svc);
    }

    private static void evaluate(AccessibilityService svc) {
        List<Entry> list;
        synchronized (XinfaLock.class) {
            list = live(svc, chain(svc));
        }
        if (list.isEmpty()) {
            hide(svc);
            stopPolling(svc);
            return;
        }
        startPolling(svc);
        com.ti.tasktimer.engine.Foreground fg = Engine.get(svc).foreground();
        String pkg = fg.pkg();
        // 熄屏、锁屏、闹钟在响、知行自己的页面开着：都不盖。通话中心法的锁让开；
        // 强制模式不整个让开，只放通话页（见 appOutside）
        boolean inCall = Engine.inCall(svc);
        if (!screenUsable(svc) || LockPass.alarmRinging(svc) || LockPass.phoneRinging(svc)
                || KnowDoApp.ownActivityVisible() || pkg == null) {
            envSince = 0;
            hide(svc);
            return;
        }
        long now = System.currentTimeMillis();
        Entry hit = null;
        Set<String> always = null;
        for (Entry e : list) {
            if (e.grantUntil > now) continue;
            boolean cover;
            if (inCall && !KIND_ENV.equals(e.kind)) {
                continue;
            } else if (KIND_COVER.equals(e.kind)) {
                cover = pkg.equals(e.pkg);
            } else if (KIND_ENV.equals(e.kind)) {
                if (always == null) always = ForceMode.always(svc);
                cover = appOutside(svc, pkg, e, always);
                if (!cover) ForceUse.note(svc, e.xinfa, pkg);
            } else {
                cover = !LockPass.passes(svc, fg);
            }
            if (cover) {
                hit = e;
                break;
            }
        }
        if (hit == null) {
            envSince = 0;
            hide(svc);
            return;
        }
        // 强制模式用一个全屏页面而不是盖屏层：别的软件的悬浮窗浮在页面上面照常能用。
        // 连着 0.4 秒都在不放行的地方才弹（切换软件的一瞬间不算）；叫了页面 1.5 秒还没出来
        // （有的手机拦着不让弹）才退回盖屏层。
        if (KIND_ENV.equals(hit.kind)) {
            long t = SystemClock.elapsedRealtime();
            if (envSince == 0) {
                envSince = t;
                MAIN.postDelayed(() -> evaluate(svc), 450L);
            }
            if (t - envSince < 400L) {
                hide(svc);
                return;
            }
            if (t - envAskedAt >= 1000L) {
                envAskedAt = t;
                openForceHome(svc);
                MAIN.postDelayed(() -> evaluate(svc), 1600L);
            }
            if (t - envSince < 1900L) {
                hide(svc);
                return;
            }
        } else {
            envSince = 0;
        }
        long left = hit.timer.remaining(SystemClock.elapsedRealtime(), boot(svc), now);
        String key = hit.xinfa + "|" + hit.kind + "|" + (KIND_LOCK.equals(hit.kind) && !LockPass.picked(svc) ? "pick" : "card")
                + (XinfaEarn.offer(svc, hit.xinfa) == null ? "" : "|earn");
        if (card != null && key.equals(cardFor)) {
            if (cardLeft != null) cardLeft.setText(Strings.xinfaLockLeft((int) Math.max(1, (left + 59_999L) / 60_000L)));
            return;
        }
        hide(svc);
        if (KIND_LOCK.equals(hit.kind) && !LockPass.picked(svc)) showPicker(svc, key);
        else showCard(svc, hit, left, key);
    }

    /**
     * 屏幕上有没有不放行的软件。只看普通的软件窗口：别的软件的悬浮窗、画中画和输入法不算
     * （看「最近谁发了窗口事件」的话，悬浮窗一动就会被当成换了软件）。读不到窗口时按前台记录判。
     */
    private static boolean appOutside(AccessibilityService svc, String fgPkg, Entry e, Set<String> always) {
        boolean seen = false;
        try {
            for (AccessibilityWindowInfo w : svc.getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                if (Build.VERSION.SDK_INT >= 26 && w.isInPictureInPictureMode()) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null || root.getPackageName() == null) continue;
                seen = true;
                String p = root.getPackageName().toString();
                if (!forcedOk(svc, p, root, e, always)) return true;
            }
        } catch (Exception ex) {
            Log.w(TAG, "read windows failed", ex);
        }
        return !seen && !forcedOk(svc, fgPkg, null, e, always);
    }

    private static boolean forcedOk(Context c, String pkg, AccessibilityNodeInfo root, Entry e,
                                    Set<String> always) {
        if (e.tools.contains(pkg) || LockPass.passesForced(c, pkg, e.apps, always)) return true;
        // 浏览器：开着名单里的网页（或正在地址栏打字）才放行
        if (!e.sites.isEmpty() && BrowserSite.known(pkg)
                && BrowserSite.state(pkg, root, e.sites) != BrowserSite.State.OTHER) return true;
        return onCall(c, pkg);
    }

    /** 微信这类网络通话：通话页放行；打完（不在通话中且过了响铃那一会儿）就不放了。 */
    private static boolean onCall(Context c, String pkg) {
        String cls = Engine.get(c).foreground().screenClass(pkg);
        if (!LockRules.isCallScreen(pkg, cls)) {
            if (pkg.equals(callPkg)) callPkg = "";
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        if (!pkg.equals(callPkg)) {
            callPkg = pkg;
            callSince = now;
        }
        return Engine.inCall(c) || now - callSince < RING_MS;
    }

    private static void openForceHome(AccessibilityService svc) {
        try {
            svc.startActivity(new Intent(svc, ForceHomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ex) {
            Log.w(TAG, "open force page failed", ex);
        }
    }

    private static boolean screenUsable(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager kg = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        return pm != null && pm.isInteractive() && (kg == null || !kg.isKeyguardLocked());
    }

    /** 还没选过放行名单：先选（和到点睡觉同一页），不让人被锁在里面。 */
    private static void showPicker(final AccessibilityService svc, String key) {
        View v = LockPicker.build(svc, new LockPicker.Done() {
            @Override public void confirmed() {
                hide(svc);
                evaluate(svc);
            }
            @Override public void home() {
                goHome(svc);
            }
            @Override public void timedOut() {
                // 一分钟没人选：按默认勾好的（电话、闹钟等）存下，接着锁
                LockPass.setPicked(svc);
                hide(svc);
                evaluate(svc);
            }
        });
        attach(svc, v, key);
    }

    private static void showCard(final AccessibilityService svc, final Entry e, long left, String key) {
        LinearLayout root = new LinearLayout(svc);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(svc, 28);
        root.setPadding(pad, dp(svc, 72), pad, pad);
        root.setBackgroundColor(Color.rgb(240, 236, 226));

        TextView title = new TextView(svc);
        title.setText(KIND_COVER.equals(e.kind) ? Strings.xinfaCoverTitle(e.name, AppLister.labelOf(svc, e.pkg))
                : KIND_ENV.equals(e.kind) ? Strings.forceTitle(e.name, e.until)
                : Strings.xinfaLockTitle(e.name, e.until));
        title.setTextSize(24);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        title.setTextColor(Color.rgb(40, 34, 28));
        root.addView(title);

        TextView l = new TextView(svc);
        l.setText(Strings.xinfaLockLeft((int) Math.max(1, (left + 59_999L) / 60_000L)));
        l.setTextSize(16);
        l.setTextColor(Color.rgb(110, 100, 90));
        l.setPadding(0, dp(svc, 10), 0, dp(svc, 18));
        root.addView(l);

        if (KIND_ENV.equals(e.kind)) addAllowedApps(svc, root, e);

        TextView note = new TextView(svc);
        note.setText(KIND_ENV.equals(e.kind) ? Strings.forceStillWorks(ForceExit.NONE.equals(e.exit))
                : Strings.xinfaLockStillWorks());
        note.setTextSize(14);
        note.setTextColor(Color.rgb(110, 100, 90));
        root.addView(note);

        // 强制模式里桌面本身也盖着，这一页就是能用软件的入口
        if (!KIND_ENV.equals(e.kind)) root.addView(button(svc, Strings.lockGoHome(), true, v -> goHome(svc)));
        final XinfaEarn.Offer earn = XinfaEarn.offer(svc, e.xinfa);
        if (earn != null) {
            // 按两下：第一下换成确认字样，免得顺手一点就放开
            root.addView(button(svc, Strings.xinfaEarn(earn.task, earn.minutes), false, v -> {
                Button b = (Button) v;
                String sure = Strings.xinfaEarnConfirm(earn.minutes);
                if (!sure.contentEquals(b.getText())) {
                    b.setText(sure);
                    return;
                }
                XinfaEarn.markUsed(svc, e.xinfa); // 一把锁只换一次
                grant(svc, e.xinfa, earn.minutes * 60_000L);
            }));
        }
        if (KIND_ENV.equals(e.kind)) {
            if (!ForceExit.NONE.equals(e.exit)) {
                root.addView(button(svc, Strings.forceExitButton(), false, v -> openForceExit(svc, e)));
            }
        } else {
            root.addView(button(svc, Strings.xinfaLockNeedIt(), false, v -> openEscape(svc, e)));
        }

        android.widget.ScrollView sv = new android.widget.ScrollView(svc);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Color.rgb(240, 236, 226));
        sv.addView(root);
        attach(svc, sv, key);
        cardLeft = l;
    }

    /** 强制模式那一页：列这些能用的软件，点了直接打开；必要工具收着，点一下展开。 */
    private static void addAllowedApps(final AccessibilityService svc, LinearLayout root, Entry e) {
        TextView head = new TextView(svc);
        head.setText(Strings.forceOnlyThese());
        head.setTextSize(16);
        head.setTextColor(Color.rgb(40, 34, 28));
        root.addView(head);
        List<String> main = ForceMode.shown(svc, e.apps);
        for (String pkg : main) addOpenButton(svc, root, pkg, true);
        final String browser = e.sites.isEmpty() ? null : BrowserSite.opener(svc);
        if (browser != null) {
            for (final String site : new java.util.TreeSet<>(e.sites)) {
                root.addView(button(svc, site, true, v -> {
                    hide(svc);
                    BrowserSite.open(svc, browser, site);
                }));
            }
        }

        final LinearLayout more = new LinearLayout(svc);
        more.setOrientation(LinearLayout.VERTICAL);
        more.setVisibility(View.GONE);
        for (String pkg : e.tools) if (!main.contains(pkg)) addOpenButton(svc, more, pkg, false);
        if (more.getChildCount() == 0) return;
        toolsSection(svc, root, more);
    }

    /** 盖屏层的「必要工具」开合栏。盖屏层底色固定是米白，颜色不跟主题。 */
    private static void toolsSection(Context c, LinearLayout root, final LinearLayout more) {
        View line = new View(c);
        line.setBackgroundColor(Color.rgb(227, 222, 211));
        LinearLayout.LayoutParams lineAt = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1)));
        lineAt.topMargin = dp(c, 22);
        root.addView(line, lineAt);
        final int count = more.getChildCount();
        final TextView head = new TextView(c);
        head.setText(Strings.forceToolsHeader(false, count));
        head.setTextSize(14);
        head.setTextColor(Color.rgb(107, 104, 95));
        head.setPadding(0, dp(c, 14), 0, dp(c, 6));
        head.setOnClickListener(v -> {
            boolean open = more.getVisibility() != View.VISIBLE;
            more.setVisibility(open ? View.VISIBLE : View.GONE);
            head.setText(Strings.forceToolsHeader(open, count));
        });
        root.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(more);
    }

    private static void addOpenButton(final AccessibilityService svc, LinearLayout box, String pkg,
                                      boolean primary) {
        final Intent open = svc.getPackageManager().getLaunchIntentForPackage(pkg);
        if (open == null) return; // 输入法这类没有图标的不列
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        box.addView(button(svc, AppLister.labelOf(svc, pkg), primary, v -> {
            hide(svc);
            try {
                svc.startActivity(open);
            } catch (Exception ex) {
                Log.w(TAG, "open allowed app failed", ex);
            }
        }));
    }

    private static void attach(AccessibilityService svc, View v, String key) {
        WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE);
        lp.gravity = Gravity.CENTER;
        try {
            wm.addView(v, lp);
            card = v;
            cardFor = key;
        } catch (Exception ex) {
            card = null;
            cardFor = "";
            Log.w(TAG, "add card failed", ex);
            CrashReporter.crumb("xinfa_lock_card_fail");
        }
    }

    private static void hide(Context c) {
        if (card == null) return;
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeView(card);
        } catch (Exception e) {
            Log.w(TAG, "remove card failed", e);
        }
        card = null;
        cardFor = "";
        cardLeft = null;
    }

    private static void goHome(AccessibilityService svc) {
        hide(svc);
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
    }

    /** 「我要用一下」：去写理由过门。知行自己的页面开着时盖屏自动让开。 */
    private static void openEscape(AccessibilityService svc, Entry e) {
        hide(svc);
        Intent i = new Intent(svc, XinfaEscapeActivity.class);
        i.putExtra(XinfaEscapeActivity.EXTRA_XINFA, e.xinfa);
        i.putExtra(XinfaEscapeActivity.EXTRA_NAME, e.name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            svc.startActivity(i);
        } catch (Exception ex) {
            Log.w(TAG, "open escape failed", ex);
        }
    }

    private static void openForceExit(AccessibilityService svc, Entry e) {
        hide(svc);
        Intent i = new Intent(svc, ForceExitActivity.class);
        i.putExtra(ForceExitActivity.EXTRA_ID, e.xinfa);
        i.putExtra(ForceExitActivity.EXTRA_NAME, e.name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            svc.startActivity(i);
        } catch (Exception ex) {
            Log.w(TAG, "open force exit failed", ex);
        }
    }

    private static void startPolling(AccessibilityService svc) {
        if (polling) return;
        polling = true;
        Engine.get(svc).repeat(KEY_POLL, POLL_MS, () -> MAIN.post(XinfaLock::pollOnce));
    }

    private static void pollOnce() {
        if (!polling) return;
        AccessibilityService s = KnowDoAccessibilityService.get();
        if (s == null) return;
        try {
            AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root != null && root.getPackageName() != null) {
                Engine.get(s).foreground().onRoot(root.getPackageName().toString(), System.currentTimeMillis());
            }
        } catch (Exception e) {
            Log.w(TAG, "poll root failed", e);
        }
        evaluate(s);
    }

    private static void stopPolling(Context c) {
        if (!polling) return;
        polling = false;
        Engine.get(c).stopRepeat(KEY_POLL);
    }

    private static void log(Context c, String type, String xinfa, String minutes) {
        try {
            JSONObject d = minutes == null ? null : new JSONObject().put("min", minutes);
            Engine.get(c).log(type, null, xinfa, d);
        } catch (Exception e) {
            Log.w(TAG, "log failed", e);
        }
    }

    private static Button button(Context c, String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setTextSize(18);
        b.setAllCaps(false);
        b.setTextColor(primary ? Color.rgb(29, 29, 27) : Color.WHITE);
        b.setBackgroundColor(primary ? Color.rgb(234, 230, 220) : Color.rgb(90, 90, 90));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 56));
        lp.topMargin = dp(c, 14);
        b.setLayoutParams(lp);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
