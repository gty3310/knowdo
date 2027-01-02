# 打包发版说明（给 Agent 读）

> 本文件是给编程 Agent（Muse / Claude / Claude Duet / Claude Code / Grok 等）看的知行 KnowDo 打包发版全流程。照着做完，一个 Agent 就能独立把一版发出去。
> 配套阅读：仓内 `AGENTS.md`（协作规矩与红线，高于本文件）、`docs/AI-AGENT-HOWTO.md`（如何立 issue 与设计先行）、Agent Guild 仓 `docs/knowdo/release-roles-and-signoff.md`（打包人与签收人的角色分工）。
> 发版脚本已随仓附在 `tools/release/`（见第 4 节脚本表）；脚本内写的是发版机（Jarvis 的 VM）的路径，在别的机器上跑先按第 1 节把路径对齐。

---

## 一键发版（优先用这个）

```bash
git pull   # 先拿到最新脚本
KNOWDO_TOKEN_DOC_ID=<部署文档ID> tools/release/release_all.sh --version X.Y.Z --code N \
    --notes notes.json --testplans testplans.json
```

- 第 3 节的步骤它全做（签收除外）。过程日志写进 `~/workspace/knowdo-release/logs/`，屏幕只出一张结果单（不超过 15 行）。
- **打包前要备好**：本版的 `changelog.d/` 记录已合进 main；两个输入文件照 `tools/release/examples/` 写（通常由写代码的一方备好交给打包人）；发版机装过 `towncrier`。
- 想先试：加 `--dry-run`，只做自检、本地提交、构建、单测、验包，不推任何通道。
- 失败：结果单写明第几步和原因。修好后**原样重跑**就从那步续跑，发完的版本重跑什么都不做。main 被别人推进过导致推送被拒，加 `--restart`。
- Drive 换版（第 5 步）的上传命令还没在发版机上跑过。失败时按平时的办法把结果单里的那个包换进固定文件，再原样重跑，回读一致就过。
- 其他参数：`--comment-on 42,44`（发版后回帖）、`--allow-redline Rollover`（只在用户亲自批准改过红线文件时）、`--no-prune`（不清理 Gitee 旧版）、`--date`。

下面各节是它做的事的说明，手工发版或排错时看。

## 0. 发版的构成

一版发布 = 四个通道全部落地并逐个回读核对，缺一不可：

1. **GitHub**：main 合入＋R/D 两段提交＋版本 tag。
2. **Google Drive**：APK 换进固定文件（同 fileId 换版、链接不变），回读大小/md5。
3. **Gitee**：建 release、分片上传 APK、切换 update.json，回读确认；只保留最近 6 版。
4. **Supabase**：写 test_plans 测试清单＋发 app_release 更新信号，均回读确认。

代码写完不算交付，**四通道推完才算**。交付报告分三层写：我亲自验过的（附验法）／开发方报告的／还没验的（真机、模拟器未跑要如实写）。

## 1. 环境与前置

- 仓库：`gty3310/knowdo`，包名 `com.ti.tasktimer`，工程根目录即仓库根。
- 工具链（发版机路径，其它机器自行对齐到等价版本）：
  - JDK 17：`~/workspace/tools/jdk17`
  - Gradle 8.7：`~/workspace/tools/gradle-8.7/bin/gradle`，`GRADLE_USER_HOME=~/workspace/tools/gradle-home`，构建必须 `--no-daemon`（仓内 `build-gradle.sh` 已处理）
  - Android SDK build-tools 34.0.0（aapt2 在 `~/workspace/tools/android-sdk/build-tools/34.0.0/aapt2`，verify 脚本用）
- 构建期文件（在仓库根或 `app/`，gitignore，**绝不提交、绝不在日志/报告里回显内容**）：
  - `resources_token.txt`：自更新/模型下载共用的 Gitee 只读令牌（32 字符）。缺它构建出的包过不了验包硬检查。
  - `supabase_public_key.txt`：App 用的 Supabase publishable key。
  - `app/google-services.json`：Firebase Crashlytics 配置文件（位置见私有仓 `agent-guild` 的 `docs/knowdo/crashlytics-access.md`）。缺它构建照常通过，但运行时 Crashlytics 不生效；正式发版前放到 `app/google-services.json`，并在 `verify_apk.sh` 输出确认 `CRASHLYTICS_CONFIG=PRESENT`。
- 云端凭据：Supabase PAT 只从部署文档「知行部署-token」按段落原文逐字提取（见 `tools/release/signal_release.py` 的 get_pat 思路与发版机脚本 `get_pat_safe.py`）；部署文档 ID 由发版负责人带外提供（环境变量 `KNOWDO_TOKEN_DOC_ID`），不入库。密钥不进日志、不进仓库、用后删临时文件。

## 2. 版本号

- 语义化：新功能升中位（2.29.0 → 2.30.0），纯修 bug 升末位（2.29.0 → 2.29.1）；versionCode 每版 +1。
- 每个主要 feature 单独一个版本，不攒大版。
- feature/fix 提交**不升版本号、不打标签**；升版只在发版流程的 R 提交里做。

## 3. 流水线（按顺序执行）

以下以 versionName=X.Y.Z、versionCode=N 为例。

1. **合入 main**：feature 分支经复核（diff 对照 issue 要求、红线六文件零 diff）后 fast-forward 合入 main 并推送。
2. **R 提交（Release）**：改 `app/build.gradle` 的 versionName/versionCode；`Changelog.java` 加本版条目（改了什么＋怎么试＋为什么改，与 `changelog.d/` 里的记录同源）。单独提交，信息如 `release: vX.Y.Z`。
3. **构建＋验包**（一条龙脚本）：
   ```bash
   tools/release/build_verify.sh <R提交hash> <versionName> <versionCode>
   ```
   它会切到该提交构建、把 APK 存到发版目录、输出 badging/大小/md5/dex 短 hash 命中。构建失败看脚本打印的日志尾巴。
   或手动：`./build-gradle.sh` 后跑 `tools/release/verify_apk.sh <apk> <提交短hash> <versionName> <versionCode>`，必须输出 `VERIFY=PASS`。其中更新令牌硬检查（check_update_token.py）不过 = 禁止发布。
4. **跑单测**：全量单测须全过（发版机跑法：编译产物＋JUnitCore 直跑，org.json 的 jar 排在 android.jar 前）。
5. **D 提交（Docs）**：用 towncrier 把 `changelog.d/` 汇编进 `CHANGELOG.md`（三步命令见 `changelog.d/README.md`「打包人」一节，不要手写）；README 只保留最近 3 版全文、本版在最前。单独提交。
6. **打标签**：`git tag vX.Y.Z` 指向 **R 提交**（APK 的构建提交，沿既往惯例），推送 main 与 tag，`git ls-remote` 回读核对。
7. **Drive 换版**：APK 上传到固定 fileId `1QSowWzwI1tRZLhPYtpwqA2GPpknPDCUc`（同 id 换版不换链接，App 与用户都用这个链接）；上传后回读文件大小与 md5，必须与本地包一致。
8. **Gitee 发布**：
   ```bash
   python3 tools/release/gitee_publish.py <versionName> <versionCode> <apk路径> <更新说明>
   ```
   脚本建 release＋分片上传（可断点续跑，断了重跑同一条命令即可）。完成后**回读 update.json** 确认指向新版（Gitee API 会失真，update.json 以仓库 commit 佐证）；清理旧版只保留最近 6 版，逐个 release 回读确认删净。
9. **写测试清单**：往 Supabase `test_plans` 表按 version_code 写本版真机测试条目（每条一句可照着点的试法），每条带 `"ver":"X.Y.Z"`（本版版本名，App 里翻以前版本时显示）；写完回读确认条数。App 按 `version_code <= 本版` 读取。
10. **发更新信号**（必须在第 8 步 update.json 切换并回读**之后**）：
    ```bash
    KNOWDO_TOKEN_DOC_ID=<部署文档ID> python3 tools/release/signal_release.py <versionCode> <versionName>
    ```
    执行后回读 `app_release` 终值（id=1 的行）确认等于本版。
11. **回帖收口**：到对应 issue 回帖发版通知（版本号、versionCode、包大小、md5、本版内容、真机试法）；issue 保持 OPEN 等用户真机验收，不要自行关闭。
12. **签收**：按 Agent Guild 的签收清单由签收人复核（角色分工见 Guild 文档）；签收通过才算这一版真正收口。

## 4. 脚本表（tools/release/）

| 脚本 | 用途 | 用法 |
|---|---|---|
| `release_all.sh`（`release_all.py`） | 一键发版总控 | 见上面「一键发版」 |
| `build_verify.sh` | 切提交→构建→存包→验包一条龙 | `build_verify.sh <commit> <vn> <vc>` |
| `verify_apk.sh` | 验包：badging、大小、md5、dex 内提交短 hash、更新令牌硬检查 | `verify_apk.sh <apk> <expected_short> <vn> <vc>` |
| `check_update_token.py` | 被 verify_apk.sh 调用：查包内是否带更新令牌 | 一般不单独跑 |
| `gitee_publish.py` | Gitee 建 release＋分片上传＋写 update.json（可断点续跑） | `gitee_publish.py <vn> <vc> <apk> <notes>` |
| `signal_release.py` | 写 Supabase app_release 更新信号并回读 | `signal_release.py <vc> <vn>`（需环境变量 KNOWDO_TOKEN_DOC_ID） |
| `release_lib.py` | 发版共用库（R/D 提交内容生成等辅助） | 被发版流程按需 import |

注：脚本里写死的 `~/workspace/...` 是发版机路径；在其他机器执行前，先把路径改成本机等价位置（或在发版机上执行）。`release_lib.py` 内含历史版本的更新日志模板文本，属正常内容、无密钥。

## 5. 红线与纪律（发版时同样适用）

- 红线六文件零 diff：`ZhixingCalc` / `DayAccount` / `SelfChecks` / `SemanticJudge` / `HabitData` / `Rollover`。发版复核时对 main 全量 diff 再查一遍。
- 提交只按文件名 `git add <file> ...`，禁止 `git add -A`；推送前扫一遍敏感信息（密钥、令牌、联系方式、真实数据）。
- 修 bug 的版本必须在 Android 模拟器里实际装上跑一遍验证；跑不起来在报告里如实标注「未实跑」，不许拿代码推理冒充验证。普通功能版走代码/diff 复核＋编译与包身份校验＋四通道回读。
- Supabase 报 402（egress 超限）时：第 9、10 步写不进去，如实记为「待补」并在 issue/报告中列明，解除后第一时间补办＋回读；不许假装发版完整。
- 中间不留空档：开始发版就一口气推完四通道，不要「代码已合、明天再发」。

## 6. 发版规矩

- 每个主要 feature 单独一个版本，不攒大版。
- 每版必备：`CHANGELOG.md` 条目（由 towncrier 生成：标题带 ISO 日期与 versionCode，按 新增／改进／修复／移除 分类，记发布提交短 hash 与 compare 链接）＋ README 只保留最近 3 版全文＋标注标签。
- App 内更新日志弹框：新版首次打开弹出，含改了什么、试用路径、为什么改；设置 / 帮助里留常设入口。
- 构建前跑 `verify_apk.sh`（在发版工具目录 `~/workspace/knowdo-release/`），其中更新令牌硬检查不通过禁止发布。
- 修 bug 的版本必须在 Android 模拟器里实际装上跑一遍验证（能先复现原 bug 更好）；模拟器跑不起来时，在交付报告里如实标注「未实跑」，不许拿代码推理冒充验证。普通功能版走代码 / diff 复核＋编译与包身份校验＋四通道回读。
