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
    }
}
