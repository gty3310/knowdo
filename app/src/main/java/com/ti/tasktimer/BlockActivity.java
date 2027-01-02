package com.ti.tasktimer;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * 分神处置盖屏（v1.80.0）：被盖住的软件在前台时全屏盖住它，固定 3 分钟，
 * 倒计时到 0 自动收起。风格同 GuardActivity（米白底、大标题、大按钮），
 * 内容极简：标题＋倒计时＋当前任务＋「回到任务」。屏上不放任何解封
 * 入口——提前解封每天限一次、只能在设置页里解。显示期间压住悬浮窗
 * （照 GuardActivity 的做法，onDestroy 恢复）。
 */
public class BlockActivity extends Activity {
    /** 大窗点「这是误判」转回原页时带上（issue #28）：原页直接进申诉态，不用再点一次。 */
    public static final String EXTRA_OPEN_APPEAL = "open_appeal";

    private static volatile BlockActivity current;

    public static boolean isShowing() { return current != null; }

    /** 外部收起（用户切去别的软件／解封／到点清状态时调用）。 */
    public static void dismissCurrent() {
        BlockActivity a = current;
        if (a != null) a.finish();
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView countView;
    private OverturnFlow.Box overturnBox;
    private String difficulty = ScreenGuardPrefs.DIFF_MEDIUM;
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (refresh()) handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        if (!AppBlock.isActive(this)) { finish(); return; }
        current = this;
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        AlertHelper.cancelBlock(this);
        FloatingWindow.setSuppressed(true);

        String appName = AppLister.labelOf(this, AppBlock.activePkg(this));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Kit.bg(this));
        int pad = dp(28);
        root.setPadding(pad, dp(56), pad, pad);
        // 整页可滚动（issue #28，照 GuardActivity v1.25.0 修法）：申诉区挂在
        // 页面最后，裸 LinearLayout 时总高超一屏就被挤出屏幕、滑不到——
        // 这正是盖屏申诉死循环的一半。ADJUST_RESIZE 让键盘弹起时页面缩高、
        // 申诉区随 ScrollView 滚入可见区
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ScrollView scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Kit.bg(this));
        scrollView.setFillViewport(true);
        scrollView.addView(root);
        setContentView(scrollView);

        TextView title = new TextView(this);
        title.setText(Strings.blockTitle(appName));
        title.setTextSize(Kit.TITLE);
        title.setTextColor(Kit.ink(this));
        root.addView(title);

        countView = new TextView(this);
        countView.setTextSize(54);
        countView.setTextColor(Kit.ink(this));
        countView.setPadding(0, dp(28), 0, dp(8));
        root.addView(countView);

        TextView task = new TextView(this);
        task.setText(Strings.blockTaskLine(TimerState.taskTitle(this)));
        task.setTextSize(Kit.BODY);
        task.setTextColor(Kit.ink(this));
        task.setPadding(0, dp(10), 0, dp(36));
        root.addView(task);

        // 按钮和聊天框放在一组里：聊天框打开时原地换掉这两个钮
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        root.addView(actions);

        Button back = Kit.primary(this, Strings.backToTask(), null);
        back.setOnClickListener(v -> {
            AppBlock.endAppeal(this); // 离开申诉：清进行中标记（issue #28）
            String id = TimerState.taskId(this);
            TaskItem t = (id == null || id.isEmpty()) ? null : new TaskStore(this).byId(id);
            GuardActions.redirectToTask(this, t);
            finish();
        });
        actions.addView(back, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        difficulty = ScreenGuardPrefs.guardDifficulty(this);
        boolean easy = ScreenGuardPrefs.DIFF_EASY.equals(difficulty);
        Button overturn = Kit.secondary(this, easy ? Strings.overturnThis() : Strings.notDrifting(), null);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        op.topMargin = dp(12);
        overturn.setLayoutParams(op);
        overturn.setOnClickListener(v -> {
            if (!ScreenGuardPrefs.DIFF_EASY.equals(difficulty)) AppBlock.beginAppeal(this);
            OverturnFlow.onMisjudgeClicked(overturnHost(), difficulty, overturnBox);
            restoreDraft();
        });
        actions.addView(overturn);

        if (!ScreenGuardPrefs.DIFF_EASY.equals(difficulty)) {
            overturnBox = OverturnFlow.build(overturnHost(), actions);
        }

        refresh();
        handler.postDelayed(ticker, 500);
        // 大窗转回原页（或申诉中被重拉）：直接进申诉态，不用再点一次「这是误判」
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_OPEN_APPEAL, false)) {
            openAppeal();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_APPEAL, false)) {
            openAppeal();
        }
    }

    /** 直接展开申诉区（issue #28）：置申诉标记＋展开＋回填草稿；easy 档点即放行。 */
    private void openAppeal() {
        if (ScreenGuardPrefs.DIFF_EASY.equals(difficulty)) {
            OverturnFlow.onMisjudgeClicked(overturnHost(), difficulty, null);
            return;
        }
        AppBlock.beginAppeal(this);
        OverturnFlow.onMisjudgeClicked(overturnHost(), difficulty, overturnBox);
        restoreDraft();
    }

    /** 申诉区已展开且留有草稿时回填（草稿在 onPause 时存，见 AppBlock.saveDraft）。 */
    private void restoreDraft() {
        if (overturnBox == null || overturnBox.root.getVisibility() != View.VISIBLE) return;
        if (overturnBox.input.getText() != null
                && !overturnBox.input.getText().toString().isEmpty()) return;
        String d = AppBlock.draft(this);
        if (d != null && !d.isEmpty()) {
            overturnBox.input.setText(d);
            overturnBox.state.setText(Strings.appealDraftRestored());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        FloatingWindow.setSuppressed(true); // 回到前台重新让位（onPause 时已放悬浮窗回来）
        if (countView != null) refresh();
    }

    @Override
    protected void onPause() {
        // 申诉写了一半被收起/切走：草稿先存下，重建时回填（issue #28）
        if (overturnBox != null && overturnBox.root.getVisibility() == View.VISIBLE
                && overturnBox.input.getText() != null) {
            AppBlock.saveDraft(this, overturnBox.input.getText().toString());
        }
        FloatingWindow.unsuppressAndShow(this);
        super.onPause();
    }

    /** 刷新倒计时；盖住已结束（到点／被解封）时收起本页并返回 false。 */
    private boolean refresh() {
        long until = AppBlock.until(this);
        long left = until - System.currentTimeMillis();
        if (until == 0) { finish(); return false; }
        if (left <= 0) { AppBlock.clear(this); return false; }
        long sec = (left + 999) / 1000;
        countView.setText(String.format(Locale.US, "%d:%02d", sec / 60, sec % 60));
        return true;
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        handler.removeCallbacks(ticker);
        FloatingWindow.unsuppressAndShow(this);
        super.onDestroy();
    }

    private OverturnFlow.Host overturnHost() {
        return new OverturnFlow.Host() {
            @Override public android.app.Activity activity() { return BlockActivity.this; }
            @Override public String situation() {
                String pkg = AppBlock.activePkg(BlockActivity.this);
                String out = "这个软件被暂停 3 分钟了："
                        + (pkg == null ? "" : "「" + AppLister.labelOf(BlockActivity.this, pkg) + "」");
                if (!AppBlock.isContent(BlockActivity.this)) return out;
                String cat = AppBlock.category(BlockActivity.this);
                return out + "，原因是屏幕内容像是「" + ContentAnalyzer.label(cat == null ? "" : cat) + "」";
            }
            @Override public void allow() {
                String cat = AppBlock.category(BlockActivity.this);
                String pkg = AppBlock.activePkg(BlockActivity.this);
                OverturnFlow.allowGuard(BlockActivity.this, AppBlock.isContent(BlockActivity.this),
                        cat == null ? "" : cat, pkg == null ? "" : pkg);
            }
            @Override public void finishAfterAllow() { finish(); }
            @Override public void onChatClosed() { AppBlock.endAppeal(BlockActivity.this); }
        };
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
