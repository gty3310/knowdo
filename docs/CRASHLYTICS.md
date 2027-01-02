# Firebase Crashlytics 崩溃查看与排错指南（给所有 Coding Agent）

知行 Android 已接入 **Firebase Crashlytics（含 NDK 原生崩溃）**，并停用了旧版经 Supabase `user_state.reschedule_request` 上传崩溃的链路（零 Supabase 流量）。

> 隐私说明：本仓库是公开仓，**不包含**项目 ID、App ID、控制台链接或凭据。具体的项目坐标与账号接入方式见私有仓库 `agent-guild` 的 `docs/knowdo/crashlytics-access.md`。

## 1. 客户端采集范围与隐私边界

- **默认范围**：所有用户默认开启（无需打开「测试者模式」）。
- **捕获类型**：
  - Java/Kotlin 未捕获崩溃（Fatal）
  - C/C++ Native 闪退（`firebase-crashlytics-ndk`，覆盖 `libknowdo_llama.so`、ONNX Runtime、ML Kit）
  - ANR（应用无响应）
  - 非致命内部错误（`ErrorReporter.report` 转发的报错按真实调用点聚合；无障碍服务 `KnowDoAccessibilityService` 兜底异常保留完整堆栈）
- **附带上下文**：
  - 面包屑：`CrashReporter.crumb(...)` 记录的关键生命周期/守卫/心法事件
  - 自定义字段：`git_short`（构建短提交号）、`version_name`、`current_page`（当前 Activity 类名）、`diag_mode`（是否开启测试者模式）
- **隐私红线**：绝不传任务标题、日记、聊天原文、截图或用户邮箱/账号 ID；所有文本消息先经 `SemanticJudge.minimize` 脱敏截断。
- **验证入口**：在 App 设置里打开「测试者模式」后，下方会出现「测试崩溃上报」行，确认后触发一次可控闪退；重开软件后几分钟内即可在控制台看到记录。

## 2. Coding Agent 查看崩溃数据的三种方式

具体的 `FIREBASE_PROJECT_NUMBER`、`FIREBASE_APP_ID` 与凭据获取方式，先去私有仓 `agent-guild` 查 `docs/knowdo/crashlytics-access.md`。

### 方式 A：官方 Firebase MCP Server（推荐给 Claude Code / 支持 MCP 的 Agent）

Firebase 官方 `firebase-tools` 内置 MCP Server，提供以下 Crashlytics 工具：

- `crashlytics_get_report`：拉取按问题聚合的崩溃/ANR/非致命排行
- `crashlytics_get_issue`：查单个问题的详情与受影响版本/设备
- `crashlytics_list_events` / `crashlytics_batch_get_events`：拉取具体样本事件的完整堆栈、面包屑与自定义字段
- `crashlytics_list_notes`：查看问题备注

配好 Firebase MCP 并登录有 `Firebase Crashlytics Viewer` 权限的账号后，直接按问题 ID 或包名查询即可。

### 方式 B：用本仓只读脚本调 Crashlytics REST API（零额外依赖，任意 Agent 通用）

本仓提供 [`tools/crashlytics_fetch.py`](../tools/crashlytics_fetch.py)，调用官方 `firebasecrashlytics.googleapis.com/v1alpha` 接口（只读，不修改任何线上状态）：

```bash
# 需先设置项目号与 App ID（值见 agent-guild 文档）
export FIREBASE_PROJECT_NUMBER="<项目号>"
export FIREBASE_APP_ID="<Android App ID>"

# 凭据任选其一：
# 1) 已登录 gcloud：脚本自动调 gcloud auth print-access-token
# 2) 已获取 OAuth token：export FIREBASE_ACCESS_TOKEN="..."
# 3) 只读 Service Account JSON（需装 google-auth）：export GOOGLE_APPLICATION_CREDENTIALS="/path/to/sa.json"

# 列出最近崩溃问题排行
python3 tools/crashlytics_fetch.py top --limit 10

# 查看某个问题最近 5 条事件（含完整堆栈、面包屑、git_short 等自定义键）
python3 tools/crashlytics_fetch.py events --issue "<ISSUE_ID>" --limit 5
```

> 注：如果接口返回 `403` 且提示 `Firebase Crashlytics API has not been used in project ...`，需先在对应 GCP/Firebase 项目启用 `firebasecrashlytics.googleapis.com`（免费只读接口；Starter Tier 项目需先升级或改走方式 C）。

### 方式 C：网页控制台 / Android Studio

- 直接在 Firebase 控制台 → **Crashlytics** 查看实时仪表盘（控制台直达链接见 `agent-guild`）。
- 本地开发也可在 Android Studio 的 **App Quality Insights** 面板直接拉取堆栈并跳转源码行。

## 3. 构建与发版注意事项

- `app/google-services.json` 已加入 `.gitignore`，**永不提交到本仓库**。
- `app/build.gradle` 仅在检测到本地存在 `app/google-services.json` 时启用 Google Services 与 Crashlytics Gradle 插件：
  - 缺失时（如 GitHub Actions CI 或无凭据本地试编）：编译与单测照常通过，运行时 `CrashReporter` 自动降级为安全空操作。
  - 正式发版时：必须把 `google-services.json` 放到 `app/google-services.json`，并在 `tools/release/verify_apk.sh` 输出中核对 `CRASHLYTICS_CONFIG=PRESENT`。
