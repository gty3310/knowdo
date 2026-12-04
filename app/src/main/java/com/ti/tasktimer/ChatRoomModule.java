package com.ti.tasktimer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * 聊天室模块（v2.21.0，用户 2026-12-04 亲定规矩的地基）：知行里所有
 * 提示页/提示框以后都用它拼——完整 ChatPanel（全历史、按场存、既有
 * 手势全套）＋场景卡区＋场景动作区＋场景上下文注入，每页只换这四样。
 *
 * 宿主接入面（Host）：
 * - scenePrompt()：给 AI 的场景提示，拼进 system prompt 尾
 * - 场景卡/动作钮：宿主往 panel().sceneSlot() / panel().actionSlot()
 *   里塞自己的 View（本模块不管内容）
 * - onAddTimeRequested：加时请求（秒或百分比）——过不过动机门由宿主
 *   按既有口径办，本模块只负责把「人话」翻成这个请求
 * - onDoneNextRequested / onStopAllRequested：宿主自己的收尾流程
 * - onActionCompleted(what)：模块侧动作（开始新任务/暂停/撤销）办成
 *   后的通知，宿主据此退场/刷新；what ∈ start_task/pause_current/undo
 *
 * 「说人话就办」的分工：用户消息先落账，再过本地意图钩子——
 * 在线时只跑规则层快检（纯字符串、同步）：命中可办的直接办，
 * 没命中放行走既有云端聊天＋提案机制；离线时规则层没意见再问
 * 小模型层（异步），还是没把握就把原话存离线队列（联网后补送）
 * 并摆任务清单兜底。AI 自己提议的动作不在本模块管辖，仍走提案卡。
 *
 * 卡片动作（清单点选、切换撤销）的执行体是静态的 wireCardActions，
 * 悬浮窗 ChatOverlay 也接同一份——办成后聊天转到哪个宿主都能接着办。
 */
public final class ChatRoomModule {

    public interface Host {
        /** 场景上下文注入（拼进 system prompt 尾）；没有返回 null。 */
        String scenePrompt();

        /** 加时请求：addSec>0 按秒；addPercent>0 按当前任务总时长百分比（宿主换算）。 */
        void onAddTimeRequested(int addSec, int addPercent);

        /** 「做完了，做下一个」：宿主走自己的完成＋找下一个流程。 */
        void onDoneNextRequested();

        /** 「今天到此为止」：宿主决定落点。 */
        void onStopAllRequested();

        /** 模块侧动作办成（start_task / pause_current / undo）：宿主退场或刷新。 */
        void onActionCompleted(String what);
    }

    private final Context ctx;
    private final ChatPanel panel;
    private final Host host;
    private final Handler ui = new Handler(Looper.getMainLooper());

    public ChatRoomModule(Context act, ViewGroup container, String sessionKey, Host host) {
        this.ctx = act;
        this.host = host;
        this.panel = new ChatPanel(act, container, false, sessionKey, false);
    }

    public ChatPanel panel() { return panel; }

    /** 接线：场景提示、本地意图钩子、卡片动作、离线队列补送、模型预热。 */
    public void attach() {
        panel.setScenePrompt(host.scenePrompt());
        wireCardActions(ctx, panel);
        panel.setLocalIntentHandler(this::onUserText);
        flushQueueIfOnline(ctx, panel);
        // 预热在后台：拼音表先载入（规则层同步调用时不卡），模型在位再开会话算前缀 KV
        new Thread(() -> {
            IntentText.ensurePinyin(ctx);
            try {
                LlmIntentEngine.get().prewarm(ctx,
                        IntentCoordinator.titlesOf(IntentCoordinator.candidateTasks(ctx)));
            } catch (Exception ignored) { }
        }, "chatroom-prewarm").start();
    }

    public void detach() { panel.detach(); }

    /**
     * 本地意图钩子（在 ChatPanel 发送路径里同步调）：返回 true＝本地接管。
     * 在线：规则层命中才接管，否则放行云端。离线：规则层命中即办；
     * 没命中接管下来异步问小模型，最终没把握走排队＋摆清单。
     */
    private boolean onUserText(final String text) {
        boolean online = IntentModel.isOnline(ctx);
        IntentCoordinator.Decision d = IntentCoordinator.decide(ctx, text, false);
        if (d.kind != IntentCoordinator.Kind.NONE) {
            perform(d);
            return true;
        }
        if (online) return false; // 放行：既有云端聊天＋提案机制
        // 离线且规则层无意见：异步问小模型
        new Thread(() -> {
            IntentCoordinator.Decision dd = IntentCoordinator.decide(ctx, text, true);
            ui.post(() -> {
                if (dd.kind != IntentCoordinator.Kind.NONE) {
                    perform(dd);
                } else {
                    OfflineIntentQueue.enqueue(ctx, panel.sessionKey(), text);
                    panel.appendAssistantText(Strings.chatroomQueuedMsg());
                    showFullList();
                }
            });
        }, "chatroom-intent").start();
        return true;
    }

    private void perform(IntentCoordinator.Decision d) {
        if (d == null || d.intent == null) return;
        switch (d.intent.action) {
            case "start_task":
                if (d.kind == IntentCoordinator.Kind.EXECUTE && d.task != null) {
                    startAndAnnounce(ctx, panel, d.task);
                    host.onActionCompleted("start_task");
                } else {
                    showList(d.listTasks);
                }
                break;
            case "list_tasks":
                showList(d.listTasks);
                break;
            case "add_time":
                host.onAddTimeRequested(d.addSec, d.addPercent);
                break;
            case "pause_current":
                TimerService.pauseTimer(ctx);
                panel.appendAssistantText(Strings.chatroomPausedMsg());
                host.onActionCompleted("pause_current");
                break;
            case "done_next":
                host.onDoneNextRequested();
                break;
            case "stop_all":
                host.onStopAllRequested();
                break;
            default:
                break;
        }
    }

    private void showList(List<TaskItem> tasks) {
        panel.appendLocalCard("", "tasklist", listPayload(tasks));
    }

    private void showFullList() {
        showList(IntentCoordinator.candidateTasks(ctx));
    }

    static String listPayload(List<TaskItem> tasks) {
        try {
            JSONObject o = new JSONObject();
            JSONArray arr = new JSONArray();
            if (tasks != null) {
                for (TaskItem t : tasks) {
                    JSONObject it = new JSONObject();
                    it.put("id", t.id);
                    it.put("title", t.title);
                    arr.put(it);
                }
            }
            o.put("tasks", arr);
            return o.toString();
        } catch (Exception e) {
            return "{\"tasks\":[]}";
        }
    }

    /** 开始一个任务并在聊天里留撤销卡（模块与悬浮窗共用同一份行为）。 */
    static void startAndAnnounce(Context ctx, ChatPanel panel, TaskItem task) {
        if (task == null) return;
        if (TaskSwitchActions.startTask(ctx, task)) {
            panel.appendLocalCard(Strings.chatroomStartedMsg(task.title),
                    "switch_undo", "{}");
        }
    }

    /**
     * 清单卡点选与切换撤销的统一接线：ChatOverlay 的面板也调这一份，
     * 保证办成后转到悬浮窗续聊时，卡还点得动、撤销还有效。
     */
    public static void wireCardActions(final Context ctx, final ChatPanel panel) {
        panel.setTaskPickListener(taskId -> {
            TaskItem t = new TaskStore(ctx).byId(taskId);
            if (t == null || t.deleted || t.isAi()) return;
            if (TimerState.isRunning(ctx)
                    && taskId.equals(String.valueOf(TimerState.taskId(ctx)))) return;
            panel.markLatestCardApplied("tasklist");
            startAndAnnounce(ctx, panel, t);
        });
        panel.setUndoSwitchListener(() -> {
            if (!TaskSwitchActions.canUndo(ctx)) return;
            String back = TaskSwitchActions.undo(ctx);
            panel.markLatestCardApplied("switch_undo");
            if (back != null && !back.isEmpty()) {
                panel.appendAssistantText(Strings.chatroomBackTo(back));
            }
        });
    }

    /**
     * 联网时把本场离线留言补送：留言原文已作为用户消息在历史里，
     * 补一次云端回复即可（上下文里都带着），送完清队列。
     */
    public static void flushQueueIfOnline(Context ctx, ChatPanel panel) {
        if (!IntentModel.isOnline(ctx)) return;
        List<OfflineIntentQueue.Item> items =
                OfflineIntentQueue.peek(ctx, panel.sessionKey());
        if (items.isEmpty()) return;
        for (OfflineIntentQueue.Item it : items) OfflineIntentQueue.remove(ctx, it);
        panel.resumeCloudReply();
    }
}
