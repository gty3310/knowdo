package com.ti.tasktimer.engine.block;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** 用到屏幕监测的心法从积木定义里自动认出（免监测任务里默认停，NoGuardXinfa）。 */
public class ScreenWatchTest {

    private final BlockRegistry reg = BlockRegistry.standard();

    private static XinfaSpec spec(String triggers, String steps) throws Exception {
        return XinfaSpec.parse("{\"v\":1,\"id\":\"u1\",\"name\":\"试\",\"body\":\"\",\"mode\":\"live\",\"rev\":1,"
                + "\"triggers\":[" + triggers + "],\"steps\":[" + steps + "]}");
    }

    /** 读前台软件或微信屏幕的触发和条件一律标了「看屏幕」：以后新加一块忘了标，这里报出来。 */
    @Test public void screenReadingTriggersAndChecksAreMarked() {
        List<String> missing = new ArrayList<>();
        for (BlockDef d : reg.all()) {
            boolean reads = d.role == BlockDef.Role.TRIGGER || d.role == BlockDef.Role.CHECK;
            boolean screenPerm = "accessibility".equals(d.permission) || "one_video".equals(d.permission);
            if (reads && screenPerm && !d.watchesScreen) missing.add(d.id);
        }
        assertEquals("这些积木读屏幕却没标 watchesScreen：" + missing, 0, missing.size());
    }

    /** 只管动作的（盖住、锁定、回桌面）不算看屏幕。 */
    @Test public void actionsNeverWatch() {
        for (BlockDef d : reg.all()) {
            if (d.role == BlockDef.Role.ACTION) assertFalse(d.id, d.watchesScreen);
        }
    }

    @Test public void guardVerdictBlocksAreMarked() {
        for (String id : Arrays.asList("cond.focus_ratio", "cond.drift_count", "trigger.drift",
                "trigger.grace_end", "cond.lasted")) {
            assertTrue(id, reg.get(id).watchesScreen);
        }
    }

    @Test public void timeAndCardOnlyDoesNotWatch() throws Exception {
        XinfaSpec s = spec("{\"id\":\"t1\",\"b\":\"trigger.daily\",\"p\":{\"at\":\"22:00\"}}",
                "{\"id\":\"s1\",\"b\":\"act.lock_until\",\"p\":{\"until\":\"06:00\"}}");
        assertFalse(ScreenWatch.uses(s, reg));
    }

    @Test public void screenTriggerWatches() throws Exception {
        XinfaSpec s = spec("{\"id\":\"t1\",\"b\":\"trigger.app_open\",\"p\":{\"class\":\"video\"}}",
                "{\"id\":\"s1\",\"b\":\"phone.vibrate\"}");
        assertEquals(Arrays.asList("trigger.app_open"), ScreenWatch.blocks(s, reg));
    }

    @Test public void screenStepInsideElseBranchWatches() throws Exception {
        assertTrue(ScreenWatch.uses(XinfaSpec.parse(Fixtures.BEDTIME), reg)); // cond.using_class 在主线
        XinfaSpec s = spec("{\"id\":\"t1\",\"b\":\"trigger.daily\",\"p\":{\"at\":\"22:00\"}}",
                "{\"id\":\"s1\",\"b\":\"cond.timer_running\"},"
                + "{\"id\":\"s2\",\"b\":\"flow.if\",\"when\":{\"ref\":\"s1.ok\",\"op\":\"==\",\"value\":true},"
                + "\"then\":[{\"id\":\"s3\",\"b\":\"phone.vibrate\"}],"
                + "\"else\":[{\"id\":\"s4\",\"b\":\"ai.screen_drift\"}]}");
        assertEquals(Arrays.asList("ai.screen_drift"), ScreenWatch.blocks(s, reg));
    }

    @Test public void nullAndUnknownBlocksAreSafe() throws Exception {
        assertFalse(ScreenWatch.uses(null, reg));
        XinfaSpec s = spec("{\"id\":\"t1\",\"b\":\"trigger.from_future\"}", "");
        assertFalse(ScreenWatch.uses(s, reg));
    }
}
