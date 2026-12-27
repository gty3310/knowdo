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
    }
}
