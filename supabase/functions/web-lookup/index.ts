// 入口：逻辑和契约在 handler.ts。部署时网关保持 verify_jwt 打开。
import { handle } from "./handler.ts";

const env = {
  supabaseUrl: Deno.env.get("SUPABASE_URL") ?? "",
  anonKey: Deno.env.get("SUPABASE_ANON_KEY") ?? "",
  serviceKey: Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "",
  exaKey: Deno.env.get("EXA_API_KEY") ?? "",
};

const json = (body: unknown, status: number) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return json({ ok: false, reason: "method_not_allowed" }, 405);
  let input: unknown = {};
  try {
    input = await req.json();
  } catch { /* 空体走参数校验 */ }
  try {
    const out = await handle(env, req.headers.get("Authorization") ?? "", input);
    return json(out.body, out.status);
  } catch {
    return json({ ok: false, reason: "error" }, 500);
  }
});
