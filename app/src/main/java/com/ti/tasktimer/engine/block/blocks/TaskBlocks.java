package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;

/**
 * 任务类积木（附录「任务」，4e 起）。动任务的积木只走和用户手点一样的入口（11.16）。
 *
 * 新建、排进今天、打开今日安排不用前面有人点过；新建每条心法每个逻辑日最多 CREATE_PER_DAY 个，
 * 标题最多 80 字，说明里写上由哪条心法建的。修改、开始、暂停、完成、加时（NEEDS_TAP）这一次运行里
 * 前面必须有用户答过的弹窗，校验器查（11.16）。完成、暂停、加时只是把用户手点时的那一页叫出来，
 * 该问的照样问。
 */
public final class TaskBlocks {

    /** 每条心法每天最多新建几个任务（11.16）。 */
    public static final int CREATE_PER_DAY = 5;

    /** 动任务的积木：这一次运行里前面必须有用户答过的弹窗（聊天不算）。 */
    public static final java.util.Set<String> NEEDS_TAP = new java.util.HashSet<>(java.util.Arrays.asList(
            "task.edit", "task.start", "task.pause", "task.done", "task.extend"));

    /** 算「用户答过」的弹窗：大窗、选项、理由、选时间、自问一句（11.16）。 */
    public static final java.util.Set<String> USER_TAPS = new java.util.HashSet<>(java.util.Arrays.asList(
            "ui.card", "ui.options", "ui.reason", "ui.pick_time", "ui.self_ask"));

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

        // ---- 4e 后半：默认对象是正在计时的任务，没有就返回 NO ----
        r.add(BlockDef.action("task.start", BlockDef.Category.TASK)
                .name("开始任务", "Start a task")
                .say("开始任务[「{title}」]", "Start the task[ \"{title}\"]")
                // 按标题找任务：一模一样的优先，否则只有一个含这几个字的才算；空着或找不到就返回 NO
                .param(Param.text("title", "任务名", "Task name", "", 0, 40))
                .effect(BlockDef.Effect.WRITE)
                .since(186).stage("B4").build());
        r.add(BlockDef.action("task.pause", BlockDef.Category.TASK)
                .name("暂停任务", "Pause the task")
                .say("弹出暂停卡，暂停正在计时的任务", "Show the pause card for the running task")
                .effect(BlockDef.Effect.WRITE)
                .permission("overlay")
                .since(186).stage("B4").build());
        r.add(BlockDef.action("task.done", BlockDef.Category.TASK)
                .name("完成任务", "Finish the task")
                .say("打开正在计时的任务的结束检查", "Open the end check for the running task")
                .effect(BlockDef.Effect.WRITE)
                .permission("overlay")
                .since(186).stage("B4").build());
        r.add(BlockDef.action("task.extend", BlockDef.Category.TASK)
                .name("给任务加时", "Add time")
                .say("给正在计时的任务加时 {minutes}", "Add {minutes} to the running task")
                .param(Param.minutes("minutes", "加多久", "How much", 10, 5, 60, 5))
                .effect(BlockDef.Effect.WRITE)
                .permission("overlay")
                .since(186).stage("B4").build());
        r.add(BlockDef.action("task.edit", BlockDef.Category.TASK)
                .name("修改任务", "Edit the task")
                .say("修改正在计时的任务[：标题改成「{title}」][，{minutes}][，{day}][，{priority}]",
                        "Edit the running task[: title \"{title}\"][, {minutes}][, {day}][, {priority}]")
                // 只能改标题、时长、日期、优先级；结束难度和「不需要监测分神」碰不到（11.16）
                .param(Param.text("title", "新标题（空着不改）", "New title (blank keeps it)", "", 0, 80))
                .param(Param.minutes("minutes", "时长（0 不改）", "Length (0 keeps it)", 0, 0, 240, 5))
                // 默认改到今天：一块什么都不改的「修改」存不了，总得有一样（正在计时的本来就是今天做的）
                .param(Param.choice("day", "哪天做", "When", "today", new String[][] {
                        {"keep", "日子不改", "keep the date"},
                        {"today", "改到今天", "move to today"},
                        {"tomorrow", "改到明天", "move to tomorrow"},
                        {"none", "不定日子", "no date"}}))
                .param(Param.choice("priority", "优先级", "Priority", "keep", new String[][] {
                        {"keep", "优先级不改", "keep the priority"},
                        {"must", "改成必做", "make it a must-do"},
                        {"important", "改成重要", "make it important"},
                        {"secondary", "改成次要", "make it secondary"},
                        {"leisure", "改成休息", "make it leisure"}}))
                .rule(TaskBlocks::editsSomething)
                .effect(BlockDef.Effect.WRITE)
                .since(186).stage("B4").build());
        r.add(BlockDef.action("task.schedule", BlockDef.Category.TASK)
                .name("排进今天", "Put into today")
                .say("把任务[「{title}」]排进今天", "Put the task[ \"{title}\"] into today")
                .param(Param.text("title", "任务名", "Task name", "", 0, 40))
                .effect(BlockDef.Effect.WRITE)
                .since(186).stage("B4").build());
        r.add(BlockDef.action("task.plan", BlockDef.Category.TASK)
                .name("打开今日安排", "Open today's plan")
                .say("打开今日安排", "Open today's plan")
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .since(186).stage("B4").build());
    }

    /** 「修改任务」至少要改一样，不然这一块什么也不做。 */
    private static String editsSomething(com.ti.tasktimer.engine.block.SpecStep s, BlockDef d) {
        boolean title = !String.valueOf(d.value(s, "title")).trim().isEmpty();
        boolean minutes = com.ti.tasktimer.engine.block.Param.asInt(d.value(s, "minutes")) > 0;
        return title || minutes || !"keep".equals(d.value(s, "day")) || !"keep".equals(d.value(s, "priority"))
                ? null : "edits nothing";
    }
}
