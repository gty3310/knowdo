// 知行 KnowDo · 任务 Agent HTTP 入口（Supabase Edge Function，Deno）。
// 契约与核心循环见 agent.ts；结构合同见 contract.ts。
// 部署：supabase functions deploy task-agent（verify_jwt 设置与 chat-proxy 保持一致）；
// 复用既有 secret OPENROUTER_API_KEY，Key 永不进仓库、永不进 APK。

import { CORS, runAgent } from "./agent.ts";

const OPENROUTER_API_KEY = Deno.env.get("OPENROUTER_API_KEY") ?? "";

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", ...CORS },
  });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { headers: CORS });
  if (req.method !== "POST") return json({ ok: false, reason: "method_not_allowed" }, 405);
  let body: Record<string, unknown>;
  try { body = await req.json(); } catch { return json({ ok: false, reason: "bad_json" }, 400); }
  const r = await runAgent(body, OPENROUTER_API_KEY);
  return json(r.body, r.status);
});
