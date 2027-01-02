package com.ti.tasktimer;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ti.tasktimer.engine.Engine;

import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.Locale;

/**
 * 「打给我」的来电和通话页（ui.call）。
 *
 * 规矩：响的时候只有铃和震动；点了「接听」才出声、开麦。响 30 秒没接就算了。
 * 随时能挂：按钮、返回键、回桌面、锁屏都会结束通话，麦克风不在后台开着。
 * 真电话响起、闹铃响起时让开。最长聊几分钟由积木的旋钮定（1～10）。
 */
public class XinfaCallActivity extends Activity {

    private static final long RING_MS = 30_000L;
    private static final int ASK_MIC = 71;
    private static final int BG = Color.rgb(29, 29, 27);
    private static final int PAPER = Color.rgb(240, 236, 226);
    private static final int RED = Color.rgb(168, 58, 42);

    private enum State { RINGING, CONNECTING, TALKING, FAILED, ENDED }

    private static WeakReference<XinfaCallActivity> current;

    private final Handler main = new Handler(Looper.getMainLooper());
    private String intentId;
    private JSONObject card;
    private String xinfa = "";
    private boolean trial;
    private State state = State.ENDED;
    private boolean picked;
    private boolean visible;
    private boolean usingPhoneVoice;
    private String failText = "";
    private Ringtone ringtone;
    private CallVoice voice;
    private AudioFocusRequest focus;
    private int oldMode = AudioManager.MODE_NORMAL;
    private boolean audioSet;
    private long liveAt;
    private long elevenSecs;
    private long lastTouch;
    private long ringUntil;
    private TextView clock;
    private LinearLayout lines;
    private ScrollView scroll;
    private final StringBuilder transcript = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        intentId = getIntent() == null ? null : getIntent().getStringExtra(XinfaCardActivity.EXTRA_INTENT);
        XinfaCardContent content = BlockSurface.content(intentId);
        if (content == null) {
            finish();
            return;
        }
        card = content.card();
        xinfa = card.optString("xinfa", "");
        trial = content.isTrial();
        current = new WeakReference<>(this);
        // 正在打真电话、闹铃在响：这通不打了
        if (realCall() || AlarmRing.isRinging()) {
            state = State.RINGING;
            end();
            return;
        }
        if (!trial) XinfaCall.count(this, xinfa);
        ring();
        touch(); // 响过就算出过手：心法的「间隔多久」从这里算起，没接也不会马上又打
        main.post(tick);
    }

    /** 这个页面同时只接一通：通着的时候又来一通，新的那通直接算没接。 */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String id = intent == null ? null : intent.getStringExtra(XinfaCardActivity.EXTRA_INTENT);
        if (id == null || id.equals(intentId)) return;
        XinfaCardContent next = BlockSurface.content(id);
        if (next == null) return;
        if (next.isTrial()) XinfaTry.done(id);
        else report(next.card(), false);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        // 从锁屏拉起时系统可能先停一下再起来：等一会儿还看不见才算离开
        if (!isChangingConfigurations()) {
            main.postDelayed(() -> {
                if (!visible) end();
            }, 1_500L);
        }
    }

    @Override
    public void onBackPressed() {
        end();
    }

    @Override
    protected void onDestroy() {
        end();
        if (current != null && current.get() == this) current = null;
        super.onDestroy();
    }

    /** 卡片被收掉（过期、心法关了）时关页。 */
    static void finishFor(String id) {
        XinfaCallActivity a = current == null ? null : current.get();
        if (a != null && id != null && id.equals(a.intentId)) a.end();
    }

    // ---------------- 响铃 ----------------

    private void ring() {
        state = State.RINGING;
        ringUntil = SystemClock.elapsedRealtime() + RING_MS;
        render();
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        ScreenOffPolicy.Decision q = ScreenOffPolicy.forNow(this, false);
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        boolean dnd = nm != null
                && nm.getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL;
        // 静音、勿扰时不出声；声音走铃声音量
        if (q.sound && !dnd && am != null && am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL) {
            try {
                ringtone = RingtoneManager.getRingtone(this,
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
                if (ringtone != null) {
                    ringtone.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                    if (Build.VERSION.SDK_INT >= 28) ringtone.setLooping(true);
                    ringtone.play();
                }
            } catch (Exception e) {
                CrashReporter.crumb("xinfa_call_ring:" + e.getClass().getSimpleName());
            }
        }
        if (q.vibrate && !dnd && am != null && am.getRingerMode() != AudioManager.RINGER_MODE_SILENT) {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(VibrationEffect.createWaveform(new long[] {0, 600, 900}, 0));
        }
    }

    private void stopRinging() {
        if (ringtone != null) {
            ringtone.stop();
            ringtone = null;
        }
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v != null) v.cancel();
    }

    // ---------------- 接听 ----------------

    private void answer() {
        if (state != State.RINGING) return;
        stopRinging();
        picked = true;
        state = State.CONNECTING;
        touch();
        render();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, ASK_MIC);
        } else {
            connect();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != ASK_MIC || state != State.CONNECTING) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) connect();
        else fail(Strings.xinfaCallNoMic());
    }

    private String opening() {
        return card.optString("t_opening", "");
    }

    private String system() {
        return card.optString("prompt", "") + "\n\n" + card.optString("fixed", "");
    }

    private void connect() {
        routeAudio();
        voice = new CallVoiceEleven(this, opening(), system(), new Events());
        voice.start();
    }

    /** 耳机优先，没有耳机用外放；通话音频模式，系统好做回声消除。 */
    private void routeAudio() {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        oldMode = am.getMode();
        audioSet = true;
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                // 别的应用长期占走声音（放歌、放视频）就挂断
                .setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS) end();
                }, main)
                .build();
        am.requestAudioFocus(focus);
        am.setMode(AudioManager.MODE_IN_COMMUNICATION);
        if (Build.VERSION.SDK_INT >= 31) {
            AudioDeviceInfo pick = null;
            int best = 0;
            for (AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                int rank = rank(d.getType());
                if (rank > best) {
                    best = rank;
                    pick = d;
                }
            }
            if (pick != null) am.setCommunicationDevice(pick);
        } else {
            am.setSpeakerphoneOn(!am.isWiredHeadsetOn());
        }
    }

    private static int rank(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_USB_HEADSET:
                return 3;
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                return 2;
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
                return 1;
            default:
                return 0;
        }
    }

    private void restoreAudio() {
        if (!audioSet) return;
        audioSet = false;
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
        else am.setSpeakerphoneOn(false);
        am.setMode(oldMode);
        if (focus != null) am.abandonAudioFocusRequest(focus);
    }

    private final class Events implements CallVoice.Listener {
        @Override public void onLive() {
            if (state != State.CONNECTING) return;
            state = State.TALKING;
            if (liveAt == 0) liveAt = SystemClock.elapsedRealtime();
            render();
        }

        @Override public void onLine(boolean me, String text) {
            if (state == State.ENDED || text == null || text.trim().isEmpty()) return;
            transcript.append(me ? Strings.xinfaCallMe() : Strings.xinfaCallAi()).append(text.trim()).append("\n\n");
            showTranscript();
        }

        @Override public void onDown(String why, boolean wasLive) {
            if (state == State.ENDED) return;
            CrashReporter.crumb("xinfa_call_down:" + why);
            // ElevenLabs 没接通：换手机自带的听和说
            if (!usingPhoneVoice && !wasLive) {
                usingPhoneVoice = true;
                voice = new CallVoicePhone(XinfaCallActivity.this, xinfa, opening(), system(), new Events());
                voice.start();
                render();
                return;
            }
            fail(wasLive ? Strings.xinfaCallDropped() : Strings.xinfaCallFailed());
        }
    }

    private void fail(String why) {
        if (state == State.ENDED) return;
        stopVoice();
        state = State.FAILED;
        failText = why;
        render();
    }

    // ---------------- 每秒看一眼 ----------------

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (state == State.ENDED) return;
            boolean gone = trial ? !XinfaTry.CARDS.containsKey(intentId)
                    : !XinfaBlocks.CARDS.containsKey(intentId);
            long now = SystemClock.elapsedRealtime();
            if (gone || realCall() || AlarmRing.isRinging()
                    || state == State.RINGING && now >= ringUntil
                    || liveAt > 0 && now - liveAt >= maxMs()) {
                end();
                return;
            }
            if (liveAt > 0 && state == State.TALKING && clock != null) {
                long s = (now - liveAt) / 1000;
                clock.setText(String.format(Locale.US, "%d:%02d", s / 60, s % 60));
            }
            // 通话中隔一会儿报一次「还在用」，免得这次运行过期
            if (picked && now - lastTouch >= 60_000L) touch();
            main.postDelayed(this, 1_000L);
        }
    };

    private long maxMs() {
        return Math.max(1, Math.min(10, card.optInt("p_minutes", 3))) * 60_000L;
    }

    private boolean realCall() {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        int mode = am.getMode();
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_RINGTONE;
    }

    private void touch() {
        lastTouch = SystemClock.elapsedRealtime();
        if (!trial) XinfaBlocks.touched(xinfa, card.optString("run", ""), card.optString("step", ""));
    }

    // ---------------- 挂断 ----------------

    private void stopVoice() {
        if (voice != null) {
            if (liveAt > 0 && !usingPhoneVoice && elevenSecs == 0) {
                elevenSecs = Math.max(1, (SystemClock.elapsedRealtime() - liveAt) / 1000);
                // 备用通话走聊天模型，花费由 ChatClient 记；这里只记 ElevenLabs 的
                XinfaUsage.Sum used = new XinfaUsage.Sum();
                used.usd = elevenSecs / 60.0 * XinfaCall.USD_PER_MIN;
                XinfaUsage.addAi(this, xinfa, used);
            }
            voice.stop();
            voice = null;
        }
        restoreAudio();
    }

    private void end() {
        if (state == State.ENDED) {
            if (!isFinishing()) finish();
            return;
        }
        state = State.ENDED;
        main.removeCallbacks(tick);
        stopRinging();
        stopVoice();
        if (trial) XinfaTry.done(intentId);
        else report(card, picked);
        finish();
    }

    private static void report(JSONObject card, boolean answered) {
        try {
            XinfaBlocks.answer(card.optString("xinfa", ""), card.optString("run", ""),
                    card.optString("step", ""), new JSONObject().put("ok", answered));
        } catch (Exception ignored) {
            // put 一个布尔不会失败
        }
    }

    // ---------------- 界面 ----------------

    private void render() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        int pad = dp(28);
        root.setPadding(pad, dp(72), pad, dp(48));

        TextView name = text(card.optString("name", ""), 14);
        name.setAlpha(0.7f);
        root.addView(name);
        TextView title = text(card.optString("t_title", ""), 30);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        root.addView(title);

        String status = state == State.CONNECTING
                ? (usingPhoneVoice ? Strings.xinfaCallBackup() : Strings.xinfaCallConnecting())
                : state == State.FAILED ? failText
                : state == State.TALKING && usingPhoneVoice ? Strings.xinfaCallBackup() : "";
        root.addView(text(status, 15));
        clock = text("", 15);
        root.addView(clock);

        lines = new LinearLayout(this);
        lines.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(this);
        scroll.addView(lines);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        showTranscript();

        if (state == State.RINGING) {
            root.addView(button(Strings.xinfaCallAnswer(), PAPER, BG, () -> answer()));
            root.addView(button(Strings.xinfaCallDecline(), RED, PAPER, () -> end()));
        } else {
            root.addView(button(Strings.xinfaCallHangUp(), RED, PAPER, () -> end()));
        }
        setContentView(root);
    }

    private void showTranscript() {
        if (lines == null) return;
        lines.removeAllViews();
        lines.addView(text(transcript.toString(), 17));
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private TextView text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(PAPER);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }

    private Button button(String label, int bg, int fg, Runnable on) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(19);
        b.setAllCaps(false);
        b.setTextColor(fg);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(30));
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(60));
        lp.topMargin = dp(16);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> on.run());
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
