package com.ti.tasktimer;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;

import java.net.URI;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * ElevenLabs Agents 语音通话（官方 WebSocket 协议，不引它的 SDK）。
 * 手机里没有它的密匙：临时地址由云端函数 call-token 签发（{@link XinfaCall#token}）。
 */
final class CallVoiceEleven implements CallVoice {

    private static final int MIC_RATE = 16_000;
    private static final long LIVE_TIMEOUT_MS = 12_000L;

    private final Context app;
    private final String opening;
    private final String scene;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<byte[]> out = new LinkedBlockingQueue<>();

    private volatile boolean stopped;
    private volatile boolean live;
    private volatile boolean flush;
    private volatile WebSocketClient ws;
    private volatile Thread mic;
    private volatile Thread speaker;

    CallVoiceEleven(Context c, String opening, String scene, Listener listener) {
        this.app = c.getApplicationContext();
        this.opening = opening;
        this.scene = scene;
        this.listener = listener;
    }

    @Override
    public void start() {
        main.postDelayed(() -> {
            if (!live) down("timeout");
        }, LIVE_TIMEOUT_MS);
        XinfaCall.token(app, Strings.en(), (url, why) -> main.post(() -> {
            if (stopped) return;
            if (url == null) {
                down(why);
                return;
            }
            connect(url);
        }));
    }

    private void connect(String url) {
        try {
            ws = new WebSocketClient(new URI(url)) {
                @Override public void onOpen(ServerHandshake h) {
                    try {
                        send(new JSONObject().put("type", "conversation_initiation_client_data")
                                .put("dynamic_variables", new JSONObject()
                                        .put("opening", opening).put("scene", scene))
                                .toString());
                    } catch (Exception e) {
                        main.post(() -> down("send"));
                    }
                }
                @Override public void onMessage(String message) { handle(this, message); }
                @Override public void onClose(int code, String reason, boolean remote) {
                    main.post(() -> down("closed_" + code));
                }
                @Override public void onError(Exception ex) {
                    main.post(() -> down("socket_" + ex.getClass().getSimpleName()));
                }
            };
            ws.connect();
        } catch (Exception e) {
            down("connect_" + e.getClass().getSimpleName());
        }
    }

    private void handle(WebSocketClient from, String message) {
        if (stopped) return;
        try {
            JSONObject m = new JSONObject(message);
            switch (m.optString("type")) {
                case "conversation_initiation_metadata": {
                    JSONObject e = m.getJSONObject("conversation_initiation_metadata_event");
                    int rate = rateOf(e.optString("agent_output_audio_format"));
                    int micRate = rateOf(e.optString("user_input_audio_format"));
                    if (rate <= 0 || micRate != MIC_RATE) {
                        main.post(() -> down("format"));
                        return;
                    }
                    live = true;
                    startSpeaker(rate);
                    startMic(from);
                    main.post(listener::onLive);
                    break;
                }
                case "audio":
                    out.add(Base64.decode(m.getJSONObject("audio_event").getString("audio_base_64"),
                            Base64.DEFAULT));
                    break;
                case "interruption": // 他开口插话：丢掉还没放完的
                    out.clear();
                    flush = true;
                    break;
                case "ping": {
                    int id = m.getJSONObject("ping_event").optInt("event_id");
                    from.send(new JSONObject().put("type", "pong").put("event_id", id).toString());
                    break;
                }
                case "user_transcript": {
                    String t = m.getJSONObject("user_transcription_event").optString("user_transcript");
                    main.post(() -> listener.onLine(true, t));
                    break;
                }
                case "agent_response": {
                    String t = m.getJSONObject("agent_response_event").optString("agent_response");
                    main.post(() -> listener.onLine(false, t));
                    break;
                }
                default:
                    break;
            }
        } catch (Exception e) {
            CrashReporter.crumb("xinfa_call_msg:" + e.getClass().getSimpleName());
        }
    }

    /** "pcm_16000" → 16000；别的格式不认。 */
    static int rateOf(String format) {
        if (format == null || !format.startsWith("pcm_")) return 0;
        try {
            return Integer.parseInt(format.substring(4));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @SuppressLint("MissingPermission") // 接听页拿到麦克风权限后才会走到这里
    private void startMic(WebSocketClient to) {
        mic = new Thread(() -> {
            AudioRecord rec = null;
            AcousticEchoCanceler aec = null;
            try {
                int chunk = MIC_RATE / 10 * 2; // 0.1 秒
                int min = AudioRecord.getMinBufferSize(MIC_RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MIC_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, chunk * 4));
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(rec.getAudioSessionId());
                    if (aec != null) aec.setEnabled(true);
                }
                rec.startRecording();
                byte[] buf = new byte[chunk];
                while (!stopped) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n < 0) throw new IllegalStateException("read " + n);
                    if (n == 0 || !to.isOpen()) continue;
                    to.send(new JSONObject()
                            .put("user_audio_chunk", Base64.encodeToString(buf, 0, n, Base64.NO_WRAP))
                            .toString());
                }
            } catch (Exception e) {
                if (!stopped) main.post(() -> down("mic"));
            } finally {
                if (aec != null) aec.release();
                if (rec != null) rec.release();
            }
        }, "xinfa-call-mic");
        mic.start();
    }

    private void startSpeaker(int rate) {
        speaker = new Thread(() -> {
            AudioTrack track = null;
            try {
                int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(rate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Math.max(min, rate / 5 * 2))
                        .build();
                track.play();
                while (!stopped) {
                    if (flush) {
                        flush = false;
                        track.pause();
                        track.flush();
                        track.play();
                    }
                    byte[] data = out.poll(100, TimeUnit.MILLISECONDS);
                    if (data == null) continue;
                    // 分小块写：插话、挂断时能马上停
                    for (int at = 0; at < data.length && !stopped && !flush; ) {
                        int n = track.write(data, at, Math.min(rate / 10 * 2, data.length - at));
                        if (n <= 0) break;
                        at += n;
                    }
                }
            } catch (Exception e) {
                if (!stopped) main.post(() -> down("speaker"));
            } finally {
                if (track != null) track.release();
            }
        }, "xinfa-call-speaker");
        speaker.start();
    }

    private void down(String why) {
        if (stopped) return;
        boolean was = live;
        stop();
        listener.onDown(why, was);
    }

    @Override
    public void stop() {
        stopped = true;
        out.clear();
        WebSocketClient w = ws;
        if (w != null) w.close();
    }
}
