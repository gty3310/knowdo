# 聊天结构化输出（提案卡）调研与方案思路

- 日期：2026-12-05
- 状态：行业调研完成；落地顺序第 1–3 步已出第一版代码（2026-12-05，见下）；本文档供评审
- 落地进度：`supabase/functions/task-agent/`（strict tool `propose_task_action`、临时序号 ref、校验回喂重试 1 次、fail-closed，合同单测 `contract.test.ts`）＋ App 侧 `TaskAgentClient.java`、`ChatPanel.streamReply` 路由（任务类先走 Agent，none/不可用/失败退回老 chat-proxy 通道）。围栏解析暂作兜底保留，Agent 线上验证稳定后再删（第 3 步后半）；第 4 步未动。
- 第 5 步第一版（2026-12-05）：`SchemaGbnf.java`（JSON Schema 子集 → GBNF）＋`IntentSchema.java`（离线意图的单一结构合同，形状与 prompt 示例、IntentFallbacks 一致）；三种模式 JSON（现行 json.gbnf，**仍为默认**）/ SCHEMA（形状约束、task 自由字符串）/ SCHEMA_ENUM（task 只能是候选名单原名或 null），切换只改 `IntentSchema.MODE` 一行。已用 llama.cpp 官方 `test-gbnf-validator` 验过：两种 grammar 都能解析；正例全收，分钟为 0、未知 action、缺 confidence 全拒；桌面 63 句存档原始输出里，SCHEMA_ENUM 会拦下 4 条（A06/B05 把 list_tasks 填进 task、B17 缺 confidence、B20「读《大雪》」名单外），SCHEMA 只拦 B17——这几条就是约束解码会改变模型输出的地方，需在桌面用真模型对比（第 6 节第 7 项）后再定是否切换默认。
- 评审留的下一版两项（2026-12-05）：① ask_clarify 点选清单——合同加 `candidates`（最可能几件的序号，清单外静默丢弃），App 出 kind=clarify 的点选卡，点「就是这件」后落一句用户话、以那件为当前任务（currentRef）强制再走一次任务 Agent；模型没给候选时摆今天未完成的前 8 件。② 运行时动作只做不改语义的部分：任务清单把正在计时的那件标 `running`，短规矩写明「加/减 X 分钟＝改那件计划时长（update）」，路由加加时/减时说法正则。真正操作计时器（给正在跑的计时加时、暂停、做完下一个）仍由检查页聊天室的本地意图层执行（要过宿主动机门），未并入云端 Agent——那是产品语义变更，待用户定。
- 背景版本：v2.21.0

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

### 4.3 路由器＋专职任务 Agent

- 是通行做法：Anthropic 官方 agent workflow 五型之一即 Routing；OpenAI Agents SDK 的 handoffs/triage、LangGraph 的 intent routing 与之同构。
- 本场景 tool 只有约 4 个，远低于「20–30 个 tool 后选择准确率明显下滑」的危险区。拆分的真实收益不在 tool 选择，而在：聊天 prompt 可彻底删掉出卡规矩；任务轮次可放心用 `tool_choice:required` 强约束；上下文隔离。
- 路由推荐分层：关键词/正则（<5ms，强信号直达）→ embedding 语义路由（5–80ms，阈值定夺）→ 不确定默认走聊天（误判代价不对称：误把闲聊当任务比漏掉一次建任务更伤体验，宁漏勿错）＋ App 内显式「建任务」入口作 100% 确定通道；主模型自判只作兜底。
- 已知坑：会话粘性（同一话题中途切换导致重复误判循环）、handoff 应传结构化摘要＋带序号的任务子集而非全量历史、出卡后的确认语用模板拼接而非再调一次模型、delete 类动作需要更高的路由置信与更重的确认、四段打点（路由判定/出卡/校验/用户点击应用）反哺阈值调优。

### 4.4 框架选型

- **Pydantic 不是 Agent 框架、是 Python 校验库，进不了本栈任何现有层**：代理是 Deno（无 Python）、安卓是 Java、llama.cpp 是 C++。用它等于新起一个 Python 服务，多一跳多一份运维。PydanticAI 的范式（output_type＋校验失败自动回喂重试）值得借鉴，但二手实测其 3 次重试把延迟从 1.14s 推到 4.62s，且 TS 侧有等价能力。
- JS/TS 侧 **Zod 与 Pydantic 功能等价**（schema 定义、JSON Schema 生成、运行时校验、业务级 refine 都有）。
- LangChain.js 的 `withStructuredOutput` 官方支持 Deno/Supabase，也有 `@langchain/openrouter`（beta）；但其链式 API 无内建解析重试，且有多篇关于抽象泄漏与版本剧烈变动（0.1→0.2→1.0）的踩坑记录。Vercel AI SDK 的 `generateObject` 更窄、可用，但其 UI 生态对原生安卓无用。Instructor 的 TS 版已停滞（最后发版 2025-01）。
- Supabase Edge Functions 的资源限制（256MB 内存、CPU 2s/请求、bundle 20MB）也支持薄层优先。
- **选型结论：代理层用 Zod 作单一 schema 真源＋手写校验重试薄层（几十行）＋ fetch 直调 OpenRouter；不引 LangChain/Instructor，不起 Python 服务。**

### 4.5 短指令＋schema 对小模型的实证

- 方向成立：有实测显示 Qwen2.5-1.5B 在纯文字求 JSON 时 5/5 被代码围栏问题全灭、改用 schema format 后 5/5 合规；1–3 个 few-shot 示例对小模型性价比最高。
- 但「1000 字」无业界标准；且 1.5B 的**判断力**（意图分类）明显弱于 3B（有基准显示 3B 的 exact-match 也仅约 0.783）——schema 救格式、不救判断，判断层仍需 App 侧校验与兜底。

## 5. 考虑的思路（决策轨迹）

1. **先排除了「继续修 prompt」作为终局**：两轮实验表明 prompt 能把概率压高，但给不了保证，且与长 system prompt 的遵从度衰减长期对抗。
2. **双 Agent 分工**：聊天 Agent 永不出卡（其 prompt 可删掉全部出卡规矩）；任务 Agent 一旦接手必须出卡（tool_choice 可用 required）。出卡从「模型的自觉」变成「岗位职责」。
3. **一份结构合同、两边执行**：只维护一份提案 JSON Schema。联网时云端按 schema 约束输出（tool calling＋strict），离线时同一份 schema 转成 GBNF 给本地 1.5B。合同不变，换模型/换供应商不用改规矩。知行本地侧已有 GBNF 实践，缺的是把手写 grammar 改为由 schema 生成、并与云端共用同一份真源。
4. **用协议消灭编造 id**：给任务 Agent 下发既有任务时不用真实 id、只用临时序号（1、2、3…），模型只能回填序号，App 再映射回真实 id。编造在协议层不可能发生，比事后校验更彻底。
5. **校验与重试放在代理层**：schema 校验失败时把错误回喂模型重试至多 1 次；仍失败则 fail-closed——只发正文、不出卡，并留痕，不静默装作聊完了。
6. **框架上选择薄层而非大框架**：理由见 4.4。借鉴的是 PydanticAI/Instructor 的「校验＋回喂重试」范式，不是引入它们的运行时。
7. **本地侧改两段式**：自由聊天与结构化提取分开调用——提取时单独一轮 grammar 约束、整段只出 JSON（含 action:none 表示无动作）；且 prompt 里要复述字段含义（llama.cpp 官方说明：schema/grammar 本身不会进 prompt，模型看不到，只写 schema 不写说明会掉准确率）。本地小模型只做提取、不做聊天（速度与质量都不允许）。
8. **prompt 瘦身的定位**：system prompt 长对云端聊天速度影响很小（只影响首字延迟且可缓存），瘦身的真实目的是遵从度与「能上本地小模型」；任务 Agent 的规矩目标 ≤1000 字、2000 字封顶，聊天 Agent 的 prompt 不为长度焦虑。

### 拟定的落地顺序（按收益）

1. 代理层：代码块约定改为单个 tool（propose_task_action：action 用 enum；既有任务只许填临时序号；全字段 required＋additionalProperties:false＋每字段写 description）＋任务类请求用 tool_choice:required、其余 auto＋parallel_tool_calls:false＋require_parameters。
2. 代理层：校验失败回喂重试 1 次，fail-closed 只发正文。
3. 安卓端：删除围栏抠取逻辑，渲染前本地再验一遍 id 映射。
4. prompt 瘦身（任务 Agent 规矩短化，聊天 prompt 删除出卡段）。
5. 本地侧：GBNF 改由同一份 JSON Schema 生成；意图层改两段式调用；prompt 内复述字段含义。

## 6. 待实测（调研未能查实）

1. qwen3-32b 当前三家 provider（DeepInfra/SiliconFlow/Tenstorrent）各自的 strict 档位，及固定测试集 ≥100 条下的出卡率/误出卡率。
2. gpt-oss-120b 的 tool 调用行为细节（arguments 偶发解析失败的实际频率）。
3. Qwen 线 tool_calls 与正文 content 能否在同一条回复里共存（本 App 的形态要求）。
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
