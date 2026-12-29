package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;

/**
 * 管住软件类积木（附录「管住软件」）。带限制作用（RESTRICT），改动要过门（设计 6.2），
 * 时长上限取 BlockRegistry.MAX_LOCK_MIN（待定，推荐 12 小时）。
 */
public final class AppBlocks {

    private AppBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.action("act.cover", BlockDef.Category.APPS)
                .name("盖住软件", "Cover the app")
                .say("盖住正在用的软件 {minutes}", "Cover the current app for {minutes}")
                .param(Param.minutes("minutes", "多久", "How long", 10, 1, BlockRegistry.MAX_LOCK_MIN, 1))
                .effect(BlockDef.Effect.RESTRICT)
                .permission("accessibility")
                .notReady() // 执行代码 4f 才做，现在只会报 not_ready
                .stage("B2").build());
    }
}
