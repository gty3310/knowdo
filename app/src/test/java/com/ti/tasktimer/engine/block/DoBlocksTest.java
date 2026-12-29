package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** 4e 的新积木：接着跑（绕圈、层数）、新建任务、存一个数字、响铃（11.16、11.18）。 */
public class DoBlocksTest {

    private static final BlockRegistry REG = BlockRegistry.standard();
    private static final SpecValidator V = new SpecValidator(REG, Integer.MAX_VALUE);

    /** 每天 22:00 → 大窗 →（可选）接着跑 target。 */
    private static String spec(String id, String target, String mode) throws Exception {
        JSONObject o = new JSONObject(BuiltinSpecs.blank(id, id)).put("mode", mode);
        o.put("triggers", new JSONArray().put(new JSONObject().put("id", "t1").put("b", "trigger.daily")));
        JSONArray steps = new JSONArray().put(new JSONObject().put("id", "s1").put("b", "ui.card"));
        if (target != null) {
            steps.put(new JSONObject().put("id", "s2").put("b", "flow.chain")
                    .put("p", new JSONObject().put("target", target)));
        }
        o.put("steps", steps);
        return o.toString();
    }

    private static SpecDiff.Lookup lookup(Map<String, String> m) {
        return m::get;
    }

    @Test public void chainLoopsAndDepth() throws Exception {
        Map<String, String> m = new HashMap<>();
        m.put("b", spec("b", "c", "live"));
        m.put("c", spec("c", "d", "live"));
        m.put("d", spec("d", null, "live"));
        XinfaSpec a = XinfaSpec.parse(spec("a", "b", "live"));
        assertNull(SpecChain.check(a, lookup(m))); // a→b→c→d：3 层，可以
        m.put("d", spec("d", "e", "live"));
        m.put("e", spec("e", null, "live"));
        assertEquals(SpecChain.Problem.TOO_DEEP, SpecChain.check(a, lookup(m))); // 再接 e 就太深
        m.put("c", spec("c", "a", "live"));
        assertEquals(SpecChain.Problem.LOOP, SpecChain.check(a, lookup(m))); // 绕回 a
        assertEquals(SpecChain.Problem.LOOP, SpecChain.check(XinfaSpec.parse(spec("a", "a", "live")), lookup(m)));
        // 目标不存在不算问题（跑的时候那一步回 NO）
        assertNull(SpecChain.check(XinfaSpec.parse(spec("a", "nobody", "live")), lookup(m)));
        assertNull(SpecChain.check(XinfaSpec.parse(spec("a", "b", "live")), null));
    }

    @Test public void chainAtRun() {
        assertNull(SpecChain.atRun(Collections.<String>emptyList(), "a", "b"));
        assertNull(SpecChain.atRun(Arrays.asList("a", "b"), "c", "d")); // d 在第 3 层
        assertEquals(SpecChain.Problem.TOO_DEEP, SpecChain.atRun(Arrays.asList("a", "b", "c"), "d", "e"));
        assertEquals(SpecChain.Problem.LOOP, SpecChain.atRun(Arrays.asList("a"), "b", "a"));
        assertEquals(SpecChain.Problem.LOOP, SpecChain.atRun(Collections.<String>emptyList(), "a", "a"));
    }

    @Test public void validatorReportsTheLoopAndAnEmptyTarget() throws Exception {
        Map<String, String> m = new HashMap<>();
        m.put("b", spec("b", "a", "live"));
        SpecValidator.Result r = V.validate(XinfaSpec.parse(spec("a", "b", "live")), lookup(m));
        assertTrue(r.issues.toString(), r.has(SpecValidator.Code.CHAIN_LOOP));
        assertFalse(r.needsUpdate());
        assertTrue(V.validate(XinfaSpec.parse(spec("a", "b", "live")), lookup(new HashMap<String, String>())).ok());
        assertTrue(V.validate(XinfaSpec.parse(spec("a", "", "live"))).has(SpecValidator.Code.BLOCK_RULE));
        assertEquals(Arrays.asList("b"), SpecChain.targets(XinfaSpec.parse(spec("a", "b", "live"))));
    }

    /** 「接着跑」的目标含锁定类积木时，这一条也算含（11.15）：先把目标改成草稿也降不了级。 */
    @Test public void chainTargetWithRestrictCounts() throws Exception {
        JSONObject locker = new JSONObject(spec("b", null, "live"));
        locker.getJSONArray("steps").put(new JSONObject().put("id", "s9").put("b", "act.cover"));
        Map<String, String> m = new HashMap<>();
        m.put("b", locker.toString());
        assertTrue(new SpecDiff(REG, m::get).hasRestrict(XinfaSpec.parse(spec("a", "b", "live"))));
        assertFalse(new SpecDiff(REG, m::get).hasRestrict(XinfaSpec.parse(spec("a", null, "live"))));
    }

    @Test public void taskCreateDefaultsAndBounds() throws Exception {
        BlockDef d = REG.get("task.create");
        assertEquals(BlockDef.Effect.WRITE, d.effect);
        assertEquals(BlockDef.Category.TASK, d.category);
        assertNotNull(d.param("title").check(""));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 81; i++) b.append('字');
        assertNotNull(d.param("title").check(b.toString()));
        assertNull(d.param("title").check(b.substring(1)));
        assertNotNull(d.param("minutes").check(241));
        SpecReadback rb = new SpecReadback(REG, false);
        XinfaSpec s = XinfaSpec.parse("{\"steps\":[{\"id\":\"a\",\"b\":\"task.create\",\"p\":{\"title\":\"读书\",\"day\":\"none\"}}]}");
        assertEquals("新建任务「读书」，30 分钟，不定日子", rb.step(s.steps().get(0)));
    }

    /** 外来内容（日历标题这类）不能拿来新建任务：和别的动任务的积木一样，校验器拦（6.3）。 */
    @Test public void untrustedTextCannotNameATask() throws Exception {
        // 还没有自带的外来内容积木（4d 的读日历这类还没做），这里登记一块假的
        BlockRegistry reg = new BlockRegistry();
        com.ti.tasktimer.engine.block.blocks.TriggerBlocks.register(reg);
        com.ti.tasktimer.engine.block.blocks.TaskBlocks.register(reg);
        reg.add(BlockDef.action("data.fake_cal", BlockDef.Category.READ).name("假日历", "fake")
                .output(Output.text("title", "标题", "title")).untrusted().build());
        JSONObject o = new JSONObject(spec("a", null, "live"));
        o.put("steps", new JSONArray()
                .put(new JSONObject().put("id", "s1").put("b", "data.fake_cal"))
                .put(new JSONObject().put("id", "s2").put("b", "task.create")
                        .put("p", new JSONObject().put("title", "{s1.title}"))));
        SpecValidator.Result r = new SpecValidator(reg, Integer.MAX_VALUE).validate(XinfaSpec.parse(o.toString()));
        assertTrue(r.issues.toString(), r.has(SpecValidator.Code.UNTRUSTED_DRIVES_ACTION));
    }

    @Test public void ringAndVarBounds() {
        assertNotNull(REG.get("phone.ring").param("sec").check(61));
        assertNotNull(REG.get("phone.ring").param("sec").check(2));
        assertNull(REG.get("phone.ring").param("sec").check(60));
        assertNotNull(REG.get("write.var").param("value").check(100001));
        assertNull(REG.get("write.var").param("value").check(-5));
    }

    /** 回读说出目标的名字；还没选、找不到了也明说（#47 复查）。 */
    @Test public void chainReadbackNamesTheTarget() throws Exception {
        SpecReadback rb = new SpecReadback(REG, false);
        XinfaSpec s = XinfaSpec.parse(spec("a", "b", "live"));
        SpecStep st = SpecScope.find(s, "s2");
        try {
            SpecReadback.setTargetNames(id -> "b".equals(id) ? "晚间收束" : null);
            assertEquals("接着跑「晚间收束」", rb.step(st));
            assertTrue(rb.text(s).contains("接着跑「晚间收束」"));
            assertEquals("接着跑另一条心法（那一条找不到了）",
                    rb.step(SpecScope.find(XinfaSpec.parse(spec("a", "zz", "live")), "s2")));
            assertEquals("接着跑另一条心法（还没选）",
                    rb.step(SpecScope.find(XinfaSpec.parse(spec("a", "", "live")), "s2")));
        } finally {
            SpecReadback.setTargetNames(null);
        }
        assertEquals("接着跑「b」", rb.step(st)); // 没装名字时退回 id
    }

    @Test public void internalNamesCannotBeWritten() {
        assertNotNull(REG.get("write.var").param("name").check("_acted_at"));
    }
}
