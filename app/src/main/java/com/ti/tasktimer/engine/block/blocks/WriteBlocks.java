package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;
import com.ti.tasktimer.engine.block.Param;
import com.ti.tasktimer.engine.block.Rules;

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
        // 4e 后半：习惯只写今天；笔记写进正在计时的任务，引用了外来内容就记下来源（11.16）
        r.add(BlockDef.action("write.habit", BlockDef.Category.WRITE)
                .name("记一笔习惯", "Log a habit")
                .say("给习惯「{habit}」记今天 {value}", "Log {value} for the habit \"{habit}\" today")
                .param(Param.text("habit", "习惯名", "Habit name", "早起", 1, 20))
                .param(Param.integer("value", "记几", "Value", 1, 0, 100000))
                .output(Output.number("value", "记下的数", "value logged"))
                .effect(BlockDef.Effect.WRITE)
                .since(186).stage("B4").build());
        r.add(BlockDef.action("write.note", BlockDef.Category.WRITE)
                .name("写进任务笔记", "Add to the task note")
                .say("在正在计时的任务笔记里写「{t.text}」", "Add \"{t.text}\" to the running task's note")
                .text("text", "心法提醒过我一次", "A rule nudged me once", 200)
                .rule(Rules.textsFilled("text"))
                .effect(BlockDef.Effect.WRITE)
                .since(186).stage("B4").build());
        // 写日记自带一张确认卡：用户点了「写进日记」才追加，点「不要」或没人理就不写（11.16）
        r.add(BlockDef.waiting("write.diary", BlockDef.Category.WRITE)
                .name("写进日记", "Add to the diary")
                .say("问我要不要把「{t.text}」写进今天的日记", "Ask whether to add \"{t.text}\" to today's diary")
                .text("text", "今天又被拉回来一次", "Got pulled back once more today", 300)
                .rule(Rules.textsFilled("text"))
                // 不叫 ok：点「不要」只是这一步不写，不该让整条心法停下（ok 为否的等待会停下整条）
                .output(Output.bool("added", "写进去了", "added"))
                .effect(BlockDef.Effect.WRITE)
                .permission("overlay")
                .since(186).stage("B4").build());
        r.add(BlockDef.action("write.ledger", BlockDef.Category.WRITE)
                .name("记进行为账本", "Write to the log")
                .say("记进账本：{type}", "Log: {type}")
                .param(Param.text("type", "类型", "Type", "note", 1, 30))
                .effect(BlockDef.Effect.WRITE)
                .stage("B2").build());
    }
}
