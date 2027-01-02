package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

public class BlockRegistryTest {

    /** B2 首批 25 块，加上从 B4 提前的「正在计时做事」（设计 11.3）。 */
    @Test public void standardHasTheFirstBatch() {
        BlockRegistry r = BlockRegistry.standard();
        assertEquals(100, r.size());
        String[] ids = {
                "trigger.daily", "trigger.window", "trigger.every", "trigger.calendar", "trigger.task_due",
                "cond.using_class", "cond.lasted", "cond.timer_running", "cond.when", "cond.focus_ratio", "cond.drift_count",
                "flow.if", "flow.wait", "flow.cooldown",
                "write.count", "write.ledger",
                "ui.card", "ui.chat", "ui.options", "ui.reason", "ui.pick_time", "ui.read",
                "phone.notify", "phone.vibrate",
                "act.cover",
                "ai.review_reason",
                // 4d
                "trigger.weekly", "trigger.app_open", "trigger.first_unlock", "trigger.task_start", "trigger.manual",
                "cond.nth_today", "cond.in_call", "cond.in_class", "flow.logic", "data.vars",
                // 4e
                "write.var", "phone.ring", "task.create", "flow.chain",
                // 4d 后半
                "trigger.wechat_feed", "trigger.new_video", "trigger.task_extend", "trigger.task_switch",
                "trigger.pause_over", "trigger.idle", "trigger.drift", "trigger.grace_end",
                "cond.day_short", "cond.just_looking", "cond.shared_video",
                "data.habit", "data.tasks", "data.diary", "data.score", "data.usage",
                "data.sleep", "data.steps", "data.heart", "data.calendar",
                // 4e 后半
                "task.start", "task.pause", "task.done", "task.extend", "task.edit", "task.schedule", "task.plan",
                "write.habit", "write.note", "write.diary", "phone.float", "phone.wake",
                "ai.screen_drift", "ai.summary",
                // 4f
                "act.lock_until", "act.grant", "act.home", "act.go_main", "act.breathe", "act.hold",
                "ui.call", "cond.extend_then_drift", "ai.task_solo"};
        for (String id : ids) assertNotNull(id, r.get(id));
    }

    @Test public void everyDefIsComplete() {
        Set<String> seen = new HashSet<>();
        for (BlockDef d : BlockRegistry.standard().all()) {
            assertTrue(d.id, seen.add(d.id));
            assertFalse(d.id, d.nameZh.isEmpty());
            assertFalse(d.id, d.nameEn.isEmpty());
            assertTrue(d.id, d.stage.matches("B[2-7]"));
            for (Param p : d.params()) {
                // 默认值本身必须合格
                assertNull(d.id + "." + p.name, p.check(p.def));
            }
            for (TextSlot t : d.texts()) {
                assertTrue(d.id + "." + t.key, t.zh.length() <= t.maxLen);
                assertTrue(d.id + "." + t.key, t.en.length() <= t.maxLen);
            }
            if (d.hasPrompt()) assertTrue(d.id, d.prompt.length() <= d.promptMaxLen);
        }
    }

    /**
     * since 填第一次随版本发出去时的 versionCode：发版的人才定版本号，所以只许比现在的大 1（11.16）。
     * 大太多，装上新版也会说「要更新软件」。
     */
    @Test public void sinceIsAtMostNextVersion() throws Exception {
        java.io.File f = null;
        for (String p : new String[] {"build.gradle", "app/build.gradle"}) {
            java.io.File x = new java.io.File(p);
            if (x.isFile() && new String(java.nio.file.Files.readAllBytes(x.toPath()), "UTF-8").contains("versionCode")) f = x;
        }
        assertNotNull("app/build.gradle not found from " + new java.io.File(".").getAbsolutePath(), f);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("versionCode\\s+(\\d+)")
                .matcher(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
        assertTrue(m.find());
        int vc = Integer.parseInt(m.group(1));
        for (BlockDef d : BlockRegistry.standard().all()) assertTrue(d.id + " since " + d.since, d.since <= vc + 1);
    }

    /** 回读模板里的占位都能找到旋钮或文字：按默认值读出来不能剩 { }。 */
    @Test public void everySayTemplateResolves() throws Exception {
        for (boolean en : new boolean[] {false, true}) {
            SpecReadback rb = new SpecReadback(BlockRegistry.standard(), en);
            for (BlockDef d : BlockRegistry.standard().all()) {
                XinfaSpec s = XinfaSpec.parse("{\"steps\":[{\"id\":\"a\",\"b\":\"" + d.id + "\"}]}");
                String line = rb.step(s.steps().get(0));
                assertFalse(d.id + ": " + line, line.contains("{") || line.contains("}")
                        || line.contains("[") || line.contains("]"));
                assertFalse(d.id, line.trim().isEmpty());
            }
        }
    }

    @Test public void restrictBlocksCappedAtMaxLock() {
        for (BlockDef d : BlockRegistry.standard().all()) {
            if (d.effect != BlockDef.Effect.RESTRICT) continue;
            for (Param p : d.params()) {
                if (p.type == Param.Type.MINUTES) assertTrue(d.id, p.max <= BlockRegistry.MAX_LOCK_MIN);
            }
        }
        assertEquals(720, BlockRegistry.MAX_LOCK_MIN);
    }

    @Test(expected = IllegalStateException.class)
    public void duplicateIdRejected() {
        BlockRegistry r = new BlockRegistry();
        r.add(BlockDef.flow("flow.x").name("x", "x").build());
        r.add(BlockDef.flow("flow.x").name("y", "y").build());
    }

    @Test(expected = IllegalStateException.class)
    public void badIdRejected() {
        BlockDef.flow("Flow X").name("x", "x").build();
    }

    /** 要弹窗的都写明要悬浮窗权限；发通知的写明通知权限（targetSdk 34 要运行时申请）。 */
    @Test public void permissionsDeclared() {
        for (BlockDef d : BlockRegistry.standard().all()) {
            if (d.category == BlockDef.Category.UI) assertEquals(d.id, "overlay", d.permission);
        }
        assertEquals("notification", BlockRegistry.standard().get("phone.notify").permission);
    }
}
