package com.ti.tasktimer.engine;

import android.content.Context;
import android.media.AudioManager;
import android.util.Log;

import org.json.JSONObject;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 新心法引擎的总装（第 1 步：地基）。一条心跳、一本账、一个仲裁出口。
 *
 * 出卡按心法分路：每条心法用 registerSurface 登记自己的界面（第 2 步先接「到点睡觉」）；
 * 没登记界面的心法，仲裁结果照常记账但不出卡。局面（如睡觉时段）由 addSituationSource 提供。
 * 进程被杀后时间表是空的，所以每次新建引擎都会调 EngineModules.install 让各模块重新登记、重新排时。
 */
public final class Engine {

    private static final String TAG = "XinfaEngine";
    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final String KEY_PRUNE = "engine.prune";

    private static volatile Engine instance;

    /** 局面来源：返回情境名（如 ArbiterPolicy.SITUATION_SLEEPING）或 null。在心跳线程上调。 */
    public interface SituationSource {
        String current();
    }

    private final Map<String, Arbiter.Surface> surfaces = new ConcurrentHashMap<>();
    private final List<SituationSource> situations = new CopyOnWriteArrayList<>();

    private final Context app;
    private final Heartbeat heartbeat;
    private final Ledger ledger;
    private final Arbiter arbiter;
    private final Foreground foreground = new Foreground();

    public static Engine get(Context c) {
        Engine e = instance;
        if (e == null) {
            synchronized (Engine.class) {
                e = instance;
                if (e == null) {
                    instance = e = new Engine(c.getApplicationContext());
                    try {
                        com.ti.tasktimer.EngineModules.install(e.app, e);
                    } catch (Throwable t) {
                        e.onError("install", t);
                    }
                }
            }
        }
        return e;
    }

    private Engine(Context app) {
        this.app = app;
        this.ledger = new Ledger(app);
        this.heartbeat = new Heartbeat(at -> EngineAlarm.set(app, at, this::onError), this::onError);
        this.arbiter = new Arbiter(routing, this::record, new Arbiter.World() {
            @Override public long now() { return System.currentTimeMillis(); }
            @Override public boolean inCall() { return Engine.inCall(app); }
            @Override public String situation() { return currentSituation(); }
        }, ArbiterPolicy.DEFAULT_BUDGET_PER_HOUR);
        schedulePrune(System.currentTimeMillis() + 60_000);
    }

    /** 心法提交意图的入口（任意线程）。 */
    public void submit(XIntent x) {
        heartbeat.post("submit:" + x.xinfaId, () -> arbiter.submit(x));
    }

    /** 收回某个意图（任意线程）。 */
    public void dismiss(String intentId) {
        heartbeat.post("dismiss", () -> arbiter.dismiss(intentId));
    }

    /** 记一件事到共享账本（任意线程）。 */
    public void log(String type, String pkg, String xinfa, JSONObject data) {
        heartbeat.post("log:" + type, () -> ledger.append(type, pkg, xinfa, data));
    }

    /** 系统闹钟 / 开机 / 服务重连时唤醒心跳。 */
    public void wake() {
        heartbeat.wake();
        heartbeat.post("tick", arbiter::tick);
    }

    /** 在心跳上排一个定时任务（同 key 覆盖，任意线程）。任务在心跳线程上跑。 */
    public void schedule(String key, long atMs, Runnable r) {
        heartbeat.schedule(key, atMs, r);
    }

    /** 登记某条心法的出卡界面；回调在心跳线程上，界面实现自己切主线程。 */
    public void registerSurface(String xinfaId, Arbiter.Surface s) {
        surfaces.put(xinfaId, s);
    }

    public void addSituationSource(SituationSource s) {
        situations.add(s);
    }

    public Heartbeat heartbeat() { return heartbeat; }

    /** 共享感知：前台软件。 */
    public Foreground foreground() { return foreground; }

    /** 进程内短周期重复任务（不订系统闹钟），见 Heartbeat.repeat。任务在心跳线程上跑。 */
    public void repeat(String key, long periodMs, Runnable r) {
        heartbeat.repeat(key, periodMs, r);
    }

    public void stopRepeat(String key) {
        heartbeat.stopRepeat(key);
    }

    public Ledger ledger() { return ledger; }

    private String currentSituation() {
        for (SituationSource s : situations) {
            try {
                String v = s.current();
                if (v != null) return v;
            } catch (Throwable t) {
                onError("situation", t);
            }
        }
        return null;
    }

    private void schedulePrune(long at) {
        heartbeat.schedule(KEY_PRUNE, at, () -> {
            int n = ledger.prune();
            if (n > 0) Log.i(TAG, "pruned " + n);
            schedulePrune(System.currentTimeMillis() + DAY_MS);
        });
    }

    private void record(XIntent x, ArbiterPolicy.Decision d) {
        try {
            JSONObject o = new JSONObject();
            o.put("intent", x.id);
            o.put("kind", x.kind.name());
            o.put("level", x.level.name());
            o.put("priority", x.priority);
            o.put("verdict", d.verdict.name());
            o.put("why", d.reason);
            if (!x.reason.isEmpty()) o.put("reason", x.reason);
            ledger.append("intent_decision", null, x.xinfaId, o);
        } catch (Exception e) {
            onError("record", e);
        }
    }

    private void onError(String where, Throwable t) {
        Log.w(TAG, "error at " + where, t);
        try {
            JSONObject o = new JSONObject();
            o.put("where", where);
            o.put("error", String.valueOf(t));
            ledger.append("engine_error", null, null, o);
        } catch (Throwable ignored) { }
    }

    /** 与 GuardDispatch.inCall 同口径（免电话权限）；那边是包内私有，这里复刻一份。 */
    static boolean inCall(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            int mode = am.getMode();
            return mode == AudioManager.MODE_IN_CALL
                    || mode == AudioManager.MODE_IN_COMMUNICATION
                    || mode == AudioManager.MODE_RINGTONE;
        } catch (Exception e) {
            return false;
        }
    }

    /** 按意图所属心法分路到登记的界面；没登记的不出卡。 */
    private final Arbiter.Surface routing = new Arbiter.Surface() {
        @Override public void show(XIntent x) {
            Arbiter.Surface s = surfaces.get(x.xinfaId);
            if (s != null) s.show(x);
        }
        @Override public void hide(XIntent x) {
            Arbiter.Surface s = surfaces.get(x.xinfaId);
            if (s != null) s.hide(x);
        }
        @Override public void merge(XIntent showing, XIntent extra) {
            Arbiter.Surface s = surfaces.get(showing.xinfaId);
            if (s != null) s.merge(showing, extra);
        }
    };
}
