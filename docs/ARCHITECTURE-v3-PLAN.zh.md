# 知行 v3 架构升级 · 编码计划

> 给执行的 coding agent（计划按 Sonnet 级模型可独立执行来写）。设计依据：`docs/ARCHITECTURE-v3.zh.md`，动手前必须读完它、`AGENTS.md`、`CHANGELOG.md` 最新一版、`docs/PITFALLS.md`。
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

## 阶段总览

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
2. **到点睡觉**（`BedtimeLock` / `BedtimeRules` / `BedtimeOverlay`）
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

## 风险与对策

| 风险 | 对策 |
|---|---|
| 无障碍服务被系统杀 | 传感器降级到 UsageStats；Heartbeat 与闹钟在 FloatService 重建 |
| 引擎线程卡死导致所有提醒失效 | Heartbeat 每个任务 try/catch；看门狗：闹钟到点发现上次心跳 >2 分钟前，重建线程并记 CrashReporter |
| 迁移改坏旧行为 | 每个迁移阶段先写「行为清单」，迁移后逐条对照；表驱动单测锁住门槛 |
| AI 翻译出危险规则 | Spec 只能引用白名单动作；`XinfaSpec.fromJson` 拒绝未知字段与未知动作；用户确认才生效 |
| 打扰过多 | 打扰预算＋合并＋情境压制，硬规矩之外每小时上限 |
