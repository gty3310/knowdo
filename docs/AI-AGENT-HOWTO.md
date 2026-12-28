# 给其他 AI 的操作教程：如何给知行 KnowDo 上传任务、如何打包发版

> 本教程由助理 Muse 编写，供接手知行开发的 AI（Claude / Gemini / Grok 等）照着做。
> 仓库：github.com/gty3310/knowdo（安卓 App，包名 com.ti.tasktimer）。
> 动手前必读：仓内 `AGENTS.md`（协作规矩与红线）、`docs/PITFALLS.md`（习惯性错误清单）、最新一版更新日志（读法见 AGENTS.md）。本教程与 AGENTS.md 冲突时以 AGENTS.md 为准。

---

## 第一部分：如何上传任务（立 GitHub Issue）

### 1. 一个任务一个 issue

- 一件事一个 issue，不要把多个不相干的改动塞进一个 issue。
- 标题用英文前缀＋中文简述：新功能 `feat(范围): …`、修 bug `fix(范围): …`、纯文档 `docs: …`。例：`fix(today): 未来任务三度漏进「今天」——排程候选收紧＋行页归类重做`。

### 2. 正文结构（六节，缺一不可）

1. **作者声明**（若正文是 AI 代拟、经用户账号发出，必须写这一行）：「本 issue 正文由助理拟稿、经用户账号发出」——不要让读者误以为是用户亲笔。
2. **背景与现象**：用户遇到了什么、截图/数据证据、发生时间。用户原话尽量原样引用（语音转写有错字时标注大意）。
3. **已查实的根因/现状**：只写查证过的，引用代码必须给 `文件:行号`。没查清的写进「待查清」一节，不许把推测写成结论。
4. **用户口径**：用户亲口定下的规则逐条列明；用户没定的列为「未定项」，并给出你的推荐默认值和理由，等拍板或在设计稿里论证。
5. **修复/实现要求**：要系统性修复、不许打补丁止血；列连带面（共用同一函数的其他入口都要 grep 覆盖）；注明红线（见第三节）。
6. **验收标准**：可逐条照着验的行为标准，写清「在什么条件下、做什么操作、应看到什么」。

### 3. 红线（任何任务都适用）

- 红线六文件零 diff，非经用户亲自批准不得改：`ZhixingCalc`、`DayAccount`、`SelfChecks`、`SemanticJudge`、`HabitData`、`Rollover`（知行指数、时间账、自检字段、语义阈值、习惯合并口径、逻辑日界都是产品契约）。
- 所有「今天」的判定以 Rollover 逻辑日（04:00 日界）为准，不许自算自然日。
- 隐私：仓库公开——密钥、令牌、联系方式、真实任务数据一律不许进代码、注释、提交信息与 issue 正文。
- 云端写入一律字段级 PATCH、只动目标列；发现/筛选阶段用服务端过滤＋轻字段，禁止整表全量拉取（Supabase 免费版出流量很紧）。

### 4. 提交 issue 的命令

```bash
gh issue create --repo gty3310/knowdo --title "fix(today): 标题" --body-file <正文文件>
```

正文先写成文件再用 `--body-file` 提交，不要在命令行里拼长字符串。

### 5. 设计先行（复杂任务必走）

稍微复杂、动到逻辑、或一个改动牵动其他功能的任务，**先出设计稿再写代码**：

```bash
# Claude 出设计（走 Pro 订阅池，攒批少触发）
gh workflow run claude-design.yml --repo gty3310/knowdo -f issues="30"
# Gemini 出设计（额度只能经 Action 消耗）
gh workflow run gemini-design.yml --repo gty3310/knowdo -f issues="30"
```

- `issues` 填 issue 编号，多个空格分隔；设计稿自动回帖到第一个 issue、其余留指针。
- 设计稿回来后由发版负责人复核（对照代码现状、PITFALLS、红线），通过了才写代码。
- 特别小的修改可以跳过设计、直接做，但要在提交说明里写清为什么小。
- 难题 bug 的升级顺序：先 Gemini 旗舰，还解决不了再用 Claude Opus（经上面的 claude-design 工作流）。

### 6. 写代码的规矩

- 在隔离 worktree 里开发，不要直接在主工作区改：`git worktree add ../task-timer-<slug> -b feat/<slug> main`。
- 提交只按文件名纳入：`git add <file1> <file2>`，**禁止 `git add -A`**；提交信息英文前缀 `feat:` / `fix:` / `docs:`。
- **不升版本号、不打标签、不发布**——发版由统一流水线做（第二部分）。你只交 feature/fix 提交。
- 每个提交说明写清四件事：改了什么、为什么改、验过什么（怎么验的）、没验什么。没验就如实写「未验」。
- 修 bug：改完必须在 Android 模拟器里实际装上跑一遍验证（能先复现原 bug 更好）；跑不起来就在交付报告里如实标注「未实跑」，不许拿代码推理冒充验证。
- UI 文案：精简、不用句号收尾、集中写进 `Strings.java`（中英两套）；风格东方极简（米白 #F7F3EC、墨青黑 #1F2F2A、朱砂红 #D94B3A 唯一点缀）。

---

## 第二部分：如何打包发版（Release 流水线）

发版工具目录：`~/workspace/knowdo-release/`（发版机上）。核心脚本：`build_verify.sh`、`verify_apk.sh`、`gitee_publish.py`、`signal_release.py`、`release_lib.py`。在其他机器执行发版前，先取得这个目录与仓内 `resources_token.txt`（构建期令牌文件，gitignore，绝不提交、不回显内容）。

### 版本号规则

- 语义化版本：新功能升中位（2.29.0 → 2.30.0），纯修 bug 升末位（2.29.0 → 2.29.1）；versionCode 每版 +1。
- 每个主要 feature 单独一个版本，不攒大版。

### 流水线（按顺序，一步不落）

1. **合入 main**：feature 分支复核通过后 fast-forward 合入 main（合前亲自查全量 diff 对照 issue 要求与红线六文件零 diff）。
2. **R 提交（Release）**：改版本号（`app/build.gradle` 的 versionName/versionCode）＋ `Changelog.java` 本版条目（改了什么＋怎么试＋为什么改，与 `changelog.d/` 里的记录同源），单独提交。
3. **构建**：
   ```bash
   cd <仓库> && ./build-gradle.sh   # Gradle 8.7 + JDK 17，必须 --no-daemon（脚本已处理）
   ```
   工具链路径（发版机）：Gradle 在 `~/workspace/tools/gradle-8.7/bin/gradle`、JDK17 在 `~/workspace/tools/jdk17`、`GRADLE_USER_HOME=~/workspace/tools/gradle-home`。
4. **跑单测**：全量单测须全过（编译产物＋JUnitCore 直跑，org.json 的 jar 排在 android.jar 前）。
5. **验包**：
   ```bash
   ~/workspace/knowdo-release/verify_apk.sh <apk路径> <期望提交短hash> <versionName> <versionCode>
   ```
   校验包内版本号、签名指纹、更新令牌（令牌缺失或不对直接 FAIL，禁止发布）。
6. **D 提交（Docs）**：用 towncrier 把 `changelog.d/` 汇编进 `CHANGELOG.md`（命令见 `changelog.d/README.md`）＋ README 更新为最新版全文，单独提交。
7. **打标签**：`git tag v<versionName>` 指向发布提交，推送 main 与 tag。
8. **Drive 换版**：把 APK 上传到 Google Drive 固定文件（fileId `1QSowWzwI1tRZLhPYtpwqA2GPpknPDCUc`，同 id 换版不换链接），上传后**回读校验**大小与 md5 与本地包一致。
9. **Gitee 发布**：
   ```bash
   python3 ~/workspace/knowdo-release/gitee_publish.py <versionName> <versionCode> <apk路径> <更新说明>
   ```
   脚本建 release 并分片上传（可断点续跑），完成后回读 `update.json` 确认指向新版；Gitee 只保留最近 6 个版本，旧版附件清理后逐个回读确认。注意 Gitee API 会失真，update.json 必须以仓库 commit 佐证。
10. **写测试清单**：往 Supabase `test_plans` 表按 version_code 写本版真机测试条目（App 内按 version_code 读取），写完回读确认条数。
11. **发更新信号**（必须在第 9 步 update.json 切换并回读之后）：
    ```bash
    python3 ~/workspace/knowdo-release/signal_release.py <versionCode> <versionName>
    ```
    信号写 Supabase `user_state.app_release`，App 靠它提示更新；执行后回读确认终值。
12. **回帖收口**：到对应 issue 回帖发版通知（版本号、versionCode、包大小、md5、本版内容、真机试法），issue 保持 OPEN 等用户真机验收，不要自行关闭（验收通过后才关）。

### 发版纪律

- 代码写完不算交付，**发版推完才算**；中间不许留空档过夜。
- 四通道（GitHub main/tag、Drive、Gitee、Supabase 信号＋测试清单）逐个回读核对，任何一个没对上都不许报「已发布」。
- 交付报告分三层写：我亲自验过的（附验法）／开发方报告的／还没验的（如真机未验、模拟器未跑），不许混在一起含糊带过。
- Supabase 若报 402（egress 超限）：信号与测试清单写不进去时，如实记录为「待补」，解除后第一时间补办并回读，不要假装发版完整。
- 取 Supabase PAT 等密钥：只从部署文档按段落原文逐字提取（脚本 `~/workspace/knowdo-release/get_pat_safe.py`），不许正则拼接，密钥不进日志、不进仓库、用后删临时文件。

---

## 附：当前待办任务包（2026-12-27）

| 编号 | 任务 | 状态 |
|---|---|---|
| #30 | 未来任务漏进「今天」：排程候选收紧＋行页归类重做＋存量清理＋计数口径 | 排程止血＋存量清理＋旧的已完成任务移出今天组已在分支 `claude/project-thread-ugfe9t` 的 PR 里（2026-12-27）；「逾期」行与页头三数新口径仍待用户拍板 |
| #31 | 日期快捷钮「明天/下周一」双标红、点下周一不变 | 已在同一 PR 修（三处同口径函数收成 TodayScope.deadlineShortcuts） |
| #32 | 「每日自读」全文同步全链路核查 | 根因：重装后旧补丁被当新补丁再应用、盖掉云端新文；防重犯已在同一 PR，丢失的新文要用户重新贴一次 |

三件的相对顺序：#31 最小、先落；#30 等设计稿；#32 先确认后查。三件可同版或分版发，由发版负责人排。
