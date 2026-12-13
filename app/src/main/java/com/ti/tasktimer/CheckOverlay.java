package com.ti.tasktimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 检查页的 99% 大窗内容（Guild Issue #6 第二批）：与 CheckActivity 同画面、
 * 同文案、同动作、同记录——过半页（能做完／做不完→写办法＋页内加时）、
 * 子任务页、结束页（做完了／加时／原则陪跑问询／内嵌聊天区）三种形态，
 * 加时动机门页内状态（motivePassed）、原则问询已答状态、过半页累计加时
 * 都由本内容对象持有（等价原页的实例字段），阶段用 stage 记录、被抢占
 * 收回后复出时按当前阶段重建。按钮回调走与原页相同的处理函数：
 * completeWholeTask 的完成回写＋pushDoneAsync、doExtend 的 extendTimer、
 * ZhiPage.recordPrincipleCheck 的 principle_check 记录、MotiveGate 的
 * motive_check 记录，触发点与口径一律不动。
 *
 * 与原页的差异（路径适配，如实列明）：
 * 1. 物理键盘快捷键（回车/Q/W/E）是 Activity 的 onKeyDown，原页按钮上的
 *    快捷键小字提示在大窗里不画（窗口层没有等价的按键分发）。
 * 2. 跨设备跟随：原页注册的 ACTION_TIMER_REMOTE 广播接收器改在 onShown
 *    注册、onDismissed 注销，判定逻辑逐字相同；另加 tick 每秒查
 *    TimerState.isRunning 兜底（与 IdleOverlay 同套路）。
 * 3. 输入框（写办法／自定义分钟／聊天区）在大窗里点按时走
 *    FloatingWindow.focusOverlayInput 弹键盘（悬浮窗既有的输入焦点机制）。
 * 4. 被抢占重建时输入框里未提交的草稿文字不保留（原页是 Activity 常驻
 *    实例，没有这个情形）；已落盘的记录与状态都不受影响。
 */
public final class CheckOverlay implements BigOverlay.Content {
    private Context ctx;
    private int type;
    private LinearLayout root;
    private LinearLayout footer;
    private ChatPanel endChatPanel;
    // v2.21.0：结束页聊天室模式（ChatRoomModule 第一个宿主）
    private ScrollView scrollPage;
    private LinearLayout roomHolder;
    private View roomView;
    private ChatRoomModule endRoom;
    private boolean endRoomMode;
    private String endSessionKey;   // 进聊天室时定下的场次键（切换后计时任务会变，退场续聊认这个）
    private boolean motivePassed;
    private boolean principleAnswered;
    private String principleAnswerValue = "";
    private LinearLayout halfAddBox;
    private int halfAddedMin;
    private TextView halfAddedLine;
    private Runnable stage;
    private boolean receiverRegistered;

    // 跨设备跟随（与 CheckActivity 同逻辑）：另一端已处理时本窗关掉
    private final BroadcastReceiver timerRemoteReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (ctx == null) return;
            if (!TimerState.isRunning(ctx)) {
                BigOverlay.dismiss(ctx, BigOverlay.KEY_CHECK);
            } else if (type == AlertHelper.TYPE_END || type == AlertHelper.TYPE_SUB) {
                BigOverlay.dismiss(ctx, BigOverlay.KEY_CHECK);
            }
        }
    };

    /** 新一次触发先重置（等价原页新开实例）：状态清零、旧聊天区摘监听。 */
    void prepare(int newType) {
        type = newType;
        motivePassed = false;
        principleAnswered = false;
        principleAnswerValue = "";
        halfAddedMin = 0;
        stage = null;
        if (endChatPanel != null) { endChatPanel.detach(); endChatPanel = null; }
        if (endRoom != null) { endRoom.detach(); endRoom = null; }
        endRoomMode = false;
        roomView = null;
    }

    @Override
    public View createView(Context c) {
        ctx = c;
        Strings.init(c);
        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(c));
        int pad = dp(28);
        root.setPadding(pad, dp(56), pad, pad);
        ScrollView sv = new ScrollView(c);
        scrollPage = sv;
        sv.setBackgroundColor(Ui.bg(c));
        sv.setFillViewport(true);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sv.addView(root);
        LinearLayout page = new LinearLayout(c);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Ui.bg(c));
        page.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        footer = new LinearLayout(c);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(Ui.bg(c));
        footer.setPadding(pad, dp(8), pad, pad);
        footer.setVisibility(View.GONE);
        page.addView(footer);
        // v2.21.0：聊天室容器（结束页专用，与滚动页/页脚二选一显示）
        roomHolder = new LinearLayout(c);
        roomHolder.setOrientation(LinearLayout.VERTICAL);
        roomHolder.setBackgroundColor(Ui.bg(c));
        roomHolder.setVisibility(View.GONE);
        page.addView(roomHolder, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        if (stage != null) stage.run();
        else if (type == AlertHelper.TYPE_OPEN) showOpenPrompt();
        else if (type == AlertHelper.TYPE_HALF) showHalfStage1();
        else if (type == AlertHelper.TYPE_SUB) showSub();
        else if (TimerState.subActive(c)
                && TimerState.subIndex(c) < TimerState.subCount(c) - 1) {
            // 与原页 onCreate 同分支：手动打开结束页但子任务没跑到最后一个，先过子任务检查
            showSub();
        } else showEnd();
        return page;
    }

    @Override
    public void onShown(Context c) {
        TopPages.checkShown = true; // 与原页 onResume 同登记
        AlertHelper.cancelAlert(c); // 与原页 onCreate 同一步
        vibrate(c);
        if (!receiverRegistered) {
            try {
                IntentFilter tf = new IntentFilter(SbTimerSync.ACTION_TIMER_REMOTE);
                if (Build.VERSION.SDK_INT >= 33) {
                    c.registerReceiver(timerRemoteReceiver, tf, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    c.registerReceiver(timerRemoteReceiver, tf);
                }
                receiverRegistered = true;
            } catch (Exception ignored) { }
        }
    }

    @Override
    public boolean tick(Context c) {
        // 计时已被别处结束/停表：本页没有存在的意义了（接收器逻辑的每秒兜底）
        return TimerState.isRunning(c);
    }

    @Override
    public void onDismissed(Context c) {
        TopPages.checkShown = false;
        if (receiverRegistered) {
            try { c.unregisterReceiver(timerRemoteReceiver); } catch (Exception ignored) { }
            receiverRegistered = false;
        }
        if (endChatPanel != null) { endChatPanel.detach(); endChatPanel = null; }
        if (endRoom != null) { endRoom.detach(); endRoom = null; }
        endRoomMode = false;
        FloatingWindow.endOverlayInputFocus(c);
    }

    private void finish() { BigOverlay.dismiss(ctx, BigOverlay.KEY_CHECK); }

    private String taskName() { return TimerState.taskTitle(ctx); }

    // ---------- 过半页 ----------
    private void showHalfStage1() {
        stage = this::showHalfStage1;
        clear();
        title(Strings.chkHalfTitle());
        subtitle(Strings.chkHalfSub(taskName()));
        Button ok = bigButton(Strings.chkCan(), true);
        ok.setOnClickListener(v -> {
            TimerState.logEvent(ctx, "过半检查[" + taskName() + "]：能做完");
            finish();
        });
        pinFooter(ok);
        footerSpacer();
        Button no = bigButton(Strings.chkCannot(), false);
        no.setOnClickListener(v -> showHalfStage2());
        pinFooter(no);
    }

    private void showHalfStage2() {
        stage = this::showHalfStage2;
        clear();
        title(Strings.chkHowTitle());
        subtitle(Strings.chkHowSub());
        final EditText input = new EditText(ctx);
        input.setHint(Strings.chkHowHint());
        input.setTextSize(18);
        input.setMinLines(3);
        input.setGravity(Gravity.TOP);
        input.setTextColor(Ui.text(ctx));
        input.setHintTextColor(Ui.sub(ctx));
        hookInput(input);
        root.addView(input);
        spacer();
        halfAddedMin = 0;
        halfAddBox = new LinearLayout(ctx);
        halfAddBox.setOrientation(LinearLayout.VERTICAL);
        halfAddBox.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(halfAddBox);
        buildHalfAddArea();
        spacer();
        Button go = bigButton(Strings.chkGo(), true);
        go.setOnClickListener(v -> {
            String ev = "过半检查[" + taskName() + "]：做不完，办法=" + input.getText().toString().trim();
            if (halfAddedMin > 0) ev += "，加时 " + halfAddedMin + " 分钟";
            TimerState.logEvent(ctx, ev);
            finish();
        });
        pinFooter(go);
    }

    /** 过半页加时区的内容（与 CheckActivity.buildHalfAddArea 逐项对应）。 */
    private void buildHalfAddArea() {
        halfAddBox.removeAllViews();
        TextView addLabel = new TextView(ctx);
        addLabel.setText(Strings.chkHalfAddLabel());
        addLabel.setTextSize(16);
        addLabel.setTextColor(Ui.sub(ctx));
        addLabel.setGravity(Gravity.CENTER);
        halfAddBox.addView(addLabel);
        halfAddBox.addView(spacerView(10));
        int totalMin = Math.max(1, TimerState.totalSec(ctx) / 60);
        final int halfAddMin = Math.max(1, totalMin / 2);
        LinearLayout row1 = halfAddRow();
        row1.addView(halfAddButton(Strings.chkPlus1(), 60));
        row1.addView(halfAddButton(Strings.chkPlus3(), 180));
        row1.addView(halfAddButton(Strings.chkPlus5(), 300));
        halfAddBox.addView(row1);
        halfAddBox.addView(spacerView(10));
        LinearLayout row2 = halfAddRow();
        row2.addView(halfAddButton(Strings.chkPlus10(), 600));
        row2.addView(halfAddButton(Strings.chkPlus50(halfAddMin), halfAddMin * 60));
        halfAddBox.addView(row2);
        halfAddBox.addView(spacerView(10));
        final EditText custom = new EditText(ctx);
        custom.setHint(Strings.chkCustomHint());
        custom.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        custom.setTextSize(17);
        custom.setTextColor(Ui.text(ctx));
        custom.setHintTextColor(Ui.sub(ctx));
        custom.setGravity(Gravity.CENTER);
        hookInput(custom);
        halfAddBox.addView(custom);
        Button customBtn = bigButton(Strings.chkCustomBtn(), false);
        customBtn.setOnClickListener(v -> {
            try {
                int min = Integer.parseInt(custom.getText().toString().trim());
                if (min > 0) {
                    launchHalfFlow(min * 60);
                    custom.setText("");
                }
            } catch (NumberFormatException ignored) { }
        });
        halfAddBox.addView(customBtn);
        halfAddBox.addView(spacerView(10));
        halfAddedLine = new TextView(ctx);
        halfAddedLine.setTextSize(15);
        halfAddedLine.setTextColor(Ui.sub(ctx));
        halfAddedLine.setGravity(Gravity.CENTER);
        if (halfAddedMin > 0) {
            halfAddedLine.setText(Strings.chkAddedTotal(halfAddedMin));
            halfAddedLine.setVisibility(View.VISIBLE);
        } else {
            halfAddedLine.setVisibility(View.GONE);
        }
        halfAddBox.addView(halfAddedLine);
    }

    private View spacerView(int h) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    /**
     * 过半页加时（issue #24，与原页 launchHalfFlow 对应）：只换加时区走
     * ExtendFlow 全流程，成功后累计就地更新；输入框挂大窗输入焦点机制。
     */
    private void launchHalfFlow(final int requestedSec) {
        ExtendFlow.start(ctx, halfAddBox, requestedSec, new ExtendFlow.Host() {
            @Override public void onExtended(int sec) {
                halfAddedMin += sec / 60;
                buildHalfAddArea();
            }
            @Override public void onCancelled() { buildHalfAddArea(); }
        }, e -> FloatingWindow.focusOverlayInput(ctx, e));
    }

    private LinearLayout halfAddRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private Button halfAddButton(String text, final int addSec) {
        Button b = bigButton(text, false);
        b.setTextSize(17);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> launchHalfFlow(addSec));
        return b;
    }

    /** 整个任务完成：回写完成状态＋停表＋衔接守卫（与 CheckActivity.completeWholeTask 逐项对应）。 */
    private void completeWholeTask() {
        TaskStore store = new TaskStore(ctx);
        TaskItem t = store.byId(TimerState.taskId(ctx));
        if (t != null) {
            t.markDone(); StartBaseline.markCompleted(ctx, t.id); store.save();
            SbSync.pushDoneAsync(ctx, t.id);
        }
        TimerState.logEvent(ctx, "结束检查[" + taskName() + "]：做完了");
        TimerService.stopTimer(ctx);
        FindNextTimer.start(ctx);
        MainActivity.openXing(ctx);
        finish();
    }

    // ---------- 子任务页 ----------
    private void showSub() {
        stage = this::showSub;
        clear();
        final int idx = TimerState.subIndex(ctx);
        final int count = TimerState.subCount(ctx);
        final String subName = TimerState.subTitle(ctx);
        title(Strings.subCheckTitle());
        subtitle(Strings.subCheckSub(taskName(), idx + 1, count, subName));
        addAspiration();
        Button next = bigButton(Strings.subNext(), true);
        next.setOnClickListener(v -> {
            TimerState.logEvent(ctx, "子任务检查[" + taskName() + " · " + subName + "]：完成，下一个");
            if (idx >= count - 1) { showEnd(); return; }
            TimerService.advanceSubtask(ctx);
            finish();
        });
        pinFooter(next);
        spacer();
        Button extend = bigButton(Strings.subExtend(), false);
        extend.setOnClickListener(v -> {
            showSubExtend();
        });
        root.addView(extend);
        spacer();
        Button skip = bigButton(Strings.subSkip(), false);
        skip.setOnClickListener(v -> {
            TimerState.logEvent(ctx, "子任务检查[" + taskName() + " · " + subName + "]：跳过");
            if (idx >= count - 1) { showEnd(); return; }
            TimerService.advanceSubtask(ctx);
            finish();
        });
        root.addView(skip);
        spacer();
        Button whole = bigButton(Strings.subWholeDone(), false);
        whole.setOnClickListener(v -> completeWholeTask());
        root.addView(whole);
    }

    /** 子任务加时：口径与结束页相同（+50% 按当前子任务的计划分钟算）。 */
    private void showSubExtend() {
        stage = this::showSubExtend;
        clear();
        title(Strings.subExtend());
        subtitle(Strings.subCheckSub(taskName(), TimerState.subIndex(ctx) + 1,
                TimerState.subCount(ctx), TimerState.subTitle(ctx)));
        TextView label = new TextView(ctx);
        label.setText(Strings.chkExtendLabel());
        label.setTextSize(16);
        label.setTextColor(Ui.sub(ctx));
        label.setGravity(Gravity.CENTER);
        root.addView(label);
        spacerSmall();
        int subMin = currentSubMinutes();
        final int halfSec = Math.max(1, subMin / 2) * 60;
        root.addView(extendButton(Strings.chkPlus50(Math.max(1, subMin / 2)), halfSec));
        spacerSmall();
        root.addView(extendButton(Strings.chkPlus5(), 300));
        spacerSmall();
        root.addView(extendButton(Strings.chkPlus10(), 600));
        spacerSmall();
        root.addView(extendButton(Strings.chkPlus15(), 900));
        spacerSmall();
        final EditText custom = new EditText(ctx);
        custom.setHint(Strings.chkCustomHint());
        custom.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        custom.setTextSize(17);
        custom.setTextColor(Ui.text(ctx));
        custom.setHintTextColor(Ui.sub(ctx));
        custom.setGravity(Gravity.CENTER);
        hookInput(custom);
        root.addView(custom);
        Button customBtn = bigButton(Strings.chkCustomBtn(), false);
        customBtn.setOnClickListener(v -> {
            try {
                int min = Integer.parseInt(custom.getText().toString().trim());
                if (min > 0) gatedExtend(min * 60);
            } catch (NumberFormatException ignored) { }
        });
        root.addView(customBtn);
    }

    /** 当前子任务的计划分钟（与 CheckActivity.currentSubMinutes 同查法）。 */
    private int currentSubMinutes() {
        TaskItem t = new TaskStore(ctx).byId(TimerState.taskId(ctx));
        if (t != null) {
            String sid = TimerState.subId(ctx);
            for (Subtask s : t.subtasks) if (s.id.equals(sid)) return Math.max(1, s.minutes);
            int i = TimerState.subIndex(ctx);
            if (i >= 0 && i < t.subtasks.size()) return Math.max(1, t.subtasks.get(i).minutes);
        }
        return Math.max(1, TimerState.totalSec(ctx) / 60);
    }

    // ---------- 硬停页＋不定型安静提示页（issue #24，与 CheckActivity 对应） ----------
    private void showHardStop() {
        stage = this::showHardStop;
        clear();
        title(Strings.chkHardStopTitle());
        subtitle(Strings.chkHardStopSub(taskName()));
        addAspiration();
        Button done = bigButton(Strings.chkHardDone(), true);
        done.setOnClickListener(v -> completeWholeTask());
        pinFooter(done);
        footerSpacer();
        Button sw = bigButton(Strings.chkHardSwitch(), false);
        sw.setOnClickListener(v -> stopAllAndExit());
        pinFooter(sw);
    }

    private void showOpenPrompt() {
        stage = this::showOpenPrompt;
        clear();
        AlertHelper.cancelOpenPrompt(ctx);
        title(Strings.openPromptTitle());
        int usedMin = (int) Math.max(0,
                (System.currentTimeMillis() - TimerState.startedAt(ctx)) / 60000);
        subtitle(taskName() + "\n" + Strings.openUsedLabel(usedMin,
                Math.max(1, TimerState.openApproxSec(ctx) / 60)));
        addAspiration();
        Button still = bigButton(Strings.openStillDoing(), true);
        still.setOnClickListener(v -> {
            clear();
            ExtendFlow.start(ctx, root, 0, new ExtendFlow.Host() {
                @Override public void onExtended(int sec) { finish(); }
                @Override public void onCancelled() { showOpenPrompt(); }
            }, e -> FloatingWindow.focusOverlayInput(ctx, e));
        });
        pinFooter(still);
        footerSpacer();
        Button done = bigButton(Strings.openDone(), false);
        done.setOnClickListener(v -> completeWholeTask());
        pinFooter(done);
        footerSpacer();
        Button stop = bigButton(Strings.openStopHere(), false);
        stop.setOnClickListener(v -> stopAllAndExit());
        pinFooter(stop);
    }

    // ---------- 结束页（v2.21.0：整页聊天室，ChatRoomModule 第一个宿主） ----------
    private void showEnd() {
        stage = this::showEnd;
        clear();
        // 硬停（issue #24）：只给完成/切换，不给加时入口（与原页 showEnd 对应）
        if (TimerState.isHardStopped(ctx)) { showHardStop(); return; }
        // 与原页 showEnd 同两步：展示即武装结束催促、落超时陪聊开场
        EndNag.noteEndPageShown(ctx);
        ChatHooks.onTaskEndPageShown(ctx);
        enterEndRoom();
    }

    /**
     * 结束页聊天室：整页＝完整聊天（全历史）＋场景卡（志向/原则问询进
     * 场景卡区、当前任务卡进聊天流）＋动作区（加时钮排）＋底部红色
     * 「做完了」大钮。加时仍走 gatedExtend 过动机门，一步不省；
     * 说人话直办与离线管线由 ChatRoomModule 统一接线。
     */
    private void enterEndRoom() {
        endRoomMode = true;
        scrollPage.setVisibility(View.GONE);
        footer.setVisibility(View.GONE);
        roomHolder.setVisibility(View.VISIBLE);
        roomHolder.removeAllViews();

        final String endTid = TimerState.taskId(ctx);
        final String sessionKey = (endTid != null && !endTid.isEmpty())
                ? endTid : ChatStore.MAIN;
        endSessionKey = sessionKey;

        LinearLayout room = new LinearLayout(ctx);
        room.setOrientation(LinearLayout.VERTICAL);
        room.setBackgroundColor(Ui.bg(ctx));
        roomView = room;
        roomHolder.addView(room, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT));

        LinearLayout moduleHolder = new LinearLayout(ctx);
        moduleHolder.setOrientation(LinearLayout.VERTICAL);
        room.addView(moduleHolder, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        if (endRoom != null) endRoom.detach();
        endRoom = new ChatRoomModule(ctx, moduleHolder, sessionKey, endRoomHost());
        ChatPanel panel = endRoom.panel();
        if (endTid != null && !endTid.isEmpty()) panel.setTaskContext(endTid);
        endRoom.attach();
        panel.presentTaskCard(endTid, Strings.en()
                ? "This task just ended — keep going, mark it done, or switch?"
                : "这个任务到点了——继续、做完去下一个、还是换一个");

        // 场景卡区：志向常驻＋原则陪跑问询（原结束页的两件场景卡原样搬入）
        View asp = Aspiration.makeView(ctx, Ui.dark(ctx));
        if (asp != null) panel.sceneSlot().addView(asp);
        addPrincipleCheckInto(panel.sceneSlot());

        // 动作区：加时钮一排＋自定义（仍过动机门）
        buildExtendRow(panel.actionSlot());

        // 底部红色大钮：做完了，做下一个任务
        Button done = bigButton(Strings.chkDone(), true);
        done.setOnClickListener(v -> completeWholeTask());
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.setMargins(dp(28), dp(10), dp(28), dp(16));
        done.setLayoutParams(dlp);
        room.addView(done);

        hookInputsRecursive(room);
    }

    /** 加时动作排（聊天室动作区版）：+50% / +5 / +10 / +15 / 自定义，全走 gatedExtend。 */
    private void buildExtendRow(LinearLayout slot) {
        TextView label = new TextView(ctx);
        label.setText(Strings.chkExtendLabel());
        label.setTextSize(14);
        label.setTextColor(Ui.sub(ctx));
        label.setPadding(dp(20), dp(8), dp(20), dp(4));
        slot.addView(label);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(16), 0, dp(16), dp(4));
        slot.addView(row);
        final int totalMin = Math.max(1, TimerState.totalSec(ctx) / 60);
        final int halfSec = Math.max(1, totalMin / 2) * 60;
        String[] texts = {Strings.chkPlus50(Math.max(1, totalMin / 2)),
                Strings.chkPlus5(), Strings.chkPlus10(), Strings.chkPlus15()};
        int[] secs = {halfSec, 300, 600, 900};
        for (int i = 0; i < texts.length; i++) {
            final int addSec = secs[i];
            Button b = bigButton(texts[i], false);
            b.setOnClickListener(v -> gatedExtend(addSec));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(8);
            b.setLayoutParams(lp);
            row.addView(b);
        }
        LinearLayout crow = new LinearLayout(ctx);
        crow.setOrientation(LinearLayout.HORIZONTAL);
        crow.setPadding(dp(16), dp(4), dp(16), dp(8));
        slot.addView(crow);
        final EditText custom = new EditText(ctx);
        custom.setHint(Strings.chkCustomHint());
        custom.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        custom.setTextSize(16);
        custom.setTextColor(Ui.text(ctx));
        custom.setHintTextColor(Ui.sub(ctx));
        custom.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        crow.addView(custom);
        Button customBtn = bigButton(Strings.chkCustomBtn(), false);
        customBtn.setOnClickListener(v -> {
            try {
                int min = Integer.parseInt(custom.getText().toString().trim());
                if (min > 0) gatedExtend(min * 60);
            } catch (NumberFormatException ignored) { }
        });
        crow.addView(customBtn);
    }

    /** 聊天室宿主口：场景提示、加时转 gatedExtend、办成即退场转悬浮窗续聊。 */
    private ChatRoomModule.Host endRoomHost() {
        return new ChatRoomModule.Host() {
            @Override public String scenePrompt() {
                return Strings.en()
                        ? "Scene: the task-end check page. The user just finished (or ran out of time on) the task in context. Help them decide: extend and keep going, mark it done and move to the next task, or switch to another task. Tasks the user names themselves are started directly by the app; your own suggestions still go through proposal cards as usual"
                        : "场景：任务结束检查页。用户刚做完（或到点）了上下文里这个任务。陪他决定：加时继续、标记完成去下一个、还是换个任务。用户亲口点名要开始的任务，软件会直接执行，不用出提案卡；你自己提议的改动，仍按平时的提案卡规矩来";
            }
            @Override public void onAddTimeRequested(int addSec, int addPercent) {
                int sec = addSec;
                if (addPercent > 0) {
                    sec = Math.max(60, TimerState.totalSec(ctx) * addPercent / 100);
                }
                if (sec > 0) gatedExtend(sec);
            }
            @Override public void onDoneNextRequested() { completeWholeTask(); }
            @Override public void onStopAllRequested() { stopAllAndExit(); }
            @Override public void onActionCompleted(String what) {
                if ("start_task".equals(what) || "pause_current".equals(what)) {
                    exitWithChat();
                }
            }
        };
    }

    /** 今天到此为止：停表＋衔接（不标完成），落回下一个任务页口径。 */
    private void stopAllAndExit() {
        TimerState.logEvent(ctx, "结束检查[" + taskName() + "]：今天到此为止");
        TimerService.stopTimer(ctx);
        FindNextTimer.start(ctx);
        MainActivity.openXing(ctx);
        finish();
    }

    /** 办成即退场：检查页消失，聊天转悬浮窗同场续聊。 */
    private void exitWithChat() {
        final String key = endSessionKey;
        finish();
        if (key != null && !key.isEmpty() && !ChatStore.MAIN.equals(key)) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    () -> ChatOverlay.showForSession(ctx, key), 350);
        }
    }

    /**
     * 原则陪跑问询（与 CheckActivity.addPrincipleCheck 逐项对应）：不答可直接
     * 完成、不留记录；答了走 ZhiPage.recordPrincipleCheck（principle_check
     * 事件，本地先行）；本窗本次只问一次，答后换已记态。
     */
    private void addPrincipleCheck() { addPrincipleCheckInto(root); }

    /** 原则陪跑问询的落点可换：旧页进 root，聊天室进场景卡区，问询本体同一份。 */
    private void addPrincipleCheckInto(LinearLayout parent) {
        final String taskId = TimerState.taskId(ctx);
        if (taskId == null || taskId.isEmpty()) return;
        final ZhiPage.TaskPrinciple tp = ZhiPage.mainPrincipleForTask(ctx, taskId);
        if (tp == null || tp.name == null || tp.name.isEmpty()) return;
        final LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        parent.addView(box);
        buildPrincipleCheck(box, tp, taskId);
    }

    private void buildPrincipleCheck(final LinearLayout box,
                                     final ZhiPage.TaskPrinciple tp, final String taskId) {
        box.removeAllViews();
        if (principleAnswered) {
            TextView done = new TextView(ctx);
            done.setText((Strings.en() ? "Principle noted · " : "已记下 · ") + principleAnswerValue);
            done.setTextSize(14);
            done.setTextColor(Ui.sub(ctx));
            done.setGravity(Gravity.CENTER);
            done.setPadding(0, dp(4), 0, dp(14));
            box.addView(done);
            return;
        }
        TextView name = new TextView(ctx);
        name.setText(tp.name);
        name.setTextSize(19);
        name.setTypeface(Typeface.SERIF, Typeface.BOLD);
        name.setTextColor(Ui.text(ctx));
        name.setGravity(Gravity.CENTER);
        box.addView(name);
        if (tp.line != null && !tp.line.isEmpty()) {
            TextView line = new TextView(ctx);
            line.setText(tp.line);
            line.setTextSize(14);
            line.setTextColor(Ui.sub(ctx));
            line.setGravity(Gravity.CENTER);
            line.setPadding(0, dp(5), 0, 0);
            box.addView(line);
        }
        TextView q = new TextView(ctx);
        q.setText(Strings.en() ? "On this task, did you live up to it?"
                : "这件事上，你做到这条了吗");
        q.setTextSize(15);
        q.setTextColor(Ui.text(ctx));
        q.setGravity(Gravity.CENTER);
        q.setPadding(0, dp(12), 0, dp(10));
        box.addView(q);
        String[] values = {ZhiPage.PC_DONE, ZhiPage.PC_MISSED, ZhiPage.PC_NOCARE};
        String[] labels = {Strings.en() ? "Did it" : ZhiPage.PC_DONE,
                Strings.en() ? "Didn't" : ZhiPage.PC_MISSED,
                Strings.en() ? "Didn't think of it" : ZhiPage.PC_NOCARE};
        for (int i = 0; i < values.length; i++) {
            final String val = values[i];
            Button b = bigButton(labels[i], i == 0);
            b.setOnClickListener(v -> {
                ZhiPage.recordPrincipleCheck(ctx, tp.id, taskId, val);
                principleAnswered = true;
                principleAnswerValue = val;
                buildPrincipleCheck(box, tp, taskId);
            });
            box.addView(b);
            spacerSmall();
        }
    }

    private Button extendButton(String text, final int addSec) {
        Button b = bigButton(text, false);
        b.setOnClickListener(v -> gatedExtend(addSec));
        return b;
    }

    /**
     * 加时全流程（issue #24，与原页 gatedExtend 对应）：每次都走 ExtendFlow。
     * 聊天室里在 roomHolder 内就地换层，成功后办成退场续聊；普通页整页换层。
     */
    private void gatedExtend(final int addSec) {
        if (endRoomMode) {
            final View keep = roomView;
            LinearLayout gateBox = new LinearLayout(ctx);
            gateBox.setOrientation(LinearLayout.VERTICAL);
            gateBox.setBackgroundColor(Ui.bg(ctx));
            gateBox.setPadding(dp(28), dp(56), dp(28), dp(28));
            roomHolder.removeAllViews();
            roomHolder.addView(gateBox, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT));
            ExtendFlow.start(ctx, gateBox, addSec, new ExtendFlow.Host() {
                @Override public void onExtended(int sec) { exitWithChat(); }
                @Override public void onCancelled() {
                    roomHolder.removeAllViews();
                    if (keep != null) roomHolder.addView(keep);
                }
            }, e -> FloatingWindow.focusOverlayInput(ctx, e));
            return;
        }
        stage = () -> gatedExtend(addSec);
        clear();
        ExtendFlow.start(ctx, root, addSec, new ExtendFlow.Host() {
            @Override public void onExtended(int sec) { finish(); }
            @Override public void onCancelled() {
                if (TimerState.subActive(ctx)
                        && TimerState.subIndex(ctx) < TimerState.subCount(ctx) - 1) {
                    showSub();
                } else {
                    showEnd();
                }
            }
        }, e -> FloatingWindow.focusOverlayInput(ctx, e));
    }

    /** 立志常驻：结束页与子任务页副标题下展示「我的志」，未设置时什么都不加。 */
    private void addAspiration() {
        TextView asp = Aspiration.makeView(ctx, Ui.dark(ctx));
        if (asp == null) return;
        asp.setPadding(0, 0, 0, dp(24));
        root.addView(asp, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    // ---------- 小件 ----------
    private void clear() {
        endRoomMode = false;
        if (roomHolder != null) roomHolder.setVisibility(View.GONE);
        if (scrollPage != null) scrollPage.setVisibility(View.VISIBLE);
        root.removeAllViews();
        if (footer != null) {
            footer.removeAllViews();
            footer.setVisibility(View.GONE);
        }
    }

    private void pinFooter(View v) {
        footer.setVisibility(View.VISIBLE);
        footer.addView(v);
    }

    private void footerSpacer() {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(14)));
        footer.addView(v);
    }

    private void title(String s) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(30);
        t.setTextColor(Ui.text(ctx));
        t.setTypeface(t.getTypeface(), Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, dp(10));
        root.addView(t);
    }

    private void subtitle(String s) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(17);
        t.setTextColor(Ui.sub(ctx));
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, dp(30));
        root.addView(t);
    }

    /** 极简大按钮（与 CheckActivity.bigButton 同视觉；大窗无键盘，省去快捷键小字）。 */
    private Button bigButton(String s, boolean primary) {
        Button b = new Button(ctx);
        b.setText(s);
        b.setTextSize(20);
        b.setAllCaps(false);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        if (primary) {
            g.setColor(Ui.accent(ctx));
            b.setTextColor(Ui.onAccent(ctx));
        } else {
            g.setColor(Ui.surface(ctx));
            g.setStroke(dp(1), Ui.line(ctx));
            b.setTextColor(Ui.text(ctx));
        }
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(68));
        b.setLayoutParams(lp);
        return b;
    }

    /** 输入框点按时走悬浮窗的输入焦点机制弹键盘（大窗窗口默认藏键盘）。 */
    private void hookInput(final EditText e) {
        e.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                FloatingWindow.focusOverlayInput(ctx, e);
            }
            return false;
        });
    }

    private void hookInputsRecursive(View v) {
        if (v instanceof EditText) { hookInput((EditText) v); return; }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) hookInputsRecursive(g.getChildAt(i));
        }
    }

    private void spacer() {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(18)));
        root.addView(v);
    }

    private void spacerSmall() {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(10)));
        root.addView(v);
    }

    private int dp(int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 与 CheckActivity.vibrate 同：结束/子任务双段震，过半单震。 */
    private void vibrate(Context c) {
        // 熄屏策略（v2.17.0）：熄屏且不许震动就不震，亮屏不变
        if (!ScreenOffPolicy.forNow(c, false).vibrate) return;
        Vibrator vib = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (vib == null) return;
        if (type == AlertHelper.TYPE_OPEN) {
            vib.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE));
        } else if (type == AlertHelper.TYPE_END || type == AlertHelper.TYPE_SUB) {
            vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 400, 200, 400}, -1));
        } else {
            vib.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE));
        }
    }
}
