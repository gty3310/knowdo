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
        // 4e：最长 60 秒，通话中不响，熄屏时按用户的熄屏设置（11.16）
        r.add(BlockDef.action("phone.ring", BlockDef.Category.PHONE)
                .name("响铃", "Ring")
                .say("响铃 {sec}", "Ring for {sec}")
                .param(Param.seconds("sec", "多久", "How long", 10, 3, 60))
                .effect(BlockDef.Effect.SHOW)
                .since(186).stage("B4").build());
    }
}
