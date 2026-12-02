package com.ti.tasktimer;

import android.app.Activity;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 任务闹钟响铃页（v1.9.0）：全屏盖在锁屏上（manifest 的 showWhenLocked/turnScreenOn），
 * 循环播放内置铃声 res/raw/alarm_nature.ogg（清晨鸟鸣，录音 Joseph Sardin，
 * CC0 1.0，裁剪与循环加工见 CHANGELOG），60 秒内播放音量从 0 线性渐强到满。
 * 走 USAGE_ALARM 闹钟音频通道：手机静音/铃声音量关也照常响，且不改系统音量、无需恢复。
 * 点「知道了」停铃；计时结束响铃（thenCheck）停铃后接着拉起原结束检查页。
 * 没人理 10 分钟自动停（结束响铃同样转检查页，别让计时状态悬着）。
 */
public class TaskAlarmActivity extends Activity {
    public static final String EXTRA_TASK_ID = "alarm_task_id";
    public static final String EXTRA_TASK_TITLE = "alarm_task_title";
    public static final String EXTRA_THEN_CHECK = "alarm_then_check";

    private static final long RAMP_MS = 60_000L;
    private static final long AUTO_STOP_MS = 10 * 60_000L;

    private MediaPlayer player;
    private String taskId;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long ringStartMs;
    private boolean thenCheck;
    private boolean stopped;
    private boolean proceededToCheck; // 已转去结束检查页，避免 onDestroy 再拉一次

    private final Runnable rampTick = new Runnable() {
        @Override public void run() {
            if (player == null || stopped) return;
            float v = Math.min(1f, (System.currentTimeMillis() - ringStartMs) / (float) RAMP_MS);
            try { player.setVolume(v, v); } catch (Exception ignored) { }
            if (v < 1f) handler.postDelayed(this, 500);
        }
    };
    private final Runnable autoStop = () -> stopAndFinish();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        AlertHelper.cancelTaskAlarm(this);

        taskId = getIntent().getStringExtra(EXTRA_TASK_ID);
        String title = getIntent().getStringExtra(EXTRA_TASK_TITLE);
        thenCheck = getIntent().getBooleanExtra(EXTRA_THEN_CHECK, false);
        TaskItem task = null;
        if (title == null && taskId != null) {
            task = new TaskStore(this).byId(taskId);
            if (task != null) title = task.title;
        }
        if (title == null) title = "";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        int pad = dp(28);
        root.setPadding(pad, dp(72), pad, pad);
        setContentView(root);

        TextView bell = new TextView(this);
        bell.setText("⏰");
        bell.setTextSize(44);
        bell.setGravity(Gravity.CENTER);
        root.addView(bell);

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(30);
        titleView.setTypeface(titleView.getTypeface(), Typeface.BOLD);
        titleView.setTextColor(Ui.text(this));
        titleView.setGravity(Gravity.CENTER);
        titleView.setPadding(0, dp(18), 0, 0);
        root.addView(titleView);

        TextView sub = new TextView(this);
        if (thenCheck) {
            sub.setText(Strings.alarmTimerEnded());
        } else {
            String at = task != null ? task.alarmAt
                    : (taskId == null ? null : alarmAtOf(taskId));
            sub.setText(Strings.alarmTimeArrived()
                    + (at == null ? "" : " · " + at.replace('T', ' ')));
        }
        sub.setTextSize(15);
        sub.setTextColor(Ui.sub(this));
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(10), 0, dp(30));
        root.addView(sub);

        Button ok = new Button(this);
        ok.setText(Strings.alarmGotIt());
        ok.setTextSize(19);
        ok.setOnClickListener(v -> stopAndFinish());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(60));
        ok.setLayoutParams(lp);
        root.addView(ok);

        startRinging();
        handler.postDelayed(autoStop, AUTO_STOP_MS);
    }

    private String alarmAtOf(String taskId) {
        TaskItem t = new TaskStore(this).byId(taskId);
        return t == null ? null : t.alarmAt;
    }

    private void startRinging() {
        // 熄屏策略（v2.17.0）：任务设了「声音」是闹钟例外；普通任务熄屏不许声就不播，改按震动开关震一下
        boolean exception = ScreenOffPolicy.isSoundException(this, taskId);
        ScreenOffPolicy.Decision d = ScreenOffPolicy.forNow(this, exception);
        if (!d.sound) {
            if (d.vibrate) vibrateOnce();
            return;
        }
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            AssetFileDescriptor afd = getResources().openRawResourceFd(R.raw.alarm_nature);
            if (afd == null) {
                player.release();
                player = null;
                return;
            }
            player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            player.setLooping(true);
            player.setVolume(0f, 0f);
            player.prepare();
            player.start();
            ScreenOffPolicy.registerRing(player, exception);
            ringStartMs = System.currentTimeMillis();
            handler.post(rampTick);
        } catch (Exception e) {
            TimerState.logEvent(this, "任务闹钟铃声播放失败：" + e.getClass().getSimpleName());
            releasePlayer();
        }
    }

    /** 熄屏不许出声时的替代震动：与结束检查页同一套双段震。 */
    private void vibrateOnce() {
        try {
            android.os.Vibrator vib = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null) {
                vib.vibrate(android.os.VibrationEffect.createWaveform(new long[]{0, 400, 200, 400}, -1));
            }
        } catch (Exception ignored) { }
    }

    private void releasePlayer() {
        if (player == null) return;
        ScreenOffPolicy.unregisterRing(player);
        try { player.stop(); } catch (Exception ignored) { }
        try { player.release(); } catch (Exception ignored) { }
        player = null;
    }

    /** thenCheck 时转到结束检查页；知道了 / 超时 / 非配置变更的销毁共用，只走一次。 */
    private void openCheckIfNeeded() {
        if (!thenCheck || proceededToCheck) return;
        proceededToCheck = true;
        // 任务已在别处确认/停表（悬浮窗、Mac 端、远端同步）就不再拉结束检查页
        if (!TimerState.isRunning(this) || !TimerState.endFired(this)) return;
        Intent i = new Intent(this, CheckActivity.class);
        i.putExtra(CheckActivity.EXTRA_TYPE, AlertHelper.TYPE_END);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); } catch (Exception ignored) { }
    }

    private void stopAndFinish() {
        if (stopped) return;
        stopped = true;
        handler.removeCallbacks(rampTick);
        handler.removeCallbacks(autoStop);
        releasePlayer();
        openCheckIfNeeded();
        finish();
    }

    @Override protected void onResume() {
        super.onResume();
        TopPages.alarmShown = true; // 衔接守卫避让：响铃页在显时不弹「下一个任务」页
    }

    @Override protected void onPause() {
        TopPages.alarmShown = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopped = true;
        handler.removeCallbacks(rampTick);
        handler.removeCallbacks(autoStop);
        releasePlayer();
        // 非「知道了」路径被销毁（例如用户打开主界面后系统回收响铃页）时，仍要拉起检查页，避免 endFired 卡住
        if (!isChangingConfigurations()) openCheckIfNeeded();
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
