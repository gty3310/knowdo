package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;
import com.ti.tasktimer.engine.block.Param;

/**
 * 写数据类积木（附录「写数据」）。只增不删；只能碰登记过的数据口（设计 5.2）。
 */
public final class WriteBlocks {

    private WriteBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.action("write.count", BlockDef.Category.WRITE)
                .name("计数加一", "Count up")
                .say("把「{name}」加 {add}", "Add {add} to \"{name}\"")
                .param(Param.var("name", "名字", "Name", "次数"))
                .param(Param.integer("add", "加几", "Add", 1, 1, 100))
                .output(Output.number("value", "加完的数", "new value"))
                .effect(BlockDef.Effect.WRITE)
                .stage("B2").build());
        // 4e：只写这条心法自己的数字（11.16）
        r.add(BlockDef.action("write.var", BlockDef.Category.WRITE)
                .name("存一个数字", "Set a number")
                .say("把「{name}」设成 {value}", "Set \"{name}\" to {value}")
                .param(Param.var("name", "名字", "Name", "次数"))
                .param(Param.integer("value", "值", "Value", 0, -100000, 100000))
                .output(Output.number("value", "存下的数", "value set"))
                .effect(BlockDef.Effect.WRITE)
                .since(186).stage("B4").build());
        r.add(BlockDef.action("write.ledger", BlockDef.Category.WRITE)
                .name("记进行为账本", "Write to the log")
                .say("记进账本：{type}", "Log: {type}")
                .param(Param.text("type", "类型", "Type", "note", 1, 30))
                .effect(BlockDef.Effect.WRITE)
                .stage("B2").build());
    }
}
