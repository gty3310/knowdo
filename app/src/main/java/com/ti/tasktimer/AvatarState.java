package com.ti.tasktimer;

import android.os.Handler;
import android.os.Looper;

/**
 * 小王阳明头像状态总线（v2.11.0）：聊天与任务侧只管「发生了什么事」，
 * 头像怎么动由注册进来的监听者（主界面 YangmingAvatar）决定。没有
 * 监听者时全部静默——悬浮窗、聊天页等其他宿主发事件不会出错，头像
 * 不在场就当没发生。
 *
 * 状态谱（用户 2026-11-29 亲定）：静置 idle／聆听 listening（正对用户、
 * 捧本子）／思考 thinking／说话 talking／打开聊天 openbook／收到消息
 * 点头 nod／埋头记录 writing／查资料 laptop／建知识库 bigbook／做完
 * 合本 closebook。
 *
 * laptop 与 bigbook 暂无自然触发点：素材已入包，外部先经 play(State)
 * 这个内部 API 预留入口切换，日后接真触发点时不用改总线形状。
 */
public final class AvatarState {

    public enum State {
        IDLE, LISTENING, THINKING, TALKING, OPENBOOK,
        NOD, WRITING, LAPTOP, BIGBOOK, CLOSEBOOK
    }

    public interface Listener {
        /** 用户发出一条消息（已落账，AI 回复未到）。 */
        void onUserSent();
        /** AI 回复到达并已显示。 */
        void onReplyArrived();
        /** 本轮回复失败/出错，等待结束。 */
        void onReplyFailed();
        /** 聊天提案真落库改动了任务（新建/改字段/批量建成）。 */
        void onTaskWritten();
        /** 一件任务被标为完成（主界面内的完成落点）。 */
        void onTaskCompleted();
        /** 预留内部 API 的直切请求（laptop/bigbook 等暂无触发点的状态）。 */
        void onPlay(State state);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Listener listener;

    private AvatarState() { }

    public static void register(Listener l) { listener = l; }

    public static void unregister(Listener l) {
        if (listener == l) listener = null;
    }

    private static void post(java.util.function.Consumer<Listener> fn) {
        if (listener == null) return;
        MAIN.post(() -> {
            Listener l = listener;
            if (l != null) fn.accept(l);
        });
    }

    public static void userSent() { post(Listener::onUserSent); }

    public static void replyArrived() { post(Listener::onReplyArrived); }

    public static void replyFailed() { post(Listener::onReplyFailed); }

    public static void taskWritten() { post(Listener::onTaskWritten); }

    public static void taskCompleted() { post(Listener::onTaskCompleted); }

    /** 预留内部 API：直接请求播某个状态（单播一次后回 base 态）。 */
    public static void play(final State state) {
        if (state == null) return;
        post(l -> l.onPlay(state));
    }
}
