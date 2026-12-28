package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import com.ti.tasktimer.engine.block.BlockRunner.Result;
import com.ti.tasktimer.engine.block.BlockRunner.Run;
import com.ti.tasktimer.engine.block.BlockRunner.State;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class BlockRunnerTest {

    /** 假时钟、假执行器：每块积木的结果由测试预先写好。 */
    static class Fake implements BlockRunner.Executor, BlockRunner.Listener, BlockRunner.Clock {
        long now = 1_000_000L;
        long nanos = 0;
        final Map<String, Result> results = new HashMap<>();
        final List<String> ran = new ArrayList<>();
        final List<String> ended = new ArrayList<>();

        @Override public Result run(SpecStep step, BlockDef def, Run run) {
            ran.add(step.id());
            Result r = results.get(step.id());
            if (r == null) {
                if (def.role == BlockDef.Role.WAIT) return Result.waitAnswer("ui", now + 600_000);
                return Result.ok();
            }
            if (r.kind == Result.Kind.FAIL && "throw".equals(r.reason)) throw new IllegalStateException("boom");
            return r;
        }

        @Override public void onStep(Run run, SpecStep step, Result result) { }

        @Override public void onEnd(Run run) { ended.add(run.state() + "@" + run.endStep()); }

        @Override public long now() { return now; }

        @Override public long nanos() { return nanos; }
    }

    private static BlockRunner runner(Fake f) {
        return new BlockRunner(BlockRegistry.standard(), f, f, f);
    }

    private static XinfaSpec spec(String json) throws Exception {
        return XinfaSpec.parse(json);
    }

    @Test public void waitsForCardThenFinishes() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", null);
        assertEquals(State.WAITING, r.state());
        assertEquals("s2", r.waitStep());
        br.answer(r, "s2", new JSONObject().put("text", "明天考试，再看十分钟笔记").put("chars", 11));
        assertEquals("s3", r.waitStep()); // 审理由也要等 AI
        br.answer(r, "s3", new JSONObject().put("ok", true).put("say", "好"));
        assertEquals(State.DONE, r.state());
        assertEquals("[s1, s2, s3, s5]", f.ran.toString()); // 走了 then，没走 else
        assertEquals("明天考试，再看十分钟笔记", r.output("s2", "text"));
    }

    @Test public void elseBranchWhenNotPassed() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", null);
        br.answer(r, "s2", new JSONObject().put("text", "随便看看"));
        br.answer(r, "s3", new JSONObject().put("ok", false));
        assertEquals(State.DONE, r.state());
        assertTrue(f.ran.contains("s6"));
        assertFalse(f.ran.contains("s5"));
    }

    @Test public void checkStopsWhenNotReferenced() throws Exception {
        Fake f = new Fake();
        f.results.put("s1", Result.no("not_using"));
        Run r = runner(f).start(spec(Fixtures.BEDTIME), "r1", null);
        assertEquals(State.STOPPED, r.state());
        assertEquals("s1", r.endStep());
        assertEquals("not_using", r.reason());
    }

    /** 动作回 NO（如熄屏不许震）只跳过这一步，后面照跑，整条照常结束（设计 4.3）。 */
    @Test public void actionNoSkipsOnlyThatStep() throws Exception {
        Fake f = new Fake();
        String json = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],"
                + "\"steps\":[{\"id\":\"v\",\"b\":\"phone.vibrate\"},{\"id\":\"n\",\"b\":\"write.ledger\"}]}";
        f.results.put("v", Result.no("screen_off_quiet"));
        Run r = runner(f).start(spec(json), "r1", null);
        assertEquals(State.DONE, r.state());
        assertEquals("[v, n]", f.ran.toString());
    }

    /** 条件和冷却回 NO 仍然整条停下。 */
    @Test public void checkOrCooldownNoStillStops() throws Exception {
        String json = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],"
                + "\"steps\":[{\"id\":\"c\",\"b\":\"flow.cooldown\"},{\"id\":\"n\",\"b\":\"write.ledger\"}]}";
        Fake f = new Fake();
        f.results.put("c", Result.no("cooling"));
        Run r = runner(f).start(spec(json), "r1", null);
        assertEquals(State.STOPPED, r.state());
        assertEquals("c", r.endStep());
        assertFalse(f.ran.contains("n"));
        String cond = json.replace("flow.cooldown", "cond.timer_running");
        Fake g = new Fake();
        g.results.put("c", Result.no("no_timer"));
        Run r2 = runner(g).start(spec(cond), "r2", null);
        assertEquals(State.STOPPED, r2.state());
    }

    /** 被「如果」引用的条件不成立也不停，交给「如果」分路（设计 4.1 补充）。 */
    @Test public void checkFeedingIfDoesNotStop() throws Exception {
        Fake f = new Fake();
        f.results.put("s4", Result.no("below"));
        f.results.put("s7", Result.ok());
        f.results.put("s6", Result.ok());
        f.results.put("s8", Result.ok());
        JSONObject o = BuiltinSpecs.template(BuiltinSpecs.DISTRACT_SHADOW, null);
        Run r = runner(f).start(XinfaSpec.parse(o.toString()), "r1", null);
        assertEquals(State.DONE, r.state());
        assertEquals("[s1, s2, s3, s4, s7, s8]", f.ran.toString());
        assertEquals(Boolean.FALSE, r.output("s4", "ok"));
        // 占比低：走 then
        f.ran.clear();
        f.results.put("s4", Result.ok());
        r = runner(f).start(XinfaSpec.parse(o.toString()), "r2", null);
        assertEquals("[s1, s2, s3, s4, s6]", f.ran.toString());
    }

    /** 没有「如果」引用时，审理由没过关就停（只在过关时继续）。 */
    @Test public void notPassedStopsWithoutIf() throws Exception {
        Fake f = new Fake();
        String json = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"a\",\"b\":\"ui.reason\"},{\"id\":\"b\",\"b\":\"ai.review_reason\"},"
                + "{\"id\":\"c\",\"b\":\"phone.vibrate\"}]}";
        BlockRunner br = runner(f);
        Run r = br.start(spec(json), "r1", null);
        br.answer(r, "a", new JSONObject().put("text", "x"));
        br.answer(r, "b", new JSONObject().put("ok", false));
        assertEquals(State.STOPPED, r.state());
        assertEquals("not_passed", r.reason());
        assertFalse(f.ran.contains("c"));
    }

    @Test public void expiresWhenNobodyAnswers() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", null);
        br.timeout(r); // 还没到点：不理
        assertEquals(State.WAITING, r.state());
        f.now += 600_001;
        br.timeout(r);
        assertEquals(State.EXPIRED, r.state());
        assertEquals("[EXPIRED@s2]", f.ended.toString());
        // 过期后回答不起作用
        br.answer(r, "s2", new JSONObject());
        assertEquals(State.EXPIRED, r.state());
    }

    @Test public void lateAnswerAfterDeadlineExpires() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", null);
        f.now += 700_000;
        br.answer(r, "s2", new JSONObject().put("text", "x"));
        assertEquals(State.EXPIRED, r.state());
    }

    @Test public void waitStepContinuesOnTimeout() throws Exception {
        Fake f = new Fake();
        String json = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"w\",\"b\":\"flow.wait\"},{\"id\":\"v\",\"b\":\"phone.vibrate\"}]}";
        f.results.put("w", Result.waitUntil(f.now + 300_000));
        BlockRunner br = runner(f);
        Run r = br.start(spec(json), "r1", null);
        assertEquals(State.WAITING, r.state());
        f.now += 300_000;
        br.timeout(r);
        assertEquals(State.DONE, r.state());
        assertTrue(f.ran.contains("v"));
    }

    /** 等待中「杀进程」：存成 JSON 再读回来，能接着走。 */
    @Test public void survivesProcessDeath() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", new JSONObject().put("from", "t1"));
        br.answer(r, "s2", new JSONObject().put("text", "急事"));
        String saved = r.toJson().toString();

        Fake f2 = new Fake();
        f2.now = f.now + 1000;
        BlockRunner br2 = runner(f2);
        Run back = Run.fromJson(new JSONObject(saved));
        br2.resume(back); // 条件重查：s1 仍成立
        assertEquals(State.WAITING, back.state());
        assertEquals("s3", back.waitStep());
        assertEquals("[s1]", f2.ran.toString());
        assertEquals("急事", back.output("s2", "text"));
        assertEquals("t1", back.trigger.optString("from"));
        br2.answer(back, "s3", new JSONObject().put("ok", true));
        assertEquals(State.DONE, back.state());
    }

    /** 恢复时条件已经不成立（比如早上了、不在用那个软件了）：不再弹昨晚的卡。 */
    @Test public void resumeRechecksGates() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", null);
        Run back = Run.fromJson(new JSONObject(r.toJson().toString()));
        f.results.put("s1", Result.no("left_app"));
        br.resume(back);
        assertEquals(State.STOPPED, back.state());
        assertEquals("left_app", back.reason());
    }

    @Test public void resumeAfterDeadlineExpires() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", null);
        Run back = Run.fromJson(new JSONObject(r.toJson().toString()));
        f.now += 3_600_000;
        br.resume(back);
        assertEquals(State.EXPIRED, back.state());
    }

    /** 跑到一半改了心法：这一次仍按开始时的那版走完。 */
    @Test public void revLockedAtStart() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", null);
        assertEquals(7, r.rev);
        assertTrue(r.specJson.contains("\"rev\":7"));
    }

    @Test public void executorExceptionIsFail() throws Exception {
        Fake f = new Fake();
        f.results.put("s1", Result.fail("throw"));
        Run r = runner(f).start(spec(Fixtures.BEDTIME), "r1", null);
        assertEquals(State.FAILED, r.state());
        assertTrue(r.reason(), r.reason().contains("boom"));
    }

    @Test public void waitNeedsAFutureDeadline() throws Exception {
        Fake f = new Fake();
        f.results.put("s2", Result.waitAnswer("ui", f.now));
        Run r = runner(f).start(spec(Fixtures.BEDTIME), "r1", null);
        assertEquals(State.FAILED, r.state());
        assertEquals("bad_wait_deadline", r.reason());
    }

    @Test public void extendWaitFromShown() throws Exception {
        Fake f = new Fake();
        BlockRunner br = runner(f);
        Run r = br.start(spec(Fixtures.BEDTIME), "r1", null);
        f.now += 500_000;
        br.extendWait(r, "s2", f.now + 600_000);
        f.now += 200_000; // 原截止已过，延长后的没过
        br.timeout(r);
        assertEquals(State.WAITING, r.state());
        br.extendWait(r, "s9", f.now + 1); // 不是在等这一步：不理
        assertEquals(State.WAITING, r.state());
    }

    @Test public void runawayComputationFails() throws Exception {
        Fake f = new Fake() {
            @Override public long nanos() { return nanos += 3_000_000_000L; }
        };
        String json = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"a\",\"b\":\"phone.vibrate\"},{\"id\":\"b\",\"b\":\"phone.vibrate\"},"
                + "{\"id\":\"c\",\"b\":\"phone.vibrate\"}]}";
        Run r = runner(f).start(spec(json), "r1", null);
        assertEquals(State.FAILED, r.state());
        assertEquals("too_long", r.reason());
    }

    private static final String WAIT_SPEC = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
            + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
            + "{\"id\":\"g\",\"b\":\"cond.timer_running\"},"
            + "{\"id\":\"w\",\"b\":\"flow.wait\"},{\"id\":\"v\",\"b\":\"phone.vibrate\"}]}";

    /** 「等一会儿」被杀后醒来：刚过点、条件还成立 → 接着走（设计 4.2 第 6 条）。 */
    @Test public void waitResumesWhenSlightlyLate() throws Exception {
        Fake f = new Fake();
        f.results.put("w", Result.waitUntil(f.now + 300_000));
        Run r = runner(f).start(spec(WAIT_SPEC), "r1", null);
        Run back = Run.fromJson(new JSONObject(r.toJson().toString()));
        f.now += 300_000 + 60_000;
        runner(f).resume(back);
        assertEquals(State.DONE, back.state());
        assertTrue(f.ran.contains("v"));
    }

    @Test public void waitStopsWhenGateNoLongerHolds() throws Exception {
        Fake f = new Fake();
        f.results.put("w", Result.waitUntil(f.now + 300_000));
        Run r = runner(f).start(spec(WAIT_SPEC), "r1", null);
        Run back = Run.fromJson(new JSONObject(r.toJson().toString()));
        f.now += 300_000 + 60_000;
        f.results.put("g", Result.no("no_timer"));
        runner(f).resume(back);
        assertEquals(State.STOPPED, back.state());
        assertFalse(f.ran.contains("v"));
    }

    @Test public void waitExpiresWhenTooLate() throws Exception {
        Fake f = new Fake();
        f.results.put("w", Result.waitUntil(f.now + 300_000));
        Run r = runner(f).start(spec(WAIT_SPEC), "r1", null);
        Run back = Run.fromJson(new JSONObject(r.toJson().toString()));
        f.now += 300_000 + BlockRunner.LATE_MS + 1;
        runner(f).resume(back);
        assertEquals(State.EXPIRED, back.state());
        assertFalse(f.ran.contains("v"));
    }

    /** 手机上每步十几毫秒也不能误杀（复查第 1 条）。 */
    @Test public void slowStepsAreFine() throws Exception {
        Fake f = new Fake() {
            @Override public long nanos() { return nanos += 15_000_000L; }
        };
        JSONObject o = BuiltinSpecs.template(BuiltinSpecs.DISTRACT_SHADOW, null);
        f.results.put("s4", Result.ok());
        f.results.put("s6", Result.ok());
        Run r = runner(f).start(XinfaSpec.parse(o.toString()), "r1", null);
        assertEquals(State.DONE, r.state());
    }
}
