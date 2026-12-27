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
    }
}
