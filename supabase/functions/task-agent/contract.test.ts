// 运行：node --test --experimental-strip-types supabase/functions/task-agent/contract.test.ts
import test from "node:test";
import assert from "node:assert/strict";
import { buildSystemPrompt, PARAMETERS_SCHEMA, parseArgs, validateArgs } from "./contract.ts";

const ctx = {
  tasks: [
    { ref: 1, title: "写周报", deadline: "2026-12-05", durationMinutes: 30 },
    { ref: 2, title: "跑步", repeat: "daily" },
  ],
  currentRef: null,
  today: "2026-12-05",
};

const blank = {
  ref: null, title: null, durationMinutes: null, deadline: null,
  nextStartAt: null, priority: null, subtasks: null, tasks: null, candidates: null,
};

test("strict schema: every property is required", () => {
  const props = Object.keys(PARAMETERS_SCHEMA.properties);
  assert.deepEqual([...PARAMETERS_SCHEMA.required].sort(), props.sort());
  const item = PARAMETERS_SCHEMA.properties.tasks.items;
  assert.deepEqual([...item.required].sort(), Object.keys(item.properties).sort());
});

test("create ok, nulls dropped", () => {
  const v = validateArgs({ ...blank, action: "create", reply: "好", title: " 买菜 ", priority: "must" }, ctx);
  assert.equal(v.ok, true);
  assert.deepEqual(v.proposal, { action: "create", title: "买菜", priority: "must" });
});

test("create without title fails", () => {
  const v = validateArgs({ ...blank, action: "create", reply: "" }, ctx);
  assert.equal(v.ok, false);
});

test("update with unknown ref is rejected (no invented ids)", () => {
  const v = validateArgs({ ...blank, action: "update", reply: "", ref: 9, durationMinutes: 20 }, ctx);
  assert.equal(v.ok, false);
  assert.match(v.errors[0], /序号/);
});

test("update falls back to currentRef", () => {
  const v = validateArgs({ ...blank, action: "update", reply: "", durationMinutes: 20 }, { ...ctx, currentRef: 2 });
  assert.equal(v.ok, true);
  assert.deepEqual(v.proposal, { action: "update", ref: 2, durationMinutes: 20 });
});

test("delete does NOT fall back to currentRef", () => {
  const v = validateArgs({ ...blank, action: "delete", reply: "" }, { ...ctx, currentRef: 2 });
  assert.equal(v.ok, false);
});

test("ask_clarify passes with a question, fails without", () => {
  const v = validateArgs({ ...blank, action: "ask_clarify", reply: "你说的是哪一件？" }, ctx);
  assert.equal(v.ok, true);
  assert.equal(v.action, "ask_clarify");
  assert.equal(v.proposal, undefined);
  assert.equal(validateArgs({ ...blank, action: "ask_clarify", reply: " " }, ctx).ok, false);
});

test("ask_clarify keeps only in-list candidates, deduped, max 5", () => {
  const v = validateArgs({ ...blank, action: "ask_clarify", reply: "哪件？", candidates: [2, 9, 2, 1] }, ctx);
  assert.deepEqual(v.candidates, [2, 1]);
  const w = validateArgs({ ...blank, action: "ask_clarify", reply: "哪件？", candidates: null }, ctx);
  assert.deepEqual(w.candidates, []);
});

test("update with no fields fails", () => {
  const v = validateArgs({ ...blank, action: "update", reply: "", ref: 1 }, ctx);
  assert.equal(v.ok, false);
});

test("delete ok", () => {
  const v = validateArgs({ ...blank, action: "delete", reply: "", ref: 1 }, ctx);
  assert.deepEqual(v.proposal, { action: "delete", ref: 1 });
});

test("bad date formats are rejected", () => {
  const v = validateArgs({ ...blank, action: "create", reply: "", title: "x", deadline: "明天", nextStartAt: "2026-12-06 09:00" }, ctx);
  assert.equal(v.ok, false);
  assert.equal(v.errors.length, 2);
});

test("create_batch normalizes repeat/assignee", () => {
  const item = { title: "a", durationMinutes: null, deadline: null, nextStartAt: null, priority: null,
    repeat: "weekly", repeatWeekdays: [3, 1, 3], assignee: "ai", subtasks: null };
  const item2 = { ...item, title: "b", repeat: "none", repeatWeekdays: null, assignee: "human" };
  const v = validateArgs({ ...blank, action: "create_batch", reply: "", tasks: [item, item2] }, ctx);
  assert.equal(v.ok, true);
  assert.deepEqual(v.proposal, { action: "create_batch", tasks: [
    { title: "a", repeat: "weekly", repeatWeekdays: [1, 3], assignee: "ai" }, { title: "b" }] });
});

test("weekly without weekdays fails", () => {
  const item = { title: "a", durationMinutes: null, deadline: null, nextStartAt: null, priority: null,
    repeat: "weekly", repeatWeekdays: [], assignee: "human", subtasks: null };
  assert.equal(validateArgs({ ...blank, action: "create_batch", reply: "", tasks: [item] }, ctx).ok, false);
});

test("none passes without proposal", () => {
  const v = validateArgs({ ...blank, action: "none", reply: "聊聊" }, ctx);
  assert.equal(v.ok, true);
  assert.equal(v.proposal, undefined);
});

test("parseArgs tolerates fences", () => {
  assert.deepEqual(parseArgs('```json\n{"a":1}\n```'), { a: 1 });
  assert.equal(parseArgs("nope"), null);
});

test("prompt marks the running task", () => {
  const p = buildSystemPrompt({ ...ctx, tasks: [{ ref: 1, title: "写周报", running: true }] });
  assert.match(p, /1\. 写周报（正在计时）/);
});

test("prompt stays short and lists refs", () => {
  const p = buildSystemPrompt(ctx);
  assert.ok(p.length < 1000, `prompt length ${p.length}`);
  assert.match(p, /1\. 写周报/);
});
