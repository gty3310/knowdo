# 聊天结构化输出（提案卡）调研与方案思路

- 日期：2026-12-05
- 状态：行业调研完成；落地顺序第 1–3 步已出第一版代码（2026-12-05，见下）；本文档供评审
- 落地进度：`supabase/functions/task-agent/`（strict tool `propose_task_action`、临时序号 ref、校验回喂重试 1 次、fail-closed，合同单测 `contract.test.ts`）＋ App 侧 `TaskAgentClient.java`、`ChatPanel.streamReply` 路由（任务类先走 Agent，none/不可用/失败退回老 chat-proxy 通道）。围栏解析暂作兜底保留，Agent 线上验证稳定后再删（第 3 步后半）；第 4 步未动。
- 第 5 步第一版（2026-12-05）：`SchemaGbnf.java`（JSON Schema 子集 → GBNF）＋`IntentSchema.java`（离线意图的单一结构合同，形状与 prompt 示例、IntentFallbacks 一致）；三种模式 JSON（现行 json.gbnf，**仍为默认**）/ SCHEMA（形状约束、task 自由字符串）/ SCHEMA_ENUM（task 只能是候选名单原名或 null），切换只改 `IntentSchema.MODE` 一行。已用 llama.cpp 官方 `test-gbnf-validator` 验过：两种 grammar 都能解析；正例全收，分钟为 0、未知 action、缺 confidence 全拒；桌面 63 句存档原始输出里，SCHEMA_ENUM 会拦下 4 条（A06/B05 把 list_tasks 填进 task、B17 缺 confidence、B20「读《大雪》」名单外），SCHEMA 只拦 B17——这几条就是约束解码会改变模型输出的地方，需在桌面用真模型对比（第 6 节第 7 项）后再定是否切换默认。
- 评审留的下一版两项（2026-12-05）：① ask_clarify 点选清单——合同加 `candidates`（最可能几件的序号，清单外静默丢弃），App 出 kind=clarify 的点选卡，点「就是这件」后落一句用户话、以那件为当前任务（currentRef）强制再走一次任务 Agent；模型没给候选时摆今天未完成的前 8 件。② 运行时动作只做不改语义的部分：任务清单把正在计时的那件标 `running`，短规矩写明「加/减 X 分钟＝改那件计划时长（update）」，路由加加时/减时说法正则。真正操作计时器（给正在跑的计时加时、暂停、做完下一个）仍由检查页聊天室的本地意图层执行（要过宿主动机门），未并入云端 Agent——那是产品语义变更，待用户定。
- 背景版本：v2.21.0
- 评审：2026-12-05 Claude 评审一轮（作者已过目，见下方「本次修订说明」）

## 本次修订说明（评审新增，2026-12-05）

本文原有正文一字未改。评审意见以 **C1–C11** 编号插在相关段落之后，每条都是一个带 `<!-- claude-review Cx -->` 标记的引用块，可以全文搜 `claude-review` 逐条处理。另外新增了三节：§4.6 线上模型对调、§5.9 本地与线上一致性、附录 A 提案 schema 草案。

**作者已拍板的（2026-12-05）**

- 双 Agent 不需要就不做（见 C1）
- 线上模型对调：采纳评审建议的方向，具体由 Muse 定（见 C2 / §4.6）
- 正文与 tool 共存用模板确认语绕开（C4）、流式要设计（C5）、临时序号要防漂移（C6）、schema 形态写死（C7 / 附录 A）——作者认为都好
- 本地与线上换模型时要保持一致性，这是作者明确的目标（§5.9）
- 验收门槛：作者认为现有设计已验得不错，**交给 Muse 自行决定要不要、定多少**（C11 仅作参考）

**给 Muse 的处理方式建议**：每条意见后面标了「要不要紧」。标「必须」的不处理会直接打坏现有功能；标「建议」的是质量改进；标「可选」的看你取舍。不同意的可以直接在该条下写一行理由。

| 编号 | 位置 | 内容 | 要不要紧 |
|---|---|---|---|
| C1 | §5.2 | 双 Agent 改为单次调用、tool 常挂、路由只决定 required/auto | 建议 |
| C2 | §4.2 / §4.6 | 任务解析线换 gpt-oss-120b；Qwen 线由 qwen3-32b 换 qwen3.8-27b | 建议 |
| C3 | §3 | 现行 `json.gbnf` 是通用 JSON 文法，"合法率 100%" 只证明是合法 JSON | 建议 |
| C4 | §6.3 | 正文与 tool 共存不必等实测：required 轮用模板确认语 | 建议 |
| C5 | §5.5（新增流式） | 代理层流式与 SSE 卡片事件；旧客户端兼容 | **必须** |
| C6 | §5.4 | 临时序号快照、防漂移、给"找不到"出口 | **必须** |
| C7 | §5.3 / 附录 A | schema 形态写死：扁平结构加 action 枚举加可空字段 | 建议 |
| C8 | 落地顺序 3 | `knowdo-schedule` / `knowdo-setting` 仍走围栏，不能整体删除围栏解析 | **必须** |
| C9 | §5.9（新增） | 本地意图契约与线上提案契约合成一份动作契约 | 建议 |
| C10 | §4.3 | 路由复用现有 RuleIntentEngine 与 bge-small-zh，现关键词表过窄 | 可选 |
| C11 | 验收 | 四个指标作参考，作者已交 Muse 自定 | 可选 |

## 1. 问题

知行的聊天需要让模型在自然语言回复之外，附带至多一个机器可解析的结构化动作（建/改/删任务等），App 解析后渲染成提案卡，用户点「应用」才生效。

现行做法是纯 prompt 约定：要求模型在回复末尾输出一个 ` ```knowdo-proposal ` 代码块，App 端抠取解析。实测存在三类失败：

1. **静默不出卡**：模型只回普通聊天、完全不输出代码块。这类失败连失败标记都不会触发（解析器只在「有围栏但解析失败」时才报错），用户看到的就是「说了跟没说一样」。2026-12-05 实测：同一句建任务请求在同一会话里重复发送多次，每次都不出卡、只回了一段其他任务软件的「快速添加」格式文本。
2. **编造 id**：模型在 update 类提案里填入不存在的任务 id，或谎称任务已存在而反问用户。
3. **格式跑偏**：模型模仿其他产品的格式输出，或在长 system prompt 下漏掉出卡规矩。

此前做过两轮 prompt 层修复实验（直连线上代理、复刻 App 的请求与解析逻辑）：加硬规矩与正反例后，复刻环境下出卡率可达 24/24；但真实 App 的 system prompt 长数倍，长 prompt 下的遵从度仍是头号嫌疑，纯 prompt 路线无法给出保证。

## 2. 调研目标

1. 业界（2024–2026 生产实践与官方文档）如何让 LLM 可靠地产出结构化动作：function/tool calling、response_format/JSON Schema strict、约束解码、校验重试＋解析修复，各自「保证」什么、上限在哪。
2. OpenRouter 层面 structured outputs 与 tool calling 的真实支持形态，重点是本项目两条模型线（qwen/qwen3-32b、openai/gpt-oss-120b）经各 provider 承载时的支持档位。
3. 「聊天正文＋结构化动作卡」场景的通行做法：动作走 tool call 还是正文嵌标记。
4. 「路由器＋专职任务 Agent＋多 tool」架构是否为通行模式，路由环节的生产实现方式。
5. 引入 Agent 框架（LangChain、Pydantic 等）系统化解决的选型：各框架能落在本栈哪一层。
6. 「短指令＋schema 约束」对 1.5B 级小模型是否成立，有无实证。

## 3. 本栈现状（调研的事实基座）

- 客户端：原生 Android（Java/Views）。聊天解析在 ChatPanel：围栏抠取＋JSON 修复＋归一化；失败分类只有围栏未闭合、JSON 解不开、归一化为空三类，**无围栏时不报错、无自动重试**。
- 路由：客户端关键词启发式（looksLikeTaskWork）决定走解析线（qwen/qwen3-32b）还是快线（openai/gpt-oss-120b）；请求经自建代理（Supabase Edge Function，Deno/TypeScript）转发 OpenRouter，代理已支持 model/provider 透传、data_collection 强制 deny。
- 本地：llama.cpp 跑 Qwen2.5-1.5B-Instruct（GGUF Q4_K_M），离线意图层已在用 GBNF grammar 约束输出 JSON（合法率实测 100%，槽位准确率约 87%），grammar 是手写的。
- system prompt 由多段拼装（人格、任务列表、日程、提案规矩、设置），实长数千字以上。

<!-- claude-review C3 -->
> [!NOTE]
> **💬 评审 C3 · 本地 grammar 现状需要更正（建议）**
>
> 核对 `app/src/main/assets/json.gbnf`：它是 llama.cpp 自带的**通用 JSON 文法**（任意 object / array / string / number），并没有约束 `action` 枚举、字段名和类型。所以"合法率 100%"证明的是"输出总是合法 JSON"，不等于"总是合规的意图对象"。约 87% 的槽位准确率里，有一部分错误可能正是 schema 级 grammar 本可以挡掉的（比如 action 拼错、多出字段）。
>
> 这也说明第 5 条落地（由 schema 生成 GBNF）的收益可能比预期大，值得在第 6 节第 7 条的对比实测里单列"枚举越界"这一类错误。
>
> 另外，本地代码当前有三套围栏：`knowdo-proposal`（任务增删改、批量建）、`knowdo-schedule`（排程，`AiReschedule` 也在用）、`knowdo-setting`（设置白名单）。本文只讨论了第一套，见 C8。

## 4. 调研结果

### 4.1 机制对比（保证边界）

| 机制 | 保证什么 | 不保证什么 |
|---|---|---|
| prompt 代码块约定 | 什么都不保证 | 一切 |
| JSON mode | 输出是合法 JSON | 字段、类型、枚举 |
| JSON Schema strict（约束解码，逐 token 屏蔽不合规 token） | 在真 strict 的 provider 上保证字段/类型/枚举合规 | 语义正确、id 真实性 |
| strict tool calling | 同上，且正文与结构化部分天然分离 | 同上 |
| 校验失败回喂重试＋解析修复（如 Instructor 范式、OpenRouter response-healing） | 提高最终合规率（兜底） | 不是保证；healing 仅非流式、修不了截断 |

关键形态结论：`response_format` 约束的是整条回复，与「正文＋一卡」形态冲突；**tool calling 才是为此设计的通道**——主流产品（Claude、ChatGPT、Vercel 的 Generative UI 实践）都是正文与 tool part 分开传输、分别渲染。

### 4.2 OpenRouter 实情（2026-12-05 查证）

- 支持是 **per-endpoint** 而非 per-model；strict 分「原生支持／翻译转换／强提示」三档，请求时不标注档位。防止参数被静默忽略要靠 `provider.require_parameters:true`（或 `:exacto` 变体）。
- **qwen/qwen3-32b 当前的承载方是 DeepInfra、SiliconFlow、Tenstorrent，已不是 Cerebras、Groq**（此前项目内文档的记载已过时）。Cerebras 现行 strict 名单含 qwen-3.8-27b、gpt-oss-120b 等，qwen-3-32b 已退役；Groq 的 strict 仅 gpt-oss-20b/120b，qwen3-32b 在 Groq 只有 best-effort。
- **gpt-oss-120b 反而是保证最硬的一条线**：OpenRouter 上 15/18 家 provider 支持 tools、支持 structured outputs；注意事项：需 `parallel_tool_calls:false`，其 tool arguments 有偶发解析失败史。

<!-- claude-review C2 -->
> [!NOTE]
> **💬 评审 C2 · 两条线应该对调（建议，详见新增 §4.6）**
>
> 本节的调研结论和现行代码是反的：`ChatClient.sendRouted` 里，`taskParsing=true`（要出卡的那条线）走的是 `qwen/qwen3-32b`，不出卡的快线才走 `openai/gpt-oss-120b` 加 Cerebras→Groq。也就是说，**最需要结构化保证的轮次，现在用的恰好是保证最弱的那个模型**。
>
> 2026-12-05 复查：OpenRouter 的 qwen3-32b 页面现在只列 DeepInfra、SiliconFlow 两家（比本节写的三家又少了一家），收窄趋势明显。建议见 §4.6。

### 4.3 路由器＋专职任务 Agent

- 是通行做法：Anthropic 官方 agent workflow 五型之一即 Routing；OpenAI Agents SDK 的 handoffs/triage、LangGraph 的 intent routing 与之同构。
- 本场景 tool 只有约 4 个，远低于「20–30 个 tool 后选择准确率明显下滑」的危险区。拆分的真实收益不在 tool 选择，而在：聊天 prompt 可彻底删掉出卡规矩；任务轮次可放心用 `tool_choice:required` 强约束；上下文隔离。
- 路由推荐分层：关键词/正则（<5ms，强信号直达）→ embedding 语义路由（5–80ms，阈值定夺）→ 不确定默认走聊天（误判代价不对称：误把闲聊当任务比漏掉一次建任务更伤体验，宁漏勿错）＋ App 内显式「建任务」入口作 100% 确定通道；主模型自判只作兜底。
- 已知坑：会话粘性（同一话题中途切换导致重复误判循环）、handoff 应传结构化摘要＋带序号的任务子集而非全量历史、出卡后的确认语用模板拼接而非再调一次模型、delete 类动作需要更高的路由置信与更重的确认、四段打点（路由判定/出卡/校验/用户点击应用）反哺阈值调优。

<!-- claude-review C10 -->
> [!NOTE]
> **💬 评审 C10 · 路由不用新造，复用现有零件（可选）**
>
> 现行路由 `ChatPanel.looksLikeTaskWork` 只有 16 个中文关键词（新建、创建、加上、删掉、改成……）。常见说法"明早 9 点跑步 30 分钟""提醒我……""帮我记一下"都匹配不上，会落到不出卡的快线——这本身就是问题 1"静默不出卡"的一个来源。
>
> 推荐的三层路由在仓库里已有现成零件：
>
> - 第一层规则：v2.21.0 的 `RuleIntentEngine` 已经是"只认说得清清楚楚的说法、拿不准返回 null"的保守规则层，可以扩展出"建任务类"规则
> - 第二层语义：`EmbedModel`（bge-small-zh，屏幕守卫在用，已按需下载）可以直接拿来做 embedding 路由，零新增依赖
> - 不确定时：按 C1，tool 常挂 `auto` 兜底，而不是直接走纯聊天
>
> 要不要做、什么时候做由 Muse 定；C1 落地后路由误判的代价会小很多，所以排在后面也可以。

### 4.4 框架选型

- **Pydantic 不是 Agent 框架、是 Python 校验库，进不了本栈任何现有层**：代理是 Deno（无 Python）、安卓是 Java、llama.cpp 是 C++。用它等于新起一个 Python 服务，多一跳多一份运维。PydanticAI 的范式（output_type＋校验失败自动回喂重试）值得借鉴，但二手实测其 3 次重试把延迟从 1.14s 推到 4.62s，且 TS 侧有等价能力。
- JS/TS 侧 **Zod 与 Pydantic 功能等价**（schema 定义、JSON Schema 生成、运行时校验、业务级 refine 都有）。
- LangChain.js 的 `withStructuredOutput` 官方支持 Deno/Supabase，也有 `@langchain/openrouter`（beta）；但其链式 API 无内建解析重试，且有多篇关于抽象泄漏与版本剧烈变动（0.1→0.2→1.0）的踩坑记录。Vercel AI SDK 的 `generateObject` 更窄、可用，但其 UI 生态对原生安卓无用。Instructor 的 TS 版已停滞（最后发版 2025-01）。
- Supabase Edge Functions 的资源限制（256MB 内存、CPU 2s/请求、bundle 20MB）也支持薄层优先。
- **选型结论：代理层用 Zod 作单一 schema 真源＋手写校验重试薄层（几十行）＋ fetch 直调 OpenRouter；不引 LangChain/Instructor，不起 Python 服务。**

### 4.5 短指令＋schema 对小模型的实证

- 方向成立：有实测显示 Qwen2.5-1.5B 在纯文字求 JSON 时 5/5 被代码围栏问题全灭、改用 schema format 后 5/5 合规；1–3 个 few-shot 示例对小模型性价比最高。
- 但「1000 字」无业界标准；且 1.5B 的**判断力**（意图分类）明显弱于 3B（有基准显示 3B 的 exact-match 也仅约 0.783）——schema 救格式、不救判断，判断层仍需 App 侧校验与兜底。

### 4.6 线上模型对调建议（评审新增，2026-12-05 查证）

作者的模型分工目标：**断网时**本地 Qwen2.5-1.5B 让软件自己跑；**联网时**用 gpt-oss-120b 或 qwen3-32b。下面只讨论联网这两条线怎么分。

**各模型在 strict 结构化输出上的现状**

| 模型 | Cerebras strict | Groq strict | OpenRouter 承载情况 | 备注 |
|---|---|---|---|---|
| gpt-oss-120b | 支持 | 支持（文档）；社区有 strict 被忽略、`json_validate_failed` 的报告 | 多家 provider | 现在是快线 |
| qwen3-32b | 已退役 | 仅 best-effort | 只剩 DeepInfra、SiliconFlow 两家 | 现在是出卡线 |
| qwen3.8-27b（候选） | 支持 | 支持 | 17 家中 16 家支持 tools 与 tool_choice，也支持 response_format JSON schema；有免费变体；可开关 thinking | 2026-08-14 发布 |

**建议**

1. **出卡线（任务解析）换成 gpt-oss-120b**：provider 顺序 Cerebras → Groq，带 `require_parameters:true`、`parallel_tool_calls:false`。Groq 上 strict 有不稳定报告，所以代理层的 Zod 校验与重试 1 次（§5.5）不能省。
2. **Qwen 线由 qwen3-32b 换成 qwen3.8-27b**，作为出卡线的备用和聊天线的可选模型。理由有三：承载面宽得多，不会像 qwen3-32b 那样越来越窄；Cerebras 与 Groq 两家都给 strict；和本地模型同属 Qwen 家族，对一致性有帮助（见 §5.9）。使用时要显式关闭 thinking，否则会多出推理内容，拖慢首字并干扰解析。
3. **聊天线**（不出卡）：两者都可以，延续现在的 gpt-oss-120b 也行。出卡线和聊天线用同一个模型的好处是"要对齐的模型更少"，差别只在 `tool_choice` 和推理强度。
4. **注意免费通道**：`ChatClient` 的注释写着代理会"自动挑当前最强的免费模型并失败顺延"。如果代理实际走的是 `:free` 变体，它的 provider 集合和付费端点不同，strict 与 tools 支持要单独核对；`require_parameters:true` 在免费端点上可能直接"无可用 provider"，需要有顺延链。这一条要看 chat-proxy 源码（不在本仓）才能确认。

以上都是平台方的文档和模型页声明，未在本项目自己的测试集上量过，并入第 6 节第 1、2 条一起实测。

## 5. 考虑的思路（决策轨迹）

1. **先排除了「继续修 prompt」作为终局**：两轮实验表明 prompt 能把概率压高，但给不了保证，且与长 system prompt 的遵从度衰减长期对抗。
2. **双 Agent 分工**：聊天 Agent 永不出卡（其 prompt 可删掉全部出卡规矩）；任务 Agent 一旦接手必须出卡（tool_choice 可用 required）。出卡从「模型的自觉」变成「岗位职责」。

<!-- claude-review C1 -->
> [!NOTE]
> **💬 评审 C1 · 双 Agent 改为单次调用、tool 常挂（建议；作者：不需要双 Agent 就不做）**
>
> 本条和"拟定的落地顺序"第 1 条自相矛盾：这里说"聊天 Agent 永不出卡"，落地第 1 条却写"任务类请求用 required、**其余 auto**"——后者意味着聊天轮也挂着 tool。建议明确采用后者：
>
> - **只有一次模型调用**，`propose_task_action` 这个 tool 每一轮都挂着
> - 路由只决定 `tool_choice`：有把握是任务 → `required`；其余 → `auto`
> - 聊天 prompt 里的出卡规矩可以删掉，因为 tool 的 description 和 schema 本身就带着规矩
>
> 理由：§4.3 主张路由"宁漏勿错"，可被漏掉的那一条，恰好就是问题 1"静默不出卡"。如果聊天轮完全不能出卡，路由一漏就重现问题 1；挂着 `auto` 才有兜底。
>
> 第 4 条的"临时序号"、第 5 条的"校验重试"、§4.3 的"delete 要更重确认"都不依赖双 Agent，照样成立。
3. **一份结构合同、两边执行**：只维护一份提案 JSON Schema。联网时云端按 schema 约束输出（tool calling＋strict），离线时同一份 schema 转成 GBNF 给本地 1.5B。合同不变，换模型/换供应商不用改规矩。知行本地侧已有 GBNF 实践，缺的是把手写 grammar 改为由 schema 生成、并与云端共用同一份真源。

<!-- claude-review C7 -->
> [!NOTE]
> **💬 评审 C7 · schema 形态写死：扁平结构（建议；作者同意写死，草案见附录 A）**
>
> 建议用"**扁平结构 + `action` 枚举 + 所有字段可空**"，不用 `anyOf` / `oneOf` 判别联合。理由：
>
> - **两边都吃得下**：各家 provider 的 strict 对 `anyOf` 支持参差不齐；llama.cpp 的 schema→GBNF 转换也有已知限制，同一类型里不能把 `properties` 和 `anyOf` / `oneOf` 混用，而扁平结构完全绕开这个坑
> - **满足 strict 规则**：Cerebras / OpenAI 风格的 strict 要求每个对象 `additionalProperties:false`、所有属性都列进 `required`；"可选"用 `["string","null"]` 这种可空类型表达
> - **按 action 区分必填字段的校验放到 Zod 的 `refine` 里做**，安卓端再用同一张规则表复验（附录 A 有表）
>
> 另外两处要跟着改：
>
> - "至多一个结构化动作"改成"**至多一张卡**"。现行 v1.99.0 的 `create_batch` 是一张卡装多件事（`tasks[]`，上限 30），每件可带 `subtasks`，schema 必须装得下
> - llama.cpp 官方说明：schema 只用来约束输出，**不会注入 prompt**；不支持的关键字会被静默忽略。所以本地侧既要在 prompt 里复述字段含义（第 7 条已写），也要在代码里再验一遍
4. **用协议消灭编造 id**：给任务 Agent 下发既有任务时不用真实 id、只用临时序号（1、2、3…），模型只能回填序号，App 再映射回真实 id。编造在协议层不可能发生，比事后校验更彻底。

<!-- claude-review C6 -->
> [!NOTE]
> **💬 评审 C6 · 临时序号会漂移，要做快照（必须；作者认为好）**
>
> 序号只对"**这一次请求发出去的那份清单**"有效。三个会出事的场景：
>
> 1. **跨轮漂移**：上一轮发出去时"3 = 读《论语》"，这一轮之前用户完成了一件、又新建了一件，清单重排后"3"变成了别的任务。用户说"把第 3 个改成 40 分钟"，就会改错
> 2. **两套编号撞车**：v1.99.0 的批量卡已经有自己的编号（卡面显示 1、2、3，`ChatPanel` 里按"已应用批量卡的提案 JSON"映射）。如果模型序号和卡面编号不是同一套，用户引用"第 2 件"时就有歧义
> 3. **被逼着乱选**：如果目标任务不在下发的子集里（§4.3 建议只传子集），模型没有合法出口，只能在已有序号里硬选一个——编造只是从 id 换成了序号
>
> 建议：
>
> - **每次请求生成一份序号快照**（`refsId` 加上"序号到任务 id"的表），存在本地，和这一轮的回复绑定。App 应用卡片时只用这份快照映射，不用"当前清单"重新算
> - **UI 编号和模型序号统一成一套**：卡面上显示的编号就是快照里的序号
> - **schema 给改和删加"找不到"出口**：`action: "ask_clarify"`，带一句 `clarifyQuestion`（附录 A）
> - **改一处现有兜底逻辑**：`ChatPanel` 现在对 update / delete 在 `taskId` 缺失时会**默认落到当前上下文任务**。换成序号协议后，`target` 缺失应当报错或转 `ask_clarify`，不能静默改当前任务，否则"编造"换成了"误伤"
5. **校验与重试放在代理层**：schema 校验失败时把错误回喂模型重试至多 1 次；仍失败则 fail-closed——只发正文、不出卡，并留痕，不静默装作聊完了。

<!-- claude-review C5 -->
> [!NOTE]
> **💬 评审 C5 · 流式没有设计，旧客户端会被打坏（必须；作者认为好）**
>
> `ChatClient` 现在走 SSE 流式（首个 `meta` 事件、OpenAI 风格 chunk、`[DONE]` 收尾）。本文的"代理层校验重试"没有说流式下怎么做，有三个问题：
>
> 1. **tool arguments 是分片流过来的**，必须收齐才能校验。建议代理**正文照常边收边转发，tool arguments 先缓存**，收齐、过 Zod 校验后，单独发一个新事件：
>    - `event: proposal`，数据为 `{schemaVersion, refsId, proposal}`
>    - 安卓端只从这个事件渲染卡片，不再从正文里抠
> 2. **重试只重做 tool 部分**：如果整轮重来，用户会看到正文被流两遍。重试请求带上"已生成的正文"和校验错误，`tool_choice: required`，只要 tool 输出
> 3. **fail-closed 要让用户看得见**：发 `event: proposal_failed`（带失败类别、是否已重试），安卓端亮出 v2.13.2 已有的"重新生成"按钮，并照旧写进 v2.17.1 的 `prop_failures.log`。只发正文不出卡、又不提示，等于把问题 1 换了个包装
>
> **兼容性（最要紧）**：没升级的旧版 App 仍然从正文里抠 `knowdo-proposal` 围栏。代理一旦全面改成 tool，旧版就再也出不了卡。建议客户端在请求里带一个契约版本，比如 `contract: "tool-v1"`；代理只对带了这个标记的请求走新协议，其他请求维持现行围栏行为，等旧版本自然淘汰后再收掉。
6. **框架上选择薄层而非大框架**：理由见 4.4。借鉴的是 PydanticAI/Instructor 的「校验＋回喂重试」范式，不是引入它们的运行时。
7. **本地侧改两段式**：自由聊天与结构化提取分开调用——提取时单独一轮 grammar 约束、整段只出 JSON（含 action:none 表示无动作）；且 prompt 里要复述字段含义（llama.cpp 官方说明：schema/grammar 本身不会进 prompt，模型看不到，只写 schema 不写说明会掉准确率）。本地小模型只做提取、不做聊天（速度与质量都不允许）。
8. **prompt 瘦身的定位**：system prompt 长对云端聊天速度影响很小（只影响首字延迟且可缓存），瘦身的真实目的是遵从度与「能上本地小模型」；任务 Agent 的规矩目标 ≤1000 字、2000 字封顶，聊天 Agent 的 prompt 不为长度焦虑。

### 5.9 本地与线上的一致性（评审新增；作者明确目标）

作者的要求：近期或以后换模型时，本地和线上都要保持较好的一致性。评审认为，**一致性主要靠"同一份契约"，而不是"同一个模型"**。模型迟早要换，契约不换，结果才稳。具体是四个"同一份"：

1. **同一份 schema**（第 3 条已有）：线上转成 strict tool 参数，本地转成 GBNF。注意本地侧要走"schema 生成的 grammar 约束出纯 JSON"，**不要**用模型自带的 tool-call 模板（Qwen 家族的原生格式是 `<tool_call>` 标签，gpt-oss 又是另一套）。经 OpenRouter 时，线上的 tool call 会被归一成 OpenAI 格式，所以模板差异对 App 是透明的。两边都落到"同一份 JSON"，换模型时 App 不用改
2. **同一份规矩文本**：任务轮的短规矩（第 8 条的 ≤1000 字）线上、本地共用一份文件，代理和 App 打包时都从这份真源读取，避免两边各改各的
3. **同一套校验**：安卓端用同一份 Java 规则表复验两边的输出（字段、枚举、按 action 的必填、序号映射）。线上代理的 Zod 校验是第一道，安卓端是最后一道
4. **同一份测试集**：换任何一边的模型，都在同一份测试集上跑一遍再上线

<!-- claude-review C9 -->
> [!NOTE]
> **💬 评审 C9 · 现在其实有两份契约，建议合并（建议）**
>
> 现状：本地离线意图层（`intent_system_prompt.txt`）的 action 是 `add_time / pause_current / start_task / list_tasks / done_next / stop_all / unknown`，线上提案卡是 `create / update / delete / create_batch`，外加 `knowdo-schedule`、`knowdo-setting` 两套围栏。字段名也不同：本地用任务原名，线上用 `taskId`。**两边本来就不是同一份合同**，"一份结构合同、两边执行"只覆盖了线上提案这一半。
>
> 建议合成**一份动作契约**（附录 A 草案已按此设计）：
>
> - `action` 取两边的并集：运行时控制类（开始、加时、暂停、列清单、做完下一个、收工）加数据变更类（建、改、删、批量建）加 `none` / `ask_clarify`
> - 目标任务统一用快照序号 `target`（C6），本地也改成从序号快照取，不再靠"任务原名一字不差"
> - **执行策略放在 App 的一张表里，不放进模型**：用户亲口点名的运行时控制直接执行（留撤销卡，即 v2.21.0 的现行做法）；数据变更一律出提案卡、点"应用"才生效（设计原则第 8 条"AI 提议、人决定"）
> - 本地小模型只拿到它能胜任的子集：生成 GBNF 时把 `action` 枚举裁成子集即可，字段名和含义与线上完全相同
>
> **关于模型家族（可选）**：本地 Qwen2.5-1.5B 和线上 gpt-oss 不是一家。如果按 C2 把 Qwen 线换成 qwen3.8-27b，本地下一代可以评估 Qwen3.5-2B 这一代小模型（原生支持工具调用，社区测试中 Q4 量化的工具调用也通过；注意 thinking 需显式关闭）。同家族在分词、指令习惯上更接近，是锦上添花；前面四个"同一份"才是根本。v2.21.0 刚按三轮桌面评测定稿了 1.5B，换不换、何时换，由 Muse 结合评测决定。

### 拟定的落地顺序（按收益）

1. 代理层：代码块约定改为单个 tool（propose_task_action：action 用 enum；既有任务只许填临时序号；全字段 required＋additionalProperties:false＋每字段写 description）＋任务类请求用 tool_choice:required、其余 auto＋parallel_tool_calls:false＋require_parameters。
2. 代理层：校验失败回喂重试 1 次，fail-closed 只发正文。
3. 安卓端：删除围栏抠取逻辑，渲染前本地再验一遍 id 映射。
4. prompt 瘦身（任务 Agent 规矩短化，聊天 prompt 删除出卡段）。
5. 本地侧：GBNF 改由同一份 JSON Schema 生成；意图层改两段式调用；prompt 内复述字段含义。

<!-- claude-review C8 -->
> [!NOTE]
> **💬 评审 C8 · 第 3 条"删除围栏抠取"不能整体删（必须）**
>
> `ChatPanel` 的围栏解析同时服务三套块：`knowdo-proposal`、`knowdo-schedule`、`knowdo-setting`；`AiReschedule`（日历的"AI 重排"）也自己抠 `knowdo-schedule`。本文只把第一套改成 tool。所以第 3 条应当写成"**只删 `knowdo-proposal` 的围栏路径**"，排程和设置两套保留到它们也迁移为止（或者在本期一并设计成第二、第三个 tool，由 Muse 定）。另外，按 C5 的兼容方案，旧协议路径在过渡期内也要保留。

<!-- claude-review C11 -->
> [!NOTE]
> **💬 评审 C11 · 验收门槛（可选；作者 2026-12-05：交给 Muse 自定）**
>
> 作者认为现有设计已经验得不错，是否设门槛、设多少由 Muse 决定。评审只留一个参考：如果要量，建议每一步都在同一份固定测试集上看四个数——出卡率、误出卡率、槽位准确率、序号映射错误率。可以复用 v2.21.0 意图层的桌面评测方式（`IntentPipelineTest`）。

**评审建议的落地顺序（供参考，不替代上面的原顺序）**

0. （可选，见 C11）固定测试集和现状基线
1. 代理层：tool 化，出卡线切 gpt-oss-120b（C2），序号快照（C6），SSE `proposal` / `proposal_failed` 事件与契约版本标记（C5）
2. 代理层：Zod 校验，重试 1 次只重做 tool 部分，fail-closed 让用户看得见（C5）
3. 安卓端：新协议下只从 `proposal` 事件渲染卡片；只删 `knowdo-proposal` 围栏路径，保留排程、设置与旧协议兼容（C8）
4. 合并本地与线上的动作契约（C9），本地 GBNF 由同一份 schema 生成（C3）
5. 路由升级，复用现有零件（C10）
6. prompt 瘦身

## 6. 待实测（调研未能查实）

1. qwen3-32b 当前三家 provider（DeepInfra/SiliconFlow/Tenstorrent）各自的 strict 档位，及固定测试集 ≥100 条下的出卡率/误出卡率。
2. gpt-oss-120b 的 tool 调用行为细节（arguments 偶发解析失败的实际频率）。
3. Qwen 线 tool_calls 与正文 content 能否在同一条回复里共存（本 App 的形态要求）。

<!-- claude-review C4 -->
> [!NOTE]
> **💬 评审 C4 · 这一条不必等实测，可以绕开（建议；作者认为好）**
>
> 共存与否决定的是"形态"，但形态可以不依赖它：
>
> - `tool_choice: required` 的轮次，很多模型本来就不出正文。这时**确认语由 App 按模板拼**（§4.3 已经写了"确认语用模板拼接而非再调一次模型"），比如"已为你拟好：读《大学》，30 分钟，必做"
> - `auto` 的轮次如果模型同时给了正文和 tool，就两样都显示；只给了 tool，就同样用模板补一句
>
> 写进方案后，这一条从"阻塞项"降为"体验细节"，不需要先实测才能动工。
4. Groq 上 qwen3-32b 的 deprecation 状态。
5. 本地 1.5B 与中文 embedding 路由在本项目自有语料上的准确率。
6. LangChain.js 在 Edge 环境的 bundle 体积与冷启动（如未来重议框架时再测）。
7. 由统一 schema 生成的 GBNF 与现行手写 GBNF 在同一测试集上的正确率对比（进行中）。
8. ≤1000 字短规矩在云端线与本地 1.5B 两侧的出卡稳定性（进行中）。

## 7. 主要来源

- OpenRouter Structured Outputs 文档：https://openrouter.ai/docs/guides/features/structured-outputs
- OpenRouter API 参考（response_format、response-healing）：https://openrouter.ai/docs/api-reference
- OpenRouter 模型页（provider 与支持情况，2026-12-05 查）：https://openrouter.ai/qwen/qwen3-32b 、https://openrouter.ai/openai/gpt-oss-120b
- OpenAI Structured Outputs 指南：https://platform.openai.com/docs/guides/structured-outputs
- Anthropic《Building Effective Agents》（Routing 模式）：https://www.anthropic.com/research/building-effective-agents
- Groq Structured Outputs 文档：https://console.groq.com/docs/structured-outputs
- Cerebras Structured Outputs 文档：https://inference-docs.cerebras.ai/resources/structured-outputs
- llama.cpp GBNF / json-schema-to-grammar 说明：https://github.com/ggml-org/llama.cpp/blob/master/grammars/README.md

评审新增来源（2026-12-05 查）：

- Cerebras Structured Outputs 支持表（gpt-oss-120b、qwen-3.8-27b 支持 strict）：https://inference-docs.cerebras.ai/capabilities/structured-outputs
- Groq Structured Outputs 支持表（strict：gpt-oss-20b/120b、qwen3.8-27b）：https://console.groq.com/docs/structured-outputs
- Groq 社区关于 gpt-oss strict 不稳定的报告：https://community.groq.com/t/structured-outputs-ignored-by-openai-gpt-oss-120b/687
- OpenRouter qwen3-32b 承载方（DeepInfra、SiliconFlow）：https://openrouter.ai/models/qwen/qwen3-32b-04-28
- OpenRouter qwen3.8-27b（tools 与 structured outputs 支持、承载方数量、免费变体）：https://openrouter.ai/models/qwen/qwen3.8-27b-20260814 、https://openrouter.ai/qwen/qwen3.8-27b:free
- Qwen3.5-2B GGUF 工具调用测试：https://huggingface.co/NobodyWho/Qwen_Qwen3.5-2B-GGUF

## 附录 A：提案 schema 草案（评审新增，扁平形态，供 Muse 修改）

字段名沿用现行 `ChatPanel.normalizeBatch` 的口径（`title / durationMinutes / priority / deadline / nextStartAt / repeat / repeatWeekdays / subtasks / assignee`），以免打坏 Mac 端和已存的历史卡片；目标任务改用快照序号 `target`（C6）；动作并入本地意图层的运行时控制（C9）。

```json
{
  "name": "propose_task_action",
  "strict": true,
  "parameters": {
    "type": "object",
    "additionalProperties": false,
    "required": ["action", "target", "task", "tasks", "minutes", "percent", "clarifyQuestion"],
    "properties": {
      "action": {
        "type": "string",
        "enum": [
          "create", "update", "delete", "create_batch",
          "start_task", "add_time", "pause_current", "list_tasks", "done_next", "stop_all",
          "ask_clarify", "none"
        ],
        "description": "要做的动作；无动作时为 none；目标不明确时为 ask_clarify"
      },
      "target": {
        "type": ["integer", "null"],
        "description": "既有任务的快照序号（本轮下发清单里的编号）；新建与无目标动作为 null"
      },
      "task":  { "$ref": "#/$defs/taskFields" },
      "tasks": {
        "type": ["array", "null"],
        "items": { "$ref": "#/$defs/taskFields" },
        "description": "仅 create_batch 使用，最多 30 件"
      },
      "minutes": { "type": ["integer", "null"], "description": "仅 add_time：加多少分钟" },
      "percent": { "type": ["integer", "null"], "description": "仅 add_time：按百分比加时" },
      "clarifyQuestion": { "type": ["string", "null"], "description": "仅 ask_clarify：向用户确认的一句话" }
    },
    "$defs": {
      "taskFields": {
        "type": ["object", "null"],
        "additionalProperties": false,
        "required": ["title", "durationMinutes", "priority", "deadline", "nextStartAt",
                     "repeat", "repeatWeekdays", "subtasks", "assignee"],
        "properties": {
          "title":           { "type": ["string", "null"] },
          "durationMinutes": { "type": ["integer", "null"] },
          "priority":        { "type": ["string", "null"], "enum": ["must", "important", "secondary", "leisure", null] },
          "deadline":        { "type": ["string", "null"], "description": "YYYY-MM-DD" },
          "nextStartAt":     { "type": ["string", "null"] },
          "repeat":          { "type": ["string", "null"], "enum": ["daily", "weekly", null] },
          "repeatWeekdays":  { "type": ["array", "null"], "items": { "type": "integer" }, "description": "1–7，仅 weekly" },
          "subtasks": {
            "type": ["array", "null"],
            "items": {
              "type": "object",
              "additionalProperties": false,
              "required": ["title", "minutes"],
              "properties": {
                "title":   { "type": "string" },
                "minutes": { "type": ["integer", "null"] }
              }
            }
          },
          "assignee": { "type": ["string", "null"], "enum": ["me", "ai", null] }
        }
      }
    }
  }
}
```

**按 action 的必填规则（Zod `refine` 与安卓端复验共用这一张表）**

| action | 必须有 | 必须为 null | App 执行策略 |
|---|---|---|---|
| create | `task.title` | `target`、`tasks` | 出提案卡 |
| update | `target`，`task` 里至少一个非空字段 | `tasks` | 出提案卡 |
| delete | `target` | `task`、`tasks` | 出提案卡（红色、更重确认） |
| create_batch | `tasks`（1–30 件，每件有 `title`） | `target`、`task` | 出一张批量卡 |
| start_task | `target` | —— | 用户亲口点名时直接执行加撤销卡；否则出卡 |
| add_time | `minutes` 或 `percent` 其一 | —— | 用户亲口说时直接执行（仍先过动机门） |
| pause_current / done_next / stop_all / list_tasks | —— | `target` | 直接执行或显示任务列表卡 |
| ask_clarify | `clarifyQuestion` | —— | 显示问句，不出卡 |
| none | —— | 全部 | 纯聊天 |

**落地前要核对的三点**

- 本地生成 GBNF 时 `$defs` / `$ref` 的支持情况（llama.cpp 的 C++ 版不支持远程 `$ref`，本地 `$ref` 一般可用），不行就把 `taskFields` 展开内联
- 各家 strict 对 `enum` 里含 `null` 的接受程度不一，不接受时改为"类型可空 + enum 不含 null"并在 Zod 里补验
- `deadline` 的格式现在只靠 description 约束，要么加 `pattern`（llama.cpp 要求以 `^` 开头、`$` 结尾），要么在 Zod 里验
