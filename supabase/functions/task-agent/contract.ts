// 知行 KnowDo · 任务 Agent 结构合同（单一真源）
//
// 依据 docs/STRUCTURED-OUTPUT-RESEARCH.zh.md 第 5 节：
// - 提案从「正文末尾的 knowdo-proposal 代码块」改为一个 strict tool
//   （propose_task_action），由约束解码保证字段/类型/枚举合规；
// - 既有任务不下发真实 id，只给临时序号 ref（1、2、3…），模型只能回填序号，
//   编造 id 在协议层不可能发生；App 收到后再映射回真实 taskId；
// - 校验（含业务规则）在这里做一遍，失败回喂模型重试一次，仍失败 fail-closed。
//
// 本文件零依赖（纯 TS、只用可擦除语法），Deno 与 Node（--experimental-strip-types）
// 都能直接跑，单测见 contract.test.ts。调研文档建议用 Zod 作 schema 真源，这里
// 先用「一份 JSON Schema + 手写校验」落地：功能等价、可单测、无额外依赖；
// 以后要换 Zod，只换本文件，index.ts 与 App 侧协议不变。
//
// 同一份合同的另一半在 App 侧：ChatPanel.normalizeProposal / normalizeBatch /
// applyFieldsTo（字段口径、优先级枚举、weekly 星期几、BATCH_MAX）。改这里的字段
// 规则时务必同步改那边，否则会出现「函数说合规、App 说不合规」的静默退回。

export const TOOL_NAME = "propose_task_action";

export const ACTIONS = ["create", "update", "delete", "create_batch", "ask_clarify", "none"] as const;
export const PRIORITIES = ["must", "important", "secondary", "leisure"] as const;
export const BATCH_MAX = 30;

const nullable = (t: string) => ({ type: [t, "null"] });

const subtaskSchema = {
  type: "object",
  additionalProperties: false,
  required: ["title", "minutes"],
  properties: {
    title: { type: "string", description: "子任务标题" },
    minutes: { type: "integer", description: "子任务分钟数，1–600" },
  },
};

const subtasksField = {
  type: ["array", "null"],
  description: "子任务数组；给出即整体替换，总时长按子任务之和重算（此时 durationMinutes 填 null）",
  items: subtaskSchema,
};

const priorityField = {
  type: ["string", "null"],
  enum: [...PRIORITIES, null],
  description: "must=必做 important=重要 secondary=次要 leisure=休息娱乐；没说填 null",
};

const batchItemSchema = {
  type: "object",
  additionalProperties: false,
  required: ["title", "durationMinutes", "deadline", "nextStartAt", "priority",
    "repeat", "repeatWeekdays", "assignee", "subtasks"],
  properties: {
    title: { type: "string", description: "任务标题，必填" },
    durationMinutes: { ...nullable("integer"), description: "计划分钟数；没说填 null" },
    deadline: { ...nullable("string"), description: "截止日期 YYYY-MM-DD；没说填 null，不许瞎编" },
    nextStartAt: { ...nullable("string"), description: "计划开始 YYYY-MM-DDTHH:mm；没说填 null" },
    priority: priorityField,
    repeat: { type: "string", enum: ["none", "daily", "weekly"], description: "重复：none/daily/weekly" },
    repeatWeekdays: {
      type: ["array", "null"], items: { type: "integer" },
      description: "repeat=weekly 时必填，1=周一…7=周日；否则 null",
    },
    assignee: { type: "string", enum: ["human", "ai"], description: "用户明说交给 AI 做才填 ai，否则 human" },
    subtasks: subtasksField,
  },
};

/** strict tool 的参数 schema：全字段 required＋additionalProperties:false，可选项用 null。 */
export const PARAMETERS_SCHEMA = {
  type: "object",
  additionalProperties: false,
  required: ["action", "reply", "ref", "title", "durationMinutes", "deadline",
    "nextStartAt", "priority", "subtasks", "tasks", "candidates"],
  properties: {
    action: {
      type: "string",
      enum: [...ACTIONS],
      description: "create=新建一件；update=改既有任务；delete=删既有任务；create_batch=一次新建多件独立的事；ask_clarify=要改/删的任务在清单里找不到或指代不清，reply 里反问用户；none=这句话其实不是要动任务",
    },
    reply: { type: "string", description: "给用户看的一句话：交代你要做什么；ask_clarify 时写反问；不复述字段" },
    ref: {
      ...nullable("integer"),
      description: "update/delete 的目标：任务清单里的序号（只能从清单里选，delete 必须明确给出）；其余 action 填 null",
    },
    title: { ...nullable("string"), description: "create 必填；update 要改标题才填；否则 null" },
    durationMinutes: { ...nullable("integer"), description: "计划分钟数 1–1440；不改填 null" },
    deadline: { ...nullable("string"), description: "截止日期 YYYY-MM-DD；不改/没说填 null" },
    nextStartAt: { ...nullable("string"), description: "计划开始 YYYY-MM-DDTHH:mm；不改/没说填 null" },
    priority: priorityField,
    subtasks: subtasksField,
    tasks: {
      type: ["array", "null"],
      description: "只在 create_batch 时给，每件一个对象；其余 action 填 null",
      items: batchItemSchema,
    },
    candidates: {
      type: ["array", "null"],
      items: { type: "integer" },
      description: "只在 ask_clarify 时给：清单里最可能是用户所指的几件的序号（最多 5 个，没有就给空数组）；其余 action 填 null",
    },
  },
};

export const TOOL = {
  type: "function",
  function: {
    name: TOOL_NAME,
    description: "把用户这句话变成一个任务提案（建/改/删/批量建），或判定不是任务操作（none）。提案要用户点「应用」才生效。",
    strict: true,
    parameters: PARAMETERS_SCHEMA,
  },
};

// ---------------- 请求上下文 ----------------

export interface TaskRef {
  ref: number;
  title: string;
  done?: boolean;
  deadline?: string | null;
  durationMinutes?: number | null;
  priority?: string | null;
  repeat?: string | null;
  running?: boolean;
}

export interface AgentContext {
  tasks: TaskRef[];
  currentRef: number | null;
  today: string; // YYYY-MM-DD
  now?: string; // HH:mm
  lang?: string; // zh | en
}

/** 任务 Agent 的短规矩（目标 ≤1000 字）：字段含义已在 schema description 里，这里只讲判断。 */
export function buildSystemPrompt(ctx: AgentContext): string {
  const lines: string[] = [];
  lines.push("你是知行 KnowDo 的任务助手。你只做一件事：把用户最后一句话变成一次 propose_task_action 调用。");
  lines.push(`今天是 ${ctx.today}${ctx.now ? "，现在 " + ctx.now : ""}。说「明天」「周六」等相对日期时按今天换算成 YYYY-MM-DD。`);
  lines.push("判断规则：");
  lines.push("1. 要新建一件事（可带子任务）→ create；一次说了几件独立的事 → create_batch，一次出完。");
  lines.push("2. 要改或删清单里的某件 → update/delete，ref 只能填下面清单里的序号。");
  lines.push("3. 要改/删的那件在清单里找不到、或说不清是哪件 → ask_clarify，reply 里用一句话问清是哪件，candidates 填最可能的几件的序号，不要乱选。");
  lines.push("4. 用户没说清的字段一律填 null，不要替他编截止日期或时长。说「加/减 X 分钟」就是改那件的计划时长：update，durationMinutes 填原时长加减后的结果；「正在做的那个」指标了正在计时的那件。");
  lines.push("5. 这句话其实只是聊天、提问、反思，不是要动任务 → none。");
  lines.push("6. reply 只写一句话，用用户说话的语言。");
  if (ctx.currentRef != null) {
    lines.push(`当前在聊的任务是序号 ${ctx.currentRef}：用户说「它」「这个」时指它（删除也要把这个序号明确填进 ref）。`);
  }
  lines.push("任务清单（序号. 标题）：");
  if (ctx.tasks.length === 0) {
    lines.push("（清单为空）");
  } else {
    for (const t of ctx.tasks) {
      const bits: string[] = [];
      if (t.running) bits.push("正在计时");
      if (t.done) bits.push("今天已完成");
      if (t.deadline) bits.push("截止 " + t.deadline);
      if (t.durationMinutes) bits.push(t.durationMinutes + " 分钟");
      if (t.repeat && t.repeat !== "none") bits.push(t.repeat === "daily" ? "每天" : "每周");
      lines.push(`${t.ref}. ${t.title}${bits.length ? "（" + bits.join("，") + "）" : ""}`);
    }
  }
  return lines.join("\n");
}

// ---------------- 校验 ----------------

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const DATETIME_RE = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/;

type Obj = Record<string, unknown>;
const isObj = (v: unknown): v is Obj => typeof v === "object" && v !== null && !Array.isArray(v);
const isInt = (v: unknown): v is number => typeof v === "number" && Number.isInteger(v);
const nonEmpty = (v: unknown): v is string => typeof v === "string" && v.trim().length > 0;

function checkDate(errs: string[], path: string, v: unknown) {
  if (v === null || v === undefined) return;
  if (typeof v !== "string" || !DATE_RE.test(v)) errs.push(`${path} 必须是 YYYY-MM-DD 或 null`);
}

function checkDateTime(errs: string[], path: string, v: unknown) {
  if (v === null || v === undefined) return;
  if (typeof v !== "string" || !DATETIME_RE.test(v)) errs.push(`${path} 必须是 YYYY-MM-DDTHH:mm 或 null`);
}

function checkDuration(errs: string[], path: string, v: unknown) {
  if (v === null || v === undefined) return;
  if (!isInt(v) || v < 1 || v > 1440) errs.push(`${path} 必须是 1–1440 的整数或 null`);
}

function checkPriority(errs: string[], path: string, v: unknown) {
  if (v === null || v === undefined) return;
  if (!(PRIORITIES as readonly unknown[]).includes(v)) errs.push(`${path} 只能是 ${PRIORITIES.join("/")} 或 null`);
}

function checkSubtasks(errs: string[], path: string, v: unknown) {
  if (v === null || v === undefined) return;
  if (!Array.isArray(v)) { errs.push(`${path} 必须是数组或 null`); return; }
  v.forEach((s, i) => {
    if (!isObj(s)) { errs.push(`${path}[${i}] 必须是对象`); return; }
    if (!nonEmpty(s.title)) errs.push(`${path}[${i}].title 不能为空`);
    if (!isInt(s.minutes) || s.minutes < 1 || s.minutes > 600) errs.push(`${path}[${i}].minutes 必须是 1–600 的整数`);
  });
}

export interface ValidateResult {
  ok: boolean;
  errors: string[];
  /** 校验通过后的 App 提案（与 knowdo-proposal 同口径，去掉 null；update/delete 带 ref）。 */
  proposal?: Obj;
  /** ask_clarify 的候选序号（已滤掉清单外的、去重、最多 5 个）。 */
  candidates?: number[];
  action?: string;
  reply?: string;
}

/** 校验模型回填的 tool arguments（结构＋业务规则），通过则产出 App 提案。 */
export function validateArgs(raw: unknown, ctx: AgentContext): ValidateResult {
  const errs: string[] = [];
  if (!isObj(raw)) return { ok: false, errors: ["参数必须是 JSON 对象"] };
  const a = raw;
  const action = a.action;
  if (!(ACTIONS as readonly unknown[]).includes(action)) {
    return { ok: false, errors: [`action 只能是 ${ACTIONS.join("/")}`] };
  }
  const reply = typeof a.reply === "string" ? a.reply.trim() : "";
  if (action === "none") return { ok: true, errors: [], action: "none", reply };
  if (action === "ask_clarify") {
    if (!reply) return { ok: false, errors: ["ask_clarify 必须在 reply 里写一句反问"] };
    // 候选序号只是提示：清单外的静默丢掉、不算校验失败（App 在为空时自己摆清单）
    const valid = new Set(ctx.tasks.map((t) => t.ref));
    const raw = Array.isArray(a.candidates) ? a.candidates : [];
    const candidates = [...new Set(raw.filter((r) => isInt(r) && valid.has(r)))].slice(0, 5) as number[];
    return { ok: true, errors: [], action: "ask_clarify", reply, candidates };
  }

  const refs = new Set(ctx.tasks.map((t) => t.ref));
  checkDuration(errs, "durationMinutes", a.durationMinutes);
  checkDate(errs, "deadline", a.deadline);
  checkDateTime(errs, "nextStartAt", a.nextStartAt);
  checkPriority(errs, "priority", a.priority);
  checkSubtasks(errs, "subtasks", a.subtasks);

  const out: Obj = { action };
  const copy = (k: string) => {
    const v = a[k];
    if (v === null || v === undefined) return;
    if (typeof v === "string" && v.trim() === "") return;
    out[k] = typeof v === "string" ? v.trim() : v;
  };

  if (action === "create") {
    if (!nonEmpty(a.title)) errs.push("create 必须给 title");
    ["title", "durationMinutes", "deadline", "nextStartAt", "priority", "subtasks"].forEach(copy);
  } else if (action === "update" || action === "delete") {
    let ref = a.ref;
    // 只有 update 吃「当前在聊的任务」兜底；delete 是重动作，必须模型显式给 ref
    if (action === "update" && (ref === null || ref === undefined) && ctx.currentRef != null) {
      ref = ctx.currentRef;
    }
    if (!isInt(ref) || !refs.has(ref)) {
      errs.push(`${action} 的 ref 必须是任务清单里的序号（可选：${[...refs].join("、") || "清单为空，不能 " + action}）`);
    } else {
      out.ref = ref;
    }
    if (action === "update") {
      ["title", "durationMinutes", "deadline", "nextStartAt", "priority", "subtasks"].forEach(copy);
      if (Object.keys(out).filter((k) => k !== "action" && k !== "ref").length === 0) {
        errs.push("update 至少要改一个字段（title/durationMinutes/deadline/nextStartAt/priority/subtasks）");
      }
    }
  } else if (action === "create_batch") {
    const tasks = a.tasks;
    if (!Array.isArray(tasks) || tasks.length === 0) {
      errs.push("create_batch 必须给非空的 tasks 数组");
    } else if (tasks.length > BATCH_MAX) {
      errs.push(`create_batch 一次最多 ${BATCH_MAX} 件`);
    } else {
      const items: Obj[] = [];
      tasks.forEach((t, i) => {
        const p = `tasks[${i}]`;
        if (!isObj(t)) { errs.push(`${p} 必须是对象`); return; }
        if (!nonEmpty(t.title)) errs.push(`${p}.title 不能为空`);
        checkDuration(errs, `${p}.durationMinutes`, t.durationMinutes);
        checkDate(errs, `${p}.deadline`, t.deadline);
        checkDateTime(errs, `${p}.nextStartAt`, t.nextStartAt);
        checkPriority(errs, `${p}.priority`, t.priority);
        checkSubtasks(errs, `${p}.subtasks`, t.subtasks);
        const item: Obj = {};
        for (const k of ["title", "durationMinutes", "deadline", "nextStartAt", "priority", "subtasks"]) {
          const v = t[k];
          if (v === null || v === undefined || (typeof v === "string" && v.trim() === "")) continue;
          item[k] = typeof v === "string" ? v.trim() : v;
        }
        if (t.repeat === "daily") item.repeat = "daily";
        if (t.repeat === "weekly") {
          const wd = Array.isArray(t.repeatWeekdays) ? t.repeatWeekdays : [];
          const days = [...new Set(wd.filter((d) => isInt(d) && d >= 1 && d <= 7))].sort();
          if (days.length === 0) errs.push(`${p}.repeat=weekly 时 repeatWeekdays 必须给 1–7 的数字`);
          else { item.repeat = "weekly"; item.repeatWeekdays = days; }
        }
        if (t.assignee === "ai") item.assignee = "ai";
        items.push(item);
      });
      out.tasks = items;
    }
  }

  if (errs.length) return { ok: false, errors: errs };
  return { ok: true, errors: [], proposal: out, action: action as string, reply };
}

/** 解析 tool arguments 字符串：先原样解，解不开再剥代码围栏/首尾杂字取第一个平衡对象。 */
export function parseArgs(s: unknown): unknown {
  if (isObj(s)) return s;
  if (typeof s !== "string") return null;
  try { return JSON.parse(s); } catch { /* fallthrough */ }
  const start = s.indexOf("{");
  const end = s.lastIndexOf("}");
  if (start < 0 || end <= start) return null;
  try { return JSON.parse(s.slice(start, end + 1)); } catch { return null; }
}
