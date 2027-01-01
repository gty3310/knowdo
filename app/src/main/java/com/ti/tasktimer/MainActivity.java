package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 知行 KnowDo 主界面：Excel 式任务表。
 * 每行：▶ 开始计时 | 任务（点按改名）| 情景（点按多选）| 截止（点按选日期/每日重复）| 时长（点按改分钟）
 * 长按一行：标记完成 / 删除。与 Drive 的 tasks.json 通过「同步」双向合并。
 */
public class MainActivity extends Activity {

    private TaskStore store;
    private TaskAdapter adapter;
    // ---- v1.8.0 新界面状态 ----
    private boolean appliedDark;
    private boolean appliedEn;
    private TextView nowPrincipleView;
    private TextView headStatsView;   // 页头统计一行（必做还剩·全部还剩·今天还剩，时段条刻度行之下）
    private String headStatsShown = ""; // 页头统计行已显示签名，没变就不重设（防闪）
    private TextView liveLeftView; // 正在计时行的「剩余」格，状态条每秒顺手刷新它
    private LinearLayout headerInner;
    private LinearLayout bodyInner;
    private HorizontalScrollView headerScroll;
    private HorizontalScrollView bodyHScroll;
    private boolean syncingScroll;
    private FrameLayout calContainer;
    private CalendarPanel calendarPanel;
    private boolean calOpen;
    // ---- v1.18.0 日历改版：日历进日程页内容区（与任务表左右分屏）、行拖拽 ----
    private FrameLayout rootFrame;
    private ScrollView bodyScrollV;
    private TextView fabView;
    private boolean listDragging; // 主页行正被拖向日历时，整表重画让路（拖完再画）
    private final java.util.Map<String, Integer> splitScheduled = new java.util.HashMap<>(); // 分屏时今日已排：taskId → 最早开始分钟
    // ---- v1.74.0 行页「做任务的人」筛选：0 全部 / 1 我本人 / 2 我的 AI（只作用于本页呈现，不持久化） ----
    private int assigneeFilter = 0;
    private final TextView[] asgFilterChips = new TextView[3];
    // ---- v2.4.0 行页卡片式：卡片/列表一键切换（默认卡片，选择持久化） ----
    // ---- v2.20.0 行页三视图：0 卡片／1 列表／2 便签；actCardMode 保留为「当前是否卡片」的派生值 ----
    private static final String PREF_ACT_CARD_MODE = "act_card_mode";
    private static final String PREF_ACT_VIEW_MODE = "act_view_mode";
    private int actViewMode = 2;
    private boolean actCardMode = true;
    private final TextView[] actModeChips = new TextView[3];
    private LinearLayout tableColView;      // 列表式整套（表头＋表格体），卡片式时隐藏
    private ScrollView cardScrollView;      // 卡片式滚动区，与 tableColView 同位互斥
    private LinearLayout cardInner;
    // ---- v2.20.0 行页便签视图 ----
    private FrameLayout noteWrap;           // 便签整套（展示 ScrollView＋编辑层），与上两者同位互斥
    private ScrollView noteScrollView;
    private LinearLayout noteInner;         // 展示态文档容器
    private LinearLayout noteEditWrap;      // 编辑态（编辑条＋原生 EditText）
    private android.widget.EditText noteEditText;
    private boolean noteEditing;
    private java.util.List<ActDoc.Seg> noteSegs; // 本轮展示的段落（reconcile 后），编辑态进出都以它为账
    private boolean noteWatcherBusy;        // 编辑态 TextWatcher 自改文本时的防递归标志
    private int notePendingNewlineAt = -1;  // 待办的回车位置（onTextChanged 记、afterTextChanged 办）
    private boolean notePendingDelete;      // 待办的一次删字（同上）
    private String expandedCardId;          // 卡片式：当前展开成编辑大卡的任务 id（一次一张）
    private boolean historyFoldOpen;        // 「更早已完成的任务」折叠条是否已点开加载
    // 分组折叠（issue #29）：各日期组的展开态，ui_prefs 持久化（键 list_group_open_<组号>）；
    // 默认只有今天组展开。listForceExpandAll 是给将来搜索入口预留的全展开开关——
    // 行页目前没有任务搜索框，搜索接入时置位它即可（口径：搜索时自动全部展开）。
    private final boolean[] listGroupOpen = new boolean[ListGroups.COUNT];
    private final DeleteUndo deleteUndo = new DeleteUndo(); // issue #30：卡片删除的撤销窗（只留最近一件）
    private LinearLayout undoBar;          // 删除撤销条（懒建，挂行页容器底部、聊天 bar 之上）
    private TextView undoBarText;
    private final Runnable expireUndoBarRunnable = this::expireUndoBar;
    private boolean listForceExpandAll;
    private String pendingWeeklyTaskId;     // 卡内改重复：待选星期的任务（选第一个星期才落盘每周）
    private final java.util.Set<String> fullTextIds = new java.util.HashSet<>(); // 展开卡里已「展开全文」的备注/说明（id:note / id:desc）
    // ---- v2.13.0 行页顶部今日时段条（与今天安排页共用 DayStrip 绘制器） ----
    private FrameLayout dayStrip;
    private TextView dayStripWake, dayStripEnd;
    private int dayStripNowMin = -1;        // 上次画条时的分钟，分钟没变不重画
    private View colGearBtn;                // 列设置齿轮（卡片式时隐藏）
    private final java.util.Map<String, String> todayBlockRange = new java.util.HashMap<>(); // 今日已排时段：taskId → "HH:mm–HH:mm"（最早一块）
    // ---- v1.57.0 行页：日期主轴排序＋「未排期」小标 ----
    private String listLogicToday; // 本轮渲染用的逻辑今天（Rollover 口径），renderTable 每轮刷新
    private final java.util.Set<String> todayBlockIds = new java.util.HashSet<>(); // 今日日程里有块的 taskId（不限分屏形态，只读 schedule）
    // ---- v1.16.0 底部 Tab：日程（原主页内容）／习惯／知行；v1.24.0 加第四签「聊聊」；
    // v1.50.0 五签：第一签改名「行」，第二签新增「知」，其余顺延；
    // v1.82.0 四签：行／知／知行／聊聊（习惯签下线，习惯并入知页「戒」组）；
    // v1.85.0 五签：新增第一签「今天」（打开 App 默认落此页），其余顺延一位。
    // 全仓按索引定位的引用只有下面三处外部调用方，全部用常量名（不受顺延影响）：
    // GuardActivity（EXTRA_OPEN_TAB=TAB_CHAT）、HabitReceiver（TAB_ZHI＋
    // EXTRA_ZHI_GROUP）、本类抽屉/知页跳转（TAB_CHAT/TAB_ZHI 常量名） ----
    public static final String EXTRA_OPEN_TAB = "open_tab";
    /** 守卫问询页「和 AI 聊聊」带过来的上下文任务 id（配合 EXTRA_OPEN_TAB=TAB_CHAT 用）。 */
    public static final String EXTRA_CHAT_TASK = "chat_task_id";
    public static final int TAB_TODAY = 0;
    public static final int TAB_SCHEDULE = 1;
    public static final int TAB_ZHI = 2;
    public static final int TAB_ZHIXING = 3;
    public static final int TAB_CHAT = 4;
    /** v1.82.0：习惯提醒深链指定知页分组（值＝ZhiPage 的组序，如 PAGE_JIE）；配合 EXTRA_OPEN_TAB=TAB_ZHI 使用。 */
    public static final String EXTRA_ZHI_GROUP = "zhi_group";

    /** 找下一件任务：直接打开「行」签，不要落到默认的「今天」。 */
    public static Intent xingIntent(android.content.Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.putExtra(EXTRA_OPEN_TAB, TAB_SCHEDULE);
        return i;
    }

    public static void openXing(android.content.Context c) {
        Intent i = xingIntent(c);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        c.startActivity(i);
    }

    private int currentTab = TAB_TODAY;
    private FrameLayout todayContainer;
    private FrameLayout scheduleWrap;
    private FrameLayout zhiContainer;
    private FrameLayout zhixingContainer;
    private FrameLayout chatContainer;
    private final View[] tabCells = new View[5];
    private final TextView[] tabLabels = new TextView[5];
    private final ImageView[] tabIcons = new ImageView[5];
    // v2.10.0：顶部胶囊组里选中签的高亮底（buildTopBar 建好，paintTabs 切换）
    private android.graphics.drawable.GradientDrawable tabSelBg;
    private TodayPage todayPage;
    private ZhiPage zhiPage;
    private ZhixingPage zhixingPage;
    private LinearLayout sessionListCol; // v2.12.0：聊聊页签＝场次列表（原内嵌主线面板已撤）
    private BottomChatBar bottomChatBar; // v2.9.0：底部聊天 bar（罩在所有页面之上的同一层）
    private YangmingAvatar yangming; // v2.11.0：左上角小王阳明头像动画控制器

    /** onCreate 本轮是否刚呈现了建议设置页：onResume 第一轮给它让行，之后再补弹更新日志（v1.26.3）。 */
    private boolean suggestedJustShown;
    private String expandedTaskId; // 手风琴：当前展开的任务 id（一次一个）
    private final java.util.Set<String> expandedDays = new java.util.HashSet<>();
    private android.content.BroadcastReceiver syncReceiver;
    // 数据变更监听（v1.6.2）：悬浮窗/同步在别处改了数据，本页前台时立刻跟上
    private final TaskStore.ChangeListener storeListener = this::onStoreChanged;
    // 正在打开的内容编辑弹窗（笔记/专注规则）状态：外部改动来了要刷新它，但不覆盖手头输入
    private AlertDialog openDialog;
    private EditText openDialogInput;
    private String openDialogTaskId;
    private String openDialogKind; // "note" / "rule"
    private String openDialogText; // 打开弹窗时输入框的文字；与现行文字一致＝用户还没改动
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable statusLoop = new Runnable() {
        @Override public void run() { refreshStatus(); handler.postDelayed(this, 1000); }
    };
    // 聊聊未读角标（v1.27.0）：主线有新 AI 消息落账时刷新页签红点
    private TextView chatBadge;
    private final ChatStore.ChangeListener chatListener = () -> handler.post(() -> {
        refreshChatBadge();
        if (currentTab == TAB_CHAT) rebuildSessionList();
    });
    // 已看变更（v2.13.1）：任何宿主打开某场清了未读（或完成切换清零）后，
    // 页签角标与场次列表行数字立刻跟上——以前从场里返回列表数字不消，
    // 就是缺了这一路刷新（markSeen 本身早已在打开场时调用）
    private final ChatStore.ChangeListener seenListener = () -> handler.post(() -> {
        refreshChatBadge();
        if (currentTab == TAB_CHAT) rebuildSessionList();
    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        appliedDark = Ui.dark(this);
        appliedEn = Strings.en();
        store = new TaskStore(this);
        // v1.66.0 一次性旧账翻正（戒晚睡至多型按钮记反的数据）：标志保证只跑一次，
        // 与晨间页那处触发哪个先到哪个跑
        HabitData.flipLegacyMaxLogsOnce(this);
        AlertHelper.createChannels(this);
        buildUi();
        // 常驻悬浮窗：打开过知行就一直在（开关在权限页；没给悬浮权限时服务空转等待授权）
        if (FloatingWindow.enabled(this)) FloatService.start(this);
        // 同步只剩 Supabase 一条路（v1.26.0，Drive 桥整套移除）：打开即对账一次
        // （含漏掉的 autoStart/计时状态）；旧桥的 Uri 残留顺手清掉
        SyncManager.purgeLegacyBridge(this);
        runSync(false);
        if (SyncManager.realtimeEnabled(this)) SyncService.start(this);
        // 建议设置（v1.19.0）：新装/升级后首次打开呈现一次（不阻断功能）。
        // 更新日志改到 onResume 补弹（v1.26.3）：旧实现在这里跟在建议设置后面试一次，
        // 升级时建议设置每次抢先全屏、弹框被跳过，返回走 onResume 又没人补，经常不弹。
        // 本轮若呈现了建议设置页，onResume 第一轮先让行，用户返回主界面后再补弹。
        suggestedJustShown = SuggestedSettingsActivity.maybeShow(this);
        // 软件更新（v1.27.0；节流 v1.45.0 改版）：启动自动检查（距上次检查超 30 分钟才查、开关可关；实时新版信号是主路）
        AppUpdate.checkOnStartup(this);
        // 聊聊未读红点：主线变更时刷新角标，进聊聊页签即清零
        ChatStore.addChangeListener(chatListener);
        ChatStore.addSeenListener(seenListener);
        refreshChatBadge();
        // 通知点开可直达某个 Tab（习惯提醒 → 知页戒组）
        if (getIntent() != null && getIntent().hasExtra(EXTRA_OPEN_TAB)) {
            switchTab(getIntent().getIntExtra(EXTRA_OPEN_TAB, TAB_TODAY));
            applyChatTaskExtra(getIntent());
            applyZhiGroupExtra(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasExtra(EXTRA_OPEN_TAB)) {
            switchTab(intent.getIntExtra(EXTRA_OPEN_TAB, TAB_TODAY));
            applyChatTaskExtra(intent);
            applyZhiGroupExtra(intent);
        }
    }

    /** 习惯提醒深链（v1.82.0）：切到知页后定位到「戒」组（只消费一次）。 */
    private void applyZhiGroupExtra(Intent intent) {
        if (intent == null || !intent.hasExtra(EXTRA_ZHI_GROUP)) return;
        int g = intent.getIntExtra(EXTRA_ZHI_GROUP, -1);
        intent.removeExtra(EXTRA_ZHI_GROUP);
        if (g >= 0 && zhiPage != null) zhiPage.showGroup(g);
    }

    /** 问询页「和 AI 聊聊」带来的上下文任务：直接打开这件任务的聊天场（只消费一次）。 */
    private void applyChatTaskExtra(Intent intent) {
        if (intent == null || !intent.hasExtra(EXTRA_CHAT_TASK)) return;
        String tid = intent.getStringExtra(EXTRA_CHAT_TASK);
        intent.removeExtra(EXTRA_CHAT_TASK);
        if (tid != null) ChatActivity.openForTask(this, tid);
    }

    @Override
    protected void onDestroy() {
        if (yangming != null) AvatarState.unregister(yangming);
        ChatStore.removeChangeListener(chatListener);
        ChatStore.removeSeenListener(seenListener);
        if (bottomChatBar != null) bottomChatBar.detach();
        super.onDestroy();
    }

    /** v2.12.0：重建聊聊页签的场次列表（星标/删除后回调也走这里）。 */
    private void rebuildSessionList() {
        if (sessionListCol == null) return;
        SessionListUi.build(this, sessionListCol, this::rebuildSessionList);
    }

    /** 聊聊页签角标刷新：v2.12.0 起数全部场次未读之和（主线那份仍走 unreadMainCount）；看列表不算看过某一场，打开场时才清该场。数字封顶 99+。 */
    private void refreshChatBadge() {
        if (chatBadge == null) return;
        int n = ChatSessions.totalUnread(this);
        if (n <= 0) {
            chatBadge.setVisibility(View.GONE);
        } else {
            chatBadge.setText(n > 99 ? "99+" : String.valueOf(n));
            chatBadge.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (yangming != null) yangming.start(); // v2.11.0：头像动画只在主界面可见时跑
        if (Ui.dark(this) != appliedDark || Ui.en(this) != appliedEn) { recreate(); return; }
        FloatingWindow.ensureShown(this); // 回前台补一次：系统卸掉 overlay 时立刻重建
        A11yHealth.check(this); // 无障碍服务开着却被系统停了：提醒关了再开
        try { TestPanel.ensure(this); } catch (Exception e) { android.util.Log.w("MainActivity", "test panel failed", e); } // 测试者模式：测试面板小圆点
        store.load();
        // issue #30 存量清理：日程缓存里自动排进去、但不属于那一天的块（截止在未来等）先摘掉，
        // 必须排在滚入之前——滚入会把「往日日程里出现过」的任务截止日改成新的今天
        purgeNotTodayBlocks();
        // 昨日未完成滚入今日必干（v1.23.0）：排在晨间门之前——跨过 04:00 日界后的
        // 第一次回前台就滚，晨间页里看到的也是滚完的数。滚完走同一条云端同步路推上去，
        // 并顺手触发本地自动排程把滚入的必干填进今日空档。
        try {
            if (Rollover.maybeRoll(this, store)) {
                runSync(false);
                LocalAutoScheduler.runAsync(this, store, this::refreshHeadStats);
            }
        } catch (Exception ignored) { }
        // 每日成绩单定格（v1.76.0）：跨过日界后的首次活动把昨天及此前未定格的
        // 日期逐日定格（本地先行＋后台线程，ScoreDaily 内部自守卫，重复调无副作用）
        try { ScoreDaily.sealAsync(this); } catch (Exception ignored) { }
        // 睡眠重试补读：App 被杀期间错过的到期重试，回前台时立即补上并续排
        try { SleepRetry.checkOnOpen(this); } catch (Exception ignored) { }
        // 晨间首填（v1.16.0；v1.17.0 起另有晨间门首触全屏拉起，本入口保留）：
        // 开关开着且当前 session 未完成 → 先进晨间页，填完才回来
        // （排在衔接守卫之前：晨间页回来后 onResume 会再走一遍正常流程）
        // 例外：刚在晨间页点了「暂停一会儿」退下时，本页可能就在晨间页下层，
        // 这次 onResume 不要立刻把页拉回来（推后期间他主动打开知行仍照常进，
        // 那时标记早已被消费掉）。
        try {
            org.json.JSONObject hroot = HabitData.load(this);
            if (!MorningGate.consumeSuppressResumePull() && HabitData.shouldShowMorning(hroot)) {
                startActivity(new Intent(this, MorningActivity.class));
                return;
            }
        } catch (Exception ignored) { }
        // 周门（v1.47.0，排在晨间门之后）：周日 20:00 起，有 weekly 型习惯的下周目标
        // 还空着 → 先去周门页填好才进主界面；拖过周一早上仍拦（WeeklyData.requiredMondays）
        try {
            if (WeeklyData.gatePending(this)) {
                startActivity(new Intent(this, WeeklyGateActivity.class));
                return;
            }
        } catch (Exception ignored) { }
        adapter.notifyDataSetChanged();
        // 从照片全屏查看页回来（issue #25）：知页照片区就地刷新（删除已在查看页生效）
        if (zhiPage != null) { zhiPage.onPhotosChanged(); zhiPage.onReturn(); }
        StartReminder.reschedule(this, store);
        AlarmScheduler.rescheduleAll(this, store);
        handler.removeCallbacks(statusLoop);
        handler.post(statusLoop);
        if (syncReceiver == null) {
            syncReceiver = new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context c, Intent i) {
                    store.load();
                    adapter.notifyDataSetChanged();
                    refreshStatus();
                }
            };
        }
        IntentFilter f = new IntentFilter(SyncService.ACTION_SYNC_UPDATED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(syncReceiver, f, RECEIVER_NOT_EXPORTED);
        else registerReceiver(syncReceiver, f);
        TaskStore.addChangeListener(storeListener);
        // 回前台发现今日有未排的必做 → 本地自动排程填空档（v1.23.0；内部先本地短路，
        // 没有未排必做时不发任何网络请求；落盘后回调刷新页头两数）
        LocalAutoScheduler.runAsync(this, store, this::refreshHeadStats);
        // 更新日志补弹（v1.26.3）：排在建议设置（onCreate 已呈现则本轮让行）与
        // 晨间门（上方已 startActivity 并 return）之后——主界面真正回到前台、且
        // 没有更高优先级的全屏页在场时才试；弹框实际显示后才落已弹记录（WhatsNew 内）。
        if (suggestedJustShown) {
            suggestedJustShown = false;
        } else {
            WhatsNew.maybeShow(this);
        }
        // 聊聊角标回前台刷新一次（在外面积攒的未读 AI 消息）；软件更新下好后的
        // 安装提示补弹（v1.27.0，每版只弹一次，AppUpdate 内有标记）
        refreshChatBadge();
        AppUpdate.maybePromptInstall(this);
        // 新版即时达兜底（v1.45.0）：回前台距上次检查超 15 分钟，顺手查一次更新
        AppUpdate.checkOnResume(this);
        // 任务衔接守卫（v1.10.0）：冷启动/回到主页时若处于空档，全屏问「下一个任务」
        IdleGuard.checkAndFire(this);
    }

    /** 「知」笔记照片的拍照/选图回调（issue #25）：本类此前没有 onActivityResult，
     *  这里只做转发；归属恢复（相机期间本页被回收）靠 ZhiPage 的 pendingPick 落盘。
     *  zhiPage 尚不存在时（进程被杀后重建）先按既有入口把它建出来再转发。 */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != ZhiPage.REQ_PHOTO_PICK && requestCode != ZhiPage.REQ_PHOTO_CAPTURE) return;
        if (zhiPage == null && zhiContainer != null) zhiPage = new ZhiPage(this, zhiContainer);
        if (zhiPage != null) zhiPage.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onPause() {
        if (yangming != null) yangming.stop(); // v2.11.0：退后台停播省电
        handler.removeCallbacks(statusLoop);
        if (calOpen) closeCalendar();
        TaskStore.removeChangeListener(storeListener);
        if (syncReceiver != null) {
            try { unregisterReceiver(syncReceiver); } catch (Exception ignored) { }
        }
        super.onPause();
    }

    /** 任意来源改完数据（悬浮窗编辑、后台同步合并、检查页回写）都会走到这里：
     *  列表整表重读刷新；正开着的笔记/专注弹窗按「没动过才刷新」的规则跟上最新值。 */
    private void onStoreChanged() {
        store.load();
        if (adapter != null) adapter.notifyDataSetChanged();
        refreshStatus();
        refreshOpenDialog();
        // 计时/暂停中任务的子任务/计划时长被改 → 对账接管（v1.13.0；2026-11-29 起含时长；无变化时内部立刻返回）
        TimerResync.check(this);
        // issue #30：任务改期到未来后，它今天的自动块随即摘掉，不再赖在今天组
        purgeNotTodayBlocks();
        // 新建/改期落到今天的必做 → 本地自动排程填空档（v1.23.0；内部短路＋并发合并，
        // 同步合并带进来的变更也会走到这里，云端新值先回读再合并，不互相覆盖）
        LocalAutoScheduler.runAsync(this, store, null);
    }

    /**
     * issue #30 存量清理：本地日程缓存按 TodayScope 口径摘掉不属于那天的自动块（同步、不发网络）；
     * 真摘到了再后台清云端那份并回读校验。结果写进事件日志，失败另走 ErrorReporter，不静默。
     */
    private void purgeNotTodayBlocks() {
        boolean hit;
        try {
            hit = SbSync.purgeNotTodayBlocksLocal(this, store);
        } catch (Exception e) {
            ErrorReporter.report(this, Strings.en() ? "Schedule cleanup" : "日程清理", 0,
                    ErrorReporter.summarize(e));
            return;
        }
        if (!hit) return;
        rebuildListMeta();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            // 后台线程另读一份任务（不碰主线程正在用的 store 活对象）
            TaskStore snap = new TaskStore(app);
            String err = SbSync.purgeNotTodayBlocks(app, snap, "KnowDo App（清理非今天的自动块）");
            TimerState.logEvent(app, err == null ? "日程清理：已摘掉不属于今天的自动块"
                    : "日程清理失败：" + err);
            if (err != null) {
                ErrorReporter.report(app, Strings.en() ? "Schedule cleanup" : "日程清理", 0, err);
            }
        }).start();
    }

    /** 打开中的内容弹窗跟上数据源：输入框文字与打开时一致（用户没改过）才换成最新值；
     *  用户已经动手改了就保持他的输入（弹窗关闭重开时自然读到最新，保存时也会按 id 重取对象）。 */
    private void refreshOpenDialog() {
        if (openDialog == null || !openDialog.isShowing() || openDialogInput == null
                || openDialogTaskId == null) return;
        TaskItem fresh = store.byId(openDialogTaskId);
        if (fresh == null) return;
        String freshText = "rule".equals(openDialogKind)
                ? (fresh.focusRule == null ? "" : fresh.focusRule)
                : (fresh.note == null ? "" : fresh.note);
        if (openDialogInput.getText().toString().equals(openDialogText)) {
            openDialogText = freshText;
            openDialogInput.setText(freshText);
            openDialogInput.setSelection(openDialogInput.getText().length());
        }
    }

    /** 登记一个正打开的内容编辑弹窗，关闭时自动注销（供 refreshOpenDialog 跟踪）。 */
    private AlertDialog trackOpenDialog(AlertDialog d, EditText input, TaskItem t, String kind) {
        openDialog = d;
        openDialogInput = input;
        openDialogTaskId = t.id;
        openDialogKind = kind;
        openDialogText = input.getText().toString();
        d.setOnDismissListener(x -> {
            if (openDialog == d) {
                openDialog = null;
                openDialogInput = null;
                openDialogTaskId = null;
                openDialogKind = null;
                openDialogText = null;
            }
        });
        return d;
    }

    /** 保存前按 id 重取最新对象：弹窗持有的是打开那一刻的副本，期间数据可能已被别处改过，
     *  直接拿旧副本改完存盘会把别人的新改动整表盖掉（v1.6.2 同步 bug 的一半根因）。 */
    private TaskItem freshCopyOf(TaskItem t) {
        TaskItem cur = store.byId(t.id);
        return cur != null ? cur : t;
    }

    // ---------------- UI 骨架 ----------------
    // ---------------- UI 骨架（v1.8.0 改版） ----------------
    // 顶栏：左 ☰ 菜单＋字标，右「日历」按钮；顶栏下细条＝当前任务＋剩余时间。
    // 表格：表头与主体两个横向滚动区镜像同步；日历面板从右侧滑出（左缘拉手拖动定宽）；
    // 抽屉从左侧滑出（账号/语言/外观/帮助/设置）。旧顶栏按钮的去向：账号→抽屉与设置页，
    // 同步/实时→设置页账号组，帮助→抽屉与设置页，记录→设置页通用组，新增→右下 FAB。
    // ---------------- 行页新皮令牌（v1.58.0，只本页呈现层用） ----------------
    // 全软件 UI 升级第一页（设计稿 mockup-app-ui-v1）：纸面 #F7F3EC／卡底 #FFFDF7／
    // 墨青黑 #1F2F2A／次字 #5A6A63／弱字 #9AA79F／朱砂 #D94B3A／细线 #E3DCCB／浅洗 #EFE9DA。
    // 暗版沿用 Ui 既有暗色口径；不动全局 Ui，其他页面不在本版范围。
    private int skinCard() { return Ui.dark(this) ? Ui.surface(this) : android.graphics.Color.rgb(255, 253, 247); }
    private int skinSub()  { return Ui.dark(this) ? Ui.sub(this) : android.graphics.Color.rgb(90, 106, 99); }
    private int skinWeak() { return Ui.dark(this) ? Ui.sub(this) : android.graphics.Color.rgb(154, 167, 159); }
    private int skinLine() { return Ui.dark(this) ? Ui.line(this) : android.graphics.Color.rgb(227, 220, 203); }
    private int skinWash() { return Ui.dark(this) ? Ui.muted(this) : android.graphics.Color.rgb(239, 233, 218); }

    /** 卡片底：圆角 10dp＋细线边。InsetDrawable 只缩进绘制、不改行的布局几何
     *  （行宽仍是 curTableW，与表头/拖拽/分屏的坐标口径完全一致）。 */
    private android.graphics.drawable.Drawable cardBgInset(int fill, int stroke) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(10));
        g.setStroke(1, stroke);
        return new android.graphics.drawable.InsetDrawable(g, dp(6), dp(3), dp(6), dp(3));
    }

    /** 优先级圆点（全软件统一标记）：必做＝朱砂实心 9dp、重要＝墨色空心 9dp、
     *  次要＝灰实心 7dp、休息＝灰空心 7dp。纯展示 View，不接管触摸。 */
    private View prioDot(String priority) {
        boolean must = "must".equals(priority), imp = "important".equals(priority),
                lei = "leisure".equals(priority);
        int size = (must || imp) ? dp(9) : dp(7);
        View dot = new View(this);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        if (must) g.setColor(Ui.accent(this));
        else if (imp) g.setStroke(dp(2), Ui.text(this));
        else if (lei) g.setStroke(1, skinWeak());
        else g.setColor(android.graphics.Color.rgb(201, 194, 172));
        dot.setBackground(g);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size,
                Gravity.START | Gravity.CENTER_VERTICAL);
        lp.setMarginStart(dp(7));
        dot.setLayoutParams(lp);
        return dot;
    }

    private void buildUi() {
        adapter = new TaskAdapter();
        // 视图三态（v2.20.0）：新键 act_view_mode 优先；只有旧键时按旧值迁移
        // （卡片→0、列表→1）；两者皆无＝新装，默认便签（2，用户亲定最简单的打头）
        android.content.SharedPreferences uiPrefs = getSharedPreferences("ui_prefs", MODE_PRIVATE);
        if (uiPrefs.contains(PREF_ACT_VIEW_MODE)) {
            actViewMode = uiPrefs.getInt(PREF_ACT_VIEW_MODE, 2);
        } else if (uiPrefs.contains(PREF_ACT_CARD_MODE)) {
            actViewMode = uiPrefs.getBoolean(PREF_ACT_CARD_MODE, true) ? 0 : 1;
        } else {
            actViewMode = 2;
        }
        if (actViewMode < 0 || actViewMode > 2) actViewMode = 2;
        actCardMode = actViewMode == 0;
        // 分组折叠态（issue #29）：与视图模式同存 ui_prefs；无键时按组默认
        // （今天展开、其余折叠），点组头切换即落盘
        for (int g = 0; g < ListGroups.COUNT; g++) {
            listGroupOpen[g] = uiPrefs.getBoolean(prefListGroup(g), ListGroups.defaultOpen(g));
        }
        FrameLayout root = new FrameLayout(this);
        rootFrame = root;
        root.setBackgroundColor(Ui.bg(this));
        setContentView(root);

        // v1.16.0：根改为纵列；v2.10.0 起页签行在最顶（原底部 Tab 移顶＋左上角
        // 小王阳明头像），其下是页面区（权重 1）；日程页＝原主页内容整套，
        // 习惯/知行/聊聊（v1.24.0 加）是同级的页面容器（懒构建、切过去时刷新），日历与抽屉仍盖在最上层。
        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        root.addView(mainCol, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        buildTopBar(mainCol);
        FrameLayout pages = new FrameLayout(this);
        mainCol.addView(pages, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        todayContainer = new FrameLayout(this);
        pages.addView(todayContainer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        scheduleWrap = new FrameLayout(this);
        scheduleWrap.setVisibility(View.GONE); // v1.85.0：默认落「今天」页，行页切过来才显示
        pages.addView(scheduleWrap, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        zhiContainer = new FrameLayout(this);
        zhiContainer.setVisibility(View.GONE);
        pages.addView(zhiContainer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        zhixingContainer = new FrameLayout(this);
        zhixingContainer.setVisibility(View.GONE);
        pages.addView(zhixingContainer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        chatContainer = new FrameLayout(this);
        chatContainer.setVisibility(View.GONE);
        pages.addView(chatContainer, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // v2.9.0：底部聊天 bar——装在 root 里、mainCol 之上；切页签不重建，
        // 草稿/高度/场次保持不变（v2.11.1：抽屉已删除，本层之上只剩日历层）
        bottomChatBar = new BottomChatBar(this, root, pages, mainCol);
        // v2.11.0：聊天 bar 升起/收起 → 小王阳明进出「聆听」在场态
        bottomChatBar.setPresenceListener(
                () -> { if (yangming != null) yangming.setChatPresent(true); },
                () -> { if (yangming != null) yangming.setChatPresent(currentTab == TAB_CHAT); });
        // v1.85.0：默认落「今天」页——它不是懒建页，buildUi 时就建好首屏
        todayPage = new TodayPage(this, todayContainer);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scheduleWrap.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 顶栏
        LinearLayout topbar = new LinearLayout(this);
        topbar.setOrientation(LinearLayout.HORIZONTAL);
        topbar.setGravity(Gravity.CENTER_VERTICAL);
        topbar.setPadding(dp(6), dp(10), dp(12), dp(4));
        TextView wordmark = new TextView(this);
        wordmark.setText(Strings.tabSchedule());
        wordmark.setTextSize(19);
        wordmark.setTextColor(Ui.text(this));
        wordmark.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD);
        topbar.addView(wordmark);
        View tsp = new View(this);
        tsp.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        topbar.addView(tsp);
        android.widget.ImageButton planBtn = new android.widget.ImageButton(this);
        planBtn.setImageResource(R.drawable.ic_plan_add);
        planBtn.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.text(this)));
        planBtn.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        planBtn.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        planBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        planBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        planBtn.setContentDescription(Strings.en() ? "Plan today's tasks" : "安排今日任务");
        planBtn.setOnClickListener(v -> startActivity(new Intent(this, TodayPlanActivity.class)));
        topbar.addView(planBtn);
        android.widget.ImageButton calBtn = new android.widget.ImageButton(this);
        calBtn.setImageResource(R.drawable.ic_calendar);
        calBtn.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.text(this)));
        calBtn.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        calBtn.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        calBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        calBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        calBtn.setContentDescription(Strings.calendar());
        calBtn.setOnClickListener(v -> toggleCalendar());
        topbar.addView(calBtn);
        content.addView(topbar);


        // 当前任务的主原则细行（v1.75.0，F2）：贴在当前任务细条下方，只在
        // 计时/暂停中且该任务有主原则时出现，refreshStatus 每秒顺手刷新。
        nowPrincipleView = new TextView(this);
        nowPrincipleView.setTextSize(12);
        nowPrincipleView.setTextColor(skinSub());
        nowPrincipleView.setSingleLine(true);
        nowPrincipleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nowPrincipleView.setPadding(dp(16), 0, dp(16), dp(6));
        nowPrincipleView.setVisibility(View.GONE);
        content.addView(nowPrincipleView);
        View stripLine = new View(this);
        stripLine.setBackgroundColor(skinLine());
        content.addView(stripLine, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));

        // 今日时段条（v2.13.0）：行页最上方，与今天安排页同一条（DayStrip 共用
        // 绘制：锁时段/空闲/睡觉分段＋现在线＋正在进行任务的排程块描边）。
        // 卡片/列表两形态都显示；本页只看，点条去今天安排页编辑锁时段。
        dayStrip = new FrameLayout(this);
        dayStrip.setBackground(DayStrip.background(this));
        LinearLayout.LayoutParams dsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(22));
        dsLp.setMargins(dp(16), dp(6), dp(16), 0);
        content.addView(dayStrip, dsLp);
        dayStrip.setOnClickListener(v -> startActivity(new Intent(this, TodayPlanActivity.class)));
        LinearLayout dayScale = new LinearLayout(this);
        dayScale.setOrientation(LinearLayout.HORIZONTAL);
        dayScale.setPadding(dp(16), dp(3), dp(16), 0);
        dayStripWake = dayScaleLabel(Gravity.START);
        dayScale.addView(dayStripWake, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView dsSc12 = dayScaleLabel(Gravity.CENTER);
        dsSc12.setText("12:00");
        dayScale.addView(dsSc12, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView dsSc18 = dayScaleLabel(Gravity.CENTER);
        dsSc18.setText("18:00");
        dayScale.addView(dsSc18, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        dayStripEnd = dayScaleLabel(Gravity.END);
        dayScale.addView(dayStripEnd, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(dayScale, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        // 页头统计合并一行（行页改版）：必做还剩／全部还剩／今天还剩同行全口径，
        // 排超了挂朱砂小标；卡片/列表两形态共用这一行（原顶栏两数与卡片页头
        // 汇总两套口径收口至 refreshHeadStats 一处计算一处渲染）。
        headStatsView = new TextView(this);
        headStatsView.setTextSize(13.5f);
        headStatsView.setTextColor(Ui.text(this));
        headStatsView.setPadding(dp(16), dp(5), dp(16), dp(2));
        content.addView(headStatsView);
        refreshDayStrip();



        // 「做任务的人」筛选（v1.74.0，F4）：任务表上方一行小 chip（与展开区
        // chip 同款样式），全部／我本人／我的 AI；只过滤本页呈现（含下方历史
        // 分组），不改数据、不影响其他页；状态只在本次打开期间保持。
        LinearLayout asgFilterRow = new LinearLayout(this);
        asgFilterRow.setOrientation(LinearLayout.HORIZONTAL);
        asgFilterRow.setGravity(Gravity.CENTER_VERTICAL);
        asgFilterRow.setPadding(dp(16), dp(2), dp(16), dp(8));
        final String[] asgFilterNames = {Strings.en() ? "All" : "全部",
                Strings.en() ? "Mine" : "我本人", Strings.en() ? "My AI" : "我的 AI"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            asgFilterChips[i] = chip(asgFilterNames[i], i == assigneeFilter, v -> {
                if (assigneeFilter == idx) return;
                assigneeFilter = idx;
                paintAsgFilter();
                renderTable();
            });
            asgFilterRow.addView(asgFilterChips[i]);
        }
        // 视图切换（v2.4.0 卡片/列表；v2.20.0 加便签第三档，并入筛选同一行）：
        // 与筛选同款 chip、靠右放；选择持久化（ui_prefs act_view_mode，旧
        // act_card_mode 同步回写保旧版降级读得到）。
        View asgSpacer = new View(this);
        asgFilterRow.addView(asgSpacer, new LinearLayout.LayoutParams(0, 1, 1f));
        final String[] actModeNames = {Strings.actCardMode(), Strings.actListMode(), Strings.actNoteMode()};
        for (int i = 0; i < 3; i++) {
            final int mode = i;
            actModeChips[i] = chip(actModeNames[i], actViewMode == mode, v -> {
                if (actViewMode == mode) return;
                if (noteEditing) finishNoteEdit(true); // 切视图前先把在编的文档落盘，不丢字
                actViewMode = mode;
                actCardMode = mode == 0;
                getSharedPreferences("ui_prefs", MODE_PRIVATE).edit()
                        .putInt(PREF_ACT_VIEW_MODE, mode)
                        .putBoolean(PREF_ACT_CARD_MODE, mode == 0).apply();
                paintActModeChips();
                applyTopChipsFlat();
                renderTable();
            });
            LinearLayout.LayoutParams mlp = (LinearLayout.LayoutParams) actModeChips[i].getLayoutParams();
            mlp.setMargins(i == 0 ? 0 : dp(8), 0, 0, 0);
            actModeChips[i].setLayoutParams(mlp);
            asgFilterRow.addView(actModeChips[i]);
        }
        content.addView(asgFilterRow);
        applyTopChipsFlat();

        // 内容区分屏行（v1.18.0）：左＝表格区（权重 1），右＝日历容器（默认藏）。
        // 日历不再盖在 root 上：它只占日程页内容区、永远在底部三 Tab 之上；
        // 展开时左边就是这张任务表本体，任务行可以直接拖进右侧日历。
        LinearLayout splitRow = new LinearLayout(this);
        splitRow.setOrientation(LinearLayout.HORIZONTAL);
        content.addView(splitRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        // 表格区：表头滚动 + 主体（纵向滚动套横向滚动），两者横向镜像同步
        FrameLayout tableArea = new FrameLayout(this);
        splitRow.addView(tableArea, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        // 日历容器（宽度由 toggleCalendar/拉手决定，展开/收起只动这一列）
        calContainer = new FrameLayout(this);
        calContainer.setBackgroundColor(Ui.surface(this));
        calContainer.setVisibility(View.GONE);
        splitRow.addView(calContainer, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT));
        LinearLayout tableCol = new LinearLayout(this);
        tableCol.setOrientation(LinearLayout.VERTICAL);
        tableArea.addView(tableCol, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        tableColView = tableCol;
        // 卡片式滚动区（v2.4.0）：与列表整套同位互斥，显隐由 renderTable 按模式切换
        cardScrollView = new ScrollView(this);
        cardScrollView.setFillViewport(true);
        cardInner = new LinearLayout(this);
        cardInner.setOrientation(LinearLayout.VERTICAL);
        cardInner.setPadding(dp(12), dp(4), dp(12), dp(12));
        cardScrollView.addView(cardInner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cardScrollView.setVisibility(actViewMode == 0 ? View.VISIBLE : View.GONE);
        tableCol.setVisibility(actViewMode == 1 ? View.VISIBLE : View.GONE);
        tableArea.addView(cardScrollView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // 便签式整套（v2.20.0）：与列表/卡片同位互斥，显隐由 renderTable 按模式切换
        noteWrap = new FrameLayout(this);
        noteScrollView = new ScrollView(this);
        noteScrollView.setFillViewport(true);
        noteInner = new LinearLayout(this);
        noteInner.setOrientation(LinearLayout.VERTICAL);
        noteInner.setPadding(dp(20), dp(10), dp(20), dp(28));
        noteInner.setOnClickListener(v -> enterNoteEdit(-1)); // 点文档空白处进编辑（光标落文末）
        noteScrollView.addView(noteInner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        noteWrap.addView(noteScrollView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // 编辑层：顶部编辑条（取消＝弃改、完成＝解析回写）＋一个原生 EditText。
        // 选字口径同 v2.19.0 硬规矩：不装任何选择回调、不禁长按，系统标准
        // 选字菜单（复制/剪切/全选/粘贴＋手柄）原样可用，代码层留此为证。
        noteEditWrap = new LinearLayout(this);
        noteEditWrap.setOrientation(LinearLayout.VERTICAL);
        noteEditWrap.setVisibility(View.GONE);
        LinearLayout noteEditBar = new LinearLayout(this);
        noteEditBar.setOrientation(LinearLayout.HORIZONTAL);
        noteEditBar.setGravity(Gravity.CENTER_VERTICAL);
        noteEditBar.setPadding(dp(16), dp(6), dp(16), dp(6));
        TextView noteCancelBtn = smallCardBtn(Strings.dynCancel());
        noteCancelBtn.setOnClickListener(v -> finishNoteEdit(false));
        noteEditBar.addView(noteCancelBtn);
        View noteBarSpacer = new View(this);
        noteEditBar.addView(noteBarSpacer, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView noteDoneBtn = smallCardBtn(Strings.actDoneBtn());
        android.graphics.drawable.GradientDrawable ndbg = new android.graphics.drawable.GradientDrawable();
        ndbg.setCornerRadius(dp(15));
        ndbg.setColor(Ui.accent(this));
        noteDoneBtn.setBackground(ndbg);
        noteDoneBtn.setTextColor(Ui.onAccent(this));
        noteDoneBtn.setOnClickListener(v -> finishNoteEdit(true));
        noteEditBar.addView(noteDoneBtn);
        noteEditWrap.addView(noteEditBar);
        noteEditText = new android.widget.EditText(this);
        noteEditText.setTextSize(14);
        noteEditText.setTypeface(android.graphics.Typeface.MONOSPACE);
        noteEditText.setTextColor(Ui.text(this));
        noteEditText.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        noteEditText.setGravity(Gravity.TOP | Gravity.START);
        noteEditText.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        noteEditText.setPadding(dp(20), dp(8), dp(20), dp(24));
        noteEditText.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (noteWatcherBusy) return;
                if (count == 1 && before == 0 && start < s.length() && s.charAt(start) == '\n') {
                    notePendingNewlineAt = start;
                } else if (before == 1 && count == 0) {
                    notePendingDelete = true;
                }
            }
            @Override public void afterTextChanged(android.text.Editable s) {
                if (noteWatcherBusy) return;
                if (notePendingNewlineAt >= 0) {
                    int at = notePendingNewlineAt;
                    notePendingNewlineAt = -1;
                    onNoteNewline(at);
                } else if (notePendingDelete) {
                    notePendingDelete = false;
                    onNoteMaybeStripPrefix();
                }
            }
        });
        noteEditWrap.addView(noteEditText, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        noteWrap.addView(noteEditWrap, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        noteWrap.setVisibility(actViewMode == 2 ? View.VISIBLE : View.GONE);
        tableArea.addView(noteWrap, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        headerScroll = new HorizontalScrollView(this);
        headerScroll.setHorizontalScrollBarEnabled(false);
        headerInner = new LinearLayout(this);
        headerInner.setOrientation(LinearLayout.HORIZONTAL);
        headerInner.setBackgroundColor(Ui.dark(this) ? Ui.surface(this) : Ui.bg(this));
        headerInner.setPadding(dp(6), 0, dp(6), 0); // 与任务卡横向缩进对齐，列位不移
        headerScroll.addView(headerInner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)));
        tableCol.addView(headerScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));
        View headLine = new View(this);
        headLine.setBackgroundColor(skinLine());
        tableCol.addView(headLine, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        ScrollView bodyScroll = new ScrollView(this);
        bodyScrollV = bodyScroll;
        bodyScroll.setFillViewport(true);
        bodyHScroll = new HorizontalScrollView(this);
        bodyHScroll.setHorizontalScrollBarEnabled(false);
        bodyInner = new LinearLayout(this);
        bodyInner.setOrientation(LinearLayout.VERTICAL);
        bodyInner.setPadding(0, dp(5), 0, dp(8));
        bodyHScroll.addView(bodyInner, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bodyScroll.addView(bodyHScroll, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tableCol.addView(bodyScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        headerScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (!syncingScroll && bodyHScroll.getScrollX() != x) {
                syncingScroll = true;
                bodyHScroll.scrollTo(x, 0);
                syncingScroll = false;
            }
        });
        bodyHScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (!syncingScroll && headerScroll.getScrollX() != x) {
                syncingScroll = true;
                headerScroll.scrollTo(x, 0);
                syncingScroll = false;
            }
        });
        // 齿轮：sticky 在表格区右上角（盖在表头滚动区之上，不随横向滚动跑）
        Button gear = new Button(this);
        colGearBtn = gear;
        if (actViewMode != 1) gear.setVisibility(View.GONE);
        gear.setBackground(new Ui.GearDrawable(Ui.sub(this), Ui.surface(this)));
        gear.setOnClickListener(v -> dialogColumns());
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(34), dp(38));
        glp.gravity = Gravity.TOP | Gravity.END;
        tableArea.addView(gear, glp);

        // 新增任务 FAB（原顶栏「＋新增」的去向）
        TextView fab = new TextView(this);
        fab.setText("+");
        fab.setTextSize(26);
        fab.setTextColor(Ui.onAccent(this));
        fab.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable fabBg = new android.graphics.drawable.GradientDrawable();
        fabBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        fabBg.setColor(Ui.accent(this));
        fab.setBackground(fabBg);
        fab.setElevation(dp(4));
        fab.setOnClickListener(v -> TaskEditSheet.showCreate(this, store, null, false,
                new TaskEditSheet.Host() {
                    @Override public void onSaved(TaskItem t, boolean created) {
                        adapter.notifyDataSetChanged();
                        refreshStatus();
                    }
                    @Override public void onStartNow(TaskItem t, boolean created) {
                        adapter.notifyDataSetChanged();
                        refreshStatus();
                        startTaskNow(t);
                    }
                    @Override public void onFocusRule(TaskItem t) { }
                    @Override public void onResetTimer(TaskItem t) { }
                }));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(56), dp(56));
        flp.gravity = Gravity.BOTTOM | Gravity.END;
        flp.setMargins(0, 0, dp(18), dp(18));
        scheduleWrap.addView(fab, flp); // FAB 只属于日程页（v1.16.0 起随页面切换显隐）
        fabView = fab;

        renderTable();
        refreshStatus();
    }

    // ---------------- 顶部页签（v2.10.0 移顶；前身是 v1.16.0 的底部 Tab） ----------------
    // 顶部一行：左上角小王阳明头像（点头像进设置）＋Notion 式悬浮胶囊组五签
    // （今天/行/知/合一/聊聊）。日程＝原主页内容整套（顶栏/细条/任务表/FAB 都在
    // scheduleWrap 里），习惯与知行是懒构建的同级页面；切换只改可见性，不销毁
    // 任何页面，状态不丢。抽屉仍是 root 层覆盖物；日历自 v1.18.0 起在日程页
    // 内容区里与任务表分屏，切走再回来保持展开状态（切走时只停掉面板的周期
    // 刷新，回来再续上）。

    private void buildTopBar(LinearLayout mainCol) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(14), dp(12), dp(10));
        mainCol.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 左上角小王阳明头像：v2.11.0 起由 YangmingAvatar 驱动状态动画
        // （静态图垫底，圆角方形裁剪在控制器里），圆角方形＋细描边，点进设置
        ImageView avatar = new ImageView(this);
        yangming = new YangmingAvatar(this, avatar);
        AvatarState.register(yangming);
        android.graphics.drawable.GradientDrawable ring =
                new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        ring.setCornerRadius(dp(12)); // 圆角半径约为边长（56dp）的 22%，与控制器裁切同口径
        ring.setStroke(Math.max(1, dp(1)), skinLine());
        avatar.setBackground(ring);
        avatar.setPadding(dp(3), dp(3), dp(3), dp(3));
        avatar.setContentDescription(Strings.settings());
        // 点头像改开助理页（档案／陪修／设置三签）；设置本体仍在助理页设置签里
        avatar.setOnClickListener(v ->
                startActivity(new Intent(this, AssistantActivity.class)));
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        avLp.rightMargin = dp(12);
        row.addView(avatar, avLp);

        // 悬浮胶囊组：浅底大胶囊容器，选中签由 paintTabs 垫浅底小胶囊＋微抬
        LinearLayout capsule = new LinearLayout(this);
        capsule.setOrientation(LinearLayout.HORIZONTAL);
        capsule.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable capBg =
                new android.graphics.drawable.GradientDrawable();
        capBg.setColor(Ui.muted(this));
        capBg.setCornerRadius(dp(28));
        capsule.setBackground(capBg);
        capsule.setPadding(dp(4), dp(4), dp(4), dp(4));
        row.addView(capsule, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tabSelBg = new android.graphics.drawable.GradientDrawable();
        tabSelBg.setColor(Ui.surface(this));
        tabSelBg.setCornerRadius(dp(22));

        String[] labels = {Strings.tabToday(), Strings.tabSchedule(), Strings.tabZhi(),
                Strings.tabZhixing(), Strings.tabChat()};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            // 外层 FrameLayout 是为了给「聊聊」胶囊留一个右上角角标位（v1.27.0 的
            // 未读角标随签搬顶），内层是横排（图标在左、文字在右）的小胶囊本体，
            // 选中态由 paintTabs 给它垫高亮底。
            FrameLayout wrap = new FrameLayout(this);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(6), dp(10), dp(6), dp(10));
            // v1.63.0 正式 VectorDrawable 图标两态沿用，顶部胶囊里用 24dp（v2.11.1 顶栏加高）
            ImageView ic = new ImageView(this);
            ic.setImageResource(TAB_ICON_UNSEL[i]);
            cell.addView(ic, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView lab = new TextView(this);
            lab.setText(labels[i]);
            lab.setTextSize(15f);
            lab.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            llp.setMarginStart(dp(5));
            cell.addView(lab, llp);
            wrap.addView(cell, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            if (i == TAB_CHAT) {
                // 未读角标：朱砂红小圆角标＋白字数字，克制地挂在胶囊右上角
                chatBadge = new TextView(this);
                chatBadge.setTextSize(11f);
                chatBadge.setTextColor(android.graphics.Color.WHITE);
                chatBadge.setTypeface(chatBadge.getTypeface(), android.graphics.Typeface.BOLD);
                chatBadge.setGravity(Gravity.CENTER);
                chatBadge.setMinWidth(dp(20));
                chatBadge.setMinHeight(dp(20));
                chatBadge.setPadding(dp(4), 0, dp(4), 0);
                android.graphics.drawable.GradientDrawable bg =
                        new android.graphics.drawable.GradientDrawable();
                bg.setColor(Ui.accent(this));
                bg.setCornerRadius(dp(10));
                chatBadge.setBackground(bg);
                chatBadge.setVisibility(View.GONE);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
                blp.gravity = Gravity.TOP | Gravity.END;
                blp.topMargin = 0;
                blp.rightMargin = dp(1);
                wrap.addView(chatBadge, blp);
            }
            wrap.setOnClickListener(v -> switchTab(idx));
            capsule.addView(wrap, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tabCells[i] = cell;
            tabLabels[i] = lab;
            tabIcons[i] = ic;
        }
        View line = new View(this);
        line.setBackgroundColor(skinLine());
        mainCol.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        paintTabs();
    }

    // v1.63.0 底部签正式图标：顺序与 TAB_* 常量一致（v1.85.0 起五签：今天/行/知/知行/聊聊；
    // 「今天」图标新作 ic_00：圆中一点，未选中态圆心点朱砂、圆环浅灰，选中态圆环墨色）
    private static final int[] TAB_ICON_SEL = {
            R.drawable.ic_00_today_selected, R.drawable.ic_01_act_selected,
            R.drawable.ic_02_knowledge_selected, R.drawable.ic_04_unity_selected,
            R.drawable.ic_05_chat_selected};
    private static final int[] TAB_ICON_UNSEL = {
            R.drawable.ic_00_today_unselected, R.drawable.ic_01_act_unselected,
            R.drawable.ic_02_knowledge_unselected, R.drawable.ic_04_unity_unselected,
            R.drawable.ic_05_chat_unselected};

    private void paintTabs() {
        for (int i = 0; i < tabLabels.length; i++) {
            if (tabLabels[i] == null) continue;
            boolean on = i == currentTab;
            tabLabels[i].setTextColor(on ? Ui.text(this) : skinWeak());
            tabLabels[i].setTypeface(tabLabels[i].getTypeface(),
                    on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            if (tabIcons[i] != null) tabIcons[i].setImageResource(on ? TAB_ICON_SEL[i] : TAB_ICON_UNSEL[i]);
            // v2.10.0：顶部胶囊选中态——浅底小胶囊垫底＋微微抬起，未选中透明贴平
            if (tabCells[i] != null) {
                tabCells[i].setBackground(on ? tabSelBg : null);
                if (android.os.Build.VERSION.SDK_INT >= 21) {
                    tabCells[i].setElevation(on ? dp(2) : 0);
                }
            }
        }
    }

    public void switchTab(int tab) {
        if (tab < TAB_TODAY || tab > TAB_CHAT) tab = TAB_TODAY;
        currentTab = tab;
        // v2.11.0：进出聊聊页签 → 小王阳明在场态（底部 bar 还升着也算在场）
        if (yangming != null) yangming.setChatPresent(
                tab == TAB_CHAT || (bottomChatBar != null && bottomChatBar.isRaised()));
        // v2.12.0：进聊聊页签只是看场次列表，不再直接标主线已看；角标跟上最新未读
        if (tab == TAB_CHAT) {
            refreshChatBadge();
        }
        if (todayContainer != null) todayContainer.setVisibility(tab == TAB_TODAY ? View.VISIBLE : View.GONE);
        if (scheduleWrap != null) scheduleWrap.setVisibility(tab == TAB_SCHEDULE ? View.VISIBLE : View.GONE);
        if (zhiContainer != null) zhiContainer.setVisibility(tab == TAB_ZHI ? View.VISIBLE : View.GONE);
        if (zhixingContainer != null) zhixingContainer.setVisibility(tab == TAB_ZHIXING ? View.VISIBLE : View.GONE);
        if (chatContainer != null) chatContainer.setVisibility(tab == TAB_CHAT ? View.VISIBLE : View.GONE);
        paintTabs();
        // 日历保持离开前的展开状态（v1.18.0）：切走只停面板周期刷新，回来再续上
        if (calendarPanel != null && calOpen) {
            if (tab != TAB_SCHEDULE) calendarPanel.panelStop();
            else calendarPanel.panelStart();
        }
        if (tab == TAB_TODAY) {
            if (todayPage == null) todayPage = new TodayPage(this, todayContainer);
            else todayPage.refresh();
        } else if (tab == TAB_ZHI) {
            if (zhiPage == null) zhiPage = new ZhiPage(this, zhiContainer);
            zhiPage.refresh();
        } else if (tab == TAB_ZHIXING) {
            if (zhixingPage == null) zhixingPage = new ZhixingPage(this, zhixingContainer);
            zhixingPage.refresh(store);
        } else if (tab == TAB_CHAT) {
            // v2.12.0：聊聊页签第一眼＝场次列表（原右上角「聊天记录 ›」chip 与内嵌主线面板撤除）
            if (sessionListCol == null) {
                android.widget.ScrollView scroll = new android.widget.ScrollView(this);
                sessionListCol = new LinearLayout(this);
                sessionListCol.setOrientation(LinearLayout.VERTICAL);
                sessionListCol.setPadding(dp(20), dp(10), dp(20), dp(20));
                scroll.addView(sessionListCol);
                chatContainer.addView(scroll, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }
            rebuildSessionList();
        }
    }

    // ---------------- 抽屉 ----------------

    // ---------------- 日历面板 ----------------

    private void toggleCalendar() {
        if (calOpen) { closeCalendar(); return; }
        if (calendarPanel == null) {
            calendarPanel = new CalendarPanel(this);
            calendarPanel.setBlockFocusHost(taskId -> expandTaskFromCalendar(taskId));
            calContainer.addView(calendarPanel, 0, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            calContainer.addView(buildCalGrip(), new FrameLayout.LayoutParams(
                    dp(16), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START));
        }
        int rootW = ((View) calContainer.getParent()).getWidth();
        if (rootW <= 0) rootW = getResources().getDisplayMetrics().widthPixels;
        int w = Math.round(rootW * Ui.calPanelPct(this) / 100f);
        w = Math.max(dp(160), Math.min(w, Math.round(rootW * 0.94f)));
        ViewGroup.LayoutParams lp = calContainer.getLayoutParams();
        lp.width = w;
        calContainer.setLayoutParams(lp);
        calContainer.setVisibility(View.VISIBLE);
        calOpen = true;
        if (fabView != null) fabView.setVisibility(View.GONE); // FAB 不压日历（v1.18.0）
        renderTable(); // 行按分屏形态重画：play 按钮＋已排标记＋可拖
        calendarPanel.panelStart();
        calContainer.post(() -> { if (calendarPanel != null) calendarPanel.refreshNow(); });
    }

    private void closeCalendar() {
        calOpen = false;
        if (calendarPanel != null) calendarPanel.panelStop();
        if (calContainer != null) calContainer.setVisibility(View.GONE);
        if (fabView != null) fabView.setVisibility(View.VISIBLE);
        renderTable(); // 行恢复普通形态（去掉分屏专属的 play 按钮/已排标记/拖拽）
    }

    /** 点日历里的计划块 → 在主页任务列表里定位并展开该任务（v1.18.0，宿主回调）。 */
    public void expandTaskFromCalendar(final String taskId) {
        if (taskId == null) return;
        expandedTaskId = taskId;
        renderTable();
        if (bodyScrollV != null) {
            bodyScrollV.post(() -> {
                for (int i = 0; i < bodyInner.getChildCount(); i++) {
                    View ch = bodyInner.getChildAt(i);
                    if (taskId.equals(ch.getTag())) {
                        bodyScrollV.smoothScrollTo(0, Math.max(0, ch.getTop() - dp(4)));
                        break;
                    }
                }
            });
        }
    }

    // ---------------- 分屏行拖拽（v1.18.0）：任务列表本体 → 右侧日历 ----------------
    // 跨容器实现：行上的触摸由观察式监听旁观判定（不抢点击/勾选/长按），向右横拖过
    // 阈值才「拾起」；拾起后影子块挂在 root 上跟随手指，落点预览与几何换算交给
    // CalendarPanel.listDragOver（计划栏琥珀色预览块，5 分钟吸附），松手经
    // CalendarPanel.listDrop → SyncManager.addScheduleBlock 落盘，拖回/拖出＝取消零写入。

    private TextView dragGhost;

    private void attachDragObserver(View v, View.OnTouchListener l, View exclude) {
        if (v == null) return;
        if (v != exclude) v.setOnTouchListener(l);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) attachDragObserver(g.getChildAt(i), l, exclude);
        }
    }

    private void showDragGhost(TaskItem t, float rawX, float rawY) {
        hideDragGhost();
        dragGhost = new TextView(this);
        dragGhost.setText(t.title + " · " + Strings.fmtDur(t.durationMinutes));
        dragGhost.setTextSize(13);
        dragGhost.setSingleLine(true);
        dragGhost.setEllipsize(android.text.TextUtils.TruncateAt.END);
        dragGhost.setTextColor(Ui.text(this));
        dragGhost.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(6));
        bg.setColor(Ui.surface(this));
        bg.setStroke(dp(1), Ui.accent(this));
        dragGhost.setBackground(bg);
        dragGhost.setElevation(dp(6));
        rootFrame.addView(dragGhost, new FrameLayout.LayoutParams(dp(150), dp(38)));
        moveDragGhost(rawX, rawY);
    }

    private void moveDragGhost(float rawX, float rawY) {
        if (dragGhost == null || rootFrame == null) return;
        int[] rl = new int[2];
        rootFrame.getLocationOnScreen(rl);
        dragGhost.setX(rawX - rl[0] - dragGhost.getWidth() / 4f);
        dragGhost.setY(rawY - rl[1] - dragGhost.getHeight() / 2f);
    }

    private void hideDragGhost() {
        if (dragGhost != null && rootFrame != null) rootFrame.removeView(dragGhost);
        dragGhost = null;
    }

    /**
     * 行拖拽观察者：DOWN/MOVE 全程 return false，行内原有点击、勾选、长按、展开照常；
     * 竖拖（滚动）与向左横拖（表格横滚）先于阈值被判死并放行拦截，滚动容器随后接管；
     * 只有向右横拖过 dp(12) 才拾起（朝日历方向，与设计稿一致），拾起后 return true 独占手势。
     */
    private class RowDragObserver implements View.OnTouchListener {
        private final TaskItem task;
        private final View rowRoot;
        private float downX, downY;
        private boolean picked, dead;
        private int dropMin = -1;

        RowDragObserver(TaskItem task, View rowRoot) {
            this.task = task;
            this.rowRoot = rowRoot;
        }

        @Override
        public boolean onTouch(View v, MotionEvent ev) {
            if (calendarPanel == null || !calOpen) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    picked = false;
                    dead = false;
                    dropMin = -1;
                    if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
                    if (!picked) {
                        if (dead) return false;
                        if (Math.abs(dy) > dp(10) && Math.abs(dy) > Math.abs(dx)) {
                            dead = true; // 竖拖＝列表滚动
                            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                            return false;
                        }
                        if (dx > dp(12) && dx >= Math.abs(dy)) {
                            picked = true;
                            listDragging = true;
                            try {
                                android.os.Vibrator vb = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
                                if (vb != null) vb.vibrate(30);
                            } catch (Exception ignored) { }
                            rowRoot.setAlpha(0.35f);
                            showDragGhost(task, ev.getRawX(), ev.getRawY());
                            dropMin = calendarPanel.listDragOver(task, ev.getRawX(), ev.getRawY());
                            return true;
                        }
                        if (Math.abs(dx) > dp(12)) {
                            dead = true; // 向左横拖＝表格横滚
                            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        return false;
                    }
                    moveDragGhost(ev.getRawX(), ev.getRawY());
                    dropMin = calendarPanel.listDragOver(task, ev.getRawX(), ev.getRawY());
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!picked) return false;
                    endDrag(dropMin >= 0);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (!picked) return false;
                    endDrag(false);
                    return true;
                default:
                    return picked;
            }
        }

        private void endDrag(boolean commit) {
            picked = false;
            hideDragGhost();
            rowRoot.setAlpha(1f);
            if (commit) {
                final int dm = dropMin;
                calendarPanel.listDrop(task, dm, () -> { listDragging = false; renderTable(); });
            } else {
                calendarPanel.listDragCancel();
                listDragging = false;
                renderTable();
            }
        }
    }

    /** 面板左缘拉手：拖它决定展开幅度；拖到 <16% 松手自动关，上限 94%。 */
    private View buildCalGrip() {
        FrameLayout grip = new FrameLayout(this);
        grip.setBackgroundColor(Ui.muted(this));
        View line = new View(this);
        line.setBackgroundColor(Ui.sub(this));
        grip.addView(line, new FrameLayout.LayoutParams(dp(4), dp(48), Gravity.CENTER));
        grip.setOnTouchListener(new View.OnTouchListener() {
            private float startX;
            private int startW;
            @Override public boolean onTouch(View v, MotionEvent e) {
                int rootW = ((View) calContainer.getParent()).getWidth();
                if (rootW <= 0) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = e.getRawX();
                        startW = calContainer.getLayoutParams().width;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int nw = startW + Math.round(startX - e.getRawX());
                        nw = Math.max(dp(60), Math.min(nw, Math.round(rootW * 0.94f)));
                        ViewGroup.LayoutParams lp = calContainer.getLayoutParams();
                        lp.width = nw;
                        calContainer.setLayoutParams(lp);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        int w = calContainer.getLayoutParams().width;
                        if (w < rootW * 0.16f) { closeCalendar(); return true; }
                        Ui.setCalPanelPct(MainActivity.this, Math.round(w * 100f / rootW));
                        if (calendarPanel != null) calendarPanel.refreshNow();
                        return true;
                    }
                    default:
                        return false;
                }
            }
        });
        return grip;
    }

    // ---------------- 列显隐（与设置页共用 Ui 同一份本地存储） ----------------

    private void dialogColumns() {
        final String[] ids = {"start", "used", "left", "dur", "dl", "pri", "sc"};
        String[] labels = new String[ids.length];
        boolean[] checked = new boolean[ids.length];
        for (int i = 0; i < ids.length; i++) {
            labels[i] = SettingsActivity.colLabel(ids[i]);
            checked[i] = Ui.colVisible(this, ids[i], SettingsActivity.colDefVisible(ids[i]));
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.columnsTitle())
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> {
                    Ui.setColVisible(this, ids[which], isChecked);
                    renderTable();
                })
                .setPositiveButton(Strings.en() ? "Done" : "完成", null)
                .show();
    }

    /** 时段条下的刻度小字（与今天安排页 scaleLabel 同规格：10sp、次色）。 */
    private TextView dayScaleLabel(int gravity) {
        TextView v = new TextView(this);
        v.setTextSize(10);
        v.setTextColor(Ui.sub(this));
        v.setGravity(gravity);
        return v;
    }

    /** 重画行页顶部时段条：宽度还没量出来时 post 重试（同 DayStrip 约定）。
     *  刷新时机全走既有路径——renderTable（排程/完成/改时间/切形态）、
     *  refreshStatus 的分钟变化（只补现在线位置）、建页首画；不新增轮询。 */
    private void refreshDayStrip() {
        if (dayStrip == null) return;
        if (!DayStrip.draw(this, dayStrip, Rollover.logicalToday(this))) {
            // 还没量出宽度：只在本页可见时 post 重试；藏着时等切回来由
            // refreshStatus 的分钟检查补画，免得在不可见页面上空转重帖
            if (scheduleWrap != null && scheduleWrap.getVisibility() == View.VISIBLE) {
                dayStrip.post(this::refreshDayStrip);
            }
            return;
        }
        DayStrip.refreshScale(this, dayStripWake, dayStripEnd);
        dayStripNowMin = DayAccount.nowMinutes();
    }

    private void refreshStatus() {
        if (liveLeftView != null && TimerState.isRunning(this)) {
            liveLeftView.setText(mmss(Math.max(0, TimerState.endAt(this) - System.currentTimeMillis())));
        }
        updateNowPrinciple();
        refreshHeadStats();
        // 时段条现在线随分钟走：只在本页可见且分钟变了时重画，不额外起定时器
        if (dayStrip != null && scheduleWrap != null
                && scheduleWrap.getVisibility() == View.VISIBLE
                && DayAccount.nowMinutes() != dayStripNowMin) {
            refreshDayStrip();
        }
    }

    /** 页头统计一行（行页改版，用户 2026-11-29 定案）：三数同行全口径——
     * 必做还剩＝今天组里未完成必做所剩原时长（扣今日已用、不 ×1.5）；
     * 任务还剩（原「全部还剩」）＝今天组里全部未完成任务所剩原时长之和（跟随本页
     * 筛选、扣今日已用）——两数 2026-12-28 起只算今天组（用户定），此前算全部任务；
     * 今天还剩＝DayAccount.remainMin（现在到 22:30，凌晨换日缝里记 0）。任务还剩 ×1.5 缓冲后
     * 超过今天还剩 → 行尾挂朱砂小标「排超了」。原顶栏「必做·空」两数与卡片
     * 页头汇总两套口径至此收口：只此一处计算、一处渲染，两形态共用。
     * 签名没变不重设文本，避免每秒闪烁。 */
    private void refreshHeadStats() {
        if (headStatsView == null) return;
        String lt = listLogicToday != null ? listLogicToday : Rollover.logicalToday(this);
        DayAccount.Result a = DayAccount.compute(this, store, lt);
        // 用户 2026-12-28 定：页头前两数只算今天组里的任务（与组内件数同一份在场判定
        // groupPresence），不再把明天、以后、无截止的次要任务都加进来；今天还剩取
        // DayAccount.remainMin（凌晨换日缝里记 0）
        int unfinished = 0, mustLeft = 0;
        for (TaskItem t : new java.util.ArrayList<>(store.tasks)) { // 快照：同步线程会同时改任务表，直接遍历会 ConcurrentModificationException 崩进程
            if (t.deleted || t.isAi() || t.isDoneToday() || t.isSkippedOn(lt)) continue;
            if (!assigneeFilterMatch(t)) continue;
            if (!groupPresence(t, lt)[ListGroups.TODAY]) continue;
            int usedToday = (int) (SessionLog.todayMsForTask(this, t.id) / 60000);
            int left = Math.max(0, t.durationMinutes - usedToday);
            unfinished += left;
            if ("must".equals(t.priority)) mustLeft += left;
        }
        boolean over = DayAccount.buffered(unfinished) > a.remainMin;
        boolean en = Strings.en();
        String sig = mustLeft + "|" + unfinished + "|" + a.remainMin
                + "|" + over + "|" + en;
        if (sig.equals(headStatsShown)) return;
        headStatsShown = sig;
        String txt = Strings.actMustLeft() + fmtHM(mustLeft)
                + " · " + Strings.actAllLeft() + fmtHM(unfinished)
                + " · " + Strings.actTodayLeft() + fmtHM(a.remainMin);
        if (over) {
            String tail = " · " + Strings.actOverPlan();
            android.text.SpannableString ss = new android.text.SpannableString(txt + tail);
            ss.setSpan(new android.text.style.ForegroundColorSpan(Ui.accent(this)),
                    txt.length(), ss.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            headStatsView.setText(ss);
        } else {
            headStatsView.setText(txt);
        }
        headStatsView.setTextColor(Ui.text(this));
    }

    private static String fmtHM(int min) {
        int m = Math.abs(min);
        String core = (m / 60) + ":" + String.format(java.util.Locale.US, "%02d", m % 60);
        return min < 0 ? "-" + core : core;
    }
    /** 主原则展示文案（v1.75.0，F2）：「原则 · 名：一句话（等 N 条）」；
     * 无主原则/名解析不到返回 null（调用方整行不画）。 */
    private String mainPrincipleText(String taskId) {
        ZhiPage.TaskPrinciple tp = ZhiPage.mainPrincipleForTask(this, taskId);
        if (tp == null || tp.name == null || tp.name.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        sb.append(Strings.en() ? "Rule · " : "心法 · ").append(tp.name);
        if (tp.line != null && !tp.line.isEmpty()) sb.append("：").append(tp.line);
        if (tp.total > 1) sb.append(Strings.en() ? " (+" + (tp.total - 1) + " more)"
                : "（等 " + tp.total + " 条）");
        return sb.toString();
    }

    /** 当前任务细条下的主原则行：只在计时/暂停中出现，跟随当前任务。 */
    private void updateNowPrinciple() {
        if (nowPrincipleView == null) return;
        String tid = null;
        if (TimerState.isRunning(this)) tid = TimerState.taskId(this);
        else if (TimerState.pausedTaskId(this) != null) tid = TimerState.pausedTaskId(this);
        String txt = tid == null || tid.isEmpty() ? null : mainPrincipleText(tid);
        if (txt == null) {
            nowPrincipleView.setVisibility(View.GONE);
        } else {
            nowPrincipleView.setText(txt);
            nowPrincipleView.setVisibility(View.VISIBLE);
        }
    }


    // ---------------- 任务行 ----------------
    /** 列表行：0 今日任务 / 1 历史日期头（可展开）/ 2 历史任务（某日完成的）/
     * 3 更早已完成折叠条（只带总数，点开才加载逐日历史） */
    private static class Row {
        int kind;
        TaskItem t;
        String date;
        int count;
        static Row task(TaskItem t) { return task(t, -1); }
        static Row task(TaskItem t, int group) { Row r = new Row(); r.kind = 0; r.t = t; r.group = group; return r; }
        static Row header(String date, int count) { Row r = new Row(); r.kind = 1; r.date = date; r.count = count; return r; }
        static Row history(TaskItem t) { Row r = new Row(); r.kind = 2; r.t = t; return r; }
        static Row fold(int count) { Row r = new Row(); r.kind = 3; r.count = count; return r; }
        int group = -1; // kind=4 是组头行号；kind=0 任务行借此带所在组号（issue #30 跳过钮按组显隐），-1＝不在分组区（历史行等）
        static Row group(int group, int count) { Row r = new Row(); r.kind = 4; r.group = group; r.count = count; return r; }
    }

    // ---------------- 任务表渲染（v1.8.0） ----------------
    // 列模型：task 常显；start/used/left/dur/dl/pri/sc 可显隐、宽度可拖（Ui 本地偏好）。
    // 渲染方式与旧 ListView 一致地整表重建（notifyDataSetChanged 仍是唯一刷新入口），
    // 行内所有操作都接回原有真实入口（onPlay / 各 dialog* / markDone 语义），无平行逻辑。
    private static class ColDef {
        final String id;
        final int defW;
        ColDef(String id, int defW) { this.id = id; this.defW = defW; }
    }

    private static final ColDef[] ALL_COLS = {
            new ColDef("task", 200), new ColDef("start", 80), new ColDef("used", 56),
            new ColDef("left", 56), new ColDef("dur", 56), new ColDef("dl", 92),
            new ColDef("pri", 52), new ColDef("sc", 76),
    };

    private final java.util.Map<String, java.util.List<View>> colViews = new java.util.HashMap<>();
    private final java.util.List<View> fullViews = new ArrayList<>();
    private int curTableW;
    private float dragStartX;
    private int dragStartW;
    private int dragCurW;

    private java.util.List<ColDef> visibleCols() {
        java.util.List<ColDef> out = new ArrayList<>();
        for (ColDef c : ALL_COLS) {
            if ("task".equals(c.id) || Ui.colVisible(this, c.id, SettingsActivity.colDefVisible(c.id))) {
                out.add(c);
            }
        }
        return out;
    }

    private int colPx(ColDef c) { return dp(Ui.colWidthDp(this, c.id, c.defW)); }

    private int tableWidthPx() {
        int w = dp(30) + (calOpen ? dp(38) : 0); // 分屏时行首多一个 play 按钮列
        for (ColDef c : visibleCols()) w += colPx(c);
        return w + dp(36);
    }

    /** 分屏形态下今日已排映射：taskId → 当天最早一块的开始分钟（与日历 planBlocks 同一数据源）。 */
    private void rebuildSplitScheduled() {
        splitScheduled.clear();
        if (!calOpen) return;
        try {
            org.json.JSONObject sch = SyncManager.latestSchedule(this);
            if (sch == null || !TaskItem.today().equals(sch.optString("date", ""))) return;
            org.json.JSONArray arr = sch.optJSONArray("blocks");
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String tid = o.optString("taskId", "");
                int s = parseHhmm(o.optString("start", ""));
                if (tid.isEmpty() || s < 0) continue;
                Integer cur = splitScheduled.get(tid);
                if (cur == null || s < cur) splitScheduled.put(tid, s);
            }
        } catch (Exception ignored) { }
    }

    private static int parseHhmm(String hhmm) {
        try {
            String[] p = hhmm.trim().split(":");
            int h = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]);
            if (h < 0 || h > 24 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (Exception e) {
            return -1;
        }
    }

    private static String hhmmOfMin(int min) {
        return String.format(java.util.Locale.US, "%02d:%02d", min / 60, min % 60);
    }

    private String colTitle(String id) {
        switch (id) {
            case "task": return Strings.colTask();
            case "start": return Strings.colStart();
            case "used": return Strings.colUsed();
            case "left": return Strings.colLeft();
            case "dur": return Strings.colDur();
            case "dl": return Strings.colDeadline();
            case "pri": return Strings.colPriority();
            case "sc": return Strings.colScenarios();
            default: return id;
        }
    }

    private void regCol(String id, View v) {
        colViews.computeIfAbsent(id, k -> new ArrayList<>()).add(v);
    }

    private void setW(View v, int px) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null && lp.width != px) { lp.width = px; v.setLayoutParams(lp); }
    }

    /** 拖列宽时实时调宽：只改已注册视图的 LayoutParams，不重建（手势不中断）；松手才落盘。 */
    private void applyColWidth(String id, int newPx) {
        int delta = newPx - dragCurW;
        if (delta == 0) return;
        dragCurW = newPx;
        java.util.List<View> vs = colViews.get(id);
        if (vs != null) for (View v : vs) setW(v, newPx);
        curTableW += delta;
        setW(headerInner, curTableW);
        setW(bodyInner, curTableW);
        for (View v : fullViews) setW(v, curTableW);
    }

    private void renderTable() {
        if (bodyInner == null) return;
        if (listDragging) return; // 行正被拖向日历：整表重建会把手里的行销毁，拖完再画
        refreshDayStrip(); // v2.13.0：排程变化/完成/改时间都经这里，时段条顺手跟上
        rebuildSplitScheduled();
        rebuildListMeta();
        if (actViewMode == 2) { renderNote(); return; }
        if (noteWrap != null) noteWrap.setVisibility(View.GONE);
        if (actViewMode == 0) { renderCards(); return; }
        if (tableColView != null) tableColView.setVisibility(View.VISIBLE);
        if (cardScrollView != null) cardScrollView.setVisibility(View.GONE);
        if (colGearBtn != null) colGearBtn.setVisibility(View.VISIBLE);
        colViews.clear();
        fullViews.clear();
        liveLeftView = null;
        curTableW = tableWidthPx();
        buildHeader();
        bodyInner.removeAllViews();
        for (Row r : buildRows()) {
            if (r.kind == 1) bodyInner.addView(dateHeaderView(r));
            else if (r.kind == 2) bodyInner.addView(historyRowView(r));
            else if (r.kind == 3) bodyInner.addView(historyFoldView(r));
            else if (r.kind == 4) bodyInner.addView(groupHeaderView(r));
            else bodyInner.addView(taskRowView(r.t, r.group));
        }
        setW(headerInner, curTableW);
        setW(bodyInner, curTableW);
    }

    // ---------------- 卡片式渲染（v2.4.0） ----------------
    // 与列表式共用同一份行数据（buildRows/listPageSorted）与同一条任务库：
    // 卡上所有改动都走 freshCopyOf → 改字段 → touch → store.save 的既有写回路径，
    // 列表与卡片改的是同一条任务，没有第二份账。

    private void renderCards() {
        if (tableColView != null) tableColView.setVisibility(View.GONE);
        if (colGearBtn != null) colGearBtn.setVisibility(View.GONE);
        if (noteWrap != null) noteWrap.setVisibility(View.GONE);
        if (cardScrollView != null) cardScrollView.setVisibility(View.VISIBLE);
        if (cardInner == null) return;
        liveLeftView = null;
        cardInner.removeAllViews();
        for (Row r : buildRows()) {
            if (r.kind == 1) {
                View h = dateHeaderView(r);
                ViewGroup.LayoutParams lp = h.getLayoutParams();
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                h.setLayoutParams(lp);
                cardInner.addView(h);
            } else if (r.kind == 2) {
                View h = historyRowView(r);
                ViewGroup.LayoutParams lp = h.getLayoutParams();
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                h.setLayoutParams(lp);
                cardInner.addView(h);
            } else if (r.kind == 3) {
                cardInner.addView(historyFoldView(r));
            } else if (r.kind == 4) {
                cardInner.addView(groupHeaderView(r));
            } else {
                cardInner.addView(taskCardView(r.t, r.group));
            }
        }
    }

    // ---------------- 便签式渲染（v2.20.0） ----------------
    // 与列表/卡片共用同一条任务库：任务集合与 listPageSorted 同口径（未完成＋
    // 今日已完成），只是呈现与排列按 ActDoc 的文档顺序；文档段落表只存非任务
    // 行与顺序，任务本体永远在 tasks 表。行内开始/完成/编辑都接回既有入口
    // （onPlay／markDone 语义／TaskEditSheet），无平行逻辑。

    /** 便签文档的任务集：与 listPageSorted 同排序口径、仅不带「做任务的人」
     * 筛选——筛选是列表/卡片的呈现过滤，不该把任务挤出整页文档。 */
    private java.util.List<TaskItem> docSortedTasks() {
        java.util.List<TaskItem> v = store.visibleSorted();
        final String lt = listLogicToday != null ? listLogicToday : Rollover.logicalToday(this);
        v.sort((a, b) -> {
            int da = a.isDoneToday() ? 1 : 0, db = b.isDoneToday() ? 1 : 0;
            if (da != db) return da - db;
            String ea = listEffDate(a, lt), eb = listEffDate(b, lt);
            if (ea == null && eb != null) return 1;
            if (ea != null && eb == null) return -1;
            if (ea != null && !ea.equals(eb)) return ea.compareTo(eb);
            int pa = TaskItem.priorityRank(a.priority), pb = TaskItem.priorityRank(b.priority);
            if (pa != pb) return pa - pb;
            return Long.compare(a.createdAtMs, b.createdAtMs);
        });
        return v;
    }

    private void renderNote() {
        if (noteEditing) return; // 编辑中不重画：同步刷新不许冲掉正在写的文档
        if (tableColView != null) tableColView.setVisibility(View.GONE);
        if (cardScrollView != null) cardScrollView.setVisibility(View.GONE);
        if (colGearBtn != null) colGearBtn.setVisibility(View.GONE);
        if (noteWrap != null) noteWrap.setVisibility(View.VISIBLE);
        if (noteEditWrap != null) noteEditWrap.setVisibility(View.GONE);
        if (noteScrollView != null) noteScrollView.setVisibility(View.VISIBLE);
        if (noteInner == null) return;
        java.util.List<TaskItem> tasks = docSortedTasks();
        java.util.Map<String, TaskItem> byId = new java.util.HashMap<>();
        java.util.List<String> ids = new ArrayList<>();
        for (TaskItem t : tasks) { byId.put(t.id, t); ids.add(t.id); }
        java.util.List<ActDoc.Seg> segs = ActDoc.loadSegs(this);
        java.util.List<ActDoc.Seg> rec = ActDoc.reconcile(segs, ids);
        if (!ActDoc.segsEqual(rec, segs)) ActDoc.saveSegs(this, rec); // 对账变了才落盘，不无谓 bump 同步
        noteSegs = rec;
        noteInner.removeAllViews();
        for (int i = 0; i < rec.size(); i++) {
            ActDoc.Seg s = rec.get(i);
            final int lineIdx = i;
            switch (s.type) {
                case ActDoc.T_H1: noteInner.addView(noteHeadingView(s.text, 1, lineIdx)); break;
                case ActDoc.T_H2: noteInner.addView(noteHeadingView(s.text, 2, lineIdx)); break;
                case ActDoc.T_BULLET: noteInner.addView(noteBulletView(s.text, lineIdx)); break;
                case ActDoc.T_TASK: {
                    TaskItem t = byId.get(s.taskId);
                    if (t != null) noteInner.addView(noteTaskRowView(t));
                    break;
                }
                default: noteInner.addView(noteParaView(s.text, lineIdx)); break;
            }
        }
        if (rec.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(Strings.actNoteEmpty());
            empty.setTextSize(14.5f);
            empty.setTextColor(skinSub());
            empty.setPadding(0, dp(24), 0, dp(24));
            empty.setOnClickListener(v -> enterNoteEdit(-1));
            noteInner.addView(empty);
        }
        // 文档不满一屏时把可点空白撑满：点文档下方空白同样进编辑
        noteInner.post(() -> {
            if (noteScrollView != null) noteInner.setMinimumHeight(noteScrollView.getHeight());
        });
    }

    private TextView noteHeadingView(String text, int level, final int lineIdx) {
        TextView v = new TextView(this);
        v.setText(text == null ? "" : text);
        v.setTextSize(level == 1 ? 20 : 16.5f);
        v.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD);
        v.setTextColor(Ui.text(this));
        v.setPadding(0, dp(level == 1 ? 14 : 10), 0, dp(3));
        v.setOnClickListener(x -> enterNoteEdit(lineIdx));
        return v;
    }

    private TextView noteParaView(String text, final int lineIdx) {
        TextView v = new TextView(this);
        CharSequence rendered = MdText.render(this, text == null ? "" : text);
        v.setText(rendered != null ? rendered : (text == null ? "" : text));
        v.setTextSize(14.5f);
        v.setTextColor(skinSub());
        v.setLineSpacing(0, 1.3f);
        v.setPadding(0, dp(3), 0, dp(3));
        v.setOnClickListener(x -> enterNoteEdit(lineIdx));
        return v;
    }

    private TextView noteBulletView(String text, final int lineIdx) {
        TextView v = new TextView(this);
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder("•  ");
        CharSequence rendered = MdText.render(this, text == null ? "" : text);
        sb.append(rendered != null ? rendered : (text == null ? "" : text));
        v.setText(sb);
        v.setTextSize(14.5f);
        v.setTextColor(Ui.text(this));
        v.setLineSpacing(0, 1.3f);
        v.setPadding(dp(2), dp(3), 0, dp(3));
        v.setOnClickListener(x -> enterNoteEdit(lineIdx));
        return v;
    }

    private View noteTaskRowView(final TaskItem t) {
        final boolean done = t.isDoneToday();
        final boolean isRunningThis = TimerState.isRunning(this) && t.id.equals(TimerState.taskId(this));
        final boolean isPausedThis = !TimerState.isRunning(this) && t.id.equals(TimerState.pausedTaskId(this));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, dp(5), 0, dp(5));

        // 行首 play（圆形）：点它走 onPlay，与卡片/分屏行同一路径同一切换语义；
        // 给 AI 做的任务不画（不可计时）、留等宽占位保文档对齐；已完成变淡，
        // 点它同 onPlay 的既有重做口径（按剩余接着倒数/重新开始由计时层裁定）
        if (!t.isAi() || isRunningThis || isPausedThis) {
            TextView play = new TextView(this);
            play.setText(isRunningThis ? "❚❚" : "▶");
            play.setTextSize(10);
            play.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable pbg = new android.graphics.drawable.GradientDrawable();
            pbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            if (done) { pbg.setColor(skinLine()); play.setTextColor(skinSub()); }
            else if (isRunningThis) { pbg.setColor(Ui.accent(this)); play.setTextColor(android.graphics.Color.WHITE); }
            else { pbg.setColor(Ui.text(this)); play.setTextColor(Ui.bg(this)); }
            play.setBackground(pbg);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(22), dp(22));
            plp.setMargins(0, dp(1), dp(9), 0);
            play.setLayoutParams(plp);
            play.setOnClickListener(v -> onPlay(t));
            row.addView(play);
        } else {
            View spacer = new View(this);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(22), dp(22));
            slp.setMargins(0, dp(1), dp(9), 0);
            spacer.setLayoutParams(slp);
            row.addView(spacer);
        }

        // 方形勾选框（文档风）：点它切换完成，与列表行同一套写回
        TextView box = new TextView(this);
        box.setText(done ? "✓" : "");
        box.setTextSize(12);
        box.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bbg = new android.graphics.drawable.GradientDrawable();
        bbg.setCornerRadius(dp(4));
        if (done) { bbg.setColor(Ui.text(this)); box.setTextColor(Ui.bg(this)); }
        else { bbg.setStroke(dp(1), Ui.text(this)); box.setTextColor(Ui.text(this)); }
        box.setBackground(bbg);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(19), dp(19));
        blp.setMargins(0, dp(2), dp(9), 0);
        box.setLayoutParams(blp);
        box.setOnClickListener(v -> {
            boolean nowDone = !done;
            if (nowDone) { t.markDone(); StartBaseline.markCompleted(this, t.id); AvatarState.taskCompleted(); }
            else { t.markUndone(); StartBaseline.clearCompleted(this, t.id); }
            store.save();
            SbSync.pushDoneAsync(this, t.id);
            adapter.notifyDataSetChanged();
            refreshStatus();
            if (nowDone) fireGuardAfterManualDone();
        });
        row.addView(box);

        // 标题＋行尾淡色小字时长（同一 TextView 拼接，形态照定稿小样）：
        // 必做朱砂红、已完成删除线变淡；点标题区浮起 TaskEditSheet 精细编辑
        TextView title = new TextView(this);
        title.setTextSize(15);
        title.setTypeface(android.graphics.Typeface.SERIF);
        title.setLineSpacing(0, 1.15f);
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        sb.append(t.title).append(isPausedThis ? Strings.pausedTag() : "");
        int nameEnd = sb.length();
        sb.append("  ").append(Strings.fmtMin(t.durationMinutes));
        boolean must = TaskItem.priorityRank(t.priority) == 0;
        sb.setSpan(new android.text.style.ForegroundColorSpan(
                        done ? skinSub() : must ? Ui.accent(this) : Ui.text(this)),
                0, nameEnd, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (done) sb.setSpan(new android.text.style.StrikethroughSpan(),
                0, nameEnd, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.ForegroundColorSpan(skinSub()),
                nameEnd, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.RelativeSizeSpan(0.78f),
                nameEnd, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setText(sb);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        title.setOnClickListener(v -> TaskEditSheet.showEdit(this, store, t, taskEditHost()));
        row.addView(title);
        return row;
    }

    // ---------------- 便签编辑态 ----------------

    /** 进编辑：整页就地变 Markdown 原文（段与行一一对应），光标落到点中的那一行行首。 */
    private void enterNoteEdit(int lineIndex) {
        if (noteEditing) return;
        if (noteSegs == null) { renderNote(); if (noteSegs == null) return; }
        java.util.Map<String, ActDoc.TaskLine> byId = new java.util.HashMap<>();
        for (TaskItem t : docSortedTasks()) {
            byId.put(t.id, new ActDoc.TaskLine(t.id, t.title, t.priority,
                    t.durationMinutes, t.isDoneToday()));
        }
        String md = ActDoc.toMarkdown(noteSegs, byId);
        noteEditing = true;
        noteEditText.setText(md);
        int pos = md.length();
        if (lineIndex >= 0) {
            int idx = 0, cur = 0;
            while (cur < lineIndex) {
                int nl = md.indexOf('\n', idx);
                if (nl < 0) { idx = -1; break; }
                idx = nl + 1;
                cur++;
            }
            if (idx >= 0) pos = idx;
        }
        noteEditText.setSelection(pos);
        if (noteScrollView != null) noteScrollView.setVisibility(View.GONE);
        if (noteEditWrap != null) noteEditWrap.setVisibility(View.VISIBLE);
        noteEditText.requestFocus();
        noteEditText.post(() -> {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(noteEditText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        });
    }

    /** 退编辑：save＝解析全文回写任务库与段落表；不 save＝弃改。两路都重画展示态。 */
    private void finishNoteEdit(boolean save) {
        if (!noteEditing) return;
        if (save) applyNoteEdit();
        noteEditing = false;
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && noteEditText != null) {
            imm.hideSoftInputFromWindow(noteEditText.getWindowToken(), 0);
        }
        if (noteEditWrap != null) noteEditWrap.setVisibility(View.GONE);
        if (noteScrollView != null) noteScrollView.setVisibility(View.VISIBLE);
        renderTable();
    }

    @Override public void onBackPressed() {
        if (noteEditing) { finishNoteEdit(true); return; } // 编辑中按返回＝先落盘再退，不丢字
        super.onBackPressed();
    }

    /** 编辑态全文回写：任务行认回旧任务（ActDoc.bindTasks）后只改标题/优先级/
     * 时长/完成态四样（touch＋store.save，走 App 既有同步，不整行覆盖云端）；
     * 认不回的建新任务；空标题任务行整行丢弃。段落序列存 ActDoc。 */
    private void applyNoteEdit() {
        String md = noteEditText.getText().toString();
        java.util.List<ActDoc.Seg> parsed = ActDoc.parseMarkdown(md);
        java.util.Map<String, TaskItem> byId = new java.util.HashMap<>();
        for (TaskItem t : docSortedTasks()) byId.put(t.id, t);
        java.util.List<ActDoc.TaskLine> oldTasks = new ArrayList<>();
        if (noteSegs != null) {
            for (ActDoc.Seg s : noteSegs) {
                if (!ActDoc.T_TASK.equals(s.type)) continue;
                TaskItem t = byId.get(s.taskId);
                if (t != null) oldTasks.add(new ActDoc.TaskLine(t.id, t.title, t.priority,
                        t.durationMinutes, t.isDoneToday()));
            }
        }
        java.util.List<String> bind = ActDoc.bindTasks(parsed, oldTasks);
        boolean storeDirty = false;
        java.util.List<String> doneChangedIds = new ArrayList<>();
        for (int i = 0; i < parsed.size(); i++) {
            ActDoc.Seg s = parsed.get(i);
            if (!ActDoc.T_TASK.equals(s.type)) continue;
            if (s.pTitle == null || s.pTitle.isEmpty()) { s.taskId = null; continue; }
            String bid = bind.get(i);
            TaskItem t = bid == null ? null : byId.get(bid);
            if (t != null) {
                s.taskId = t.id;
                boolean changed = false;
                if (!s.pTitle.equals(t.title)) { t.title = s.pTitle; changed = true; }
                if (TaskItem.priorityRank(s.pPriority) != TaskItem.priorityRank(t.priority)) {
                    t.priority = s.pPriority;
                    changed = true;
                }
                if (s.pDuration > 0 && s.pDuration != t.durationMinutes) {
                    t.durationMinutes = s.pDuration;
                    changed = true;
                }
                if (s.pDone != t.isDoneToday()) {
                    if (s.pDone) { t.markDone(); StartBaseline.markCompleted(this, t.id); AvatarState.taskCompleted(); }
                    else { t.markUndone(); StartBaseline.clearCompleted(this, t.id); }
                    doneChangedIds.add(t.id);
                    changed = true;
                }
                if (changed) { t.touch(); storeDirty = true; }
            } else {
                TaskItem nt = TaskItem.create(s.pTitle);
                nt.priority = s.pPriority;
                if (s.pDuration > 0) nt.durationMinutes = s.pDuration;
                store.add(nt);
                if (s.pDone) {
                    nt.markDone();
                    StartBaseline.markCompleted(this, nt.id);
                    AvatarState.taskCompleted();
                    doneChangedIds.add(nt.id);
                    storeDirty = true;
                }
                s.taskId = nt.id;
                byId.put(nt.id, nt);
            }
        }
        parsed.removeIf(s -> ActDoc.T_TASK.equals(s.type) && s.taskId == null);
        if (storeDirty) store.save();
        for (String id : doneChangedIds) SbSync.pushDoneAsync(this, id);
        ActDoc.saveSegs(this, parsed);
        noteSegs = parsed;
    }

    /** 回车（TextWatcher 在 onTextChanged 记下位置、afterTextChanged 转到这里）：
     * 新行默认给 `- [ ] ` 任务行前缀；刚离开的那一行若是任务行，送 AI 整理。 */
    private void onNoteNewline(final int newlinePos) {
        if (!noteEditing || noteEditText == null) return;
        final String all = noteEditText.getText().toString();
        int lineStart = newlinePos <= 0 ? 0 : all.lastIndexOf('\n', newlinePos - 1) + 1;
        final String completedLine = newlinePos >= lineStart
                ? all.substring(lineStart, newlinePos) : "";
        noteEditText.post(() -> {
            if (!noteEditing || noteEditText == null) return;
            android.text.Editable s = noteEditText.getText();
            int insertAt = newlinePos + 1;
            if (insertAt > s.length()) return;
            int lineEnd = insertAt;
            while (lineEnd < s.length() && s.charAt(lineEnd) != '\n') lineEnd++;
            String head = s.subSequence(insertAt, Math.min(lineEnd, insertAt + 2)).toString();
            if (!head.startsWith("- ") && !head.startsWith("#")) {
                noteWatcherBusy = true;
                try { s.insert(insertAt, "- [ ] "); } finally { noteWatcherBusy = false; }
            }
            maybeTidyNoteLine(completedLine);
        });
    }

    /** 空任务行删字：整行只剩前缀残形时整段清掉，该行变纯文字行（用户亲定口径）。 */
    private void onNoteMaybeStripPrefix() {
        if (!noteEditing || noteEditText == null) return;
        final android.text.Editable s = noteEditText.getText();
        int sel = noteEditText.getSelectionStart();
        if (sel < 0 || sel > s.length()) return;
        final int lineStart = sel == 0 ? 0 : lastNewlineBefore(s, sel - 1) + 1;
        int le = sel;
        while (le < s.length() && s.charAt(le) != '\n') le++;
        final int lineEnd = le;
        if (!isBareTaskPrefix(s.subSequence(lineStart, lineEnd).toString())) return;
        noteEditText.post(() -> {
            if (!noteEditing || noteEditText == null) return;
            android.text.Editable cur = noteEditText.getText();
            if (lineEnd > cur.length()) return;
            if (!isBareTaskPrefix(cur.subSequence(lineStart, lineEnd).toString())) return;
            noteWatcherBusy = true;
            try { cur.delete(lineStart, lineEnd); } finally { noteWatcherBusy = false; }
        });
    }

    private static int lastNewlineBefore(CharSequence s, int from) {
        for (int i = Math.min(from, s.length() - 1); i >= 0; i--) {
            if (s.charAt(i) == '\n') return i;
        }
        return -1;
    }

    private static boolean isBareTaskPrefix(String line) {
        return line.equals("-") || line.equals("- ") || line.equals("- [")
                || line.matches("- \\[[ xX]?\\]?");
    }

    /** AI 整理行：离开一行的任务行把标题原文异步送现有云端聊天通道（解析线）
     * 整理成标准说法；回填只换标题段、标记段照原样。失败/没网/原文已被改/
     * 光标回到该行——一律静默跳过，原文不动、不弹错、不阻塞打字。 */
    private void maybeTidyNoteLine(final String rawLine) {
        java.util.List<ActDoc.Seg> one = ActDoc.parseMarkdown(rawLine);
        if (one.size() != 1 || !ActDoc.T_TASK.equals(one.get(0).type)) return;
        final ActDoc.Seg seg = one.get(0);
        if (seg.pTitle == null || seg.pTitle.length() < 3) return;
        org.json.JSONArray msgs = new org.json.JSONArray();
        try {
            org.json.JSONObject sys = new org.json.JSONObject();
            sys.put("role", "system");
            sys.put("content", "把用户随口写的一句任务原文整理成一句简洁标准的任务标题，只输出标题本身，不要解释、不要引号、不要加任何标记");
            org.json.JSONObject usr = new org.json.JSONObject();
            usr.put("role", "user");
            usr.put("content", seg.pTitle);
            msgs.put(sys);
            msgs.put(usr);
        } catch (Exception e) { return; }
        ChatClient.sendRouted(this, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onError(String friendlyMsg) { /* 静默保留原文 */ }
            @Override public void onDone(String fullText) {
                String tidied = cleanTidiedTitle(fullText, seg.pTitle);
                if (tidied != null) applyTidiedNoteTitle(rawLine, seg, tidied);
            }
        }, true);
    }

    private static String cleanTidiedTitle(String full, String rawTitle) {
        if (full == null) return null;
        String t = full.trim();
        int nl = t.indexOf('\n');
        if (nl >= 0) t = t.substring(0, nl).trim();
        if (t.length() > 2 && t.startsWith("「") && t.endsWith("」")) t = t.substring(1, t.length() - 1);
        if (t.length() > 2 && t.startsWith("\"") && t.endsWith("\"")) t = t.substring(1, t.length() - 1);
        if (t.endsWith("。") || t.endsWith(".")) t = t.substring(0, t.length() - 1);
        if (t.isEmpty() || t.length() > 80 || t.equals(rawTitle)) return null;
        if (t.contains("[") || t.contains("]")) return null; // 整理结果不许夹带标记
        return t;
    }

    private void applyTidiedNoteTitle(String rawLine, ActDoc.Seg seg, String tidied) {
        if (!noteEditing || noteEditText == null) return;
        String all = noteEditText.getText().toString();
        // 整行精确匹配且全篇唯一才回填（防串行）；行已被改/光标回到该行都跳过
        int idx = -1, count = 0, from = 0;
        for (;;) {
            int hit = all.indexOf(rawLine, from);
            if (hit < 0) break;
            int end = hit + rawLine.length();
            boolean leftOk = hit == 0 || all.charAt(hit - 1) == '\n';
            boolean rightOk = end == all.length() || all.charAt(end) == '\n';
            if (leftOk && rightOk) { count++; idx = hit; }
            from = hit + 1;
        }
        if (count != 1) return;
        int sel = noteEditText.getSelectionStart();
        if (sel >= idx && sel <= idx + rawLine.length()) return;
        String newLine = ActDoc.taskLineText(tidied, seg.pPriority, seg.pDuration, seg.pDone);
        noteWatcherBusy = true;
        try { noteEditText.getText().replace(idx, idx + rawLine.length(), newLine); }
        finally { noteWatcherBusy = false; }
    }

    private View taskCardView(final TaskItem t, final int group) {
        final boolean done = t.isDoneToday();
        final boolean isRunningThis = TimerState.isRunning(this) && t.id.equals(TimerState.taskId(this));
        final boolean isPausedThis = !TimerState.isRunning(this) && t.id.equals(TimerState.pausedTaskId(this));
        final boolean expanded = t.id.equals(expandedCardId);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(5), dp(12), dp(5));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(done ? Ui.doneBg(this) : isRunningThis ? Ui.runningBg(this) : skinCard());
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), isRunningThis ? Ui.accent(this) : skinLine());
        card.setBackground(bg);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, 0, 0, dp(5));
        card.setLayoutParams(clp);
        card.setTag(t.id);

        // 头部（非按钮区）：点按展开成完整编辑大卡／再点收起（行页改版定案，
        // 取代旧「点标题跳编辑层」；编辑层页面本身保留，其他入口照旧）
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setOnClickListener(v -> {
            expandedCardId = expanded ? null : t.id;
            renderTable();
        });
        TextView title = new TextView(this);
        title.setText(t.title + (isPausedThis ? Strings.pausedTag() : "") + (done ? " ✓" : ""));
        title.setTextSize(15);
        title.setTypeface(android.graphics.Typeface.SERIF,
                isRunningThis ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        title.setTextColor(done ? skinSub() : Ui.text(this));
        if (done) title.setPaintFlags(title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        head.addView(title);
        String linkLine = ZhiPage.taskLinkLine(this, t.id);
        if (linkLine != null) {
            TextView lv = new TextView(this);
            lv.setText(linkLine);
            lv.setTextSize(11);
            lv.setTextColor(Ui.sub(this));
            lv.setMaxLines(1);
            lv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            lv.setPadding(0, dp(1), 0, 0);
            head.addView(lv);
        }
        if (t.isAi()) {
            String st = TaskItem.aiStateLabel(t.aiState, Strings.en());
            TextView av = new TextView(this);
            av.setText(st == null ? "AI" : "AI · " + st);
            av.setTextSize(11);
            av.setTextColor(Ui.accent(this));
            av.setPadding(0, dp(1), 0, 0);
            head.addView(av);
        }

        // 信息行：已用／还剩（与列表 used/left 列同口径）＋时长＋截止＋已排时段
        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        meta.setPadding(0, dp(2), 0, 0);
        int usedMin = (int) ((t.isRecurring()
                ? SessionLog.todayMsForTask(this, t.id)
                : SessionLog.totalMsForTask(this, t.id)) / 60000);
        TextView usedV = new TextView(this);
        usedV.setTextSize(12);
        usedV.setTextColor(skinSub());
        usedV.setText(Strings.actUsed() + Strings.fmtMin(usedMin) + " · ");
        meta.addView(usedV);
        TextView leftV = new TextView(this);
        leftV.setTextSize(12);
        if (isRunningThis) {
            leftV.setText(mmss(Math.max(0, TimerState.endAt(this) - System.currentTimeMillis())));
            leftV.setTextColor(Ui.accent(this));
            leftV.setTypeface(leftV.getTypeface(), android.graphics.Typeface.BOLD);
            liveLeftView = leftV;
        } else if (isPausedThis) {
            leftV.setText(Strings.actLeft() + mmss(TimerState.pausedRemainMs(this)));
            leftV.setTextColor(Ui.accent(this));
        } else if (done) {
            leftV.setText(Strings.actLeft() + "—");
            leftV.setTextColor(skinSub());
        } else {
            int usedToday = (int) (SessionLog.todayMsForTask(this, t.id) / 60000);
            leftV.setText(Strings.actLeft() + Strings.fmtMin(Math.max(0, t.durationMinutes - usedToday)));
            leftV.setTextColor(skinSub());
        }
        meta.addView(leftV);
        TextView restV = new TextView(this);
        restV.setTextSize(12);
        restV.setTextColor(skinSub());
        StringBuilder rb = new StringBuilder();
        rb.append(" · ").append(Strings.fmtDur(t.durationMinutes));
        if (t.actualMinutes > 0) rb.append(" · ").append(Strings.en() ? "act " : "实").append(t.actualMinutes);
        rb.append(" · ").append(deadlineOnlyText(t).replace("\n", " "));
        if (isUnscheduledToday(t)) rb.append(" · ").append(Strings.en() ? "unscheduled" : "未排期");
        String range = todayBlockRange.get(t.id);
        if (range != null) rb.append(" · ").append(Strings.actScheduled()).append(range);
        restV.setText(rb.toString());
        meta.addView(restV);
        head.addView(meta);
        card.addView(head);

        // 第一排：日期时间钮（重复任务首钮显「每日」/每周文案）
        card.addView(cardDeadlineChips(t));
        // 第二排：重要性单钮下拉／时长／完成／删除／开始-暂停
        card.addView(cardActionRow(t, done, isRunningThis, isPausedThis, group));
        // 展开区：完整编辑器
        if (expanded) card.addView(cardExpansionView(t));
        return card;
    }

    /** 卡片小描边钮（第二排同款，整体缩小一号）：与旧完成钮同制式、字号略小。 */
    private TextView smallCardBtn(String text) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(12.5f);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(2), dp(12), dp(2));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(dp(10));
        g.setColor(Ui.surface(this));
        g.setStroke(1, Ui.line(this));
        b.setBackground(g);
        b.setTextColor(Ui.text(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(6), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /** 卡片第二排：重要性只显当前词的单钮下拉（点开选其余档）、时长、完成、
     * 跳过（仅今天组，issue #30）、删除（红色垃圾桶图标）、右端开始/暂停钮
     * （进行中变「❚❚ 暂停」，走 onPlay 同一切换语义）。 */
    private View cardActionRow(final TaskItem t, final boolean done,
                               final boolean isRunningThis, final boolean isPausedThis,
                               final int group) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(3), 0, 0);

        final String[] priLabels = {Strings.priMust(), Strings.priImportant(),
                Strings.priSecondary(), Strings.priLeisure()};
        final String[] priValues = {"must", "important", "secondary", "leisure"};
        int curRank = TaskItem.priorityRank(t.priority);
        String curPriLabel = priLabels[2];
        for (int i = 0; i < priValues.length; i++) {
            if (TaskItem.priorityRank(priValues[i]) == curRank) curPriLabel = priLabels[i];
        }
        TextView priBtn = smallCardBtn(curPriLabel + " ▾");
        priBtn.setOnClickListener(v -> {
            android.widget.PopupMenu pm = new android.widget.PopupMenu(this, v);
            for (int i = 0; i < priLabels.length; i++) pm.getMenu().add(0, i, i, priLabels[i]);
            pm.setOnMenuItemClickListener(item -> {
                TaskItem c2 = freshCopyOf(t);
                c2.priority = priValues[item.getItemId()];
                c2.touch(); store.save(); adapter.notifyDataSetChanged();
                refreshStatus();
                return true;
            });
            pm.show();
        });
        row.addView(priBtn);

        TextView durBtn = smallCardBtn(Strings.fmtDur(t.durationMinutes));
        durBtn.setOnClickListener(v -> dialogDuration(t));
        row.addView(durBtn);

        TextView doneBtn = smallCardBtn(done ? Strings.actUndoneBtn() : Strings.actDoneBtn());
        doneBtn.setOnClickListener(v -> {
            TaskItem cur = freshCopyOf(t);
            boolean nowDone = !cur.isDoneToday();
            if (nowDone) { cur.markDone(); StartBaseline.markCompleted(this, cur.id); AvatarState.taskCompleted(); }
            else { cur.markUndone(); StartBaseline.clearCompleted(this, cur.id); }
            store.save();
            SbSync.pushDoneAsync(this, cur.id);
            adapter.notifyDataSetChanged();
            refreshStatus();
            if (nowDone) fireGuardAfterManualDone();
        });
        row.addView(doneBtn);

        // 「跳过」钮（issue #30，用户 2026-12-22 亲定）：与完成同款普通钮，
        // 只把字改朱砂红；只在今天组且未计时/未完成/未跳过时出现，点即生效
        // 不弹确认——跳过后按 issue #29 在场口径当场离开今天组
        if (ListGroups.skipButtonVisible(group, isRunningThis, isPausedThis, done,
                t.isSkippedOn(listLogicToday != null ? listLogicToday
                        : Rollover.logicalToday(this)))) {
            TextView skipBtn = smallCardBtn(Strings.actSkipBtn());
            skipBtn.setTextColor(Ui.accent(this));
            skipBtn.setOnClickListener(v -> skipTaskFromList(t));
            row.addView(skipBtn);
        }

        // 删除钮（issue #30）：文字改红色垃圾桶图标，框与同排小钮同制式；
        // 点即删不弹确认（沿用 store.remove 墓碑软删），删后底部浮撤销条反悔
        ImageView delBtn = cardIconBtn(R.drawable.ic_delete, Strings.actDeleteBtn());
        delBtn.setOnClickListener(v -> deleteTaskWithUndo(t));
        row.addView(delBtn);

        // 给 AI 做的任务不画开始钮（不可计时，与展开区/分屏行同口径）；
        // 正在计时/暂停中的 AI 任务仍要能暂停/继续，照画
        if (!t.isAi() || isRunningThis || isPausedThis) {
            View spacer = new View(this);
            row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            TextView playBtn = smallCardBtn(isRunningThis ? "❚❚ " + Strings.chipPause()
                    : isPausedThis ? "▶ " + Strings.chipResume()
                    : "▶ " + Strings.chipStart());
            LinearLayout.LayoutParams plp = (LinearLayout.LayoutParams) playBtn.getLayoutParams();
            plp.setMargins(0, 0, 0, 0);
            playBtn.setLayoutParams(plp);
            playBtn.setOnClickListener(v -> onPlay(t));
            row.addView(playBtn);
        }
        return row;
    }

    /** 卡片第二排图标钮（issue #30）：与 smallCardBtn 同制式的描边框，内放
     * 矢量图标；高与同排文字小钮齐平（图标 18dp＋纵向 padding 2dp），触达
     * 宽度留够。contentDescription 承接原文字钮的语义。 */
    private ImageView cardIconBtn(int resId, String desc) {
        ImageView b = new ImageView(this);
        b.setImageResource(resId);
        b.setContentDescription(desc);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setPadding(dp(11), dp(2), dp(11), dp(2));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(dp(10));
        g.setColor(Ui.surface(this));
        g.setStroke(1, Ui.line(this));
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(6), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /**
     * 行页「跳过」（issue #30）：与今天安排页卡上「跳过今天」
     * （TodayPlanActivity.skipFromCard，v1.79.0）同一条路径——把逻辑今天
     * 记进 skippedDates（本地先行、随任务同步上云）→ 今日已排的块先从本地
     * 缓存摘掉 → 后台 SbSync.removeTaskBlocksToday 把云端那份也摘掉并回读
     * 校验，回来后把本地缓存再摘一遍防同步回声把块带回来。不弹确认，点即
     * 生效；跳过后任务按 issue #29 在场口径当场离开今天组、组头计数随之
     * 更新（adapter 重画）。与安排页的差别仅在落盘后的刷新走行页自身路径。
     */
    private void skipTaskFromList(final TaskItem t) {
        TaskItem cur = freshCopyOf(t);
        String lt = listLogicToday != null ? listLogicToday : Rollover.logicalToday(this);
        if (lt != null && !cur.skippedDates.contains(lt)) {
            cur.skippedDates.add(lt);
        }
        removeTodayBlocksLocal(cur.id);
        cur.touch();
        store.save();
        GuardRules.kickSync(this);
        adapter.notifyDataSetChanged();
        refreshStatus();
        final String id = cur.id;
        new Thread(() -> {
            String err = SbSync.removeTaskBlocksToday(this, id,
                    "KnowDo App（行页跳过）");
            if (err == null) {
                runOnUiThread(() -> {
                    removeTodayBlocksLocal(id);
                    adapter.notifyDataSetChanged();
                });
            }
        }).start();
    }

    /** 本地日程缓存里摘掉某任务今日的全部块（只动本地缓存，云端走 SbSync
     * 删块）；与 TodayPlanActivity.removeTodayBlocksLocal 同款实现。 */
    private void removeTodayBlocksLocal(String taskId) {
        try {
            org.json.JSONObject sch = SyncManager.latestSchedule(this);
            java.util.List<LocalAutoScheduler.Block> blocks = LocalAutoScheduler.blocksOf(
                    sch, TaskItem.today());
            java.util.List<LocalAutoScheduler.Block> kept = new ArrayList<>();
            boolean changed = false;
            for (LocalAutoScheduler.Block b : blocks) {
                if (taskId.equals(b.taskId)) { changed = true; continue; }
                kept.add(b);
            }
            if (!changed) return;
            org.json.JSONObject ns = LocalAutoScheduler.scheduleJson(TaskItem.today(), kept);
            ns.put("updatedAtMs", System.currentTimeMillis());
            ns.put("updatedBy", "KnowDo App（行页跳过）");
            SyncManager.cacheSchedule(this, ns);
        } catch (Exception ignored) { }
    }

    /**
     * 卡片删除（issue #30，用户 2026-12-22 亲定）：点垃圾桶即删，不弹确认——
     * 沿用 store.remove 墓碑软删（deleted＋touch＋save＋知关联解除，与长按
     * 菜单/安排页等其他删除入口同一条路径），卡片当场消失、组头计数随重画
     * 更新；同时在行页底部（聊天输入框上方）浮出撤销条，窗口内点「撤销」
     * 可反悔。连续删多件时撤销条只留最近一件（DeleteUndo 口径）。
     */
    private void deleteTaskWithUndo(final TaskItem t) {
        TaskItem cur = freshCopyOf(t);
        store.remove(cur);
        deleteUndo.arm(cur.id, System.currentTimeMillis());
        adapter.notifyDataSetChanged();
        refreshStatus();
        showUndoBar(cur.title);
    }

    /** 撤销条：懒建一次、复用；挂在行页容器 scheduleWrap 底部，底边距越过
     * 底部聊天 bar（58dp）再留 8dp，不挡卡片操作行。 */
    private void showUndoBar(String title) {
        if (scheduleWrap == null) return;
        if (undoBar == null) {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(dp(14), dp(9), dp(8), dp(9));
            android.graphics.drawable.GradientDrawable g =
                    new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(dp(10));
            g.setColor(Ui.surface(this));
            g.setStroke(1, Ui.line(this));
            bar.setBackground(g);
            bar.setElevation(dp(6));
            undoBarText = new TextView(this);
            undoBarText.setTextSize(13);
            undoBarText.setTextColor(Ui.text(this));
            undoBarText.setMaxLines(1);
            undoBarText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            bar.addView(undoBarText, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView undoBtn = new TextView(this);
            undoBtn.setText(Strings.actUndo());
            undoBtn.setTextSize(13.5f);
            undoBtn.setGravity(Gravity.CENTER);
            undoBtn.setTextColor(Ui.accent(this));
            undoBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
            undoBtn.setOnClickListener(v -> undoLastDelete());
            bar.addView(undoBtn);
            undoBar = bar;
        }
        undoBarText.setText(Strings.actDeletedMsg(title));
        if (undoBar.getParent() == null) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
            lp.setMargins(dp(12), 0, dp(12), dp(58) + dp(8));
            scheduleWrap.addView(undoBar, lp);
        }
        undoBar.setVisibility(View.VISIBLE);
        handler.removeCallbacks(expireUndoBarRunnable);
        handler.postDelayed(expireUndoBarRunnable, DeleteUndo.WINDOW_MS);
    }

    /** 撤销窗到期：作废待撤销件并收起条（此后删除不可再撤销）。 */
    private void expireUndoBar() {
        deleteUndo.clear();
        if (undoBar != null) undoBar.setVisibility(View.GONE);
    }

    /** 点「撤销」：窗口内才有效——清掉墓碑，任务按既有排序/在场口径回到
     * 原组原位置；过期或无待撤销件时静默收条（DeleteUndo.take 返回 null）。 */
    private void undoLastDelete() {
        String id = deleteUndo.take(System.currentTimeMillis());
        handler.removeCallbacks(expireUndoBarRunnable);
        if (undoBar != null) undoBar.setVisibility(View.GONE);
        if (id == null) return;
        TaskItem cur = store.byId(id);
        if (cur != null && cur.deleted) {
            cur.deleted = false;
            cur.touch();
            store.save();
            GuardRules.kickSync(this);
            adapter.notifyDataSetChanged();
            refreshStatus();
        }
    }

    /** 展开卡字段小标签。 */
    private TextView fieldLabel(String text) {
        TextView l = new TextView(this);
        l.setText(text);
        l.setTextSize(11);
        l.setTextColor(skinSub());
        l.setPadding(0, dp(10), 0, dp(2));
        return l;
    }

    /** 卡片展开区＝完整编辑器（行页改版定案）：task 全部字段在卡内可编辑，
     * 写回一律走既有 sanction 路径（freshCopyOf→touch→store.save 或既有
     * dialog* 对话框），不再跳单独编辑页；TaskEditSheet 页面保留不动。 */
    private View cardExpansionView(final TaskItem t) {
        LinearLayout exp = new LinearLayout(this);
        exp.setOrientation(LinearLayout.VERTICAL);
        View line = new View(this);
        line.setBackgroundColor(skinLine());
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        llp.setMargins(0, dp(10), 0, dp(2));
        line.setLayoutParams(llp);
        exp.addView(line);

        // 标题（点开改）
        exp.addView(fieldLabel(Strings.actFieldTitle()));
        TextView titleV = new TextView(this);
        titleV.setText(t.title);
        titleV.setTextSize(14);
        titleV.setTextColor(Ui.text(this));
        titleV.setOnClickListener(v -> dialogCardTitle(t));
        exp.addView(titleV);

        // 备注／说明：长文本先示约前 50 字/前三行，超出给「展开全文」；点正文改
        exp.addView(fieldLabel(Strings.actFieldNote()));
        exp.addView(textPreviewView(t, true));
        exp.addView(fieldLabel(Strings.actFieldDesc()));
        exp.addView(textPreviewView(t, false));

        // 子任务：逐条带分钟全量增删改（与列表展开区共用同一面板与宿主）
        exp.addView(fieldLabel(Strings.subtasksTitle()));
        SubtaskPanel panel = new SubtaskPanel(this, false, false);
        panel.bind(t, subtaskHost);
        exp.addView(panel);

        // 字段入口一行（横向滚动防溢出）：截止日期/开始时间、提醒、情景、专注
        HorizontalScrollView fsv = new HorizontalScrollView(this);
        fsv.setHorizontalScrollBarEnabled(false);
        fsv.setPadding(0, dp(10), 0, 0);
        LinearLayout frow = new LinearLayout(this);
        frow.setOrientation(LinearLayout.HORIZONTAL);
        TextView dlBtn = smallCardBtn(Strings.actFieldDeadline() + " "
                + deadlineOnlyText(t).replace("\n", " "));
        dlBtn.setOnClickListener(v -> dialogDeadline(t));
        frow.addView(dlBtn);
        TextView alBtn = smallCardBtn(Strings.chipAlarm());
        alBtn.setOnClickListener(v -> dialogAlarm(t));
        frow.addView(alBtn);
        TextView scBtn = smallCardBtn(Strings.actFieldScenarios());
        scBtn.setOnClickListener(v -> dialogScenarios(t));
        frow.addView(scBtn);
        TextView foBtn = smallCardBtn(Strings.actFieldFocus());
        foBtn.setOnClickListener(v -> dialogFocus(t));
        frow.addView(foBtn);
        fsv.addView(frow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        exp.addView(fsv);

        // 重要性 chips 直改（与第二排下拉同一写回）
        exp.addView(fieldLabel(Strings.actFieldPriority()));
        exp.addView(cardPriorityChips(t));
        // 重复 chips 直改（每周带星期 chips，口径同 TaskEditSheet）
        exp.addView(fieldLabel(Strings.actFieldRepeat()));
        exp.addView(cardRepeatChips(t));
        // 提醒方式 chips 直改
        exp.addView(fieldLabel(Strings.actFieldAlarmMode()));
        exp.addView(cardAlarmModeChips(t));
        return exp;
    }

    /** 备注/说明预览：空显占位；长文本截断预览＋「展开全文/收起」切换（开合
     * 状态记 fullTextIds、本轮渲染内保持）；点正文进编辑（备注走 dialogNote、
     * 说明走 dialogDescription）。 */
    private View textPreviewView(final TaskItem t, final boolean isNote) {
        String raw = isNote ? t.note : t.description;
        final String text = raw == null ? "" : raw;
        final String key = t.id + (isNote ? ":note" : ":desc");
        boolean full = fullTextIds.contains(key);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(this);
        tv.setTextSize(13);
        boolean empty = text.trim().isEmpty();
        String preview = previewText(text);
        boolean truncated = !preview.equals(text);
        tv.setText(empty ? (isNote ? Strings.noNote() : Strings.actDescEmpty())
                : (full ? text : preview));
        tv.setTextColor(empty ? skinSub() : Ui.text(this));
        tv.setOnClickListener(v -> { if (isNote) dialogNote(t); else dialogDescription(t); });
        box.addView(tv);
        if (!empty && truncated) {
            TextView more = new TextView(this);
            more.setText(full ? Strings.actCollapse() : Strings.actExpandFull());
            more.setTextSize(12);
            more.setTextColor(Ui.accent(this));
            more.setPadding(0, dp(3), 0, 0);
            more.setOnClickListener(v -> {
                if (full) fullTextIds.remove(key); else fullTextIds.add(key);
                renderTable();
            });
            box.addView(more);
        }
        return box;
    }

    /** 长文本预览口径：约前三行、且不超过约 50 字，超出截断加省略号。 */
    private static String previewText(String text) {
        if (text == null) return "";
        String[] lines = text.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        int n = Math.min(3, lines.length);
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append("\n");
            sb.append(lines[i]);
        }
        String s = sb.toString();
        boolean cut = lines.length > 3;
        if (s.length() > 50) { s = s.substring(0, 50); cut = true; }
        return cut ? s + "…" : s;
    }

    /** 卡内改标题：写回同 TaskEditSheet 保存标题（freshCopyOf→touch→save）。 */
    private void dialogCardTitle(final TaskItem t) {
        final EditText in = new EditText(this);
        in.setText(t.title);
        in.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle(Strings.actFieldTitle())
                .setView(in)
                .setPositiveButton(Strings.subSave(), (d, w) -> {
                    String name = in.getText().toString().trim();
                    if (name.isEmpty()) return;
                    TaskItem cur = freshCopyOf(t);
                    cur.title = name;
                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                    refreshStatus();
                })
                .setNegativeButton(Strings.btnCancel(), null)
                .show();
    }

    /** 卡内改说明（给守卫判定用，与笔记分开）：写回同 TaskEditSheet 的
     * description 落盘（freshCopyOf→touch→save）。 */
    private void dialogDescription(final TaskItem t) {
        final EditText in = new EditText(this);
        in.setText(t.description == null ? "" : t.description);
        in.setMinLines(3);
        new AlertDialog.Builder(this)
                .setTitle(Strings.actFieldDesc())
                .setView(in)
                .setPositiveButton(Strings.subSave(), (d, w) -> {
                    TaskItem cur = freshCopyOf(t);
                    cur.description = in.getText() == null ? "" : in.getText().toString().trim();
                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                })
                .setNegativeButton(Strings.btnCancel(), null)
                .show();
    }

    /** 重复 chips（卡内直改，口径同 TaskEditSheet）：不重复/每天点选即写回，
     * 改成重复后单日截止清空；每周须先有星期——没选过星期时先展开星期行
     * （pendingWeeklyTaskId），点中第一个星期才落盘；星期清空到零不许落盘。 */
    private View cardRepeatChips(final TaskItem t) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(2), 0, 0);
        boolean en = Strings.en();
        final String[] vals = {TaskItem.REPEAT_NONE, TaskItem.REPEAT_DAILY, TaskItem.REPEAT_WEEKLY};
        final String[] names = {en ? "No repeat" : "不重复", en ? "Daily" : "每天", en ? "Weekly" : "每周"};
        String cur = t.repeat == null ? TaskItem.REPEAT_NONE : t.repeat;
        for (int i = 0; i < 3; i++) {
            final String val = vals[i];
            row.addView(cardChip(names[i], val.equals(cur), v -> {
                if (TaskItem.REPEAT_WEEKLY.equals(val)
                        && (t.repeatWeekdays == null || t.repeatWeekdays.isEmpty())) {
                    pendingWeeklyTaskId = t.id;
                    toast(Strings.pickWeekdayHint());
                    renderTable();
                    return;
                }
                pendingWeeklyTaskId = null;
                TaskItem c2 = freshCopyOf(t);
                c2.repeat = val;
                c2.repeatWeekdays = TaskItem.REPEAT_WEEKLY.equals(val)
                        ? new ArrayList<>(t.repeatWeekdays) : new ArrayList<>();
                if (!TaskItem.REPEAT_NONE.equals(val)) {
                    c2.deadline = null;
                    c2.deadlineTime = null;
                }
                c2.touch(); store.save(); adapter.notifyDataSetChanged();
                StartReminder.reschedule(this, store);
            }));
        }
        col.addView(row);
        if (t.isWeekly() || t.id.equals(pendingWeeklyTaskId)) {
            LinearLayout days = new LinearLayout(this);
            days.setOrientation(LinearLayout.HORIZONTAL);
            days.setPadding(0, dp(6), 0, 0);
            final java.util.List<Integer> sel = new ArrayList<>(
                    t.repeatWeekdays == null ? new ArrayList<>() : t.repeatWeekdays);
            for (int d = 0; d < 7; d++) {
                final int iso = d + 1;
                TextView dc = cardChip(DayUtil.weekdayName(d), sel.contains(iso), v -> {
                    java.util.List<Integer> next = new ArrayList<>(sel);
                    if (next.contains(iso)) next.remove((Integer) iso);
                    else next.add(iso);
                    if (next.isEmpty()) { toast(Strings.pickWeekdayHint()); return; }
                    java.util.Collections.sort(next);
                    pendingWeeklyTaskId = null;
                    TaskItem c2 = freshCopyOf(t);
                    c2.repeat = TaskItem.REPEAT_WEEKLY;
                    c2.repeatWeekdays = next;
                    c2.deadline = null;
                    c2.deadlineTime = null;
                    c2.touch(); store.save(); adapter.notifyDataSetChanged();
                    StartReminder.reschedule(this, store);
                });
                LinearLayout.LayoutParams dlp = (LinearLayout.LayoutParams) dc.getLayoutParams();
                dlp.setMargins(0, 0, dp(4), 0);
                dc.setLayoutParams(dlp);
                dc.setPadding(dp(8), dp(2), dp(8), dp(2));
                dc.setTextSize(12);
                days.addView(dc);
            }
            col.addView(days);
        }
        return col;
    }

    /** 提醒方式 chips（卡内直改，口径同 TaskEditSheet）：跟随全局/有声/静默/关闭。 */
    private View cardAlarmModeChips(final TaskItem t) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(2), 0, 0);
        boolean en = Strings.en();
        final String[] vals = {TaskItem.ALARM_FOLLOW, TaskItem.ALARM_SOUND,
                TaskItem.ALARM_SILENT, TaskItem.ALARM_OFF};
        final String[] names = {en ? "Follow global" : "跟随全局", en ? "Sound" : "有声",
                en ? "Silent" : "静默", en ? "Off" : "关闭"};
        String cur = TaskItem.normAlarmMode(t.alarmMode);
        for (int i = 0; i < vals.length; i++) {
            final String val = vals[i];
            row.addView(cardChip(names[i], val.equals(cur), v -> {
                TaskItem c2 = freshCopyOf(t);
                c2.alarmMode = val;
                c2.touch(); store.save(); adapter.notifyDataSetChanged();
            }));
        }
        hsv.addView(row, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return hsv;
    }

    /** 第一排日期钮：普通任务＝今天/明天/周六/下周一/挑选日期/取消截止（横向
     * 滚动防溢出）；重复任务首钮显「每日」/每周文案（其截止是虚拟口径），
     * 点它走 dialogDeadline 改重复与日期。 */
    private View cardDeadlineChips(final TaskItem t) {
        if (t.isRecurring()) {
            LinearLayout rrow = new LinearLayout(this);
            rrow.setOrientation(LinearLayout.HORIZONTAL);
            rrow.setPadding(0, dp(3), 0, 0);
            rrow.addView(cardChip(t.isDaily() ? Strings.dateDaily() : t.weeklyLabel(), true,
                    v -> dialogDeadline(t)));
            return rrow;
        }
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setPadding(0, dp(3), 0, 0);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String lt = listLogicToday != null ? listLogicToday : Rollover.logicalToday(this);
        final String[] labels = {Strings.dynToday(), Strings.dynTomorrow(), Strings.dynSat(),
                Strings.dynNextMon(), Strings.actPickDate(), Strings.actClearDeadline()};
        // issue #31：四个快捷日期走 TodayScope.deadlineShortcuts，任何星期几都互不相同，
        // 于是标红天然只亮一个、点哪个就改成哪个（改前周日时明天与下周一同值、双双标红）
        final String[] sc = TodayScope.deadlineShortcuts(lt);
        final String[] values = {sc[0], sc[1], sc[2], sc[3], null, ""};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean on = values[i] != null && !values[i].isEmpty() && values[i].equals(t.deadline);
            row.addView(cardChip(labels[i], on, v -> {
                if (idx == 4) { // 挑选日期
                    Calendar cal = Calendar.getInstance();
                    if (t.deadline != null) {
                        try {
                            String[] p = t.deadline.split("-");
                            cal.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
                        } catch (Exception ignored) { }
                    }
                    new android.app.DatePickerDialog(this, (dv, y, mo, da) ->
                            setCardDeadline(t, String.format(java.util.Locale.US, "%04d-%02d-%02d", y, mo + 1, da)),
                            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
                } else if (idx == 5) { // 取消截止：日期与完成时间一并清，不动下次开始时间
                    TaskItem cur = freshCopyOf(t);
                    cur.deadline = null;
                    cur.deadlineTime = null;
                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                    StartReminder.reschedule(this, store);
                } else {
                    setCardDeadline(t, values[idx]);
                }
            }));
        }
        hsv.addView(row, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return hsv;
    }

    /** 卡上改截止的写回：与 dialogDeadline 保存路径同语义（保留 deadlineTime）。 */
    private void setCardDeadline(TaskItem t, String date) {
        TaskItem cur = freshCopyOf(t);
        cur.repeat = TaskItem.REPEAT_NONE;
        cur.deadline = date;
        cur.touch(); store.save(); adapter.notifyDataSetChanged();
        StartReminder.reschedule(this, store);
    }

    /** 重要性 chips 一行：必做/重要/次要/休息，点选即写回（priority 为空按次要论）。 */
    private View cardPriorityChips(final TaskItem t) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(3), 0, 0);
        final String[] labels = {Strings.priMust(), Strings.priImportant(), Strings.priSecondary(), Strings.priLeisure()};
        final String[] values = {"must", "important", "secondary", "leisure"};
        String cur = t.priority;
        int curRank = TaskItem.priorityRank(cur);
        for (int i = 0; i < labels.length; i++) {
            final String val = values[i];
            boolean on = TaskItem.priorityRank(val) == curRank;
            row.addView(cardChip(labels[i], on, v -> {
                TaskItem c2 = freshCopyOf(t);
                c2.priority = val;
                c2.touch(); store.save(); adapter.notifyDataSetChanged();
                refreshStatus();
            }));
        }
        return row;
    }

    /** 行数据：可见任务按日期组在场出头行（issue #29，listPageSorted 的既有
     * 顺序只做逐组分桶、组内顺序不动）；其后是昨天以前已了结的历史——
     * 默认只出一行折叠条（只带总数），点开才逐日加载（行页改版定案：
     * 平时不渲染历史，治打开行页卡顿）。 */
    private static String prefListGroup(int g) { return "list_group_open_" + g; }

    private boolean groupOpen(int g) { return listForceExpandAll || listGroupOpen[g]; }

    /** 点组头切换展开态：即时落盘 ui_prefs，下次打开保持（issue #29 口径 4）。 */
    private void toggleGroup(int g) {
        listGroupOpen[g] = !listGroupOpen[g];
        getSharedPreferences("ui_prefs", MODE_PRIVATE).edit()
                .putBoolean(prefListGroup(g), listGroupOpen[g]).apply();
        renderTable();
    }

    private java.util.List<Row> buildRows() {
        java.util.List<Row> rows = new ArrayList<>();
        // 分组在场（issue #29 最终定案）：按 ListGroups.presence 逐组判在场——
        // 一件任务可在多组各出现一份（每组内最多一份、组内顺序沿用
        // listPageSorted 既有顺序，排序口径不动）；组序今天→明天→本周→
        // 以后，默认只有今天组展开，其余点组头才渲染组内行。
        java.util.List<java.util.List<TaskItem>> buckets = new ArrayList<>();
        for (int g = 0; g < ListGroups.COUNT; g++) buckets.add(new ArrayList<>());
        final String lt = listLogicToday != null ? listLogicToday : Rollover.logicalToday(this);
        for (TaskItem t : listPageSorted()) {
            boolean[] p = groupPresence(t, lt);
            for (int g = 0; g < ListGroups.COUNT; g++) {
                if (p[g]) buckets.get(g).add(t);
            }
        }
        for (int g = 0; g < ListGroups.COUNT; g++) {
            java.util.List<TaskItem> b = buckets.get(g);
            if (b.isEmpty()) continue;
            rows.add(Row.group(g, b.size()));
            if (groupOpen(g)) for (TaskItem t : b) rows.add(Row.task(t, g));
        }
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(new java.util.Date());
        java.util.Map<String, java.util.List<TaskItem>> byDate = new java.util.TreeMap<>(
                java.util.Collections.reverseOrder());
        int earlierCount = 0;
        for (TaskItem t : store.tasks) {
            if (t.deleted) continue;
            if (!assigneeFilterMatch(t)) continue; // 历史分组同筛选口径（F4）
            // issue #30：截止早于逻辑今天、已做完的一次性任务不再进今天组（ListGroups.presence），
            // 收进这里按截止日归日（一次性任务不记完成日期，截止日是最接近的那一天）；
            // 今天日程里还有它的块的，今天组照常在场，这里不重复列
            if (!t.isRecurring() && "done".equals(t.status) && t.deadline != null
                    && t.deadline.compareTo(lt) < 0 && !todayBlockIds.contains(t.id)) {
                byDate.computeIfAbsent(t.deadline, k -> new ArrayList<>()).add(t);
                earlierCount++;
                continue;
            }
            if (t.doneDates == null) continue;
            for (String d : t.doneDates) {
                if (d != null && d.compareTo(today) < 0) {
                    byDate.computeIfAbsent(d, k -> new ArrayList<>()).add(t);
                    earlierCount++;
                }
            }
        }
        if (earlierCount > 0) {
            rows.add(Row.fold(earlierCount));
            if (historyFoldOpen) {
                for (java.util.Map.Entry<String, java.util.List<TaskItem>> e : byDate.entrySet()) {
                    rows.add(Row.header(e.getKey(), e.getValue().size()));
                    if (expandedDays.contains(e.getKey())) {
                        for (TaskItem t : e.getValue()) rows.add(Row.history(t));
                    }
                }
            }
        }
        return rows;
    }

    /** 日期组标题行（issue #29）：箭头＋组名＋数量，点按切换折叠态；
     * 列表式与卡片式共用同一行（buildRows 同口径）。 */
    private View groupHeaderView(final Row r) {
        TextView h = new TextView(this);
        boolean open = groupOpen(r.group);
        h.setText((open ? "▼ " : "▶ ") + Strings.actGroupName(r.group)
                + Strings.actGroupCount(r.count));
        h.setTextSize(12.5f);
        h.setTextColor(skinSub());
        h.setLetterSpacing(0.06f);
        h.setPadding(dp(12), dp(14), dp(12), dp(6));
        h.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        h.setOnClickListener(v -> toggleGroup(r.group));
        return h;
    }

    /** 「更早已完成的任务」折叠条：只一行计数，点开/收起切换 historyFoldOpen；
     * 列表式与卡片式共用同一行（buildRows 同口径）。 */
    private View historyFoldView(final Row r) {
        TextView h = new TextView(this);
        h.setText((historyFoldOpen ? "▼ " : "▶ ") + Strings.actEarlierDone(r.count));
        h.setTextSize(12.5f);
        h.setTextColor(skinSub());
        h.setLetterSpacing(0.06f);
        h.setPadding(dp(12), dp(14), dp(12), dp(6));
        h.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        h.setOnClickListener(v -> {
            historyFoldOpen = !historyFoldOpen;
            renderTable();
        });
        return h;
    }

    /**
     * 行页排序（v1.57.0，用户亲定）：以日期为主轴，与日历「先按天分、再看同一
     * 天里谁先谁后」的看法一致。主键＝生效日期升序（逾期的在最前、然后今天、
     * 然后未来各天；每日重复按逻辑今天算，进今天组；没有截止日的单独成组、
     * 排在所有有日期的之后）；同一天内沿用既定优先级排程序（priorityRank：
     * 必做＞重要＞次要＞休息，与排程 candidateOrder 的档位同源），同档按创建
     * 序（旧口径的末级次序）。未完成在前、今日已完成在后的大分区沿用旧口径
     * 不动。注意：只在本页重排——TaskStore.visibleSorted 本身不改口径，它还
     * 供悬浮窗／下一个任务页／聊聊等处使用，那些地方不在本版范围。
     */
    private java.util.List<TaskItem> listPageSorted() {
        java.util.List<TaskItem> v = store.visibleSorted();
        if (assigneeFilter != 0) v.removeIf(t -> !assigneeFilterMatch(t)); // F4 筛选只作用于本页
        final String lt = listLogicToday != null ? listLogicToday : Rollover.logicalToday(this);
        v.sort((a, b) -> {
            int da = a.isDoneToday() ? 1 : 0, db = b.isDoneToday() ? 1 : 0;
            if (da != db) return da - db;
            String ea = listEffDate(a, lt), eb = listEffDate(b, lt);
            if (ea == null && eb != null) return 1;
            if (ea != null && eb == null) return -1;
            if (ea != null && !ea.equals(eb)) return ea.compareTo(eb);
            int pa = TaskItem.priorityRank(a.priority), pb = TaskItem.priorityRank(b.priority);
            if (pa != pb) return pa - pb;
            return Long.compare(a.createdAtMs, b.createdAtMs);
        });
        return v;
    }

    private static String listEffDate(TaskItem t, String logicToday) {
        // 跳过今天（v1.81.0）：被跳过的重复任务今天不算数，有效期算下一次
        // 出现（每日→明天、每周→下一个选中的星期），今天真正到期的排在它前面。
        if (t.isSkippedOn(logicToday) && t.isRecurring()) {
            String next = DayUtil.addDays(logicToday, 1);
            if (t.isDaily()) return next;
            String due = t.nextDueOnOrAfter(next);
            return due != null ? due : DayUtil.addDays(logicToday, 7);
        }
        if (t.isDaily()) return logicToday;
        if (t.isWeekly()) {
            if (t.isDueOn(logicToday)) return logicToday;
            return t.nextDueOnOrAfter(logicToday);
        }
        return t.deadline;
    }

    /** 一件任务在行页四组里的在场（buildRows 分组与页头统计共用，口径只此一份）。 */
    private boolean[] groupPresence(TaskItem t, String lt) {
        return ListGroups.presence(
                t.isRecurring() ? null : t.deadline,
                t.isDaily(),
                t.isWeekly() ? t.repeatWeekdays : null,
                t.isDoneToday(), t.isSkippedOn(lt), todayBlockIds.contains(t.id), lt);
    }

    /** 每轮 renderTable 刷新：逻辑今天＋今日日程块 id 集（只读本机 schedule，不写）。 */
    private void rebuildListMeta() {
        listLogicToday = Rollover.logicalToday(this);
        todayBlockIds.clear();
        todayBlockRange.clear();
        try {
            org.json.JSONObject sch = SyncManager.latestSchedule(this);
            // 凌晨换日缝（2026-12-28）：只认日期等于逻辑今天的日程——默认 0–4 点日历日已是
            // 新一天、逻辑日还是前一天，那份新一天的日程不算今天，排在里面的任务留在明天组
            if (sch == null || !listLogicToday.equals(sch.optString("date", ""))) return;
            org.json.JSONArray arr = sch.optJSONArray("blocks");
            if (arr == null) return;
            java.util.Map<String, Integer> bestByTask = new java.util.HashMap<>();
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String tid = o.optString("taskId", "");
                if (!tid.isEmpty()) todayBlockIds.add(tid);
                // 卡片时段（v2.4.0）：每件任务取当天最早一块的起止
                String s = o.optString("start", ""), e = o.optString("end", "");
                int sm = parseHhmm(s);
                if (tid.isEmpty() || sm < 0 || s.isEmpty() || e.isEmpty()) continue;
                Integer cur = bestByTask.get(tid);
                if (cur == null || sm < cur) {
                    bestByTask.put(tid, sm);
                    todayBlockRange.put(tid, s + "–" + e);
                }
            }
        } catch (Exception ignored) { }
    }

    /**
     * 「未排期」判定（v1.57.0）：未完成 ∧ 截止日＝逻辑今天 ∧ 非休息档 ∧ 非每日
     * 重复（每日重复的「截止」是虚拟的，挂标会天天误报，本版不挂）∧ 今日日程
     * 里没有以该 taskId 出现的时段块。行渲染时实时算，排进日程后随重画消失。
     */
    private boolean isUnscheduledToday(TaskItem t) {
        if (t.isDoneToday()) return false;
        if (t.isRecurring()) return false;
        if ("leisure".equals(t.priority)) return false;
        if (t.deadline == null || listLogicToday == null) return false;
        if (!t.deadline.equals(listLogicToday)) return false;
        return !todayBlockIds.contains(t.id);
    }

    private void buildHeader() {
        headerInner.removeAllViews();
        if (calOpen) { // 与行首 play 按钮列对齐的空位
            View pb = new View(this);
            pb.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
            headerInner.addView(pb);
        }
        View cb = new View(this);
        cb.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(38)));
        headerInner.addView(cb);
        for (ColDef c : visibleCols()) headerInner.addView(headerCellView(c));
        View gearSpacer = new View(this);
        gearSpacer.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(38)));
        headerInner.addView(gearSpacer);
    }

    private View headerCellView(final ColDef c) {
        FrameLayout cell = new FrameLayout(this);
        cell.setLayoutParams(new LinearLayout.LayoutParams(colPx(c), dp(38)));
        TextView lab = new TextView(this);
        lab.setText(colTitle(c.id));
        lab.setTextSize(12);
        lab.setTextColor(skinSub());
        lab.setLetterSpacing(0.08f);
        lab.setGravity(Gravity.CENTER_VERTICAL);
        lab.setPadding(dp(6), 0, dp(12), 0);
        lab.setSingleLine(true);
        cell.addView(lab, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        View line = new View(this);
        line.setBackgroundColor(skinLine());
        cell.addView(line, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 1, Gravity.BOTTOM));
        // 右缘拖拽区：按住横拖改本列宽度
        View handle = new View(this);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(dp(14),
                FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END);
        cell.addView(handle, hlp);
        handle.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragStartX = e.getRawX();
                    dragStartW = colPx(c);
                    dragCurW = dragStartW;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int nw = dragStartW + Math.round(e.getRawX() - dragStartX);
                    nw = Math.max(dp(44), Math.min(nw, dp(340)));
                    applyColWidth(c.id, nw);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    Ui.setColWidthDp(MainActivity.this, c.id,
                            Math.round(dragCurW / getResources().getDisplayMetrics().density));
                    return true;
                default:
                    return false;
            }
        });
        regCol(c.id, cell);
        return cell;
    }

    private View dateHeaderView(final Row r) {
        TextView h = new TextView(this);
        boolean open = expandedDays.contains(r.date);
        h.setText((open ? "▼ " : "▶ ") + r.date + (Strings.en()
                ? " · " + r.count + " done (tap to open)"
                : " · 完成 " + r.count + " 个（点开看那天做了什么）"));
        h.setTextSize(12.5f);
        h.setTextColor(skinSub());
        h.setLetterSpacing(0.06f);
        h.setPadding(dp(12), dp(14), dp(12), dp(6));
        h.setLayoutParams(new LinearLayout.LayoutParams(curTableW, LinearLayout.LayoutParams.WRAP_CONTENT));
        h.setOnClickListener(v -> {
            if (expandedDays.contains(r.date)) expandedDays.remove(r.date);
            else expandedDays.add(r.date);
            renderTable();
        });
        fullViews.add(h);
        return h;
    }

    private View historyRowView(final Row r) {
        TextView h = new TextView(this);
        h.setText("✓ " + r.t.title + (Strings.en()
                ? " (" + r.t.durationMinutes + " min)"
                : "（" + r.t.durationMinutes + " 分）"));
        h.setTextSize(14);
        h.setTextColor(skinSub());
        h.setPadding(dp(28), dp(8), dp(12), dp(8));
        h.setLayoutParams(new LinearLayout.LayoutParams(curTableW, LinearLayout.LayoutParams.WRAP_CONTENT));
        h.setOnClickListener(v -> dialogNote(r.t));
        fullViews.add(h);
        return h;
    }

    private String mmss(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private String hmOf(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return String.format(java.util.Locale.US, "%02d:%02d",
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    private String startCellText(TaskItem t) {
        long ms = t.nextStartMs();
        if (ms <= 0) return "—";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        String day = String.format(java.util.Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
        return day.equals(TaskItem.today()) ? hmOf(ms) : day.substring(5) + " " + hmOf(ms);
    }

    /** Deadline 格（v1.8.0）：只放日期/每日＋截止时刻；开始时间独立成列，不再拼 ▶ 尾巴。 */
    private String deadlineOnlyText(TaskItem t) {
        // 跳过标记（v1.81.0）：今天被「跳过今天」的任务，日期文字后带「（跳过）」
        String suffix = t.isSkippedOn(listLogicToday != null ? listLogicToday
                : Rollover.logicalToday(this)) ? Strings.skippedTag() : "";
        if (t.isDaily()) return Strings.dateDaily() + suffix;
        if (t.isWeekly()) return t.weeklyLabel() + suffix;
        if (t.deadline == null) return Strings.dateEmpty();
        return t.deadline.substring(5) + suffix + (t.deadlineTime == null ? "" : "\n" + t.deadlineTime);
    }

    private View taskRowView(final TaskItem t, final int group) {
        final boolean done = t.isDoneToday();
        final boolean isRunningThis = TimerState.isRunning(this) && t.id.equals(TimerState.taskId(this));
        final boolean isPausedThis = !TimerState.isRunning(this) && t.id.equals(TimerState.pausedTaskId(this));
        final boolean expanded = t.id.equals(expandedTaskId);

        LinearLayout rowRoot = new LinearLayout(this);
        rowRoot.setOrientation(LinearLayout.HORIZONTAL);
        rowRoot.setLayoutParams(new LinearLayout.LayoutParams(curTableW, LinearLayout.LayoutParams.WRAP_CONTENT));
        rowRoot.setBackground(cardBgInset(
                done ? Ui.doneBg(this) : isRunningThis ? Ui.runningBg(this) : skinCard(),
                isRunningThis ? Ui.accent(this) : skinLine()));
        rowRoot.setTag(t.id); // 日历点块时按 id 定位滚动（expandTaskFromCalendar）
        fullViews.add(rowRoot);
        View bar = new View(this);
        bar.setBackgroundColor(android.graphics.Color.TRANSPARENT); // v1.58.0：计时中改由卡片朱砂描边＋底色示意，此条仅占位保几何
        rowRoot.addView(bar, new LinearLayout.LayoutParams(dp(3), LinearLayout.LayoutParams.MATCH_PARENT));
        LinearLayout colV = new LinearLayout(this);
        colV.setOrientation(LinearLayout.VERTICAL);
        colV.setPadding(dp(6), 0, dp(6), 0); // 与卡片横向缩进对齐，内容落在卡内（表头已同步加同宽内边距）
        rowRoot.addView(colV, new LinearLayout.LayoutParams(curTableW - dp(3),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        row.setOnLongClickListener(v -> { dialogRowMenu(t); return true; });
        colV.addView(row);

        // 分屏形态专属（v1.18.0）：行首 play 按钮——点一下直接开始/暂停这个任务，
        // 不必展开、不必回主页；走的还是 onPlay（与展开区主 chip 同一路径、同一切换语义）。
        // 给 AI 做的任务不画 play 钮（v1.74.0：不可计时）；正在计时的任务若被改成
        // AI 仍要能暂停，那种边角保留按钮（isRunningThis/isPausedThis 时照画）。
        TextView playBtn = null;
        if (calOpen && (!t.isAi() || isRunningThis || isPausedThis)) {
            playBtn = new TextView(this);
            playBtn.setText(isRunningThis ? "⏸" : "▶");
            playBtn.setTextSize(14);
            playBtn.setGravity(Gravity.CENTER);
            boolean playActive = isRunningThis || isPausedThis;
            playBtn.setTextColor(playActive ? android.graphics.Color.WHITE : Ui.sub(this));
            android.graphics.drawable.GradientDrawable pbg = new android.graphics.drawable.GradientDrawable();
            pbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            if (playActive) pbg.setColor(Ui.accent(this));
            else pbg.setStroke(dp(1), Ui.sub(this));
            playBtn.setBackground(pbg);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(34), dp(34));
            plp.setMargins(dp(2), 0, dp(2), 0);
            playBtn.setLayoutParams(plp);
            final TextView pb = playBtn;
            pb.setOnClickListener(v -> onPlay(t));
            row.addView(playBtn);
        }

        CheckBox doneBox = new CheckBox(this);
        doneBox.setChecked(done);
        doneBox.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(44)));
        doneBox.setOnClickListener(v -> {
            boolean nowDone = doneBox.isChecked();
            if (nowDone) { t.markDone(); StartBaseline.markCompleted(this, t.id); AvatarState.taskCompleted(); }
            else { t.markUndone(); StartBaseline.clearCompleted(this, t.id); }
            store.save();
            SbSync.pushDoneAsync(this, t.id); // 完成状态立刻定向写上云并回读确认（v1.14.0 防弹回）
            adapter.notifyDataSetChanged();
            refreshStatus();
            if (nowDone) fireGuardAfterManualDone();
        });
        row.addView(doneBox);

        for (ColDef c : visibleCols()) row.addView(cellView(c, t, done, isRunningThis, isPausedThis, expanded));

        View line = new View(this);
        line.setBackgroundColor(android.graphics.Color.TRANSPARENT); // v1.58.0：分隔改由卡片边线承担
        colV.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));

        if (expanded) colV.addView(expansionView(t, done, isRunningThis, isPausedThis, group));
        // 分屏拖拽（v1.18.0）：未完成、且未排进今日计划的行可横拖进右侧日历。
        // 观察式监听只旁观手势、不接管行内点击/勾选/长按（见 RowDragObserver）。
        // 给 AI 做的任务不拖（v1.74.0：拖进日历＝排进日程，与不进排程口径冲突）。
        if (calOpen && calendarPanel != null && !done && !t.isAi() && !splitScheduled.containsKey(t.id)) {
            RowDragObserver obs = new RowDragObserver(t, rowRoot);
            attachDragObserver(row, obs, playBtn);
        }
        return rowRoot;
    }

    private View cellView(final ColDef c, final TaskItem t, boolean done,
                          boolean isRunningThis, boolean isPausedThis, boolean expanded) {
        TextView v = new TextView(this);
        v.setTextSize(13);
        v.setTextColor(Ui.text(this));
        v.setPadding(dp(6), 0, dp(2), 0);
        v.setLayoutParams(new LinearLayout.LayoutParams(colPx(c), LinearLayout.LayoutParams.WRAP_CONTENT));
        switch (c.id) {
            case "task": {
                // 任务格：名字（点它展开/收起）＋右侧小箭头；外层 FrameLayout 承接列宽注册
                FrameLayout cell = new FrameLayout(this);
                cell.setLayoutParams(new LinearLayout.LayoutParams(colPx(c),
                        LinearLayout.LayoutParams.WRAP_CONTENT));
                v.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                String titleText = t.title
                        + (isPausedThis ? Strings.pausedTag() : "");
                Integer plannedMin = (calOpen && !done) ? splitScheduled.get(t.id) : null;
                boolean rolledMark = Rollover.isRolled(this, t.id);
                if (plannedMin != null || rolledMark) {
                    SpannableStringBuilder sb = new SpannableStringBuilder(titleText);
                    if (plannedMin != null) {
                        // 分屏形态「已排 HH:mm」小标记（v1.18.0）：点缀色、小一号，接在标题后
                        int s0 = sb.length();
                        sb.append("  ·  ").append(Strings.calPlannedChip(hhmmOfMin(plannedMin)));
                        sb.setSpan(new ForegroundColorSpan(Ui.accent(this)), s0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        sb.setSpan(new RelativeSizeSpan(0.82f), s0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    if (rolledMark) {
                        // 昨日滚入标记（v1.23.0）：小小的「昨」字，次级色、低调，当天有效
                        int s0 = sb.length();
                        sb.append("  ").append(Strings.en() ? "yday" : "昨");
                        sb.setSpan(new ForegroundColorSpan(Ui.sub(this)), s0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        sb.setSpan(new RelativeSizeSpan(0.78f), s0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    v.setText(sb);
                } else {
                    v.setText(done ? titleText + " ✓" : titleText);
                }
                v.setTextSize(15);
                v.setTypeface(android.graphics.Typeface.SERIF,
                        isRunningThis ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
                // 任务名行内至多两行（v1.22.0）：太长先换行到第二行，两行还放不下才省略号；
                // 展开这一行时完整显示、不截断——认任务靠第一眼，展开就是要看全。
                if (expanded) {
                    v.setMaxLines(Integer.MAX_VALUE);
                    v.setEllipsize(null);
                } else {
                    v.setMaxLines(2);
                    v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                }
                v.setPadding(dp(21), 0, dp(16), 0);
                v.setTextColor(done ? skinSub() : Ui.text(this));
                if (isRunningThis) v.setTypeface(v.getTypeface(), android.graphics.Typeface.BOLD);
                if (done) v.setPaintFlags(v.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                v.setOnClickListener(x -> {
                    expandedTaskId = expanded ? null : t.id;
                    renderTable();
                });
                // 标题与关联小字（v1.71.0，F4）竖排进内层：小字读知页本地缓存，
                // 有关联才画、没有就整行不出现、绝不等数据阻塞列表渲染；只显示不可点
                LinearLayout cellInner = new LinearLayout(this);
                cellInner.setOrientation(LinearLayout.VERTICAL);
                cellInner.setLayoutParams(new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
                cellInner.addView(v);
                String linkLine = ZhiPage.taskLinkLine(this, t.id);
                if (linkLine != null) {
                    TextView lv = new TextView(this);
                    lv.setText(linkLine);
                    lv.setTextSize(11);
                    lv.setTextColor(Ui.sub(this));
                    lv.setMaxLines(1);
                    lv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    lv.setPadding(dp(21), dp(1), dp(16), 0);
                    cellInner.addView(lv);
                }
                if (t.isAi()) {
                    // 给 AI 做的标记（v1.74.0，F3）：朱砂「AI」＋状态小字，与关联
                    // 小字同位同法（只显示、不可点，整行点击仍是展开）
                    String st = TaskItem.aiStateLabel(t.aiState, Strings.en());
                    TextView av = new TextView(this);
                    av.setText(st == null ? "AI" : "AI · " + st);
                    av.setTextSize(11);
                    av.setTextColor(Ui.accent(this));
                    av.setMaxLines(1);
                    av.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    av.setPadding(dp(21), dp(1), dp(16), 0);
                    cellInner.addView(av);
                }
                cell.addView(cellInner);
                cell.addView(prioDot(t.priority)); // v1.58.0：优先级圆点（替代原 ★ 前缀，四档全标）
                TextView chev = new TextView(this);
                chev.setText("›");
                chev.setTextSize(15);
                chev.setTextColor(Ui.sub(this));
                chev.setGravity(Gravity.CENTER);
                if (expanded) chev.setRotation(90);
                FrameLayout.LayoutParams chlp = new FrameLayout.LayoutParams(dp(16), dp(24),
                        Gravity.END | Gravity.CENTER_VERTICAL);
                cell.addView(chev, chlp);
                regCol(c.id, cell);
                return cell;
            }
            case "start":
                v.setText(startCellText(t));
                v.setTextColor(t.nextStartMs() > 0 ? Ui.link(this) : Ui.sub(this));
                v.setOnClickListener(x -> dialogDeadline(t));
                break;
            case "used": {
                // 每日重复任务「已用」只算今天，与「剩余」列的 todayMsForTask 同口径（v1.65.0）；
                // 非每日任务保持全历史累计
                int usedMin = (int) ((t.isRecurring()
                        ? SessionLog.todayMsForTask(this, t.id)
                        : SessionLog.totalMsForTask(this, t.id)) / 60000);
                v.setText(Strings.fmtMin(usedMin));
                v.setOnClickListener(x -> dialogDuration(t));
                break;
            }
            case "left":
                if (isRunningThis) {
                    v.setText(mmss(Math.max(0, TimerState.endAt(this) - System.currentTimeMillis())));
                    v.setTextColor(Ui.accent(this));
                    v.setTypeface(v.getTypeface(), android.graphics.Typeface.BOLD);
                    liveLeftView = v;
                } else if (isPausedThis) {
                    v.setText(mmss(TimerState.pausedRemainMs(this)));
                    v.setTextColor(Ui.accent(this));
                } else if (done) {
                    v.setText("—");
                    v.setTextColor(Ui.sub(this));
                } else {
                    int usedToday = (int) (SessionLog.todayMsForTask(this, t.id) / 60000);
                    v.setText(Strings.fmtMin(Math.max(0, t.durationMinutes - usedToday)));
                }
                break;
            case "dur":
                v.setText(Strings.fmtDur(t.durationMinutes)
                        + (t.actualMinutes > 0 ? "\n" + (Strings.en() ? "act " : "实") + t.actualMinutes : ""));
                v.setTextColor(Ui.link(this));
                v.setOnClickListener(x -> dialogDuration(t));
                break;
            case "dl": {
                String dlText = deadlineOnlyText(t);
                if (isUnscheduledToday(t)) {
                    // 「未排期」小标（v1.57.0）：接在日期下一行，朱砂色、小一号，不抢任务名层级
                    SpannableStringBuilder sb = new SpannableStringBuilder(dlText);
                    int s0 = sb.length();
                    sb.append("\n").append(Strings.en() ? "unscheduled" : "未排期");
                    sb.setSpan(new ForegroundColorSpan(Ui.accent(this)), s0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new RelativeSizeSpan(0.85f), s0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    v.setText(sb);
                } else {
                    v.setText(dlText);
                }
                v.setTextColor(t.deadline == null && !t.isRecurring() ? Ui.sub(this) : Ui.link(this));
                v.setOnClickListener(x -> dialogDeadline(t));
                break;
            }
            case "pri":
                if ("must".equals(t.priority)) {
                    v.setText(Strings.priMust());
                    v.setTextColor(Ui.accent(this));
                } else if ("important".equals(t.priority)) {
                    v.setText(Strings.priImportant());
                    v.setTextColor(Ui.text(this));
                } else if ("secondary".equals(t.priority)) {
                    v.setText(Strings.priSecondary());
                    v.setTextColor(Ui.sub(this));
                } else if ("leisure".equals(t.priority)) {
                    v.setText(Strings.priLeisure());
                    v.setTextColor(Ui.sub(this));
                } else {
                    v.setText("—");
                    v.setTextColor(Ui.sub(this));
                }
                v.setOnClickListener(x -> dialogTitle(t));
                break;
            case "sc":
                v.setText(t.scenarios.isEmpty() ? Strings.scenariosEmpty() : String.join("、", t.scenarios));
                v.setTextColor(t.scenarios.isEmpty() ? Ui.sub(this) : Ui.link(this));
                v.setOnClickListener(x -> dialogScenarios(t));
                break;
            default:
                break;
        }
        regCol(c.id, v);
        return v;
    }

    /** 展开面板（手风琴）：笔记＋元信息＋操作 chips，全部接现有真实入口。 */
    private View expansionView(final TaskItem t, boolean done,
                               final boolean isRunningThis, boolean isPausedThis, final int group) {
        LinearLayout exp = new LinearLayout(this);
        exp.setOrientation(LinearLayout.VERTICAL);
        exp.setBackgroundColor(Ui.muted(this));
        exp.setPadding(dp(42), dp(10), dp(14), dp(12));
        boolean hasNote = t.note != null && !t.note.trim().isEmpty();
        TextView note = new TextView(this);
        note.setText(hasNote ? t.note : Strings.noNote());
        note.setTextSize(13);
        note.setTextColor(hasNote ? Ui.text(this) : Ui.sub(this));
        note.setOnClickListener(v -> dialogNote(t));
        exp.addView(note);

        // 主原则（v1.75.0，F2）：展开时看得见这件任务最贴切的那条原则——
        // 名＋一句话版，多条时「等 N 条」带过；无原则关联整行不出现。
        // 数据走知页本地缓存，只读不阻塞渲染。
        String mpLine = mainPrincipleText(t.id);
        if (mpLine != null) {
            TextView mp = new TextView(this);
            mp.setText(mpLine);
            mp.setTextSize(13);
            mp.setTextColor(Ui.text(this));
            mp.setPadding(0, dp(7), 0, 0);
            exp.addView(mp);
        }

        // 每日重复任务：已用与段数都只算今天（v1.65.0，todayCountForTask 内部已含
        // 「打开段是今天开的」那一段，与 todayMsForTask 同口径，不再另加）；
        // 非每日任务保持全历史累计＋打开段 +1
        boolean recurring = t.isRecurring();
        int usedMin = (int) ((recurring ? SessionLog.todayMsForTask(this, t.id)
                : SessionLog.totalMsForTask(this, t.id)) / 60000);
        int segs = recurring ? SessionLog.todayCountForTask(this, t.id)
                : SessionLog.countForTask(this, t.id)
                + (t.id.equals(SessionLog.openTaskId(this)) ? 1 : 0);
        String startPart = t.nextStartMs() > 0
                ? Strings.metaStart(startCellText(t)) : Strings.metaNotStarted();
        String alarmPart = "";
        if (t.alarmMs() > 0) alarmPart += " · ⏰ " + t.alarmAt.substring(5).replace('T', ' ');
        if (t.alarmOnTimerEnd) {
            alarmPart += " · " + (Strings.en() ? "Rings at end" : "结束响铃");
        }
        TextView meta = new TextView(this);
        meta.setText(startPart + " · " + Strings.metaUsed(usedMin, segs)
                + " · " + Strings.metaFocus(focusCellText(t).toString()) + alarmPart);
        meta.setTextSize(12);
        meta.setTextColor(Ui.sub(this));
        meta.setPadding(0, dp(6), 0, 0);
        exp.addView(meta);

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(10), 0, 0);
        String primary = isRunningThis ? Strings.chipPause()
                : isPausedThis ? Strings.chipResume() : Strings.chipStart();
        if (t.isAi() && !isRunningThis && !isPausedThis) {
            // 给 AI 做的任务不可开始计时（v1.74.0）：展开区主钮换成状态钮，点它只提示
            chips.addView(chip("AI", true, v -> toast(Strings.en()
                    ? "This task is for the AI to do" : "这是给 AI 做的任务")));
        } else {
            chips.addView(chip(primary, true, v -> onPlay(t)));
        }
        chips.addView(chip(Strings.chipEdit(), false, v -> TaskEditSheet.showEdit(this, store, t,
                taskEditHost())));
        chips.addView(chip(Strings.chipAlarm(), false, v -> dialogAlarm(t)));
        if (isRunningThis && ExtendFlow.canExtendNow(this, t)) {
            // +15 走加时全流程（issue #24，原动机门）：全屏宿主里过门＋下一步＋查额度
            chips.addView(chip(Strings.chipPlus15(), false, v ->
                    MotiveGate.launchExtend(MainActivity.this, 15 * 60)));
        }
        chips.addView(chip(done ? Strings.chipUndone() : Strings.chipDone(), false, v -> {
            if (done) { t.markUndone(); StartBaseline.clearCompleted(MainActivity.this, t.id); }
            else { t.markDone(); StartBaseline.markCompleted(MainActivity.this, t.id); AvatarState.taskCompleted(); }
            store.save();
            SbSync.pushDoneAsync(this, t.id);
            expandedTaskId = null;
            adapter.notifyDataSetChanged();
            refreshStatus();
            if (!done) fireGuardAfterManualDone();
        }));
        // 「跳过」chip（issue #30）：与卡片第二排同口径——只在今天组、未计时
        // 未完成未跳过时出现；普通 chip 样式只把字改朱砂红，走同一条跳过路径
        if (ListGroups.skipButtonVisible(group, isRunningThis, isPausedThis, done,
                t.isSkippedOn(listLogicToday != null ? listLogicToday
                        : Rollover.logicalToday(this)))) {
            TextView skipChip = chip(Strings.actSkipBtn(), false, v -> skipTaskFromList(t));
            skipChip.setTextColor(Ui.accent(this));
            chips.addView(skipChip);
        }
        exp.addView(chips);

        // 子任务区（v1.11.0）：与大号悬浮窗共用同一面板组件
        View line2 = new View(this);
        line2.setBackgroundColor(Ui.line(this));
        LinearLayout.LayoutParams l2lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        l2lp.setMargins(0, dp(12), 0, dp(8));
        line2.setLayoutParams(l2lp);
        exp.addView(line2);
        SubtaskPanel panel = new SubtaskPanel(this, false, false);
        panel.bind(t, subtaskHost);
        exp.addView(panel);
        return exp;
    }

    /** 子任务面板宿主（主页）：落盘走 store，编辑走对话框。 */
    private final SubtaskPanel.Host subtaskHost = new SubtaskPanel.Host() {
        @Override public void onSubtasksEdited(TaskItem t) {
            store.save();
            adapter.notifyDataSetChanged();
            refreshStatus();
        }
        @Override public void requestEditSubtask(TaskItem t, int index) {
            dialogSubtask(t, index);
        }
        @Override public int runningIndex(TaskItem t) {
            if (TimerState.isRunning(MainActivity.this)
                    && t.id.equals(TimerState.taskId(MainActivity.this))
                    && TimerState.subActive(MainActivity.this)) {
                return TimerState.subIndex(MainActivity.this);
            }
            return -1;
        }
        @Override public String runningRemainText(TaskItem t) {
            return mmss(Math.max(0, TimerState.subEndAt(MainActivity.this) - System.currentTimeMillis()));
        }
        @Override public String headerRightText(TaskItem t) {
            int ri = runningIndex(t);
            if (ri >= 0) {
                return Strings.subProgress(ri + 1, TimerState.subCount(MainActivity.this),
                        TimerState.subTitle(MainActivity.this));
            }
            if (t.hasSubtasks()) return Strings.subTotalNote(t.subtasksTotalMinutes());
            return null;
        }
    };

    /** 子任务编辑（新增 index=-1 / 改名改分钟 / 删除带二次确认）。 */
    private void dialogSubtask(final TaskItem t, final int index) {
        final Subtask cur = index >= 0 && index < t.subtasks.size() ? t.subtasks.get(index) : null;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        final EditText nameIn = new EditText(this);
        nameIn.setHint(Strings.subNameHint());
        if (cur != null) nameIn.setText(cur.title);
        box.addView(nameIn);
        final EditText minIn = new EditText(this);
        minIn.setHint(Strings.subMinutesHint());
        minIn.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        minIn.setText(cur != null ? String.valueOf(cur.minutes) : "5");
        box.addView(minIn);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(cur == null ? Strings.subEditNew() : Strings.subEditTitle())
                .setView(box)
                .setPositiveButton(Strings.subSave(), (d, w) -> {
                    TaskItem task = freshCopyOf(t);
                    String name = nameIn.getText().toString().trim();
                    if (name.isEmpty()) name = Strings.subtasksTitle() + (task.subtasks.size() + 1);
                    int mins = 5;
                    try {
                        mins = Integer.parseInt(minIn.getText().toString().trim());
                    } catch (NumberFormatException ignored) { }
                    if (mins <= 0) mins = 5;
                    if (cur == null) {
                        task.subtasks.add(Subtask.create(name, mins));
                    } else {
                        Subtask s = null;
                        for (Subtask x : task.subtasks) if (x.id.equals(cur.id)) s = x;
                        if (s == null) return;
                        s.title = name;
                        s.minutes = mins;
                    }
                    task.syncDurationFromSubtasks();
                    task.touch();
                    store.save();
                    adapter.notifyDataSetChanged();
                    refreshStatus();
                })
                .setNegativeButton(Strings.btnCancel(), null);
        if (cur != null) {
            b.setNeutralButton(Strings.subDelete(), (d, w) -> {
                new AlertDialog.Builder(this)
                        .setMessage(Strings.subDeleteConfirm())
                        .setPositiveButton(Strings.subDelete(), (d2, w2) -> {
                            TaskItem task = freshCopyOf(t);
                            for (int i = 0; i < task.subtasks.size(); i++) {
                                if (task.subtasks.get(i).id.equals(cur.id)) {
                                    task.subtasks.remove(i);
                                    break;
                                }
                            }
                            task.syncDurationFromSubtasks();
                            task.touch();
                            store.save();
                            adapter.notifyDataSetChanged();
                            refreshStatus();
                        })
                        .setNegativeButton(Strings.btnCancel(), null)
                        .show();
            });
        }
        b.show();
    }

    /** 「做任务的人」筛选 chip 选中态重画（与 chip() 的 filled/outline 样式一致）。 */
    private void paintAsgFilter() {
        for (int i = 0; i < asgFilterChips.length; i++) {
            TextView c = asgFilterChips[i];
            if (c == null) continue;
            boolean on = i == assigneeFilter;
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(dp(17));
            if (on) {
                g.setColor(Ui.accent(this));
                c.setTextColor(Ui.onAccent(this));
            } else {
                g.setColor(Ui.surface(this));
                g.setStroke(1, Ui.line(this));
                c.setTextColor(Ui.text(this));
            }
            c.setBackground(g);
        }
    }

    /** 卡片/列表/便签切换 chips 的选中态重画（与 paintAsgFilter 同款）。 */
    private void paintActModeChips() {
        for (int i = 0; i < actModeChips.length; i++) {
            TextView c = actModeChips[i];
            if (c == null) continue;
            boolean on = actViewMode == i;
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setCornerRadius(dp(17));
            if (on) {
                g.setColor(Ui.accent(this));
                c.setTextColor(Ui.onAccent(this));
            } else {
                g.setColor(Ui.surface(this));
                g.setStroke(1, Ui.line(this));
                c.setTextColor(Ui.text(this));
            }
            c.setBackground(g);
        }
    }

    /** 筛选口径（F4）：全部=都看；我本人=只 self；我的 AI=只 ai。 */
    private boolean assigneeFilterMatch(TaskItem t) {
        if (assigneeFilter == 1) return !t.isAi();
        if (assigneeFilter == 2) return t.isAi();
        return true;
    }

    private TextView chip(String label, boolean filled, View.OnClickListener cl) {
        return chip(label, filled, cl, false);
    }

    /** 卡片视图专用 chip（issue #29 压扁口径）：字号不变，只砍纵向 padding
     * 与圆角，整体明显变扁；列表/便签与顶部筛选行仍走普通 chip 不变。 */
    private TextView cardChip(String label, boolean filled, View.OnClickListener cl) {
        return chip(label, filled, cl, true);
    }

    /** 顶部筛选/视图 chip 行的密度（issue #29 压扁口径只限卡片视图）：这行
     * chip 是三视图共用的同一批控件、同一时刻只显示一个视图，故按当前视图
     * 模式改纵向 padding——卡片模式压扁（7→2dp），列表/便签恢复原样。圆角
     * 在背景 drawable 里、不随模式变，本项只动高度。 */
    private void applyTopChipsFlat() {
        boolean flat = actViewMode == 0;
        int v = flat ? dp(2) : dp(7);
        int hPad = flat ? dp(12) : dp(14);
        for (TextView c : asgFilterChips) if (c != null) c.setPadding(hPad, v, hPad, v);
        for (TextView c : actModeChips) if (c != null) c.setPadding(hPad, v, hPad, v);
    }

    private TextView chip(String label, boolean filled, View.OnClickListener cl, boolean compact) {
        TextView c = new TextView(this);
        c.setText(label);
        c.setTextSize(13);
        c.setGravity(Gravity.CENTER);
        if (compact) c.setPadding(dp(12), dp(2), dp(12), dp(2));
        else c.setPadding(dp(14), dp(7), dp(14), dp(7));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(dp(compact ? 10 : 17));
        if (filled) {
            g.setColor(Ui.accent(this));
            c.setTextColor(Ui.onAccent(this));
        } else {
            g.setColor(Ui.surface(this));
            g.setStroke(1, Ui.line(this));
            c.setTextColor(Ui.text(this));
        }
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(8), 0);
        c.setLayoutParams(lp);
        c.setOnClickListener(cl);
        return c;
    }

    /** 闹钟设置（v1.9.0）：闹钟时间（到点响铃、与计时无关）＋计时结束时响铃开关。 */
    private void dialogAlarm(final TaskItem t) {
        boolean en = Strings.en();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        // 闹钟时间（可选）：打开选择器时默认带入该任务的开始时间 nextStartAt
        final String[] alarmHolder = {t.alarmAt};
        final Button alarmBtn = new Button(this);
        final Runnable refreshAlarmBtn = () -> alarmBtn.setText(
                alarmHolder[0] == null
                        ? Strings.alarmTimeLabel() + "：" + Strings.alarmNotSet()
                        : Strings.alarmTimeLabel() + "：" + alarmHolder[0].replace('T', ' '));
        refreshAlarmBtn.run();
        alarmBtn.setOnClickListener(v -> {
            final String init = alarmHolder[0] != null ? alarmHolder[0] : t.nextStartAt;
            Calendar ac = Calendar.getInstance();
            if (init != null && init.length() >= 10) {
                try {
                    String[] dp2 = init.substring(0, 10).split("-");
                    ac.set(Integer.parseInt(dp2[0]), Integer.parseInt(dp2[1]) - 1,
                            Integer.parseInt(dp2[2]));
                } catch (Exception ignored) { }
            }
            new android.app.DatePickerDialog(this, (dv, y, mo, da) -> {
                int ah = 7, am2 = 0;
                if (init != null && init.length() >= 16) {
                    try {
                        String[] tp2 = init.substring(11, 16).split(":");
                        ah = Integer.parseInt(tp2[0]);
                        am2 = Integer.parseInt(tp2[1]);
                    } catch (Exception ignored) { }
                }
                android.app.TimePickerDialog atp = new android.app.TimePickerDialog(this,
                        (tv, h3, m3) -> {
                            alarmHolder[0] = String.format("%04d-%02d-%02dT%02d:%02d",
                                    y, mo + 1, da, h3, m3);
                            refreshAlarmBtn.run();
                        }, ah, am2, true);
                atp.setButton(android.content.DialogInterface.BUTTON_NEUTRAL,
                        en ? "Clear" : "清除时间",
                        (d3, w3) -> { alarmHolder[0] = null; refreshAlarmBtn.run(); });
                atp.show();
            }, ac.get(Calendar.YEAR), ac.get(Calendar.MONTH),
                    ac.get(Calendar.DAY_OF_MONTH)).show();
        });
        box.addView(alarmBtn);
        final CheckBox endBox = new CheckBox(this);
        endBox.setText(Strings.alarmRingOnEnd());
        endBox.setChecked(t.alarmOnTimerEnd);
        box.addView(endBox);
        new AlertDialog.Builder(this)
                .setTitle(Strings.alarmTitle())
                .setView(box)
                .setPositiveButton(en ? "Save" : "保存", (d, w) -> {
                    TaskItem cur = freshCopyOf(t);
                    cur.alarmAt = alarmHolder[0];
                    cur.alarmOnTimerEnd = endBox.isChecked();
                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                    AlarmScheduler.rescheduleAll(this, store);
                })
                .setNegativeButton(en ? "Cancel" : "取消", null)
                .show();
    }

    /** 兼容旧调用点：所有 adapter.notifyDataSetChanged() 仍走整表重画（语义不变）。 */
    private class TaskAdapter {
        void notifyDataSetChanged() { renderTable(); }
    }

    private String focusCellText(TaskItem t) {
        if (t.noGuard) return Strings.focusCellNoGuard(); // 免监测优先于专注规则（issue #27）
        if ("block".equals(t.focusMode)) {
            return t.blockedApps.isEmpty() ? "禁（未选）"
                    : "禁:" + AppLister.labelOf(this, t.blockedApps.get(0)) + (t.blockedApps.size() > 1 ? "+" + (t.blockedApps.size() - 1) : "");
        }
        if ("allow".equals(t.focusMode)) {
            return t.allowedApps.isEmpty() ? "仅（未选）"
                    : "仅:" + AppLister.labelOf(this, t.allowedApps.get(0)) + (t.allowedApps.size() > 1 ? "+" + (t.allowedApps.size() - 1) : "");
        }
        return (t.focusRule == null || t.focusRule.isEmpty()) ? "＋专注" : "规则";
    }

    /** 衔接守卫（v1.10.0）：手动把任务标记完成之后，约 1.5 秒后若仍空档则全屏问「下一个任务」。 */
    private void fireGuardAfterManualDone() {
        new Handler(Looper.getMainLooper()).postDelayed(() -> IdleGuard.fireNow(this), 1500);
    }

    private void onPlay(final TaskItem t) {
        if (TimerState.isRunning(this)) {
            String runningId = TimerState.taskId(this);
            if (t.id.equals(runningId)) {
                // 暂停必须带时长＋目的——先过暂停卡，确认才真正暂停
                PauseFlow.ask(this, t.title, ch -> {
                    TimerService.pauseWithReminder(this, ch.delayMs, ch.reason, ch.emoji, ch.silent);
                    toast("已暂停：「" + t.title + "」，到点会提醒你回来");
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        adapter.notifyDataSetChanged();
                        refreshStatus();
                    }, 350);
                });
                return;
            }
            // 直接切换（v1.16.1 用户定案）：切换≠暂停。点另一个任务的开始就立即切过去——
            // 原任务在 TimerService.ACTION_START 里直接停表（SessionLog.open 先把它的分段
            // 以当前时刻关段落盘、已用不丢），不进暂停态：无 p_reason、无暂停倒计时、
            // 无叫回；之后随时点它的开始接着计。中间不许有任何对话框/暂停卡。
            // 暂停槽里若还有别的任务在暂停，也原样不动（旧实现会把它覆盖掉）。
            startTaskTimer(t);
            return;
        }
        if (t.id.equals(TimerState.pausedTaskId(this))) {
            int total = TimerState.pausedTotalSec(this);
            if (total <= 0) total = Math.max(1, t.durationMinutes) * 60;
            int remain = (int) Math.max(1, TimerState.pausedRemainMs(this) / 1000);
            TimerService.resumeTimer(this, total, remain, t.id, t.title);
            toast("继续计时：" + t.title + "（剩余约 " + (remain / 60) + " 分 " + (remain % 60) + " 秒）");
            adapter.notifyDataSetChanged();
            refreshStatus();
            return;
        }
        startTaskTimer(t);
    }

    /** 重置：把这个任务的计时清零，从完整时长重新开始（长按 ▶ 弹出）。
     *  若别的任务正在计时，这就是一次直接切换＋重置（v1.16.1 定案，同 onPlay）：
     *  原任务直接停表落盘，不经暂停卡。 */
    private void resetTask(final TaskItem t) {
        StartBaseline.markReset(this, t.id); // 重置＝抵扣基数清零（v1.21.1），必须在起表前打戳
        if (startTaskTimer(t)) toast("已重置，从 0 重新开始：" + t.title);
    }

    /** 开始计时的总闸（onPlay 的开始/切换、立刻开始、重置都汇到这里）。
     *  给 AI 做的任务在这里拦下（v1.74.0）：只提示一句、不进计时，返回 false。 */
    private boolean startTaskTimer(TaskItem t) {
        if (t.isAi()) {
            toast(Strings.en() ? "This task is for the AI to do" : "这是给 AI 做的任务");
            return false;
        }
        // v1.26.0：截图只走无障碍通道，开始计时不再请求任何录屏授权，直接开表；
        // 无障碍没就绪时守卫本次静默不采样（分流在 TimerService→无障碍服务入口）
        doStartTaskTimer(t);
        return true;
    }

    private void doStartTaskTimer(TaskItem t) {
        // 今天已计过时按剩余接着倒数（v1.21.1，抵扣收口在 TimerService.startTimerSmart，
        // 它自己弹「继续计时」提示）；没抵扣才走全新开始
        if (!TimerService.startTimerSmart(this, t)) {
            TimerService.startTimer(this, Math.max(1, t.durationMinutes) * 60, t.id, t.title);
            toast("开始计时：" + t.title + "（" + t.durationMinutes + " 分钟）");
        }
        adapter.notifyDataSetChanged();
    }

    /** 编辑页「立刻开始」的开始分发（v1.28.0 feature 8）：与 onPlay 的开始语义一致，
     *  只去掉暂停分支——正在计时的就是它＝已经开始了，不重启也不弹暂停卡；
     *  暂停中的就是它＝按剩余继续（同 onPlay 的继续分支）；其余走 startTaskTimer
     *  （直接切换/全新开始同 ▶）。调用前宿主已按 onSaved 口径刷新过界面。 */
    /** 任务编辑层宿主（行内「编辑」与知页任务关联行共用同一套：保存刷新、
     *  立刻开始走 startTaskNow、专注规则/重置计时走既有对话框）。 */
    private TaskEditSheet.Host taskEditHost() {
        return new TaskEditSheet.Host() {
            @Override public void onSaved(TaskItem saved, boolean created) {
                adapter.notifyDataSetChanged();
                refreshStatus();
            }
            @Override public void onStartNow(TaskItem saved, boolean created) {
                adapter.notifyDataSetChanged();
                refreshStatus();
                startTaskNow(saved);
            }
            @Override public void onFocusRule(TaskItem task) { dialogFocus(task); }
            @Override public void onResetTimer(TaskItem task) { resetTask(task); }
        };
    }

    /** 知页人名/原则的任务关联行点开任务（v1.71.0，F3）：与行内编辑同一个编辑层、同宿主。 */
    public void openTaskEditorFromZhi(TaskItem t) {
        TaskEditSheet.showEdit(this, store, t, taskEditHost());
    }

    /** 合一页动机比例节标题跳知页原则（v1.72.0，F3）：先切到知页签（switchTab 内
     *  会建 zhiPage 并刷新），再让知页打开这条原则的编辑页。 */
    public void openZhiPrinciple(String principleId) {
        switchTab(TAB_ZHI);
        if (zhiPage != null) zhiPage.openPrincipleById(principleId);
    }

    /** 今天页日记卡跳知页察组（v1.85.0）：与 openZhiPrinciple 同款两段式——
     *  先切知页签，再让知页打开这天的日记详情（察组同一编辑入口）。 */
    public void openZhiDiary(String date) {
        switchTab(TAB_ZHI);
        if (zhiPage != null) zhiPage.openDiaryExternal(date);
    }

    /** 今天页 AI 建议任务小卡的开始钮（v1.85.0）：与行页开始走同一条路径
     *  （startTaskNow：计时中切换／暂停中续跑／否则新开）。 */
    public void startTaskFromToday(TaskItem t) {
        startTaskNow(t);
    }

    private void startTaskNow(TaskItem t) {
        if (TimerState.isRunning(this)) {
            if (t.id.equals(TimerState.taskId(this))) return;
            startTaskTimer(t);
            return;
        }
        if (t.id.equals(TimerState.pausedTaskId(this))) {
            int total = TimerState.pausedTotalSec(this);
            if (total <= 0) total = Math.max(1, t.durationMinutes) * 60;
            int remain = (int) Math.max(1, TimerState.pausedRemainMs(this) / 1000);
            TimerService.resumeTimer(this, total, remain, t.id, t.title);
            toast("继续计时：" + t.title + "（剩余约 " + (remain / 60) + " 分 " + (remain % 60) + " 秒）");
            adapter.notifyDataSetChanged();
            refreshStatus();
            return;
        }
        startTaskTimer(t);
    }

    // ---------------- 编辑框复制（v1.6.1 建，v2.19.0 改口径） ----------------
    /** 只复制编辑框里的现行文字本身（ChatCopyText 钉住的口径）：v2.19.0 前
     *  这里复制的是整份任务信息，用户 2026-11-20 点名只要框里的内容、
     *  2026-12-04 再次亲定，故改掉；要整份任务信息另有 AI 按钮那条路。 */
    private void copyEditBoxText(final EditText input) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("知行",
                ChatCopyText.forEditBox(input.getText().toString())));
        toast("已复制");
    }

    /** 给整段内容编辑框套一层 FrameLayout：右上方常驻一个「复制」按钮（v1.6.1），
     *  叠在编辑区右上角、不随文字滚动消失；编辑框右侧留位，长文字换行不钻到按钮底下。
     *  复制内容＝编辑框现行文字本身（v2.19.0），kind 只留作调用点标识。 */
    private FrameLayout wrapWithCopyButton(final TaskItem t, final EditText input, final String kind) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        input.setPadding(input.getPaddingLeft(), input.getPaddingTop(), dp(56), input.getPaddingBottom());
        TextView btn = new TextView(this);
        btn.setText("复制");
        btn.setTextSize(12);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.argb(210, 97, 97, 97));
        btn.setPadding(dp(10), dp(4), dp(10), dp(4));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        blp.setMargins(0, dp(4), dp(6), 0);
        btn.setLayoutParams(blp);
        btn.setOnClickListener(v -> copyEditBoxText(input));
        wrap.addView(btn);
        return wrap;
    }

    // ---------------- 编辑对话框 ----------------
    /** 优先级四档选择（v1.26.0：必做／重要／次要／休息）。 */
    private void dialogPriority(final TaskItem t) {
        final String[] vals = {"must", "important", "secondary", "leisure"};
        String[] names = {Strings.priMust(), Strings.priImportant(), Strings.priSecondary(), Strings.priLeisure()};
        int cur = TaskItem.priorityRank(t.priority);
        new AlertDialog.Builder(this)
                .setTitle("优先级")
                .setSingleChoiceItems(names, cur, (d, which) -> {
                    TaskItem c = freshCopyOf(t);
                    c.priority = vals[which];
                    c.touch(); store.save(); adapter.notifyDataSetChanged();
                    d.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void dialogTitle(final TaskItem t) {
        final EditText input = new EditText(this);
        input.setText(t.title);
        input.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle("任务名称")
                .setView(input)
                .setPositiveButton("保存", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        TaskItem cur = freshCopyOf(t);
                        cur.title = name; cur.touch(); store.save(); adapter.notifyDataSetChanged();
                    }
                })
                .setNeutralButton("设优先级", (d, w) -> dialogPriority(t))
                .setNegativeButton("取消", null)
                .show();
    }

    private void dialogScenarios(final TaskItem t) {
        LinkedHashSet<String> knownSet = new LinkedHashSet<>();
        knownSet.add("有网");
        knownSet.add("无网");
        knownSet.add("跟 AI 聊天");
        knownSet.addAll(store.allScenarios());
        knownSet.addAll(t.scenarios);
        final List<String> known = new ArrayList<>(knownSet);
        final Set<String> sel = new LinkedHashSet<>(t.scenarios);
        boolean[] checked = new boolean[known.size()];
        for (int i = 0; i < known.size(); i++) checked[i] = sel.contains(known.get(i));
        new AlertDialog.Builder(this)
                .setTitle("情景（可多选）")
                .setMultiChoiceItems(known.toArray(new String[0]), checked,
                        (d, which, isChecked) -> {
                            if (isChecked) sel.add(known.get(which));
                            else sel.remove(known.get(which));
                        })
                .setPositiveButton("保存", (d, w) -> {
                    TaskItem cur = freshCopyOf(t);
                    cur.scenarios = new ArrayList<>(sel);
                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                })
                .setNeutralButton("＋新增情景", (d, w) -> {
                    final EditText input = new EditText(this);
                    input.setHint("如：在书院、早上、跟 AI 聊天");
                    new AlertDialog.Builder(this)
                            .setTitle("新增情景")
                            .setView(input)
                            .setPositiveButton("添加", (d2, w2) -> {
                                String s = input.getText().toString().trim();
                                TaskItem cur = freshCopyOf(t);
                                if (!s.isEmpty() && !cur.scenarios.contains(s)) {
                                    cur.scenarios.add(s);
                                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                                }
                            })
                            .setNegativeButton("取消", null)
                            .show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 截止格文字：日期/每日 + 完成时间；设了下次开始时间时再加一行小字 ▶时间（不是今天时带 MM-DD）。 */
    private CharSequence deadlineCellText(TaskItem t) {
        String base = t.isDaily() ? "每日"
                : t.isWeekly() ? t.weeklyLabel()
                : (t.deadline == null ? "＋日期"
                : t.deadline.substring(5) + (t.deadlineTime == null ? "" : "\n" + t.deadlineTime));
        long ms = t.nextStartMs();
        if (ms <= 0) return base;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        String hm = String.format("%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        String day = String.format("%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
        String tail = "\n▶" + (day.equals(TaskItem.today()) ? hm : day.substring(5) + " " + hm);
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(base);
        int start = sb.length();
        sb.append(tail);
        sb.setSpan(new android.text.style.RelativeSizeSpan(0.78f),
                start, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.ForegroundColorSpan(Color.rgb(46, 125, 50)),
                start, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private void dialogDeadline(final TaskItem t) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        final CheckBox repeatBox = new CheckBox(this);
        repeatBox.setText("每日重复任务");
        repeatBox.setChecked("daily".equals(t.repeat));
        box.addView(repeatBox);
        final DatePicker picker = new DatePicker(this);
        Calendar cal = Calendar.getInstance();
        if (t.deadline != null) {
            try {
                String[] p = t.deadline.split("-");
                cal.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
            } catch (Exception ignored) { }
        }
        picker.init(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH), null);
        box.addView(picker);
        repeatBox.setOnCheckedChangeListener((b, isChecked) -> picker.setEnabled(!isChecked));
        picker.setEnabled(!repeatBox.isChecked());
        // 完成时间（可选）：当天几点前做完
        final String[] timeHolder = {t.deadlineTime};
        final Button timeBtn = new Button(this);
        final Runnable refreshTimeBtn = () -> timeBtn.setText(
                timeHolder[0] == null ? "完成时间（可选）：未设置" : "完成时间：" + timeHolder[0] + " 前");
        refreshTimeBtn.run();
        timeBtn.setOnClickListener(v -> {
            int hh = 18, mm = 0;
            if (timeHolder[0] != null) {
                try {
                    String[] p = timeHolder[0].split(":");
                    hh = Integer.parseInt(p[0]);
                    mm = Integer.parseInt(p[1]);
                } catch (Exception ignored) { }
            }
            android.app.TimePickerDialog tp = new android.app.TimePickerDialog(this,
                    (view, h2, m2) -> {
                        timeHolder[0] = String.format("%02d:%02d", h2, m2);
                        refreshTimeBtn.run();
                    }, hh, mm, true);
            tp.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "清除时间",
                    (d2, w2) -> { timeHolder[0] = null; refreshTimeBtn.run(); });
            tp.show();
        });
        box.addView(timeBtn);
        // 下次开始时间（可选）：到点全屏提醒开始，与截止日期相互独立（每日重复任务也能设）
        final String[] startHolder = {t.nextStartAt};
        final Button startBtn = new Button(this);
        final Runnable refreshStartBtn = () -> startBtn.setText(
                startHolder[0] == null ? "下次开始时间（可选）：未设置"
                        : "下次开始时间：" + startHolder[0].replace('T', ' '));
        refreshStartBtn.run();
        startBtn.setOnClickListener(v -> {
            Calendar sc = Calendar.getInstance();
            if (startHolder[0] != null && startHolder[0].length() >= 10) {
                try {
                    String[] dp2 = startHolder[0].substring(0, 10).split("-");
                    sc.set(Integer.parseInt(dp2[0]), Integer.parseInt(dp2[1]) - 1, Integer.parseInt(dp2[2]));
                } catch (Exception ignored) { }
            }
            new android.app.DatePickerDialog(this, (dv, y, mo, da) -> {
                int sh = 9, sm = 0;
                if (startHolder[0] != null && startHolder[0].length() >= 16) {
                    try {
                        String[] tp2 = startHolder[0].substring(11, 16).split(":");
                        sh = Integer.parseInt(tp2[0]);
                        sm = Integer.parseInt(tp2[1]);
                    } catch (Exception ignored) { }
                }
                android.app.TimePickerDialog stp = new android.app.TimePickerDialog(this,
                        (tv, h3, m3) -> {
                            startHolder[0] = String.format("%04d-%02d-%02dT%02d:%02d", y, mo + 1, da, h3, m3);
                            refreshStartBtn.run();
                        }, sh, sm, true);
                stp.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "清除时间",
                        (d3, w3) -> { startHolder[0] = null; refreshStartBtn.run(); });
                stp.show();
            }, sc.get(Calendar.YEAR), sc.get(Calendar.MONTH), sc.get(Calendar.DAY_OF_MONTH)).show();
        });
        box.addView(startBtn);
        new AlertDialog.Builder(this)
                .setTitle("截止日期")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    TaskItem cur = freshCopyOf(t);
                    if (repeatBox.isChecked()) {
                        cur.repeat = "daily";
                        cur.deadline = null;
                        cur.deadlineTime = null;
                    } else if (cur.isWeekly()) {
                        // 每周任务改星期请走编辑层；本对话框不把 weekly 冲成 none
                        cur.deadline = null;
                        cur.deadlineTime = null;
                    } else {
                        cur.repeat = "none";
                        cur.deadline = String.format("%04d-%02d-%02d",
                                picker.getYear(), picker.getMonth() + 1, picker.getDayOfMonth());
                        cur.deadlineTime = timeHolder[0];
                    }
                    cur.nextStartAt = startHolder[0];
                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                    StartReminder.reschedule(this, store);
                })
                .setNeutralButton("清除日期", (d, w) -> {
                    TaskItem cur = freshCopyOf(t);
                    cur.repeat = "none";
                    cur.deadline = null;
                    cur.deadlineTime = null;
                    cur.nextStartAt = null;
                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                    StartReminder.reschedule(this, store);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void dialogDuration(final TaskItem t) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        TextView planLabel = new TextView(this);
        planLabel.setText("计划时长（分钟）");
        box.addView(planLabel);
        final EditText planInput = new EditText(this);
        planInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        planInput.setText(String.valueOf(t.durationMinutes));
        planInput.setSelectAllOnFocus(true);
        box.addView(planInput);
        if (t.hasSubtasks()) {
            // 子任务口径（v1.11.0）：总时长恒等于子任务之和，这里改不了，去改子任务分钟
            planInput.setEnabled(false);
            TextView lockNote = new TextView(this);
            lockNote.setText(Strings.subDurationLocked());
            lockNote.setTextSize(12);
            box.addView(lockNote);
        }
        TextView actualLabel = new TextView(this);
        actualLabel.setText("实际用时（分钟，可空）");
        box.addView(actualLabel);
        final EditText actualInput = new EditText(this);
        actualInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        if (t.actualMinutes > 0) actualInput.setText(String.valueOf(t.actualMinutes));
        actualInput.setHint("做完后填实际花了多少分钟");
        box.addView(actualInput);
        new AlertDialog.Builder(this)
                .setTitle("时长")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    TaskItem cur = freshCopyOf(t);
                    try {
                        int m = Integer.parseInt(planInput.getText().toString().trim());
                        if (m > 0) cur.durationMinutes = m;
                    } catch (NumberFormatException ignored) { }
                    String a = actualInput.getText().toString().trim();
                    if (a.isEmpty()) {
                        cur.actualMinutes = 0;
                    } else {
                        try {
                            int am = Integer.parseInt(a);
                            if (am >= 0) cur.actualMinutes = am;
                        } catch (NumberFormatException ignored) { }
                    }
                    cur.touch(); store.save(); adapter.notifyDataSetChanged();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void dialogFocus(final TaskItem t) {
        final List<AppLister.AppInfo> apps = AppLister.launchableApps(this);
        final String[] labels = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) labels[i] = apps.get(i).label;
        final String[] mode = {t.focusMode == null ? "off" : t.focusMode};
        final List<String> blocked = new ArrayList<>(t.blockedApps);
        final List<String> allowed = new ArrayList<>(t.allowedApps);
        final String[] primary = {t.primaryApp};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);

        if (t.noGuard) {
            // 免监测任务（issue #27）：规则都还在、只是暂不生效，顶部先说清
            TextView ngNote = new TextView(this);
            ngNote.setText(Strings.focusRuleInactiveNoGuard());
            ngNote.setTextSize(13);
            ngNote.setTextColor(Color.DKGRAY);
            ngNote.setPadding(0, 0, 0, dp(8));
            box.addView(ngNote);
        }

        final EditText ruleInput = new EditText(this);
        ruleInput.setHint("描述什么情况下你可能会分神，如：读经典时想刷微信、查资料容易逛到购物网站");
        ruleInput.setText(t.focusRule == null ? "" : t.focusRule);
        ruleInput.setMinLines(2);
        ruleInput.setTextSize(15);
        box.addView(wrapWithCopyButton(t, ruleInput, "rule"));

        final TextView summary = new TextView(this);
        summary.setTextSize(13);
        summary.setTextColor(Color.DKGRAY);
        summary.setPadding(0, dp(8), 0, dp(4));

        final Button[] modeBtns = new Button[3];
        final String[] modeVals = {"off", "block", "allow"};
        final String[] modeNames = {"不监测", "黑名单", "白名单"};
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            for (int i = 0; i < 3; i++) {
                modeBtns[i].setBackgroundColor(modeVals[i].equals(mode[0])
                        ? Color.rgb(46, 125, 50) : Color.rgb(189, 189, 189));
                modeBtns[i].setTextColor(Color.WHITE);
            }
            summary.setText("拦截 " + blocked.size() + " 个 · 允许 " + allowed.size() + " 个 · 主软件："
                    + (primary[0] == null ? "无（跳回当前任务页）" : AppLister.labelOf(this, primary[0])));
        };
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            modeBtns[i] = new Button(this);
            modeBtns[i].setText(modeNames[i]);
            modeBtns[i].setTextSize(14);
            modeBtns[i].setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            modeBtns[i].setOnClickListener(v -> { mode[0] = modeVals[idx]; refresh[0].run(); });
            modeRow.addView(modeBtns[i]);
        }
        box.addView(modeRow);
        box.addView(summary);

        Button pickBlocked = new Button(this);
        pickBlocked.setText("选择要拦截的软件（黑名单）");
        pickBlocked.setOnClickListener(v -> pickAppsMulti("拦截这些软件", apps, labels, blocked, refresh[0]));
        box.addView(pickBlocked);
        Button pickAllowed = new Button(this);
        pickAllowed.setText("选择只允许用的软件（白名单）");
        pickAllowed.setOnClickListener(v -> pickAppsMulti("只允许这些软件", apps, labels, allowed, refresh[0]));
        box.addView(pickAllowed);
        Button pickPrimary = new Button(this);
        pickPrimary.setText("选择主软件（被拦下时跳回它）");
        pickPrimary.setOnClickListener(v -> {
            String[] items = new String[labels.length + 1];
            items[0] = "无（跳回知行的当前任务页）";
            System.arraycopy(labels, 0, items, 1, labels.length);
            new AlertDialog.Builder(this)
                    .setTitle("主软件")
                    .setItems(items, (d, which) -> {
                        primary[0] = which == 0 ? null : apps.get(which - 1).pkg;
                        refresh[0].run();
                    })
                    .show();
        });
        box.addView(pickPrimary);
        refresh[0].run();

        AlertDialog focusDialog = new AlertDialog.Builder(this)
                .setTitle("专注规则")
                .setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    TaskItem cur = freshCopyOf(t);
                    cur.focusRule = ruleInput.getText().toString().trim();
                    cur.focusMode = mode[0];
                    cur.blockedApps = new ArrayList<>(blocked);
                    cur.allowedApps = new ArrayList<>(allowed);
                    cur.primaryApp = primary[0];
                    cur.touch();
                    store.save();
                    adapter.notifyDataSetChanged();
                })
                .setNegativeButton("取消", null)
                .show();
        trackOpenDialog(focusDialog, ruleInput, t, "rule");
    }

    private void pickAppsMulti(String title, List<AppLister.AppInfo> apps, String[] labels,
                               List<String> target, Runnable onDone) {
        final Set<String> sel = new LinkedHashSet<>(target);
        boolean[] checked = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) checked[i] = sel.contains(apps.get(i).pkg);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> {
                    if (isChecked) sel.add(apps.get(which).pkg);
                    else sel.remove(apps.get(which).pkg);
                })
                .setPositiveButton("确定", (d, w) -> {
                    target.clear();
                    target.addAll(sel);
                    onDone.run();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void dialogNote(final TaskItem t) {
        EditText input = new EditText(this);
        input.setText(t.note == null ? "" : t.note);
        input.setSelection(input.getText().length());
        input.setMinLines(3);
        input.setGravity(Gravity.TOP);
        // 双链（v1.61.0）：任务笔记里也能｛｛引用、点链接改词条；保存时还原成记号原文
        WikiLinks.Hook noteHook = WikiLinks.attach(this, input, null);
        // 快捷栏（v1.62.0）：输入框父容器是 FrameLayout（悬浮复制钮），自动插入不适用，
        // 在这里把快捷栏显式拼到输入框正下方
        LinearLayout noteBox = new LinearLayout(this);
        noteBox.setOrientation(LinearLayout.VERTICAL);
        noteBox.addView(wrapWithCopyButton(t, input, "note"));
        LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nbLp.leftMargin = dp(20);
        nbLp.rightMargin = dp(20);
        noteBox.addView(noteHook.barView(), nbLp);
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("笔记 · " + t.title)
                .setView(noteBox)
                .setPositiveButton("保存", (dg, w) -> {
                    TaskItem cur = freshCopyOf(t);
                    cur.note = WikiLinks.extractText(input).trim();
                    cur.touch();
                    store.save();
                    adapter.notifyDataSetChanged();
                })
                .setNegativeButton("取消", null)
                .show();
        trackOpenDialog(d, input, t, "note");
    }

    private void dialogRowMenu(final TaskItem t) {
        String[] items = {t.isDoneToday() ? "取消完成标记" : "标记完成", "删除任务"};
        new AlertDialog.Builder(this)
                .setTitle(t.title)
                .setItems(items, (d, which) -> {
                    TaskItem cur = freshCopyOf(t);
                    if (which == 0) {
                        boolean toDone = !cur.isDoneToday();
                        if (toDone) { cur.markDone(); StartBaseline.markCompleted(this, cur.id); AvatarState.taskCompleted(); }
                        else { cur.markUndone(); StartBaseline.clearCompleted(this, cur.id); }
                        store.save();
                        SbSync.pushDoneAsync(this, cur.id);
                        adapter.notifyDataSetChanged();
                        if (toDone) fireGuardAfterManualDone();
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("删除任务")
                                .setMessage("确定删除「" + cur.title + "」吗？")
                                .setPositiveButton("删除", (d2, w2) -> {
                                    store.remove(freshCopyOf(t));
                                    adapter.notifyDataSetChanged();
                                })
                                .setNegativeButton("取消", null)
                                .show();
                    }
                })
                .show();
    }

    // ---------------- 账号与同步（Supabase；账号弹窗在设置页「更多」里走 AccountUi.show） ----------------
    private void runSync(final boolean verbose) {
        new Thread(() -> {
            String result = SbSync.syncNow(this, store);
            SyncManager.setLastResult(this, result);
            handler.post(() -> {
                store.load();
                adapter.notifyDataSetChanged();
                refreshStatus();
                if (verbose) toast(result);
            });
        }).start();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

}
