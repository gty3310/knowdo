package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;

/** 手机类积木（附录「手机」）。第 1 步只有定义。 */
public final class PhoneBlocks {

    private PhoneBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.action("phone.alarm", BlockDef.Category.PHONE)
                .name("定一个闹钟", "Set an alarm")
                .say("在手机闹钟里定 {at} 的闹钟", "Set a phone alarm for {at}")
                .param(Param.time("at", "时刻", "Time", "07:00"))
                .effect(BlockDef.Effect.WRITE)
                .permission("overlay")
                .since(186).stage("B7").build());
        r.add(BlockDef.action("phone.silent", BlockDef.Category.PHONE)
                .name("铃声静音，到点恢复", "Silence the ringer until")
                .say("铃声调成{how}，到 {until} 恢复", "Ringer to {how} until {until}")
                .param(Param.choice("how", "怎么静", "How", "vibrate", new String[][] {
                        {"vibrate", "振动", "vibrate"},
                        {"silent", "完全静音", "silent"}}))
                .param(Param.time("until", "到几点", "Until", "08:00"))
                .permission("dnd")
                .since(186).stage("B7").build());
        r.add(BlockDef.action("phone.dnd", BlockDef.Category.PHONE)
                .name("勿扰，到点恢复", "Do not disturb until")
                .say("开勿扰到 {until}（电话和闹钟照常响）", "Do not disturb until {until} (calls and alarms still ring)")
                .param(Param.time("until", "到几点", "Until", "08:00"))
                .permission("dnd")
                .since(186).stage("B7").build());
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
        // 悬浮小窗、亮屏都先问熄屏设置（11.16）：熄屏且设置不许出声也不许震时不做
        r.add(BlockDef.action("phone.float", BlockDef.Category.PHONE)
                .name("叫出悬浮小窗", "Show the floating window")
                .say("把悬浮小窗叫出来", "Bring up the floating window")
                .effect(BlockDef.Effect.SHOW)
                .permission("float_window")
                .since(186).stage("B4").build());
        r.add(BlockDef.action("phone.wake", BlockDef.Category.PHONE)
                .name("点亮屏幕", "Turn the screen on")
                .say("点亮屏幕几秒", "Turn the screen on for a few seconds")
                .effect(BlockDef.Effect.SHOW)
                .since(186).stage("B4").build());
    }
}
