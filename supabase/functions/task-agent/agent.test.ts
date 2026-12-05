// 运行：node --test --experimental-strip-types supabase/functions/task-agent/agent.test.ts
// 核心循环单测：注入假 fetch，不打真实上游。
import test from "node:test";
import assert from "node:assert/strict";
import { runAgent } from "./agent.ts";

const blank = {
  ref: null, title: null, durationMinutes: null, deadline: null, nextStartAt: null,
  priority: null, subtasks: null, tasks: null, candidates: null,
};
const body = {
  messages: [{ role: "user", content: "写周报改成20分钟" }],
  tasks: [{ ref: 1, title: "写周报" }],
  currentRef: null,
  today: "2026-12-05",
};

function toolResponse(args: unknown): Response {
  return new Response(JSON.stringify({
    choices: [{ message: { content: null, tool_calls: [{ id: "c1", type: "function",
      function: { name: "propose_task_action", arguments: JSON.stringify(args) } }] } }],
  }), { status: 200 });
}

function scripted(steps: Array<(req: Record<string, unknown>) => Response>) {
  const seen: Record<string, unknown>[] = [];
  const f = (async (_url: unknown, init: { body: string }) => {
    const req = JSON.parse(init.body);
    seen.push(req);
    const step = steps[seen.length - 1];
    if (!step) throw new Error("unexpected extra call");
    return step(req);
  }) as unknown as typeof fetch;
  return { f, seen };
}

test("valid on first try", async () => {
  const { f, seen } = scripted([() => toolResponse({ ...blank, action: "update", reply: "好", ref: 1, durationMinutes: 20 })]);
  const r = await runAgent(body, "k", f);
  assert.equal(r.body.ok, true);
  assert.deepEqual(r.body.proposal, { action: "update", ref: 1, durationMinutes: 20 });
  assert.equal(seen.length, 1);
  assert.deepEqual(seen[0].tool_choice, { type: "function", function: { name: "propose_task_action" } });
  assert.equal(seen[0].parallel_tool_calls, false);
});

test("invalid then fixed: error is fed back as a tool message", async () => {
  const { f, seen } = scripted([
    () => toolResponse({ ...blank, action: "update", reply: "", ref: 9, durationMinutes: 20 }),
    () => toolResponse({ ...blank, action: "update", reply: "好", ref: 1, durationMinutes: 20 }),
  ]);
  const r = await runAgent(body, "k", f);
  assert.equal(r.body.ok, true);
  assert.equal(r.body.attempts, 2);
  const msgs = seen[1].messages as Array<Record<string, unknown>>;
  assert.equal(msgs.at(-1)!.role, "tool");
  assert.match(String(msgs.at(-1)!.content), /序号/);
});

test("invalid twice: fail-closed, no model switch", async () => {
  const bad = () => toolResponse({ ...blank, action: "update", reply: "", ref: 9, durationMinutes: 20 });
  const { f, seen } = scripted([bad, bad]);
  const r = await runAgent(body, "k", f);
  assert.equal(r.body.ok, false);
  assert.equal(r.body.reason, "validation_failed");
  assert.equal(seen.length, 2);
});

test("upstream error switches to the next model", async () => {
  const { f, seen } = scripted([
    () => new Response("nope", { status: 503 }),
    () => toolResponse({ ...blank, action: "none", reply: "" }),
  ]);
  const r = await runAgent(body, "k", f);
  assert.equal(r.body.ok, true);
  assert.equal(r.body.action, "none");
  assert.equal(seen[1].model, "qwen/qwen3-32b");
});

test("bad request and missing key", async () => {
  const { f } = scripted([]);
  assert.equal((await runAgent({ ...body, today: "x" }, "k", f)).status, 400);
  assert.equal((await runAgent(body, "", f)).status, 500);
});
