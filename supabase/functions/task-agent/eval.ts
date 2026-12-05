// 任务 Agent 真模型跑测（不进函数部署包，只在桌面/VM/CI 手动跑）：
//   OPENROUTER_API_KEY=... node --experimental-strip-types supabase/functions/task-agent/eval.ts [model] [repeat]
// model 省略＝线上同款「gpt-oss-120b 优先、qwen3-32b 兜底」；给了就只测那一条线。
// 指标：动作命中率（出卡率）、误出卡率（该 none 却出卡）、序号命中率、槽位命中率、fail-closed 率、平均耗时。
import { readFileSync } from "node:fs";
import { MODELS, runAgent } from "./agent.ts";

type Obj = Record<string, unknown>;
const here = new URL(".", import.meta.url);
const fx = JSON.parse(readFileSync(new URL("eval-cases.json", here), "utf8"));
const key = process.env.OPENROUTER_API_KEY ?? "";
if (!key) { console.error("need OPENROUTER_API_KEY"); process.exit(2); }
const models = process.argv[2] ? [process.argv[2]] : MODELS;
const repeat = Number(process.argv[3] ?? 1);

function check(exp: Obj, body: Obj): string[] {
  const miss: string[] = [];
  if (!body.ok) return [`fail_closed:${body.reason}`];
  if (body.action !== exp.action) return [`action:${body.action}≠${exp.action}`];
  const p = (body.proposal ?? {}) as Obj;
  if (exp.ref !== undefined && p.ref !== exp.ref) miss.push(`ref:${p.ref}≠${exp.ref}`);
  for (const k of ["deadline", "priority", "durationMinutes", "nextStartAt"]) {
    if (exp[k] !== undefined && p[k] !== exp[k]) miss.push(`${k}:${p[k]}≠${exp[k]}`);
  }
  if (exp.titleHas && !String(p.title ?? "").includes(String(exp.titleHas))) miss.push(`title:${p.title}`);
  if (exp.hasSubtasks && !(Array.isArray(p.subtasks) && p.subtasks.length > 0)) miss.push("subtasks:empty");
  if (exp.count !== undefined && (p.tasks as unknown[] | undefined)?.length !== exp.count) {
    miss.push(`count:${(p.tasks as unknown[] | undefined)?.length}≠${exp.count}`);
  }
  if (Array.isArray(exp.candidatesInclude)) {
    const c = (body.candidates ?? []) as number[];
    for (const r of exp.candidatesInclude as number[]) if (!c.includes(r)) miss.push(`candidates:${JSON.stringify(c)}`);
  }
  return miss;
}

let n = 0, actionHit = 0, full = 0, falseCard = 0, noneCases = 0, failClosed = 0, refCases = 0, refHit = 0, ms = 0;
for (let k = 0; k < repeat; k++) {
  for (const c of fx.cases) {
    const t0 = Date.now();
    const r = await runAgent({
      messages: [{ role: "user", content: c.text }],
      tasks: fx.tasks, currentRef: null, today: fx.today, now: fx.now, lang: "zh",
    }, key, fetch, models);
    const dt = Date.now() - t0;
    ms += dt; n++;
    const body = r.body as Obj;
    const miss = check(c.expect, body);
    if (!body.ok) failClosed++;
    if (body.ok && body.action === c.expect.action) actionHit++;
    if (miss.length === 0) full++;
    if (c.expect.action === "none") { noneCases++; if (body.ok && body.action !== "none" && body.action !== "ask_clarify") falseCard++; }
    if (c.expect.ref !== undefined) { refCases++; if ((body.proposal as Obj | null)?.ref === c.expect.ref) refHit++; }
    console.log(`${miss.length ? "✗" : "✓"} ${c.id} ${dt}ms ${body.model ?? "-"} a${body.attempts ?? "-"} ${c.text}` +
      (miss.length ? `  → ${miss.join(" ")}  ${JSON.stringify(body.proposal ?? body.reply ?? "")}` : ""));
  }
}
const pct = (a: number, b: number) => b ? `${(100 * a / b).toFixed(1)}% (${a}/${b})` : "-";
console.log("\n== 汇总 ==");
console.log("模型线：", models.join(" → "));
console.log("动作命中（出卡率）：", pct(actionHit, n));
console.log("全字段命中：", pct(full, n));
console.log("误出卡率（该 none 却出卡）：", pct(falseCard, noneCases));
console.log("序号命中：", pct(refHit, refCases));
console.log("fail-closed：", pct(failClosed, n));
console.log("平均耗时：", Math.round(ms / Math.max(n, 1)), "ms");
