package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;

/** 手机类积木（附录「手机」）。第 1 步只有定义。 */
public final class PhoneBlocks {

    private PhoneBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.action("phone.notify", BlockDef.Category.PHONE)
                .name("发一条通知", "Send a notification")
                .say("发一条通知「{t.text}」", "Notify \"{t.text}\"")
                .text("text", "该回到主线了", "Back to the main thing", 60)
                .effect(BlockDef.Effect.SHOW)
                .permission("notification")
                .stage("B2").build());
        r.add(BlockDef.action("phone.vibrate", BlockDef.Category.PHONE)
                .name("震动", "Vibrate")
                .say("震动 {sec}", "Vibrate {sec}")
                .param(Param.seconds("sec", "多久", "How long", 2, 1, 30))
                .effect(BlockDef.Effect.SHOW)
                .stage("B2").build());
    }
}
