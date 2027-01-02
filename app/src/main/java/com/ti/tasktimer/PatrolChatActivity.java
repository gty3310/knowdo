package com.ti.tasktimer;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 巡查提醒点了「我那并不是在分神」之后的页面（用户 2027-01-02）：提醒那句话留着，
 * 下面是聊天框（{@link OverturnFlow}）。AI 认可、点「好，继续」后，本次计时内
 * 不再巡查提醒。大窗里打不了字，所以是单独一页。
 */
public class PatrolChatActivity extends Activity {
    public static final String EXTRA_MESSAGE = "message";
    public static final String EXTRA_DETAIL = "detail";
    public static final String EXTRA_TASK_ID = "task_id";

    private String message = "";
    private String detail = "";
    private String taskId = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        message = extra(EXTRA_MESSAGE);
        detail = extra(EXTRA_DETAIL);
        taskId = extra(EXTRA_TASK_ID);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Kit.bg(this));
        int pad = Kit.dp(this, Kit.SIDE);
        root.setPadding(pad, Kit.dp(this, 56), pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Kit.bg(this));
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);

        TextView body = Kit.title(this, message.isEmpty()
                ? XinfaTexts.get(this, XinfaTexts.DI_FALLBACK) : message);
        root.addView(body);
        if (!detail.isEmpty()) {
            TextView sub = Kit.note(this, detail);
            sub.setPadding(Kit.dp(this, Kit.INSET), Kit.dp(this, 12), Kit.dp(this, Kit.INSET), 0);
            root.addView(sub);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(0, Kit.dp(this, 20), 0, 0);
        root.addView(actions);

        final OverturnFlow.Host host = host();
        final OverturnFlow.Box[] box = new OverturnFlow.Box[1];
        Button talk = Kit.secondary(this, XinfaTexts.get(this, XinfaTexts.DI_RIGHT),
                v -> OverturnFlow.reveal(host, box[0]));
        actions.addView(talk, full(0));
        Button got = Kit.primary(this, XinfaTexts.get(this, XinfaTexts.DI_GOT), v -> {
            record(Boolean.FALSE, "巡查提醒：用户点了知道了");
            finish();
        });
        actions.addView(got, full(12));
        box[0] = OverturnFlow.build(host, actions);
        OverturnFlow.reveal(host, box[0]);
    }

    private OverturnFlow.Host host() {
        return new OverturnFlow.Host() {
            @Override public Activity activity() { return PatrolChatActivity.this; }
            @Override public String situation() {
                return "后台每半小时看一次活动记录，提醒了他：「" + message + "」。依据：" + detail;
            }
            @Override public void allow() {
                ActivityStream.markCurrentTempTask(PatrolChatActivity.this);
                VerdictEngine.mutePatrol(PatrolChatActivity.this);
                record(Boolean.TRUE, "巡查提醒：用户说清楚了，在做正事");
            }
            @Override public void finishAfterAllow() { finish(); }
            @Override public void onChatClosed() { }
        };
    }

    /** 与大窗版同口径记账：自检一条＋备注一条（备注不计分神）。 */
    private void record(Boolean didRight, String note) {
        String id = SelfChecks.begin(this, "drift", TimerState.taskId(this));
        SelfChecks.answer(this, id, didRight, null);
        TaskItem task = null;
        try {
            TaskStore store = new TaskStore(this);
            store.load();
            task = store.byId(TimerState.taskId(this));
        } catch (Exception ignored) { }
        GuardEvents.addNote(this, task, "patrol", 0f, note);
    }

    private String extra(String key) {
        String v = getIntent().getStringExtra(key);
        return v == null ? "" : v;
    }

    private LinearLayout.LayoutParams full(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Kit.dp(this, top);
        return lp;
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        recreate(); // 单实例：新的一次提醒重建整页
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 提醒的那件任务停了、换了或改成免监测，这一页就没对象了
        if (!TimerState.isRunning(this) || GuardGate.suppressed(this)
                || !taskId.equals(TimerState.taskId(this))) {
            finish();
            return;
        }
        FloatingWindow.setSuppressed(true);
    }

    @Override
    protected void onPause() {
        FloatingWindow.unsuppressAndShow(this);
        super.onPause();
    }
}
