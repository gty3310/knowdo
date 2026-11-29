package com.ti.tasktimer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * AI 对话页（v1.22.0 起；v1.24.0 改为 ChatPanel 的薄宿主）。
 * 两种进法：①任务编辑弹层带任务 id 进入（本轮对话的上下文任务）；②其他全屏页
 * 需要一个独立聊天页时。界面与逻辑全部在 ChatPanel 里——与「聊聊」页签、结束页
 * 内嵌聊天区共用同一条聊天主线（ChatStore.MAIN）和同一套提案卡，不另写第二份。
 * 历史只存本机（ChatStore），设置里可一键清除，不上云。
 */
public class ChatActivity extends Activity {
    public static final String EXTRA_TASK_ID = "task_id";
    /** v2.12.0：按场打开（值＝场次键；任务场键即任务 id）。 */
    public static final String EXTRA_SESSION_KEY = "session_key";

    private ChatPanel panel;
    private String sessionKey = ChatStore.MAIN;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        TaskStore store = new TaskStore(this);
        String taskId = getIntent().getStringExtra(EXTRA_TASK_ID);
        if (taskId != null && store.byId(taskId) == null) taskId = null; // 任务已删则不带上下文
        String sk = getIntent().getStringExtra(EXTRA_SESSION_KEY);
        if (sk != null && !sk.isEmpty()) sessionKey = sk;
        // 任务场：键即任务 id，进场即带任务上下文
        if (taskId == null && sessionKey != null
                && !ChatStore.MAIN.equals(sessionKey) && !ChatStore.GENERAL.equals(sessionKey)
                && !sessionKey.startsWith("demo_") && store.byId(sessionKey) != null) {
            taskId = sessionKey;
        }
        final ChatSessions.Session meta = ChatSessions.get(this, sessionKey);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        setContentView(root);

        // 顶栏：返回＋标题＋星钮（聊天本体在 ChatPanel 里）
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(20), dp(14), dp(20), dp(4));
        TextView back = new TextView(this);
        back.setText("‹ " + (Strings.en() ? "Back" : "返回"));
        back.setTextSize(14);
        back.setTextColor(Ui.link(this));
        back.setPadding(0, dp(2), dp(8), dp(6));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        TaskItem t = taskId == null ? null : store.byId(taskId);
        String titleText;
        if (meta != null) titleText = ChatSessions.displayTitle(this, meta);
        else if (t != null) titleText = t.title;
        else titleText = Strings.en() ? "Chat with AI" : "和 AI 聊聊";
        title.setText(titleText);
        title.setTextSize(20);
        title.setTextColor(Ui.text(this));
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(title);
        final TextView star = new TextView(this);
        final String fSessionKey = sessionKey;
        star.setText(ChatSessions.isStar(this, fSessionKey) ? "★" : "☆");
        star.setTextSize(21);
        star.setTextColor(ChatSessions.isStar(this, fSessionKey) ? Ui.accent(this) : Ui.sub(this));
        star.setPadding(dp(10), dp(2), dp(2), dp(2));
        star.setOnClickListener(v -> {
            boolean now = !ChatSessions.isStar(this, fSessionKey);
            ChatSessions.setStar(this, fSessionKey, now);
            star.setText(now ? "★" : "☆");
            star.setTextColor(now ? Ui.accent(this) : Ui.sub(this));
        });
        titleRow.addView(star);
        top.addView(titleRow);
        root.addView(top);

        LinearLayout host = new LinearLayout(this);
        host.setOrientation(LinearLayout.VERTICAL);
        root.addView(host, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        panel = new ChatPanel(this, host, false, sessionKey, false);
        if (taskId != null) panel.setTaskContext(taskId);
        ChatStore.markSeen(this, sessionKey); // 打开即看过，这场未读清零
    }

    @Override protected void onDestroy() {
        if (panel != null) panel.detach();
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 从任务编辑弹层打开带任务的对话页（v2.12.0：进这件任务的场）。 */
    public static void openForTask(Activity act, String taskId) {
        Intent i = new Intent(act, ChatActivity.class);
        i.putExtra(EXTRA_TASK_ID, taskId);
        i.putExtra(EXTRA_SESSION_KEY, taskId);
        act.startActivity(i);
    }

    /** 按场打开（场次列表点进一场走这里）。 */
    public static void openSession(Activity act, String sessionKey) {
        Intent i = new Intent(act, ChatActivity.class);
        i.putExtra(EXTRA_SESSION_KEY, sessionKey);
        act.startActivity(i);
    }

    /** 通用入口（不带任务）。 */
    public static void openGeneral(Activity act) {
        act.startActivity(new Intent(act, ChatActivity.class));
    }
}
