package com.ti.tasktimer;

import android.content.Context;

import java.io.File;
import java.util.List;

/**
 * 小模型层意图引擎（v2.21.0 安卓小样）：Qwen2.5-1.5B-Instruct GGUF
 * Q4_K_M（1,117,320,736 字节，不进安装包，IntentModel 单独下载），
 * llama.cpp JNI 直读，与桌面三轮验证同一引擎、同一管线：
 * system prompt＝评测定稿 system_prompt_r2.txt 原文（assets/
 * intent_system_prompt.txt，候选名单一行换成本地真实任务）、
 * n_ctx=2048、temperature=0、max_tokens=96、JSON grammar 约束，
 * 输出再过 IntentFallbacks 的 S6 管线（兜底一至六）。
 *
 * 原生库不可用/模型未就绪/推理失败 → available()=false 或 recognize
 * 返回 null（无意见），由 IntentCoordinator 降级到规则层与排队兜底，
 * 绝不假装判出。推理在调用方后台线程执行；本类内部串行。
 */
public final class LlmIntentEngine implements IntentEngine {
    private LlmIntentEngine() { }

    private static final LlmIntentEngine INSTANCE = new LlmIntentEngine();
    public static LlmIntentEngine get() { return INSTANCE; }

    private final LlamaNative.Session session = new LlamaNative.Session();
    private String promptTemplate;

    @Override public String name() { return "llm"; }

    @Override public boolean available(Context c) {
        return LlamaNative.available() && IntentModel.isReady(c);
    }

    /** 模型会话是否已打开（预热/推理前状态，设置页与报告留痕用）。 */
    public boolean sessionOpen() { return session.isOpen(); }

    private String systemPrompt(Context c, List<String> taskTitles) {
        if (promptTemplate == null) {
            try {
                promptTemplate = TaskStore.readAll(
                        c.getAssets().open("intent_system_prompt.txt"));
            } catch (Exception e) {
                promptTemplate = "";
            }
        }
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < taskTitles.size(); i++) {
            if (i > 0) list.append("、");
            list.append(taskTitles.get(i));
        }
        StringBuilder out = new StringBuilder();
        for (String line : promptTemplate.split("\n")) {
            if (line.startsWith("候选任务名单：")) {
                out.append("候选任务名单：").append(list).append("\n");
            } else {
                out.append(line).append("\n");
            }
        }
        return out.toString().trim();
    }

    /** ChatML 前缀（system＋user 头）：预热与生成共用，保证 KV 前缀一致。 */
    private String prefix(Context c, List<String> taskTitles) {
        return "<|im_start|>system\n" + systemPrompt(c, taskTitles)
                + "<|im_end|>\n<|im_start|>user\n";
    }

    /** 页面打开时先调：模型在位就打开会话并把 system 前缀算进 KV。 */
    public void prewarm(Context c, List<String> taskTitles) {
        if (!available(c)) return;
        File f = IntentModel.modelFile(c);
        if (f == null) return;
        if (session.open(f)) session.prewarm(prefix(c, taskTitles));
    }

    @Override
    public IntentResult recognize(Context c, String text, List<String> taskTitles) {
        if (!available(c)) return null;
        File f = IntentModel.modelFile(c);
        if (f == null) return null;
        IntentText.ensurePinyin(c);
        if (!session.open(f)) return null;
        String pre = prefix(c, taskTitles);
        session.prewarm(pre);
        String prompt = pre + text + "<|im_end|>\n<|im_start|>assistant\n";
        // grammar 由 IntentSchema.MODE 决定：默认 JSON（assets/json.gbnf，现行行为），
        // 切到 SCHEMA/SCHEMA_ENUM 后改用由同一份意图 schema 生成的 grammar
        String g = null;
        try {
            g = IntentSchema.grammar(IntentSchema.MODE, taskTitles);
        } catch (Exception e) {
            // 兜底退回 json grammar；留痕，免得切到 SCHEMA 模式后静默跑旧 grammar
            android.util.Log.w("LlmIntentEngine", "schema grammar failed, fallback to json grammar", e);
        }
        String raw = session.generate(prompt, g != null ? g : LlamaNative.jsonGrammar(c));
        if (raw == null || raw.trim().isEmpty()) return null;
        IntentResult r = IntentFallbacks.runPipeline(raw, text, taskTitles);
        r.source = "llm";
        return r;
    }
}
