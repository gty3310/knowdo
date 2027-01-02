package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * 设置页（v1.8.0 新设）：承接原主页顶栏、权限页的全部设置与入口。
 * 红线：只是搬位置——开关都写回各自原有的存储（SyncManager / ScreenGuardPrefs / FloatingWindow /
 * Ui 本地偏好），同步与守卫语义一律不变。
 * v1.83.0：改两级（学 Opal 设置页）——一级只放 7 个分类入口行（我的志／守卫／
 * 判定与名单／提醒／问责／更新与关于／更多），不放开关与选项本体；全部设置项
 * 一个不少地落入二级页，原有各 build* 方法按页复用，语义与默认值全不变。
 * v1.9.0：账号区状态精简为一行、「实时同步」开关整行去掉（云端实时推送常开）。
 * v1.26.0：Drive 桥整套移除——桥文件行、选文件流程与桥状态文案一并删去，
 * 账号组只剩云端账号与立即同步。
 */
public class SettingsActivity extends Activity {
    private TaskStore store;
    private LinearLayout root;
    // v2.11.1：设置页也挂同一条底部聊天层——外框与 bar 只建一次，
    // buildUi 重画时只换里面的滚动内容，面板与草稿不重建
    private FrameLayout contentHolder;
    private BottomChatBar chatBar;

    // 两级设置（v1.83.0）：一级分类页＋七个二级页，page 记住当前在哪一级
    private static final int PAGE_TOP = 0;
    private static final int PAGE_ASP = 1;
    private static final int PAGE_GUARD = 2;
    private static final int PAGE_JUDGE = 3;
    private static final int PAGE_REMIND = 4;
    private static final int PAGE_ACC = 5;
    private static final int PAGE_UPDATE = 6;
    private static final int PAGE_MORE = 7;
    private static final int PAGE_HEALTH = 8;
    private int page = PAGE_TOP;

    /** 健康数据授权：从设置页拉起 Health Connect 系统授权页时用；
     *  外部（如今天页未连接引导）可带 extra 直接落到健康页。
     *  v2.0.1 起 Android 14+ 走 Activity.requestPermissions 直连（框架把健康
     *  权限路由到健康数据共享授权 UI）；契约 Intent 的 action 是 androidx.activity
     *  内部动作、只能经 ComponentActivity 注册表拉起，本仓原生 Activity 直接
     *  startActivityForResult 必抛 ActivityNotFoundException（v2.0.0 的真机故障）。
     *  Android 13 及以下仍走契约 Intent 路径（真实指向健康数据共享应用）。 */
    public static final String EXTRA_PAGE = "settings_page";
    public static final String PAGE_NAME_HEALTH = "health";
    /** 助理页设置签深链：直达「我的志」二级页。 */
    public static final String PAGE_NAME_ASP = "asp";
    /** 助理页设置签深链：直达「守卫」二级页（难度与名单入口都在这一页）。 */
    public static final String PAGE_NAME_GUARD = "guard";
    private static final int REQ_HEALTH_PERM = 4201;

    // 软件更新状态回调（v1.27.0）：下载进度/状态变化时重画本页，让更新行的小字跟上
    private final AppUpdate.Listener updateListener = () -> {
        if (!isFinishing()) buildUi();
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        store = new TaskStore(this);
        AppUpdate.setListener(updateListener);
        String ep = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PAGE);
        if (PAGE_NAME_HEALTH.equals(ep)) page = PAGE_HEALTH;
        else if (PAGE_NAME_ASP.equals(ep)) page = PAGE_ASP;
        else if (PAGE_NAME_GUARD.equals(ep)) page = PAGE_GUARD;
        buildUi();
    }

    @Override protected void onResume() {
        super.onResume();
        store.load();
        AppUpdate.setListener(updateListener);
        buildUi(); // 回到本页时状态（登录/开关/桥文件）可能已变，整页重画最稳
    }

    @Override protected void onDestroy() {
        if (chatBar != null) chatBar.detach();
        AppUpdate.setListener(null);
        super.onDestroy();
    }

    /** 二级页按系统返回先回一级分类页（v1.83.0）。 */
    @Override public void onBackPressed() {
        // 聊天层升起时返回先收层（与主页行为一致），再走二级页返回逻辑
        if (chatBar != null && chatBar.isRaised()) { chatBar.collapse(); return; }
        if (page != PAGE_TOP) { page = PAGE_TOP; buildUi(); return; }
        super.onBackPressed();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ---------------- 骨架 ----------------

    private void buildUi() {
        if (contentHolder == null) {
            FrameLayout frame = new FrameLayout(this);
            frame.setBackgroundColor(Ui.bg(this));
            contentHolder = new FrameLayout(this);
            frame.addView(contentHolder, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            setContentView(frame);
            // 与主页同一个 BottomChatBar 类、同一条主线历史；pages 传内容
            // 占位框（稳定不重建，bar 在构造时给它留出底部 padding），
            // mainCol 参数本类不读、传 null
            chatBar = new BottomChatBar(this, frame, contentHolder, null);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.bg(this));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(16), dp(18), dp(32));
        scroll.addView(root);
        contentHolder.removeAllViews();
        contentHolder.addView(scroll);

        TextView title = new TextView(this);
        title.setTextSize(21);
        title.setTextColor(Ui.text(this));
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        if (page == PAGE_TOP) {
            title.setText(Strings.settingsTitle());
            root.addView(title);
            buildTopPage();
            return;
        }
        // 二级页：先一行「‹ 设置」返回，再放页名标题，然后是该页的设置本体
        TextView back = new TextView(this);
        back.setText(Strings.settingsBack());
        back.setTextSize(15);
        back.setTextColor(Ui.link(this));
        back.setPadding(0, dp(2), 0, dp(10));
        back.setOnClickListener(v -> { page = PAGE_TOP; buildUi(); });
        root.addView(back);
        title.setText(pageTitle());
        root.addView(title);
        switch (page) {
            case PAGE_ASP: buildAspirationGroup(); break;
            case PAGE_GUARD: buildGuardPage(); break;
            case PAGE_JUDGE: buildJudgePage(); break;
            case PAGE_REMIND: buildMorningGroup(); buildRemindRows(); break;
            case PAGE_HEALTH: buildHealthGroup(); break;
            case PAGE_ACC: buildAccountabilityRows(); break;
            case PAGE_UPDATE: buildUpdateGroup(); buildUpdateExtraRows(); break;
            default: buildMorePage(); break;
        }
    }

    private String pageTitle() {
        switch (page) {
            case PAGE_ASP: return Strings.grpAspiration();
            case PAGE_GUARD: return Strings.grpGuards();
            case PAGE_JUDGE: return Strings.setGrpJudge();
            case PAGE_REMIND: return Strings.setGrpRemind();
            case PAGE_HEALTH: return Strings.grpHealth();
            case PAGE_ACC: return Strings.setGrpAcc();
            case PAGE_UPDATE: return Strings.setGrpUpdateAbout();
            default: return Strings.setGrpMore();
        }
    }

    /** 一级分类页（v1.83.0）：一行一个分类，行高大、留白足，一屏放完，不放任何开关本体。 */
    private void buildTopPage() {
        String asp = Aspiration.get(this);
        catRow(Strings.grpAspiration(), asp.isEmpty() ? Strings.aspEmpty() : trunc(asp), PAGE_ASP);
        // 心法入口已随点头像页改版搬到助理页档案签（与四格同页），此处不再留第二入口
        catRow(Strings.grpGuards(), difficultyName(ScreenGuardPrefs.guardDifficulty(this)), PAGE_GUARD);
        catRow(Strings.setGrpJudge(), null, PAGE_JUDGE);
        catRow(Strings.setGrpRemind(), onOff(HabitData.morningEnabled(HabitData.load(this))), PAGE_REMIND);
        catRow(Strings.grpHealth(), healthStateShort(), PAGE_HEALTH);
        catRow(Strings.setGrpAcc(), onOff(Accountability.enabled(this)), PAGE_ACC);
        catRow(Strings.setGrpUpdateAbout(), Strings.versionLine(), PAGE_UPDATE);
        catRow(Strings.setGrpMore(), null, PAGE_MORE);
    }

    /** 分类入口行：左标题（17sp），右当前值小字＋箭头，整行点进二级页。 */
    private void catRow(String label, String value, final int target) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(16), 0, dp(16));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(17);
        l.setTextColor(Ui.text(this));
        l.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(l);
        TextView v = new TextView(this);
        v.setText(value == null || value.isEmpty() ? "›" : value + " ›");
        v.setTextSize(13);
        v.setTextColor(Ui.sub(this));
        r.addView(v);
        r.setOnClickListener(x -> { page = target; buildUi(); });
        root.addView(r);
        View line = new View(this);
        line.setBackgroundColor(Ui.line(this));
        root.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
    }

    private String onOff(boolean on) {
        return Strings.en() ? (on ? "On" : "Off") : (on ? "开" : "关");
    }

    private static String trunc(String s) {
        return s.length() > 14 ? s.substring(0, 14) + "…" : s;
    }

    static String difficultyName(String d) {
        if (ScreenGuardPrefs.DIFF_EASY.equals(d)) return Strings.diffEasy();
        if (ScreenGuardPrefs.DIFF_HARD.equals(d)) return Strings.diffHard();
        return Strings.diffMedium();
    }

    /** 「更多」页：账号组＋显示组＋通用组（组内小标题照旧），设置项一个不少。 */
    private void buildMorePage() {
        buildAccountGroup();
        buildDisplayGroup();
        buildGeneralGroup();
    }

    /** 「更新与关于」页的后两行：更新日志入口与关于（自原通用组挪来，行为不变）。 */
    private void buildUpdateExtraRows() {
        row(Strings.whatsNewEntry(), null, arrowBtn("›"),
                v -> WhatsNew.show(this));
        row(Strings.rowAbout(), Strings.versionLine(), null, v ->
                new AlertDialog.Builder(this)
                        .setTitle(Strings.appFull())
                        .setMessage(Strings.aboutBody())
                        .setPositiveButton(Strings.en() ? "OK" : "好", null)
                        .show());
    }

    // ---------------- 晨间组（v1.16.0）：晨间首填开关＋新一天起始时刻 ----------------
    // 存放走 HabitData（本地 habit_data.json ＋云端 user_state.habit_data 同步，Mac 共用一份）。

    private void buildMorningGroup() {
        groupTitle(Strings.grpMorning());
        org.json.JSONObject hroot = HabitData.load(this);
        Switch ms = mkSwitch(HabitData.morningEnabled(hroot));
        ms.setOnCheckedChangeListener((b, on) -> {
            org.json.JSONObject r = HabitData.load(this);
            HabitData.setMorning(r, on, HabitData.morningDayStartMinutes(r));
            HabitData.save(this, r);
            toast(on ? (Strings.en() ? "Morning check-in on: the morning page comes first each day"
                            : "晨间首填已打开：每天先过晨间页，填完才开启今天")
                    : (Strings.en() ? "Morning check-in off" : "晨间首填已关闭"));
            buildUi();
        });
        row(Strings.rowMorning(), Strings.rowMorningSub(), ms, null);
        final int ds = HabitData.morningDayStartMinutes(hroot);
        row(Strings.rowDayStart(), Strings.en() ? "The first open after this time counts as a new day"
                        : "这个时间之后第一次打开，算新的一天",
                arrowBtn(dayStartText(ds) + " ›"), v -> pickDayStart(ds));
        // 测试按钮（v1.17.0）：白天也能把正式晨间页完整试一遍（含暂停推后）
        row(Strings.en() ? "Test the morning page" : "测试晨间页",
                Strings.en() ? "Opens the real morning page — finishing it counts as today's check-in"
                        : "打开的是正式晨间页，填完即算完成今天的晨间首填",
                arrowBtn(Strings.en() ? "Open ›" : "打开 ›"),
                v -> MorningGate.launchTest(this));
        TextView note = new TextView(this);
        note.setText(Strings.en()
                ? "When on: after that time, the first time you pick up your phone each day (unlock it) "
                + "the morning page comes up full-screen on its own — yesterday's habit check-in, "
                + "yesterday's mini report, and a morning diary line — and the day only starts once "
                + "all three are filled. Opening KnowDo first works too. Something urgent? "
                + "The page's \"Pause for a bit\" steps it aside and brings it back later."
                : "开启后，每天这个时间之后，你早上第一次拿起手机（解锁）晨间页就会全屏出现，不必先打开知行；"
                + "先打开知行也一样会进。内容＝昨日习惯打卡＋昨日小报＋晨间日记，填完才开启今天。"
                + "有急事可以点页里的「暂停一会儿」先推后，到点它会自己回来。");
        note.setTextSize(12);
        note.setTextColor(Ui.sub(this));
        note.setPadding(0, dp(6), 0, dp(2));
        root.addView(note);
    }

    static String dayStartText(int mins) {
        int h = mins / 60, m = mins % 60;
        if (Strings.en()) return String.format(java.util.Locale.US, "%d:%02d", h, m);
        return (h < 5 ? "凌晨 " : "早上 ") + h + ":" + (m == 0 ? "00" : String.valueOf(m));
    }

    private void pickDayStart(int cur) {
        final int[] opts = new int[13];
        String[] labels = new String[13];
        int sel = 0;
        for (int i = 0; i < 13; i++) {
            opts[i] = 120 + i * 30;
            labels[i] = dayStartText(opts[i]);
            if (opts[i] == cur) sel = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.rowDayStart())
                .setSingleChoiceItems(labels, sel, (d, which) -> {
                    org.json.JSONObject r = HabitData.load(this);
                    HabitData.setMorning(r, HabitData.morningEnabled(r), opts[which]);
                    HabitData.save(this, r);
                    d.dismiss();
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    // ---------------- 健康组（v2.0.0）：Health Connect 连接＋睡眠目标 ----------------
    // 连接走 HealthConnectBridge（官方客户端，只读睡眠/静息心率/步数/活动热量）；
    // 睡眠目标存 HealthStore（本地先行＋health_data 同步），全软件达标判定只读这一份；
    // DayAvail 的睡眠段是排程时段轴，与这里的睡眠目标是两个口径，不混用。

    private String healthStateShort() {
        String st = HealthStore.connState(this);
        if (HealthStore.CONN_OK.equals(st)) return Strings.en() ? "Connected" : "已连接";
        if (HealthStore.CONN_UNAVAILABLE.equals(st)) return Strings.en() ? "Unavailable" : "不可用";
        return Strings.en() ? "Not connected" : "未连接";
    }

    private void buildHealthGroup() {
        boolean en = Strings.en();
        groupTitle(en ? "Health data" : "健康数据");
        String st = HealthStore.connState(this);
        String sub;
        if (HealthStore.CONN_OK.equals(st)) {
            long last = HealthStore.lastRefreshMs(this);
            String hm = last > 0 ? new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(last)) : "";
            sub = en ? "Connected" + (hm.isEmpty() ? "" : " · last read " + hm)
                    : "已连接" + (hm.isEmpty() ? "" : " · 上次读取 " + hm);
        } else if (HealthStore.CONN_UNAVAILABLE.equals(st)) {
            sub = en ? "Health Connect is not available on this device"
                    : "这台设备用不了健康数据共享（Health Connect）";
        } else if (HealthStore.CONN_NO_PERM.equals(st)) {
            sub = en ? "Not authorized yet — tap to authorize"
                    : "还没授权，点这一行去授权";
        } else {
            sub = en ? "Reads sleep, resting heart rate, steps and active calories — tap to authorize"
                    : "读睡眠、静息心率、步数、活动热量，点这一行去授权";
        }
        row(en ? "Health Connect" : "健康数据共享", sub,
                arrowBtn(en ? "Authorize ›" : "去授权 ›"), v -> launchHealthPerms());
        row(en ? "Read now" : "重新读取",
                en ? "Pull in the latest sleep, heart rate and steps"
                        : "把最近的睡眠、静息心率、步数读进来",
                arrowBtn(en ? "Read ›" : "读取 ›"),
                v -> HealthStore.refresh(this, () -> runOnUiThread(this::buildUi)));
        row(en ? "Health Connect settings" : "打开健康数据共享设置",
                en ? "View or manage access on the system side"
                        : "在系统那边查看或管理授权",
                arrowBtn(en ? "Open ›" : "打开 ›"),
                v -> openHealthSettings());
        TextView note = new TextView(this);
        note.setText(en
                ? "Raw records and sleep stages never leave this phone. Only a small daily "
                + "summary is synced to your own account. Without authorization everything "
                + "else keeps working, and sleep can be filled in by hand on the morning page."
                : "原始记录与睡眠分期永不离开这台手机，上云的只有每日汇总一小行（同步到你自己的账号）。"
                + "不授权也不影响其他功能，晨间页里可以手填睡眠。");
        note.setTextSize(12);
        note.setTextColor(Ui.sub(this));
        note.setPadding(0, dp(6), 0, dp(2));
        root.addView(note);

        groupTitle(en ? "Sleep goals" : "睡眠目标");
        final org.json.JSONObject hroot = HealthStore.load(this);
        final int bed = HealthStore.bedMin(hroot);
        final int wake = HealthStore.wakeMin(hroot);
        final int nap = HealthStore.napGoalMin(hroot);
        row(en ? "Bedtime goal" : "目标上床时间",
                en ? "The yardstick for on-time marks and the recovery score"
                        : "达标判定与恢复分都按这个时间算",
                arrowBtn(LocalAutoScheduler.hhmm(bed) + " ›"), v -> pickSleepTime(true, bed));
        row(en ? "Wake-up goal" : "目标起床时间",
                en ? "Bedtime to wake-up is your goal sleep window"
                        : "上床到起床就是目标睡眠窗口",
                arrowBtn(LocalAutoScheduler.hhmm(wake) + " ›"), v -> pickSleepTime(false, wake));
        row(en ? "Nap goal" : "午睡时长目标", null,
                arrowBtn(nap + (en ? " min ›" : " 分钟 ›")), v -> pickNapGoal(nap));
        TextView note2 = new TextView(this);
        note2.setText(en
                ? "Changing a goal only counts from now on — days already recorded keep "
                + "the mark they were given."
                : "改设置只管以后，已经记下的日子达标结果不重算。");
        note2.setTextSize(12);
        note2.setTextColor(Ui.sub(this));
        note2.setPadding(0, dp(6), 0, dp(2));
        root.addView(note2);

        // 诊断行（v2.0.1）：SDK 状态码＋最近一次健康链路错误，本机留痕、页面可见
        int sdk = HealthStore.lastSdkStatus(this);
        try {
            sdk = HealthConnectBridge.sdkStatus(this);
            HealthStore.recordSdkStatus(this, sdk);
        } catch (Exception e) {
            HealthStore.recordHealthError(this, e);
        }
        String err = HealthStore.lastHealthError(this);
        String diag;
        if (err == null || err.isEmpty()) {
            diag = en ? "SDK status " + sdk + " · no errors recorded"
                    : "状态码 " + sdk + " · 无错误记录";
        } else {
            long at = HealthStore.lastHealthErrorAt(this);
            String hm = at > 0 ? new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(at)) : "";
            diag = en ? "SDK status " + sdk + " · last error " + err
                            + (hm.isEmpty() ? "" : " (" + hm + ")")
                    : "状态码 " + sdk + " · 最近错误 " + err
                            + (hm.isEmpty() ? "" : "（" + hm + "）");
        }
        TextView diagView = new TextView(this);
        diagView.setText(diag);
        diagView.setTextSize(12);
        diagView.setTextColor(Ui.sub(this));
        diagView.setPadding(0, dp(6), 0, dp(2));
        root.addView(diagView);
    }

    /** 拉起健康授权（v2.0.1 按 SDK 状态分流重做）：
     *  状态 3（可用）：Android 14+ 直接 requestPermissions（框架路由到健康
     *  数据共享授权 UI）；13 及以下走契约 Intent（真实指向提供方应用）。
     *  状态 2（提供方需更新）：不再误报「用不了」，引导更新并打开健康设置页。
     *  状态 1（真不可用）：才显示「这台设备用不了」。
     *  任何异常走 HealthStore 诊断留痕，toast 只显示简短真实原因，不许吞。 */
    private void launchHealthPerms() {
        boolean en = Strings.en();
        int status;
        try {
            status = HealthConnectBridge.sdkStatus(this);
        } catch (Exception e) {
            HealthStore.recordHealthError(this, e);
            toast(en ? "Could not check Health Connect: " + e.getClass().getSimpleName()
                    : "健康数据共享状态查不到：" + e.getClass().getSimpleName());
            return;
        }
        HealthStore.recordSdkStatus(this, status);
        if (status == HealthConnectBridge.statusUpdateRequired()) {
            toast(en ? "Health Connect needs an update before authorizing"
                    : "健康数据共享需要更新后才能授权");
            openHealthSettings();
            return;
        }
        if (status != HealthConnectBridge.statusAvailable()) {
            toast(en ? "Health Connect is not available on this device"
                    : "这台设备用不了健康数据共享（Health Connect）");
            return;
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                requestPermissions(HealthConnectBridge.readPermissions(), REQ_HEALTH_PERM);
            } else {
                java.util.Set<String> want = new java.util.HashSet<>(
                        java.util.Arrays.asList(HealthConnectBridge.readPermissions()));
                android.content.Intent intent =
                        HealthConnectBridge.permissionContract().createIntent(this, want);
                startActivityForResult(intent, REQ_HEALTH_PERM);
            }
        } catch (Exception e) {
            HealthStore.recordHealthError(this, e);
            toast(en ? "Could not open the authorization page: " + e.getClass().getSimpleName()
                    : "授权页打不开：" + e.getClass().getSimpleName());
        }
    }

    /** 打开系统侧健康数据共享设置页（v2.0.1）：用户可在那边查看/管理授权；
     *  打不开走诊断留痕＋真实原因 toast，不许吞异常。 */
    private void openHealthSettings() {
        try {
            startActivity(HealthConnectBridge.healthSettingsIntent());
        } catch (Exception e) {
            HealthStore.recordHealthError(this, e);
            toast(Strings.en() ? "Could not open Health Connect settings: "
                            + e.getClass().getSimpleName()
                    : "健康数据共享设置打不开：" + e.getClass().getSimpleName());
        }
    }

    /** 健康授权页回来（v2.0.0）：不管授没授全，立刻读一次——refresh 自己会
     *  复查实际授予集并更新连接状态，页面当场重画。 */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_HEALTH_PERM) {
            HealthStore.refresh(this, () -> runOnUiThread(this::buildUi));
        }
    }

    /** 系统权限直连路径回来（v2.0.1，Android 14+）：收尾与 onActivityResult
     *  的契约路径一致——立刻读一次并重画，授没授全由 refresh 复查实际授予集。 */
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_HEALTH_PERM) {
            HealthStore.refresh(this, () -> runOnUiThread(this::buildUi));
        }
    }

    private void pickSleepTime(final boolean isBed, int curMin) {
        new android.app.TimePickerDialog(this, (view, h, m) -> {
            org.json.JSONObject r = HealthStore.load(this);
            int bed = HealthStore.bedMin(r), wake = HealthStore.wakeMin(r), nap = HealthStore.napGoalMin(r);
            if (isBed) bed = h * 60 + m; else wake = h * 60 + m;
            HealthStore.setSettings(this, bed, wake, nap);
            buildUi();
        }, curMin / 60, curMin % 60, true).show();
    }

    private void pickNapGoal(int cur) {
        final int[] opts = {15, 20, 30, 45, 60, 90, 120};
        String[] labels = new String[opts.length];
        int sel = 4;
        for (int i = 0; i < opts.length; i++) {
            labels[i] = opts[i] + (Strings.en() ? " min" : " 分钟");
            if (opts[i] == cur) sel = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.en() ? "Nap goal" : "午睡时长目标")
                .setSingleChoiceItems(labels, sel, (d, which) -> {
                    org.json.JSONObject r = HealthStore.load(this);
                    HealthStore.setSettings(this, HealthStore.bedMin(r),
                            HealthStore.wakeMin(r), opts[which]);
                    d.dismiss();
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    // ---------------- 我的志（v1.12.0） ----------------

    /** 立志常驻：用户亲手写的一句话，展示在守卫问询页与各检查页。设置只给一句轻提示。 */
    private void buildAspirationGroup() {
        groupTitle(Strings.grpAspiration());
        String cur = Aspiration.get(this);
        row(cur.isEmpty() ? Strings.aspEmpty() : cur, Strings.aspRowHint(), arrowBtn("›"),
                v -> editAspiration());
    }

    private void editAspiration() {
        final EditText input = new EditText(this);
        input.setText(Aspiration.get(this));
        input.setHint(Strings.aspEditHint());
        input.setMinLines(3);
        input.setGravity(Gravity.TOP);
        input.setTextSize(17);
        input.setTextColor(Ui.text(this));
        input.setHintTextColor(Ui.sub(this));
        new AlertDialog.Builder(this)
                .setTitle(Strings.aspEditTitle())
                .setView(input)
                .setPositiveButton(Strings.en() ? "Save" : "保存", (d, w) -> {
                    Aspiration.setLocal(this, input.getText().toString());
                    toast(Strings.aspSaved());
                    buildUi();
                    // 回写云端：后台同步一次（未登录/桥模式时同步自己会短路，不打扰）
                    AccountUi.runSync(this, store, this::buildUi, false);
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    private void groupTitle(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(Ui.accent(this));
        t.setTypeface(t.getTypeface(), Typeface.BOLD);
        t.setPadding(0, dp(20), 0, dp(4));
        root.addView(t);
    }

    /** 一行设置：左标题（＋可选小字说明），右可选控件；整行可点（onClick，可为 null）。 */
    private LinearLayout row(String label, String sub, View control, View.OnClickListener onClick) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(9), 0, dp(9));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(15);
        l.setTextColor(Ui.text(this));
        texts.addView(l);
        if (sub != null && !sub.isEmpty()) {
            TextView s2 = new TextView(this);
            s2.setText(sub);
            s2.setTextSize(12);
            s2.setTextColor(Ui.sub(this));
            texts.addView(s2);
        }
        r.addView(texts);
        if (control != null) r.addView(control);
        if (onClick != null) r.setOnClickListener(onClick);
        View line = new View(this);
        line.setBackgroundColor(Ui.line(this));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        root.addView(r);
        root.addView(line, llp);
        return r;
    }

    private TextView arrowBtn(String s) {
        TextView b = new TextView(this);
        b.setText(s);
        b.setTextSize(14);
        b.setTextColor(Ui.link(this));
        b.setPadding(dp(10), dp(4), dp(2), dp(4));
        return b;
    }

    private Switch mkSwitch(boolean on) {
        Switch sw = new Switch(this);
        sw.setChecked(on);
        return sw;
    }

    // ---------------- 账号组 ----------------

    /** 账号区状态只留一行简洁文本（v1.9.0 按用户定案）：不露桥文件原始串与同步明细。 */
    private String accountStatusText() {
        if (Supa.isLoggedIn(this)) {
            if (Strings.en()) {
                int n = SbSync.pendingCount(this, store);
                return Supa.userEmail(this) + (SbSync.isSyncing() ? " · syncing…"
                        : n > 0 ? " · " + n + " pending" : " · synced");
            }
            return SbSync.statusText(this, store);
        }
        return Strings.en() ? "Not signed in — tap Account to sign in"
                : "未登录，点「账号」登录后走云端同步";
    }

    private void buildAccountGroup() {
        groupTitle(Strings.grpAccount());
        row(Supa.isLoggedIn(this) ? Supa.userEmail(this) : Strings.notLoggedIn(),
                accountStatusText(), null, null);
        row(Strings.rowAccount(), null, arrowBtn("›"),
                v -> AccountUi.show(this, store, this::buildUi));
        row(Strings.rowSyncNow(), Strings.rowSyncNowSub(), arrowBtn("›"),
                v -> AccountUi.runSync(this, store, this::buildUi, true));
        // 「实时同步」开关已按用户定案去掉（v1.9.0）：云端实时推送常开，
        // 常开语义收进 SyncManager.realtimeEnabled。
    }

    // ---------------- 显示组 ----------------

    /** 可显隐的列：id 与 MainActivity 的列定义一致，共用 Ui 的同一份本地存储。 */
    static final String[][] TOGGLE_COLS = {
            {"start", null}, {"used", null}, {"left", null}, {"dur", null},
            {"dl", null}, {"pri", null}, {"sc", null},
    };

    static String colLabel(String id) {
        switch (id) {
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

    static boolean colDefVisible(String id) { return !"used".equals(id); }

    private void dialogColumns() {
        final String[] ids = {"start", "used", "left", "dur", "dl", "pri", "sc"};
        String[] labels = new String[ids.length];
        boolean[] checked = new boolean[ids.length];
        for (int i = 0; i < ids.length; i++) {
            labels[i] = colLabel(ids[i]);
            checked[i] = Ui.colVisible(this, ids[i], colDefVisible(ids[i]));
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.columnsTitle())
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) ->
                        Ui.setColVisible(this, ids[which], isChecked))
                .setPositiveButton(Strings.en() ? "Done" : "完成", null)
                .show();
    }

    private String themeName() {
        String p = Ui.themePref(this);
        if ("light".equals(p)) return Strings.themeLight();
        if ("dark".equals(p)) return Strings.themeDark();
        return Strings.themeFollow();
    }

    private String langName() {
        String p = Ui.langPref(this);
        if ("zh".equals(p)) return Strings.langZh();
        if ("en".equals(p)) return Strings.langEn();
        return Strings.langFollow();
    }

    // ---------------- 软件更新组（v1.27.0）：软件自己查新版、自己下、下好点一下装 ----------------
    // 通道与契约见 AppUpdate；下载网络经云端 user_state.update_prefs 同步（UpdatePrefs）。

    private void buildUpdateGroup() {
        final boolean en = Strings.en();
        groupTitle(en ? "App Updates" : "软件更新");
        row(en ? "Current version" : "当前版本", Strings.versionLine(), null, null);
        Switch ac = mkSwitch(UpdatePrefs.autoCheck(this));
        ac.setOnCheckedChangeListener((b, on) -> {
            UpdatePrefs.setAutoCheck(this, on);
            toast(on ? (en ? "Auto-check on: KnowDo checks for a new version at most once a day"
                            : "自动检查已打开：每天至多自动查一次有没有新版")
                    : (en ? "Auto-check off" : "自动检查已关闭"));
        });
        row(en ? "Check for updates automatically" : "自动检查更新",
                en ? "When a new version appears it downloads quietly in the background; "
                        + "you only tap Install once"
                        : "有新版时在后台安静下载，下好后你点一下「安装」就行",
                ac, null);
        row(en ? "Download over" : "下载网络",
                en ? "Which network may be used to download a new version automatically. "
                        + "Your pick, synced via cloud"
                        : "新版自动下载时可以用哪种网络。你的个人设置，存云端同步",
                arrowBtn(UpdatePrefs.wifiOnlyLabel(UpdatePrefs.wifiOnly(this)) + " ›"),
                v -> pickWifiOnly());
        // 检查更新行：副标题就是实时状态（下载进度也在这里显示，不打扰别处）；
        // 已下好待安装时整行点击直接走安装。
        boolean ready = AppUpdate.pendingReady(this);
        row(en ? "Check for updates" : "检查更新",
                AppUpdate.statusText(this),
                arrowBtn(ready ? (en ? "Install ›" : "安装 ›") : "›"),
                v -> AppUpdate.onSettingsRowTapped(this));
    }

    /** 下载网络二选一（v1.27.0）：写本地＋回写云端在 UpdatePrefs.setWifiOnly 里。 */
    private void pickWifiOnly() {
        final boolean en = Strings.en();
        final boolean[] vals = {true, false};
        String[] items = {UpdatePrefs.wifiOnlyLabel(true), UpdatePrefs.wifiOnlyLabel(false)};
        int cur = UpdatePrefs.wifiOnly(this) ? 0 : 1;
        new android.app.AlertDialog.Builder(this)
                .setTitle(en ? "Download over" : "下载网络")
                .setSingleChoiceItems(items, cur, (d, which) -> {
                    UpdatePrefs.setWifiOnly(this, vals[which]);
                    d.dismiss();
                    toast(en ? "New versions will download over: " + items[which]
                            : "以后新版下载网络：" + items[which]);
                    buildUi();
                })
                .setNegativeButton(en ? "Cancel" : "取消", null)
                .show();
    }

    private void buildDisplayGroup() {
        groupTitle(Strings.grpDisplay());
        row(Strings.rowColumns(), null, arrowBtn("›"), v -> dialogColumns());
        row(Strings.rowAppearance(), themeName(), arrowBtn("›"), v -> {
            String[] items = {Strings.themeFollow(), Strings.themeLight(), Strings.themeDark()};
            String[] vals = {"auto", "light", "dark"};
            int cur = "light".equals(Ui.themePref(this)) ? 1
                    : "dark".equals(Ui.themePref(this)) ? 2 : 0;
            new AlertDialog.Builder(this)
                    .setTitle(Strings.rowAppearance())
                    .setSingleChoiceItems(items, cur, (d, which) -> {
                        Ui.setThemePref(this, vals[which]);
                        d.dismiss();
                        recreate();
                    })
                    .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                    .show();
        });
        row(Strings.rowLanguage(), langName(), arrowBtn("›"), v -> {
            String[] items = {Strings.langFollow(), Strings.langZh(), Strings.langEn()};
            String[] vals = {"auto", "zh", "en"};
            int cur = "zh".equals(Ui.langPref(this)) ? 1
                    : "en".equals(Ui.langPref(this)) ? 2 : 0;
            new AlertDialog.Builder(this)
                    .setTitle(Strings.rowLanguage())
                    .setSingleChoiceItems(items, cur, (d, which) -> {
                        Ui.setLangPref(this, vals[which]);
                        d.dismiss();
                        recreate();
                    })
                    .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                    .show();
        });
        row(Strings.en() ? "Habit display window" : "习惯显示口径",
                Strings.en() ? "Which window the counts on habit cards use. Your pick, synced via cloud"
                        : "习惯页卡片上的次数按哪个时段来数。你的个人设置，存云端同步",
                arrowBtn(HabitDisplay.label(HabitDisplay.scope(this)) + " ›"),
                v -> pickHabitDisplay());
    }


    /** 习惯显示口径四选一（v1.28.0）：写本地＋回写云端在 HabitDisplay.setScope 里。 */
    private void pickHabitDisplay() {
        final String[] vals = {HabitDisplay.SCOPE_TODAY, HabitDisplay.SCOPE_WEEK,
                HabitDisplay.SCOPE_LAST_WEEK, HabitDisplay.SCOPE_MONTH};
        String[] items = new String[vals.length];
        int cur = 1;
        for (int i = 0; i < vals.length; i++) {
            items[i] = HabitDisplay.label(vals[i]);
            if (vals[i].equals(HabitDisplay.scope(this))) cur = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.en() ? "Habit display window" : "习惯显示口径")
                .setSingleChoiceItems(items, cur, (d, which) -> {
                    HabitDisplay.setScope(this, vals[which]);
                    d.dismiss();
                    toast(Strings.en() ? "Habit cards now count: " + items[which]
                            : "习惯卡片改按「" + items[which] + "」口径显示");
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    // ---------------- 守卫页（v1.83.0）：难度与配额置顶，其后是处置与守卫本体 ----------------

    private void buildGuardPage() {
        // 守卫难度三档（v1.83.0）：缺省中等，用户定案；困难档每日宽限配额紧随其后
        row(Strings.setGuardDifficulty(), null,
                arrowBtn(difficultyName(ScreenGuardPrefs.guardDifficulty(this)) + " ›"),
                v -> pickDifficulty());
        row(Strings.setHardQuota(), Strings.setHardQuotaSub(),
                arrowBtn(ScreenGuardPrefs.hardGraceQuota(this) + (Strings.en() ? "" : " 次") + " ›"),
                v -> pickHardQuota());
        // 分神处置（v1.80.0）：宽限到点后三档，与问询页选择行读写同一份设置
        {
            String cur = ScreenGuardPrefs.graceAction(this);
            row(Strings.setGraceAction(), null,
                    arrowBtn(graceActionShort(cur) + " ›"), v -> pickGraceAction());
        }
        // 暂停时长（v1.80.0 立、v1.83.0 改名）：固定 3 分钟，只显示不设项
        row(Strings.setBlockLen(), null, null, null);
        // 提前解封（v1.80.0）：只在正被暂停时出现（必保入口，仍在本页）；每天限 1 次
        if (AppBlock.isActive(this)) {
            String blockedName = AppLister.labelOf(this, AppBlock.activePkg(this));
            if (ScreenGuardPrefs.unblockUsedToday(this)) {
                row(Strings.setUnblock(),
                        blockedName + " · " + Strings.unblockUsed(), null, null);
            } else {
                row(Strings.setUnblock(), blockedName,
                        arrowBtn(Strings.unblockBtn() + " ›"), v -> {
                            AppBlock.clear(this);
                            ScreenGuardPrefs.markUnblockUsed(this);
                            toast(Strings.unblockedToast());
                            buildUi();
                        });
            }
        }
        boolean ready = FocusGuard.detectorReady(this);
        row(Strings.rowFocusGuard(),
                Strings.rowFocusGuardSub() + "\n"
                        + (ready ? Strings.focusReady() : Strings.focusNotReady()),
                arrowBtn("›"), v -> startActivity(new Intent(this, PermActivity.class)));
        Switch sg = mkSwitch(ScreenGuardPrefs.enabled(this));
        sg.setOnCheckedChangeListener((b, on) -> {
            if (on) {
                // v1.21.4：模型按需下载后，开守卫先过闸门——模型没下好先弹下载引导，不直接开
                GuardEnableGate.tryEnable(this, () -> toast(Strings.en()
                        ? "Screen content guard on: screenshots come only from the accessibility channel"
                        : "屏幕内容守卫已打开：截图只走无障碍通道"));
            } else {
                ScreenGuardPrefs.setEnabled(this, false);
                KnowDoAccessibilityService.onTimerStopped(this);
                toast(Strings.en() ? "Screen content guard off" : "屏幕内容守卫已关闭");
            }
            buildUi();
        });
        row(Strings.rowScreenGuard(), Strings.en() ? "Details live in Permissions"
                : "细项在权限页里", sg, null);
        row(Strings.guardWhitelist(), Strings.guardWhitelistSub(),
                arrowBtn(Strings.guardWhitelistCount(GuardWhitelist.all(this).size()) + " ›"),
                v -> startActivity(new Intent(this, GuardWhitelistActivity.class)));
        row(Strings.workEnv(), Strings.workEnvSub(),
                arrowBtn(Strings.guardWhitelistCount(WorkEnv.names(this).size()) + " ›"),
                v -> startActivity(new Intent(this, WorkEnvActivity.class)));
        // 任务衔接守卫（v1.10.0）：只存本地（IdleGuard prefs），不进同步；关掉时看门狗整体停用
        Switch ng = mkSwitch(IdleGuard.enabled(this));
        ng.setOnCheckedChangeListener((b, on) -> {
            IdleGuard.setEnabled(this, on);
            toast(on ? (Strings.en() ? "Next-task guard on" : "任务衔接守卫已打开：空档时会全屏问下一个任务")
                    : (Strings.en() ? "Next-task guard off" : "任务衔接守卫已关闭：空档时不再自动弹出（暂停规则不受影响）"));
        });
        row(Strings.rowNextGuard(), Strings.rowNextGuardSub(), ng, null);
        buildEndTierRows();
    }

    // ---------------- 结束难度全局设置（issue #24） ----------------
    // 轻档次数/每次上限＋不定型停留阈值：一份全局设置，EndPrefs 存本地＋云端同步
    private void buildEndTierRows() {
        groupTitle(Strings.settingsTierTitle());
        EndPrefs.Snapshot ep = EndPrefs.snapshot(this);
        row(Strings.settingsLightMax(), null,
                arrowBtn(ep.lightMax + (Strings.en() ? "" : " 次") + " ›"),
                v -> pickLightMax(ep));
        row(Strings.settingsLightCap(), null,
                arrowBtn((ep.capPct == 0 ? Strings.settingsCapUnlimited() : ep.capPct + "%") + " ›"),
                v -> pickLightCap(ep));
        row(Strings.settingsDwell(), null,
                arrowBtn(ep.dwellMin + (Strings.en() ? " min" : " 分钟") + " ›"),
                v -> pickDwell(ep));
    }

    private void pickLightMax(final EndPrefs.Snapshot ep) {
        final int[] vals = {1, 2, 3, 4, 5};
        String[] labels = new String[vals.length];
        int checked = 2;
        for (int i = 0; i < vals.length; i++) {
            labels[i] = String.valueOf(vals[i]) + (Strings.en() ? "" : " 次");
            if (vals[i] == ep.lightMax) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.settingsLightMax())
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    EndPrefs.save(this, vals[which], ep.capPct, ep.dwellMin);
                    AccountUi.runSync(this, store, null, false);
                    d.dismiss();
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    private void pickLightCap(final EndPrefs.Snapshot ep) {
        final int[] vals = {0, 25, 50, 75, 100};
        String[] labels = new String[vals.length];
        int checked = 0;
        for (int i = 0; i < vals.length; i++) {
            labels[i] = vals[i] == 0 ? Strings.settingsCapUnlimited() : vals[i] + "%";
            if (vals[i] == ep.capPct) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.settingsLightCap())
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    EndPrefs.save(this, ep.lightMax, vals[which], ep.dwellMin);
                    AccountUi.runSync(this, store, null, false);
                    d.dismiss();
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    private void pickDwell(final EndPrefs.Snapshot ep) {
        final int[] vals = {3, 6, 10};
        String[] labels = new String[vals.length];
        int checked = 1;
        for (int i = 0; i < vals.length; i++) {
            labels[i] = String.valueOf(vals[i]) + (Strings.en() ? " min" : " 分钟");
            if (vals[i] == ep.dwellMin) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.settingsDwell())
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    EndPrefs.save(this, ep.lightMax, ep.capPct, vals[which]);
                    AccountUi.runSync(this, store, null, false);
                    d.dismiss();
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    /** 守卫难度三选（v1.83.0）：弹窗选择器，仿 pickGraceAction，选后写设置并重绘。 */
    private void pickDifficulty() {
        final String[] vals = {ScreenGuardPrefs.DIFF_EASY, ScreenGuardPrefs.DIFF_MEDIUM,
                ScreenGuardPrefs.DIFF_HARD};
        String[] labels = {Strings.diffEasy(), Strings.diffMedium(), Strings.diffHard()};
        String cur = ScreenGuardPrefs.guardDifficulty(this);
        int checked = 1;
        for (int i = 0; i < vals.length; i++) if (vals[i].equals(cur)) checked = i;
        new AlertDialog.Builder(this)
                .setTitle(Strings.setGuardDifficulty())
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    ScreenGuardPrefs.setGuardDifficulty(this, vals[which]);
                    d.dismiss();
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    /** 困难档每日宽限配额（v1.83.0）：{0,1,2,3,5} 五选，选后写设置并重绘。 */
    private void pickHardQuota() {
        final int[] vals = {0, 1, 2, 3, 5};
        String[] labels = new String[vals.length];
        int cur = ScreenGuardPrefs.hardGraceQuota(this);
        int checked = 1;
        for (int i = 0; i < vals.length; i++) {
            labels[i] = String.valueOf(vals[i]) + (Strings.en() ? "" : " 次");
            if (vals[i] == cur) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.setHardQuota())
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    ScreenGuardPrefs.setHardGraceQuota(this, vals[which]);
                    d.dismiss();
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    // ---------------- 判定与名单页（v1.83.0） ----------------

    private void buildJudgePage() {
        // 语义判定（v1.21.4）：粗判拿不准时先本地预筛、再云端终判；关掉只本地判、数据不出手机
        Switch sem = mkSwitch(ScreenGuardPrefs.semanticEnabled(this));
        sem.setOnCheckedChangeListener((b, on) -> {
            ScreenGuardPrefs.setSemanticEnabled(this, on);
            toast(on ? (Strings.en() ? "Semantic verdicts on" : "语义判定已打开")
                    : (Strings.en() ? "Semantic verdicts off: on-device judging only, nothing leaves the phone"
                    : "语义判定已关闭：只用手机本地判定，任何数据都不出手机"));
        });
        row(Strings.en() ? "Semantic verdicts" : "语义判定",
                Strings.en() ? "When the guard can't decide, the cloud AI makes the final call while "
                        + "you're online (masked text only, never an image), and the on-device model "
                        + "steps in when you're offline. Turn it off and judging stays fully on-device"
                        : "守卫拿不准时，有网由云端 AI 终判（只发打码后的文字，绝不发图），没网时"
                        + "本地小模型兜底；关掉则只用本地判定，数据不出手机",
                sem, null);
        Switch ns = mkSwitch(ScreenGuardPrefs.nsfwOneShot(this));
        ns.setOnCheckedChangeListener((b, on) -> {
            ScreenGuardPrefs.setNsfwOneShot(this, on);
            toast(on ? (Strings.en() ? "NSFW now triggers on the first hit" : "黄色类改为一张即触发")
                    : (Strings.en() ? "NSFW back to two confirmations" : "黄色类恢复两次确认"));
        });
        row(Strings.rowNsfwOneShot(), null, ns, null);
        // 任务软件名单（v1.26.0）：关了不发名单生成请求、不按名单放行（v1.94.0 起无黑名单）
        Switch al = mkSwitch(ScreenGuardPrefs.appListsEnabled(this));
        al.setOnCheckedChangeListener((b, on) -> {
            ScreenGuardPrefs.setAppListsEnabled(this, on);
            toast(on ? (Strings.en() ? "App lists on" : "任务软件名单已打开")
                    : (Strings.en() ? "App lists off: no requests, no list-based inquiries"
                    : "任务软件名单已关闭：不再发名单请求，也不再按名单弹问询"));
        });
        row(Strings.en() ? "Per-task app lists" : "任务软件名单",
                Strings.en() ? "When a task starts, your frequently used apps are sorted into "
                        + "white / grey for that task in the background (no blacklist since v1.94.0). "
                        + "Whitelisted apps never trigger focus-rule inquiries; the guard judges by screen content instead"
                        : "开始任务时，常用软件会被按这个任务分成白、灰两档（在后台生成，v1.94.0 起没有黑名单）。"
                        + "白名单软件不再触发专注规则问询，守卫改看屏幕内容判定。在任务详情里点「软件名单」查看和改档",
                al, null);
        row(Strings.en() ? "Model downloads" : "模型下载",
                Strings.en() ? "Guard models are downloaded on demand, not packed into the app"
                        : "守卫用的模型按需下载，不再装进安装包",
                arrowBtn("›"), v -> startActivity(new Intent(this, ModelActivity.class)));
        // 测试者模式（内部 key diag_mode，v1.24.1 由暂名「测试模式」正式改名，用户钦定）：
        // 给愿意帮忙 debug、检查软件错误的用户用的模式，与守卫测试模式是两回事
        Switch dg = mkSwitch(ScreenGuardPrefs.diagMode(this));
        dg.setOnCheckedChangeListener((b, on) -> {
            ScreenGuardPrefs.setDiagMode(this, on);
            CrashReporter.setDiagMode(on);
            TestPanel.ensure(this); // 开：出测试面板小标签；关：收掉
            toast(on ? (Strings.en() ? "Tester mode on: internal errors pop up with their status codes"
                            : "测试者模式已打开：内部报错会弹悬浮窗亮出状态码")
                    : (Strings.en() ? "Tester mode off" : "测试者模式已关闭"));
            buildUi(); // 显示/隐藏下方「测试崩溃上报」行
        });
        row(Strings.en() ? "Tester mode" : "测试者模式",
                Strings.en() ? "For people helping debug and check the app for errors: verdicts show "
                        + "where each call came from, and internal errors pop up in a small overlay "
                        + "with their HTTP status and reason for about five seconds. A small \"Test\" "
                        + "tab on the right edge lists what to test in this version: tick ✓, ✗ with a note, or Skip"
                        : "打开后，判定结果会显示来源等诊断信息；软件内部报错还会额外弹一个"
                        + "悬浮窗（约 5 秒），把状态码和原因亮出来，方便帮忙查错。还会出一个"
                        + "贴在右边的「测」字小标签，列出这一版要测的，逐条点 ✓、跳过，或 ✗ 并写一句",
                dg, null);
        if (ScreenGuardPrefs.diagMode(this)) {
            row(Strings.crashTestRow(), Strings.crashTestSub(), arrowBtn("›"), v -> {
                if (!CrashReporter.isReady()) {
                    toast(Strings.crashTestNotReady());
                    return;
                }
                new AlertDialog.Builder(this)
                        .setTitle(Strings.crashTestTitle())
                        .setMessage(Strings.crashTestMsg())
                        .setPositiveButton(Strings.crashTestGo(),
                                (d, w) -> CrashReporter.triggerTestCrash())
                        .setNegativeButton(Strings.crashTestCancel(), null)
                        .show();
            });
        }
    }

    // ---------------- 提醒页其余行（v1.83.0；晨间组由 buildMorningGroup 先行渲染） ----------------

    private void buildRemindRows() {
        // 提示页重弹间隔（v1.26.3）：全屏提示页被划走、还没处理完时隔多久弹回来；
        // 一个数值四处共用（晨间门重弹／守卫问询重拉／空档选任务页重拉／静音叫回），
        // 存本地＋云端 user_state.prompt_repop 同步（PromptRepop）
        row(Strings.en() ? "Prompt re-pop interval" : "提示页重弹间隔",
                Strings.en() ? "When you swipe a full-screen prompt away without finishing it "
                        + "(morning check-in, guard inquiry, next-task page, silent pause call-back), "
                        + "how long before it pops back. Your pick, synced via cloud"
                        : "全屏提示页（晨间页、守卫问询、选下一个任务、静音叫回）被划走、还没处理完时，"
                        + "隔多久再弹回来。你的个人设置，存云端同步",
                arrowBtn(PromptRepop.label(PromptRepop.seconds(this)) + " ›"), v -> pickRepop());
        buildIdleNagRows();
        buildScreenOffRows();
    }

    // ---------------- 熄屏时提醒（v2.17.0）：只存本地 prefs，本版不上云 ----------------

    private void buildScreenOffRows() {
        groupTitle(Strings.screenOffGrp());
        row(Strings.screenOffDesc(), null, null, null);
        Switch snd = mkSwitch(ScreenOffPolicy.soundAllowed(this));
        snd.setOnCheckedChangeListener((b, on) -> ScreenOffPolicy.setSoundAllowed(this, on));
        row(Strings.screenOffSound(), null, snd, null);
        Switch vib = mkSwitch(ScreenOffPolicy.vibrateAllowed(this));
        vib.setOnCheckedChangeListener((b, on) -> ScreenOffPolicy.setVibrateAllowed(this, on));
        row(Strings.screenOffVibrate(), null, vib, null);
    }


    // ---------------- 黄图问责邮件（v1.28.0 feature 7） ----------------
    // 守卫「截图从不上传」红线的唯一例外：终判黄图且开关开时，只把端侧打码图
    // 发给用户自设的问责邮箱（发送链 AccountabilityMailer，服务端防滥发）。

    private void buildAccountabilityRows() {
        boolean en = Strings.en();
        Accountability.ensureAuthorPrefill(this);
        groupTitle(en ? "NSFW accountability mail" : "黄图问责邮件");
        // 醒目说明（用户亲定原文，一字不改）：朱砂红粗体整行放，谁打开都先看见
        TextView notice = new TextView(this);
        notice.setText(Accountability.NOTICE);
        notice.setTextSize(13);
        notice.setTextColor(Ui.accent(this));
        notice.setTypeface(notice.getTypeface(), Typeface.BOLD);
        notice.setPadding(0, dp(2), 0, dp(6));
        root.addView(notice);
        Switch am = mkSwitch(Accountability.enabled(this));
        am.setOnCheckedChangeListener((b, on) -> {
            Accountability.setEnabled(this, on);
            toast(on ? (en ? "Accountability mail on: final NSFW verdicts send a blurred screenshot to your contacts"
                            : "黄图问责邮件已打开：守卫终判黄图时会把打码截图发给问责邮箱")
                    : (en ? "Accountability mail off" : "黄图问责邮件已关闭"));
            buildUi();
        });
        row(en ? "Accountability mail" : "黄图问责邮件",
                en ? "When the screen guard's final verdict is sexual content, the screenshot — "
                        + "blurred and downscaled on the phone, never the original — goes to your "
                        + "accountability contacts. At most one mail per 10 minutes, five a day"
                        : "屏幕内容守卫终判为黄色内容时，把当场在手机上打码（重度模糊＋降分辨率）的截图"
                        + "发到问责邮箱；原图从不保存、从不上传。同类事件 10 分钟内只发一封、每天最多 5 封",
                am, null);
        final List<String> recips = Accountability.recipients(this);
        StringBuilder recipText = new StringBuilder();
        for (String r : recips) {
            if (recipText.length() > 0) recipText.append("、");
            recipText.append(r);
        }
        row(en ? "Accountability contacts" : "问责邮箱",
                recips.isEmpty() ? (en ? "Not set yet" : "还没填") : recipText.toString(),
                arrowBtn("›"), v -> editRecipients());
        row(en ? "Mail subject" : "邮件标题", Accountability.subject(this),
                arrowBtn("›"), v -> editMailSubject());
        row(en ? "Mail body" : "邮件正文",
                en ? "{time} and {task} in the text are replaced when sending"
                        : "正文里的 {时间}、{任务} 会在发送时换成实际时间和任务名",
                arrowBtn("›"), v -> editMailBody());
    }

    private void editRecipients() {
        final EditText input = new EditText(this);
        input.setText(Accountability.recipientsText(this));
        input.setHint(Strings.en() ? "One email per line" : "一行一个邮箱");
        input.setMinLines(3);
        input.setGravity(Gravity.TOP);
        input.setTextSize(16);
        input.setTextColor(Ui.text(this));
        input.setHintTextColor(Ui.sub(this));
        new AlertDialog.Builder(this)
                .setTitle(Strings.en() ? "Accountability contacts" : "问责邮箱")
                .setView(input)
                .setPositiveButton(Strings.en() ? "Save" : "保存", (d, w) -> {
                    Accountability.setRecipients(this, input.getText().toString());
                    toast(Strings.en() ? "Saved" : "已保存");
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    private void editMailSubject() {
        final EditText input = new EditText(this);
        input.setText(Accountability.subject(this));
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setTextColor(Ui.text(this));
        new AlertDialog.Builder(this)
                .setTitle(Strings.en() ? "Mail subject" : "邮件标题")
                .setView(input)
                .setPositiveButton(Strings.en() ? "Save" : "保存", (d, w) -> {
                    Accountability.setSubject(this, input.getText().toString());
                    toast(Strings.en() ? "Saved" : "已保存");
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    private void editMailBody() {
        final EditText input = new EditText(this);
        input.setText(Accountability.body(this));
        input.setMinLines(5);
        input.setGravity(Gravity.TOP);
        input.setTextSize(16);
        input.setTextColor(Ui.text(this));
        new AlertDialog.Builder(this)
                .setTitle(Strings.en() ? "Mail body" : "邮件正文")
                .setView(input)
                .setPositiveButton(Strings.en() ? "Save" : "保存", (d, w) -> {
                    Accountability.setBody(this, input.getText().toString());
                    toast(Strings.en() ? "Saved" : "已保存");
                    buildUi();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    // ---------------- 空档催促（v1.14.0）：个人设置，存本地＋云端 user_state.idle_nag 同步 ----------------

    private void buildIdleNagRows() {
        boolean en = Strings.en();
        groupTitle(en ? "Idle nagging" : "空档催促");
        Switch master = mkSwitch(IdleNag.enabled(this));
        master.setOnCheckedChangeListener((b, on) -> {
            IdleNag.setEnabled(this, on);
            afterNagChanged();
        });
        row(en ? "Nag me when idle" : "空档时催我",
                en ? "Your settings, synced via cloud — phone and computer share them"
                        : "你的个人设置，存云端同步，手机与电脑共用一份",
                master, null);
        final String p = IdleNag.profile(this);
        row(en ? "Intensity" : "强度档位", IdleNag.rhythmText(this),
                arrowBtn(IdleNag.profileName(p) + " ›"), v -> pickProfile());
        if (IdleNag.GENTLE.equals(p)) return; // 温和＝什么都不发生，没有可调项
        row(en ? "Minutes idle before nagging" : "几分钟没任务算空档",
                null, arrowBtn(IdleNag.idleMinutes(this) + (en ? " min" : " 分钟")),
                v -> editNagNumber("idle_minutes", en ? "Minutes idle before nagging" : "几分钟没任务算空档",
                        IdleNag.idleMinutes(this), 1, 120, en ? " min" : " 分钟"));
        if (IdleNag.STRICT.equals(p) || IdleNag.CUSTOM.equals(p)) {
            row(en ? "Seconds each round rings" : "每轮响多久",
                    null, arrowBtn(IdleNag.ringSeconds(this) + (en ? " sec" : " 秒")),
                    v -> editNagNumber("ring_seconds", en ? "Seconds each round rings" : "每轮响多久（秒）",
                            IdleNag.ringSeconds(this), 5, 600, en ? " sec" : " 秒"));
        }
        // 每轮先震动多久（v1.19.0 staging）：标准/严格/自定义都有震动段，都可调（0＝不震动）
        row(en ? "Seconds each round vibrates first" : "每轮先震动多久",
                en ? "Vibration comes before any sound — a silent first step"
                        : "每轮先震动不出声，无反应才进入声音段",
                arrowBtn(IdleNag.vibrateSeconds(this) + (en ? " sec" : " 秒")),
                v -> editNagNumber("vibrate_seconds", en ? "Seconds each round vibrates first" : "每轮先震动多久（秒）",
                        IdleNag.vibrateSeconds(this), 0, 300, en ? " sec" : " 秒"));
        // 注：first_repeat_minutes 字段仍在数据里保留兼容，但 v1.19.0 staging 起轮间隔
        // 统一走 repeat_minutes，该参数不再单独生效，故设置页不再给它编辑行（免得改了没反应）。
        row(en ? "Gap between rounds" : "每隔几分钟一轮",
                null, arrowBtn(IdleNag.repeatMinutes(this) + (en ? " min" : " 分钟")),
                v -> editNagNumber("repeat_minutes", en ? "Gap between later rounds" : "之后每隔几分钟",
                        IdleNag.repeatMinutes(this), 1, 120, en ? " min" : " 分钟"));
        if (IdleNag.STANDARD.equals(p)) {
            row(en ? "Max rounds" : "最多催几轮",
                    en ? "Then it stays quiet until a new idle gap" : "到上限就安静，直到下一次空档",
                    arrowBtn(String.valueOf(IdleNag.maxRounds(this))),
                    v -> editNagNumber("max_rounds", en ? "Max rounds" : "最多催几轮",
                            IdleNag.maxRounds(this), 1, 20, ""));
        }
        if (IdleNag.CUSTOM.equals(p)) {
            int mr = IdleNag.maxRounds(this);
            String strat = mr == 0 ? (en ? "Don't nag" : "不催")
                    : mr < 0 ? (en ? "Until I start a task" : "无限，直到开始任务")
                    : (en ? "At most " + mr + " rounds" : "最多 " + mr + " 轮");
            row(en ? "Repeat strategy" : "重复策略", null, arrowBtn(strat + " ›"), v -> pickStrategy());
            if (mr > 0) {
                row(en ? "Max rounds" : "最多催几轮", null,
                        arrowBtn(String.valueOf(mr)),
                        v -> editNagNumber("max_rounds", en ? "Max rounds" : "最多催几轮", mr, 1, 20, ""));
            }
        }
        // 声音只属严格与自定义；标准档只注明没有声音
        if (IdleNag.STRICT.equals(p) || IdleNag.CUSTOM.equals(p)) {
            Switch snd = mkSwitch(IdleNag.sound(this));
            snd.setOnCheckedChangeListener((b, on) -> {
                IdleNag.setSound(this, on);
                afterNagChanged();
            });
            row(en ? "Sound" : "出声", en ? "Birdsong alarm, fades in" : "鸟鸣渐强，走闹钟通道", snd, null);
        } else if (IdleNag.STANDARD.equals(p)) {
            row(en ? "Sound" : "声音", en ? "The standard level has no sound — popup only"
                    : "标准档没有声音，只弹页面", null, null);
        }
    }

    /** 设置改完：行为层按新参数重排当前周期，页面重画，并后台同步一次回写云端。 */
    private void afterNagChanged() {
        IdleAlarm.reevaluate(this);
        EndNag.reevaluate(this); // 结束页催促同吃这套档位（v1.21.1）：关掉/转温和立即停链
        buildUi();
        AccountUi.runSync(this, store, this::buildUi, false);
    }

    private void pickProfile() {
        boolean en = Strings.en();
        String[] items = en
                ? new String[]{"Gentle — a task ends, and that's it. No nagging.",
                        "Standard — reminds you, but at most a few rounds. No sound.",
                        "Strict — keeps reminding (with sound) until you start a task.",
                        "Custom — your own strategy and numbers."}
                : new String[]{"温和 — 任务结束就结束，不催你",
                        "标准 — 催，但最多几轮就安静；不出声",
                        "严格 — 每隔几分钟出声催你，直到你开始任务",
                        "自定义 — 重复策略和每个数字自己定"};
        new AlertDialog.Builder(this)
                .setTitle(en ? "Intensity" : "强度档位")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: IdleNag.applyProfile(this, IdleNag.GENTLE); break;
                        case 1: IdleNag.applyProfile(this, IdleNag.STANDARD); break;
                        case 2: IdleNag.applyProfile(this, IdleNag.STRICT); break;
                        default: IdleNag.enterCustom(this); break;
                    }
                    afterNagChanged();
                })
                .setNegativeButton(en ? "Cancel" : "取消", null)
                .show();
    }

    /** 提示页重弹间隔四档选一（v1.26.3）：写本地＋回写云端在 PromptRepop.setSeconds 里。 */
    private void pickRepop() {
        boolean en = Strings.en();
        final int[] secs = {15, 30, 60, 300};
        String[] items = new String[secs.length];
        for (int i = 0; i < secs.length; i++) items[i] = PromptRepop.label(secs[i]);
        new AlertDialog.Builder(this)
                .setTitle(en ? "Prompt re-pop interval" : "提示页重弹间隔")
                .setItems(items, (d, which) -> {
                    PromptRepop.setSeconds(this, secs[which]);
                    toast(en ? "Prompts will pop back after " + PromptRepop.label(secs[which])
                            : "提示页划走后 " + PromptRepop.label(secs[which]) + "再弹回来");
                    buildUi();
                })
                .setNegativeButton(en ? "Cancel" : "取消", null)
                .show();
    }

    // 分神处置短名（v1.80.0）：设置行右侧显示当前值用
    private static String graceActionShort(String act) {
        if (ScreenGuardPrefs.ACTION_QUIT.equals(act)) return Strings.graceActQuit();
        if (ScreenGuardPrefs.ACTION_BACKGROUND.equals(act)) return Strings.graceActBg();
        return Strings.graceActBlock();
    }

    /** 分神处置三选（v1.80.0）：仿 pickRepop 的弹窗选择器，选后写设置并整页重绘。 */
    private void pickGraceAction() {
        final String[] acts = {ScreenGuardPrefs.ACTION_QUIT, ScreenGuardPrefs.ACTION_BACKGROUND,
                ScreenGuardPrefs.ACTION_BLOCK};
        String[] labels = {Strings.graceActQuit(), Strings.graceActBg(), Strings.graceActBlock()};
        String cur = ScreenGuardPrefs.graceAction(this);
        int checked = 0;
        for (int i = 0; i < acts.length; i++) if (acts[i].equals(cur)) checked = i;
        new AlertDialog.Builder(this)
                .setTitle(Strings.setGraceAction())
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    ScreenGuardPrefs.setGraceAction(this, acts[which]);
                    d.dismiss();
                    buildUi(); // 整页重绘，右侧值更新
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    private void pickStrategy() {
        boolean en = Strings.en();
        String[] items = en
                ? new String[]{"Don't nag", "Limited rounds", "Until I start a task"}
                : new String[]{"不催", "有限轮数", "无限，直到开始任务"};
        new AlertDialog.Builder(this)
                .setTitle(en ? "Repeat strategy" : "重复策略")
                .setItems(items, (d, which) -> {
                    if (which == 0) IdleNag.setCustomMaxRounds(this, 0);
                    else if (which == 2) IdleNag.setCustomMaxRounds(this, -1);
                    else {
                        int mr = IdleNag.maxRounds(this);
                        IdleNag.setCustomMaxRounds(this, mr > 0 ? mr : 3);
                    }
                    afterNagChanged();
                })
                .setNegativeButton(en ? "Cancel" : "取消", null)
                .show();
    }

    private void editNagNumber(final String key, String title, int current,
                               final int min, final int max, String unit) {
        final EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(current));
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton(Strings.en() ? "Save" : "保存", (d, w) -> {
                    int val = current;
                    try { val = Integer.parseInt(input.getText().toString().trim()); } catch (Exception ignored) { }
                    val = Math.max(min, Math.min(max, val));
                    IdleNag.editParam(this, key, val);
                    afterNagChanged();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    // ---------------- 通用组 ----------------

    private void buildGeneralGroup() {
        groupTitle(Strings.grpGeneral());
        Switch fw = mkSwitch(FloatingWindow.enabled(this));
        fw.setOnCheckedChangeListener((b, on) -> {
            FloatingWindow.setEnabled(this, on);
            if (on) FloatService.start(this);
            toast(on ? (Strings.en() ? "Floating window on" : "悬浮窗已打开")
                    : (Strings.en() ? "Floating window off" : "悬浮窗已关闭"));
        });
        row(Strings.rowFloatWin(), null, fw, null);
        row(Strings.rowPerms(), null, arrowBtn("›"),
                v -> startActivity(new Intent(this, PermActivity.class)));
        row(Strings.rowLog(), null, arrowBtn("›"),
                v -> startActivity(new Intent(this, LogActivity.class)));
        // AI 对话记录清除（v1.22.0）：对话只存本机，设置里一键全清
        row(Strings.en() ? "Clear AI chats" : "清除 AI 对话记录",
                Strings.en() ? "Chats are stored only on this phone and never uploaded; clearing removes them for good"
                        : "对话只存这台手机、从不上云；清除了就找不回来",
                arrowBtn("›"),
                v -> new AlertDialog.Builder(this)
                        .setTitle(Strings.en() ? "Clear all AI chats?" : "清除全部 AI 对话记录？")
                        .setMessage(Strings.en() ? "Every task chat and the general chat will be removed from this phone"
                                : "每个任务的对话和通用对话都会从这台手机上删掉")
                        .setPositiveButton(Strings.en() ? "Clear" : "清除", (d, w) -> {
                            ChatStore.clearAll(this);
                            toast(Strings.en() ? "AI chats cleared" : "AI 对话记录已清除");
                        })
                        .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                        .show());
        row(Strings.help(), null, arrowBtn("›"),
                v -> startActivity(new Intent(this, HelpActivity.class)));
        // 建议设置（v1.19.0）：常设入口，随时复查六项系统开关（电池/悬浮窗/无障碍/全屏通知/精确闹钟/通知）
        row(Strings.en() ? "Suggested settings" : "建议设置",
                Strings.en() ? "Six system switches the guards rely on — all optional, all checkable here"
                        : "守卫们靠的六项系统开关：都是建议不是门槛，随时来这里复查",
                arrowBtn("›"),
                v -> startActivity(new Intent(this, SuggestedSettingsActivity.class)));
        // 更新日志与关于自 v1.83.0 起挪到「更新与关于」二级页（buildUpdateExtraRows）
    }
}
