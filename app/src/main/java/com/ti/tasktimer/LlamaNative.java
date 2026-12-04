package com.ti.tasktimer;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * llama.cpp JNI 桥的 Java 侧（v2.21.0 离线意图小样）：原生库
 * libknowdo_llama.so 由 NDK r27c＋llama.cpp 交叉编译、静态链接后随仓
 * 提交在 jniLibs（构建脚本 ~/workspace/knowdo-release/build_llama_jni.sh），
 * Gradle 构建不依赖 NDK。库加载失败（机型/ABI 不合等）时 available()
 * 返回 false，LlmIntentEngine 据此如实降级，绝不假装接通。
 *
 * 口径与桌面验证管线一致：n_ctx=2048、temperature=0（原生侧贪心）、
 * max_tokens=96、JSON grammar 约束（assets/json.gbnf）；前缀 KV 复用与
 * 预热在原生侧（见 jni_llama.cpp 类头注）。
 */
public final class LlamaNative {
    private static final boolean LOADED;
    static {
        boolean ok;
        try {
            System.loadLibrary("knowdo_llama");
            ok = true;
        } catch (Throwable t) {
            ok = false;
        }
        LOADED = ok;
    }

    private static String grammarCache;

    private LlamaNative() { }

    public static boolean available() { return LOADED; }

    static native long nCreate(String modelPath, int nCtx, int nThreads);
    static native void nPrewarm(long handle, String prefix);
    static native String nGenerate(long handle, String prompt, String grammar, int maxTokens);
    static native void nFree(long handle);

    /** JSON grammar 原文（assets/json.gbnf，llama.cpp 官方 grammars 同名文件）。 */
    public static synchronized String jsonGrammar(Context c) {
        if (grammarCache != null) return grammarCache;
        try {
            InputStream in = c.getAssets().open("json.gbnf");
            grammarCache = TaskStore.readAll(in);
        } catch (Exception e) {
            grammarCache = "";
        }
        return grammarCache;
    }

    /** 一次推理会话：句柄＋同步（推理串行，检查页单线程用）。 */
    public static final class Session {
        private long handle;
        private String warmedPrefix = "";

        public synchronized boolean open(File modelFile) {
            if (!LOADED || modelFile == null || !modelFile.exists()) return false;
            if (handle != 0) return true;
            int threads = Math.max(2, Math.min(4,
                    Runtime.getRuntime().availableProcessors() / 2));
            handle = nCreate(modelFile.getAbsolutePath(), 2048, threads);
            return handle != 0;
        }

        public synchronized boolean isOpen() { return handle != 0; }

        /** 预热：把 system 前缀先算进 KV（同一前缀重复调是 no-op）。 */
        public synchronized void prewarm(String prefix) {
            if (handle == 0 || prefix == null || prefix.equals(warmedPrefix)) return;
            warmedPrefix = prefix;
            try { nPrewarm(handle, prefix); } catch (Throwable ignored) { }
        }

        /** 生成：返回模型原始输出（未解析），失败返回空串。须在后台线程调。 */
        public synchronized String generate(String prompt, String grammar) {
            if (handle == 0) return "";
            try {
                String out = nGenerate(handle, prompt, grammar == null ? "" : grammar, 96);
                return out == null ? "" : out;
            } catch (Throwable t) {
                return "";
            }
        }

        public synchronized void close() {
            if (handle != 0) {
                try { nFree(handle); } catch (Throwable ignored) { }
                handle = 0;
                warmedPrefix = "";
            }
        }
    }
}
