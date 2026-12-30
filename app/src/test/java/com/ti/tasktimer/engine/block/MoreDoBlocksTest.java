package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import com.ti.tasktimer.engine.block.BlockRunner.Result;
import com.ti.tasktimer.engine.block.BlockRunner.Run;
import com.ti.tasktimer.engine.block.BlockRunner.State;
import com.ti.tasktimer.engine.block.blocks.TaskBlocks;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** 4e 后半：动任务要先有人点过、写进日记的确认卡、AI 总结断网就失败（11.16）。 */
public class MoreDoBlocksTest {

    private static final BlockRegistry REG = BlockRegistry.standard();
    private static final SpecValidator V = new SpecValidator(REG, Integer.MAX_VALUE);

    private static JSONObject step(String id, String b) throws Exception {
        return new JSONObject().put("id", id).put("b", b);
    }

    private static XinfaSpec spec(JSONArray steps) throws Exception {
        JSONObject o = new JSONObject(BuiltinSpecs.blank("x", "x")).put("mode", "live");
        o.put("triggers", new JSONArray().put(step("t1", "trigger.daily")));
        o.put("steps", steps);
        return XinfaSpec.parse(o.toString());
    }

    private static boolean needsTap(XinfaSpec s) {
        return V.validate(s).has(SpecValidator.Code.NEEDS_USER_TAP);
    }

    @Test public void movingATaskNeedsACardTheUserAnswers() throws Exception {
        for (String b : TaskBlocks.NEEDS_TAP) {
            assertTrue(b, needsTap(spec(new JSONArray().put(step("s1", b)))));
            assertFalse(b, needsTap(spec(new JSONArray().put(step("s0", "ui.options")).put(step("s1", b)))));
            // 聊天不算（理由同 6.3）；只给看的「读一段字」也不算
            assertTrue(b, needsTap(spec(new JSONArray().put(step("s0", "ui.chat")).put(step("s1", b)))));
            assertTrue(b, needsTap(spec(new JSONArray().put(step("s0", "ui.read")).put(step("s1", b)))));
        }
        // 新建、排进今天、打开今日安排不用
        assertFalse(needsTap(spec(new JSONArray().put(step("s1", "task.create")))));
        assertFalse(needsTap(spec(new JSONArray().put(step("s1", "task.schedule")))));
        assertFalse(needsTap(spec(new JSONArray().put(step("s1", "task.plan")))));
    }

    @Test public void aCardInOnlyOneBranchDoesNotCount() throws Exception {
        JSONObject iff = step("s1", "flow.if")
                .put("when", new JSONObject().put("ref", "s0.ok").put("op", "==").put("value", true))
                .put("then", new JSONArray().put(step("s2", "ui.card")));
        JSONArray steps = new JSONArray().put(step("s0", "cond.timer_running")).put(iff).put(step("s3", "task.pause"));
        assertTrue(needsTap(spec(steps)));
        iff.put("else", new JSONArray().put(step("s4", "ui.reason")));
        assertFalse(needsTap(spec(new JSONArray().put(step("s0", "cond.timer_running")).put(iff).put(step("s3", "task.pause")))));
        // 分支里自己先点过也行
        JSONObject inside = step("s1", "flow.if")
                .put("when", new JSONObject().put("ref", "s0.ok").put("op", "==").put("value", true))
                .put("then", new JSONArray().put(step("s2", "ui.pick_time")).put(step("s5", "task.done")));
        assertFalse(needsTap(spec(new JSONArray().put(step("s0", "cond.timer_running")).put(inside))));
    }

    @Test public void theLibraryWontPlaceItBeforeACard() throws Exception {
        XinfaSpec s = spec(new JSONArray().put(step("s0", "write.ledger")));
        assertEquals(SpecScope.Problem.NEEDS_TAP,
                SpecScope.placeProblem(REG, s, SpecEdit.Pos.top("steps", 1), REG.get("task.start")));
        assertNull(SpecScope.placeProblem(REG, s, SpecEdit.Pos.top("steps", 1), REG.get("task.plan")));
        XinfaSpec t = spec(new JSONArray().put(step("s0", "ui.self_ask")));
        assertNull(SpecScope.placeProblem(REG, t, SpecEdit.Pos.top("steps", 1), REG.get("task.start")));
        assertEquals(SpecScope.Problem.NEEDS_TAP,
                SpecScope.placeProblem(REG, t, SpecEdit.Pos.top("steps", 0), REG.get("task.start")));
    }

    @Test public void editCannotTouchTheEndTierOrGuard() {
        BlockDef d = REG.get("task.edit");
        assertNotNull(d.param("title"));
        assertNotNull(d.param("minutes"));
        assertNotNull(d.param("day"));
        assertNotNull(d.param("priority"));
        assertEquals(4, d.params().size());
    }

    @Test public void editMustChangeSomething() throws Exception {
        JSONObject e = step("s1", "task.edit").put("p", new JSONObject().put("day", "keep"));
        assertTrue(V.validate(spec(new JSONArray().put(step("s0", "ui.card")).put(e))).has(SpecValidator.Code.BLOCK_RULE));
        e.put("p", new JSONObject().put("day", "keep").put("minutes", 20));
        assertTrue(V.validate(spec(new JSONArray().put(step("s0", "ui.card")).put(e))).ok());
    }

    /** 点「不要」只是这一步不写，不让整条停下：产出不叫 ok。 */
    @Test public void skippingTheDiaryDoesNotStopTheRule() throws Exception {
        assertNull(REG.get("write.diary").output("ok"));
        BlockRunnerTest.Fake f = new BlockRunnerTest.Fake();
        BlockRunner br = new BlockRunner(REG, f, f, f);
        Run r = br.start(spec(new JSONArray().put(step("s1", "write.diary")).put(step("s2", "write.ledger"))), "r1", null);
        assertEquals(State.WAITING, r.state());
        br.answer(r, "s1", new JSONObject().put("added", false));
        assertEquals(State.DONE, r.state());
        assertTrue(f.ran.contains("s2"));
    }

    @Test public void summaryFailsWhenOffline() throws Exception {
        assertEquals(BlockDef.Offline.FAIL, REG.get("ai.summary").offline);
        BlockRunnerTest.Fake f = new BlockRunnerTest.Fake();
        f.results.put("s1", Result.waitAnswer("ai", f.now + 60_000));
        BlockRunner br = new BlockRunner(REG, f, f, f);
        Run r = br.start(spec(new JSONArray().put(step("s1", "ai.summary")).put(step("s2", "write.ledger"))), "r1", null);
        br.failWait(r, "s2", "ai_offline"); // 不是正在等的那一步：不理
        assertEquals(State.WAITING, r.state());
        br.failWait(r, "s1", "ai_offline");
        assertEquals(State.FAILED, r.state());
        assertEquals("ai_offline", r.reason());
        assertFalse(f.ran.contains("s2"));
    }

    @Test public void summaryOfCalendarTitlesStaysOutside() throws Exception {
        JSONArray steps = new JSONArray()
                .put(step("s1", "data.calendar"))
                .put(step("s2", "ai.summary").put("t", new JSONObject().put("input", "{s1.next}")))
                .put(step("s3", "flow.if")
                        .put("when", new JSONObject().put("ref", "s2.summary").put("op", "==").put("value", "上课"))
                        .put("then", new JSONArray().put(step("s4", "task.create"))));
        assertTrue(V.validate(spec(steps)).has(SpecValidator.Code.UNTRUSTED_DRIVES_ACTION));
    }

    @Test public void screenDriftOnlyReadsAndNeedsNoPicture() {
        BlockDef d = REG.get("ai.screen_drift");
        assertEquals(BlockDef.Role.CHECK, d.role);
        assertFalse(d.hasPrompt());
        assertNotNull(d.output("has"));
    }
}
