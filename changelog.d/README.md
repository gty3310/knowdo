# 待发版的改动记录

每个改动写一个小文件放在这里，发版时 [towncrier](https://towncrier.readthedocs.io/) 把它们汇编进 `CHANGELOG.md` 并删掉小文件。**不要手改 `CHANGELOG.md`**。

## 写代码的人

文件名 `<PR 号>.<类型>.md`；还没有 PR 号就用 `+<英文短名>.<类型>.md`。内容是给用户看的一两句中文，不带 `- ` 和标题。

类型：`added` 新增 ／ `changed` 改进 ／ `fixed` 修复 ／ `removed` 移除 ／ `note` 说明 ／ `why` 为什么改 ／ `try` 怎么试 ／ `summary` 本版一句话（可不写）

例：`changelog.d/42.fixed.md` 内容 `到点提醒不再弹两次`

同一个 PR 同一类型要写第二条：`42.fixed.1.md`。

## 打包人

用 `tools/release/release_all.sh` 发版（见 `docs/PACKAGING-FOR-AGENTS.md`），它会自动做下面三步。手工发版才需要照做。

需要先装一次 towncrier（`pip install towncrier`）。R 提交之后、写 D 提交时：

1. 新建 `changelog.d/+release.release.md`，一行：`` `<R 短号>`（本版 APK 的构建提交，应用内版本行短号与之一致）· [v<上版>...v<本版> 比较](https://github.com/gty3310/knowdo/compare/v<上版>...v<本版>) ``
2. 看一眼草稿：`towncrier build --draft --version X.Y.Z --date "YYYY-MM-DD（versionCode N）"`
3. 汇编：`towncrier build --version X.Y.Z --date "YYYY-MM-DD（versionCode N）" --yes`

合进 main 的 PR 如果漏写了记录，汇编前补上。
