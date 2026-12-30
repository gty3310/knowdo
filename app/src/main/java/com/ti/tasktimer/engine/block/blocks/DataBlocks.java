package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;
import com.ti.tasktimer.engine.block.Param;

/**
 * 读数据类积木（附录「读数据」，4d 起）。只读不写；每块都有「有没有记录」这个是非产出：
 * 读不到数据和读到 0 是两回事，没数据时不许当成 0（11.16）。
 */
public final class DataBlocks {

    private DataBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.action("data.vars", BlockDef.Category.READ)
                .name("读心法的记录", "Read this rule's number")
                .say("读「{name}」（{day}）", "Read \"{name}\" ({day})")
                .param(Param.var("name", "名字", "Name", "次数"))
                .param(Param.choice("day", "哪天", "Which day", "now", new String[][] {
                        {"now", "现在的", "now"},
                        {"yesterday", "昨天最后的", "end of yesterday"}}))
                .output(Output.bool("has", "有记录", "has a record"))
                .output(Output.number("value", "读到的数", "value"))
                .since(186).stage("B4").build());

        r.add(BlockDef.action("data.habit", BlockDef.Category.READ)
                .name("读习惯记录", "Read a habit")
                .say("读习惯「{habit}」{day}的记录", "Read the habit \"{habit}\" for {day}")
                .param(Param.text("habit", "习惯名", "Habit name", "早起", 1, 20))
                .param(day())
                .output(Output.bool("has", "有记录", "has a record"))
                .output(Output.number("value", "记的数", "logged value"))
                .output(Output.bool("done", "达标", "met the goal"))
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.tasks", BlockDef.Category.READ)
                .name("读今天的任务", "Read today's tasks")
                .say("读今天还剩的任务", "Read what's left of today's tasks")
                .output(Output.bool("has", "还有没做完的", "has unfinished tasks"))
                .output(Output.number("must_min", "必做还剩多少分钟", "must-do minutes left"))
                .output(Output.number("due", "到期没做的件数", "overdue tasks"))
                .output(Output.number("free", "今天还空多少分钟", "free minutes today"))
                .output(Output.bool("running", "正在计时", "a timer is running"))
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.diary", BlockDef.Category.READ)
                .name("读日记", "Read the diary")
                .say("读{day}的日记", "Read the diary for {day}")
                .param(day())
                .output(Output.bool("has", "有记录", "has an entry"))
                .output(Output.number("chars", "多少字", "length"))
                .output(Output.text("text", "日记", "entry"))
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.score", BlockDef.Category.READ)
                .name("读知行指数", "Read the KnowDo score")
                .say("读{day}的知行指数", "Read the KnowDo score for {day}")
                .param(day())
                .output(Output.bool("has", "有记录", "has a record"))
                .output(Output.number("value", "知行指数", "score"))
                .output(Output.number("drift", "分神分", "drift part"))
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.usage", BlockDef.Category.READ)
                .name("读使用记录", "Read app use")
                .say("读最近 {window} 用{class}多久", "Read time on {class} in the last {window}")
                .param(Param.choice("class", "类别", "Kind", "normal", CondBlocks.APP_CLASSES))
                // 只读屏幕守卫已有的采样，最多看 3 小时（ActivityStream 只留这么久）
                .param(Param.minutes("window", "最近多久", "In the last", 60, 10, 180, 10))
                .output(Output.bool("has", "有记录", "has a record"))
                .output(Output.number("minutes", "用了多少分钟", "minutes used"))
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.sleep", BlockDef.Category.READ)
                .name("读睡眠", "Read sleep")
                .say("读{day}的睡眠", "Read sleep for {day}")
                .param(day())
                .output(Output.bool("has", "有记录", "has a record"))
                .output(Output.number("minutes", "睡了多少分钟", "minutes asleep"))
                .output(Output.number("late", "比定的上床晚多少分钟", "minutes past bedtime"))
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.steps", BlockDef.Category.READ)
                .name("读步数和活动消耗", "Read steps and activity")
                .say("读{day}的步数", "Read steps for {day}")
                .param(day())
                .output(Output.bool("has", "有记录", "has a record"))
                .output(Output.number("steps", "步数", "steps"))
                .output(Output.number("kcal", "消耗（千卡）", "calories (kcal)"))
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.heart", BlockDef.Category.READ)
                .name("读心率和 HRV", "Read heart rate and HRV")
                .say("读{day}的心率", "Read heart rate for {day}")
                .param(day())
                .output(Output.bool("has", "有记录", "has a record"))
                .output(Output.number("rhr", "静息心率", "resting heart rate"))
                .output(Output.number("hrv", "HRV", "HRV"))
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.calendar", BlockDef.Category.READ)
                .name("读日历", "Read the calendar")
                .say("读今天还没开始的日程[（标题含「{title}」）]", "Read today's upcoming events[ titled \"{title}\"]")
                .param(Param.text("title", "标题含", "Title has", "", 0, 30))
                .output(Output.bool("has", "有记录", "has an event"))
                .output(Output.number("count", "还有几个", "how many"))
                .output(Output.text("next", "下一个的标题", "next title"))
                .output(Output.time("next_at", "下一个几点开始", "next start"))
                // 标题里有别人发来的邀请，按外来内容算（11.16）
                .untrusted()
                .permission("calendar")
                .since(186).stage("B4").build());
        r.add(BlockDef.action("data.device", BlockDef.Category.READ)
                .name("读电量和网络", "Read battery and network")
                .say("读电量、充电和网络", "Read battery, charging and network")
                .output(Output.bool("has", "读到了", "got it"))
                .output(Output.number("battery", "电量百分比", "battery percent"))
                .output(Output.bool("charging", "在充电", "charging"))
                .output(Output.bool("online", "有网", "online"))
                .output(Output.bool("wifi", "连着 Wi‑Fi", "on Wi‑Fi"))
                .since(186).stage("B7").build());
        r.add(BlockDef.action("data.notification", BlockDef.Category.READ)
                .name("读通知内容", "Read a notification")
                .say("读「{app}」最近一条通知（内容不离开手机）", "Read the latest \"{app}\" notification (stays on the phone)")
                .param(Param.text("app", "软件名", "App name", "微信", 1, 30))
                .output(Output.bool("has", "有记录", "has one"))
                .output(Output.text("title", "标题", "title"))
                .output(Output.text("text", "内容", "text"))
                .untrusted()
                .localOnly()
                .permission("notify_read")
                .since(186).stage("B7").build());
    }

    /** 读哪天：今天或昨天，按逻辑日。 */
    private static Param day() {
        return Param.choice("day", "哪天", "Which day", "today", new String[][] {
                {"today", "今天", "today"},
                {"yesterday", "昨天", "yesterday"}});
    }
}
