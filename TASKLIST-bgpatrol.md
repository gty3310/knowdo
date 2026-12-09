# TASKLIST — 后台分神巡查（feat/bgpatrol）

用户定案 2026-12-06 19:51。只做 F 提交，不升版本号、不打标签。

## 定案口径（不许改）
- [ ] 1. 后台常驻：AlarmManager 半小时一轮；没任务在跑/守卫没开不巡查；23:00–06:00 不弹
- [ ] 2. 判定：本地确定性统计——近半小时主线占比 <50%，或近半小时被判分神落段 ≥2 次，任一触发（样本不足不触发）
- [ ] 3. 弹窗：99% 悬浮大窗走 BigOverlay/PRI，不做真全屏 Activity
- [ ] 4. 弹窗的话由 AI 自己说：上下文＝近半小时/近1小时/今日小结＋当前任务＋心法正文，走 chat-proxy 快线生成 1–3 句；失败/没网兜底固定句「不要分神了，你应该把主要的精力都花在修身上」
- [ ] 5. 冷却：弹过一次后 ≥60 分钟不再弹，落盘、重启不失效
- [ ] 6. 出口：「我在做正事」（申诉/放行口径）＋「知道了」；出现与处置记入既有事件账（GuardEvents 备注＋SelfChecks drift）
- [ ] 7. 心法「分神提醒」(id=distract) 改真触发：trigger 说明换巡查口径；新增 on_<id> 开关（默认开），关了不弹；正文以用户现行值为准传 AI
- [ ] 8. 聊天注入：ChatPanel.buildSystemPrompt 加活动小结段（近半小时/近1小时/今日较早）；ActivityStream 加小时浓缩层（本地文件、零模型调用、04:00 逻辑日界清零、全天 ≤约800 字硬顶、超限从最旧粗化）
- [ ] 9. 隐私：不存原图、不存整屏文字、活动数据只存本地不上云（小时小结同理）
- [ ] 10. 构建 ./build-gradle.sh 通过；报告分清代码实证／构建通过／未实跑

## 实现落点
- ActivityStream：offSegCount、sampledMs、condenseExpired（小时桶 activity_day.json）、renderForChat
- Xinfa：distract trigger 文案、isOn/setOn（on_<id>）；XinfaActivity：distract 条目加启用开关
- BigOverlay：KEY_PATROL/PRI_PATROL、requestPatrol/dismissPatrol
- 新文件：PatrolOverlay（大窗内容）、BgPatrol（排期＋巡查＋AI 生成）、BgPatrolReceiver
- ChatPanel：buildSystemPrompt 尾部注入 renderForChat
- BootReceiver＋FloatService：BgPatrol.ensureScheduled 挂接；AndroidManifest 注册 receiver

## 红线自查
- 不动 ZhixingCalc/DayAccount/SelfChecks/SemanticJudge/HabitData/Rollover 六文件（SelfChecks 只调既有 begin/answer、context=drift 既有取值）
- 提交只按文件名 add，禁 git add -A；UI 文案不用句号收尾；不提交 resources_token.txt
