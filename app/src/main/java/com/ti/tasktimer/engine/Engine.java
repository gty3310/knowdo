package com.ti.tasktimer.engine;

import android.content.Context;
import android.media.AudioManager;
import android.util.Log;

import org.json.JSONObject;

/**
 * 新心法引擎的总装（第 1 步：地基）。一条心跳、一本账、一个仲裁出口。
 *
 * 第 1 步只铺地基：仲裁结果照常记账，但 Surface 暂为空实现，不接管任何现有弹窗；
 * 也没有任何旧代码调用它。第 2 步（到点睡觉竖切）才把真界面接上来。
 */
public final class Engine {

    private static final String TAG = "XinfaEngine";
    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final String KEY_PRUNE = "engine.prune";

    private static volatile Engine instance;

    private final Context app;
    private final Heartbeat heartbeat;
    private final Ledger ledger;
    private final Arbiter arbiter;

    public static Engine get(Context c) {
        Engine e = instance;
        if (e == null) {
            synchronized (Engine.class) {
                e = instance;
                if (e == null) instance = e = new Engine(c.getApplicationContext());
            }
        }
        return e;
    }

    private Engine(Context app) {
        this.app = app;
        this.ledger = new Ledger(app);
        this.heartbeat = new Heartbeat(at -> EngineAlarm.set(app, at), this::onError);
        this.arbiter = new Arbiter(NO_SURFACE, this::record, new Arbiter.World() {
            @Override public long now() { return System.currentTimeMillis(); }
            @Override public boolean inCall() { return Engine.inCall(app); }
            @Override public String situation() { return null; } // 情境由后续世界状态层提供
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

    public Heartbeat heartbeat() { return heartbeat; }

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

    /** 第 1 步：不出任何界面。 */
    private static final Arbiter.Surface NO_SURFACE = new Arbiter.Surface() {
        @Override public void show(XIntent x) { }
        @Override public void hide(XIntent x) { }
        @Override public void merge(XIntent showing, XIntent extra) { }
    };
}
