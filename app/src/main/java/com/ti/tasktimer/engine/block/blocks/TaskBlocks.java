package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;

/**
 * 任务类积木（附录「任务」，4e 起）。动任务的积木只走和用户手点一样的入口（11.16）。
 *
 * 首批只有「新建任务」：新建不用前面有人点过；每条心法每个逻辑日最多 CREATE_PER_DAY 个，
 * 标题最多 80 字，说明里写上由哪条心法建的。修改、开始、暂停、完成、加时要先有用户答过的弹窗，
 * 还没做。
 */
public final class TaskBlocks {

    /** 每条心法每天最多新建几个任务（11.16）。 */
    public static final int CREATE_PER_DAY = 5;

    private TaskBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.action("task.create", BlockDef.Category.TASK)
                .name("新建任务", "Create a task")
                .say("新建任务「{title}」，{minutes}[，{day}]", "Create task \"{title}\", {minutes}[, {day}]")
                .param(Param.text("title", "标题", "Title", "新任务", 1, 80))
                .param(Param.minutes("minutes", "时长", "Length", 30, 5, 240, 5))
                .param(Param.choice("day", "哪天做", "When", "today", new String[][] {
                        {"today", "今天做", "for today"},
                        {"tomorrow", "明天做", "for tomorrow"},
                        {"none", "不定日子", "no date"}}))
                .effect(BlockDef.Effect.WRITE)
                .since(186).stage("B4").build());
    }
}
