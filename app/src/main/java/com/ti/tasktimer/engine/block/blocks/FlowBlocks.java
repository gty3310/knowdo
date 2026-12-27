package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;

/**
 * 流程类积木（附录「流程」）。没有「跳回前面」，也没有循环（设计 4.2 第 4 条）。
 * 「如果 / 否则」的条件写在步骤的 when 里，分叉写在 then / else 里，首版只许一层。
 */
public final class FlowBlocks {

    public static final String IF = "flow.if";

    private FlowBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.flow(IF)
                .name("如果 / 否则", "If / else")
                .say("如果", "If")
                .stage("B2").build());
        r.add(BlockDef.waiting("flow.wait", BlockDef.Category.FLOW)
                .name("等一会儿", "Wait")
                .say("等 {minutes}", "Wait {minutes}")
                .param(Param.minutes("minutes", "多久", "How long", 5, 1, 12 * 60, 1))
                .stage("B2").build());
        r.add(BlockDef.flow("flow.cooldown")
                .name("冷却时间", "Cooldown")
                .say("{minutes} 内只出手一次", "At most once per {minutes}")
                .param(Param.minutes("minutes", "多久", "How long", 60, 1, 24 * 60, 5))
                .stage("B2").build());
    }
}
