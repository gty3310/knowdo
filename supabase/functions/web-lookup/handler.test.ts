// 运行：node --test --experimental-strip-types supabase/functions/web-lookup/handler.test.ts
// 注入假 fetch，不打真实上游。
import test from "node:test";
import assert from "node:assert/strict";
import { handle, USER_CAP } from "./handler.ts";

const env = { supabaseUrl: "http://sb", anonKey: "a", serviceKey: "s", exaKey: "e" };

function fake(mine: number, seen: string[], logOk = true): typeof fetch {
  return (async (url: any, init: any = {}) => {
    const u = String(url);
    seen.push(u);
    if (u.endsWith("/auth/v1/user")) {
      return init.headers.Authorization === "Bearer good"
        ? Response.json({ id: "u1" })
        : new Response("", { status: 401 });
    }
    if (u.includes("web_lookup_log")) {
      if (init.method === "POST") return new Response(null, { status: logOk ? 201 : 404 });
      return new Response(null, { headers: { "content-range": `0-0/${mine}` } });
    }
    return Response.json({ results: [{ title: "T", url: "http://x", highlights: ["H"], text: "body" }] });
  }) as typeof fetch;
}

const toExa = (seen: string[]) => seen.some((u) => u.includes("api.exa.ai"));

test("未登录不查", async () => {
  const seen: string[] = [];
  const out = await handle(env, "Bearer anon", { kind: "search", q: "x" }, fake(1, seen));
  assert.equal(out.status, 401);
  assert.ok(!toExa(seen));
});

test("查资料回标题、摘录、来源", async () => {
  const out = await handle(env, "Bearer good", { kind: "search", q: "x" }, fake(1, []));
  assert.equal(out.body.text, "T\nH\nhttp://x");
});

test("超过每日上限、记数表不可用都不查", async () => {
  for (const [f, status] of [[USER_CAP + 1, 429], [1, 500]] as const) {
    const seen: string[] = [];
    const out = await handle(env, "Bearer good", { kind: "search", q: "x" }, fake(f, seen, status === 429));
    assert.equal(out.status, status);
    assert.ok(!toExa(seen));
  }
});

test("网址和种类要合格", async () => {
  for (const input of [{ kind: "page", q: "file:///etc" }, { kind: "other", q: "x" }, { kind: "search", q: "" }]) {
    const out = await handle(env, "Bearer good", input, fake(1, []));
    assert.equal(out.status, 400);
  }
});
