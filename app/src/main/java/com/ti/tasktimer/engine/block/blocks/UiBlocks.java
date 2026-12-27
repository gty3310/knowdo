package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;
import com.ti.tasktimer.engine.block.Param;
import com.ti.tasktimer.engine.block.Rules;

/**
 * 弹窗与聊天类积木（附录「弹窗与聊天」）。都只产出 XIntent 交给 Arbiter，不自己开窗（设计 4.4）；
 * 都要等人回答，所以是 WAIT，每次等待都有截止时间（设计 4.2 第 2 条）。
 * 用户在弹窗上的回答是用户自己的决定，不带「外来」标记（设计 6.3 最后一条）。
 */
public final class UiBlocks {

    private UiBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.waiting("ui.card", BlockDef.Category.UI)
                .name("全屏大窗", "Full-screen card")
                .say("弹出大窗「{t.title}」", "Show a card \"{t.title}\"")
                .text("title", "停一下", "Pause", 20)
                .text("body", "", "", 300)
                .text("button", "好", "OK", 8)
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
        // 聊天：用户点「聊完了」→ ok=true；点「这次不聊」或没人理 → ok=false。summary 是 AI 最后一轮的结论
        r.add(BlockDef.waiting("ui.chat", BlockDef.Category.UI)
                .name("弹出聊天框", "Open a chat")
                .say("弹出聊天，最多 {rounds} 个来回", "Open a chat, up to {rounds} rounds")
                .param(Param.integer("rounds", "来回次数", "Rounds", 3, 1, 5))
                .text("opening", "我们聊一聊", "Let's talk", 200)
                .text("done", "聊完了", "Done", 8)
                .text("skip", "这次不聊", "Not now", 8)
                .prompt("温和地问清他现在想做什么，最后给一句结论", 800)
                .output(Output.bool("ok", "聊完了", "finished"))
                .output(Output.text("summary", "结论", "summary"))
                .effect(BlockDef.Effect.SHOW)
                .offline(BlockDef.Offline.FAIL)
                .permission("overlay")
                .stage("B2").build());
        r.add(BlockDef.waiting("ui.options", BlockDef.Category.UI)
                .name("选项按钮", "Option buttons")
                .say("弹出选项「{t.title}」", "Ask \"{t.title}\" with options")
                .param(Param.integer("count", "几个选项", "Options", 2, 2, 4))
                .text("title", "现在要做什么", "What now", 30)
                .text("o1", "继续", "Go on", 8)
                .text("o2", "停下", "Stop", 8)
                .text("o3", "", "", 8)
                .text("o4", "", "", 8)
                .output(Output.number("choice", "选了第几个", "chosen option"))
                .rule(Rules.optionsFilled("count", "o"))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
        r.add(BlockDef.waiting("ui.reason", BlockDef.Category.UI)
                .name("写一句理由", "Write a reason")
                .say("让我写一句理由，至少 {min_chars} 字", "Ask me for a reason, at least {min_chars} characters")
                .param(Param.integer("min_chars", "最少字数", "Min characters", 5, 0, 200))
                .text("title", "为什么", "Why", 20)
                .text("body", "", "", 300)
                .output(Output.text("text", "理由", "reason"))
                .output(Output.number("chars", "字数", "length"))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
        r.add(BlockDef.waiting("ui.pick_time", BlockDef.Category.UI)
                .name("选个时间", "Pick a time")
                .say("让我选个时间，最多往后 {max_min}", "Ask me to pick a time, up to {max_min} later")
                .param(Param.minutes("max_min", "最多往后", "Up to", 120, 5, 12 * 60, 5))
                .param(Param.minutes("step", "步长", "Step", 5, 1, 60, 1))
                .text("title", "几点", "What time", 20)
                .output(Output.time("time", "选的时间", "picked time"))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
        r.add(BlockDef.waiting("ui.read", BlockDef.Category.UI)
                .name("朗读一段原文", "Read a passage aloud")
                .say("让我朗读一段原文", "Ask me to read a passage aloud")
                .text("body", "知是行之始，行是知之成", "Knowing is the start of doing", 2000)
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
    }
}
