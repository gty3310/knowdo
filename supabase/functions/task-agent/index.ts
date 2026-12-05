// 知行 KnowDo · 任务 Agent（docs/STRUCTURED-OUTPUT-RESEARCH.zh.md 落地第 1、2 步）
//
// 路由在 App 侧（ChatPanel.looksLikeTaskWork）：判成「要动任务」的那句话先来这里；
// 本函数用 strict tool calling 让模型必须调用 propose_task_action，校验不过回喂
// 重试一次，仍不过就 fail-closed（ok:false），App 退回老的聊天通道，绝不静默装作出过卡。
//
// 契约：
// - 入参 JSON：{
//     messages: [{ role: "user"|"assistant", content: string }]  // 最近若干轮，最后一条是用户这句
//     tasks: [{ ref, title, done?, running?, deadline?, durationMinutes?, priority?, repeat? }]  // ref 是临时序号
//     currentRef: number|null, today: "YYYY-MM-DD", now?: "HH:mm", lang?: "zh"|"en"
//   }
//   真实任务 id 从不下发给模型；App 自己保存 ref→taskId 映射。
// - 成功：200 { ok:true, model, action, reply, proposal|null, attempts }
//   action=none 表示模型判定不是任务操作（proposal 为 null），App 改走普通聊天。
//   action=ask_clarify 表示要改/删的任务找不到或指代不清（proposal 为 null），reply 是反问，candidates 是最可能的几件的序号，App 显示反问＋点选清单、不出提案卡。
// - 失败（校验两次不过/上游全败/未配置）：200 { ok:false, reason, model?, errors? } 或 4xx/5xx。
// - 模型线：gpt-oss-120b 优先（OpenRouter 上 strict/tools 支持最广），qwen3-32b 兜底；
//   data_collection=deny；注：require_parameters 曾实测把端点筛到零、上游回 404（2026-12-05），
//   已去掉——合规靠 validateArgs 校验＋重试＋fail-closed，不靠端点筛选。
//   parallel_tool_calls=false。
// - 部署：supabase functions deploy task-agent（与 chat-proxy 同样的 verify_jwt 设置）；
//   复用既有 secret OPENROUTER_API_KEY，Key 永不进仓库、永不进 APK。

import {
  type AgentContext,
  buildSystemPrompt,
  parseArgs,
  TOOL,
  TOOL_NAME,
  validateArgs,
} from "./contract.ts";

const OPENROUTER_API_KEY = Deno.env.get("OPENROUTER_API_KEY") ?? "";
const OPENROUTER_URL = "https://openrouter.ai/api/v1/chat/completions";
const MODELS = ["openai/gpt-oss-120b", "qwen/qwen3-32b"];
const MAX_HISTORY = 12;
const MAX_CONTENT = 4000;
const UPSTREAM_TIMEOUT_MS = 30_000;

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", ...CORS },
  });
}

type Msg = Record<string, unknown>;

interface CallOutcome {
  kind: "tool" | "no_tool" | "http_error";
  status?: number;
  detail?: string;
  assistant?: Msg; // 原样回带的 assistant 消息（重试时回喂用）
  toolCallId?: string;
  args?: unknown;
}

async function callModel(model: string, messages: Msg[]): Promise<CallOutcome> {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), UPSTREAM_TIMEOUT_MS);
  try {
    const r = await fetch(OPENROUTER_URL, {
      method: "POST",
      signal: ctrl.signal,
      headers: {
        "Authorization": `Bearer ${OPENROUTER_API_KEY}`,
        "Content-Type": "application/json",
        "X-Title": "KnowDo task-agent",
      },
      body: JSON.stringify({
        model,
        messages,
        tools: [TOOL],
        tool_choice: { type: "function", function: { name: TOOL_NAME } },
        parallel_tool_calls: false,
        max_tokens: 1500,
        provider: { data_collection: "deny" },
      }),
    });
    const text = await r.text();
    if (!r.ok) return { kind: "http_error", status: r.status, detail: text.slice(0, 300) };
    let body: Record<string, unknown>;
    try { body = JSON.parse(text); } catch { return { kind: "http_error", status: 502, detail: "bad_json" }; }
    const choice = (body.choices as Msg[] | undefined)?.[0];
    const msg = choice?.message as Msg | undefined;
    const calls = msg?.tool_calls as Msg[] | undefined;
    const call = calls?.find((c) => (c.function as Msg | undefined)?.name === TOOL_NAME) ?? calls?.[0];
    if (!msg || !call) return { kind: "no_tool", detail: String(msg?.content ?? "").slice(0, 300) };
    const fn = call.function as Msg;
    return {
      kind: "tool",
      assistant: { role: "assistant", content: msg.content ?? null, tool_calls: [call] },
      toolCallId: String(call.id ?? "call_0"),
      args: parseArgs(fn.arguments),
    };
  } catch (e) {
    return { kind: "http_error", status: 504, detail: String(e).slice(0, 200) };
  } finally {
    clearTimeout(timer);
  }
}

function cleanHistory(raw: unknown): Msg[] {
  if (!Array.isArray(raw)) return [];
  const out: Msg[] = [];
  for (const m of raw.slice(-MAX_HISTORY)) {
    if (typeof m !== "object" || m === null) continue;
    const role = (m as Msg).role;
    const content = (m as Msg).content;
    if ((role !== "user" && role !== "assistant") || typeof content !== "string") continue;
    if (!content.trim()) continue;
    out.push({ role, content: content.slice(0, MAX_CONTENT) });
  }
  return out;
}

function cleanContext(b: Record<string, unknown>): AgentContext | null {
  const today = typeof b.today === "string" && /^\d{4}-\d{2}-\d{2}$/.test(b.today) ? b.today : null;
  if (!today) return null;
  const tasks = Array.isArray(b.tasks) ? b.tasks : [];
  const clean = [];
  for (const t of tasks.slice(0, 60)) {
    if (typeof t !== "object" || t === null) continue;
    const o = t as Record<string, unknown>;
    if (typeof o.ref !== "number" || !Number.isInteger(o.ref) || typeof o.title !== "string") continue;
    clean.push({
      ref: o.ref,
      title: o.title.slice(0, 200),
      done: o.done === true,
      deadline: typeof o.deadline === "string" ? o.deadline : null,
      durationMinutes: typeof o.durationMinutes === "number" ? o.durationMinutes : null,
      priority: typeof o.priority === "string" ? o.priority : null,
      repeat: typeof o.repeat === "string" ? o.repeat : null,
      running: o.running === true,
    });
  }
  const currentRef = typeof b.currentRef === "number" && clean.some((t) => t.ref === b.currentRef)
    ? b.currentRef as number : null;
  return {
    tasks: clean,
    currentRef,
    today,
    now: typeof b.now === "string" ? b.now.slice(0, 5) : undefined,
    lang: typeof b.lang === "string" ? b.lang : "zh",
  };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { headers: CORS });
  if (req.method !== "POST") return json({ ok: false, reason: "method_not_allowed" }, 405);
  if (!OPENROUTER_API_KEY) return json({ ok: false, reason: "proxy_not_configured" }, 500);

  let body: Record<string, unknown>;
  try { body = await req.json(); } catch { return json({ ok: false, reason: "bad_json" }, 400); }
  const ctx = cleanContext(body);
  const history = cleanHistory(body.messages);
  if (!ctx || history.length === 0 || history[history.length - 1].role !== "user") {
    return json({ ok: false, reason: "bad_request" }, 400);
  }

  const base: Msg[] = [{ role: "system", content: buildSystemPrompt(ctx) }, ...history];
  let lastReason = "upstream_failed";
  let lastErrors: string[] | undefined;
  let attempts = 0;

  for (const model of MODELS) {
    let messages = base;
    // 每条模型线：首调＋校验失败回喂重试 1 次
    for (let round = 0; round < 2; round++) {
      attempts++;
      const res = await callModel(model, messages);
      if (res.kind === "http_error") {
        lastReason = `http_${res.status}`;
        console.log(JSON.stringify({ stage: "upstream", model, status: res.status, detail: res.detail }));
        break; // 上游错：换下一条模型线
      }
      if (res.kind === "no_tool") {
        lastReason = "no_tool_call";
        console.log(JSON.stringify({ stage: "no_tool", model }));
        break; // tool_choice 强制下仍不调 → 这条线不可靠，换线
      }
      const v = validateArgs(res.args, ctx);
      if (v.ok) {
        console.log(JSON.stringify({ stage: "ok", model, action: v.action, attempts }));
        return json({
          ok: true,
          model,
          action: v.action,
          reply: v.reply ?? "",
          proposal: v.proposal ?? null,
          candidates: v.candidates ?? [],
          attempts,
        });
      }
      lastReason = "validation_failed";
      lastErrors = v.errors;
      console.log(JSON.stringify({ stage: "invalid", model, round, errors: v.errors }));
      if (round === 0) {
        messages = [
          ...base,
          res.assistant!,
          {
            role: "tool",
            tool_call_id: res.toolCallId,
            content: "校验没通过，请修正后重新调用 propose_task_action：\n- " + v.errors.join("\n- "),
          },
        ];
      }
    }
    // 校验连续两次不过：按调研结论 fail-closed，不再换线硬凑
    if (lastReason === "validation_failed") break;
  }

  return json({ ok: false, reason: lastReason, errors: lastErrors, attempts });
});
