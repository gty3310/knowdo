// 运行：node --test --experimental-strip-types supabase/functions/call-token/handler.test.ts
// 注入假 fetch，不打真实上游。
import test from "node:test";
import assert from "node:assert/strict";
import { agentConfig, DAILY_LIMIT, handle, MAX_SECONDS } from "./handler.ts";

const env = { supabaseUrl: "http://sb", anonKey: "a", apiKey: "k", allowed: "me@example.com" };

function fake(seen: string[], agents: unknown[] = [], email = "Me@example.com"): typeof fetch {
  return (async (url: any, init: any = {}) => {
    const u = String(url);
    seen.push(u);
    if (u.endsWith("/auth/v1/user")) {
      return init.headers.Authorization === "Bearer good"
        ? Response.json({ id: "u1", email })
        : new Response("", { status: 401 });
    }
    if (u.includes("/agents/create")) return Response.json({ agent_id: "new" });
    if (u.includes("/agents?")) return Response.json({ agents });
    return Response.json({ signed_url: "wss://x/" + new URL(u).searchParams.get("agent_id") });
  }) as typeof fetch;
}

const toEleven = (seen: string[]) => seen.some((u) => u.includes("elevenlabs"));

test("未登录、不在名单、没配置都不碰 ElevenLabs", async () => {
  for (const [auth, e, f, status] of [
    ["Bearer bad", env, "me@example.com", 401],
    ["Bearer good", env, "other@example.com", 403],
    ["Bearer good", { ...env, apiKey: "" }, "me@example.com", 500],
    ["Bearer good", { ...env, allowed: "" }, "me@example.com", 500],
  ] as const) {
    const seen: string[] = [];
    const out = await handle(e, auth, {}, fake(seen, [], f));
    assert.equal(out.status, status);
    assert.ok(!toEleven(seen));
  }
});

test("没有助手就建一个，有就复用", async () => {
  const first: string[] = [];
  assert.equal((await handle(env, "Bearer good", { lang: "zh" }, fake(first))).body.url, "wss://x/new");
  assert.ok(first.some((u) => u.endsWith("/agents/create")));
  const again: string[] = [];
  const out = await handle(env, "Bearer good", { lang: "zh" }, fake(again, [{ name: "knowdo-call-zh", agent_id: "old" }]));
  assert.equal(out.body.url, "wss://x/old");
  assert.ok(!again.some((u) => u.endsWith("/agents/create")));
});

test("助手上带硬上限", () => {
  const c = agentConfig("zh");
  assert.equal(c.conversation_config.conversation.max_duration_seconds, MAX_SECONDS);
  assert.equal(c.platform_settings.call_limits.daily_limit, DAILY_LIMIT);
  assert.equal(c.platform_settings.auth.enable_auth, true);
});
