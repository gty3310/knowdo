package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;

/**
 * 管住软件类积木（附录「管住软件」）。带限制作用（RESTRICT），改动要过门（设计 6.2），
 * 时长上限取 BlockRegistry.MAX_LOCK_MIN（12 小时）。盖住和锁定用自己的一份状态（XinfaLock），
 * 不改也不共用 AppBlock 分神盖屏的 3 分钟（11.16）。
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
                .stage("B2").build());

        // ---- 4f（11.16） ----
        // 锁定到：盖住所有不在放行名单里的软件；电话、紧急呼叫、桌面、闹钟、知行自己永远能用。
        // 最长 12 小时，几条心法首尾相接也一起算；锁满 12 小时必须解开，1 小时内不许再锁
        r.add(BlockDef.action("act.lock_until", BlockDef.Category.APPS)
                .name("锁定到", "Lock until")
                .say("锁定到 {until}（最长 12 小时，电话、桌面、闹钟和放行的软件照常能用）",
                        "Lock until {until} (12 hours at most; calls, home, alarms and allowed apps still work)")
                .param(Param.time("until", "到几点", "Until", "06:00"))
                .effect(BlockDef.Effect.RESTRICT)
                .permission("accessibility")
                .since(186).stage("B4").build());
        // 临时放行只管自己：只放开同一条心法盖住或锁定的，动不了别的心法、到点睡觉和屏幕守卫
        r.add(BlockDef.action("act.grant", BlockDef.Category.APPS)
                .name("临时放行", "Let me through for a while")
                .say("把这条心法盖住或锁定的放开 {minutes}", "Lift this rule's cover or lock for {minutes}")
                .param(Param.minutes("minutes", "多久", "How long", 10, 1, 60, 1))
                .effect(BlockDef.Effect.RELAX)
                .since(186).stage("B4").build());
        r.add(BlockDef.action("act.earn", BlockDef.Category.APPS)
                .name("做事换时间", "Earn time by doing something")
                .say("锁定页上可以「{task}」换 {minutes}（放在锁定或盖住后面）",
                        "On the lock screen, \"{task}\" earns {minutes} (after a lock or cover)")
                .param(Param.text("task", "做什么", "What to do", "起来走一圈", 1, 30))
                .param(Param.minutes("minutes", "换多少", "How long", 10, 1, 30, 1))
                .effect(BlockDef.Effect.RELAX)
                .since(186).stage("B7").build());
        // 回桌面、跳回该用的软件：只做一次，不反复拉人
        r.add(BlockDef.action("act.home", BlockDef.Category.APPS)
                .name("回到桌面", "Go to the home screen")
                .say("回到桌面（一次）", "Go to the home screen (once)")
                .effect(BlockDef.Effect.SHOW)
                .permission("accessibility")
                .since(186).stage("B4").build());
        r.add(BlockDef.action("act.go_main", BlockDef.Category.APPS)
                .name("跳回该用的软件", "Back to the task's app")
                .say("跳回正在计时的任务该用的软件（一次）", "Go back to the running task's app (once)")
                .effect(BlockDef.Effect.SHOW)
                .since(186).stage("B4").build());
        // 呼吸几秒、倒数几秒：最长 60 秒，通话中直接跳过
        r.add(BlockDef.action("act.breathe", BlockDef.Category.APPS)
                .name("呼吸几秒", "Breathe for a few seconds")
                .say("停下来呼吸 {sec}", "Stop and breathe for {sec}")
                .param(Param.seconds("sec", "多久", "How long", 15, 5, 60))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .since(186).stage("B4").build());
        r.add(BlockDef.action("act.hold", BlockDef.Category.APPS)
                .name("倒数几秒才能继续", "Count down before going on")
                .say("倒数 {sec} 才能继续", "Count down {sec} before going on")
                .param(Param.seconds("sec", "多久", "How long", 10, 3, 60))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .since(186).stage("B4").build());
    }
}
