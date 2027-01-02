# AGENTS.md — 给所有在本仓库写代码的 Coding Agent

本文件是知行 KnowDo 安卓仓库的协作规矩。任何 agent（Grok、Claude、Manus、Replit、Claude Code 或其他）动手前必须先读完本文件、最新一版更新日志与 `docs/PITFALLS.md`（本仓习惯性错误清单），再开始工作。规矩与你的默认习惯冲突时，以本文件为准；本文件没写清、又涉及口径取舍的，停下来问，不要自行决定。

## 项目定位

- 知行 KnowDo：以王阳明「知行合一」为理念的个人任务管理中枢——Excel 式任务表＋每行计时＋过半/结束全屏检查页＋屏幕守卫＋习惯与「知」（志、原则、问题、日记、人名）系统，目标是检出「知而未行」的落差并帮用户补上。
- 技术栈：原生 Android，Java / Views（无 Kotlin、无 Compose），Gradle 8.7 + AGP 8.5.2，JDK 17，Android SDK 34。
- 包名：`com.ti.tasktimer`；源码在 `app/src/main/java/com/ti/tasktimer/`。
- 后端：Supabase（PostgreSQL + Realtime + Edge Functions），项目内只有客户端代码；云端表结构变更由发版流程统一处理，feature 提交不要自带迁移。
- 构建：`./build-gradle.sh`（产物 `app/build/outputs/apk/release/app-release.apk`，本地 debug keystore 签名）。`./build-manual.sh` 是已退役的旧流水线，不要用。
- 分层：TaskStore（数据）/ SbSync 等同步层 / TimerService（计时）/ UI。数据格式跨实现保持稳定，不要随意改字段名与形状。
- 姊妹项目：Mac 版在 github.com/gty3310/knowdo-mac，两端共用同一账号、同一份任务与同一台逻辑计时器；改数据契约前先想 Mac 端会不会被打坏。

## 按需阅读（用到才读）

| 什么时候 | 读什么 |
|---|---|
| 改界面、用户可见文字，或出设计稿（页面只用零件库，不自写样式） | `docs/UI-RULES.md` |
| 打包、发版、签收 | `docs/PACKAGING-FOR-AGENTS.md` |
| 查闪退、看 Crashlytics 崩溃日志 | `docs/CRASHLYTICS.md` |
| 立 issue、走设计先行 | `docs/AI-AGENT-HOWTO.md` |
| 改心法积木 | `docs/XINFA-BLOCKS.zh.md`（很长，只读相关节） |

**更新日志很大（约 640KB），不要整份读**。只读最新一版：`awk '/^## \[/{n++} n==2{exit} n' CHANGELOG.md`；还没发版的改动在 `changelog.d/`。

## 代码地图

路径相对 `app/src/main/java/com/ti/tasktimer/`。大文件（`MainActivity`、`ZhiPage` 约 4 千行）先 grep 再读片段；每个类头部有中文说明。

| 功能 | 主要文件 |
|---|---|
| 主界面、任务表（行页） | `MainActivity`、`TaskEditSheet`、`ActDoc`、`Subtask*` |
| 任务数据 | `TaskItem`、`TaskStore` |
| 今天页、今日安排 | `TodayPage`、`TodayScope`、`TodayPlanActivity`、`DayAvail`、`DayAccount` |
| 日历、自动排程 | `CalendarPanel`、`LocalAutoScheduler`、`AiReschedule` |
| 知页、日记、双链、照片 | `ZhiPage`、`Diary*`、`Wiki*`、`ZhiPhoto*`、`Photo*` |
| 合一页、习惯、走势 | `ZhixingPage`、`ZhixingCalc`、`Habit*`、`Weekly*`、`TrendActivity`、`ScoreDaily` |
| 晨间页 | `Morning*` |
| 聊天 | `ChatPanel`、`ChatClient`、`ChatStore`、`ChatSessions`、`BottomChatBar`、`dynui/`、云端函数 `supabase/functions/task-agent` |
| 离线意图 | `Intent*`、`*IntentEngine`、`LlamaNative`、`app/src/main/cpp/` |
| 计时、到点提醒、闹钟 | `TimerService`、`TimerState`、`AlertHelper`、`CheckActivity`、`CheckOverlay`、`TaskAlarm*`、`StartRemind*` |
| 暂停、叫回、加时 | `Pause*`、`Resume*`、`Extend*`、`MotiveGate*`、`End*` |
| 空档催促、下一个任务 | `Idle*`、`NextTaskActivity`、`FindNext*` |
| 悬浮窗、大窗 | `FloatingWindow`、`Float*`、`BigOverlay`、`*Overlay` |
| 屏幕守卫、分神处置 | `Guard*`、`*Analyzer`、`SemanticJudge`、`VerdictEngine`、`KnowDoAccessibilityService`、`Block*`、`BgPatrol*`、`Accountability*` |
| 心法与心法积木 | `Xinfa*`、`Bedtime*`、`WechatVideoWatch`、`OneVideoRules`、`engine/`（引擎）、`engine/block/`（积木） |
| 云同步 | `SbSync`、`SbTimerSync`、`SbMapper`、`Supa*`、`Sync*`、`UserStateCache` |
| 健康、睡眠 | `Health*`、`SleepRetry`、`HealthConnectBridge.kt`（唯一的 Kotlin 文件） |
| 设置、权限、模型下载 | `SettingsActivity`、`PermActivity`、`Model*` |
| 应用内更新、更新日志弹框 | `AppUpdate`、`UpdateDownloadService`、`WhatsNew`、`Changelog`（只加条目，不必通读） |
| 文案、主题 | `Strings`、`Ui` |

单测在 `app/src/test/java/com/ti/tasktimer/`。

## 提交前验证

`bash tools/verify.sh`（编译＋单测，和 CI 同一条命令；需要 JDK 17、Gradle 8.7、Android SDK 34，Gradle 不在 PATH 时用 `GRADLE=/路径/gradle`）。跑不了本地就开 PR 看 CI `Android Build Check`（改到 `app/` 或 Gradle 配置时自动跑），交付里写明「本地未跑」。

## 多 Agent 协作规矩

- 本仓库由多个外部 coding agent 协作开发（Grok、Claude、Manus、Replit 等都可能来提交），用户是最终裁决者。现行分工：
  - Claude（Claude Duet / Claude Code）：写代码、做设计与设计复查。
  - Jarvis（即 Muse）：默认打包人（合并、发版）和默认签收人。这两个角色用户定了 Muse、Claude Duet、Claude Code 都可担任，清单见 Agent Guild 仓 `docs/knowdo/release-roles-and-signoff.md`，每次派活写清谁担哪角。
  - **合并进 main 前要用户点头**。
- 动手前：先读完本文件与最新版更新日志，确认你要做的事没有和已发布版本冲突、没有重复造轮子。
- 你只做 feature 提交：提交信息用英文，前缀 `feat:` / `fix:` / `docs:`（范围可加括号，如 `feat(today): ...`）。**不升版本号、不打标签、不发布**——发版（升版、构建、校验、Gitee 分片、Drive 换版、更新信号）由打包人做。
- 给用户看得到的改动，在 `changelog.d/` 加一个小文件（`<PR 号>.fixed.md` 之类，见该目录 README），不要改 `CHANGELOG.md`。
- 不碰红线文件与口径（见下一节）。有疑问时停下来，把问题写清在提交说明或仓库 issue 里，等签收人 / 用户裁决，不要自行改口径、不要绕过去。
- 每个提交的说明里写清四件事：改了什么、为什么改、验过什么（怎么验的）、没验什么。没有验证就如实写「未验」，不要用「应该没问题」代替。
- 提交只按文件名纳入（`git add <file> ...`），**禁止 `git add -A`**；绝不提交密钥、令牌、真实数据（见隐私红线）。
- 同一时间只允许一个 agent 改同一个文件 / 页面；彼此耦合的改动排队顺序做，不要并行硬改同一区域。开始改一个大文件前，先看最近提交，确认没人在同一区域工作。
- 交付口径分三层写：我亲自验过的（附验法）／他人报告的／还没验的。开发方（包括你自己上一轮）的报告是「主张」，不是「核实」。

## 铁律：用户的设置一律跟账号走

每个用户的每一项设置，在他登录的所有设备上、换手机或重装之后，都必须一样。

- 新加任何设置，从第一版起就要跟账号同步，并且带单测。普通开关在 `SettingsCatalog` 登记，整份的在 `SettingsSync`；漏登记 `SettingsCatalogTest` 不过。
- 唯一的例外是系统本身不让带到另一台手机的东西（如系统权限）。例外必须写进清单、写明原因，并且让用户看得到。
- 进行中的状态（计时、暂缓、当天次数、下载进度）和内容（对话记录等）不算设置；不同步也要在清单里写明。
- 想让某项设置只留本机，先问用户，不要自己定。
- 同步不许整份盖整份：两边都改过的数据按「上次同步的样子」三方合并（`Merge3`），一次次累加的记录两边都算上；写云端带版本号（`updated_at` 对不上就重新拉、合好再写）。任务软件名单同样跟账号走（用户 2026-12-30 定）。

## 红线：计数与语义口径（不得改动）

以下六个文件的计算与语义口径是产品契约，任何版本都必须零 diff 或经用户亲自批准才可动；发现必须改时，先停下来问用户：

- `ZhixingCalc`：知行指数公式——习惯 ×50%＋任务完成 ×35%＋分神控制 ×15%（任务分项只算 must、排除 AI 任务与今日已 skip 的）；分神计数只认 self_checks 的 didRight=false 与 guard_events（note / overturned 不计）。
- `DayAccount`：时间账口径——主数只算 must、排除 AI 任务与今日已 skip 的；任务按 duration ×1.5 占时。
- `SelfChecks`：自检与分神记录的字段与取值（category / detail 的既有取值不得改名、不得复用）。
- `SemanticJudge`：语义判定阈值与升级口径（本地预筛分数带、云端终判优先、无合规端点就报错）；守卫留痕只许增字段，不许改既有事件的语义。
- `HabitData`：习惯数据结构与合并口径（本机优先、云端独有定义补进、logs / diary / weekTargets / morningDone 并集合并）；habit_data 是用户亲手数据，绝不按时间删除。
- `Rollover`：逻辑日界（04:00）——所有「今天」的判定都以它为准，不要在别处自算日期。

另外两条同级红线：

- 屏幕守卫隐私：截图原图从不落盘、从不上传，只留文字事件；截图只走无障碍通道。唯一例外是黄图问责邮件（仅内存打码图、仅开关开启时、仅发用户自设收件人）——不要扩大这个例外。
- 排程口径：自动排程只往现在之后排、只填空档、不动已有块；只排「属于今天」的任务（`TodayScope.schedulableOn`：今天出现的重复任务、截止 ≤ 逻辑今天的一次性任务、无截止的必做），截止在今天之后的一律不排进今天（issue #30，2026-12-27）；优先级序＝必做＞到期重要＞到期次要；休息（leisure）永不自动排程；层级永不自动变更；AI 任务不进排程、不进时间账、不滚入。

## 数据与同步规矩

- **本地先行**：所有设置与内容先存本地、进待同步队列，有网自动补传云端；绝不让一次网络失败丢掉用户输入。新功能默认按此设计。
- **字段级写入**：写云端一律字段级 PATCH，只动目标列；禁止整行覆盖。写前先读最新值再合并，写后回读验证。
- **user_state 拉取走显式列清单** `USER_STATE_COLS`（SbSync 的 `userStateUrl()`），新增列要同步加进清单；清单**排除 `app_lists`**——名单只存手机本地（`app_lists.json`），App 永不读、永不写云端 `app_lists` 列。新名单走 `app_list_request` 单槽信箱：结果放在请求对象的 `result` 字段，取件后字段级清空。
- **删除带墓碑**：任务删除用 deleted 墓碑＋按 id 合并、新者胜；云端删数据前先想本地副本会不会并集合并写回复活（app_lists 曾因此复活过）。
- **habit_data 本机优先**：合并以本机为准，云端只补本机没有的定义；不要反过来。
- 用户亲手产生、不可再生的数据（任务、日记、习惯、原则）优先级最高；可再生的派生数据（如名单）不要为它牺牲同步流量。Supabase 免费版出流量很紧：查询一律服务端过滤＋只取需要的轻字段，禁止整表 / 整行全量拉取。

## 隐私红线（开源仓库）

- 本仓库是公开仓库。密钥、令牌、联系方式、真实任务数据、用户个人信息，一律不得出现在代码、注释、提交信息与文档里。推送前自查一遍敏感信息。
- `resources_token.txt`（自更新 / 模型下载共用的 Gitee 只读令牌）与 `supabase_public_key.txt` 都是本地未跟踪的构建期文件：可以读取用于构建，绝不提交、绝不在日志或报告里回显其内容。
- service_role 密钥、部署令牌只存在于作者侧的安全存储，永不进 App、永不进仓库；App 内只允许 Supabase publishable key。
- 软件 UI 与用户可见文案里不得出现「Muse」字样（内置 AI 对外只称「AI」或作者个人的 AI 助手）；代码标识符不受此限。

## 工作方式

- 动手前先列一份认真的 task list，逐项对照着做；耦合的改动顺序做，互不干涉的才可并行。
- 「改设计」类需求：先复述你对意图的理解，列出连带影响面，给出完整方案，等用户同意后再动手，不接一句做一句。UI 类新功能先出草案给用户看。
- 改一个功能前，先 grep 全部渲染器 / 入口 / 调用点，确认所有共用实现都覆盖到，不要只改你第一眼看到的那一处。
- 交付报告分开写：亲自验过的（及验法）／开发方报告的／还没验的。没验的不要写成已完成。
