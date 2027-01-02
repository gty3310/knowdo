package com.ti.tasktimer;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 专注守卫全屏问询页：计时中打开了无关软件时弹出。
 * 按钮：立即回到任务（跳回主软件/当前任务页）/ 切换任务（v1.83.0，去选
 * 下一个任务页）/「最后再看多久」四钮（马上封／再看 1、3、5 分钟，点任一
 * 钮即记一次分神，宽限到点按处置设置执行）/ 这是误判，本次放行 /
 * 和 AI 聊聊。（v1.80.0 起本页不再有自检行。）
 */
public class GuardActivity extends Activity {
    public static final String EXTRA_PKG = "fg_pkg";
    /** 屏幕内容守卫模式（EXTRA_SOURCE="content"）：按内容类别问询，证据在 EXTRA_DETAIL。 */
    public static final String EXTRA_SOURCE = "source";
    public static final String EXTRA_CATEGORY = "category";
    public static final String EXTRA_DETAIL = "detail";
    /** 名单黑问询的理由（v1.26.0）：一句完整的话，点明该软件在当前任务黑名单里；缺省走原文案。 */
    public static final String EXTRA_REASON = "reason";
    /** 经大窗转回本页（v1.97.0，申诉要打字时）：问询计数已由大窗 onShown 记过，本页不再重复记。 */
    public static final String EXTRA_FROM_OVERLAY = "from_overlay";
    /** 大窗点「我那并不是在分神」转回本页时带上：直接打开聊天框。 */
    public static final String EXTRA_OPEN_CHAT = "open_chat";

    /** 外部收起句柄（issue #27 免监测收尾用）：照 BlockActivity 的静态 current 模式。 */
    private static volatile GuardActivity current;

    public static void dismissCurrent() {
        GuardActivity a = current;
        if (a != null) a.finish();
    }

    private String fgPkg;
    private boolean contentMode;
    private String category = "";
    /** 暂停期问询（v1.96.0）：暂停中被内容守卫按暂停目的抓到——文案对着目的、不记分神。 */
    private boolean pauseGuardMode;

    // 守卫难度三档（v1.83.0）：本次问询的任务与难度
    private String taskId = "";
    private String difficulty = ScreenGuardPrefs.DIFF_MEDIUM;
    private boolean hardQuotaExhausted;

    // 分神记录（v1.80.0）：点任一宽限钮＝承认分神，在这里记一次等价于旧
    // 「没有」的自检记录（didRight=false）；每次问询只记一次
    private boolean driftRecorded;

    // 宽限到点处理方式（v1.21.3 布尔 → v1.80.0 三档枚举，仅 content 模式显示选择行）
    private String graceAction = ScreenGuardPrefs.ACTION_BLOCK;
    private final List<Button> graceModeBtns = new ArrayList<>();

    // 宽松四档形态（v1.98.0，与大窗版 GuardOverlay 同口径）：2＝极简问询、
    // 0＝全额停稳（先呼吸＋反思一问，宽限钮后置解禁）；其余走标准形态
    private int leniency = -1;
    private boolean l0Mode;
    private boolean breathDone;
    private boolean reflectDone;
    private long breathEndMs;
    private int breathTotalSec;
    private TextView breathText;
    private final List<Button> l0GateBtns = new ArrayList<>();
    private final List<Button> chipBtns = new ArrayList<>();
    private final android.os.Handler breathHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable breathTick = new Runnable() {
        @Override public void run() {
            if (isFinishing() || breathDone || breathEndMs <= 0 || breathText == null) return;
            long remainMs = breathEndMs - System.currentTimeMillis();
            if (remainMs <= 0) {
                breathDone = true;
                breathText.setText("呼吸完成");
                refreshL0Gates();
                return;
            }
            long elapsed = breathTotalSec - (remainMs + 999) / 1000;
            boolean inhale = (elapsed / 4) % 2 == 0;
            breathText.setText("呼吸：" + (inhale ? "吸气" : "呼气")
                    + " · 还剩 " + (remainMs + 999) / 1000 + " 秒");
            breathHandler.postDelayed(this, 250);
        }
    };

    private ScrollView scrollView;
    private LinearLayout actionsBox;

    private OverturnFlow.Box overturnBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        current = this;
        Strings.init(this);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        fgPkg = getIntent().getStringExtra(EXTRA_PKG);
        if (fgPkg == null) fgPkg = "";
        contentMode = "content".equals(getIntent().getStringExtra(EXTRA_SOURCE));
        if (contentMode) {
            String cat = getIntent().getStringExtra(EXTRA_CATEGORY);
            category = cat == null ? "" : cat;
        }
        // 暂停期判定（v1.96.0）：内容问询且当前正处暂停（有暂停槽、没在计时）
        pauseGuardMode = contentMode && TimerState.isPaused(this) && !TimerState.isRunning(this);
        // 难度与计数快照（v1.83.0）：问询计数在「新开一页」时记一次——
        // 同一页被重拉回前台走 onResume/onNewIntent、不再过 onCreate，不重复计。
        // 逻辑日口径在 GuardLedger 内。误判钮每次都显示，不再用开页前次数做中等档显隐。
        String tid0 = TimerState.taskId(this);
        taskId = tid0 == null ? "" : tid0;
        difficulty = ScreenGuardPrefs.guardDifficulty(this);
        if (savedInstanceState == null && !getIntent().getBooleanExtra(EXTRA_FROM_OVERLAY, false)) {
            GuardLedger.noteInquiry(this, taskId);
        }
        hardQuotaExhausted = ScreenGuardPrefs.DIFF_HARD.equals(difficulty)
                && GuardLedger.hardGraceUsed(this) >= ScreenGuardPrefs.hardGraceQuota(this);
        // 宽松档（v1.98.0）：只对内容模式生效；名单模式恒标准形态
        leniency = contentMode ? VerdictEngine.lastInquiryLeniency(this) : -1;
        l0Mode = contentMode && leniency == LeniencyGate.L0;
        AlertHelper.cancelGuard(this);
        Vibrator vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vib != null) vib.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Kit.bg(this));
        int pad = dp(Kit.SIDE);
        root.setPadding(pad, dp(56), pad, pad);
        // 整页可滚动（v1.25.0 修复）：本页内容＝标题＋多行说明＋立志行＋宽限钮
        // ＋多个按钮，总高在小屏/大字体下可能超出一屏；裸 LinearLayout 直接
        // setContentView、无 ScrollView 时，超出的底部按钮会被挤出屏幕且滑不到。
        // 套上 ScrollView 后任何内容组合下所有按钮都可达；fillViewport 让短内容
        // （专注模式无宽限行时）视觉与原来一致。
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Kit.bg(this));
        scrollView.setFillViewport(true);
        scrollView.addView(root);
        setContentView(scrollView);

        root.addView(Kit.title(this, "你是在做正确的任务吗？"));

        TextView sub = new TextView(this);
        if (contentMode) {
            String detail = getIntent().getStringExtra(EXTRA_DETAIL);
            if (pauseGuardMode) {
                // 暂停期（v1.96.0）：参照是暂停目的，不是被暂停的任务
                String reason = TimerState.pauseReason(this);
                sub.setText("暂停去做：「" + (reason == null ? "" : reason) + "」\n屏幕内容守卫检测到「"
                        + ContentAnalyzer.label(category) + "」："
                        + (detail == null ? "" : detail)
                        + "\n截图只在本机分析、已经销毁，不会保存或上传");
            } else {
                sub.setText("当前任务：「" + TimerState.taskTitle(this) + "」\n屏幕内容守卫检测到「"
                        + ContentAnalyzer.label(category) + "」："
                        + (detail == null ? "" : detail)
                        + "\n截图只在本机分析、已经销毁，不会保存或上传。");
            }
        } else {
            String reason = getIntent().getStringExtra(EXTRA_REASON);
            if (reason != null && !reason.isEmpty()) {
                // 名单黑问询（v1.26.0）：理由本身已点明「在黑名单里」，直接作副文案
                sub.setText("当前任务：「" + TimerState.taskTitle(this) + "」\n" + reason + "。");
            } else {
                String appLabel = AppLister.labelOf(this, fgPkg);
                sub.setText("当前任务：「" + TimerState.taskTitle(this) + "」\n你打开了「" + appLabel + "」，它不在这个任务的专注规则里。");
            }
        }
        sub.setTextSize(Kit.BODY);
        sub.setTextColor(Kit.ink(this));
        sub.setPadding(dp(Kit.INSET), dp(12), dp(Kit.INSET), dp(30));
        root.addView(sub);

        // 立志常驻（v1.12.0）：设了志就在问询页上多一行金字，没设不显示
        TextView asp = Aspiration.makeView(this, false);
        if (asp != null) {
            asp.setPadding(0, 0, 0, dp(22));
            root.addView(asp, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }


        // 应答按钮区
        actionsBox = new LinearLayout(this);
        actionsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(actionsBox);

        // 极简问询（v1.98.0，宽松 L2 假分神·大概）：一个大按钮一键放行——
        // 不用写解释、不过呼吸门、不记分神；放行即把当前流水段标成临时
        // 任务段。下面另留一个「回到任务」出口（同样不记分神）。
        if (contentMode && leniency == LeniencyGate.L2) {
            Button busy = bigButton("在忙正事", true);
            busy.setOnClickListener(v -> {
                ActivityStream.markCurrentTempTask(this);
                finish();
            });
            actionsBox.addView(busy);
            spacer(actionsBox, 16);
            Button back = bigButton(pauseGuardMode ? "回到要做的事" : "立即回到任务", false);
            back.setOnClickListener(v -> {
                if (pauseGuardMode) { finish(); return; }
                VerdictEngine.contentImmediate(this);
                finish();
            });
            actionsBox.addView(back);
            return;
        }

        // 全额停稳（v1.98.0，宽松 L0 真分神·明确）：先呼吸、再反思一问，
        // 两样都做完宽限钮才解禁（收紧）；回到任务/马上封/切换/申诉不受门控
        if (l0Mode) buildL0Block(actionsBox);

        Button now = bigButton(pauseGuardMode ? "回到要做的事" : "立即回到任务", true);
        now.setOnClickListener(v -> {
            // 暂停期（v1.96.0）：没有「正在做的任务」可跳回，关页回当前屏幕即可
            if (pauseGuardMode) { finish(); return; }
            if (contentMode) VerdictEngine.contentImmediate(this);
            else FocusGuard.chooseImmediate(this);
            finish();
        });
        actionsBox.addView(now);
        spacer(actionsBox, 16);

        // 切换任务（v1.83.0 F1）：直接去已有的「选择下一个任务」页选新任务开始
        // 计时；不记分神、不执行处置，本次问询就此作罢
        Button switchTask = bigButton(Strings.guardSwitchTask(), false);
        switchTask.setOnClickListener(v -> {
            try { MainActivity.openXing(this); }
            catch (Exception ignored) { }
            finish();
        });
        actionsBox.addView(switchTask);
        spacer(actionsBox, 16);

        // 宽限区（v1.83.0 F5）：困难档当日配额已用完时整区不渲染——时长钮
        // 与处置选择行都不出现，只剩回到任务／切换任务／误判／聊聊
        if (!hardQuotaExhausted) {
            TextView lastLook = new TextView(this);
            lastLook.setText(Strings.lastLookQ());
            lastLook.setTextSize(Kit.BODY);
            lastLook.setTextColor(Kit.ink(this));
            lastLook.setPadding(0, dp(4), 0, dp(8));
            actionsBox.addView(lastLook);

            LinearLayout gr1 = scRow(actionsBox);
            gr1.addView(graceButton(Strings.graceBlockNow(), 0));
            gr1.addView(graceButton(Strings.graceLook1(), 60));
            LinearLayout gr2 = scRow(actionsBox);
            gr2.addView(graceButton(Strings.graceLook3(), 180));
            gr2.addView(graceButton(Strings.graceLook5(), 300));

            // 处置三档选择行（仅内容模式）自 v1.83.0 起排在宽限时长钮之后（两组互换）
            if (contentMode) buildGraceModeRow(actionsBox);

            spacer(actionsBox, 24);
        }

        // 「这是误判」只留在简单档（点即放行）。中等/困难要说清楚，走下面的对话
        if (ScreenGuardPrefs.DIFF_EASY.equals(difficulty)) {
            Button allow = bigButton(contentMode ? "这是误判，本次放行这一类" : "这是误判，本次放行它", false);
            allow.setOnClickListener(v -> OverturnFlow.allowNow(overturnHost()));
            actionsBox.addView(allow);
            spacer(actionsBox, 12);
        }
        // 我那并不是在分神（用户 2027-01-02）：原地变聊天框，见 OverturnFlow
        Button talk = bigButton(Strings.notDrifting(), false);
        talk.setOnClickListener(v -> OverturnFlow.reveal(overturnHost(), overturnBox));
        actionsBox.addView(talk);
        overturnBox = OverturnFlow.build(overturnHost(), actionsBox);
        spacer(actionsBox, 12);

        // 和 AI 聊聊（v1.24.0）：直达「聊聊」页签并带上当前任务上下文。
        // 只是换个地方说话——问询本身不做任何裁决（回到任务/宽限/放行都还没选），
        // 聊天里 AI 已收到分神主动消息（内容守卫确认分神时落账），可以接着聊。
        Button chat = bigButton(Strings.en() ? "Chat with AI about this" : "和 AI 聊聊", false);
        chat.setOnClickListener(v -> {
            android.content.Intent i = new android.content.Intent(this, MainActivity.class);
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                    | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
            i.putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_CHAT);
            String tid = TimerState.taskId(this);
            if (tid != null && !tid.isEmpty()) i.putExtra(MainActivity.EXTRA_CHAT_TASK, tid);
            try { startActivity(i); } catch (Exception ignored) { }
            finish();
        });
        actionsBox.addView(chat);

        // 诊断行（v1.21.4）：只在 diag_mode 开启、且本次问询是语义判定在
        // 降级状态下触发时，才在页底显示这一行；普通用户永不出现
        if (contentMode && ScreenGuardPrefs.diagMode(this)
                && VerdictEngine.lastInquirySemanticDegraded(this)) {
            TextView diag = new TextView(this);
            diag.setText("大模型无法连接，用本地小模型");
            diag.setTextSize(Kit.NOTE);
            diag.setTextColor(Kit.sub(this));
            diag.setPadding(0, dp(20), 0, 0);
            root.addView(diag);
        }
        if (overturnBox != null && getIntent().getBooleanExtra(EXTRA_OPEN_CHAT, false)) {
            OverturnFlow.reveal(overturnHost(), overturnBox);
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        // 本页是单实例：大窗要求开聊天框时按新的问询重建
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_CHAT, false)) {
            setIntent(intent);
            recreate();
        }
    }

    private OverturnFlow.Host overturnHost() {
        return new OverturnFlow.Host() {
            @Override public android.app.Activity activity() { return GuardActivity.this; }
            @Override public String situation() {
                return GuardOverlay.situation(GuardActivity.this, contentMode, pauseGuardMode,
                        category, fgPkg, getIntent().getStringExtra(EXTRA_REASON));
            }
            @Override public void allow() {
                OverturnFlow.allowGuard(GuardActivity.this, contentMode, category, fgPkg);
            }
            @Override public void finishAfterAllow() { finish(); }
            @Override public void onChatClosed() { }
        };
    }

    // ---------------- 宽限到点处理方式（v1.21.3，仅内容守卫模式） ----------------

    /**
     * 选宽限时长后一并选到点怎么办：关掉软件／放到后台／暂停软件 3 分钟
     * （v1.80.0 起三档，默认暂停软件；v1.83.0 改名）。点选即存进 ScreenGuardPrefs，下次问询
     * 默认沿用上次的选择；名单模式不显示本行、共用同一份设置（设置页可
     * 改）；到点由 VerdictEngine.applyEnforcement 按这个选择执行。
     */
    private void buildGraceModeRow(LinearLayout root) {
        graceAction = ScreenGuardPrefs.graceAction(this);
        TextView label = new TextView(this);
        label.setText(Strings.graceActionQ());
        label.setTextSize(17);
        label.setTextColor(Kit.ink(this));
        root.addView(label);
        LinearLayout row = scRow(root);
        final String[] acts = {ScreenGuardPrefs.ACTION_QUIT, ScreenGuardPrefs.ACTION_BACKGROUND,
                ScreenGuardPrefs.ACTION_BLOCK};
        String[] labels = {Strings.graceActQuit(), Strings.graceActBg(), Strings.graceActBlock()};
        for (int i = 0; i < acts.length; i++) {
            final String act = acts[i];
            Button b = scButton(labels[i]);
            b.setOnClickListener(v -> {
                graceAction = act;
                ScreenGuardPrefs.setGraceAction(this, act);
                refreshGraceModeStyles();
            });
            graceModeBtns.add(b);
            row.addView(b);
        }
        refreshGraceModeStyles();
        spacer(root, 14);
    }

    private void refreshGraceModeStyles() {
        String[] acts = {ScreenGuardPrefs.ACTION_QUIT, ScreenGuardPrefs.ACTION_BACKGROUND,
                ScreenGuardPrefs.ACTION_BLOCK};
        for (int i = 0; i < graceModeBtns.size(); i++) {
            styleScButton(graceModeBtns.get(i), acts[i].equals(graceAction));
        }
    }

    // ---------------- 分神记录＋宽限钮（v1.80.0） ----------------
    /**
     * 点任一宽限钮（包括「马上封」）即承认分神：先记一次自检记录
     * （SelfChecks.begin+answer，didRight=false，与旧版在问询页点「没有」
     * 逐字段等价——知行指数的分神计数就靠这条记录衔接），每次问询只记
     * 一次；再按所选时长安排宽限。「立即回到任务」「误判放行」不记分神。
     */
    private void recordDriftOnce() {
        // 暂停期（v1.96.0 定案）：被抓只记 guard_events 留痕，不写 self_checks、
        // 不计入知行指数分神数——在这里直接跳过，SelfChecks 口径本身不动
        if (pauseGuardMode) return;
        if (driftRecorded) return;
        driftRecorded = true;
        String id = SelfChecks.begin(this, "drift", TimerState.taskId(this));
        SelfChecks.answer(this, id, Boolean.FALSE, null);
    }

    private Button graceButton(String label, final int seconds) {
        Button b = scButton(label);
        b.setOnClickListener(v -> {
            recordDriftOnce();
            if (seconds == 0) {
                // 马上封：不等宽限闹钟/下一拍，当场按处置设置执行（立即处置，不是宽限，不过呼吸门）
                if (contentMode) VerdictEngine.contentEnforceNow(this, category);
                else FocusGuard.chooseGraceImmediate(this, fgPkg);
                finish();
                return;
            }
            if (ScreenGuardPrefs.DIFF_EASY.equals(difficulty)) {
                // easy：v1.80 现行行为——点钮即生效；记一次已生效宽限（与其它档共用一本账）
                if (contentMode) VerdictEngine.contentGrace(this, category, seconds);
                else FocusGuard.chooseGrace(this, fgPkg, seconds);
                GuardLedger.noteGrace(this, taskId);
                finish();
                return;
            }
            // medium / hard：先过深呼吸门——呼吸完成才执行宽限（BreathingActivity
            // 完成点执行原宽限路径并记账）；呼吸时长按该任务当日已生效宽限次数
            // 翻倍：15／30／60，封顶 120 秒
            int n = GuardLedger.graceCount(this, taskId);
            int breath = Math.min(120, 15 << Math.min(n, 3));
            GuardBreath.start(this, breath * 1000L);
            // 注：L0 形态下宽限钮另有呼吸＋反思前置门（见 buildL0Block），
            // 走到这里说明两道前置都已完成，本处呼吸门是难度档原有口径、不变
            android.content.Intent i = new android.content.Intent(this, BreathingActivity.class);
            i.putExtra(BreathingActivity.EXTRA_MODE, contentMode ? "content" : "list");
            i.putExtra(BreathingActivity.EXTRA_PKG, fgPkg);
            i.putExtra(BreathingActivity.EXTRA_CATEGORY, category);
            i.putExtra(BreathingActivity.EXTRA_GRACE_SECONDS, seconds);
            i.putExtra(BreathingActivity.EXTRA_BREATH_SECONDS, breath);
            i.putExtra(BreathingActivity.EXTRA_TASK_ID, taskId);
            try { startActivity(i); } catch (Exception ignored) { }
            finish();
        });
        // L0 全额停稳：宽限时长钮先上锁，呼吸＋反思都做完才解禁（收紧口径）；
        // 「马上封」是立即处置不是宽限，不上锁
        if (l0Mode && seconds > 0) {
            l0GateBtns.add(b);
            b.setEnabled(false);
            b.setAlpha(0.45f);
        }
        return b;
    }

    // ---------------- L0 全额停稳：呼吸＋反思（v1.98.0，与大窗版同口径） ----------------

    /**
     * 呼吸块＋反思一问：呼吸时长按难度档 15/30/45 秒（地板口径，不因任何
     * 返回缩水）；反思一问「刚才是什么把你带走的」点标签即可、不强制打字，
     * 选择只记一条备注留痕。两样都完成才解禁宽限钮；目的不是罚时，是
     * 打断自动驾驶状态。
     */
    private void buildL0Block(LinearLayout box) {
        breathTotalSec = ScreenGuardPrefs.DIFF_HARD.equals(difficulty) ? 45
                : ScreenGuardPrefs.DIFF_EASY.equals(difficulty) ? 15 : 30;
        breathText = new TextView(this);
        breathText.setText("先停下来，跟着呼吸一会儿");
        breathText.setTextSize(17);
        breathText.setTextColor(Kit.ink(this));
        box.addView(breathText);
        Button breathBtn = bigButton("先呼吸（" + breathTotalSec + " 秒）", false);
        breathBtn.setOnClickListener(v -> {
            if (breathEndMs > 0) return;
            breathEndMs = System.currentTimeMillis() + breathTotalSec * 1000L;
            v.setEnabled(false);
            ((Button) v).setText("呼吸中");
            breathHandler.post(breathTick);
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.setMargins(0, dp(10), 0, dp(20));
        box.addView(breathBtn, blp);

        TextView q = new TextView(this);
        q.setText("刚才是什么把你带走的？");
        q.setTextSize(17);
        q.setTextColor(Kit.ink(this));
        box.addView(q);
        String[] tags = {"手痒点开", "消息牵走", "停不下来", "累了想歇", "其实是正事"};
        for (int i = 0; i < tags.length; i += 3) {
            LinearLayout row = scRow(box);
            for (int j = i; j < Math.min(i + 3, tags.length); j++) {
                final String tag = tags[j];
                Button chip = scButton(tag);
                chip.setOnClickListener(v -> {
                    if (reflectDone) return;
                    reflectDone = true;
                    recordReflection(tag);
                    for (Button b : chipBtns) styleScButton(b, b == v);
                    refreshL0Gates();
                });
                chipBtns.add(chip);
                row.addView(chip);
            }
        }
        spacer(box, 20);
    }

    /** 反思选择留痕：一条备注事件（不计分神），只增记录、不动既有事件取值。 */
    private void recordReflection(String tag) {
        try {
            TaskItem t = new TaskItem();
            t.id = taskId;
            t.title = TimerState.taskTitle(this);
            GuardEvents.addNoteTraced(this, t, category, 0f,
                    "真分神反思：" + tag, null, null, null, LeniencyGate.L0);
        } catch (Exception ignored) { }
    }

    private void refreshL0Gates() {
        boolean open = breathDone && reflectDone;
        for (Button b : l0GateBtns) {
            b.setEnabled(open);
            b.setAlpha(open ? 1f : 0.45f);
        }
    }

    private LinearLayout scRow(LinearLayout root) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(r);
        return r;
    }

    private Button scButton(String s) {
        Button b = Kit.secondary(this, s, null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private void styleScButton(Button b, boolean selected) {
        Kit.chosen(b, selected);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 免监测任务（issue #27）：问询不该在这个任务上出现，回到前台即自收
        // （暂停期问询除外——哨兵与本开关无关，pauseGuardMode 时不判闸）
        if (!pauseGuardMode && GuardGate.suppressed(this)) {
            GuardPending.clear(this);
            finish();
            return;
        }
        // 回到前台重新让位：onPause 已放悬浮窗回来，且下层页（如检查页）的 onPause
        // 会在本页 onResume 之前清掉抑制，不在这里补上悬浮窗就会盖在守卫页上
        FloatingWindow.setSuppressed(true);
    }

    @Override
    protected void onPause() {
        FloatingWindow.unsuppressAndShow(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (current == this) current = null;
        breathHandler.removeCallbacks(breathTick);
        // 问询在本页了结（用户点了某个出口正常 finish）：未决落盘清除（v1.97.0）；
        // 系统回收/配置变更等非 finish 销毁不清，留给 GuardPending 重出
        if (isFinishing()) GuardPending.clear(this);
        FloatingWindow.unsuppressAndShow(this);
        super.onDestroy();
    }

    private Button bigButton(String s, boolean main) {
        Button b = main ? Kit.primary(this, s, null) : Kit.secondary(this, s, null);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private void spacer(LinearLayout root, int h) {
        android.view.View v = new android.view.View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        root.addView(v);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
