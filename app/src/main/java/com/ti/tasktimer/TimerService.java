package com.ti.tasktimer;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * 倒计时前台服务。
 * 主触发：服务内每 250ms 对照绝对时间点检查；兜底：AlarmManager 精确闹钟（进程被杀也能触发）。
 * 两条路都汇入 dispatch()，用 halfFired/endFired 标记保证每个点只弹一次。
 */
public class TimerService extends Service {
    public static final String ACTION_START = "com.ti.tasktimer.START";
    /** 跨设备镜像启动：只落 TimerState + 前台/闹钟/tick，不开 SessionLog、不重置守卫、不启屏幕采样。 */
    public static final String ACTION_MIRROR = "com.ti.tasktimer.MIRROR";
    public static final String ACTION_STOP = "com.ti.tasktimer.STOP";
    public static final String ACTION_EXTEND = "com.ti.tasktimer.EXTEND";
    public static final String ACTION_PAUSE = "com.ti.tasktimer.PAUSE";
    public static final String ACTION_PAUSE_REMIND = "com.ti.tasktimer.PAUSE_REMIND";
    public static final String ACTION_RESUME = "com.ti.tasktimer.RESUME";
    /** 子任务推进（v1.11.0）：当前子任务到点确认/跳过后，开始下一个子任务。 */
    public static final String ACTION_SUB_ADVANCE = "com.ti.tasktimer.SUB_ADVANCE";
    /** 子任务队列重建（v1.13.0）：计时/暂停中该任务的子任务被编辑，按最新列表重建队列并接管。 */
    public static final String ACTION_SUB_RESYNC = "com.ti.tasktimer.SUB_RESYNC";
    /** 计划时长对账平移（2026-11-29）：计时/暂停中任务的计划时长被改，按与基线之差平移计时投影。 */
    public static final String ACTION_DURATION_RESYNC = "com.ti.tasktimer.DURATION_RESYNC";
    /** 从暂停态打开结束检查页：先恢复再立刻到点，沿用既有 CheckActivity。 */
    public static final String ACTION_END_PAUSED = "com.ti.tasktimer.END_PAUSED";
    public static final String EXTRA_REASON = "pause_reason";
    public static final String EXTRA_EMOJI = "pause_emoji";
    public static final String EXTRA_SILENT = "pause_silent";
    public static final String EXTRA_DELAY_MS = "delay_ms";
    public static final String EXTRA_TOTAL_SEC = "total_sec";
    public static final String EXTRA_REMAIN_SEC = "remain_sec";
    /** 开始时按今日已用抵扣的剩余秒数（v1.21.1，仅 startTimerSmart 发出；>0 且 <total 才生效）。 */
    public static final String EXTRA_DEDUCT_REMAIN_SEC = "deduct_remain_sec";
    public static final String EXTRA_ADD_SEC = "add_sec";
    // issue #24：加时汇点凭证——granted=已过 ExtendFlow 全流程并记账；remote=远端已记账只平移
    public static final String EXTRA_GRANTED = "granted";
    public static final String EXTRA_REMOTE = "remote_extend";
    public static final String EXTRA_TASK_ID = "task_id";
    /** 跨设备跟随停止时带上（心法账本记 how=mirror）："stop"＝远端停了；"pause"＝远端暂停，由同步层自己记暂停。 */
    static final String EXTRA_MIRROR_STOP = "mirror_stop";
    public static final String EXTRA_TASK_TITLE = "task_title";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            handler.postDelayed(this, 250);
        }
    };
    // 计时对账（v1.13.0 子任务接管；2026-11-29 起含计划时长对账）：主页/悬浮窗的监听
    // 覆盖大多数情形，这里再注册一份，兜住「悬浮窗关着、主页已销毁」时计时中编辑
    // 经同步合并进来的子任务/时长变化
    private final TaskStore.ChangeListener storeListener = () -> TimerResync.check(this);

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        TaskStore.addChangeListener(storeListener);
    }

    public static void startTimer(Context c, int totalSec, String taskId, String taskTitle) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_TOTAL_SEC, totalSec);
        i.putExtra(EXTRA_TASK_ID, taskId);
        i.putExtra(EXTRA_TASK_TITLE, taskTitle);
        c.startForegroundService(i);
    }

    /**
     * 本地开始入口的统一抵扣收口（v1.21.1）：所有「用户亲手点开始」的入口（主页、悬浮窗、
     * 日历、选任务页、空档页、致谢页、开始提醒页）开始前先过这里——该任务今天已有累计
     * 已用、且未被完成/重置基线截断（StartBaseline）、且 0＜已用＜总时长时，按剩余时间
     * 接着倒数（EXTRA_DEDUCT_REMAIN_SEC → TimerState.startWithElapsed），并弹出与暂停恢复
     * 同款的「继续计时：X（剩余约 …）」提示。返回 true＝已按抵扣起表，调用方不要再走
     * 普通 startTimer、也不要再弹「开始计时」提示；返回 false＝照常全新开始（无已用、
     * 已用≥总时长、或带子任务的任务——子任务队列位置无法由总已用还原，不做抵扣）。
     * 不许走这里的路径：ACTION_MIRROR 跨设备镜像、同步 autoStart 远程开始（仍直调
     * startTimer），暂停槽恢复（有精确 remain，走 resumeTimer，不叠加抵扣）。
     */
    public static boolean startTimerSmart(Context c, TaskItem t) {
        if (c == null || t == null || t.id == null || t.id.isEmpty()) return false;
        if (t.hasSubtasks()) return false;
        if (EndTier.OPEN.equals(t.tier())) return false; // 不定型走正计时，不做抵扣
        // issue #24：抵扣口径与 ACTION_START 汇点一致——剩余＝计划＋当日加时−已用
        // （ExtendLedger 现算）；已用为 0 照旧全新开始；剩余≤0 时全新开始也会被
        // 汇点拒收，这里不代劳（堵 startTimerSmart 回落全时长的绕过口）
        long usedSec = ExtendLedger.usedSecForBudget(c, t);
        if (usedSec <= 0) return false;
        long remainL = ExtendLedger.remainingSec(c, t);
        if (remainL <= 0) return false;
        int remain = (int) Math.min(Integer.MAX_VALUE, remainL);
        int totalSec = (int) Math.min(Integer.MAX_VALUE, usedSec + remainL);
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_TOTAL_SEC, totalSec);
        i.putExtra(EXTRA_TASK_ID, t.id);
        i.putExtra(EXTRA_TASK_TITLE, t.title);
        i.putExtra(EXTRA_DEDUCT_REMAIN_SEC, remain);
        c.startForegroundService(i);
        android.widget.Toast.makeText(c, "继续计时：" + t.title + "（剩余约 "
                + (remain / 60) + " 分 " + (remain % 60) + " 秒）",
                android.widget.Toast.LENGTH_SHORT).show();
        return true;
    }

    public static void extendTimer(Context c, int addSec) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_EXTEND);
        i.putExtra(EXTRA_ADD_SEC, addSec);
        c.startForegroundService(i);
    }

    /** 已过 ExtendFlow 全流程（动机门＋下一步＋额度）并由其记账的加时（issue #24）。 */
    public static void extendTimerGranted(Context c, int addSec) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_EXTEND);
        i.putExtra(EXTRA_ADD_SEC, addSec);
        i.putExtra(EXTRA_GRANTED, true);
        c.startForegroundService(i);
    }

    /** 远端（Mac）已记账的加时：本机只平移、不重复记账（issue #24 R1）。 */
    public static void extendTimerRemote(Context c, int addSec) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_EXTEND);
        i.putExtra(EXTRA_ADD_SEC, addSec);
        i.putExtra(EXTRA_REMOTE, true);
        c.startForegroundService(i);
    }

    public static void stopTimer(Context c) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_STOP);
        c.startService(i);
    }

    /** 跨设备跟随停止（SbTimerSync 用）：行为与 stopTimer 相同，只是账本里记成远端的动作。 */
    static void stopTimerMirror(Context c, String why) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_STOP);
        i.putExtra(EXTRA_MIRROR_STOP, why);
        c.startService(i);
    }

    public static void pauseTimer(Context c) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_PAUSE);
        c.startService(i);
    }

    /** 暂停并约好多久后叫回（悬浮窗暂停菜单用）。 */
    public static void pauseWithReminder(Context c, long delayMs) {
        pauseWithReminder(c, delayMs, null, null, false);
    }

    /** 暂停并带目的（v1.11.0 暂停卡）：目的三件套经 intent 交给服务，在暂停落槽后写入暂停槽。 */
    public static void pauseWithReminder(Context c, long delayMs, String reason, String emoji, boolean silent) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_PAUSE_REMIND);
        i.putExtra(EXTRA_DELAY_MS, delayMs);
        if (reason != null) i.putExtra(EXTRA_REASON, reason);
        if (emoji != null) i.putExtra(EXTRA_EMOJI, emoji);
        i.putExtra(EXTRA_SILENT, silent);
        c.startService(i);
    }

    /** 子任务推进：开始下一个子任务（子任务检查页「下一个/跳过」用）。 */
    public static void advanceSubtask(Context c) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_SUB_ADVANCE);
        c.startForegroundService(i);
    }

    /**
     * 子任务队列重建请求（v1.13.0）：TimerResync 对账发现运行/暂停中任务的子任务变了才调。
     * 服务活着（计时中）走 startService 直达；服务没活（暂停中）把它拉起来处理完暂停槽
     * 重建后，onStartCommand 末尾会因不在计时而自行 stopSelf。
     */
    public static void resyncSubtasks(Context c, String taskId) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_SUB_RESYNC);
        i.putExtra(EXTRA_TASK_ID, taskId);
        c.startService(i);
    }

    /** 计划时长对账请求（2026-11-29）：TimerResync 对账发现计划总时长与基线不一致才调，落点同 resyncSubtasks 的串行纪律。 */
    public static void resyncDuration(Context c, String taskId) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_DURATION_RESYNC);
        i.putExtra(EXTRA_TASK_ID, taskId);
        c.startService(i);
    }

    /**
     * 镜像远端正在跑的倒计时（SbTimerSync 收到远端 timer_state 后调用）：
     * startedAtMs 是虚拟起点（结束点 − 总时长），绝对时间点与远端严格对齐，双端同一时刻到点。
     */
    public static void mirrorStart(Context c, int totalSec, long startedAtMs, long endAtMs,
                                   String taskId, String taskTitle) {
        mirrorStart(c, totalSec, startedAtMs, endAtMs, taskId, taskTitle, -1, null, null, 0, 0);
    }

    /** 镜像启动（带子任务状态，v1.11.0）：subIndex<0 表示远端任务没有子任务。 */
    public static void mirrorStart(Context c, int totalSec, long startedAtMs, long endAtMs,
                                   String taskId, String taskTitle,
                                   int subIndex, String subId, String subTitle, int subCount, long subEndAt) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_MIRROR);
        i.putExtra(EXTRA_TOTAL_SEC, totalSec);
        i.putExtra("started_at_ms", startedAtMs);
        i.putExtra("end_at_ms", endAtMs);
        i.putExtra(EXTRA_TASK_ID, taskId);
        i.putExtra(EXTRA_TASK_TITLE, taskTitle);
        i.putExtra("sub_index", subIndex);
        if (subId != null) i.putExtra("sub_id", subId);
        if (subTitle != null) i.putExtra("sub_title", subTitle);
        i.putExtra("sub_count", subCount);
        i.putExtra("sub_end_at", subEndAt);
        c.startForegroundService(i);
    }

    public static void resumeTimer(Context c, int totalSec, int remainSec, String taskId, String taskTitle) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_RESUME);
        i.putExtra(EXTRA_TOTAL_SEC, totalSec);
        i.putExtra(EXTRA_REMAIN_SEC, remainSec);
        i.putExtra(EXTRA_TASK_ID, taskId);
        i.putExtra(EXTRA_TASK_TITLE, taskTitle);
        c.startForegroundService(i);
    }

    /** 暂停中点「完成」：恢复计时并立刻把结束点设到现在，下一拍走结束检查页。 */
    public static void endPaused(Context c) {
        Intent i = new Intent(c, TimerService.class);
        i.setAction(ACTION_END_PAUSED);
        c.startForegroundService(i);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        AlertHelper.createChannels(this);
        String action = intent == null ? null : intent.getAction();
        // 结束页催促（v1.21.1）：计时被停止/暂停（用户处置）、加时（endFired 清除、
        // 新 endAt 产生，本链重置待命）、新计时开始、远端镜像覆盖——都意味着旧的
        // 「结束待确认」已作废或被接管，升级链一并停掉并清状态（无状态时为无-op）
        if (ACTION_STOP.equals(action) || ACTION_PAUSE.equals(action)
                || ACTION_PAUSE_REMIND.equals(action)
                || ACTION_START.equals(action) || ACTION_RESUME.equals(action)
                || ACTION_MIRROR.equals(action) || ACTION_END_PAUSED.equals(action)) {
            EndNag.cancel(this);
        }
        // 真正开始/恢复/镜像一个任务：立刻取消「找下一个任务」倒计时，改由本任务计时器接管悬浮窗
        if (ACTION_START.equals(action) || ACTION_RESUME.equals(action)
                || ACTION_MIRROR.equals(action) || ACTION_END_PAUSED.equals(action)) {
            FindNextTimer.cancel(this);
        }
        if (ACTION_PAUSE.equals(action) || ACTION_PAUSE_REMIND.equals(action)) {
            long remain = TimerState.endAt(this) - System.currentTimeMillis();
            boolean saved = false;
            if (TimerState.isRunning(this) && remain > 0 && !TimerState.endFired(this)) {
                TimerState.setPaused(this, remain);
                saved = true;
                TimerState.logEvent(this, "已暂停：" + TimerState.taskTitle(this) + "，剩余 " + (remain / 1000) + " 秒");
                com.ti.tasktimer.engine.Engine.taskEvent(this, com.ti.tasktimer.engine.EngineEvents.TASK_PAUSE, TimerState.taskId(this), null);
            }
            if (saved && ACTION_PAUSE_REMIND.equals(action)) {
                long delay = intent.getLongExtra(EXTRA_DELAY_MS, 0);
                if (delay > 0) ResumeReminder.schedule(this, TimerState.pausedTaskId(this), delay);
                // 暂停卡的目的三件套：暂停落槽后写入（setPaused 已先清掉旧值）
                if (intent.hasExtra(EXTRA_REASON) || intent.hasExtra(EXTRA_EMOJI)) {
                    TimerState.setPauseMeta(this, intent.getStringExtra(EXTRA_REASON),
                            intent.getStringExtra(EXTRA_EMOJI),
                            intent.getBooleanExtra(EXTRA_SILENT, false));
                    SbTimerSync.onLocalTimerChanged(this); // 目的进 timer_state 镜像
                }
            }
            SessionLog.close(this);
            TimerState.stop(this);
            SbTimerSync.onLocalTimerChanged(this);
            // 暂停期守卫（v1.96.0）：采样不停，转按暂停目的判定；恢复/开始新任务
            // 时由 onTimerStarted 接回计时口径，暂停槽被清且无新计时时采样自收
            KnowDoAccessibilityService.onTimerPaused(this);
            cancelAlarms();
            AlertHelper.cancelAlert(this);
            // ACTION_PAUSE（无目的无叫回）与叫回没排上的暂停：30 秒后盖屏，禁止静默挂着
            PauseLock.onPauseStateChanged(this);
            FloatingWindow.refresh(this); // 停表后不藏窗，立刻刷新为下一要务
            handler.removeCallbacks(ticker);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            String mirrorStop = intent == null ? null : intent.getStringExtra(EXTRA_MIRROR_STOP);
            // 远端暂停引起的停表由同步层记成暂停，这里不重复记停止
            if (TimerState.isRunning(this) && !"pause".equals(mirrorStop)) {
                com.ti.tasktimer.engine.Engine.taskEvent(this, com.ti.tasktimer.engine.EngineEvents.TASK_STOP, TimerState.taskId(this),
                        mirrorStop != null ? com.ti.tasktimer.engine.EngineEvents.HOW_MIRROR : null);
            }
            if (TimerState.isOpen(this)) OpenWatch.onTaskEnded(this, "stop");
            if (!"pause".equals(mirrorStop)) ForceMode.onStopped(this);
            TimerState.logEvent(this, "计时已停止/完成");
            SessionLog.close(this);
            TimerState.stop(this);
            SbTimerSync.onLocalTimerChanged(this);
            KnowDoAccessibilityService.onTimerStopped(this);
            cancelAlarms();
            AlertHelper.cancelAlert(this);
            FloatingWindow.refresh(this); // 停表后不藏窗，立刻刷新为下一要务
            handler.removeCallbacks(ticker);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            PauseLock.onPauseStateChanged(this); // 停表后若还留着旧暂停槽，重新估价
            return START_NOT_STICKY;
        }
        // ---- 结束难度汇点（issue #24）：不定型开始与「额度用完拒开」在动作链之前收口 ----
        // 限额检查放汇点不放调用方：主页/悬浮窗/日历/autoStart/镜像外的全部开始路径都过这里
        boolean startHandled = false;
        if (ACTION_START.equals(action)) {
            String sid0 = intent.getStringExtra(EXTRA_TASK_ID);
            TaskItem st0 = sid0 == null ? null : new TaskStore(this).byId(sid0);
            if (st0 != null && EndTier.OPEN.equals(st0.tier())) {
                startHandled = true;
                if (!(TimerState.isRunning(this) && sid0.equals(TimerState.taskId(this))
                        && TimerState.isOpen(this))) {
                    if (TimerState.isOpen(this)) OpenWatch.onTaskEnded(this, "switch");
                    if (sid0.equals(TimerState.pausedTaskId(this))) TimerState.clearPaused(this);
                    long usedMs0 = ExtendLedger.usedSecForBudget(this, st0) * 1000L;
                    TimerState.startOpen(this, Math.max(1, st0.durationMinutes) * 60,
                            usedMs0, sid0, st0.title, EndTier.OPEN);
                    // 不定型路径补齐与普通开始一致的守卫 reset（issue #28）：
                    // 上一场的宽限/放行/申诉豁免不带进新一场
                    FocusGuard.reset(this);
                    VerdictEngine.reset(this);
                    SessionLog.open(this, sid0, st0.title);
                    OpenWatch.onTaskStarted(this, st0);
                    GuardGate.onTaskStarted(this, st0, "不定型开始");
                    ForceMode.onStarted(this, st0, Math.max(1, st0.durationMinutes) * 60L);
                    TimerState.logEvent(this, "开始计时（不定型）：" + st0.title);
                    com.ti.tasktimer.engine.Engine.taskEvent(this, com.ti.tasktimer.engine.EngineEvents.TASK_START, sid0, "open");
                    SbTimerSync.onLocalTimerChanged(this);
                }
            } else if (st0 != null && ExtendLedger.remainingSec(this, st0) <= 0) {
                startHandled = true;
                TimerState.logEvent(this, "开始被拒（计划与加时已用完）：" + st0.title);
                android.widget.Toast.makeText(this,
                        Strings.startRefusedExhausted(),
                        android.widget.Toast.LENGTH_LONG).show();
            }
        }
        if (ACTION_MIRROR.equals(action)) {
            PauseLock.cancel(this);
            IdleAlarm.onNotIdle(this); // 任何一台设备开始计时，空档催促周期立即取消
            // 跨设备镜像：落状态，并让这台手机的守卫跟着开（屏幕内容、环境、强制模式）。
            // SessionLog 刻意不动：那是发起端的本端记录
            int total = intent.getIntExtra(EXTRA_TOTAL_SEC, 60);
            long startedAtMs = intent.getLongExtra("started_at_ms", System.currentTimeMillis());
            long endAtMs = intent.getLongExtra("end_at_ms", System.currentTimeMillis() + total * 1000L);
            String mid = intent.getStringExtra(EXTRA_TASK_ID);
            // 本机已经在跑同一个任务＝接管或对账回声：不重复记、不重置宽限
            boolean sameRunning = TimerState.isRunning(this) && mid != null && mid.equals(TimerState.taskId(this));
            boolean resumed = TimerState.isPaused(this) && mid != null && mid.equals(TimerState.pausedTaskId(this));
            // 心法账本：另一台设备开始了这个任务
            if (!sameRunning) {
                com.ti.tasktimer.engine.Engine.taskEvent(this, com.ti.tasktimer.engine.EngineEvents.TASK_START, mid, com.ti.tasktimer.engine.EngineEvents.HOW_MIRROR);
            }
            // 例外一处（v1.16.1，远程切换同理）：远端切到另一个任务、而本机正为旧任务开着段
            // （旧任务曾在本机发起）时，先在切换时刻把旧段关段落盘——否则段一直开着，
            // 要等新任务结束走 ACTION_STOP 才关，旧任务的「已用」会被灌进新任务的时长。
            // 同一任务的镜像（接管/对账回声）不关；本机没有打开的段时 close() 自行 no-op。
            String openId = SessionLog.openTaskId(this);
            if (!openId.isEmpty() && !openId.equals(mid)) SessionLog.close(this);
            boolean half = System.currentTimeMillis() >= startedAtMs + total * 500L
                    || (mid != null && mid.equals(TimerState.taskId(this)) && TimerState.halfFired(this));
            TimerState.mirrorStart(this, total, startedAtMs, endAtMs,
                    intent.getStringExtra(EXTRA_TASK_ID), intent.getStringExtra(EXTRA_TASK_TITLE), half);
            TaskItem mirT = mid == null ? null : new TaskStore(this).byId(mid);
            TimerState.snapshotRun(this, mirT != null ? mirT.tier() : EndTier.MEDIUM, total);
            // 远端子任务状态一并镜像（老端没带这些 extra 时清掉本机旧子任务态）
            TimerState.applyMirrorSub(this,
                    intent.getIntExtra("sub_index", -1),
                    intent.getStringExtra("sub_id"),
                    intent.getStringExtra("sub_title"),
                    intent.getIntExtra("sub_count", 0),
                    intent.getLongExtra("sub_end_at", 0));
            // 队列快照跟本地任务列表对齐（镜像端不重建，仅作呈现/对账基线；任务不在本地时不动）
            TaskItem mt = mid == null ? null : new TaskStore(this).byId(mid);
            if (mt != null) TimerState.setSubSnapshot(this, mt.subtasks);
            if (!sameRunning) {
                FocusGuard.reset(this);
                VerdictEngine.reset(this);
                WorkEnvPicker.onStarted(this, mt);
            }
            KnowDoAccessibilityService.onTimerStarted(this); // 已在采样时什么也不做
            // 远端开始的若是免监测任务，本机在身的盖屏/问询一并解除（issue #27）
            GuardGate.onTaskStarted(this, mt, "镜像开始");
            if (mt != null) ForceMode.onMirrored(this, mt, ForceMode.remainingSec(this, mt), resumed);
        } else if (ACTION_SUB_ADVANCE.equals(action)) {
            TaskItem t = new TaskStore(this).byId(TimerState.taskId(this));
            if (t != null && t.hasSubtasks() && TimerState.subActive(this)) {
                int next = TimerState.subIndex(this) + 1;
                if (next < t.subtasks.size()) {
                    TimerState.advanceSub(this, next, t.subtasks.get(next), t.subtasks.size());
                    TimerState.logEvent(this, "子任务推进：「" + t.title + "」开始第 "
                            + (next + 1) + "/" + t.subtasks.size() + " 个子任务「"
                            + t.subtasks.get(next).title + "」");
                    SbTimerSync.onLocalTimerChanged(this);
                }
            }
        } else if (ACTION_SUB_RESYNC.equals(action)) {
            // 计时/暂停中子任务被编辑：按最新列表重建队列（算法见 handleSubResync）
            handleSubResync();
        } else if (ACTION_DURATION_RESYNC.equals(action)) {
            // 计时/暂停中计划时长被改：按与基线之差平移计时投影（算法见 handleDurationResync）
            handleDurationResync(intent.getStringExtra(EXTRA_TASK_ID));
        } else if (ACTION_RESUME.equals(action)) {
            boolean openResumed = false;
            if (EndTier.OPEN.equals(TimerState.pausedTier(this)) && TimerState.isPaused(this)) {
                String pid = TimerState.pausedTaskId(this);
                String ptitle = TimerState.pausedTitle(this);
                TaskItem ot = pid.isEmpty() ? null : new TaskStore(this).byId(pid);
                int approx = ot != null ? Math.max(1, ot.durationMinutes) * 60
                        : Math.max(1, TimerState.pausedTotalSec(this));
                long elapsed = TimerState.pausedOpenElapsedMs(this);
                IdleAlarm.onNotIdle(this);
                ResumeReminder.cancel(this);
                TimerState.startOpen(this, approx, elapsed, pid, ptitle, EndTier.OPEN);
                TimerState.clearPaused(this);
                FocusGuard.reset(this); // 同不定型开始：守卫状态不跨场带入（issue #28）
                VerdictEngine.reset(this);
                SessionLog.open(this, pid, ptitle);
                OpenWatch.onTaskStarted(this, ot);
                GuardGate.onTaskStarted(this, ot, "不定型继续");
                TimerState.logEvent(this, "继续计时（不定型）：" + ptitle);
                com.ti.tasktimer.engine.Engine.taskEvent(this, com.ti.tasktimer.engine.EngineEvents.TASK_RESUME, pid, "open");
                SbTimerSync.onLocalTimerChanged(this);
                openResumed = true;
            }
            if (!openResumed) {
            IdleAlarm.onNotIdle(this);
            ResumeReminder.cancel(this);
            TimerState.startResumed(this,
                    intent.getIntExtra(EXTRA_TOTAL_SEC, 60), intent.getIntExtra(EXTRA_REMAIN_SEC, 60),
                    intent.getStringExtra(EXTRA_TASK_ID), intent.getStringExtra(EXTRA_TASK_TITLE));
            FocusGuard.reset(this);
            VerdictEngine.reset(this);
            KnowDoAccessibilityService.onTimerStarted(this);
            SessionLog.open(this, intent.getStringExtra(EXTRA_TASK_ID), intent.getStringExtra(EXTRA_TASK_TITLE));
            // 队列快照按最新列表重写：暂停期间的重建已让暂停槽与列表一致，这里对齐基线
            TaskItem rt = new TaskStore(this).byId(intent.getStringExtra(EXTRA_TASK_ID));
            TimerState.setSubSnapshot(this, rt != null ? rt.subtasks : null);
            GuardGate.onTaskStarted(this, rt, "继续");
            TimerState.logEvent(this, "继续计时：" + TimerState.taskTitle(this));
            com.ti.tasktimer.engine.Engine.taskEvent(this, com.ti.tasktimer.engine.EngineEvents.TASK_RESUME,
                    intent.getStringExtra(EXTRA_TASK_ID), "resume");
            SbTimerSync.onLocalTimerChanged(this);
            // 软件名单（v1.26.0）：继续的任务若还没有名单，借这次开始补发一次请求；
            // 免监测任务不需要名单，跳过省一次云端信箱往返（issue #27）
            if (rt == null || !rt.noGuard) AppLists.maybeRequest(this, rt);
            WorkEnvPicker.onStarted(this, rt);
            }
        } else if (ACTION_START.equals(action) && !startHandled) {
            // 切换判定（v1.93.0）：动手改状态前先记下原在跑的任务，分支末尾与新任务比对
            String prevRunningId = TimerState.isRunning(this) ? TimerState.taskId(this) : null;
            IdleAlarm.onNotIdle(this); // 任何入口开始计时都算：催促周期取消、空档时钟重置
            ResumeReminder.cancel(this);
            int total = intent.getIntExtra(EXTRA_TOTAL_SEC, 60);
            String sid = intent.getStringExtra(EXTRA_TASK_ID);
            TaskItem st = sid == null ? null : new TaskStore(this).byId(sid);
            if (TimerState.isOpen(this) && prevRunningId != null && !prevRunningId.equals(sid)) {
                OpenWatch.onTaskEnded(this, "switch"); // 从不定型任务切走：记它的实际时长
            }
            // 按今日已用抵扣开始（v1.21.1）：只有 startTimerSmart 会带这个 extra；
            // 带子任务的任务双保险拦截（队列位置无法由总已用还原，仍走普通开始/暂停槽）
            int deductRemain = intent.getIntExtra(EXTRA_DEDUCT_REMAIN_SEC, 0);
            boolean deducted = deductRemain > 0 && deductRemain < total
                    && (st == null || !st.hasSubtasks());
            if (sid != null && sid.equals(TimerState.pausedTaskId(this))) TimerState.clearPaused(this);
            if (deducted) {
                TimerState.startWithElapsed(this, total, deductRemain,
                        sid, intent.getStringExtra(EXTRA_TASK_TITLE));
            } else {
                TimerState.start(this, total,
                        sid, intent.getStringExtra(EXTRA_TASK_TITLE));
            }
            // 子任务（v1.11.0）：任务带子任务时按队列逐个跑，检查点在子任务边界
            if (!deducted && st != null && st.hasSubtasks()) {
                TimerState.beginSubtasks(this, st);
                TimerState.logEvent(this, "子任务模式：「" + st.title + "」共 "
                        + st.subtasks.size() + " 个子任务，先跑「" + st.subtasks.get(0).title + "」");
            }
            // 软件名单（v1.26.0）：全部开始入口（主页/展开面板/日历/悬浮窗/衔接页/
            // autoStart）都汇到本 ACTION_START——任务还没有名单时在这里收口发请求；
            // 免监测任务不需要名单，跳过省一次云端信箱往返（issue #27）
            if (st == null || !st.noGuard) AppLists.maybeRequest(this, st);
            WorkEnvPicker.onStarted(this, st);
            // 队列快照（v1.13.0）：记下这轮计时是按哪版子任务列表跑的，供中途接管对账
            TimerState.setSubSnapshot(this, st != null ? st.subtasks : null);
            FocusGuard.reset(this);
            VerdictEngine.reset(this);
            KnowDoAccessibilityService.onTimerStarted(this);
            SessionLog.open(this, sid, intent.getStringExtra(EXTRA_TASK_TITLE));
            GuardGate.onTaskStarted(this, st, "开始");
            ForceMode.onStarted(this, st, deducted ? deductRemain : total);
            if (deducted) {
                TimerState.logEvent(this, "继续计时（今日已用抵扣）：" + TimerState.taskTitle(this)
                        + "（总 " + total + " 秒，剩余 " + deductRemain + " 秒）");
            } else {
                TimerState.logEvent(this, "开始计时：" + TimerState.taskTitle(this) + "（" + total + " 秒）");
            }
            com.ti.tasktimer.engine.Engine.taskEvent(this, com.ti.tasktimer.engine.EngineEvents.TASK_START, sid, deducted ? "deduct" : "start");
            if (prevRunningId != null && !prevRunningId.isEmpty() && !prevRunningId.equals(sid)) {
                // 心法积木「切换任务」旁听（XINFA 11.16）：本机从一个在跑的任务直接开始另一个
                try {
                    com.ti.tasktimer.engine.Engine.event(this, com.ti.tasktimer.engine.EngineEvents.TASK_SWITCH, null,
                            new org.json.JSONObject().put("task", sid == null ? "" : sid).put("from", prevRunningId));
                } catch (org.json.JSONException ignored) {
                    // put 不会失败
                }
            }
            SbTimerSync.onLocalTimerChanged(this);
            // 排超提醒（v1.93.0）：从另一个在跑任务直接切换过来、且今天已排超时，
            // 切换办妥后弹安排今日任务页（同任务重开、首次开始都不触发）
            if (prevRunningId != null && !prevRunningId.isEmpty() && !prevRunningId.equals(sid)) {
                OverPlanGate.maybePop(this);
            }
            TimerState.snapshotRun(this, st != null ? st.tier() : EndTier.MEDIUM, total);
        } else if (ACTION_END_PAUSED.equals(action)) {
            if (TimerState.isPaused(this) && !TimerState.isRunning(this)) {
                IdleAlarm.onNotIdle(this);
                ResumeReminder.cancel(this);
                int total = TimerState.pausedTotalSec(this);
                String tid = TimerState.pausedTaskId(this);
                String title = TimerState.pausedTitle(this);
                int remain = (int) Math.max(1, TimerState.pausedRemainMs(this) / 1000);
                if (total <= 0) {
                    TaskItem t = tid.isEmpty() ? null : new TaskStore(this).byId(tid);
                    total = Math.max(1, t != null ? t.durationMinutes * 60 : 60);
                }
                TimerState.startResumed(this, total, remain, tid, title);
                TaskItem rt0 = tid.isEmpty() ? null : new TaskStore(this).byId(tid);
                TimerState.snapshotRun(this, rt0 != null ? rt0.tier() : EndTier.MEDIUM, total);
                FocusGuard.reset(this);
                VerdictEngine.reset(this);
                KnowDoAccessibilityService.onTimerStarted(this);
                SessionLog.open(this, tid, title);
                TaskItem rt = tid.isEmpty() ? null : new TaskStore(this).byId(tid);
                TimerState.setSubSnapshot(this, rt != null ? rt.subtasks : null);
                GuardGate.onTaskStarted(this, rt, "暂停中打开结束检查");
                TimerState.finishNow(this);
                TimerState.logEvent(this, "暂停中打开结束检查：「" + title + "」");
                SbTimerSync.onLocalTimerChanged(this);
            }
        } else if (ACTION_EXTEND.equals(action)) {
            int add = intent.getIntExtra(EXTRA_ADD_SEC, 30);
            boolean granted = intent.getBooleanExtra(EXTRA_GRANTED, false);
            boolean remote = intent.getBooleanExtra(EXTRA_REMOTE, false);
            if (TimerState.isOpen(this)) {
                if (granted || remote) {
                    EndNag.cancel(this);
                    TimerState.extendOpen(this, add);
                    TimerState.logEvent(this, "不定型顺延 +" + (add / 60) + " 分钟");
                    if (TimerState.openPromptPending(this)) {
                        TimerState.setOpenPromptPending(this, false);
                        AlertHelper.cancelOpenPrompt(this);
                    }
                    SbTimerSync.onLocalTimerChanged(this);
                } else {
                    refuseExtend(add, "no_grant_open");
                }
            } else if (granted || remote) {
                EndNag.cancel(this); // 真加时才停催促链（v1.21.1 语义收窄到成功路径）
                TimerState.extend(this, add);
                TimerState.logEvent(this, remote
                        ? "同步远端加时 " + add + " 秒（远端已记账，本机只平移）"
                        : "加时 " + add + " 秒，新结束时间已顺延");
                SbTimerSync.onLocalTimerChanged(this);
                // 排超提醒（v1.93.0）：加时入账后判定，排超则弹安排今日任务页
                // （Check 页可连点加时，靠 gate 的 30 分钟节流兜底：首次弹、后续不弹）
                OverPlanGate.maybePop(this);
            } else {
                // 汇点强校验（issue #24）：无凭证的加时拒收＋记 extend_refused，
                // 不平移 endAt、不取消 EndNag（没过流程不算「用户已在处理」）
                refuseExtend(add, "no_grant");
            }
        }
        // START / EXTEND / 系统重启恢复（intent==null）都汇到这里
        if (TimerState.isRunning(this)) {
            startInForeground();
            scheduleAlarms();
            handler.removeCallbacks(ticker);
            handler.post(ticker);
            tick();
            return START_STICKY;
        }
        stopSelf();
        return START_NOT_STICKY;
    }

    // ---------- 子任务队列重建（v1.13.0）：计时中加/改子任务立即接管 ----------
    //
    // 共通口径：任务级结束点/总时长只按「新旧队列剩余之差」平移——检查页停留吃掉的时间
    // （子任务边界与任务结束点之间的漂移）保持原样，不因重建被还回或重复扣掉；唯独
    // 「任务级计时中首次加子任务」的接管是整表重排：从第一个子任务开始计，总时长与结束点
    // 按子任务之和重新定，与「开始时就带子任务」的落点完全一致。
    private void handleSubResync() {
        boolean running = TimerState.isRunning(this);
        String tid = running ? TimerState.taskId(this)
                : (TimerState.isPaused(this) ? TimerState.pausedTaskId(this) : "");
        if (tid == null || tid.isEmpty()) return;
        TaskItem t = new TaskStore(this).byId(tid);
        if (t == null) return;
        java.util.List<Subtask> news = t.subtasks != null
                ? t.subtasks : new java.util.ArrayList<Subtask>();
        java.util.List<Subtask> snap = TimerState.subSnapshot(this);
        boolean changed = running
                ? rebuildRunningQueue(t, news, snap)
                : rebuildPausedQueue(t, news, snap);
        TimerState.setSubSnapshot(this, news);
        // 计划基线跟随队列重建对齐（2026-11-29）：子任务任务的计划总时长＝子任务之和，
        // 队列按最新列表重建后基线即新列表之和，时长对账此后对该任务恒为无事可做；
        // 无子任务时基线＝durationMinutes，与平移落点的口径一致
        TimerState.setPlanBaseline(this, t.id, DurationResync.planSecOf(
                t.durationMinutes, t.hasSubtasks(), t.subtasksTotalMinutes()));
        if (changed) SbTimerSync.onLocalTimerChanged(this);
    }

    // ---------- 计划时长对账平移（2026-11-29，DIAG-duration-desync 修法） ----------
    //
    // 任务行是计划时长的唯一事实源，TimerState 是运行投影：本落点拿任务行现行计划
    // 与基线 planSnapSec 之差（数学在 DurationResync），把投影平移到现值并更新基线。
    // 全部写入口（聊天提案/活卡片/TaskEditSheet/dialogDuration/悬浮窗编辑/同步合并）
    // 都只写任务行、经 TaskStore 变更回调汇到 TimerResync.check，不用逐个入口补代码。
    // 子任务任务的计划变化＝子任务列表变化，归队列重建（handleSubResync）处理并维护
    // 基线，本落点对这类任务只校验不平移，防与队列重建双重平移。
    private void handleDurationResync(String wantTid) {
        boolean running = TimerState.isRunning(this);
        boolean paused = !running && TimerState.isPaused(this);
        if (!running && !paused) return;
        String tid = running ? TimerState.taskId(this) : TimerState.pausedTaskId(this);
        if (tid == null || tid.isEmpty()) return;
        if (wantTid != null && !wantTid.isEmpty() && !wantTid.equals(tid)) return;
        if (SbTimerSync.isRemoteOwned(this)) return; // 镜像端不抢对账（check 已拦，这里双保险）
        TaskItem t = new TaskStore(this).byId(tid);
        if (t == null) return;
        int planSec = DurationResync.planSecOf(
                t.durationMinutes, t.hasSubtasks(), t.subtasksTotalMinutes());
        int snapSec = TimerState.planSnapSec(this);
        if (snapSec <= 0 || !tid.equals(TimerState.planSnapTaskId(this))) {
            TimerState.setPlanBaseline(this, tid, planSec); // 无基线/易主：采纳现值，不平移
            return;
        }
        int delta = DurationResync.deltaSec(planSec, snapSec);
        if (delta == 0) return;
        // issue #24：计时中（含暂停）禁止把计划调大——否则档位被绕过（连带覆盖
        // v1.21.x「到点后改大复活」对分档任务的情形，分档口径优先）；调小照旧平移。
        // open 的时长就是大致时间，不在此限。拒绝值存 prefs 防每轮对账重复记日志
        if (delta > 0 && !EndTier.OPEN.equals(t.tier())) {
            android.content.SharedPreferences dp =
                    getSharedPreferences("timer_state", MODE_PRIVATE);
            if (dp.getInt("resync_refused_sec", -1) != planSec) {
                dp.edit().putInt("resync_refused_sec", planSec).apply();
                TimerState.logEvent(this, "计时中调大计划被拒（档位 " + t.tier()
                        + "）：「" + t.title + "」");
            }
            return;
        }
        if (t.hasSubtasks()) return; // 计划变化归队列重建，基线由 handleSubResync 维护
        if (running) {
            DurationResync.RunningResult r = DurationResync.running(
                    System.currentTimeMillis(), TimerState.startedAt(this),
                    TimerState.endAt(this), TimerState.totalSec(this),
                    TimerState.halfFired(this), TimerState.endFired(this), delta);
            if (r.action == DurationResync.ACT_NONE) return;
            TimerState.applyDurationShift(this, r.newEndAt, r.newTotalSec,
                    r.newHalfAt, r.clearEndFired);
            TimerState.setPlanBaseline(this, tid, planSec);
            if (r.action == DurationResync.ACT_REVIVE) {
                // 已到点后改大、新结束点回到未来（用户 2026-11-29 拍板）：停催促链、
                // 收起结束页回计时态——收页复用跨设备跟随广播，检查页收到「仍在计时
                // 且检查点已被改动」即自行关闭（与远端加时同一条路）
                EndNag.cancel(this);
                Intent bi = new Intent(SbTimerSync.ACTION_TIMER_REMOTE).setPackage(getPackageName());
                bi.putExtra("phase", "running");
                bi.putExtra("task_id", tid);
                sendBroadcast(bi);
                TimerState.logEvent(this, "到点后改时长：「" + t.title + "」计划改为 "
                        + (planSec / 60) + " 分钟，结束页已收起、继续计时");
            } else {
                TimerState.logEvent(this, "时长对账：「" + t.title + "」计划 "
                        + (snapSec / 60) + "→" + (planSec / 60) + " 分钟，结束点已平移");
            }
            scheduleAlarms();
            FloatingWindow.refresh(this);
            SbTimerSync.onLocalTimerChanged(this);
        } else {
            long[] pr = DurationResync.paused(
                    TimerState.pausedTotalSec(this), TimerState.pausedRemainMs(this), delta);
            TimerState.applyPausedDurationShift(this, (int) pr[0], pr[1]);
            TimerState.setPlanBaseline(this, tid, planSec);
            TimerState.logEvent(this, "暂停中时长对账：「" + t.title + "」计划 "
                    + (snapSec / 60) + "→" + (planSec / 60) + " 分钟，暂停槽已平移");
            SbTimerSync.onLocalTimerChanged(this);
        }
    }

    private boolean rebuildRunningQueue(TaskItem t, java.util.List<Subtask> news,
                                        java.util.List<Subtask> snap) {
        long now = System.currentTimeMillis();
        if (TimerState.endFired(this)) return false; // 结束检查页已出：只同步快照，不搅动已到点的状态
        if (news.isEmpty()) {
            if (!TimerState.subActive(this)) return false;
            // 子任务被删光 → 退出子任务模式，按无子任务的原有逻辑收尾（走任务结束检查页）
            TimerState.clearSubRunState(this);
            TimerState.finishNow(this);
            TimerState.logEvent(this, "子任务已全部删除：「" + t.title + "」回任务级收尾");
            return true;
        }
        if (!TimerState.subActive(this)) {
            // 接管：任务级计时中首次出现子任务 → 立即开始第一个子任务，整表按子任务之和重排
            int totalSec = totalMinutesOf(news) * 60;
            Subtask s0 = news.get(0);
            TimerState.applyQueueState(this, 0, s0.id, s0.title, news.size(),
                    now + Math.max(1, s0.minutes) * 60_000L, now + totalSec * 1000L, totalSec);
            TimerState.logEvent(this, "子任务接管：「" + t.title + "」开始子任务「" + s0.title
                    + "」（共 " + news.size() + " 个，总时长按子任务之和 " + totalMinutesOf(news) + " 分钟）");
            return true;
        }
        if (TimerState.subFired(this)) {
            // 子任务边界已到、检查页在显：只同步计数；推进时 ACTION_SUB_ADVANCE 读最新列表
            if (TimerState.subCount(this) != news.size()) {
                TimerState.touchSubCount(this, news.size());
                return true;
            }
            return false;
        }
        String curId = TimerState.subId(this);
        int oldIndex = TimerState.subIndex(this);
        long subEnd = TimerState.subEndAt(this);
        // 旧队列从现在起的剩余（含当前子任务剩余＋其后全部子任务时长），以快照为准
        long remainOldMs = Math.max(0, subEnd - now) + sumAfterMs(snap, oldIndex);
        int p = indexOfId(news, curId);
        if (p >= 0) {
            Subtask cur = news.get(p);
            long curRemainMs = Math.max(0, subEnd - now);
            int oldMin = minutesOf(snap, curId);
            if (oldMin > 0 && oldMin != cur.minutes) {
                // 改了当前子任务时长：已用不变，剩余按「新时长 − 已用」重算（用完则立即到点）
                long usedMs = Math.max(0, oldMin * 60_000L - curRemainMs);
                curRemainMs = Math.max(0, cur.minutes * 60_000L - usedMs);
            }
            long newSubEnd = now + curRemainMs;
            long remainNewMs = curRemainMs + sumAfterMs(news, p);
            long deltaMs = remainNewMs - remainOldMs;
            boolean same = p == oldIndex && newSubEnd == subEnd && deltaMs == 0
                    && cur.title != null && cur.title.equals(TimerState.subTitle(this))
                    && TimerState.subCount(this) == news.size();
            if (same) return false;
            TimerState.applyQueueState(this, p, cur.id, cur.title, news.size(), newSubEnd,
                    TimerState.endAt(this) + deltaMs,
                    TimerState.totalSec(this) + (int) (deltaMs / 1000));
            TimerState.logEvent(this, "子任务队列已更新：「" + t.title + "」当前第 "
                    + (p + 1) + "/" + news.size() + " 个「" + cur.title + "」");
            return true;
        }
        if (oldIndex < news.size()) {
            // 正在计时的子任务被删 → 立即推进到顶上来的下一个（给它完整时长）
            Subtask nxt = news.get(oldIndex);
            long remainNewMs = Math.max(1, nxt.minutes) * 60_000L + sumAfterMs(news, oldIndex);
            long deltaMs = remainNewMs - remainOldMs;
            TimerState.applyQueueState(this, oldIndex, nxt.id, nxt.title, news.size(),
                    now + Math.max(1, nxt.minutes) * 60_000L,
                    TimerState.endAt(this) + deltaMs,
                    TimerState.totalSec(this) + (int) (deltaMs / 1000));
            TimerState.logEvent(this, "当前子任务被删除：「" + t.title + "」立即推进到「" + nxt.title + "」");
            return true;
        }
        // 正在计时的子任务被删且没有下一个 → 回任务级收尾（走任务结束检查页）
        TimerState.clearSubRunState(this);
        TimerState.finishNow(this);
        TimerState.logEvent(this, "当前子任务被删除且没有下一个：「" + t.title + "」回任务级收尾");
        return true;
    }

    private boolean rebuildPausedQueue(TaskItem t, java.util.List<Subtask> news,
                                       java.util.List<Subtask> snap) {
        if (news.isEmpty()) {
            if (!TimerState.pausedSubActive(this)) return false;
            // 子任务删光：清掉暂停槽的子任务快照，恢复后按任务级剩余走完
            TimerState.clearPausedSub(this);
            TimerState.logEvent(this, "暂停中子任务已全部删除：「" + t.title + "」恢复后按任务级收尾");
            return true;
        }
        if (!TimerState.pausedSubActive(this)) {
            // 暂停中（任务级）首次加子任务 → 队列接管：恢复计时后直接进第一个子任务
            int totalSec = totalMinutesOf(news) * 60;
            Subtask s0 = news.get(0);
            TimerState.rewritePausedSub(this, 0, s0.id, s0.title, news.size(),
                    Math.max(1, s0.minutes) * 60_000L, totalSec * 1000L, totalSec);
            TimerState.logEvent(this, "暂停中子任务接管：「" + t.title + "」恢复后从子任务「"
                    + s0.title + "」开始（共 " + news.size() + " 个）");
            return true;
        }
        String curId = TimerState.pausedSubId(this);
        int oldIndex = TimerState.pausedSubIndex(this);
        long curRemain = TimerState.pausedSubRemainMs(this);
        long remainOldMs = curRemain + sumAfterMs(snap, oldIndex);
        int p = (curId == null || curId.isEmpty()) ? -1 : indexOfId(news, curId);
        if (p < 0 && (curId == null || curId.isEmpty()) && oldIndex < news.size()) {
            p = oldIndex; // 远端镜像暂停没带子任务 id：按序号对位（尽力而为）
        }
        if (p >= 0) {
            Subtask cur = news.get(p);
            long newRemain = curRemain;
            int oldMin = minutesOf(snap, cur.id);
            if (oldMin > 0 && oldMin != cur.minutes) {
                long usedMs = Math.max(0, oldMin * 60_000L - curRemain);
                newRemain = Math.max(0, cur.minutes * 60_000L - usedMs);
            }
            long remainNewMs = newRemain + sumAfterMs(news, p);
            boolean same = p == oldIndex && newRemain == curRemain && remainNewMs == remainOldMs
                    && TimerState.pausedSubCount(this) == news.size()
                    && cur.title != null && cur.title.equals(TimerState.pausedSubTitle(this));
            if (same) return false;
            int totalSec = TimerState.pausedTotalSec(this) + (int) ((remainNewMs - remainOldMs) / 1000);
            TimerState.rewritePausedSub(this, p, cur.id, cur.title, news.size(),
                    newRemain, remainNewMs, totalSec);
            TimerState.logEvent(this, "暂停中子任务队列已更新：「" + t.title + "」当前第 "
                    + (p + 1) + "/" + news.size() + " 个「" + cur.title + "」");
            return true;
        }
        if (oldIndex < news.size()) {
            Subtask nxt = news.get(oldIndex);
            long remainNewMs = Math.max(1, nxt.minutes) * 60_000L + sumAfterMs(news, oldIndex);
            int totalSec = TimerState.pausedTotalSec(this) + (int) ((remainNewMs - remainOldMs) / 1000);
            TimerState.rewritePausedSub(this, oldIndex, nxt.id, nxt.title, news.size(),
                    Math.max(1, nxt.minutes) * 60_000L, remainNewMs, totalSec);
            TimerState.logEvent(this, "暂停中当前子任务被删除：「" + t.title + "」恢复后从「" + nxt.title + "」开始");
            return true;
        }
        // 当前子任务被删且没有下一个：清子任务快照，恢复后按任务级剩余走完
        TimerState.clearPausedSub(this);
        TimerState.logEvent(this, "暂停中当前子任务被删除且没有下一个：「" + t.title + "」恢复后按任务级收尾");
        return true;
    }

    private static int totalMinutesOf(java.util.List<Subtask> subs) {
        int sum = 0;
        for (Subtask s : subs) sum += Math.max(1, s.minutes);
        return Math.max(1, sum);
    }

    /** 列表中 index 之后全部子任务的时长合计（毫秒）。 */
    private static long sumAfterMs(java.util.List<Subtask> subs, int index) {
        long sum = 0;
        if (subs != null) {
            for (int i = index + 1; i < subs.size(); i++) sum += Math.max(1, subs.get(i).minutes) * 60_000L;
        }
        return sum;
    }

    private static int indexOfId(java.util.List<Subtask> subs, String id) {
        if (subs == null || id == null) return -1;
        for (int i = 0; i < subs.size(); i++) {
            if (id.equals(subs.get(i).id)) return i;
        }
        return -1;
    }

    /** 快照里某子任务的分钟数；不在快照里（或快照为空）返回 -1，表示无从对比、按未改处理。 */
    private static int minutesOf(java.util.List<Subtask> snap, String id) {
        int i = indexOfId(snap, id);
        return i < 0 ? -1 : Math.max(1, snap.get(i).minutes);
    }

    private void tick() {
        if (!TimerState.isRunning(this)) return;
        if (TimerState.isOpen(this)) {
            // 不定型：正计时展示＋OpenWatch 节律（到大致时间前不提示不监测）
            FloatingWindow.ensureShown(this);
            long elSec = Math.max(0, (System.currentTimeMillis() - TimerState.startedAt(this)) / 1000);
            FloatingWindow.update(this, "+" + formatSec(elSec));
            OpenWatch.tick(this);
            startInForeground();
            return;
        }
        if (TimerState.isHardStopped(this)) {
            // 已停表：只维持展示，等用户在结束页完成/切换，不再触发到点与守卫逻辑
            FloatingWindow.ensureShown(this);
            startInForeground();
            return;
        }
        long now = System.currentTimeMillis();
        // 悬浮窗：计时中与到点待确认都保持显示（到点不再藏窗）
        FloatingWindow.ensureShown(this);
        long remainSec = Math.max(0, (TimerState.endAt(this) - now) / 1000);
        String remain = remainSec >= 3600
                ? String.format("%d:%02d:%02d", remainSec / 3600, (remainSec % 3600) / 60, remainSec % 60)
                : String.format("%d:%02d", remainSec / 60, remainSec % 60);
        FloatingWindow.update(this, remain);
        if (TimerState.subActive(this)) {
            // 子任务模式：检查点只在子任务边界；最后一个子任务的边界即任务结束点（下面 END 处理）
            if (!TimerState.subFired(this) && now >= TimerState.subEndAt(this)) {
                TimerState.markSubFired(this);
                if (TimerState.subIndex(this) < TimerState.subCount(this) - 1) {
                    AlertHelper.fire(this, AlertHelper.TYPE_SUB);
                }
            }
        } else if (!TimerState.halfFired(this) && now >= TimerState.halfAt(this)) {
            TimerState.markHalfFired(this);
            AlertHelper.fire(this, AlertHelper.TYPE_HALF);
        }
        if (!TimerState.endFired(this) && now >= TimerState.endAt(this)) {
            onEndPointReached(this);
        }
        FocusGuard.tick(this);
        // 倒计时数字由通知的 chronometer 显示，文本每 tick 刷新一次当前阶段
        startInForeground();
    }

    /** 兜底触发点的统一入口（AlertReceiver 也调这里的逻辑标记，避免重复弹）。 */
    public static void onAlarmFired(Context c, int type) {
        if (!TimerState.isRunning(c)) return;
        if (TimerState.isOpen(c)) return; // 不定型没有过半/子任务/结束点语义，闹钟一律不理
        if (type == AlertHelper.TYPE_SUB) {
            if (!TimerState.subActive(c) || TimerState.subFired(c)) return;
            TimerState.markSubFired(c);
            // 最后一个子任务的边界由 END 闹钟负责，这里不重复弹
            if (TimerState.subIndex(c) >= TimerState.subCount(c) - 1) return;
        } else if (type == AlertHelper.TYPE_HALF) {
            if (TimerState.halfFired(c)) return;
            TimerState.markHalfFired(c);
        } else {
            if (TimerState.endFired(c)) return;
            onEndPointReached(c);
            return;
        }
        AlertHelper.fire(c, type);
    }

    /** 加时拒收留痕（issue #24）：记 extend_refused 事件＋本地日志，不动 endAt。 */
    private void refuseExtend(int addSec, String why) {
        ExtendLedger.event(this, TimerState.taskId(this), ExtendLedger.KIND_REFUSED,
                "add_sec=" + addSec + ";why=" + why + ";day=" + Rollover.logicalToday(this), "加时");
        TimerState.logEvent(this, "加时被拒（" + why + "）：" + TimerState.taskTitle(this));
    }

    /**
     * 到点统一落点（issue #24）：strict 恒硬停；medium/light 当日次数用尽同样硬停
     * （P5 暂定，待用户经 Claude Code 确认）；还有次数则照旧弹结束检查页等用户加时。
     * 硬停：已用截到 endAt（closeAt）、标 hard_stop、记 end_result，再照旧弹结束页。
     * tick 与 onAlarmFired 共用，两条触发路径口径一致。
     */
    static void onEndPointReached(Context c) {
        String tier = TimerState.runTier(c);
        boolean hard = EndTier.STRICT.equals(tier);
        if (!hard && (EndTier.MEDIUM.equals(tier) || EndTier.LIGHT.equals(tier))) {
            TaskItem t = new TaskStore(c).byId(TimerState.taskId(c));
            if (t != null && !ExtendLedger.quota(c, t).hasLeft()) hard = true;
        }
        TimerState.markEndFired(c);
        com.ti.tasktimer.engine.Engine.taskEvent(c, com.ti.tasktimer.engine.EngineEvents.TASK_DUE, TimerState.taskId(c), hard ? "hard" : "ask");
        if (hard) {
            SessionLog.closeAt(c, TimerState.endAt(c));
            TimerState.markHardStop(c);
            ExtendLedger.event(c, TimerState.taskId(c), ExtendLedger.KIND_END_RESULT,
                    "result=hard_stop;tier=" + tier + ";day=" + Rollover.logicalToday(c), "到点");
            TimerState.logEvent(c, "到点结束（" + tier + "）：" + TimerState.taskTitle(c));
        }
        AlertHelper.fire(c, AlertHelper.TYPE_END);
    }

    static String formatSec(long sec) {
        sec = Math.max(0, sec);
        return sec >= 3600
                ? String.format(java.util.Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
                : String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    static String formatMs(long ms) { return formatSec(ms / 1000); }

    private void startInForeground() {
        if (TimerState.isOpen(this)) {
            long elapsedMs = Math.max(0, System.currentTimeMillis() - TimerState.startedAt(this));
            Intent openI = new Intent(this, MainActivity.class);
            PendingIntent piO = PendingIntent.getActivity(this, 0, openI,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            String otext = Strings.openNotiText(formatMs(elapsedMs),
                    String.valueOf(Math.max(1, TimerState.openApproxSec(this) / 60)));
            Notification no = new Notification.Builder(this, AlertHelper.CHANNEL_RUNNING)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(TimerState.taskTitle(this) + " · 计时中")
                    .setContentText(otext)
                    .setContentIntent(piO)
                    .setOngoing(true)
                    .setWhen(TimerState.startedAt(this))
                    .setUsesChronometer(true)
                    .setChronometerCountDown(false)
                    .build();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(AlertHelper.NOTIF_RUNNING, no,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(AlertHelper.NOTIF_RUNNING, no);
            }
            return;
        }
        long endAt = TimerState.endAt(this);
        long remainSec = Math.max(0, (endAt - System.currentTimeMillis()) / 1000);
        // 到点待确认：通知深链到响铃页或结束检查页，不再误开主界面把确认页「丢掉」
        Intent open;
        int req;
        if (TimerState.endFired(this)) {
            open = AlertHelper.endPendingContentIntent(this);
            req = 10;
        } else {
            open = new Intent(this, MainActivity.class);
            req = 0;
        }
        PendingIntent pi = PendingIntent.getActivity(this, req, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, AlertHelper.CHANNEL_RUNNING)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(TimerState.taskTitle(this) + " · 计时中")
                .setContentText(TimerState.endFired(this) ? "时间到，等待你确认" : "剩余约 " + remainSec + " 秒")
                .setContentIntent(pi)
                .setOngoing(true)
                .setWhen(endAt)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(AlertHelper.NOTIF_RUNNING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(AlertHelper.NOTIF_RUNNING, n);
        }
    }

    private PendingIntent alarmIntent(int type) {
        Intent i = new Intent(this, AlertReceiver.class);
        i.setAction(AlertReceiver.ACTION_ALARM);
        i.putExtra(AlertReceiver.EXTRA_TYPE, type);
        return PendingIntent.getBroadcast(this, type, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void scheduleAlarms() {
        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        if (!TimerState.halfFired(this)) {
            setAlarm(am, TimerState.halfAt(this), alarmIntent(AlertHelper.TYPE_HALF), exact);
        }
        if (TimerState.subActive(this) && !TimerState.subFired(this)
                && TimerState.subIndex(this) < TimerState.subCount(this) - 1) {
            setAlarm(am, TimerState.subEndAt(this), alarmIntent(AlertHelper.TYPE_SUB), exact);
        }
        setAlarm(am, TimerState.endAt(this), alarmIntent(AlertHelper.TYPE_END), exact);
    }

    private void setAlarm(AlarmManager am, long atMillis, PendingIntent pi, boolean exact) {
        if (atMillis <= System.currentTimeMillis()) return;
        if (exact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi);
        }
    }

    private void cancelAlarms() {
        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(alarmIntent(AlertHelper.TYPE_HALF));
        am.cancel(alarmIntent(AlertHelper.TYPE_SUB));
        am.cancel(alarmIntent(AlertHelper.TYPE_END));
    }

    @Override
    public void onDestroy() {
        TaskStore.removeChangeListener(storeListener);
        handler.removeCallbacks(ticker);
        super.onDestroy();
    }
}
