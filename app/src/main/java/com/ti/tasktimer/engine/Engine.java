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

    /** 触发事件的订阅方（心法积木的 RuleRunner 等）。在心跳线程上、记完账之后调。 */
    public interface EventListener {
        void onEvent(String type, String pkg, JSONObject data);
    }

    /** 仲裁结局的订阅方（心法积木：卡被压下就立刻结束那次运行）。在心跳线程上调。 */
    public interface DecisionListener {
        void onDecision(XIntent x, ArbiterPolicy.Decision d);
    }

    private final List<DecisionListener> decisionListeners = new CopyOnWriteArrayList<>();
    private final Map<String, Arbiter.Surface> surfaces = new ConcurrentHashMap<>();
    private final List<EventListener> eventListeners = new CopyOnWriteArrayList<>();
    private final List<SituationSource> situations = new CopyOnWriteArrayList<>();

    private final Context app;
    private final Heartbeat heartbeat;
    private final Ledger ledger;
    private final Arbiter arbiter;
    private final Foreground foreground = new Foreground();
    private final BlockStore blockStore;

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
        this.blockStore = new BlockStore(ledger);
        this.heartbeat = new Heartbeat(at -> EngineAlarm.set(app, at, this::onError), this::onError);
        this.arbiter = new Arbiter(routing, this::record, new Arbiter.World() {
            @Override public long now() { return System.currentTimeMillis(); }
            @Override public boolean inCall() { return Engine.inCall(app); }
            @Override public String situation() { return currentSituation(); }
        }, ArbiterPolicy.DEFAULT_BUDGET_PER_HOUR);
        schedulePrune(System.currentTimeMillis() + 60_000);
        // 软件切换记进账本（XINFA-BLOCKS 第 8 节）：Foreground 已去重；这里只投递，写库在心跳线程
        foreground.setOnChange((from, to, now) -> {
            try {
                JSONObject d = new JSONObject();
                if (from != null) d.put("from", from);
                event(EngineEvents.APP_SWITCH, to, d);
            } catch (Throwable t) {
                Log.w(TAG, "app switch event failed", t);
            }
        });
    }

    /** 心法提交意图的入口（任意线程）。 */
    public void submit(XIntent x) {
        heartbeat.post("submit:" + x.xinfaId, () -> arbiter.submit(x));
    }

    /** 收回某个意图（任意线程）。收回的若是在显的那张，记一条 intent_closed。 */
    public void dismiss(String intentId) {
        heartbeat.post("dismiss", () -> {
            XIntent showing = arbiter.showing();
            arbiter.dismiss(intentId);
            if (showing != null && showing.id.equals(intentId)) {
                try {
                    ledger.append(EngineEvents.INTENT_CLOSED, null, showing.xinfaId,
                            new JSONObject().put("intent", intentId));
                } catch (Exception e) {
                    onError("intent_closed", e);
                }
            }
        });
    }

    /**
     * 触发事件入口（XINFA-BLOCKS 第 9 节 Engine.event）。类型见 EngineEvents。
     * 第 1 步只记进账本，供以后试运行重放；第 2 步起再交给 RuleRunner 挑心法。
     * 任意线程可调：这里只投递，写库在心跳线程上，出错由心跳兜住记 engine_error。
     */
    public void event(String type, String pkg, JSONObject data) {
        heartbeat.post("event:" + type, () -> {
            ledger.append(type, pkg, null, data);
            for (EventListener l : eventListeners) {
                try {
                    l.onEvent(type, pkg, data);
                } catch (Throwable t) {
                    onError("event_listener:" + type, t);
                }
            }
        });
    }

    /** 订阅仲裁结局。重复登记同一个对象只算一次。 */
    public void addDecisionListener(DecisionListener l) {
        if (l != null && !decisionListeners.contains(l)) decisionListeners.add(l);
    }

    /** 订阅触发事件（第 2 步起心法积木用）。重复登记同一个对象只算一次。 */
    public void addEventListener(EventListener l) {
        if (l != null && !eventListeners.contains(l)) eventListeners.add(l);
    }

    /**
     * 给服务、广播用的安全版：自己兜住全部异常，只写系统日志，绝不往外抛
     * （无障碍回调里抛出去会让服务停掉，见 7d735c3）。
     */
    public static void event(Context c, String type, String pkg, JSONObject data) {
        try {
            get(c).event(type, pkg, data);
        } catch (Throwable t) {
            Log.w(TAG, "event failed: " + type, t);
        }
    }

    /** 带一个任务 id 的事件（计时相关）。 */
    public static void taskEvent(Context c, String type, String taskId, String how) {
        try {
            JSONObject d = new JSONObject();
            if (taskId != null && !taskId.isEmpty()) d.put("task", taskId);
            if (how != null) d.put("how", how);
            event(c, type, null, d);
        } catch (Throwable t) {
            Log.w(TAG, "task event failed: " + type, t);
        }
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

    /** 心法积木的本机存储（specs / runs / vars）。读写放在心跳线程上。 */
    public BlockStore blockStore() { return blockStore; }

    /** 撤掉心跳上一个定时任务。 */
    public void cancelSchedule(String key) {
        heartbeat.cancel(key);
    }

    /** 在心跳线程上尽快执行（任意线程）。出错记 engine_error。 */
    public void post(String where, Runnable r) {
        heartbeat.post(where, r);
    }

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
        for (DecisionListener l : decisionListeners) {
            try {
                l.onDecision(x, d);
            } catch (Throwable t) {
                onError("decision_listener", t);
            }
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
    public static boolean inCall(Context c) {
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
