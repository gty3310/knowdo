package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 备用通话：手机听写 → 现有的聊天模型 → 手机朗读。ElevenLabs 连不上（没部署、没填密匙、网络不通）时用。
 * 轮流说话，AI 说的时候不听。
 */
final class CallVoicePhone implements CallVoice {

    private static final int MAX_SILENT = 3;

    private final Context app;
    private final String xinfa;
    private final String opening;
    private final String system;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<ChatStore.Msg> history = new ArrayList<>();

    private TextToSpeech tts;
    private SpeechRecognizer ear;
    private boolean onDevice;
    private boolean triedBoth;
    private boolean live;
    private boolean stopped;
    private int silent;
    private int utterance;

    CallVoicePhone(Context c, String xinfa, String opening, String system, Listener listener) {
        this.app = c.getApplicationContext();
        this.xinfa = xinfa;
        this.opening = opening;
        this.system = system;
        this.listener = listener;
    }

    @Override
    public void start() {
        if (!SpeechRecognizer.isRecognitionAvailable(app) && !onDeviceAvailable()) {
            main.post(() -> down("no_recognizer"));
            return;
        }
        onDevice = onDeviceAvailable();
        tts = new TextToSpeech(app, status -> main.post(() -> {
            if (stopped) return;
            if (status != TextToSpeech.SUCCESS) {
                down("no_tts");
                return;
            }
            int lang = tts.setLanguage(Strings.en() ? Locale.US : Locale.SIMPLIFIED_CHINESE);
            if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                down("tts_language");
                return;
            }
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { main.post(CallVoicePhone.this::listen); }
                @Override public void onError(String id) { main.post(CallVoicePhone.this::listen); }
            });
            live = true;
            listener.onLive();
            say(opening);
        }));
    }

    private boolean onDeviceAvailable() {
        return Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app);
    }

    private void say(String text) {
        if (stopped) return;
        history.add(new ChatStore.Msg("assistant", text));
        listener.onLine(false, text);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "call" + (utterance++));
    }

    private void listen() {
        if (stopped) return;
        if (ear == null) {
            ear = onDevice && Build.VERSION.SDK_INT >= 31
                    ? SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
                    : SpeechRecognizer.createSpeechRecognizer(app);
            ear.setRecognitionListener(new Ears());
        }
        ear.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Strings.en() ? "en-US" : "zh-CN"));
    }

    private void heard(String text) {
        silent = 0;
        listener.onLine(true, text);
        List<ChatStore.Msg> prior = new ArrayList<>(history);
        history.add(new ChatStore.Msg("user", text));
        JSONArray msgs;
        try {
            msgs = ChatClient.toMessagesJson(system, prior, text);
        } catch (Exception e) {
            down("ai");
            return;
        }
        ChatClient.sendRouted(app, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) {
                main.post(() -> {
                    String t = fullText == null ? "" : fullText.trim();
                    if (t.isEmpty()) down("ai_empty");
                    else say(t.length() > 300 ? t.substring(0, 300) : t);
                });
            }
            @Override public void onError(String friendlyMsg) {
                main.post(() -> down("ai"));
            }
        }, false, xinfa);
    }

    private final class Ears implements RecognitionListener {
        @Override public void onResults(Bundle results) {
            if (stopped) return;
            ArrayList<String> r = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (r == null || r.isEmpty() || r.get(0).trim().isEmpty()) again();
            else heard(r.get(0).trim());
        }

        @Override public void onError(int error) {
            if (stopped) return;
            if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                again();
                return;
            }
            // 本机识别没有中文包、或在线识别连不上：换另一个再试一次
            if (!triedBoth && (onDevice ? SpeechRecognizer.isRecognitionAvailable(app) : onDeviceAvailable())) {
                triedBoth = true;
                onDevice = !onDevice;
                ear.destroy();
                ear = null;
                main.post(CallVoicePhone.this::listen);
                return;
            }
            down("recognizer_" + error);
        }

        private void again() {
            if (++silent >= MAX_SILENT) down("silent");
            else main.postDelayed(CallVoicePhone.this::listen, 300);
        }

        @Override public void onReadyForSpeech(Bundle params) { }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float rmsdB) { }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onPartialResults(Bundle partialResults) { }
        @Override public void onEvent(int eventType, Bundle params) { }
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
        if (ear != null) {
            ear.destroy();
            ear = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }
}
