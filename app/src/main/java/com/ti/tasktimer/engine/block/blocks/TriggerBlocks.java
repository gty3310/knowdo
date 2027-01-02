package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;
import com.ti.tasktimer.engine.block.Rules;

/**
 * 触发类积木（附录「触发」）。第 1 步只登记第 2 步首批要做的定义；执行代码第 2 步再加。
 * 时刻触发只在那一刻看一次条件；时段触发在整段时间里留意（设计 4.1）。
 */
public final class TriggerBlocks {

    private TriggerBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.trigger("trigger.daily")
                .name("每天几点", "Every day at")
                .say("每天 {at}", "Every day at {at}")
                .param(Param.time("at", "时刻", "Time", "22:00"))
                .stage("B2").build());
        r.add(BlockDef.trigger("trigger.window")
                .name("每天某段时间", "Every day between")
                .say("每天 {from} 到 {to}", "Every day {from} to {to}")
                .param(Param.time("from", "从", "From", "23:00"))
                .param(Param.time("to", "到", "To", "06:00"))
                .rule(Rules.differentTimes("from", "to"))
                .stage("B2").build());
        r.add(BlockDef.trigger("trigger.every")
                .name("每隔多久", "Every")
                .say("每隔 {minutes}", "Every {minutes}")
                .param(Param.minutes("minutes", "间隔", "Interval", 30, 5, 24 * 60, 5))
                .stage("B2").build());
        r.add(BlockDef.trigger("trigger.calendar")
                .name("日历事件之前", "Before a calendar event")
                .say("日历事件开始前 {before}[，标题含「{title}」]",
                        "{before} before a calendar event[ titled \"{title}\"]")
                .param(Param.minutes("before", "提前", "Before", 10, 0, 240, 5))
                .param(Param.text("title", "标题含", "Title has", "", 0, 30))
                .permission("calendar")
                .stage("B2").build());
        r.add(BlockDef.trigger("trigger.task_due")
                .name("任务到点", "Task time is up")
                .say("{scope}到点", "{scope} time is up")
                .param(Param.choice("scope", "哪些任务", "Which tasks", "any", new String[][] {
                        {"any", "任何任务", "Any task"},
                        {"must", "必做任务", "A must-do task"}}))
                .stage("B2").build());

        // ---- 4d（11.16）：触发类只旁听，不改原来的流程 ----
        r.add(BlockDef.trigger("trigger.weekly")
                .name("每周几", "Every week on")
                .say("{days} {at}", "On {days} at {at}")
                .param(Param.weekdays("days", "星期", "Days", "7"))
                .param(Param.time("at", "时刻", "Time", "20:00"))
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.app_open")
                .name("打开某类软件", "Opening an app of a kind")
                .watchesScreen()
                .say("打开{class}", "Opening {class}")
                .param(Param.choice("class", "类别", "Kind", "normal", CondBlocks.APP_CLASSES))
                .permission("accessibility")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.first_unlock")
                .name("早上第一次解锁", "First unlock of the day")
                .say("每天 {after} 以后第一次解锁", "First unlock after {after}")
                .param(Param.time("after", "几点之后", "After", "05:00"))
                // 解锁事件只有悬浮小窗开着时才收得到（FloatService）：关着就在卡片上说「现在不起作用」
                .permission("float_window")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.task_start")
                .name("任务开始", "A task starts")
                .say("{scope}开始计时", "{scope} starts")
                .param(Param.choice("scope", "哪些任务", "Which tasks", "any", new String[][] {
                        {"any", "任何任务", "Any task"},
                        {"must", "必做任务", "A must-do task"}}))
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.wechat_feed")
                .name("进视频号或公众号", "Opening WeChat Channels or articles")
                .watchesScreen()
                .say("进微信{kind}", "Opening WeChat {kind}")
                .param(Param.choice("kind", "哪一种", "Which", "any", new String[][] {
                        {"any", "视频号或公众号", "Channels or articles"},
                        {"finder", "视频号", "Channels"},
                        {"article", "公众号文章", "articles"}}))
                .permission("accessibility")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.new_video")
                .name("换到新视频", "Next video")
                .watchesScreen()
                .say("视频号里换到下一个视频", "Moving to the next video in Channels")
                // 换没换是「一次只看一个」判出来的：它关着就判不出（11.16 旁听已判出的结果）
                .permission("one_video")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.task_extend")
                .name("要给任务加时", "Asking for more time")
                .say("点了给任务加时", "Tapping \"add time\" on a task")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.task_switch")
                .name("切换任务", "Switching tasks")
                .say("一个任务计时中开始了另一个", "Starting a task while another is running")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.pause_over")
                .name("暂停到点没回来", "Break is over")
                .say("暂停到点了还没回来", "A break runs out and I'm not back")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.idle")
                .name("手上没任务", "No task going")
                .say("手上没任务 {minutes} 以上", "No task for {minutes} or more")
                .param(Param.minutes("minutes", "空档多久", "Idle for", 15, 5, 240, 5))
                // 空档时长是空档催促算的：它关着（或温和档）就不知道空了多久
                .permission("idle_nag")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.drift")
                .name("被判分神", "Marked as drifting")
                .watchesScreen()
                .say("被判分神", "Marked as drifting")
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.grace_end")
                .name("宽限到期", "Grace period ends")
                .watchesScreen()
                .say("分神宽限到期（{acted}）", "A drift grace period ends ({acted})")
                .param(Param.choice("acted", "哪种", "Which", "any", new String[][] {
                        {"any", "不管人还在不在那个软件上", "whether or not I'm still on that app"},
                        {"stayed", "人还在那个软件上", "I'm still on that app"}}))
                .since(186).stage("B4").build());
        r.add(BlockDef.trigger("trigger.streak")
                .name("连续几天", "Days in a row")
                .say("习惯「{habit}」连续 {days} 天达标（{at} 看）",
                        "The habit \"{habit}\" is met {days} days in a row (checked at {at})")
                .param(Param.text("habit", "习惯名", "Habit name", "早起", 1, 20))
                .param(Param.integer("days", "几天", "Days", 3, 2, 100))
                .param(Param.time("at", "几点看", "Checked at", "09:00"))
                .since(186).stage("B5").build());
        r.add(BlockDef.trigger("trigger.var_changed")
                .name("某个数字变了", "A number changes")
                .say("别的心法把「{name}」{how} {value}", "Another rule brings \"{name}\" {how} {value}")
                .param(Param.var("name", "名字", "Name", "次数"))
                .param(Param.choice("how", "怎么算", "How", "up", new String[][] {
                        {"up", "加到", "up to"},
                        {"down", "降到", "down to"}}))
                .param(Param.integer("value", "多少", "Value", 5, 0, 100000))
                .since(186).stage("B5").build());
        r.add(BlockDef.trigger("trigger.notification")
                .name("收到某个通知", "A notification arrives")
                .say("收到「{app}」的通知", "A notification from \"{app}\"")
                .param(Param.text("app", "软件名", "App name", "微信", 1, 30))
                .permission("notify_read")
                .since(186).stage("B7").build());
        r.add(BlockDef.trigger("trigger.manual")
                .name("我点一下", "When I tap")
                .say("在心法列表上点「现在跑一次」", "When I tap \"Run now\" in the list")
                .since(186).stage("B4").build());
    }
}
