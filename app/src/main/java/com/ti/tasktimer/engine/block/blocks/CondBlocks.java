package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;
import com.ti.tasktimer.engine.block.Param;
import com.ti.tasktimer.engine.block.Rules;

/**
 * 条件类积木（附录「条件」）。条件不成立时这一次运行就停（STOPPED）；
 * 结果也作为 ok 产出，供后面的「如果」引用。第 1 步只有定义。
 */
public final class CondBlocks {

    private CondBlocks() {}

    /** 与 AppClass 三类同值：放行 / 微信 / 普通。 */
    static final String[][] APP_CLASSES = {
            {"normal", "普通软件", "an ordinary app"},
            {"wechat", "微信", "WeChat"},
            {"allow", "放行的软件", "an allowed app"}};

    public static void register(BlockRegistry r) {
        r.add(BlockDef.check("cond.using_class")
                .name("正在用某类软件", "Using an app of a kind")
                .watchesScreen()
                .say("正在用{class}", "Using {class}")
                .param(Param.choice("class", "类别", "Kind", "normal", APP_CLASSES))
                .output(Output.bool("ok", "成立", "holds"))
                .permission("accessibility")
                .stage("B2").build());
        r.add(BlockDef.check("cond.lasted")
                .name("已持续", "Has lasted")
                .watchesScreen()
                .say("已经持续 {minutes}", "Has lasted {minutes}")
                .param(Param.minutes("minutes", "多久", "How long", 10, 1, 600, 1))
                .output(Output.bool("ok", "成立", "holds"))
                .stage("B2").build());
        r.add(BlockDef.check("cond.timer_running")
                .name("正在计时做事", "A task timer is running")
                .say("正在计时做事", "A task timer is running")
                .output(Output.bool("ok", "成立", "holds"))
                .stage("B2").build()); // 设计 11.3：从 B4 提前到 B2，分神提醒并排对比要用
        r.add(BlockDef.check("cond.when")
                .name("星期几和时段", "Days and hours")
                .say("{days} {from} 到 {to}", "{days} {from} to {to}")
                .param(Param.weekdays("days", "星期", "Days", "1234567"))
                .param(Param.time("from", "从", "From", "09:00"))
                .param(Param.time("to", "到", "To", "18:00"))
                .rule(Rules.differentTimes("from", "to"))
                .output(Output.bool("ok", "成立", "holds"))
                .stage("B2").build());
        r.add(BlockDef.check("cond.focus_ratio")
                .name("主线占比低于", "Focus share below")
                .watchesScreen()
                .say("最近 {window} 主线占比低于 {percent}", "Focus share in the last {window} below {percent}")
                .param(Param.percent("percent", "占比", "Share", 50))
                .param(Param.minutes("window", "多长时间内", "Within", 60, 10, 24 * 60, 10))
                .output(Output.bool("ok", "成立", "holds"))
                .stage("B2").build());
        r.add(BlockDef.check("cond.drift_count")
                .name("分神次数达到", "Drifted this many times")
                .watchesScreen()
                .say("最近 {window} 分神 {count} 次以上", "Drifted {count}+ times in the last {window}")
                .param(Param.integer("count", "次数", "Times", 3, 1, 50))
                .param(Param.minutes("window", "多长时间内", "Within", 60, 10, 24 * 60, 10))
                .output(Output.bool("ok", "成立", "holds"))
                .stage("B2").build());

        // 「打给我」实验心法用：手上这个任务今天加时到第 extends 次以后，又分神了 drifts 次以上
        r.add(BlockDef.check("cond.extend_then_drift")
                .name("加时后又分神", "Drifted after adding time")
                .watchesScreen()
                .say("这个任务加时 {extends} 次以后又分神 {drifts} 次以上",
                        "This task got {extends} extensions and then {drifts}+ drifts")
                .param(Param.integer("extends", "加时几次", "Extensions", 2, 1, 10))
                .param(Param.integer("drifts", "又分神几次", "Drifts after that", 3, 1, 20))
                .output(Output.bool("ok", "成立", "holds"))
                .permission("accessibility")
                .since(188).stage("B7").build());

        // ---- 4d（11.16） ----
        r.add(BlockDef.check("cond.nth_today")
                .name("今天第几次", "Today's run count")
                .say("今天第 {count} 次{how}", "Run {how} {count} times today")
                .param(Param.choice("how", "怎么算", "How", "le", new String[][] {
                        {"le", "以内", "at most"},
                        {"ge", "以后", "at least"}}))
                .param(Param.integer("count", "次数", "Times", 1, 1, 50))
                .output(Output.bool("ok", "成立", "holds"))
                .output(Output.number("n", "今天第几次", "run number today"))
                .since(186).stage("B4").build());
        r.add(BlockDef.check("cond.in_call")
                .name("正在通话", "On a call")
                .say("正在通话", "On a call")
                .output(Output.bool("ok", "成立", "holds"))
                .since(186).stage("B4").build());
        r.add(BlockDef.check("cond.day_short")
                .name("今天剩的时间不够", "Not enough time left today")
                .say("今天剩的时间排不下必做的", "Today's must-dos no longer fit")
                .output(Output.bool("ok", "成立", "holds"))
                .output(Output.number("free", "还空多少分钟（不够是负数）", "free minutes (negative when short)"))
                .since(186).stage("B4").build());
        r.add(BlockDef.check("cond.just_looking")
                .name("连续几次只是想看看", "\"Just looking\" in a row")
                .watchesScreen()
                .say("视频号里连续 {count} 次选「只是想看看」", "Picked \"just looking\" {count} times in a row in Channels")
                .param(Param.integer("count", "次数", "Times", 3, 1, 20))
                .output(Output.bool("ok", "成立", "holds"))
                .output(Output.number("n", "连续几次", "times in a row"))
                .permission("one_video")
                .since(186).stage("B4").build());
        r.add(BlockDef.check("cond.shared_video")
                .name("朋友发来的视频", "A video a friend sent")
                .watchesScreen()
                .say("在看朋友从聊天里发来的那个视频", "Watching the video a friend sent in a chat")
                .output(Output.bool("ok", "成立", "holds"))
                .permission("one_video")
                .since(186).stage("B4").build());
        r.add(BlockDef.check("cond.in_class")
                .name("正在上课", "In a class")
                .say("正在日程里[（标题含「{title}」）]", "During a calendar event[ titled \"{title}\"]")
                .param(Param.text("title", "标题含", "Title has", "", 0, 30))
                .output(Output.bool("ok", "成立", "holds"))
                .permission("calendar")
                .since(186).stage("B4").build());
    }
}
