# 知行 v3 架构升级 · 编码计划

> 给执行的 coding agent（计划按 Sonnet 级模型可独立执行来写）。设计依据：`docs/ARCHITECTURE-v3.zh.md`，动手前必须读完它、`AGENTS.md`、最新一版更新日志（读法见 AGENTS.md） 最新一版、`docs/PITFALLS.md`。
> 每个阶段是一个独立可合并的 feature 提交（或一小串提交），做完一个阶段再开下一个；不升版本号、不打标签。

---

## 通用规矩（每个阶段都适用）

1. **红线零 diff**：`ZhixingCalc`、`DayAccount`、`SelfChecks`、`SemanticJudge`、`HabitData`、`Rollover` 六个文件不得修改。需要它们的数据时只调用既有 public 方法。
2. **提交**：英文信息，`feat(engine): ...` / `refactor(engine): ...`；`git add <文件名>`，禁止 `git add -A`；说明里写清改了什么、为什么、验过什么、没验什么。
3. **文案**：全部进 `Strings.java`（中英两套），UI 短文案不用句号收尾。
4. **日期**：所有「今天」用 `Rollover.logicalToday(c)`，不自算。
5. **隐私**：不存截图、不存整屏文字；新数据默认只存本机。
6. **验证**：每个阶段必须有 JVM 单元测试（`app/src/test/java/com/ti/tasktimer/`，JUnit4，纯 Java 逻辑不依赖 Android 运行时）；能跑 `./build-gradle.sh` 的环境必须跑通；报告里分清「单测通过 / 构建通过 / 未实机」。
7. **行为不变**：迁移类阶段（P3、P5、P6）完成后，用户可见行为必须与迁移前一致（除计划明确写出的改进）。
8. **纯逻辑与 Android 分离**：规则求值、表达式、调度时间表、仲裁决策都写成不依赖 Android 的纯 Java 类，便于单测；Android 胶水层只做事件转发与界面。

---

## 分支与节奏（2026-12-09 用户定）

- 新框架只在分支 `claude/xinfa-engine-v3` 上开发，慢慢做、慢慢测；不合进旧框架的功能分支。
- 旧框架继续承载已上线的心法（一次只看一个、到点睡觉），bug 修在旧分支。
- **竖切优先**：先按 P0 → P2 → P4（最小子集）→ P5（只迁「到点睡觉」）做出一条端到端的路，真机用一周无问题，再做其余阶段。
- 每个阶段完成后必须真机验收（或如实标注未实跑），再开下一阶段。

## 五步与阶段的对应（设计第 15 节）

| 步 | 阶段 |
|---|---|
| 1 搭地基 | P0（骨架、心跳）＋P1 中的账本 `Ledger`＋P2 中的仲裁器（纯逻辑＋记账，先不接管现有弹窗） |
| 2 竖切到点睡觉 | P3 最小子集（前台应用传感器）＋P4 最小子集＋P5 只迁到点睡觉＋P2 的接管现有弹窗（先接到点睡觉） |
| 3 迁旧心法 | P5 其余＋P6 |
| 4 合并习惯 | P10 改为迁移（需用户批准）＋P9 |
| 5 聪明的部分 | P7 P8 P11–P14 |

### 进度

- **第 1 步（完成，未上真机）**：`engine/` 下 XIntent、Timetable、Heartbeat、EngineAlarm、ArbiterPolicy、Arbiter、Ledger、Engine；单测 TimetableTest、ArbiterPolicyTest、ArbiterTest。
- **第 2 步 2a（完成，未上真机）**：到点睡觉接到引擎上——
  - 三张卡（问几点睡 / 到点确认 / 锁定盖屏）以硬规矩档意图交给仲裁层，仲裁层回调 `BedtimeLock` 的界面出卡、收卡；同 id 再交＝刷新，不重复出卡；
  - 下一个时间点排在心跳时间表上（`bedtime.next`），整个引擎只订一个系统闹钟；进程被杀后由 `EngineModules.install` 重新登记、重新排时；
  - 账本记 `bedtime_set / bedtime_changed / bedtime_sleep_now / bedtime_locked / bedtime_block(pkg)`，以及每个仲裁结局 `intent_decision`；
  - 锁定时段向引擎报告 `sleeping`，仲裁层压住其他软提醒（目前还没有别的心法走引擎，所以暂时只是记账可见）；
  - 心法编辑页「到点睡觉」下多一行诊断：引擎账本最近 15 条，方便真机核对；
  - 卡片内容、放行名单、时间规则不变。
- **第 2 步 2b（完成，未上真机；用户要求不等一周先做）**：
  - 感知层最小子集 `engine/Foreground`：前台软件、每个软件最近一个「像页面」的类名，由无障碍服务先喂、心法再读；知行自己、系统界面、输入法不改前台；
  - 判断挪成纯函数 `BedtimeDecision`（与 2a 的 evaluate 分支逐条对照，有单测）；
  - 2 秒巡查改由心跳的进程内重复任务（`Heartbeat.repeat`）驱动，不订系统闹钟；
  - 行为不变。（旧闹钟入口 `BedtimeReceiver` 已在 issue #21 那轮删除。）
- **2b 之后加的（用户已同意）**：软件分类页（放行 / 微信 / 普通，`AppClass`）、严格 / 宽松档（`XinfaPrefs`，经 `user_state.xinfa_prefs` 云端同步）、锁定中松开约束先过 AI 那道门（`XinfaGate`）；「一次只看一个」改按视频标题哈希判换视频。

## 阶段总览

> 2026-12-27：心法积木化的实现做法与阶段 B1–B8 见 `XINFA-BLOCKS.zh.md` 第 12 节。B4–B6 取代下表的 P8、P11、P12，其余对应关系见该节。

| 阶段 | 内容 | 依赖 | 用户可见变化 |
|---|---|---|---|
| P0 | 引擎骨架：包结构、Intent/Spec 数据类、单线程心跳 | — | 无 |
| P1 | 记忆层：SQLite 账本、变量、笔记 | P0 | 无 |
| P2 | 仲裁器：升级 BigOverlay 为统一出口 | P0 | 无（行为一致） |
| P3 | 感知层：传感器注册、需求合并、共享缓存；接无障碍与前台检测 | P0 P1 | 无 |
| P4 | 规则引擎：Spec 求值、依赖唤醒、表达式语言 | P1 P3 | 无 |
| P5 | 迁移样板心法：一次只看一个、到点睡觉 → 声明式 | P2 P4 | 无（行为一致） |
| P6 | 迁移分神提醒（BgPatrol）与其它弹窗入口经仲裁器 | P5 | 冲突合并、打扰预算生效 |
| P7 | 表达层：三档聊天出口＋AI 生成＋模板兜底 | P2 | 卡片变成聊天消息 |
| P8 | 自然话 → Spec 翻译（AI 结构化输出）＋「现在生效」回读确认 | P4 P7 | 心法页可用自然话改规则 |
| P9 | 长期变量与每晚复盘笔记；心法页展示记忆 | P1 P8 | 心法页看到计数、序列、笔记 |
| P10 | 心法与习惯统一展示（只读适配 HabitData） | P9 | 心法页与习惯页互通 |
| P11 | 小脚本解释器＋旋钮（设计 10.1、10.3） | P4 | 心法卡片上可拨旋钮 |
| P12 | 心法工坊：编写 AI＋审查 AI＋试运行重放＋模板库（设计 10.2） | P8 P11 | 只能聊出来的新心法 |
| P13 | 讨价还价与挣来的解锁：`grant_unlock`、`earn`、事件卡片时间线（设计 11.2） | P7 P11 | 可以跟 AI 要几分钟，按规则给或拒 |
| P14 | 断网分级：云端 → 本地模型 → 只停 AI 部分（设计 12） | P7 | 断网时照常执行已确认的心法 |

---

## P0 引擎骨架

**新建包** `com.ti.tasktimer.engine`（目录 `app/src/main/java/com/ti/tasktimer/engine/`）。

文件：

- `Intent.java`（命名避免与 android.content.Intent 混淆，可叫 `XIntent`）：字段 `String xinfaId; Kind kind (REMIND, ASK, BLOCK, REFUSE_BUTTON, NOTE, LOG); Level level (LIGHT, MID, HEAVY); int priority; String text; List<String> options; boolean requireReason; long createdAt; long expiresAt; String reason; String mergeKey;`
- `XinfaSpec.java`：第 3.3 节 JSON 的 Java 映射，`static XinfaSpec fromJson(JSONObject)`、`toJson()`；字段校验失败抛 `IllegalArgumentException`（带字段名）。
- `Heartbeat.java`：单 HandlerThread ＋ 最小堆时间表。接口：
  - `void post(Runnable r)`（事件入口）
  - `long schedule(String key, long atMs, Runnable r)`（同 key 覆盖）
  - `void cancel(String key)`
  - `long nextDueMs()`（供系统闹钟只订最早一个）
  - 纯逻辑部分 `Timetable`（最小堆＋同 key 覆盖）单独成类、可单测。
- `EngineAlarm.java` ＋ `EngineAlarmReceiver.java`：只订一个精确闹钟（照 `BgPatrol.setExact` 写法：`setExactAndAllowWhileIdle`，SecurityException 降级 `setAndAllowWhileIdle`）；Manifest 注册 receiver（`exported=false`）；`BootReceiver` 与 `FloatService.onCreate` 调 `EngineAlarm.ensureScheduled`。
- `Engine.java`：单例入口，`init(Context)`、`heartbeat()`；P0 只搭空壳。

单测：`TimetableTest`（插入、同 key 覆盖、按时间弹出、cancel）、`XinfaSpecTest`（合法 JSON 往返、缺字段报错）。

验收：编译通过，单测通过，App 行为零变化。

---

## P1 记忆层

文件（`engine/`）：

- `MemoryDb.java`（`SQLiteOpenHelper`，库名 `xinfa_engine.db`，版本 1）表：
  - `events(id INTEGER PK, ts INTEGER, day TEXT, type TEXT, pkg TEXT, xinfa TEXT, data TEXT)`，索引 `(day,type)`、`(ts)`
  - `vars(xinfa TEXT, name TEXT, window TEXT, window_key TEXT, value REAL, updated INTEGER, PRIMARY KEY(xinfa,name))`
  - `var_history(xinfa TEXT, name TEXT, window_key TEXT, value REAL, PRIMARY KEY(xinfa,name,window_key))`
  - `notes(id INTEGER PK, xinfa TEXT, ts INTEGER, text TEXT, source TEXT, pinned INTEGER)`
  - `specs(xinfa TEXT PK, json TEXT, confirmed_at INTEGER, source_text TEXT)`
- `Ledger.java`：`append(type, pkg, xinfa, JSONObject data)`、`count(type, pkg, sinceMs)`、`dailySummary(day)`；保留期 30 天，`prune()` 由每晚任务调。
- `Vars.java`：`declare(xinfa, VarSpec)`、`incr(xinfa, name)`、`get(xinfa, name)`、`series(xinfa, name, days)`；窗口切换时（读 `Rollover.logicalToday`，跨周按 ISO 周）先把旧值写 `var_history` 再清零。窗口计算逻辑写成纯类 `VarWindow`（输入：窗口类型、逻辑日字符串、时间戳；输出：window_key）。
- `Notes.java`：`add(xinfa, text, source)`（单条 ≤120 字、每心法 ≤30 条，超出合并最旧的两条为一条）、`recent(xinfa, k)`、`delete(id)`、`update(id, text)`。

单测：`VarWindowTest`（逻辑日、周、滚动窗口 key）、`NotesPolicyTest`（字数截断、超限合并的纯逻辑）。数据库读写本身不做 JVM 单测（需要 Android），在报告里标「未实机」。

验收：编译通过；`Engine.init` 时建库；App 行为零变化。

---

## P2 仲裁器

目标：所有全屏/大窗/浮层都经同一个出口。**先不改界面，只改路由。**

- 新建 `engine/Arbiter.java`：
  - `submit(XIntent)` → 决策 `SHOW / QUEUE / MERGE / SUPPRESS / DROP`，带原因字符串。
  - 决策逻辑写成纯类 `ArbiterPolicy`：输入（当前在显意图、队列、新意图、情境：是否通话中、此刻正在状态、近 1 小时已打断次数、当前时间），输出决策。规则见设计 3.4 节。打扰预算默认每小时 6 次（硬规矩类不计入），常量集中在 `ArbiterPolicy`。
  - 每个决策 `Ledger.append("intent_decision", ...)`。
- 改 `BigOverlay`：保留现有 public API（`requestBlock`、`requestPatrol` 等签名不变），内部先构造 `XIntent` 交给 `Arbiter`，`Arbiter` 决定 SHOW 时再走原出窗逻辑。原 PRI 常量映射到 `XIntent.priority`。
- `WechatVideoWatch` 自建的无障碍浮层：本阶段只做「出卡前先问 Arbiter，被压制就不出」，界面不改。

单测：`ArbiterPolicyTest`（同时只一张；高优先级抢占；合并同 mergeKey；预算超限压制；通话中只放安全类；睡眠情境只放硬规矩；过期丢弃）。

验收：现有所有弹窗行为不变（通过 code review 逐个入口核对，列在提交说明里）。

---

## P3 感知层

- `engine/Sensor.java`（接口）：`String id(); Cost cost(); void start(); void stop(); Object read();`
- `engine/SensorHub.java`：
  - `need(String xinfaId, String sensorId, long freshMs, Predicate<WorldState> onlyWhen)` / `release(xinfaId, sensorId)`
  - 合并需求：对每个传感器取所有活跃需求里最小的 `freshMs`，只有 `onlyWhen` 为真的需求才计入；没有需求就 `stop()`。
  - 缓存：`Reading(value, ts)`；同一时刻多次 `read` 返回缓存。
  - 贵档（截图判定）全局限速：常量 `EXPENSIVE_MIN_GAP_MS = 30_000`。
  - 合并逻辑写成纯类 `DemandMerger`（可单测）。
- 传感器实现（包装现有代码，不复制逻辑）：
  - `FgAppSensor`：订阅 `KnowDoAccessibilityService.onAccessibilityEvent` 的窗口变化（包名＋类名），无障碍未开时降级读 `UsageStatsDetector`。
  - `AppSessionSensor`：基于 FgApp，离开 ≥60 秒再回来算新会话，产出 `app_session_start` 事件写账本。
  - `ScrollSensor`：滚动事件（只在有需求时处理）。
  - `TimerSensor`：读 `TimerState`。
  - `CallSensor`：`TelephonyManager` 通话状态＋微信通话（前台类名含 `voip`）。
  - `ScreenJudgeSensor`：包装现有守卫判定出口（只读结果，不改 SemanticJudge）。
- `engine/WorldState.java`：字段＋版本号＋`changed(field)` 回调。
- 改 `KnowDoAccessibilityService.onAccessibilityEvent`：第一行把事件交给 `SensorHub`，其余原有逻辑暂不动。

单测：`DemandMergerTest`（最小新鲜度、onlyWhen 过滤、无需求停止、贵档限速）、`AppSessionTest`（离开 59 秒不算、61 秒算）。

---

## P4 规则引擎

- `engine/Expr.java`：极小表达式语言，支持 `== != < <= > >=`、`&& || !`、括号、数字、字符串、变量名（`vars.xxx`、`state.xxx`）。手写递归下降解析，**不用脚本引擎**。解析失败抛异常带位置。
- `engine/RuleRunner.java`：
  - 载入所有启用心法的 `XinfaSpec`（来源：`specs` 表；没有则用内置默认 Spec）。
  - 建依赖索引：字段名 → 心法列表；事件类型 → 心法列表；定时 → 交给 Heartbeat。
  - 事件/字段变化时只叫醒相关心法，求值 `rules`，命中则产出 `XIntent` 交 `Arbiter`。
  - 心法级冷却、安静时段在这里先过滤。
- 心法开关：继续用 `Xinfa.isOn`（`xinfa_prefs` 的 `on_<id>`，存储口径不变）。新增「锁定时段」：Spec 字段 `lock_while`（表达式），为真时心法页的开关与保存按钮禁用。

单测：`ExprTest`（优先级、括号、比较、变量缺失视为 0/空串、非法输入报错）、`RuleRunnerTest`（用假 WorldState 与假 Vars：只唤醒相关心法、冷却生效、产出正确意图）。

---

## P5 迁移样板心法

把两条手写心法改成「传感器＋Spec＋表达」，**用户可见行为不变**。

1. **一次只看一个**（`WechatVideoWatch` / `OneVideoRules`）
   - 拆出 `VideoCountSensor`（finder 类名识别＋滚动序号逻辑原样搬过去）。
   - Spec 默认值由 `OneVideoRules.DEFAULT` 生成；用户触发文字仍可用 `OneVideoRules.parse` 读数字（P8 之后换 AI 翻译）。
   - 卡片界面暂时保留现有实现，但出卡经 `Arbiter`。
   - `OneVideoRulesTest` 全部保持通过。
2. **到点睡觉**（`BedtimeLock` / `BedtimeRules`）
   - 22:30 与到点改由 `Heartbeat.schedule`；锁定时段前台检查由 `FgAppSensor` 驱动；放行名单逻辑 `BedtimeRules.allowed` 原样复用。
   - 睡眠锁意图 `priority = hard_rule`，`ArbiterPolicy` 在锁定时段压制其它非安全意图。
   - `BedtimeRulesTest` 全部保持通过。

验收：逐条对照迁移前行为清单（写在提交说明里）。

---

## P6 其它入口经仲裁器

- `BgPatrol` → 一条 `every 30min` Spec，判定条件原样（主线占比 <50% 或分神段 ≥2，样本不足不触发），冷却 60 分钟原样；BgPatrol 的闹钟删掉，改由 Heartbeat。
- 检查页、空档催促、盖屏、守卫问询、晨间门：各自原有触发逻辑不动，只把「拉起界面」改成提交 `XIntent`，由 Arbiter 决定。
- 打开合并与打扰预算。

单测：`PatrolSpecTest`（门槛与冷却与原 BgPatrol 一致的表驱动测试）。

---

## P7 表达层：三档聊天出口

- `engine/Voice.java`：`compose(XIntent merged, Context) → ChatCard{text, options, requireReason}`；调用 chat-proxy 快线（复用 `BgPatrol.generateAndShow` 的调用方式），超时 2 秒返回模板句（模板来自 `Strings`），AI 晚到则在同一会话追加一条。
- `engine/ChatSurface.java`：三档窗口
  - `LIGHT`：通知＋点开进聊天（`ChatActivity`）。
  - `MID`：`TYPE_APPLICATION_OVERLAY` 半屏、上半屏、背景半透明（米白 82% 不透明度），`FLAG_NOT_TOUCH_MODAL` 让下半屏可操作。
  - `HEAVY`：沿用 `BigOverlay` 99% 壳，内容改成聊天气泡＋按钮＋可选输入框。
- 所有卡片消息写入 `ChatStore` 的一个专用会话「心法」，用户在聊天页能翻到。
- 用户点击/输入回写 `Ledger`（`user_choice`），并触发 `RuleRunner`（例如「只是想看看」计数）。

验收：三档在模拟器上各截一张图附在报告（模拟器跑不起就标「未实跑」）。

---

## P8 自然话 → Spec

- Supabase Edge Function 新增 `xinfa-compiler`（参照 `supabase/functions/task-agent` 的结构：`contract.ts` 单一 schema 源、strict tool calling、校验失败带错误重试一次、再失败 fail-closed；`data_collection: deny`）。输入：心法正文＋用户描述＋现有 Spec＋可用传感器/变量/动作白名单；输出：`XinfaSpec`。
- 本地 `engine/SpecCompiler.java`：调用、校验（`XinfaSpec.fromJson`）、生成「现在生效」中文回读（纯函数 `SpecReadback.render(spec)`，可单测）。
- `XinfaActivity`：描述框保存时调用编译，显示回读与「确认生效 / 再改改」；确认后写 `specs` 表。离线时保留旧 Spec 并提示。
- 第 0 版正则（`OneVideoRules` / `BedtimeRules`）保留为离线兜底。
- 测试：`contract.test.ts`（schema 与校验，照 task-agent 写法，用 `node --test --experimental-strip-types`）、`SpecReadbackTest`。

---

## P9 长期变量与每晚复盘

- 聊天里识别「以后帮我记着……」→ 走 `xinfa-compiler` 产出 `VarSpec` 提议卡 → 用户确认 → `Vars.declare`。
- 每晚（读 Rollover 日界前 30 分钟）复盘任务：读 `Ledger.dailySummary` 与各心法变量，AI 产出每条心法 ≤1 条笔记（`note` 动作），走 `Notes.add`。
- 心法编辑页新增「记忆」区：今日计数、近 30 天序列迷你图、笔记列表（可改可删）。

---

## P10 心法与习惯统一展示

- `engine/HabitAdapter.java`：只读调用 `HabitData` 既有 public 方法，把习惯记录暴露为变量（`habit.<id>.done_today` 等）供心法条件使用。**不写 habit_data。**
- 心法列表页分三组显示：行为、思维、AI 规矩（同一种条目，按标签分组）；习惯条目可点进原习惯页。
- 是否合并存储另开设计，经用户批准前不做。

---

## P11 小脚本解释器＋旋钮

- `engine/Script.java`：步骤列表（JSON）→ AST；积木：`trigger`（cron/at/every/event/var_changed/streak）、`read`、`calc`（比较、加减、平均、趋势）、`if`、`foreach`（只遍历有限序列）、`do`（动作白名单）、`say`（交表达层）。
- `engine/ScriptRunner.java`：解释执行，单次上限 500 步、50 ms；只能读写本心法的变量与笔记；超限或异常即终止并记账。
- `knobs`：`{name, type: int|time|app_list, min, max, default}`；心法卡片按类型渲染（数字步进、时间选择、软件多选），越界拒绝。
- 校验器 `ScriptValidator`（纯 Java）：未知积木、未知动作、引用不存在的变量/传感器、旋钮越界、可能的无限触发（如 every < 60 秒）一律拒绝。
- 单测：`ScriptRunnerTest`（步数上限、白名单、if/foreach、旋钮代入）、`ScriptValidatorTest`。

## P12 心法工坊

- Edge Function `xinfa-workshop`：两个角色串行——编写（输出 Script＋knobs＋大白话说明）→ 审查（输出 pass/fail＋理由），不过则带理由重写一次，仍不过 fail-closed 告诉用户哪里不行。复用 task-agent 的 contract/校验/重试写法。
- 试运行 `engine/Replay.java`：在本机用最近 7 天 `events` 重放脚本（不执行动作，只记录「会出手」的时间与意图），结果交给卡片展示。
- 「只记录不弹窗」模式：Spec 字段 `shadow: true`，仲裁层只记账不出卡。
- 模板库：`assets/xinfa_templates/*.json`，每个模板是带旋钮的 Script；心法页「从模板新建」。
- 测试：`ReplayTest`（给定事件序列，产出预期出手时间）、Edge Function 的 contract 测试。

## P13 讨价还价与挣来的解锁

- 动作 `grant_unlock(app, minutes)`：写入临时放行表（本机），到点自动撤销并出事件卡片；所有放行记账。
- 积木 `earn`：条件满足时给某心法发放解锁额度（变量 `unlock_credit_min`），`grant_unlock` 只能在额度内放行。
- 聊天里用户说「给我 5 分钟抖音」：表达层用结构化输出识别为 `request_unlock(app, minutes)` → 规则引擎按该心法脚本判定 → 结果交 AI 说（批准带倒计时 / 拒绝引用规则原文）。判定不经 AI。
- 对话长度硬限：一次讨价还价最多 3 个来回（常量 `MAX_BARGAIN_TURNS = 3`）。第一条回复必须带结论（批准/拒绝/给出可选出口）；到第 3 个来回强制给最终结论并结束本轮，同一软件 10 分钟内再要直接按上次结论回复。单测 `BargainSessionTest` 覆盖。
- `earn` 只是可选出口之一：`ScriptValidator` 拒绝「唯一出口是 earn」的脚本（必须同时存在写理由等待或直接判定的路径）。
- 事件卡片：`ChatStore` 新增消息类型 `event`（标题＋一行详情），表达层与传感器结果都可写入。
- 防作弊：无障碍服务 `onUnbind`、悬浮权限被撤，记 `tamper` 事件；下次 AI 开口时带上。
- 单测：`UnlockLedgerTest`（额度扣减、到点撤销、超额拒绝）。

## P14 断网分级

- `engine/ModelRouter.java`：云端（超时 2 秒）→ 本地（`LlmIntentEngine`，结构化部分用 `SchemaGbnf` 约束）→ 无模型（返回 `NO_MODEL`）。
- `NO_MODEL` 时：表达层用模板句；心法工坊与自然话改规则禁用并提示；已确认心法照常执行（若用户在设计 14 节选了「整个引擎都停」，则改为在此处暂停 RuleRunner）。
- 离线写的 Spec 标 `needs_review: true`，联网后自动交审查。
- 单测：`ModelRouterTest`（用假客户端模拟超时/无模型）。

## 风险与对策

| 风险 | 对策 |
|---|---|
| 无障碍服务被系统杀 | 传感器降级到 UsageStats；Heartbeat 与闹钟在 FloatService 重建 |
| 引擎线程卡死导致所有提醒失效 | Heartbeat 每个任务 try/catch；看门狗：闹钟到点发现上次心跳 >2 分钟前，重建线程并记 CrashReporter |
| 迁移改坏旧行为 | 每个迁移阶段先写「行为清单」，迁移后逐条对照；表驱动单测锁住门槛 |
| AI 翻译出危险规则 | Spec 只能引用白名单动作；`XinfaSpec.fromJson` 拒绝未知字段与未知动作；用户确认才生效 |
| 打扰过多 | 打扰预算＋合并＋情境压制，硬规矩之外每小时上限 |
