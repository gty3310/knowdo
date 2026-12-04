// KnowDo 离线意图小模型 JNI 桥（v2.21.0）：llama.cpp 静态链接，GGUF 直读。
//
// 构建（本机 ~/workspace/tools/llama-build，NDK r27c + llama.cpp master）：
//   先按 build_llama.sh 交叉编译 libllama/libggml 静态库，再用 NDK clang++
//   把本文件与静态库链成 app/src/main/jniLibs/arm64-v8a/libknowdo_llama.so
//   （脚本：~/workspace/knowdo-release/build_llama_jni.sh）。
// 产物 .so 随仓提交，Gradle 构建不需要 NDK。
//
// 语义：
// - nCreate 一次加载模型与上下文（n_ctx 由 Java 侧传，定稿 2048）。
// - nGenerate 带前缀 KV 复用：上下文里保留上一次 prompt 的 KV，新 prompt
//   与之求最长公共前缀、只回收分叉尾巴再续算——system 前缀在同一场里
//   基本不变，稳态调用不再重算整段提示词（桌面实测首句 40 秒尖峰的
//   落地对策之一；另一半是 nPrewarm 在页面打开时先把前缀算进 KV）。
// - 采样：JSON grammar 约束（GBNF 由 Java 侧从 assets 读入传入）＋贪心
//   （temperature=0 的等价口径），与桌面验证管线同口径。
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <mutex>

#include "llama.h"

#define LOG_TAG "knowdo_llama"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

struct Handle {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    std::vector<llama_token> cached;   // 已算进 KV 的 prompt token（不含生成段）
    std::mutex mu;
};

std::string jstr(JNIEnv * env, jstring s) {
    if (s == nullptr) return "";
    const char * p = env->GetStringUTFChars(s, nullptr);
    std::string out = p ? p : "";
    if (p) env->ReleaseStringUTFChars(s, p);
    return out;
}

std::vector<llama_token> tokenize(const llama_vocab * vocab, const std::string & text, bool add_bos) {
    int n = (int) text.size() + 8;
    std::vector<llama_token> buf(n);
    int got = llama_tokenize(vocab, text.c_str(), (int) text.size(), buf.data(), n, add_bos, true);
    if (got < 0) {
        buf.resize(-got);
        got = llama_tokenize(vocab, text.c_str(), (int) text.size(), buf.data(), (int) buf.size(), add_bos, true);
    }
    if (got < 0) return {};
    buf.resize(got);
    return buf;
}

// 把 tokens 从位置 from 起分批 decode 进 KV（seq 0）
bool eval_tokens(Handle * h, const std::vector<llama_token> & toks, int from) {
    const int n_batch = 512;
    for (int i = from; i < (int) toks.size(); i += n_batch) {
        int chunk = std::min(n_batch, (int) toks.size() - i);
        llama_batch batch = llama_batch_init(chunk, 0, 1);
        for (int j = 0; j < chunk; j++) {
            batch.token[j] = toks[i + j];
            batch.pos[j] = i + j;
            batch.n_seq_id[j] = 1;
            batch.seq_id[j][0] = 0;
            batch.logits[j] = (i + j == (int) toks.size() - 1) ? 1 : 0;
        }
        batch.n_tokens = chunk;
        int rc = llama_decode(h->ctx, batch);
        llama_batch_free(batch);
        if (rc != 0) return false;
    }
    return true;
}

// 让 KV 与 toks 对齐：公共前缀保留，分叉尾巴回收，再续算剩余段
bool sync_kv(Handle * h, const std::vector<llama_token> & toks) {
    size_t common = 0;
    while (common < h->cached.size() && common < toks.size()
           && h->cached[common] == toks[common]) common++;
    if (common < h->cached.size()) {
        if (!llama_memory_seq_rm(llama_get_memory(h->ctx), 0, (llama_pos) common, -1)) {
            llama_memory_clear(llama_get_memory(h->ctx), true);
            common = 0;
        }
    }
    if (common < toks.size() && !eval_tokens(h, toks, (int) common)) return false;
    h->cached = toks;
    return true;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_ti_tasktimer_LlamaNative_nCreate(JNIEnv * env, jclass, jstring path, jint n_ctx, jint n_threads) {
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    llama_model * model = llama_model_load_from_file(jstr(env, path).c_str(), mp);
    if (model == nullptr) { LOGE("model load failed"); return 0; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) n_ctx;
    cp.n_batch = 512;
    cp.n_threads = (uint32_t) n_threads;
    cp.n_threads_batch = (uint32_t) n_threads;
    llama_context * ctx = llama_init_from_model(model, cp);
    if (ctx == nullptr) {
        LOGE("ctx init failed");
        llama_model_free(model);
        return 0;
    }
    Handle * h = new Handle();
    h->model = model;
    h->ctx = ctx;
    h->vocab = llama_model_get_vocab(model);
    return (jlong) (intptr_t) h;
}

// 预热：把前缀文本算进 KV 并留住（不生成）。页面打开时先调，撞冷启动的是它不是用户
JNIEXPORT void JNICALL
Java_com_ti_tasktimer_LlamaNative_nPrewarm(JNIEnv * env, jclass, jlong ptr, jstring prefix) {
    Handle * h = (Handle *) (intptr_t) ptr;
    if (h == nullptr) return;
    std::lock_guard<std::mutex> lock(h->mu);
    std::vector<llama_token> toks = tokenize(h->vocab, jstr(env, prefix), true);
    if (!toks.empty()) sync_kv(h, toks);
}

JNIEXPORT jstring JNICALL
Java_com_ti_tasktimer_LlamaNative_nGenerate(JNIEnv * env, jclass, jlong ptr, jstring prompt,
                                            jstring grammar, jint max_tokens) {
    Handle * h = (Handle *) (intptr_t) ptr;
    if (h == nullptr) return env->NewStringUTF("");
    std::lock_guard<std::mutex> lock(h->mu);
    std::vector<llama_token> toks = tokenize(h->vocab, jstr(env, prompt), true);
    if (toks.empty() || !sync_kv(h, toks)) return env->NewStringUTF("");

    std::string gbnf = jstr(env, grammar);
    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!gbnf.empty()) {
        llama_sampler * g = llama_sampler_init_grammar(h->vocab, gbnf.c_str(), "root");
        if (g != nullptr) llama_sampler_chain_add(smpl, g);
    }
    llama_sampler_chain_add(smpl, llama_sampler_init_greedy());

    std::string out;
    int n_past = (int) toks.size();
    for (int i = 0; i < (int) max_tokens; i++) {
        llama_token tok = llama_sampler_sample(smpl, h->ctx, -1);
        if (llama_vocab_is_eog(h->vocab, tok)) break;
        char piece[256];
        int pn = llama_token_to_piece(h->vocab, tok, piece, sizeof(piece), 0, true);
        if (pn > 0) out.append(piece, pn);
        llama_sampler_accept(smpl, tok);
        llama_batch batch = llama_batch_init(1, 0, 1);
        batch.token[0] = tok;
        batch.pos[0] = n_past++;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;
        batch.n_tokens = 1;
        int rc = llama_decode(h->ctx, batch);
        llama_batch_free(batch);
        if (rc != 0) break;
    }
    llama_sampler_free(smpl);
    // 生成段不留在 KV 里：回收到 prompt 末尾，下次调用只对齐 prompt 前缀
    llama_memory_seq_rm(llama_get_memory(h->ctx), 0, (llama_pos) toks.size(), -1);
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_ti_tasktimer_LlamaNative_nFree(JNIEnv *, jclass, jlong ptr) {
    Handle * h = (Handle *) (intptr_t) ptr;
    if (h == nullptr) return;
    if (h->ctx) llama_free(h->ctx);
    if (h->model) llama_model_free(h->model);
    delete h;
}

} // extern "C"
