package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;

/**
 * AI 判断类积木（附录「AI 判断」）。提示词分两段：固定部分在代码里，用户部分只是数据；
 * 只认结构化回答，解析不出来当没过关（设计 6.2）。断网时退回「写理由加等 30 秒」。
 */
public final class AiBlocks {

    private AiBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.waiting("ai.review_reason", BlockDef.Category.AI)
                .name("审一审理由", "Review the reason")
                .say("让 AI 审一审理由", "Let AI review the reason")
                .prompt("急事才算过关", 800)
                .output(Output.bool("ok", "过关", "passed"))
                .output(Output.text("say", "AI 的话", "AI's words"))
                .offline(BlockDef.Offline.TEMPLATE)
                .needs("ui.reason")
                .stage("B2").build());
        // 只看任务名：像是一个人在做的事才过；像在上课、跟别人在一起，或拿不准、断网，都不过
        r.add(BlockDef.waiting("ai.task_solo", BlockDef.Category.AI)
                .name("看任务名是不是一个人", "Task name says I'm alone")
                .say("从任务名看，我是一个人在做事", "The task name says I'm working alone")
                .prompt("上课、开会、聚会、吃饭应酬、陪人、跟别人一起做事，都算不是一个人", 800)
                .output(Output.bool("ok", "是一个人", "alone"))
                .offline(BlockDef.Offline.FAIL)
                .since(188).stage("B7").build());
        // 4e 后半：只读最近一次已有的屏幕判定，超过 10 分钟算没有，不为它截图（11.16）
        r.add(BlockDef.check("ai.screen_drift", BlockDef.Category.AI)
                .name("屏幕内容是不是分神", "Is the screen a drift")
                .watchesScreen()
                .say("最近一次屏幕判定是分神", "The last screen check says drifting")
                .output(Output.bool("ok", "是分神", "drifting"))
                .output(Output.bool("has", "10 分钟内有判定", "checked in the last 10 minutes"))
                .output(Output.text("kind", "哪一类", "what kind"))
                .permission("accessibility")
                .since(186).stage("B4").build());
        // 总结一段字：产出跟着输入走外来标记（校验器按引用传染）；断网就失败，不编
        r.add(BlockDef.waiting("ai.summary", BlockDef.Category.AI)
                .name("AI 总结一段", "AI sums up")
                .say("让 AI 总结「{t.input}」", "Let AI sum up \"{t.input}\"")
                .text("input", "", "", 300)
                .prompt("用一两句话总结要点", 800)
                .output(Output.text("summary", "总结", "summary"))
                .offline(BlockDef.Offline.FAIL)
                .since(186).stage("B4").build());
    }
}
