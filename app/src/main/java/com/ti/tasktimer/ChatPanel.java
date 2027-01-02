package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 聊天界面组件（v1.24.0）：「聊聊」页签与结束页内嵌聊天区共用这一个实现，
 * ChatActivity 只是它的薄宿主（从任务编辑页进来时用）。三处共用同一条聊天
 * 主线（ChatStore.MAIN）、同一套发送/流式/提案卡代码，不另写第二份。
 *
 * 沿用 v1.22.0 起的纪律：AI 永远不能静默改任何东西——它给的任务增删改、
 * 排程、改设置都渲染成提案卡，用户点「应用」才走既有写路径落盘。
 * v1.24.0 扩展：knowdo-proposal 加 action（create/update/delete，删除卡红色
 * 「删除」钮）；新增 knowdo-setting 设置提案（白名单见 SettingProposal）；
 * system 提示注入《知行使用手册》摘要，能回答软件用法问题。
 * v1.99.0 扩展：knowdo-proposal 加 action=create_batch——一次说多件事，一张
 * 编号汇总卡、一次点「都加上」逐件落库；每件可带 assignee（给 AI 做）与
 * repeat/repeatWeekdays；缺项按单件默认补齐并在卡上标注；应用后编号↔taskId
 * 映射注入后续 system 提示，「第 X 个」可被引用。
 *
 * compact＝结束页内嵌模式：消息区定高、只显示主线最近几条；否则整页模式。
 */
public class ChatPanel {
    private static final int COMPACT_VISIBLE = 6;
    private static final int DANGER = Color.parseColor("#1D1D1B");

    private final Context act;
    private final boolean compact;
    private String historyKey;   // 本面板读写的历史键（v2.6.0 分键；v2.12.0 可 bindSession 换场）
    private final boolean readOnly;    // 只读回看（v2.6.0 demo 场次）：不发消息、不落账
    private final TaskStore store;
    private String taskId;                 // 当前在聊的任务（上下文），null＝没带任务
    private String lastModelId;            // 本轮实际模型（onModel 回报；v2.17.1 出卡失败留存时带上）
    private List<ChatStore.Msg> msgs = new ArrayList<>();

    private LinearLayout msgCol;
    private ScrollView scroll;
    private EditText input;
    private TextView sendBtn;
    private TextView modelLine;
    private TextView ctxLine;
    private TextView hintView;
    private boolean streaming = false;
    private boolean pendingReload = false;
    private boolean commentInFlight = false; // 建任务后评价在飞标记（v2.7.0）：防连点重复出评
    private Runnable hostFocusHook;        // v2.19.0：悬浮窗宿主（如 ChatOverlay）的置可聚焦钩子，消息选字/编辑重发前先调
    private Runnable onSendListener;       // v2.9.0：用户消息落账后回调（底部聊天 bar 据此涨高）
    // ---- v2.21.0 聊天室模块（ChatRoomModule）接入口 ----
    private LinearLayout sceneSlot;        // 场景卡区（上下文行下、消息区上，宿主插入）
    private LinearLayout actionSlot;       // 场景动作区（消息区与输入行之间，宿主插入）
    private boolean paging;                // 历史分页（上拉补页）：非 compact 面板启用
    private int renderFrom = 0;            // 分页渲染起点下标
    private static final int PAGE = 30;
    private Runnable onTopReached;         // 列表滚到顶回调（宿主补页或出场次卡）
    private boolean keepScrollOnce;        // 补页重画时不滚到底（位置由 loadOlder 校正）
    private boolean topGuard;              // 到顶回调防重入，宿主处理完调 resetTopGuard
    private LocalIntentHandler localIntentHandler; // 本地意图先行钩子（检查页离线/直办）
    private String scenePrompt = "";       // 场景上下文注入（拼进 system prompt 尾）
    private TaskPickListener taskPickListener;     // 清单卡点选回调
    private Runnable undoSwitchListener;           // 切换撤销卡回调

    /** 本地意图先行钩子：用户消息落账后、走云端前先问一句；返回 true＝本地已办，不再发云端。 */
    public interface LocalIntentHandler { boolean onUserText(String text); }
    /** 任务清单卡点选回调（宿主执行开始）。 */
    public interface TaskPickListener { void onPickTask(String taskId); }
    private java.util.function.Consumer<String> draftListener; // v2.9.0：草稿变更回调（bar 收起态镜像草稿）

    private final ChatStore.ChangeListener mainListener = () -> {
        if (streaming) { pendingReload = true; return; }
        reloadIfChanged();
    };

    public ChatPanel(Context act, ViewGroup container, boolean compact) {
        this(act, container, compact, ChatStore.MAIN, false);
    }

    /** 指定历史键的面板（v2.6.0）：demo 场次回看用分键＋只读，主线行为不变。 */
    public ChatPanel(Context act, ViewGroup container, boolean compact,
                     String historyKey, boolean readOnly) {
        this.act = act;
        this.compact = compact;
        this.historyKey = historyKey;
        this.readOnly = readOnly;
        this.store = new TaskStore(act);
        msgs = ChatStore.load(act, historyKey);
        buildUi(container);
        // v2.11.1：主线草稿跨宿主保持——输入即存 prefs，新建的主线面板
        // （主页 bar／设置页 bar／聊聊页签）打开时接上同一份草稿；发送时
        // 输入框清空、 watcher 自然把存档清掉。分键与只读面板不参与
        if (ChatStore.MAIN.equals(historyKey) && !readOnly && input != null) {
            String d = act.getSharedPreferences("chat_panel", Context.MODE_PRIVATE)
                    .getString("draft_main", "");
            if (d != null && !d.isEmpty()) {
                input.setText(d);
                input.setSelection(d.length());
            }
        }
        renderAll();
        if (ChatStore.MAIN.equals(historyKey)) ChatStore.addChangeListener(mainListener);
        else ChatStore.addKeyListener(historyKey, mainListener);
    }

    /** 本面板的落账：主线走 saveMain（带变更广播），分键历史只存盘；落账后更新场次活动时间。 */
    private void saveHistory() {
        if (ChatStore.MAIN.equals(historyKey)) ChatStore.saveMain(act, msgs);
        else ChatStore.save(act, historyKey, msgs);
        ChatSessions.touch(act, historyKey);
    }

    /** 组件不再使用时调（宿主销毁）：摘掉主线监听。 */
    public void detach() {
        ChatStore.removeChangeListener(mainListener);
        ChatStore.removeKeyListener(historyKey, mainListener);
    }

    // ---------------- v2.12.0：场次绑定 ----------------

    /** 本面板当前绑的场次键。 */
    public String sessionKey() { return historyKey; }

    /**
     * 换绑到另一场：重读该场历史、重画、换监听。只对可写面板有意义；
     * 主线草稿跨宿主保持只认主线，换到分场不带草稿。
     */
    public void bindSession(String key) {
        if (key == null || key.equals(historyKey) || readOnly) return;
        ChatStore.removeChangeListener(mainListener);
        ChatStore.removeKeyListener(historyKey, mainListener);
        boolean toMain = ChatStore.MAIN.equals(key);
        historyKey = key;
        msgs = ChatStore.load(act, historyKey);
        if (toMain) ChatStore.addChangeListener(mainListener);
        else ChatStore.addKeyListener(historyKey, mainListener);
        // 草稿隔离：主线草稿已随输入存 prefs；切到分场先清空输入框，
        // 切回主线时把存着的草稿接回来，别把主线的话误发进任务场
        if (input != null) {
            if (toMain) {
                String d = act.getSharedPreferences("chat_panel", Context.MODE_PRIVATE)
                        .getString("draft_main", "");
                input.setText(d == null ? "" : d);
            } else {
                input.setText("");
            }
            input.setSelection(input.getText().length());
        }
        renderAll();
        refreshCtxLine();
    }

    /** 标记本场已看（宿主在把面板展示给用户时调）。 */
    public void markSessionSeen() { ChatStore.markSeen(act, historyKey); }

    /** 切到这个任务上下文（问询页/编辑页带任务进来时）；传 null 清掉。 */
    public void setTaskContext(String id) {
        if (id != null && store.byId(id) == null) id = null; // 任务已删则不带上下文
        taskId = id;
        refreshCtxLine();
    }

    public String taskContext() { return taskId; }

    /** 页签切回来时调：主线若被别处（主动消息/结束页）改过，跟上最新。 */
    public void refresh() {
        reloadIfChanged();
        refreshCtxLine();
    }

    // ---------------- v2.9.0：底部聊天 bar 的小口 ----------------

    /** 用户消息落账后回调（发送涨高用）；只在真发送时触发，流式回复不算。 */
    public void setOnSendListener(Runnable r) { onSendListener = r; }

    /** 草稿（输入框现文字）变更回调：bar 收起态镜像显示同一份草稿。 */
    public void setDraftListener(java.util.function.Consumer<String> l) { draftListener = l; }

    public String draftText() { return input == null ? "" : input.getText().toString(); }

    public void setDraft(String s) {
        if (input == null) return;
        input.setText(s == null ? "" : s);
        input.setSelection(input.getText().length());
    }

    /** 悬浮窗宿主注册：本面板所在的窗口若默认不可聚焦（ChatOverlay），宿主给一个「置为可聚焦」的钩子；消息长按选字与编辑重发聚焦前会先调它。Activity 宿主不用设。 */
    public void setHostFocusHook(Runnable r) { hostFocusHook = r; }

    /**
     * 「编辑重发」（v2.19.0，用户亲定）：点自己已发的消息，把原文载回当前场
     * 输入框并聚焦，改完按发送走既有路径作新一条发出；原消息保留不动、
     * 不删不改历史。落点就是现有的草稿/输入框机制，不新开页面。
     */
    public void editResend(String text) {
        if (readOnly || text == null || input == null) return;
        if (hostFocusHook != null) hostFocusHook.run();
        setDraft(text);
        focusInput();
    }

    public void focusInput() {
        if (input == null) return;
        input.requestFocus();
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                        act.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(input,
                android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
    }

    public void defocusInput() {
        if (input == null) return;
        input.clearFocus();
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                        act.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    /** 往本面板历史尾部追加一条纯文字助手消息（本地拼装的摘要等用），落账＋重画。 */
    public void appendAssistantText(String text) {
        if (readOnly || text == null || text.isEmpty()) return;
        msgs.add(new ChatStore.Msg("assistant", text));
        trimHistory();
        saveHistory();
        renderAll();
    }

    /**
     * 把某件任务的活卡片亮进对话（v2.9.0「改现在的任务」快捷钮）：追加一条
     * 带 update 提案、状态已应用的助手消息——渲染层走既有活卡片路径
     * （ChatDynUi 绑定真实任务、点改写回），本方法不改任务数据本身。
     */
    public boolean presentTaskCard(String taskId, String leadText) {
        if (readOnly || taskId == null) return false;
        TaskItem t = store.byId(taskId);
        if (t == null || t.deleted) return false;
        try {
            JSONObject p = new JSONObject();
            p.put("action", "update");
            p.put("taskId", taskId);
            ChatStore.Msg m = new ChatStore.Msg("assistant", leadText == null ? "" : leadText);
            m.proposal = p.toString();
            m.propKind = "task";
            m.propState = ChatStore.PROP_APPLIED;
            msgs.add(m);
            trimHistory();
            saveHistory();
            renderAll();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------- v2.21.0：聊天室模块接入口 ----------------

    /** 场景卡区（消息区上方）：宿主把场景卡（如当前任务卡）插进来。 */
    public LinearLayout sceneSlot() { return sceneSlot; }

    /** 场景动作区（输入框上方）：宿主把动作钮排（如加时钮）插进来。 */
    public LinearLayout actionSlot() { return actionSlot; }

    /** 场景上下文注入：这段话拼进每次请求的 system prompt 末尾。 */
    public void setScenePrompt(String p) { scenePrompt = p == null ? "" : p; }

    public void setLocalIntentHandler(LocalIntentHandler h) { localIntentHandler = h; }
    public void setTaskPickListener(TaskPickListener l) { taskPickListener = l; }
    public void setUndoSwitchListener(Runnable r) { undoSwitchListener = r; }
    public void setOnTopReached(Runnable r) { onTopReached = r; }

    /** 到顶回调处理完调一下，允许下一次到顶再触发。 */
    public void resetTopGuard() { topGuard = false; }

    /** 启用历史分页：先只渲染最近一页，往上拉由宿主调 loadOlder 补页。 */
    public void enablePaging() {
        paging = true;
        renderFrom = Math.max(0, msgs.size() - PAGE);
        renderAll();
    }

    public boolean hasOlder() { return paging && renderFrom > 0; }
    public boolean atHistoryStart() { return !paging || renderFrom <= 0; }
    public int messageCount() { return msgs.size(); }

    /** 往前补一页历史并保持阅读位置（新增高度补回滚动量）。 */
    public void loadOlder() {
        if (!paging || renderFrom <= 0) return;
        final int hBefore = msgCol.getHeight();
        renderFrom = Math.max(0, renderFrom - PAGE);
        keepScrollOnce = true;
        renderAll();
        scroll.post(() -> scroll.scrollTo(0, Math.max(0, msgCol.getHeight() - hBefore)));
    }

    /**
     * 追加一张本地活卡片（任务清单/切换撤销）：payload 是卡片数据 JSON 原文，
     * 走 Msg.proposal 落账，按场存、重开还在。返回这条消息供宿主标记状态。
     */
    public ChatStore.Msg appendLocalCard(String text, String kind, String payloadJson) {
        if (readOnly) return null;
        ChatStore.Msg m = new ChatStore.Msg("assistant", text == null ? "" : text);
        m.proposal = payloadJson;
        m.propKind = kind;
        m.propState = ChatStore.PROP_PENDING;
        msgs.add(m);
        trimHistory();
        saveHistory();
        renderAll();
        return m;
    }

    /** 标记最近一张待办的某类卡片为已应用（清单点选/撤销后收起按钮）。 */
    public void markLatestCardApplied(String kind) {
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatStore.Msg m = msgs.get(i);
            if (kind.equals(m.propKind) && m.propState == ChatStore.PROP_PENDING) {
                m.propState = ChatStore.PROP_APPLIED;
                saveHistory();
                renderAll();
                return;
            }
        }
    }

    /** 卡片动作已执行：标记已应用并重画（清单卡点过、撤销已点都走这里）。 */
    public void markCardApplied(ChatStore.Msg m) {
        if (m == null) return;
        m.propState = ChatStore.PROP_APPLIED;
        saveHistory();
        renderAll();
    }

    /** 任务清单卡：点哪个开哪个（宿主经 TaskPickListener 执行）。 */
    private View buildTaskListCard(final ChatStore.Msg m) {
        LinearLayout card = newCard();
        card.addView(cardHead(Strings.chatroomPickTask(), Ui.accent(act)));
        try {
            JSONObject data = new JSONObject(m.proposal == null ? "{}" : m.proposal);
            JSONArray arr = data.optJSONArray("tasks");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    final String id = o.optString("id", "");
                    String title = o.optString("title", "");
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, dp(4), 0, dp(4));
                    TextView name = new TextView(act);
                    name.setText(title);
                    name.setTextSize(15);
                    name.setTextColor(Ui.text(act));
                    name.setLayoutParams(new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    row.addView(name);
                    if (m.propState != ChatStore.PROP_APPLIED && !readOnly) {
                        TextView go = cardBtn(Strings.chatroomStart(), true);
                        go.setOnClickListener(v -> {
                            if (taskPickListener != null) taskPickListener.onPickTask(id);
                        });
                        row.addView(go);
                    }
                    card.addView(row);
                }
            }
        } catch (Exception ignored) { }
        if (m.propState == ChatStore.PROP_APPLIED) {
            card.addView(stateText(Strings.chatroomStarted()));
        }
        return card;
    }

    /** 切换撤销卡：直办开始新任务后留的后悔药，点撤销回到切换前。 */
    private View buildSwitchUndoCard(final ChatStore.Msg m) {
        LinearLayout card = newCard();
        if (m.text != null && !m.text.isEmpty()) cardLine(card, m.text, true);
        if (m.propState == ChatStore.PROP_APPLIED) {
            card.addView(stateText(Strings.chatroomUndone()));
        } else if (!readOnly) {
            TextView undo = cardBtn(Strings.chatroomUndoSwitch(), false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(6), 0, 0);
            undo.setLayoutParams(lp);
            undo.setOnClickListener(v -> {
                if (undoSwitchListener != null) undoSwitchListener.run();
            });
            card.addView(undo);
        }
        return card;
    }

    private void reloadIfChanged() {
        List<ChatStore.Msg> fresh = ChatStore.load(act, historyKey);
        if (sameTail(fresh)) return;
        msgs = fresh;
        renderAll();
    }

    /** 只比条数与最后一条的关键字段：自己刚存盘的那份与内存一致，不重画。 */
    private boolean sameTail(List<ChatStore.Msg> fresh) {
        if (fresh.size() != msgs.size()) return false;
        if (fresh.isEmpty()) return true;
        ChatStore.Msg a = fresh.get(fresh.size() - 1);
        ChatStore.Msg b = msgs.get(msgs.size() - 1);
        return eq(a.text, b.text) && eq(a.proposal, b.proposal)
                && a.propState == b.propState && eq(a.origin, b.origin);
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private int dp(int v) {
        return (int) (v * act.getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) { Toast.makeText(act, s, Toast.LENGTH_LONG).show(); }
    private boolean en() { return Strings.en(); }

    // ---------------- 界面 ----------------

    private void buildUi(ViewGroup container) {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(act));
        container.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 上下文行：带任务进来时小字注明在聊哪个任务，可点 ✕ 清掉（整页模式才有意义，紧凑模式也留）
        ctxLine = new TextView(act);
        ctxLine.setTextSize(12);
        ctxLine.setTextColor(Ui.link(act));
        ctxLine.setPadding(dp(20), dp(8), dp(20), 0);
        root.addView(ctxLine);
        refreshCtxLine();

        // v2.21.0：场景卡区（宿主如检查页把当前任务卡插这里）
        sceneSlot = new LinearLayout(act);
        sceneSlot.setOrientation(LinearLayout.VERTICAL);
        root.addView(sceneSlot);

        modelLine = new TextView(act);
        modelLine.setText(en() ? "Replies appear as they are written"
                : "回复会边写边显示");
        modelLine.setTextSize(11);
        modelLine.setTextColor(Ui.sub(act));
        modelLine.setPadding(dp(20), dp(3), dp(20), dp(8));
        root.addView(modelLine);

        View line = new View(act);
        line.setBackgroundColor(Ui.line(act));
        root.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));

        // 消息区
        scroll = new ScrollView(act);
        if (compact) {
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(176)));
        } else {
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        }
        msgCol = new LinearLayout(act);
        msgCol.setOrientation(LinearLayout.VERTICAL);
        msgCol.setPadding(dp(20), dp(12), dp(20), dp(16));
        scroll.addView(msgCol);
        // v2.21.0：滚到顶通知宿主（分页补页/场次卡都挂这一个口，拖柄在窗外不经列表）
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (y <= 0 && onTopReached != null && !topGuard) {
                topGuard = true;
                onTopReached.run();
            }
        });
        root.addView(scroll);

        // v2.21.0：场景动作区（宿主如检查页把加时钮排插这里，在输入框上方）
        actionSlot = new LinearLayout(act);
        actionSlot.setOrientation(LinearLayout.VERTICAL);
        root.addView(actionSlot);

        hintView = new TextView(act);
        hintView.setTextSize(14);
        hintView.setTextColor(Ui.sub(act));
        hintView.setLineSpacing(0, 1.35f);

        // 输入行
        View line2 = new View(act);
        line2.setBackgroundColor(Ui.line(act));
        root.addView(line2, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        LinearLayout inputRow = new LinearLayout(act);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.BOTTOM);
        inputRow.setPadding(dp(16), dp(10), dp(16), dp(14));
        input = new EditText(act);
        input.setHint(en() ? "Say whatever is on your mind" : "想到什么就说什么");
        input.setTextSize(16);
        input.setMaxLines(4);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        input.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) { onSend(); return true; }
            return false;
        });
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                if (ChatStore.MAIN.equals(historyKey) && !readOnly) {
                    act.getSharedPreferences("chat_panel", Context.MODE_PRIVATE)
                            .edit().putString("draft_main", s.toString()).apply();
                }
                if (draftListener != null) draftListener.accept(s.toString());
            }
        });
        inputRow.addView(input);
        if (readOnly) {
            // 演示回看：输入框置灰，发送只给提示，不真发、不落账
            input.setEnabled(false);
            input.setHint(Strings.chatDemoReadonlyHint());
        }
        sendBtn = new TextView(act);
        sendBtn.setText(en() ? "Send" : "发送");
        sendBtn.setTextSize(16);
        sendBtn.setTextColor(Ui.accent(act));
        sendBtn.setTypeface(sendBtn.getTypeface(), Typeface.BOLD);
        sendBtn.setPadding(dp(14), dp(8), dp(2), dp(8));
        sendBtn.setOnClickListener(v -> onSend());
        inputRow.addView(sendBtn);
        root.addView(inputRow);
    }

    private void refreshCtxLine() {
        if (ctxLine == null) return;
        TaskItem t = taskId == null ? null : store.byId(taskId);
        if (t == null) {
            taskId = null;
            ctxLine.setVisibility(View.GONE);
            ctxLine.setOnClickListener(null);
            return;
        }
        ctxLine.setVisibility(View.VISIBLE);
        ctxLine.setText((en() ? "Talking about: " : "正在聊：") + t.title
                + (en() ? "  (tap to clear)" : "（点这里取消）"));
        ctxLine.setOnClickListener(v -> { taskId = null; refreshCtxLine(); });
    }

    private void refreshHint() {
        if (msgs.isEmpty() && hintView.getParent() == null) {
            hintView.setText(en()
                    ? "Say what feels off — a task too big, too vague, at the wrong time. "
                      + "It can suggest creating, changing or deleting tasks, rescheduling your day, "
                      + "or changing a setting: everything lands as a suggestion card first, "
                      + "and nothing changes unless you tap Apply. You can also ask how anything in this app works"
                    : "把别扭的地方说给它听——任务太大、太糊、时机不对，都行。"
                      + "它能建议新建、修改、删除任务，能帮你重排今天，也能帮你改设置；"
                      + "但都先出提案卡，你点「应用」才生效，它不会自己动你的东西。"
                      + "软件哪里不会用，也可以直接问它");
            msgCol.addView(hintView, 0);
        } else if (!msgs.isEmpty() && hintView.getParent() != null) {
            msgCol.removeView(hintView);
        }
    }

    private void scrollToBottom() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    // ---------------- 消息渲染 ----------------

    private void renderAll() {
        msgCol.removeAllViews();
        if (hintView.getParent() != null) ((ViewGroup) hintView.getParent()).removeView(hintView);
        int from = compact ? Math.max(0, msgs.size() - COMPACT_VISIBLE)
                : (paging ? renderFrom : 0);
        for (int i = from; i < msgs.size(); i++) renderMsg(msgs.get(i));
        refreshHint();
        if (!keepScrollOnce) scrollToBottom();
        keepScrollOnce = false;
    }

    private TextView bubbleUser(String text) {
        TextView tv = new TextView(act);
        tv.setText(text);
        tv.setTextSize(16);
        tv.setTextColor(Ui.text(act));
        tv.setLineSpacing(0, 1.3f);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(Ui.muted(act));
        tv.setBackground(g);
        tv.setPadding(dp(14), dp(10), dp(14), dp(10));
        return tv;
    }

    private void renderMsg(ChatStore.Msg m) {
        if ("user".equals(m.role)) {
            LinearLayout wrap = new LinearLayout(act);
            wrap.setGravity(Gravity.END);
            wrap.setPadding(0, dp(6), 0, dp(6));
            TextView tv = bubbleUser(m.text);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(56);
            tv.setLayoutParams(lp);
            // 自己发的消息：轻点直接载回输入框改了重发（只读面板仍走复制浮层），长按选字同 AI 消息
            if (readOnly) {
                MsgGestures.attach(act, tv, m.text, hostFocusHook);
            } else {
                MsgGestures.attachOwn(act, tv, m.text, () -> editResend(m.text), hostFocusHook);
            }
            wrap.addView(tv);
            msgCol.addView(wrap);
        } else {
            // 主动消息的来源小字（分神时/超时时）：极小、次级色，不抢眼
            String originLabel = ChatStore.originLabel(m.origin);
            if (originLabel != null) {
                TextView tag = new TextView(act);
                tag.setText(originLabel);
                tag.setTextSize(10.5f);
                tag.setTextColor(Ui.sub(act));
                tag.setPadding(dp(2), dp(8), 0, 0);
                msgCol.addView(tag);
            }
            TextView tv = new TextView(act);
            // 显示层渲染 Markdown（MdText），落盘原文一字不动；复制仍取原文
            tv.setText(MdText.render(act, m.text));
            tv.setTextSize(16);
            tv.setTextColor(Ui.text(act));
            tv.setLineSpacing(0, 1.35f);
            tv.setPadding(dp(2), dp(4), dp(24), dp(6));
            tv.setMovementMethod(LinkMovementMethod.getInstance());
            MsgGestures.attach(act, tv, m.text, hostFocusHook); // 轻点复制浮层／长按选字（见 MsgGestures）
            msgCol.addView(tv);
            if (m.proposal != null) {
                if ("schedule".equals(m.propKind)) msgCol.addView(buildScheduleCard(m));
                else if ("setting".equals(m.propKind)) msgCol.addView(buildSettingCard(m));
                else if ("tasklist".equals(m.propKind)) msgCol.addView(buildTaskListCard(m));
                else if ("clarify".equals(m.propKind)) msgCol.addView(buildClarifyCard(m));
                else if ("switch_undo".equals(m.propKind)) msgCol.addView(buildSwitchUndoCard(m));
                else msgCol.addView(buildProposalCard(m));
            }
            // v2.13.2：围栏出现但卡没生成——正文尾行已明说，这里再给一个
            // 「重新生成」钮，把上一条用户消息原样重发（只读面板不给，点了也没路可走）
            if (m.propFailed && !readOnly) {
                TextView regen = cardBtn(Strings.chatRegenerate(), false);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.setMargins(0, dp(2), 0, dp(8));
                regen.setLayoutParams(rlp);
                regen.setOnClickListener(v -> regenerateFor(m));
                msgCol.addView(regen);
            }
        }
    }

    private LinearLayout newCard() {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(Ui.surface(act));
        g.setStroke(1, Ui.line(act));
        card.setBackground(g);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, dp(4), 0, dp(10));
        card.setLayoutParams(clp);
        return card;
    }

    private TextView cardHead(String s, int color) {
        TextView head = new TextView(act);
        head.setText(s);
        head.setTextSize(13);
        head.setTextColor(color);
        head.setTypeface(head.getTypeface(), Typeface.BOLD);
        return head;
    }

    private void cardLine(LinearLayout card, String s, boolean bold) {
        TextView line = new TextView(act);
        line.setText(s);
        line.setTextSize(15);
        line.setTextColor(Ui.text(act));
        if (bold) line.setTypeface(line.getTypeface(), Typeface.BOLD);
        line.setPadding(0, dp(3), 0, 0);
        card.addView(line);
    }

    private TextView stateText(String s) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(Ui.sub(act));
        return t;
    }

    private TextView cardBtn(String s, boolean primary) {
        return cardBtn(s, primary ? Ui.accent(act) : 0, primary);
    }

    private TextView cardBtnDanger(String s) {
        return cardBtn(s, DANGER, true);
    }

    private TextView cardBtn(String s, int fill, boolean primary) {
        TextView b = new TextView(act);
        b.setText(s);
        b.setTextSize(14);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(8), dp(18), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(17));
        if (primary) {
            g.setColor(fill);
            b.setTextColor(Ui.onAccent(act));
        } else {
            g.setColor(Ui.surface(act));
            g.setStroke(1, Ui.line(act));
            b.setTextColor(Ui.text(act));
        }
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(10), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /** 卡片底部按钮区＋状态渲染（三类卡共用）：待决定出双钮，应用/忽略后出状态字。 */
    private LinearLayout cardBtnRow(final ChatStore.Msg m, final String appliedText,
                                    final String dismissedText, final String applyLabel,
                                    final boolean danger, final CardApply applyFn) {
        final LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(10), 0, 0);
        final Runnable[] renderState = new Runnable[1];
        renderState[0] = () -> {
            btnRow.removeAllViews();
            if (m.propState == ChatStore.PROP_APPLIED) {
                btnRow.addView(stateText(appliedText));
            } else if (m.propState == ChatStore.PROP_DISMISSED) {
                btnRow.addView(stateText(dismissedText));
            } else {
                TextView apply = danger ? cardBtnDanger(applyLabel) : cardBtn(applyLabel, true);
                apply.setOnClickListener(v -> {
                    if (applyFn.run()) {
                        m.propState = ChatStore.PROP_APPLIED;
                        saveHistory();
                    }
                    renderState[0].run();
                });
                btnRow.addView(apply);
                TextView dismiss = cardBtn(en() ? "No, thanks" : "不用", false);
                dismiss.setOnClickListener(v -> {
                    m.propState = ChatStore.PROP_DISMISSED;
                    saveHistory();
                    renderState[0].run();
                });
                btnRow.addView(dismiss);
            }
        };
        renderState[0].run();
        return btnRow;
    }

    private interface CardApply { boolean run(); }

    // ---------------- 任务提案卡（新建/修改/删除） ----------------

    /** 任务提案卡：action 决定卡面与应用动作。删除卡红色「删除」钮＋任务名加粗，一眼知道是删除。 */
    private View buildProposalCard(final ChatStore.Msg m) {
        String action = proposalAction(m.proposal);
        if ("create_batch".equals(action)) return buildBatchCard(m);
        // v2.3.0：已应用的 create/update 提案改渲染活卡片——绑定真实任务，
        // 滚回来还是同一张卡、可继续改；绑定缺失时落回下面的静态渲染兜底
        if (m.propState == ChatStore.PROP_APPLIED
                && ("create".equals(action) || "update".equals(action))) {
            String liveId = null;
            if ("create".equals(action)) {
                try {
                    String cid = new JSONObject(m.proposal).optString("createdId", "");
                    if (!cid.isEmpty()) liveId = cid;
                } catch (Exception ignored) { }
            } else {
                TaskItem tg = proposalTarget(m.proposal);
                if (tg != null) liveId = tg.id;
            }
            if (liveId != null) {
                View live = ChatDynUi.buildGroup(act, store,
                        java.util.Collections.singletonList(liveId));
                if (live != null) return live;
            }
        }
        final LinearLayout card = newCard();
        if ("delete".equals(action)) {
            card.addView(cardHead(en() ? "Suggested deletion" : "它建议删掉这个任务", DANGER));
            TaskItem target = proposalTarget(m.proposal);
            cardLine(card, (en() ? "Delete \"" : "删除「")
                    + (target != null ? target.title : proposalTitle(m.proposal))
                    + (en() ? "\"" : "」"), true);
            cardLine(card, en() ? "Deleting removes it from the list (it stays in sync records as deleted)"
                    : "删掉后它就从任务列表里消失", false);
            card.addView(cardBtnRow(m,
                    en() ? "Deleted" : "已删除",
                    en() ? "Kept — the task is still there" : "没删，任务还在",
                    en() ? "Delete" : "删除", true,
                    () -> applyProposal(m)));
            return card;
        }
        if ("create".equals(action)) {
            card.addView(cardHead(en() ? "Suggested new task" : "它建议新建一个任务", Ui.accent(act)));
            for (String s : proposalSummary(m.proposal, true)) cardLine(card, "· " + s, false);
            card.addView(cardBtnRow(m,
                    en() ? "Created" : "已建好，回任务列表就能看到",
                    en() ? "Not created" : "没建，什么也没动",
                    en() ? "Apply" : "应用", false,
                    () -> applyProposal(m)));
            return card;
        }
        card.addView(cardHead(en() ? "Suggested change" : "它建议这样改", Ui.accent(act)));
        for (String s : proposalSummary(m.proposal, false)) cardLine(card, "· " + s, false);
        card.addView(cardBtnRow(m,
                en() ? "Applied" : "已按这个改过了",
                en() ? "Left as it was" : "没采用，任务没动",
                en() ? "Apply" : "应用", false,
                () -> applyProposal(m)));
        return card;
    }

    /**
     * 批量新建卡（v1.99.0）：卡面就是编号汇总——逐件编号＋标题＋关键字段，
     * 缺项按默认补的在行尾标明补了哪几项，没收的件在卡尾单列原因。点「都加上」
     * 逐件落库（applyBatchProposal），应用后整卡重画：建成/失败都留在原编号行上。
     */
    private View buildBatchCard(final ChatStore.Msg m) {
        // v2.3.0：已应用的批量提案改渲染一组活卡片（每件按 createdId 绑定真实任务，
        // dropped/failed 件不入组）；待决态与无绑定时走下面 v2.2.0 的原渲染
        if (m.propState == ChatStore.PROP_APPLIED) {
            List<String> liveIds = new ArrayList<>();
            try {
                JSONArray arr0 = new JSONObject(m.proposal).optJSONArray("tasks");
                if (arr0 != null) {
                    for (int i = 0; i < arr0.length(); i++) {
                        JSONObject o = arr0.optJSONObject(i);
                        if (o == null || o.optBoolean("dropped") || o.optBoolean("failed")) continue;
                        String cid = o.optString("createdId", "");
                        if (!cid.isEmpty()) liveIds.add(cid);
                    }
                }
            } catch (Exception ignored) { }
            if (!liveIds.isEmpty()) {
                View live = ChatDynUi.buildGroup(act, store, liveIds);
                if (live != null) return live;
            }
        }
        final LinearLayout card = newCard();
        JSONObject batchP = null;
        JSONArray arr = null;
        JSONArray skipped = null;
        try {
            batchP = new JSONObject(m.proposal);
            arr = batchP.optJSONArray("tasks");
            skipped = batchP.optJSONArray("skipped");
        } catch (Exception ignored) { }
        final JSONObject fBatchP = batchP;
        boolean applied = m.propState == ChatStore.PROP_APPLIED;
        card.addView(cardHead(applied
                ? (en() ? "New tasks created" : "已建好的任务")
                : (en() ? "Suggested new tasks" : "它建议一次新建这些任务"), Ui.accent(act)));
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                final JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                // v2.2.0：待决态逐件可「去掉」——标 dropped 留在原编号行（编号不
                // 漂移），应用时跳过；去掉是用户自己的删减，不是失败，不标 failed
                boolean dropped = o.optBoolean("dropped", false);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.TOP);
                LinearLayout texts = new LinearLayout(act);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                TextView titleTv = new TextView(act);
                titleTv.setText((i + 1) + "、" + o.optString("title", ""));
                titleTv.setTextSize(15);
                titleTv.setTypeface(titleTv.getTypeface(), Typeface.BOLD);
                titleTv.setTextColor(dropped ? Ui.sub(act) : Ui.text(act));
                titleTv.setPadding(0, dp(3), 0, 0);
                texts.addView(titleTv);
                TextView detailTv = new TextView(act);
                detailTv.setText("　　" + batchItemDetail(o));
                detailTv.setTextSize(15);
                detailTv.setTextColor(dropped ? Ui.sub(act) : Ui.text(act));
                detailTv.setPadding(0, dp(3), 0, 0);
                texts.addView(detailTv);
                row.addView(texts);
                if (m.propState == ChatStore.PROP_PENDING) {
                    if (dropped) {
                        row.addView(stateText(en() ? "Removed" : "已去掉"));
                    } else {
                        TextView drop = cardBtn(en() ? "Remove" : "去掉", false);
                        drop.setTextSize(12.5f);
                        drop.setOnClickListener(v -> {
                            try { o.put("dropped", true); } catch (Exception ignored) { }
                            if (fBatchP != null) m.proposal = fBatchP.toString();
                            saveHistory();
                            renderAll();
                        });
                        row.addView(drop);
                    }
                }
                card.addView(row);
            }
        }
        if (skipped != null) {
            for (int i = 0; i < skipped.length(); i++) {
                JSONObject sk = skipped.optJSONObject(i);
                if (sk == null) continue;
                String reason = "overflow".equals(sk.optString("reason", ""))
                        ? (en() ? "over the one-batch limit" : "超过一批上限")
                        : (en() ? "no title" : "没写标题");
                TextView st = stateText((en() ? "Item " : "第 ") + sk.optInt("index", 0)
                        + (en() ? " was left out (" : " 件没收下，没建（") + reason
                        + (en() ? ")" : "）"));
                st.setPadding(0, dp(4), 0, 0);
                card.addView(st);
            }
        }
        final LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(10), 0, 0);
        card.addView(btnRow);
        final Runnable[] renderState = new Runnable[1];
        renderState[0] = () -> {
            btnRow.removeAllViews();
            if (m.propState == ChatStore.PROP_APPLIED) {
                int made = 0, failed = 0;
                try {
                    JSONArray a2 = new JSONObject(m.proposal).optJSONArray("tasks");
                    if (a2 != null) {
                        for (int i = 0; i < a2.length(); i++) {
                            JSONObject o = a2.optJSONObject(i);
                            if (o == null) continue;
                            if (!o.optString("createdId", "").isEmpty()) made++;
                            else if (o.optBoolean("failed", false)) failed++;
                        }
                    }
                } catch (Exception ignored) { }
                btnRow.addView(stateText((en() ? "Created " : "已建好 ") + made
                        + (en() ? " — find them in the task list" : " 件，回任务列表就能看到")
                        + (failed > 0
                            ? (en() ? "; " + failed + " could not be created (noted above)"
                                    : "；" + failed + " 件没建成，已在上面标出")
                            : "")));
            } else if (m.propState == ChatStore.PROP_DISMISSED) {
                btnRow.addView(stateText(en() ? "Not created" : "没建，什么也没动"));
            } else {
                int remaining = 0;
                try {
                    JSONArray a2 = new JSONObject(m.proposal).optJSONArray("tasks");
                    if (a2 != null) {
                        for (int i = 0; i < a2.length(); i++) {
                            JSONObject o = a2.optJSONObject(i);
                            if (o != null && !o.optBoolean("dropped", false)
                                    && !o.optString("title", "").trim().isEmpty()) remaining++;
                        }
                    }
                } catch (Exception ignored) { }
                if (remaining == 0) {
                    btnRow.addView(stateText(en() ? "All removed — nothing to create" : "都去掉了，没建"));
                } else {
                    TextView apply = cardBtn(en() ? "Add all" : "都加上", true);
                    apply.setOnClickListener(v -> {
                        if (applyBatchProposal(m)) {
                            m.propState = ChatStore.PROP_APPLIED;
                            saveHistory();
                            renderAll(); // 整卡重画：失败件要在原编号行上标出来
                        } else {
                            toast(en() ? "None of them could be created" : "一件也没建成");
                            renderState[0].run();
                        }
                    });
                    btnRow.addView(apply);
                }
                TextView dismiss = cardBtn(en() ? "No, thanks" : "不用", false);
                dismiss.setOnClickListener(v -> {
                    m.propState = ChatStore.PROP_DISMISSED;
                    saveHistory();
                    renderState[0].run();
                });
                btnRow.addView(dismiss);
            }
        };
        renderState[0].run();
        return card;
    }

    /** 批量卡里一件的明细行：时长/子任务 · 优先级 · 重复 · 截止 · 给 AI 做＋默认补标注＋失败标注。 */
    private String batchItemDetail(JSONObject o) {
        List<String> parts = new ArrayList<>();
        JSONArray subs = o.optJSONArray("subtasks");
        if (subs != null && subs.length() > 0) {
            int total = 0, cnt = 0;
            for (int i = 0; i < subs.length(); i++) {
                JSONObject s = subs.optJSONObject(i);
                if (s == null) continue;
                cnt++;
                total += Math.max(1, s.optInt("minutes", 5));
            }
            parts.add((en() ? "Split into " : "拆成 ") + cnt
                    + (en() ? " subtasks, " : " 个子任务，共 ") + total + (en() ? " min" : " 分钟"));
        } else {
            parts.add(Math.max(1, o.optInt("durationMinutes", 30)) + (en() ? " min" : " 分钟"));
        }
        parts.add(TaskItem.priorityLabel(o.optString("priority", ""), en()));
        String rp = o.optString("repeat", "");
        if ("daily".equals(rp)) {
            parts.add(en() ? "Daily" : "每天重复");
        } else if ("weekly".equals(rp)) {
            StringBuilder days = new StringBuilder();
            JSONArray wd = o.optJSONArray("repeatWeekdays");
            if (wd != null) {
                String[] zh = {"", "一", "二", "三", "四", "五", "六", "日"};
                String[] enD = {"", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
                for (int i = 0; i < wd.length(); i++) {
                    int d = wd.optInt(i, 0);
                    if (d < 1 || d > 7) continue;
                    if (days.length() > 0) days.append(en() ? " " : "、");
                    days.append(en() ? enD[d] : zh[d]);
                }
            }
            parts.add((en() ? "Weekly " : "每周") + days);
        }
        String dl = o.optString("deadline", "");
        if (!dl.isEmpty()) parts.add((en() ? "Due " : "截止 ") + dl);
        if ("ai".equals(o.optString("assignee", ""))) {
            parts.add(en() ? "For the AI" : "给 AI 做");
        }
        StringBuilder sb = new StringBuilder();
        for (String s : parts) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(s);
        }
        JSONArray defs = o.optJSONArray("_defaults");
        if (defs != null && defs.length() > 0) {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < defs.length(); i++) {
                String d = defs.optString(i, "");
                if ("durationMinutes".equals(d)) names.add(en() ? "length" : "时长");
                else if ("priority".equals(d)) names.add(en() ? "priority" : "优先级");
                else if ("repeat".equals(d)) names.add(en() ? "repeat (no weekdays, left off)"
                        : "重复（没给星期几，没设上）");
            }
            if (!names.isEmpty()) {
                sb.append(en() ? " (defaulted: " : "（按默认补：");
                for (int i = 0; i < names.size(); i++) {
                    if (i > 0) sb.append("、");
                    sb.append(names.get(i));
                }
                sb.append(en() ? ")" : "）");
            }
        }
        if (o.optBoolean("failed", false)) {
            sb.append(en() ? " — could not be created" : " —— 这件没建成");
        }
        if (scenePrompt != null && !scenePrompt.isEmpty()) {
            sb.append("\n\n").append(scenePrompt);
        }
        return sb.toString();
    }

    /**
     * 应用批量新建提案（v1.99.0）：逐件走单件 create 的同一条路（TaskItem.create
     * ＋applyFieldsTo＋store.add，本地先行、既有同步通道），逐件容错——某件落库
     * 抛错只给该件标 failed 跳过，不回滚已建的。每件的 createdId/failed 写回提案
     * JSON，编号与任务的对应关系随消息持久化（后续按编号引用靠它）。返回是否
     * 至少建成一件。
     */
    private boolean applyBatchProposal(ChatStore.Msg m) {
        final JSONObject p;
        try { p = new JSONObject(m.proposal); } catch (Exception e) { return false; }
        JSONArray arr = p.optJSONArray("tasks");
        if (arr == null || arr.length() == 0) return false;
        store.load();
        int made = 0;
        final List<TaskItem> created = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if (o.optBoolean("dropped", false)) continue; // 用户在卡上去掉的件，不建也不算失败
            String title = o.optString("title", "").trim();
            if (title.isEmpty()) {
                try { o.put("failed", true); } catch (Exception ignored) { }
                continue;
            }
            try {
                TaskItem t = TaskItem.create(title);
                applyFieldsTo(t, o, true);
                t.scenarios = new ArrayList<>(WorkEnv.checkedScenarios(act, new ArrayList<String>(), t.scenarios));
                if (ForceMode.forced(t.scenarios)) ForceExitPicker.askStepPermission(act);
                t.touch();
                store.add(t);
                o.put("createdId", t.id);
                created.add(t);
                made++;
            } catch (Exception e) {
                try { o.put("failed", true); } catch (Exception ignored) { }
            }
        }
        if (made > 0) {
            m.proposal = p.toString();
            StartReminder.reschedule(act, store);
            toast((en() ? "Created " : "已建好 ") + made
                    + (en() ? " — find them in the task list" : " 件，回任务列表就能看到"));
            maybePostCreateComment(created);
            AvatarState.taskWritten(); // v2.11.0：真落库了，小王阳明埋头记一笔
        }
        return made > 0;
    }

    private String proposalAction(String proposalJson) {
        try {
            String a = new JSONObject(proposalJson).optString("action", "update");
            if ("create".equals(a) || "delete".equals(a) || "create_batch".equals(a)) return a;
        } catch (Exception ignored) { }
        return "update";
    }

    private String proposalTitle(String proposalJson) {
        try {
            return new JSONObject(proposalJson).optString("title", "");
        } catch (Exception ignored) { return ""; }
    }

    /** 提案的目标任务：解析时已把 taskId 规范化进提案 JSON；缺失时退回本面板的上下文任务。 */
    private TaskItem proposalTarget(String proposalJson) {
        String tid = null;
        try { tid = new JSONObject(proposalJson).optString("taskId", ""); } catch (Exception ignored) { }
        if (tid == null || tid.isEmpty()) tid = taskId;
        if (tid == null || tid.isEmpty()) return null;
        return store.byId(tid);
    }

    /**
     * 把提案 JSON 读成人话概要（标题／时长／子任务／开始／截止／优先级，只列真要改的项）。
     * v2.2.0：update 且目标任务还在时改对照式——每项写清「旧值 → 新值」，
     * 用户点应用前一眼看清到底改了什么；目标已删则退回只列新值的旧画法。
     */
    private void envLines(JSONObject p, List<String> lines) {
        String env = p.optString("env", "").trim();
        if (!env.isEmpty()) lines.add((en() ? "Environment: " : "工作环境：") + env);
        if (p.optBoolean("force")) lines.add(Strings.forceOption());
    }

    private List<String> proposalSummary(String proposalJson, boolean creating) {
        List<String> lines = new ArrayList<>();
        try {
            JSONObject p = new JSONObject(proposalJson);
            TaskItem target = creating ? null : proposalTarget(proposalJson);
            if (target != null) {
                if (p.has("title") && !p.optString("title").trim().isEmpty()) {
                    lines.add((en() ? "Title: \"" : "标题：「") + target.title
                            + (en() ? "\" → \"" : "」→「") + p.optString("title").trim()
                            + (en() ? "\"" : "」"));
                }
                if (p.has("priority") && !p.optString("priority").trim().isEmpty()) {
                    lines.add((en() ? "Priority: " : "优先级：")
                            + TaskItem.priorityLabel(target.priority, en())
                            + " → " + TaskItem.priorityLabel(p.optString("priority").trim(), en()));
                }
                JSONArray subs = p.optJSONArray("subtasks");
                if (subs != null && subs.length() > 0) {
                    int total = 0;
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < subs.length(); i++) {
                        JSONObject s = subs.optJSONObject(i);
                        if (s == null) continue;
                        int min = Math.max(1, s.optInt("minutes", 5));
                        total += min;
                        if (sb.length() > 0) sb.append(en() ? "; " : "；");
                        sb.append(s.optString("title", "")).append(" ").append(min)
                                .append(en() ? " min" : " 分钟");
                    }
                    lines.add((en() ? "Split into subtasks (" : "拆成子任务（共 ") + total
                            + (en() ? " min): " : " 分钟）：") + sb);
                } else if (p.has("durationMinutes")) {
                    lines.add((en() ? "Length: " : "时长：") + target.durationMinutes
                            + (en() ? " min → " : " 分钟 → ") + Math.max(1, p.optInt("durationMinutes", 0))
                            + (en() ? " min" : " 分钟"));
                }
                if (p.has("nextStartAt") && !p.optString("nextStartAt").isEmpty()) {
                    String old = target.nextStartAt == null || target.nextStartAt.isEmpty()
                            ? (en() ? "not set" : "没定")
                            : target.nextStartAt.replace('T', ' ');
                    lines.add((en() ? "Start: " : "开始时间：") + old + " → "
                            + p.optString("nextStartAt").replace('T', ' '));
                }
                if (p.has("deadline")) {
                    String nd = p.optString("deadline", "");
                    String old = target.deadline == null || target.deadline.isEmpty()
                            ? (en() ? "not set" : "没定") : target.deadline;
                    lines.add((en() ? "Deadline: " : "截止：") + old + " → "
                            + (nd.isEmpty() ? (en() ? "none" : "不设") : nd));
                }
                envLines(p, lines);
                if (lines.isEmpty()) lines.add(en() ? "A small change to this task" : "对这个任务做一点调整");
                return lines;
            }
            if (p.has("title") && !p.optString("title").trim().isEmpty()) {
                lines.add(creating
                        ? (en() ? "Title: \"" : "标题：「") + p.optString("title").trim() + (en() ? "\"" : "」")
                        : (en() ? "Rename to \"" : "标题改为「") + p.optString("title").trim() + (en() ? "\"" : "」"));
            }
            if (p.has("priority") && !p.optString("priority").trim().isEmpty()) {
                lines.add((en() ? "Priority: " : "优先级：")
                        + TaskItem.priorityLabel(p.optString("priority").trim(), en()));
            }
            JSONArray subs = p.optJSONArray("subtasks");
            if (subs != null && subs.length() > 0) {
                int total = 0;
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < subs.length(); i++) {
                    JSONObject s = subs.optJSONObject(i);
                    if (s == null) continue;
                    int min = Math.max(1, s.optInt("minutes", 5));
                    total += min;
                    if (sb.length() > 0) sb.append(en() ? "; " : "；");
                    sb.append(s.optString("title", "")).append(" ").append(min)
                            .append(en() ? " min" : " 分钟");
                }
                lines.add((en() ? "Split into subtasks (" : "拆成子任务（共 ") + total
                        + (en() ? " min): " : " 分钟）：") + sb);
            } else if (p.has("durationMinutes")) {
                lines.add((en() ? "Length: " : "时长改为 ") + Math.max(1, p.optInt("durationMinutes", 0))
                        + (en() ? " min" : " 分钟"));
            }
            if (p.has("nextStartAt") && !p.optString("nextStartAt").isEmpty()) {
                lines.add((en() ? "Start at " : "开始时间改为 ")
                        + p.optString("nextStartAt").replace('T', ' '));
            }
            if (p.has("deadline") && !p.optString("deadline").isEmpty()) {
                lines.add((en() ? "Deadline: " : "截止日期改为 ") + p.optString("deadline"));
            }
            envLines(p, lines);
        } catch (Exception ignored) { }
        if (lines.isEmpty()) lines.add(en() ? "A small change to this task" : "对这个任务做一点调整");
        return lines;
    }

    /**
     * 应用任务提案：create＝按提案字段新建；delete＝走 TaskStore.remove（软删，与长按删除同口径）；
     * update＝按 id 重取最新副本再改（与 TaskEditSheet 同一纪律），touch 后落盘，
     * 开始时间变了重排 StartReminder。返回是否真的改上了。
     */
    private boolean applyProposal(ChatStore.Msg m) {
        final JSONObject p;
        try { p = new JSONObject(m.proposal); } catch (Exception e) { return false; }
        String action = proposalAction(m.proposal);
        store.load();
        if ("create".equals(action)) {
            String title = p.optString("title", "").trim();
            if (title.isEmpty()) {
                toast(en() ? "That suggestion has no title — nothing created" : "这条建议没写标题，没建");
                return false;
            }
            TaskItem t = TaskItem.create(title);
            applyFieldsTo(t, p, true);
            t.scenarios = new ArrayList<>(WorkEnv.checkedScenarios(act, new ArrayList<String>(), t.scenarios));
            store.add(t);
            if (ForceMode.forced(t.scenarios)) ForceExitPicker.askStepPermission(act);
            // v2.3.0：把新建任务 id 写回提案 JSON——已应用态渲染活卡片时按它绑定，
            // 聊天记录重开后仍能找回同一件任务（surface 存档即提案本身，不另存一份）
            try {
                p.put("createdId", t.id);
                m.proposal = p.toString();
            } catch (Exception ignored) { }
            StartReminder.reschedule(act, store);
            toast(en() ? "Created — find it in the task list" : "已建好，回任务列表就能看到");
            List<TaskItem> one = new ArrayList<>();
            one.add(t);
            maybePostCreateComment(one);
            AvatarState.taskWritten(); // v2.11.0：真落库了，小王阳明埋头记一笔
            return true;
        }
        TaskItem t = proposalTarget(m.proposal);
        if (t == null) {
            toast(en() ? "That task is gone" : "这个任务已经不在了");
            return false;
        }
        if ("delete".equals(action)) {
            store.remove(t);
            StartReminder.reschedule(act, store);
            toast(en() ? "Deleted" : "已删除");
            return true;
        }
        boolean wasForced = ForceMode.forced(t.scenarios);
        // 锁定中不能靠聊天把带软件名单的环境加到任务上（与任务编辑同一道锁）
        List<String> before = new ArrayList<>(t.scenarios);
        applyFieldsTo(t, p, false);
        t.scenarios = new ArrayList<>(WorkEnv.checkedScenarios(act, before, t.scenarios));
        t.touch();
        store.save();
        StartReminder.reschedule(act, store);
        if (!wasForced && ForceMode.forced(t.scenarios)) {
            ForceExitPicker.askStepPermission(act);
            ForceMode.applyIfRunning(act, t);
        }
        toast(en() ? "Applied" : "已应用，回任务列表就能看到");
        AvatarState.taskWritten(); // v2.11.0：真落库了，小王阳明埋头记一笔
        return true;
    }

    /**
     * 建任务后评价（v2.7.0）：聊天里新建任务真落库后，请小王阳明在同一场
     * 对话里追加一句评价——模型给了特别贴切的原则时，先按现行路径写一条
     * 任务↔原则关联（ZhiPage.addLinkExternal），短评随后落账。异步、不阻塞
     * 建任务；失败/没网静默跳过，不留痕。只读回看面板不触发。
     */
    private void maybePostCreateComment(final List<TaskItem> created) {
        if (readOnly || commentInFlight || created == null || created.isEmpty()) return;
        commentInFlight = true;
        PostCreateComment.request(act, created, new PostCreateComment.Done() {
            @Override public void onComment(String text, String principleId, int taskIndex) {
                commentInFlight = false;
                if (principleId != null && !principleId.isEmpty()) {
                    TaskItem target = created.get(taskIndex - 1);
                    try {
                        ZhiPage.addLinkExternal(act, ZhiPage.T_PRINCIPLE, principleId,
                                ZhiPage.T_TASK, target.id);
                    } catch (Exception ignored) { }
                }
                ChatStore.Msg am = new ChatStore.Msg("assistant", text);
                msgs.add(am);
                trimHistory();
                saveHistory();
                renderAll();
            }
            @Override public void onSkip() { commentInFlight = false; }
        });
    }

    /** 提案字段往任务上落（create 与 update 共用；与 v1.22.0 的字段口径一致）。
     *  v2.3.0 起改为包内静态：活卡片编辑保存（ChatDynUi）与提案应用共用这一条写回路径。 */
    static void applyFieldsTo(TaskItem t, JSONObject p, boolean creating) {
        if (!creating && p.has("title") && !p.optString("title").trim().isEmpty()) {
            t.title = p.optString("title").trim();
        }
        if (p.has("priority")) {
            String pr = p.optString("priority", "").trim();
            if ("must".equals(pr) || "important".equals(pr)
                    || "secondary".equals(pr) || "leisure".equals(pr)) t.priority = pr;
        }
        if (creating) {
            // v1.99.0：新建可带重复与「谁来做」（update 不落这两项，旧口径不变）。
            // 重复赶在下面的截止处理之前落：applyFieldsTo 既有口径靠 t.isRecurring()
            // 决定带不带单日截止，先落重复判断才准。
            String rp = p.optString("repeat", "");
            if ("daily".equals(rp)) {
                t.repeat = TaskItem.REPEAT_DAILY;
                t.repeatWeekdays = new ArrayList<>();
            } else if ("weekly".equals(rp)) {
                // weekly 须带合法星期几才落（normalize 已把缺的剔掉，这里再兜一层）
                List<Integer> days = new ArrayList<>();
                JSONArray wd = p.optJSONArray("repeatWeekdays");
                if (wd != null) {
                    for (int i = 0; i < wd.length(); i++) {
                        int d = wd.optInt(i, 0);
                        if (d >= 1 && d <= 7 && !days.contains(d)) days.add(d);
                    }
                }
                if (!days.isEmpty()) {
                    java.util.Collections.sort(days);
                    t.repeat = TaskItem.REPEAT_WEEKLY;
                    t.repeatWeekdays = days;
                }
            }
            if ("ai".equals(p.optString("assignee", ""))) {
                // 新建 AI 任务的现行口径（与今天页批量添加同款）：assignee=ai＋ai_state=queued
                t.assignee = TaskItem.ASSIGN_AI;
                t.aiState = "queued";
            }
        }
        String env = p.optString("env", "").trim();
        if (!env.isEmpty() && !t.scenarios.contains(env)) t.scenarios.add(env);
        // 强制只加不减：聊天里不能用一张卡把强制摘掉
        if (p.optBoolean("force") && !t.scenarios.contains(ForceMode.TAG)) t.scenarios.add(ForceMode.TAG);
        JSONArray subs = p.optJSONArray("subtasks");
        if (subs != null && subs.length() > 0) {
            List<Subtask> list = new ArrayList<>();
            for (int i = 0; i < subs.length(); i++) {
                JSONObject s = subs.optJSONObject(i);
                if (s == null) continue;
                String st = s.optString("title", "").trim();
                if (st.isEmpty()) continue;
                list.add(Subtask.create(st, Math.max(1, s.optInt("minutes", 5))));
            }
            if (!list.isEmpty()) {
                t.subtasks = list;
                t.syncDurationFromSubtasks(); // 总时长＝子任务之和（既有口径）
            }
        } else if (p.has("durationMinutes") && !t.hasSubtasks()) {
            // 有子任务的任务时长由子任务决定，不单独改（与编辑弹层的锁定时长同口径）
            t.durationMinutes = Math.max(1, p.optInt("durationMinutes", t.durationMinutes));
        }
        String newStart = p.has("nextStartAt") ? p.optString("nextStartAt", "") : null;
        if (newStart != null && !newStart.isEmpty()) {
            t.nextStartAt = newStart;
            // 与编辑弹层同口径：选了开始时间，截止日期跟到同一天（每日任务除外）
            if (!t.isRecurring() && newStart.length() >= 10) {
                t.deadline = newStart.substring(0, 10);
                t.deadlineTime = null;
            }
        }
        if (p.has("deadline")) {
            String dl = p.optString("deadline", "");
            if (t.isRecurring()) {
                // 每日/每周任务不带单日截止（既有口径）：这一项不应用
            } else if (dl.isEmpty()) {
                t.deadline = null;
                t.deadlineTime = null;
            } else {
                t.deadline = dl;
            }
        }
    }

    // ---------------- 设置提案卡 ----------------

    /** 设置提案卡：一句话说清「把 X 改成 Y」，点应用走 SettingProposal 的既有写路径。 */
    private View buildSettingCard(final ChatStore.Msg m) {
        final LinearLayout card = newCard();
        card.addView(cardHead(en() ? "Suggested setting change" : "它建议改一个设置", Ui.accent(act)));
        String key = "", value = "";
        try {
            JSONObject p = new JSONObject(m.proposal);
            key = p.optString("key", "");
            value = p.optString("value", "");
        } catch (Exception ignored) { }
        final String fKey = key, fValue = value;
        cardLine(card, SettingProposal.describe(key, value), false);
        card.addView(cardBtnRow(m,
                en() ? "Changed — see it in Settings" : "已改好，去设置里能看到",
                en() ? "Not changed" : "没改，设置没动",
                en() ? "Apply" : "应用", false,
                () -> {
                    String err = SettingProposal.apply(act, store, fKey, fValue);
                    if (err == null) {
                        toast(en() ? "Changed" : "已改好");
                        return true;
                    }
                    toast(err);
                    return false;
                }));
        return card;
    }

    // ---------------- 排程卡（v1.23.0，逻辑沿用） ----------------

    /**
     * 排程卡：把 AI 给的一版新排程摆成人看的清单——逐块「几点到几点 做什么」，
     * 排不下的单列一行。点「应用」才落盘：后台走 SyncManager 的排程写入口
     * （先回读云端合并、已过去/已完成的块原样保留、只按卡落盘），成功卡片转「已应用」。
     */
    private View buildScheduleCard(final ChatStore.Msg m) {
        final LinearLayout card = newCard();
        card.addView(cardHead(en() ? "Suggested plan for today" : "它建议这样排今天", Ui.accent(act)));
        for (String s : scheduleSummaryLines(m.proposal)) cardLine(card, s, false);
        final LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(10), 0, 0);
        card.addView(btnRow);
        final Runnable[] renderState = new Runnable[1];
        renderState[0] = () -> {
            btnRow.removeAllViews();
            if (m.propState == ChatStore.PROP_APPLIED) {
                btnRow.addView(stateText(en() ? "Plan applied" : "已按这个排好了"));
            } else if (m.propState == ChatStore.PROP_DISMISSED) {
                btnRow.addView(stateText(en() ? "Left as it was" : "没采用，日程没动"));
            } else {
                TextView apply = cardBtn(en() ? "Apply" : "应用", true);
                apply.setOnClickListener(v -> applyScheduleCard(m, renderState[0]));
                btnRow.addView(apply);
                TextView dismiss = cardBtn(en() ? "No, thanks" : "不用", false);
                dismiss.setOnClickListener(v -> {
                    m.propState = ChatStore.PROP_DISMISSED;
                    saveHistory();
                    renderState[0].run();
                });
                btnRow.addView(dismiss);
            }
        };
        renderState[0].run();
        return card;
    }

    /** 排程提案 JSON → 卡面人话清单（块逐条列，排不下的单列；无效块在解析时已剔除）。 */
    private List<String> scheduleSummaryLines(String proposalJson) {
        List<String> lines = new ArrayList<>();
        for (LocalAutoScheduler.Block b : parseScheduleBlocks(proposalJson)) {
            TaskItem t = store.byId(b.taskId);
            lines.add(LocalAutoScheduler.hhmm(b.startMin) + "–" + LocalAutoScheduler.hhmm(b.endMin)
                    + "  " + (t != null ? t.title : b.taskId));
        }
        for (String name : scheduleUnscheduled(proposalJson)) {
            lines.add((en() ? "No room for: " : "排不下：") + name);
        }
        if (lines.isEmpty()) {
            lines.add(en() ? "Nothing schedulable in this plan" : "这版排程里没有能落盘的块");
        }
        return lines;
    }

    /**
     * 排程提案里的块做落盘前校验：任务必须真实存在、时间合法、不排过 22:30、
     * 开始时间不许早于现在（已经过去的块落不了盘，应用时既有块由合并逻辑保留）。
     */
    private List<LocalAutoScheduler.Block> parseScheduleBlocks(String proposalJson) {
        List<LocalAutoScheduler.Block> out = new ArrayList<>();
        try {
            JSONObject p = new JSONObject(proposalJson);
            JSONArray arr = p.optJSONArray("blocks");
            if (arr == null) return out;
            int nowMin = DayAccount.nowMinutes();
            String logicToday = Rollover.logicalToday(act);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String tid = o.optString("taskId", "");
                if (tid.isEmpty() || store.byId(tid) == null) continue;
                // issue #30：不属于今天的任务（截止在未来等）不落今天的块，卡面清单里也不列
                if (!TodayScope.schedulableOn(store.byId(tid), logicToday)) continue;
                int s = LocalAutoScheduler.parseHhmm(o.optString("start", ""));
                int e = LocalAutoScheduler.parseHhmm(o.optString("end", ""));
                if (s < 0 || e <= s || e > DayAccount.DAY_END_MIN) continue;
                if (s < nowMin) continue;
                out.add(new LocalAutoScheduler.Block(tid, s, e));
            }
        } catch (Exception ignored) { }
        // v1.28.0 feature 9 硬约束：与锁时段/睡眠段重叠的块滤掉（与 AI 重排同一口径）
        return LocalAutoScheduler.filterBlocked(out,
                DayAvail.blockedWall(act, Rollover.logicalToday(act)));
    }

    /** 排程提案里「排不下」的任务名清单。 */
    private List<String> scheduleUnscheduled(String proposalJson) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(proposalJson).optJSONArray("unscheduled");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    String s = arr.optString(i, "").trim();
                    if (!s.isEmpty()) out.add(s);
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** 排程卡点「应用」：后台走 sanction 写入口落盘，回来按结果翻卡状态。 */
    private void applyScheduleCard(final ChatStore.Msg m, final Runnable renderState) {
        final List<LocalAutoScheduler.Block> blocks = parseScheduleBlocks(m.proposal);
        if (blocks.isEmpty()) {
            toast(en() ? "Nothing in this plan can be placed now (its times may have passed)"
                    : "这张排程卡里没有现在能落盘的块（时间可能已经过去了）");
            return;
        }
        store.load();
        toast(en() ? "Saving the plan…" : "正在保存排程…");
        new Thread(() -> {
            final String err = SyncManager.applyScheduleProposal(
                    act, store, blocks, "KnowDo App（聊天排程）");
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (err == null) {
                    m.propState = ChatStore.PROP_APPLIED;
                    saveHistory();
                    toast(en() ? "Plan applied — check the calendar" : "已按这个排好了，去日历页就能看到");
                } else {
                    toast(err);
                }
                renderState.run();
            });
        }).start();
    }

    // ---------------- 发送与流式 ----------------

    private void onSend() {
        if (readOnly) { toast(Strings.chatDemoReadonlyHint()); return; }
        if (streaming) return;
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        input.setText("");
        sendUserText(text);
    }

    /**
     * 「重新生成」（v2.13.2）：提案没生成的那条回复之前、最近的一条用户消息
     * 原样重发一遍，走与发送钮完全相同的路径，不另写第二套发送逻辑。
     */
    private void regenerateFor(ChatStore.Msg m) {
        if (readOnly || streaming) return;
        int idx = msgs.indexOf(m);
        for (int i = idx - 1; i >= 0; i--) {
            ChatStore.Msg u = msgs.get(i);
            if ("user".equals(u.role) && u.text != null && !u.text.trim().isEmpty()) {
                sendUserText(u.text);
                return;
            }
        }
        toast(en() ? "There is nothing to resend" : "找不到要重发的那句话");
    }

    /** 把一句话当作用户消息发出去：落账、渲染、走流式（onSend 与重新生成共用）。 */
    private void sendUserText(String text) {
        if (readOnly || streaming || text == null) return;
        text = text.trim();
        if (text.isEmpty()) return;
        ChatStore.Msg userMsg = new ChatStore.Msg("user", text);
        msgs.add(userMsg);
        trimHistory();
        saveHistory();
        renderAll();
        if (onSendListener != null) onSendListener.run();
        AvatarState.userSent(); // v2.11.0：小王阳明先点头、再思考等回复
        // v2.21.0：本地意图先行（检查页聊天室）——用户亲口点名直办/离线管线
        // 在这里截下；钩子返回 true 表示已本地处理，本条不再走云端
        if (localIntentHandler != null && localIntentHandler.onUserText(text)) return;
        streamReply(text);
    }

    /**
     * v2.21.0：本地钩子先异步裁决、结论是「不办」时由模块调这里——
     * 最后一条用户消息已在历史里，不重复落账，直接接着走云端流式。
     */
    public void resumeCloudReply() {
        if (readOnly || streaming) return;
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatStore.Msg u = msgs.get(i);
            if ("user".equals(u.role) && u.text != null && !u.text.trim().isEmpty()) {
                streamReply(u.text);
                return;
            }
        }
    }

    /**
     * 云端回复路由（结构化输出改造，见 docs/STRUCTURED-OUTPUT-RESEARCH.zh.md）：
     * 判成「要动任务」的那句先走任务 Agent（task-agent，strict tool calling，
     * 只下发临时序号、不下发真实 id）；Agent 出了合规提案就直接收卡，
     * 判定不是任务（none）或通道不可用/fail-closed 就退回老的流式聊天通道。
     */
    private void streamReply(String text) {
        agentReply(text, false, null);
    }

    /**
     * 任务 Agent 路由本体。force=true 跳过关键词判断（点选清单后的追问一定是任务操作）；
     * focusTaskId 非空时把它当「当前在聊的任务」下发（currentRef），用户点选的那件即目标。
     */
    private void agentReply(String text, boolean force, final String focusTaskId) {
        if ((!force && !looksLikeTaskWork(text)) || !TaskAgentClient.available()) {
            streamCloud(text);
            return;
        }
        final String focusId = focusTaskId != null ? focusTaskId : taskId;
        final TextView live = new TextView(act);
        live.setText(en() ? "Drafting a task card…" : "正在整理成任务卡…");
        live.setTextSize(16);
        live.setTextColor(Ui.sub(act));
        live.setLineSpacing(0, 1.35f);
        live.setPadding(dp(2), dp(10), dp(24), dp(6));
        msgCol.addView(live);
        scrollToBottom();
        streaming = true;
        sendBtn.setTextColor(Ui.sub(act));

        final TaskAgentClient.Refs refs = new TaskAgentClient.Refs();
        JSONObject req = new JSONObject();
        try {
            store.load();
            String runningId = null;
            try {
                if (TimerState.isRunning(act)) {
                    String rid = TimerState.taskId(act);
                    if (rid != null && !rid.isEmpty()) runningId = rid;
                }
            } catch (Exception ignored) { }
            req.put("tasks", TaskAgentClient.buildTaskList(store, focusId, runningId, refs, 40));
            int cur = focusId == null ? -1 : refs.refOf(focusId);
            req.put("currentRef", cur > 0 ? (Object) cur : JSONObject.NULL);
            req.put("today", TaskItem.today());
            req.put("now", new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                    .format(new java.util.Date()));
            req.put("lang", en() ? "en" : "zh");
            JSONArray hist = new JSONArray();
            int from = Math.max(0, msgs.size() - 10);
            for (int i = from; i < msgs.size(); i++) {
                ChatStore.Msg m = msgs.get(i);
                if (m.text == null || m.text.trim().isEmpty()) continue;
                if (!"user".equals(m.role) && !"assistant".equals(m.role)) continue;
                JSONObject o = new JSONObject();
                o.put("role", m.role);
                o.put("content", m.text);
                hist.put(o);
            }
            req.put("messages", hist);
        } catch (Exception e) {
            msgCol.removeView(live);
            streaming = false;
            streamCloud(text);
            return;
        }
        final String userText = text;
        TaskAgentClient.propose(act, req, new TaskAgentClient.Callback() {
            @Override public void onProposal(String modelId, String reply, JSONObject proposal) {
                String normalized = null;
                try {
                    // ref → 真实 taskId；映射不上（理论上 Agent 已校验过）就不收
                    if (proposal.has("ref")) {
                        String id = refs.idOf(proposal.optInt("ref", -1));
                        proposal.remove("ref");
                        if (id != null) proposal.put("taskId", id);
                    }
                    // 再过一遍本地既有校验（目标存在、标题非空、批量规范化）
                    normalized = normalizeProposal("task", proposal.toString());
                } catch (Exception ignored) { }
                if (normalized == null) {
                    TimerState.logEvent(act, "任务 Agent 提案本地校验未过，退回聊天通道");
                    retreat("local_invalid");
                    return;
                }
                String body = reply == null ? "" : reply.trim();
                if (body.isEmpty()) body = en() ? "Here is my suggestion:" : "我的建议在这张卡里：";
                land(modelId, body, normalized);
            }
            @Override public void onClarify(String modelId, String reply,
                                            java.util.List<Integer> candidateRefs) {
                // 目标找不到/指代不清：反问＋点选清单卡（kind=clarify），不出提案卡、不退回老通道
                land(modelId, reply.trim(), clarifyPayload(userText, candidateRefs, refs), "clarify");
            }
            private void land(String modelId, String body, String proposalJson) {
                land(modelId, body, proposalJson, "task");
            }
            private void land(String modelId, String body, String proposalJson, String kind) {
                streaming = false;
                sendBtn.setTextColor(Ui.accent(act));
                msgCol.removeView(live);
                lastModelId = modelId;
                if (modelId != null && !modelId.isEmpty()) {
                    modelLine.setText((en() ? "Current model: " : "当前模型：") + modelId);
                }
                ChatStore.Msg am = new ChatStore.Msg("assistant", body);
                if (proposalJson != null) {
                    am.proposal = proposalJson;
                    am.propKind = kind;
                    am.propState = ChatStore.PROP_PENDING;
                }
                msgs.add(am);
                trimHistory();
                saveHistory();
                renderAll();
                afterStreamEnd();
                AvatarState.replyArrived();
            }
            @Override public void onNotTask(String modelId) { retreat("not_task"); }
            @Override public void onFallback(String why) {
                TimerState.logEvent(act, "任务 Agent 未出卡（" + why + "），退回聊天通道");
                retreat(why);
            }
            private void retreat(String why) {
                msgCol.removeView(live);
                streaming = false;
                streamCloud(userText);
            }
        });
    }

    /** 点选清单最多摆几件（模型没给候选时按可见排序取未完成的）。 */
    private static final int CLARIFY_MAX = 8;

    /**
     * 点选清单卡的数据：{"ask":原话,"tasks":[{id,title}]}。优先用模型给的候选序号
     * （映射回真实 id）；一个都映射不上时，按 store 可见排序摆今天未完成的前几件。
     */
    private String clarifyPayload(String ask, java.util.List<Integer> candidateRefs,
                                  TaskAgentClient.Refs refs) {
        try {
            JSONArray arr = new JSONArray();
            java.util.Set<String> seen = new java.util.HashSet<>();
            if (candidateRefs != null) {
                for (int r : candidateRefs) {
                    String id = refs.idOf(r);
                    TaskItem t = id == null ? null : store.byId(id);
                    if (t == null || t.deleted || !seen.add(id)) continue;
                    arr.put(new JSONObject().put("id", id).put("title", t.title));
                }
            }
            if (arr.length() == 0) {
                for (TaskItem t : store.visibleSorted()) {
                    if (arr.length() >= CLARIFY_MAX) break;
                    if (t.isDoneToday() || !seen.add(t.id)) continue;
                    arr.put(new JSONObject().put("id", t.id).put("title", t.title));
                }
            }
            if (arr.length() == 0) return null; // 一件都没有：只留反问那句话
            return new JSONObject().put("ask", ask == null ? "" : ask).put("tasks", arr).toString();
        } catch (Exception e) {
            android.util.Log.w("ChatPanel", "clarify payload failed", e);
            return null;
        }
    }

    /** 点选清单卡：每件一行「就是这件」，点了把它当目标再走一次任务 Agent。 */
    private View buildClarifyCard(final ChatStore.Msg m) {
        LinearLayout card = newCard();
        card.addView(cardHead(en() ? "Which one do you mean?" : "你说的是哪一件？", Ui.accent(act)));
        String picked = null;
        try {
            final JSONObject data = new JSONObject(m.proposal == null ? "{}" : m.proposal);
            picked = data.optString("picked", null);
            JSONArray arr = data.optJSONArray("tasks");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    final String id = o.optString("id", "");
                    final String title = o.optString("title", "");
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, dp(4), 0, dp(4));
                    TextView name = new TextView(act);
                    name.setText(title);
                    name.setTextSize(15);
                    name.setTextColor(Ui.text(act));
                    if (id.equals(picked)) name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
                    name.setLayoutParams(new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    row.addView(name);
                    if (m.propState != ChatStore.PROP_APPLIED && !readOnly) {
                        TextView go = cardBtn(en() ? "This one" : "就是这件", true);
                        go.setOnClickListener(v -> onClarifyPick(m, data, id, title));
                        row.addView(go);
                    }
                    card.addView(row);
                }
            }
        } catch (Exception ignored) { }
        if (m.propState == ChatStore.PROP_APPLIED) {
            card.addView(stateText(en() ? "Picked" : "已选"));
        }
        return card;
    }

    /** 点了清单里的某件：卡片收起并记下选了谁，落一句用户话，再以它为目标走任务 Agent。 */
    private void onClarifyPick(ChatStore.Msg m, JSONObject data, String id, String title) {
        if (readOnly || streaming) return;
        if (store.byId(id) == null) {
            toast(en() ? "That task no longer exists" : "这件任务已经不在了");
            return;
        }
        try { data.put("picked", id); m.proposal = data.toString(); } catch (Exception ignored) { }
        m.propState = ChatStore.PROP_APPLIED;
        String text = en() ? "I mean \"" + title + "\"" : "我说的是「" + title + "」";
        msgs.add(new ChatStore.Msg("user", text));
        trimHistory();
        saveHistory();
        renderAll();
        agentReply(text, true, id);
    }

    /** 老的云端流式回复本体（chat-proxy，正文里可能带 knowdo-* 围栏提案）。 */
    private void streamCloud(String text) {
        // 流式占位：先放一个空的回复视图，增量到了整段替换
        final TextView live = new TextView(act);
        live.setText("…");
        live.setTextSize(16);
        live.setTextColor(Ui.text(act));
        live.setLineSpacing(0, 1.35f);
        live.setPadding(dp(2), dp(10), dp(24), dp(6));
        msgCol.addView(live);
        scrollToBottom();
        streaming = true;
        sendBtn.setTextColor(Ui.sub(act));

        JSONArray payload;
        try {
            payload = ChatClient.toMessagesJson(buildSystemPrompt(), msgs, null);
        } catch (Exception e) {
            finishStreamError(live, en() ? "Something went wrong putting the message together"
                    : "消息没拼好，再试一次");
            return;
        }
        lastModelId = null; // 本轮模型等 onModel 回报，没回报留存时如实注明
        ChatClient.sendRouted(act, payload, new ChatClient.Callback() {
            @Override public void onModel(String modelId) {
                lastModelId = modelId;
                modelLine.setText((en() ? "Current model: " : "当前模型：") + modelId);
            }
            @Override public void onDelta(String fullText) {
                // 流式同样过 MdText：解析容错，半截标记按字面显示、不会崩
                live.setText(MdText.render(act, displayPart(fullText)));
                scrollToBottom();
            }
            @Override public void onDone(String fullText) {
                streaming = false;
                sendBtn.setTextColor(Ui.accent(act));
                msgCol.removeView(live);
                ChatStore.Msg am = parseAssistant(fullText);
                msgs.add(am);
                trimHistory();
                saveHistory();
                renderAll();
                afterStreamEnd();
                AvatarState.replyArrived(); // v2.11.0：回复到了，小王阳明开口说话
            }
            @Override public void onError(String friendlyMsg) {
                finishStreamError(live, friendlyMsg);
            }
        }, looksLikeTaskWork(text));
    }

    /**
     * 这一句像不像在让 AI 动任务（v2.2.0 模型路由的客户端判据）：命中建/改/
     * 删/排程类说法时，发送走解析任务的 qwen 线（中文解析更稳）；其余闲聊
     * 走默认极速线。只是关键词启发式，判错了也只是模型选得不最优，不影响
     * 提案卡「点确认才生效」的纪律。
     */
    private static final java.util.regex.Pattern ADJUST_TIME = java.util.regex.Pattern.compile(
            "(加|多给|延长|减|缩短)[^，。,.!?！？]{0,4}?([0-9]+|[一二两三四五六七八九十百半]+)\\s*个?\\s*(分钟|分|小时|钟头)");

    private static boolean looksLikeTaskWork(String text) {
        if (text == null) return false;
        String t = text.toLowerCase();
        String[] zh = {"新建", "创建", "加上", "加一", "添加", "建个", "建一",
                "删掉", "删除", "改成", "改到", "改名", "排程", "重排", "排一下", "排进"};
        for (String k : zh) if (t.contains(k)) return true;
        // 加时/减时说法（如「给它加15分钟」「多给半小时」「减十分钟」）：改计划时长，走任务 Agent 出 update 卡
        if (ADJUST_TIME.matcher(t).find()) return true;
        String[] en = {"create", "add a", "add the", "delete", "rename", "reschedule", "schedule"};
        for (String k : en) if (t.contains(k)) return true;
        return false;
    }

    private void finishStreamError(TextView live, String friendlyMsg) {
        streaming = false;
        sendBtn.setTextColor(Ui.accent(act));
        msgCol.removeView(live);
        toast(friendlyMsg);
        afterStreamEnd();
        AvatarState.replyFailed(); // v2.11.0：这轮没成，小王阳明回原态
    }

    /** 流结束后，若期间有主动消息落账（监听时推迟了），这时再跟上。 */
    private void afterStreamEnd() {
        if (pendingReload) {
            pendingReload = false;
            reloadIfChanged();
        }
    }

    /** 展示正文：三种提案代码块都不给用户看原文，流式中出现任一块开头即截断显示。 */
    private static String displayPart(String fullText) {
        int cut = -1;
        for (String f : new String[]{FENCE, FENCE_SCHED, FENCE_SET}) {
            int i = fullText.indexOf(f);
            if (i >= 0 && (cut < 0 || i < cut)) cut = i;
        }
        if (cut >= 0) return fullText.substring(0, cut).trim();
        return fullText;
    }

    /**
     * 流结束：剥离提案块、解析提案 JSON，组装成要落盘的助手消息。
     * 三种围栏谁先出现算谁的（一次回复至多收一个提案，与 system 提示的口径一致）：
     * knowdo-proposal＝任务增删改（v1.24.0 起两种对话都收，目标由 action/taskId 定）；
     * knowdo-schedule＝排程提案；knowdo-setting＝设置提案（过白名单＋值校验才收）。
     * 任务提案收下前把 action 与 taskId 规范化写回 JSON，历史重开时应用目标不漂移。
     */
    private ChatStore.Msg parseAssistant(String fullText) {
        ChatStore.Msg m = new ChatStore.Msg("assistant", "");
        String proposal = null;
        String kind = "task";
        String text = fullText == null ? "" : fullText;
        int ti = text.indexOf(FENCE);
        int si = text.indexOf(FENCE_SCHED);
        int ki = text.indexOf(FENCE_SET);
        int start = -1;
        if (ti >= 0) { start = ti; kind = "task"; }
        if (si >= 0 && (start < 0 || si < start)) { start = si; kind = "schedule"; }
        if (ki >= 0 && (start < 0 || ki < start)) { start = ki; kind = "setting"; }
        // v2.13.2：围栏出现但最终没成提案，不再静默吞掉——打标＋正文尾行明说，
        // 渲染层据此出「重新生成」钮（此前用户只看到一篇长文、无从知晓卡没出来）
        boolean propFailed = false;
        boolean fenceClosed = false; // v2.17.1：失败分类的输入（围栏闭没闭、JSON 解没解开）
        boolean jsonParsed = false;
        if (start >= 0) {
            int jsonStart = text.indexOf('\n', start);
            int end = jsonStart < 0 ? -1 : text.indexOf(FENCE_MARK, jsonStart);
            if (jsonStart >= 0 && end > jsonStart) {
                fenceClosed = true;
                String json = text.substring(jsonStart + 1, end).trim();
                // v2.17.1：先单独试解一次，只为分出「JSON 解不开」与「规范化没过」
                // 两类失败；normalizeProposal 内部会自己再解，这次预试不改变
                // 收卡/丢卡的任何结果（parseProposalJson 是纯函数、无副作用）
                jsonParsed = parseProposalJson(json) != null;
                proposal = normalizeProposal(kind, json);
                if (proposal == null) propFailed = true;
                text = text.substring(0, start) + text.substring(end + 3);
            } else {
                text = text.substring(0, start);
                propFailed = true; // 围栏没闭合：多半是长回复把输出额度耗完、块没轮到
            }
        }
        m.text = text.trim();
        if (m.text.isEmpty()) {
            m.text = proposal != null
                    ? (en() ? "Here is my suggestion:" : "我的建议在这张卡里：")
                    : (en() ? "(No reply came back — try again)" : "（这次没收到回复，再试一次）");
        }
        if (propFailed) {
            m.propFailed = true;
            m.text = m.text + "\n" + Strings.chatPropFailedHint();
            // v2.17.1：失败原文留存到本地（只存本地、绝不上云），下次再出事能定类；
            // TimerState 事件日志只留一行指针，原文在 prop_failures.log 里
            String failClass = PropFailLog.classify(true, fenceClosed, jsonParsed, false);
            if (failClass != null) {
                PropFailLog.record(act, failClass, kind, historyKey, taskId,
                        lastModelId, fullText);
                TimerState.logEvent(act, "出卡失败原文已留存，类＝" + failClass);
            }
        }
        if (proposal != null) {
            if ("schedule".equals(kind)) {
                // 排程提案：校验后一个能落盘的块都没有、又没报排不下的，就不当提案收
                if (!parseScheduleBlocks(proposal).isEmpty()
                        || !scheduleUnscheduled(proposal).isEmpty()) {
                    m.proposal = proposal;
                    m.propKind = "schedule";
                    m.propState = ChatStore.PROP_PENDING;
                }
            } else {
                m.proposal = proposal;
                m.propKind = kind;
                m.propState = ChatStore.PROP_PENDING;
            }
        }
        return m;
    }

    /**
     * 围栏 JSON 解析（v2.13.2 加容错）：先按原文解；解不开先做一轮安全修复
     * 再重试——模型常见的尾逗号、围栏里混正文、BOM/零宽字符此前都会让整张
     * 卡被静默丢弃。修复只动结构字符，绝不改字符串内容（见 repairProposalJson）。
     */
    private JSONObject parseProposalJson(String json) {
        try { return new JSONObject(json); } catch (Exception ignored) { }
        String fixed = repairProposalJson(json);
        if (fixed == null) return null;
        try { return new JSONObject(fixed); } catch (Exception ignored) { return null; }
    }

    /**
     * 安全修复三件：剥 BOM 与零宽字符；提取第一个大括号平衡的 {...} 对象
     * （围栏内混有额外文字时靠它定位真 JSON）；去掉对象/数组末尾多余的逗号
     * （扫字符串状态，字符串内的逗号与括号一律不动）。取不出平衡对象返回 null。
     */
    private static String repairProposalJson(String raw) {
        if (raw == null) return null;
        String s = raw.replace("\uFEFF", "").replace("\u200B", "")
                .replace("\u200C", "").replace("\u200D", "").replace("\u2060", "");
        int start = s.indexOf('{');
        if (start < 0) return null;
        int depth = 0;
        int end = -1;
        boolean inStr = false, esc = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == '{') depth++;
            else if (c == '}') { depth--; if (depth == 0) { end = i; break; } }
        }
        if (end < 0) return null;
        String obj = s.substring(start, end + 1);
        StringBuilder out = new StringBuilder(obj.length());
        inStr = false; esc = false;
        for (int i = 0; i < obj.length(); i++) {
            char c = obj.charAt(i);
            if (inStr) {
                out.append(c);
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') { inStr = true; out.append(c); continue; }
            if (c == ',') {
                int j = i + 1;
                while (j < obj.length() && Character.isWhitespace(obj.charAt(j))) j++;
                if (j < obj.length() && (obj.charAt(j) == '}' || obj.charAt(j) == ']')) {
                    continue; // 尾逗号：丢掉这个逗号本身，空白照常输出
                }
            }
            out.append(c);
        }
        return out.toString();
    }

    /** 提案 JSON 校验＋规范化：不合法返回 null（当普通回复收，代码块原文也不展示）。
     *  同一份合同的另一半在 supabase/functions/task-agent/contract.ts（validateArgs）：
     *  这里与 normalizeBatch/applyFieldsTo 的字段口径改了，那边要同步改，反之亦然。 */
    private String normalizeProposal(String kind, String json) {
        JSONObject p = parseProposalJson(json);
        if (p == null) return null;
        try {
            if ("setting".equals(kind)) {
                String key = p.optString("key", "");
                if (!SettingProposal.isAllowed(key)) return null;
                Object raw = p.has("value") ? p.get("value") : null;
                String v = SettingProposal.normalize(key, raw);
                if (v == null) return null;
                JSONObject out = new JSONObject();
                out.put("key", key);
                out.put("value", v);
                out.put("label", p.optString("label", ""));
                return out.toString();
            }
            if ("schedule".equals(kind)) return json; // 块的校验在卡面/应用时做（沿用 v1.23.0）
            if ("create_batch".equals(p.optString("action", ""))) return normalizeBatch(p);
            // task：action 规范化；update/delete 补齐目标 taskId（AI 没给时用当前上下文任务）
            String action = p.optString("action", "update");
            if (!"create".equals(action) && !"delete".equals(action)) action = "update";
            p.put("action", action);
            if (!"create".equals(action)) {
                String tid = p.optString("taskId", "");
                if (tid.isEmpty() && taskId != null) {
                    p.put("taskId", taskId);
                }
                if (p.optString("taskId", "").isEmpty()) return null; // 没目标的改/删收不了
                if (store.byId(p.optString("taskId", "")) == null) return null; // 目标不存在
            }
            if ("create".equals(action) && p.optString("title", "").trim().isEmpty()) return null;
            return p.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** 一批最多收的件数（v1.99.0）：超出的进 skipped，防失控输出一次建满屏。 */
    private static final int BATCH_MAX = 30;

    /**
     * 批量新建提案规范化（v1.99.0）：逐件过——标题空的件不收、进 skipped（带原始
     * 序号与原因）；priority 非法删字段、durationMinutes 缺（且无 subtasks）、
     * weekly 缺合法星期几删 repeat，都记进该件的 _defaults（卡面据此标注
     * 「按默认补了哪几项」）。能建的件一件都没有时返回 null（当普通回复收）。
     */
    private String normalizeBatch(JSONObject p) {
        try {
            JSONArray arr = p.optJSONArray("tasks");
            if (arr == null) return null;
            JSONArray out = new JSONArray();
            JSONArray skipped = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                String title = o == null ? "" : o.optString("title", "").trim();
                if (o == null || title.isEmpty() || out.length() >= BATCH_MAX) {
                    JSONObject sk = new JSONObject();
                    sk.put("index", i + 1);
                    sk.put("title", title);
                    sk.put("reason", title.isEmpty() ? "no_title" : "overflow");
                    skipped.put(sk);
                    continue;
                }
                JSONObject t = new JSONObject();
                t.put("title", title);
                JSONArray defs = new JSONArray();
                String pr = o.has("priority") ? o.optString("priority", "").trim() : "";
                if ("must".equals(pr) || "important".equals(pr)
                        || "secondary".equals(pr) || "leisure".equals(pr)) {
                    t.put("priority", pr);
                } else {
                    defs.put("priority");
                }
                JSONArray subs = o.optJSONArray("subtasks");
                boolean hasSubs = subs != null && subs.length() > 0;
                if (hasSubs) t.put("subtasks", subs);
                if (o.has("durationMinutes")) {
                    t.put("durationMinutes", Math.max(1, o.optInt("durationMinutes", 30)));
                } else if (!hasSubs) {
                    defs.put("durationMinutes");
                }
                if (!o.optString("deadline", "").isEmpty()) {
                    t.put("deadline", o.optString("deadline", ""));
                }
                if (!o.optString("env", "").trim().isEmpty()) t.put("env", o.optString("env", "").trim());
                if (o.optBoolean("force")) t.put("force", true);
                if (!o.optString("nextStartAt", "").isEmpty()) {
                    t.put("nextStartAt", o.optString("nextStartAt", ""));
                }
                String rp = o.optString("repeat", "");
                if ("daily".equals(rp)) {
                    t.put("repeat", "daily");
                } else if ("weekly".equals(rp)) {
                    JSONArray wd = o.optJSONArray("repeatWeekdays");
                    JSONArray days = new JSONArray();
                    if (wd != null) {
                        for (int j = 0; j < wd.length(); j++) {
                            int d = wd.optInt(j, 0);
                            if (d >= 1 && d <= 7) {
                                boolean dup = false;
                                for (int k = 0; k < days.length(); k++) {
                                    if (days.optInt(k) == d) { dup = true; break; }
                                }
                                if (!dup) days.put(d);
                            }
                        }
                    }
                    if (days.length() > 0) {
                        t.put("repeat", "weekly");
                        t.put("repeatWeekdays", days);
                    } else {
                        defs.put("repeat");
                    }
                }
                if ("ai".equals(o.optString("assignee", ""))) t.put("assignee", "ai");
                if (defs.length() > 0) t.put("_defaults", defs);
                out.put(t);
            }
            if (out.length() == 0) return null;
            JSONObject res = new JSONObject();
            res.put("action", "create_batch");
            res.put("tasks", out);
            if (skipped.length() > 0) res.put("skipped", skipped);
            return res.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private void trimHistory() {
        // 历史只在本机，但也别无限涨：主线最多留最近 120 条
        while (msgs.size() > 120) msgs.remove(0);
    }

    private static final String FENCE_MARK = "`" + "`" + "`";
    private static final String FENCE = FENCE_MARK + "knowdo-proposal";
    private static final String FENCE_SCHED = FENCE_MARK + "knowdo-schedule";
    private static final String FENCE_SET = FENCE_MARK + "knowdo-setting";

    // ---------------- 上下文注入 ----------------

    /**
     * AI 底色（v1.82.0）：志（Aspiration）＋价值观（知页 kind=value 的原则标题）
     * 拼成的一段。志与价值观是用户给自己 AI 的 system prompt——每次发送现拼现取，
     * 两样都空就不加这一段。只拼「志：…／价值观：…」两行，不含任何写死内容。
     */
    private String baseToneSection() {
        String asp = Aspiration.get(act);
        StringBuilder vals = new StringBuilder();
        try {
            for (ZhiPage.Principle p : ZhiPage.principlesCache(act)) {
                if (!"value".equals(p.kind)) continue;
                if (vals.length() > 0) vals.append("、");
                vals.append(p.title);
            }
        } catch (Exception ignored) { }
        if (asp.isEmpty() && vals.length() == 0) return "";
        StringBuilder b = new StringBuilder("\n\n这是用户的志与价值观，是他为人处世的底色，你的言行要与之相合：\n");
        if (!asp.isEmpty()) b.append("志：").append(asp).append("\n");
        if (vals.length() > 0) b.append("价值观：").append(vals).append("\n");
        return b.toString();
    }

    /**
     * 人格段（点头像页 · 档案四格）：来历／他眼里的用户／说话的规矩／提醒句，
     * 由用户在档案页亲手定（ProfileCells），每次发送现取——改格子即改他。
     * 此前写死在开场白里的语气口径（平静简短、不说教、先听他说卡在哪里、
     * 必要时只追问一句）自此收口进「说话的规矩」一格，不再两处打架。
     */
    private String personaSection() {
        StringBuilder b = new StringBuilder("\n\n这是你这个人（用户在档案页替你定的，照此立身、照此说话）：\n");
        b.append("你的来历：").append(ProfileCells.get(act, ProfileCells.KEY_ORIGIN)).append("\n");
        b.append("你眼里的用户：").append(ProfileCells.get(act, ProfileCells.KEY_ABOUT_USER)).append("\n");
        b.append("说话的规矩：").append(ProfileCells.get(act, ProfileCells.KEY_SPEAKING_RULES)).append("\n");
        b.append("你最常提醒他的一句话：").append(ProfileCells.get(act, ProfileCells.KEY_REMINDER_LINE)).append("\n\n");
        return b.toString();
    }

    /**
     * 档案页「查看原文」用：以只读示例面板（不带任务、空历史）走同一条
     * buildSystemPrompt 组装路径，生成当下完整的 system 原文——不另写假原文。
     * 面板不落账、不发消息，生成后立即 detach 摘掉监听。
     */
    public static String previewSystemPrompt(Context ctx) {
        ChatPanel p = new ChatPanel(ctx, new android.widget.FrameLayout(ctx), true,
                "profile_prompt_preview", true);
        try {
            return p.buildSystemPrompt();
        } finally {
            p.detach();
        }
    }

    /** 每次发送都现拼 system：任务字段与今日已用取当下最新值，多轮聊着数据不旧。 */
    private String buildSystemPrompt() {
        store.load();
        StringBuilder sb = new StringBuilder();
        sb.append("你是知行 KnowDo 里的 AI 伙伴，陪用户把没想清楚的任务聊清楚。")
          .append("用用户说话的语言回复。");
        sb.append(personaSection());
        sb.append("用户没做好的任务，多半不是不想做，是任务本身没想清楚：太大、太糊、或者时机不对。你的活是陪他想清楚，而不是替他做。");
        sb.append("\n\n").append(en() ? MANUAL_EN : MANUAL_ZH);
        sb.append(baseToneSection());
        if (taskId == null) {
            sb.append("\n\n这次用户没有带具体任务，想到什么聊什么。下面是他今天的任务（改/删时从这里选真实 taskId，不要主动逐条点评）：\n");
            List<TaskItem> vis = store.visibleSorted();
            int n = 0;
            for (TaskItem t : vis) {
                sb.append("- 〔").append(t.id).append("〕").append(t.title)
                  .append(t.isDoneToday() ? "（今天已完成）" : "（未完成）").append("\n");
                if (++n >= 20) break;
            }
            if (n == 0) sb.append("（今天还没有任务）\n");
        } else {
            TaskItem t = store.byId(taskId);
            if (t != null) {
                long usedMs = 0;
                try { usedMs = SessionLog.todayMsForTask(act, t.id); } catch (Exception ignored) { }
                int usedMin = (int) Math.round(usedMs / 60000.0);
                sb.append("\n\n当前在聊的任务：\n");
                sb.append("标题：").append(t.title).append("〔taskId：").append(t.id).append("〕\n");
                if (t.note != null && !t.note.trim().isEmpty()) {
                    sb.append("备注：").append(t.note.trim()).append("\n");
                }
                sb.append("计划时长：").append(t.durationMinutes).append(" 分钟\n");
                sb.append("重复：").append(t.isDaily() ? "每天" : t.isWeekly() ? t.weeklyLabel() : "不重复").append("\n");
                if (t.deadline != null) sb.append("截止日期：").append(t.deadline).append("\n");
                if (t.nextStartAt != null) sb.append("计划开始：").append(t.nextStartAt.replace('T', ' ')).append("\n");
                sb.append("今天已经做了约 ").append(usedMin).append(" 分钟\n");
                sb.append("今天状态：").append(t.isDoneToday() ? "已完成" : "未完成").append("\n");
                if (t.hasSubtasks()) {
                    sb.append("子任务：\n");
                    for (Subtask s : t.subtasks) {
                        sb.append("- ").append(s.title).append("（").append(s.minutes).append(" 分钟）\n");
                    }
                }
                sb.append("今天日期：").append(TaskItem.today())
                  .append("（涉及日期时间时以此为准）");
            }
        }
        sb.append(proposalSection());
        sb.append(settingSection());
        sb.append(scheduleSection());
        sb.append(batchRefSection());
        // 活动小结注入（后台分神巡查版）：近半小时/近1小时/今日较早三档，
        // 本地流水浓缩、总量有硬顶；没有流水时整段不出现
        try {
            String actSum = ActivityStream.renderForChat(act);
            if (actSum != null && !actSum.isEmpty()) sb.append("\n\n").append(actSum);
        } catch (Exception ignored) { }
        return sb.toString();
    }

    /**
     * 最近一批批量新建的编号映射（v1.99.0）：编号＝那张批量卡上的顺序（含没建成的件，
     * 序号不漂移），映射从已应用批量卡的提案 JSON 里读（createdId 在应用时写回、
     * 随消息持久化），只取最近一批。用户说「第 X 个」时 AI 据此选真实 taskId。
     */
    private String batchRefSection() {
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatStore.Msg m = msgs.get(i);
            if (m.proposal == null || m.propState != ChatStore.PROP_APPLIED) continue;
            try {
                JSONObject p = new JSONObject(m.proposal);
                if (!"create_batch".equals(p.optString("action", ""))) continue;
                JSONArray arr = p.optJSONArray("tasks");
                if (arr == null) continue;
                StringBuilder sb = new StringBuilder();
                int n = 0;
                for (int j = 0; j < arr.length(); j++) {
                    JSONObject o = arr.optJSONObject(j);
                    if (o == null) continue;
                    String cid = o.optString("createdId", "");
                    if (cid.isEmpty()) continue;
                    n++;
                    sb.append(j + 1).append("＝「").append(o.optString("title", ""))
                      .append("」taskId：").append(cid).append("；");
                }
                if (n == 0) return "";
                return "\n\n你最近一次帮他批量建的任务（编号就是那张批量卡上的顺序，他说「第 X 个」时指这一批里的第 X 件）："
                        + sb + "他要改或删其中某件时，用对应 taskId 出 update/delete 提案，不要编造 id。";
            } catch (Exception ignored) { }
        }
        return "";
    }

    /** 任务增删改的出块格式（v1.24.0，两种对话都拼）。 */
    private String proposalSection() {
        StringBuilder sb = new StringBuilder();
        // v2.13.2：先分步判意图再输出；建任务模式写死——立刻出卡、正文一句话、
        // 拆解只进 subtasks（此前复杂一句只写长文不出卡，卡根本生成不出来）
        sb.append("\n\n回答前先分三步想清楚，再开口：第一步，判断用户这句话的意图——是新建任务、修改或删除已有任务、排今天的日程，还是只是聊天、反思、问用法；")
          .append("第二步，按意图选模式——要动任务走下面的任务提案，要排程走排程提案，只是聊天就专心聊，不要出任何代码块；第三步，才写回复。")
          .append("特别地，判出他想新建任务（一个或多个）时，立刻进入建任务模式出提案卡：正文只许一句话交代你要建什么，不许在卡外写拆解长文或步骤分析；")
          .append("要拆子任务，就拆进卡里的 subtasks，不要在正文里逐条展开。一件带子任务的事用 create＋subtasks；几件独立的事用下面说的 create_batch 一次出完。");
        sb.append("\n\n如果你想建议新建、修改或删除一个任务，在回复的最后另起一段，输出一个代码块，格式严格如下（正文里把理由讲清，不要再复述代码块内容）：\n")
          .append(FENCE).append("\n")
          .append("{\"action\":\"update\",\"taskId\":\"任务id\",\"title\":\"新标题\",\"durationMinutes\":25,\"deadline\":\"2026-10-26\",\"nextStartAt\":\"2026-10-26T09:00\",\"priority\":\"must\",\"subtasks\":[{\"title\":\"第一步\",\"minutes\":10}]}\n")
          .append(FENCE_MARK).append("\n")
          .append("新建带子任务的例子：\n")
          .append(FENCE).append("\n")
          .append("{\"action\":\"create\",\"title\":\"准备周六的分享会\",\"priority\":\"must\",\"subtasks\":[{\"title\":\"列提纲\",\"minutes\":10},{\"title\":\"做幻灯片\",\"minutes\":30},{\"title\":\"演练一遍\",\"minutes\":15}]}\n")
          .append(FENCE_MARK).append("\n")
          .append("action 三种：create＝新建（不要带 taskId）；update＝修改（带 taskId）；delete＝删除（带 taskId，除此之外不要放别的字段）。");
        if (taskId != null) {
            sb.append("当前在聊的任务就是上面那个：改它或删它时 taskId 可以省略，系统会自动补上。");
        } else {
            sb.append("update/delete 的 taskId 只能从上面列出的任务里选真实 id，不许编造。");
        }
        sb.append("其余字段全部可选，只放你真要改的：title 任务标题；durationMinutes 计划时长（分钟整数）；")
          .append("deadline 截止日期 YYYY-MM-DD；nextStartAt 计划开始时间 YYYY-MM-DDTHH:mm；")
          .append("priority 优先级，must＝必做、important＝重要、secondary＝次要、leisure＝休息（娱乐类，永不自动排进日程）；")
          .append("subtasks 子任务数组，给出即整体替换子任务，总时长按子任务之和重算（此时不要再同时给 durationMinutes）。")
          .append("用户一次说了好几件要新建的事时，不要拆成多个提案——用一个批量提案一次出完：action 用 create_batch（不要带 taskId），另加 tasks 数组，每件是一个对象，字段与 create 相同（title 必填，其余可选）。")
          .append("每件还可带两个额外字段：assignee 写 \"ai\" 表示这件交给 AI 做（只在用户明说这件让 AI 做时才给，其余件不要给）；")
          .append("repeat 写 \"daily\"＝每天重复、\"weekly\"＝每周重复（weekly 必须同时给 repeatWeekdays，数字数组，1＝周一…7＝周日）。")
          .append("env＝工作环境名（做这件事时可以直接用哪组软件）")
          .append(envNames())
          .append("；force 写 true＝强制模式：开始计时后只能开这个环境里的软件。只有他亲口说了「强制」才给 force，并且要同时给 env。")
          .append("他没说清的字段宁可不给，系统会按默认补上并在卡上标明，不要替他瞎编截止日期。")
          .append("一次回复最多给一个提案（批量新建算一个）。提案只是建议：用户点「应用」才生效，删除也不例外；点「不用」就当没提过。")
          .append("只是闲聊或追问时不要输出代码块。");
        return sb.toString();
    }

    private String envNames() {
        java.util.Set<String> names = WorkEnv.names(act);
        if (names.isEmpty()) return "，他还没给任何环境配名单";
        return "，现有：" + android.text.TextUtils.join("、", names);
    }

    /** 设置提案的出块格式（v1.24.0，两种对话都拼；白名单与 SettingProposal 一致）。 */
    private String settingSection() {
        return "\n\n如果你想建议改一个设置，在回复的最后另起一段，输出一个代码块，格式严格如下：\n"
                + FENCE_SET + "\n"
                + "{\"key\":\"idle_nag_tier\",\"value\":\"strict\",\"label\":\"把空档催促改成严格\"}\n"
                + FENCE_MARK + "\n"
                + "key 只许四个：semantic_enabled（语义判定开关，value 用 true 或 false）、"
                + "diag_mode（测试者模式开关，value 用 true 或 false）、"
                + "guard_enabled（屏幕内容守卫总开关，value 用 true 或 false）、"
                + "idle_nag_tier（空档催促档位，value 用 gentle、standard 或 strict）。label 用一句人话写清改什么。"
                + "名单外的设置你改不了，不要假装能改。一次回复最多一个设置提案，且不要与任务/排程提案同时出。"
                + "同样只是建议：用户点「应用」才生效。只是聊天时不要输出代码块。";
    }

    /**
     * 排程上下文＋提案格式（v1.23.0，两种对话都拼）：今日已排的块（带 taskId）、
     * 还没排进今天的必做、今日全部未完成任务、时间账三个数、现在时间，
     * 以及排程提案的输出格式与硬规矩。每次发送现拼，数字不旧。
     */
    private String scheduleSection() {
        StringBuilder sb = new StringBuilder();
        sb.append("\n\n你还能帮他排今天的日程。下面是今天当下的情况：\n");
        String today = TaskItem.today();
        Set<String> scheduledIds = new HashSet<>();
        List<LocalAutoScheduler.Block> todayBlocks =
                LocalAutoScheduler.blocksOf(SyncManager.latestSchedule(act), today);
        if (todayBlocks.isEmpty()) {
            sb.append("今天还没有排任何块。\n");
        } else {
            sb.append("今天已经排好的块（开始–结束 任务名〔taskId〕）：\n");
            for (LocalAutoScheduler.Block b : todayBlocks) {
                TaskItem bt = store.byId(b.taskId);
                sb.append("- ").append(LocalAutoScheduler.hhmm(b.startMin)).append("–")
                  .append(LocalAutoScheduler.hhmm(b.endMin)).append(" ")
                  .append(bt != null ? bt.title : b.taskId)
                  .append("〔").append(b.taskId).append("〕\n");
                scheduledIds.add(b.taskId);
            }
        }
        StringBuilder unscheduledMust = new StringBuilder();
        StringBuilder allOpen = new StringBuilder();
        int open = 0;
        for (TaskItem t : store.visibleSorted()) {
            if (t.isDoneToday()) continue;
            boolean must = "must".equals(t.priority);
            if (must && !scheduledIds.contains(t.id)) {
                unscheduledMust.append("- 〔").append(t.id).append("〕").append(t.title)
                        .append("（").append(t.durationMinutes).append(" 分钟）\n");
            }
            if (open < 25) {
                allOpen.append("- 〔").append(t.id).append("〕").append(t.title)
                        .append("（").append(t.durationMinutes).append(" 分钟，")
                        .append(TaskItem.priorityLabel(t.priority, false)).append("）\n");
                open++;
            }
        }
        sb.append("还没排进今天的必做任务：\n")
          .append(unscheduledMust.length() > 0 ? unscheduledMust.toString() : "（没有）\n");
        sb.append("今天全部未完成的任务（排程只能引用这里的 taskId）：\n")
          .append(allOpen.length() > 0 ? allOpen.toString() : "（没有）\n");
        DayAccount.Result a = DayAccount.compute(store);
        sb.append("今日时间账：还剩约 ").append(DayAccount.fmtDur(a.remainMin))
          .append("，必干占约 ").append(DayAccount.fmtDur(a.mustBufferedMin))
          .append("，空余约 ").append(a.freeMin < 0
                  ? "−" + DayAccount.fmtDur(-a.freeMin) + "（已经超了）"
                  : DayAccount.fmtDur(a.freeMin))
          .append("。现在时间约 ")
          .append(LocalAutoScheduler.hhmm(DayAccount.nowMinutes())).append("。\n");
        // v1.28.0 feature 9：锁时段与睡眠段（硬约束，落盘前还会按同一口径校验滤除）
        String logicTodayC = Rollover.logicalToday(act);
        sb.append("今天不能安排任务的时段（锁时与睡眠，排程必须避开）：睡眠 ")
          .append(LocalAutoScheduler.hhmm(DayAvail.sleepStartMin(act)))
          .append("–").append(LocalAutoScheduler.hhmm(DayAvail.sleepEndMin(act))).append("。");
        java.util.List<DayAvail.Seg> locksC = DayAvail.locksFor(act, logicTodayC);
        if (locksC.isEmpty()) {
            sb.append("没有锁时段。\n");
        } else {
            sb.append("\n");
            int wakeC = DayAvail.wakeMin(act);
            for (DayAvail.Seg g : locksC) {
                sb.append("- 锁时 ").append(LocalAutoScheduler.hhmm((wakeC + g.s) % 1440))
                  .append("–").append(LocalAutoScheduler.hhmm((wakeC + g.e) % 1440));
                if (!g.name.isEmpty()) sb.append("（").append(g.name).append("）");
                sb.append("\n");
            }
        }
        sb.append("\n如果用户让你排或重排今天的日程，在回复的最后另起一段，输出一个代码块，格式严格如下（正文里把思路讲清，不要再复述代码块内容）：\n")
          .append(FENCE_SCHED).append("\n")
          .append("{\"blocks\":[{\"taskId\":\"任务id\",\"start\":\"09:00\",\"end\":\"10:30\"}],\"unscheduled\":[\"排不下的任务名\"]}\n")
          .append(FENCE_MARK).append("\n")
          .append("blocks 给出你建议的、尚未开始的块；unscheduled 放实在排不下的任务名，没有就给空数组。")
          .append("排程硬规矩，必须遵守：")
          .append("每件任务按它的计划时长×1.5 留缓冲来占时间；")
          .append("优先级顺序：必做优先、其次重要、再次次要；休息（leisure）是娱乐类，永不排进日程；")
          .append("已经过去的块和已完成任务的块不许动，也不要把它们写进 blocks（应用时它们会被原样保留）；")
          .append("块的开始时间不许早于现在；")
          .append("不许把块排进上面列出的锁时段与睡眠时段，压线重叠也不行；")
          .append("不许排过 22:30；")
          .append("排不下就放进 unscheduled 并在正文里明说，不许硬塞；")
          .append("只能用上面列出的真实 taskId，不许编造任务或 id。")
          .append("排程卡只是建议：用户点「应用」才生效，点「不用」就当没提过。")
          .append("只是聊天、用户没让你排程时，不要输出这个代码块。一次回复最多给一个排程提案。");
        return sb.toString();
    }

    // ---------------- 《知行使用手册》摘要（回答用法问题以此为准，不许编造功能） ----------------

    private static final String MANUAL_ZH =
            "《知行使用手册》摘要（用户问软件怎么用时以此为准，不要编造不存在的功能）：\n"
            + "知行是任务计时应用。日程页是 Excel 式任务表（任务/环境标签/截止日期或每日重复/计划时长/优先级），点行展开编辑，点行首 ▶ 开始计时；计时中可暂停，暂停要选目的和时长；有子任务的任务按子任务逐个倒数，总时长等于子任务之和。计时过半和结束时有全屏检查页：结束页可选「做完了」、加时（+50%、+5/+10/+15 分钟或自定义），加时前可以记一下当前状态。任务结束还没开始下一个时，会弹「接下来，做点什么」页，选下一个任务或休息一会。底部页签：日程、习惯、知行、聊聊（就是这里）。日程页右上「日历」展开日历面板：任务行能拖进日历排时间；必做任务和昨天滚进来的未完成任务，App 会自动填进今天的空档，排不下会在时间账下方点名。今日时间账在日程页最上方：今天还剩多少小时、必干的活占多少（按计划时长×1.5 算）、空余多少。习惯：每天早上有晨间页，填昨天的习惯记录和日记；习惯页看长年累月的账。知行页看知行指数＝习惯达成×50%＋任务完成×35%＋分神控制×15%。屏幕内容守卫：在设置 → 守卫里开总开关；计时中会采样屏幕内容，判和当前任务合不合，不合就弹问询页（立即回到任务／给我 30 或 60 秒宽限／这是误判：弹出聊天框和 AI 说清楚，认可了点「好，继续」放行），截图只在本机分析、随即销毁、不保存不上传。语义判定是守卫的一层（设置里有独立开关）：本地拿不准时，把打码后的屏幕文字发云端大模型终判，只发文字不发图；关掉语义判定就全部本地判。必要工具：设置 → 守卫 → 必要工具，名单里的软件屏幕内容守卫和专注守卫都不看也不拦；电话、短信、相机、计算器、日历、相册、VPN、启用着的输入法默认勾好，用户可以自己加减。工作环境：任务上的「环境」标签（原来叫情景）可以在 设置 → 守卫 → 工作环境 里配名单和一句说明（做什么、要注意什么，可不填）；名单分四类：手机软件、电脑软件、手机网页、电脑网页，环境名手机和电脑共用；在任务上选环境时，每个环境右边有个写着软件个数的小箭头，点了直接进它的设置（空的也能进）；手机上加的网页只认域名（子域名也算），认得 Chrome、Edge、Brave、Firefox、Opera、三星浏览器的地址栏，开着名单里的网页时按环境软件对待（浏览器整个放进手机软件里时，网页名单不起作用）；电脑软件要等电脑版知行把软件清单传到账号里才能勾；做带这个标签的任务时，名单里的软件打开不拦，只查里面的内容（看屏幕上的文字；图片只认得出黄图）；还没填环境的新任务会由 AI 自动挑一个，点任务上的环境格就能改。强制模式：在任务的环境里勾上「强制模式」，或在聊天里说「强制」，开始计时后在计划时长内只能开环境里的软件和网页（手机网页在强制页上有按钮，点了用浏览器打开），电话、短信、闹钟、紧急呼叫照常；回到桌面或打开别的软件时会盖上一页，只列能用的软件，点了直接打开；最上面能搜，下面先放最近 7 天用得最久的 5 个（要开了使用情况访问权限），必要工具是一个开合栏，点开用（系统设置除外）；别的软件的悬浮窗照常浮在上面用，从悬浮窗点进不放行的软件会回到这页；微信、WhatsApp、Messenger、Signal 来电照样能接，只放通话页，打完回到这页；消息通知照常出，能在通知上直接回的可以回；停表、划掉知行、重启都解不开。解锁方式四选一（点选，长按改数字）：走或跑够步数（默认 250 步）、打够随机字符、等几分钟、不能解锁；前三种过关后说用几分钟，到点自动锁回。别的设备开始的强制任务，手机在后台收到后也会锁（「不能解锁」仍要在手机上点确认才锁）；任务提前结束，锁照样到点才开。两种名单都跟账号走，锁定中只能移除不能添加。装了新软件会弹一个小窗问归到必要工具、哪个环境还是不归类（锁定中不弹）。它们和任务详情里的「软件名单」、到点睡觉的放行软件是三份不同的名单。模型下载在设置里：黄色识别模型和语义小模型按需下载，谁用谁下，装机包里不带。跟我聊天时，我给的改任务、排日程、改设置建议都会先出提案卡，你点应用才生效；在聊天里一次说好几件要做的事，我会整理成一张批量卡，点一次「都加上」就一次建完，哪件是给 AI 做的在话里点明就行；在聊天里能改的设置只有四个：语义判定、测试者模式、屏幕内容守卫总开关、空档催促档位（温和/标准/严格），其余设置要去设置页。设置里还有：更新日志、清除聊天记录、账号与同步。";

    private static final String MANUAL_EN =
            "KnowDo manual digest (when the user asks how the app works, go by this — never invent features):\n"
            + "KnowDo is a task timer. The Schedule page is an Excel-like task table (task / context tags / deadline or daily repeat / planned length / priority): tap a row to expand and edit it, tap the ▶ at the row start to begin timing. You can pause mid-timer (a pause asks for a purpose and a length). Tasks with subtasks count down subtask by subtask, and the total length is the sum of the subtasks. At half-time and at the end a full-screen check page appears: on the end page choose Done, or extend (+50%, +5/+10/+15 minutes, or custom); before extending you can note how you feel. When a task ends and the next hasn't started, a \"What's next\" page asks you to pick the next task or rest a while. Bottom tabs: Schedule, Habits, Zhixing, and Chat (this page). The Calendar button at the top right of the Schedule page opens the calendar panel: drag task rows into the calendar to plan them; must-do tasks and yesterday's rolled-over unfinished tasks are slotted into today's gaps automatically, and anything that doesn't fit is named under the time account. The time account sits at the top of the Schedule page: hours left today, hours the must-do work takes (planned length × 1.5), and hours still free. Habits: a morning page each day collects yesterday's habit records and diary; the Habits tab keeps the long-term ledger. The Zhixing tab shows the Zhixing index = habits 50% + task completion 35% + distraction control 15%. The screen-content guard is switched on in Settings → Guards: while a timer runs it samples the screen and judges whether the content matches the current task; a mismatch raises an inquiry page (return to the task now / 30 or 60 seconds of grace / a false alarm, allowed for this session). Screenshots are analysed on-device only and destroyed immediately — never saved, never uploaded. Semantic verdicts are one layer of the guard (own switch in Settings): when the on-device checks can't decide, masked screen text — never an image — goes to a cloud model for the final call; turn the switch off and everything is judged locally. Guard whitelist: Settings → Guards → Guard whitelist, where the user ticks apps (untick to remove); neither the screen-content guard nor the focus guard watches or blocks them, and it follows the account; while a lock is on, apps can be removed but not added. It is separate from the per-task app list in a task's details and from the apps allowed during bedtime lock. Model downloads live in Settings: the image model and the semantic mini-model download on demand, only for whoever uses them. In chat, my suggestions for tasks, schedules and settings always arrive as proposal cards and take effect only when you tap Apply. Name several things to do in one chat message and I will lay them out on one batch card — one tap on Add all builds them all; just say in your message which ones are for the AI. Only four settings can be changed from chat: semantic verdicts, tester mode, the screen-content guard master switch, and the idle-nudging level (gentle / standard / strict); everything else lives in Settings, which also holds the changelog, clearing chat history, and account & sync.";
}
