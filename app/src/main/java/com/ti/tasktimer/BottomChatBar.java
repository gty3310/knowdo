package com.ti.tasktimer;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * 底部聊天 bar（v2.9.0）：罩在主界面所有页面之上的同一层聊天——不属于
 * 任何页签，切页签时草稿、层高度、当前场次全部保持不变，只换背后内容。
 *
 * 三态：
 * - BAR：58dp 常驻条，贴在屏幕最底部（v2.10.0 五签移顶后不再有底部
 *   tab bar；pages 容器常设 paddingBottom 让出这 58dp，页面底部操作
 *   不被遮）；左侧朱砂点呼吸，条面镜像面板输入框的草稿（空时是占位
 *   「我想…」）。
 * - HALF：根高 45%；FULL：根高 92%。顶部拖柄可连续拖动改高、松手
 *   就近吸附三态；发出消息后自动涨到 FULL。
 *
 * 聊天本体复用 ChatPanel（主线 ChatStore.MAIN，与聊聊页签／悬浮窗
 * ChatOverlay 同一条历史），第一次升起才懒建、之后常驻不重建。
 * 本层挂在 rootFrame 里、页面区之上：MainActivity 在 buildTopBar 后
 * 装配（v2.11.1 起抽屉已删除）。
 */
public final class BottomChatBar {

    private static final int ST_BAR = 0;
    private static final int ST_HALF = 1;
    private static final int ST_FULL = 2;

    private final Activity act;
    private final FrameLayout rootFrame;
    private final int barH;

    private final FrameLayout sheet;
    private final GradientDrawable sheetBg; // v2.11.1：BAR 悬浮态与升起态圆角不同，留引用切换
    private final LinearLayout barRow;
    private final TextView barText;
    private final View dot;
    private final FrameLayout handleZone;
    private final LinearLayout raisedBox;
    private final FrameLayout panelHost;

    private ChatPanel panel;
    private int state = ST_BAR;
    private Runnable riseListener;     // v2.11.0：由收起态升起时回调（头像进聆听在场态）
    private Runnable collapseListener; // v2.11.0：回到收起态时回调
    private ValueAnimator breath;
    private ViewTreeObserver.OnGlobalLayoutListener layoutListener;

    private float dragStartY;
    private int dragStartH;
    private boolean dragging;
    // v2.11.1：磁吸三档的速度判定与自定义中间档（单击拖柄定档、存 prefs）
    private VelocityTracker vTracker;
    private long dragStartMs;
    private boolean dragMoved;

    public BottomChatBar(Activity act, FrameLayout rootFrame, FrameLayout pages,
                         LinearLayout mainCol) {
        this.act = act;
        this.rootFrame = rootFrame;
        // v2.10.0：五签已移顶，底部没有 tab bar 可量——BAR 态直接贴屏幕
        // 最底部（applyGeometry 不再设 bottomMargin）；mainCol 参数保留
        // 只是装配签名不变，本类不再从它取子 View
        this.barH = dp(58);
        // 页面内容让出 bar 的高度：五页容器常设底部 padding，让到悬浮 bar
        // 的上沿（bar 高＋底部留边 12dp），BAR 态不遮任何页面
        pages.setPadding(0, 0, 0, barH + dp(12));

        sheet = new FrameLayout(act);
        sheetBg = new GradientDrawable();
        sheetBg.setColor(Ui.surface(act));
        sheetBg.setStroke(Math.max(1, dp(1)), Ui.line(act));
        sheet.setBackground(sheetBg);
        if (Build.VERSION.SDK_INT >= 21) sheet.setElevation(dp(10));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 拖柄区（升起态才有）：细 grip，上下拖改高
        handleZone = new FrameLayout(act);
        handleZone.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(20)));
        View grip = new View(act);
        GradientDrawable gg = new GradientDrawable();
        gg.setColor(Ui.line(act));
        gg.setCornerRadius(dp(2));
        grip.setBackground(gg);
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(38), dp(4));
        glp.gravity = Gravity.CENTER;
        handleZone.addView(grip, glp);
        handleZone.setVisibility(View.GONE);
        handleZone.setOnTouchListener(this::onDragTouch);
        col.addView(handleZone);

        // BAR 态本体：呼吸朱砂点＋草稿镜像
        barRow = new LinearLayout(act);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        barRow.setPadding(dp(18), 0, dp(18), 0);
        barRow.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, barH));
        dot = new View(act);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(Ui.accent(act));
        dot.setBackground(dg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dlp.rightMargin = dp(12);
        dot.setLayoutParams(dlp);
        barRow.addView(dot);
        barText = new TextView(act);
        barText.setText(Strings.chatBarHint());
        barText.setTextSize(16);
        barText.setTextColor(Ui.sub(act));
        barText.setSingleLine(true);
        barText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        barRow.addView(barText, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        barRow.setOnClickListener(v -> setState(ST_HALF, true));
        col.addView(barRow);

        // 升起态：快捷钮一排＋ChatPanel 宿主
        raisedBox = new LinearLayout(act);
        raisedBox.setOrientation(LinearLayout.VERTICAL);
        raisedBox.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        raisedBox.setVisibility(View.GONE);
        LinearLayout quickRow = new LinearLayout(act);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setPadding(dp(16), dp(2), dp(16), dp(8));
        quickRow.addView(quickChip(Strings.chatBarQuickCreate(), v -> onQuickCreate()));
        quickRow.addView(quickChip(Strings.chatBarQuickPlan(), v -> onQuickPlan()));
        quickRow.addView(quickChip(Strings.chatBarQuickCurrent(), v -> onQuickCurrent()));
        raisedBox.addView(quickRow);
        panelHost = new FrameLayout(act);
        raisedBox.addView(panelHost, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        col.addView(raisedBox);

        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, barH);
        slp.gravity = Gravity.BOTTOM;
        rootFrame.addView(sheet, slp);
        applyGeometry(barH); // 初始 BAR 态：套上悬浮留边与圆角

        // 根高变化（旋转/键盘 adjustResize）时按当前态同步几何
        layoutListener = () -> {
            if (state == ST_BAR) applyGeometry(barH);
            else applyGeometry(state == ST_HALF ? halfH() : fullH());
        };
        rootFrame.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);

        startBreathing();
    }

    /** v2.11.0：在场监听——升起（点开/拖起/快捷钮涨起）与收起各回调一次。 */
    public void setPresenceListener(Runnable onRise, Runnable onCollapse) {
        riseListener = onRise;
        collapseListener = onCollapse;
    }

    /** 当前是否处于升起态（HALF/FULL）。 */
    public boolean isRaised() { return state != ST_BAR; }

    /** 收起到 BAR 态（宿主返回键先收聊天层时用）。 */
    public void collapse() { if (state != ST_BAR) setState(ST_BAR, false); }

    private void firePresence(int oldState, int newState) {
        if (oldState == ST_BAR && newState != ST_BAR && riseListener != null) riseListener.run();
        if (oldState != ST_BAR && newState == ST_BAR && collapseListener != null) collapseListener.run();
    }

    /** 宿主销毁时调：停动画、摘监听、摘面板主线监听。 */
    public void detach() {
        if (breath != null) breath.cancel();
        if (layoutListener != null && rootFrame.getViewTreeObserver().isAlive()) {
            rootFrame.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
        }
        if (panel != null) panel.detach();
    }

    // ---------------- 形态 ----------------

    private void startBreathing() {
        breath = ValueAnimator.ofFloat(0f, 1f);
        breath.setDuration(1700);
        breath.setRepeatCount(ValueAnimator.INFINITE);
        breath.setRepeatMode(ValueAnimator.REVERSE);
        breath.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            float s = 1f + 0.28f * f;
            dot.setScaleX(s);
            dot.setScaleY(s);
            dot.setAlpha(0.6f + 0.4f * f);
        });
        breath.start();
    }

    private int rootH() {
        int h = rootFrame.getHeight();
        if (h <= 0) h = act.getResources().getDisplayMetrics().heightPixels;
        return h;
    }

    private int halfH() {
        int def = Math.max(barH + dp(140), Math.round(rootH() * 0.45f));
        int custom = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
                .getInt(PREF_HALF_H, 0);
        if (custom <= 0) return def;
        // 自定义中间档也要夹在底档与顶档之间（顶档口径与 fullH 一致地算，
        // 不回调 fullH() 以免与 halfH 互相递归）
        int lo = barH + dp(80);
        int hi = Math.max(lo, Math.round(rootH() * 0.92f) - dp(40));
        return Math.max(lo, Math.min(hi, custom));
    }

    private static final String PREFS = "bottom_chat_bar";
    private static final String PREF_HALF_H = "half_h_px";

    private int fullH() { return Math.max(halfH(), Math.round(rootH() * 0.92f)); }

    private int sheetH() {
        return sheet.getLayoutParams() == null ? barH : sheet.getLayoutParams().height;
    }

    private void applyGeometry(int h) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sheet.getLayoutParams();
        lp.height = h;
        // v2.11.1：BAR 态改 Notion 式悬浮——左右与底部各留 12dp、四角大圆角，
        // 靠 elevation 柔和阴影浮在页面内容之上；HALF/FULL 升起态恢复满宽
        // 贴底、只圆上角（同 v2.10.0），拖动吸附与键盘 adjustResize 几何不变
        boolean floating = state == ST_BAR;
        int m = floating ? dp(12) : 0;
        lp.leftMargin = m;
        lp.rightMargin = m;
        lp.bottomMargin = m;
        float r = floating ? dp(24) : dp(18);
        sheetBg.setCornerRadii(floating
                ? new float[]{r, r, r, r, r, r, r, r}
                : new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setLayoutParams(lp);
    }

    private void setState(int s, boolean focus) {
        int old = state;
        state = s;
        firePresence(old, s);
        if (s != ST_BAR) {
            ensurePanel();
            panel.markSessionSeen(); // 正在看本场（默认主线），与打开聊天大窗同口径
        }
        boolean raised = s != ST_BAR;
        handleZone.setVisibility(raised ? View.VISIBLE : View.GONE);
        raisedBox.setVisibility(raised ? View.VISIBLE : View.GONE);
        barRow.setVisibility(raised ? View.GONE : View.VISIBLE);
        applyGeometry(s == ST_BAR ? barH : s == ST_HALF ? halfH() : fullH());
        if (s == ST_BAR) {
            if (panel != null) panel.defocusInput();
        } else if (focus && panel != null) {
            sheet.post(() -> panel.focusInput());
        }
    }

    private boolean onDragTouch(View v, MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                dragMoved = false;
                dragStartMs = ev.getEventTime();
                dragStartY = ev.getRawY();
                dragStartH = sheetH();
                if (vTracker != null) vTracker.recycle();
                vTracker = VelocityTracker.obtain();
                vTracker.addMovement(ev);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return true;
                if (vTracker != null) vTracker.addMovement(ev);
                if (Math.abs(ev.getRawY() - dragStartY) > dp(6)) dragMoved = true;
                int h = dragStartH + Math.round(dragStartY - ev.getRawY());
                h = Math.max(barH, Math.min(fullH(), h));
                if (h > barH && state == ST_BAR) {
                    // 从收起态被拖起：先把升起态内容亮出来再跟手
                    state = ST_HALF;
                    firePresence(ST_BAR, ST_HALF);
                    handleZone.setVisibility(View.VISIBLE);
                    raisedBox.setVisibility(View.VISIBLE);
                    barRow.setVisibility(View.GONE);
                    ensurePanel();
                }
                applyGeometry(h);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                float vy = 0f;
                if (vTracker != null) {
                    vTracker.addMovement(ev);
                    vTracker.computeCurrentVelocity(1000);
                    vy = vTracker.getYVelocity();
                    vTracker.recycle();
                    vTracker = null;
                }
                // 单击拖柄（几乎没动、很快抬手）＝把当前高度定为中间档：
                // 明确手势＋toast 反馈，不磁吸、不改当前高度
                if (ev.getActionMasked() == MotionEvent.ACTION_UP && !dragMoved
                        && ev.getEventTime() - dragStartMs < 350) {
                    pinHalf(sheetH());
                    return true;
                }
                setState(snapTarget(sheetH(), vy), false);
                return true;
            default:
                return true;
        }
    }

    // ---------------- 聊天本体 ----------------

    private void ensurePanel() {
        if (panel != null) return;
        panel = new ChatPanel(act, panelHost, false);
        panel.setOnSendListener(() -> setState(ST_FULL, false));
        panel.setDraftListener(text -> {
            if (text == null || text.trim().isEmpty()) {
                barText.setText(Strings.chatBarHint());
                barText.setTextColor(Ui.sub(act));
            } else {
                barText.setText(text.trim());
                barText.setTextColor(Ui.text(act));
            }
        });
        String tid = currentTaskId();
        if (tid != null) panel.setTaskContext(tid);
    }

    /** 当前任务口径与行页同款：计时中优先，否则暂停中的那件。 */
    private String currentTaskId() {
        String tid = null;
        if (TimerState.isRunning(act)) tid = TimerState.taskId(act);
        else tid = TimerState.pausedTaskId(act);
        return tid == null || tid.isEmpty() ? null : tid;
    }

    // ---------------- 快捷钮 ----------------

    private TextView quickChip(String label, View.OnClickListener onClick) {
        TextView chip = new TextView(act);
        chip.setText(label);
        chip.setTextSize(13.5f);
        chip.setTextColor(Ui.text(act));
        chip.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ui.muted(act));
        g.setCornerRadius(dp(16));
        chip.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        chip.setLayoutParams(lp);
        chip.setOnClickListener(onClick);
        return chip;
    }

    /** 创建一个任务：涨满，草稿空时预填起头，补上任务名发送即走现行提案卡路径。 */
    private void onQuickCreate() {
        ensurePanel();
        panel.bindSession(ChatStore.MAIN);
        setState(ST_FULL, false);
        if (panel.draftText().trim().isEmpty()) panel.setDraft(Strings.chatBarCreateDraft());
        sheet.post(() -> panel.focusInput());
    }

    /** 改今天的安排：先把今日未完成安排摘要发进主线，再聚焦接着聊。 */
    private void onQuickPlan() {
        ensurePanel();
        panel.bindSession(ChatStore.MAIN);
        setState(ST_FULL, false);
        panel.appendAssistantText(buildTodaySummary());
        sheet.post(() -> panel.focusInput());
    }

    /** 改现在的任务：当前任务的活卡片亮进对话，点卡即改；没有当前任务则提示。 */
    private void onQuickCurrent() {
        ensurePanel();
        String tid = currentTaskId();
        // v2.12.0：改这件任务的对话归这件任务的场
        if (tid != null) panel.bindSession(tid);
        boolean shown = tid != null && panel.presentTaskCard(tid, Strings.chatBarCurrentLead());
        if (shown) {
            panel.setTaskContext(tid);
            setState(ST_FULL, false);
        } else {
            Toast.makeText(act, Strings.chatBarNoCurrent(), Toast.LENGTH_LONG).show();
            setState(ST_HALF, true);
        }
    }

    /** 今日安排摘要（本地拼文字）：未完成、非 AI，按现行可见排序，上限 8 件。 */
    private String buildTodaySummary() {
        TaskStore store = new TaskStore(act);
        List<TaskItem> list = store.visibleSorted();
        StringBuilder sb = new StringBuilder(Strings.chatBarSummaryLead());
        int n = 0;
        for (TaskItem t : list) {
            if (t.isDoneToday() || t.isAi()) continue;
            if (n >= 8) break;
            sb.append("\n· ").append(t.title);
            if (t.durationMinutes > 0) {
                sb.append(Strings.en() ? " (" : "（").append(t.durationMinutes)
                        .append(Strings.en() ? " min)" : " 分钟）");
            }
            if (t.deadline != null && !t.deadline.isEmpty()) {
                sb.append(Strings.en() ? " · due " : " · 截止 ").append(t.deadline);
            }
            n++;
        }
        return n == 0 ? Strings.chatBarSummaryEmpty() : sb.toString();
    }

    /**
     * 磁吸归档（v2.11.1）：拖动跟手，松手归三档——带甩动速度（约 300dp/s
     * 以上）按方向进下一档；基本静止时吸到最近的一档。按住拖动期间不
     * 跳档，用户原话「按住不动就停在那个位置」指跟手不乱跳，归档只在
     * 松手时发生。
     */
    private int snapTarget(int h, float vyPxPerSec) {
        int[] hs = {barH, halfH(), fullH()};
        int fling = dp(300);
        if (vyPxPerSec < -fling) {           // 向上甩：进上面最近的一档
            for (int i = 0; i < hs.length; i++) {
                if (hs[i] > h + dp(2)) return i;
            }
            return ST_FULL;
        }
        if (vyPxPerSec > fling) {            // 向下甩：进下面最近的一档
            for (int i = hs.length - 1; i >= 0; i--) {
                if (hs[i] < h - dp(2)) return i;
            }
            return ST_BAR;
        }
        int best = ST_BAR, bestD = Integer.MAX_VALUE;   // 静止：最近档
        for (int i = 0; i < hs.length; i++) {
            int d = Math.abs(hs[i] - h);
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    /** 单击拖柄定档：当前高度存为自定义中间档（夹在底/顶档之间），toast 确认。 */
    private void pinHalf(int h) {
        int lo = barH + dp(80);
        int hi = Math.max(lo, Math.round(rootH() * 0.92f) - dp(40));
        int v = Math.max(lo, Math.min(hi, h));
        act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
                .edit().putInt(PREF_HALF_H, v).apply();
        Toast.makeText(act, Strings.chatBarHalfPinned(), Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * act.getResources().getDisplayMetrics().density + 0.5f);
    }
}
