package com.ti.tasktimer.engine.block;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

/**
 * 走积木的状态机（设计 XINFA-BLOCKS 4.2）：会停下来等人、能存盘、能恢复。
 *
 * 只算下一步，不碰系统：每块积木真正做什么由 Executor 决定（第 2 步在 Android 那边接上），
 * 结果和存盘由调用方经 Listener / Run.toJson 处理。规则：
 * 1. 每块积木只返回 OK / NO / WAIT / FAIL；执行器抛异常也算 FAIL，不吞
 * 2. 每次等待都必须有截止时间：弹窗等人到点没回应就 EXPIRED；「等一会儿」到点就接着走
 * 3. 连续执行有上限（MAX_STEPS 步；MAX_NANOS 时长只防卡死，含读库、记账），超了 FAIL
 * 4. 没有往回跳，没有循环
 * 5. 运行开始时锁定心法 JSON（Run.specJson）；跑到一半用户改了心法，这一次仍按旧版走完
 * 6. 进程被杀后恢复：先看过没过期，再把之前过了的条件重查一遍，免得第二天早上弹出昨晚的卡
 * 7. 条件积木不成立：后面有「如果」引用它就记 ok=false 接着走，没有就 STOPPED
 * 纯 Java。
 */
public final class BlockRunner {

    public enum State { RUNNING, WAITING, DONE, STOPPED, EXPIRED, FAILED }

    public static final int MAX_STEPS = 200;
    /** 5 秒兜底（设计 4.2 第 3 条，复查后改）：手机上每步读库记账就要十几毫秒，原定 50 毫秒会误杀。 */
    public static final long MAX_NANOS = 5_000_000_000L;
    /** 「等一会儿」进程没了、醒来时过点超过这么久：不接着做，算过期（设计 4.2 第 6 条）。 */
    public static final long LATE_MS = 15 * 60_000L;
    /** 一次等待最长等多久；再长的等待（如锁到早上）不靠运行挂着，由动作自己管。 */
    public static final long MAX_WAIT_MS = 12 * 60 * 60 * 1000L;

    /** 一块积木执行一次的结果。 */
    public static final class Result {
        public enum Kind { OK, NO, WAIT, FAIL }

        public final Kind kind;
        public final JSONObject outputs;
        public final String reason;
        /** WAIT：等什么（"ui" 等用户回答，"time" 等时间到，"ai" 等 AI 回话）。 */
        public final String waitFor;
        /** WAIT：最晚等到几点（epoch ms）。 */
        public final long until;
        /** WAIT：到点了算接着走（等一会儿），还是算过期（弹窗没人理）。 */
        public final boolean continueOnTimeout;

        private Result(Kind kind, JSONObject outputs, String reason, String waitFor, long until,
                       boolean continueOnTimeout) {
            this.kind = kind;
            this.outputs = outputs == null ? new JSONObject() : outputs;
            this.reason = reason;
            this.waitFor = waitFor;
            this.until = until;
            this.continueOnTimeout = continueOnTimeout;
        }

        public static Result ok() { return new Result(Kind.OK, null, null, null, 0, false); }

        public static Result ok(JSONObject outputs) { return new Result(Kind.OK, outputs, null, null, 0, false); }

        public static Result no(String reason) { return new Result(Kind.NO, null, reason, null, 0, false); }

        /** 不成立，但带着产出（如「今天第几次」），后面的「如果」还能比。 */
        public static Result no(String reason, JSONObject outputs) {
            return new Result(Kind.NO, outputs, reason, null, 0, false);
        }

        public static Result fail(String reason) { return new Result(Kind.FAIL, null, reason, null, 0, false); }

        /** 等用户回答：到点没回应就过期。 */
        public static Result waitAnswer(String waitFor, long until) {
            return new Result(Kind.WAIT, null, null, waitFor, until, false);
        }

        /** 等时间到：到点就接着走。 */
        public static Result waitUntil(long until) {
            return new Result(Kind.WAIT, null, null, "time", until, true);
        }

        public String kindName() { return kind.name(); }
    }

    /** 真正执行一块积木。run 只读：取前面的产出、心法 id、当前时刻。 */
    public interface Executor {
        Result run(SpecStep step, BlockDef def, Run run) throws Exception;
    }

    /** 每一步、每次结束都报一声，调用方记账本（block_result / run_end）和存盘。 */
    public interface Listener {
        void onStep(Run run, SpecStep step, Result result);
        void onEnd(Run run);
    }

    public interface Clock {
        long now();
        long nanos();
    }

    /** 一次运行的全部状态，能整个写成 JSON 存进 runs 表、进程重启后读回来接着走。 */
    public static final class Run {
        public final String runId;
        public final String xinfa;
        public final int rev;
        public final String specJson;
        public final long startedAt;
        /** 触发时带来的信息（哪个触发、任务 id 等），给积木读。 */
        public final JSONObject trigger;
        int pc;
        State state = State.RUNNING;
        /** 已跑过步骤的产出，键是「步骤id.产出名」。 */
        final JSONObject outputs;
        /** 已经过了的条件步骤（恢复时要重查）。 */
        final JSONArray gates;
        String waitStep;
        String waitFor;
        long waitUntil;
        boolean continueOnTimeout;
        String reason;
        String endStep;

        Run(String runId, String xinfa, int rev, String specJson, long startedAt, JSONObject trigger) {
            this.runId = runId;
            this.xinfa = xinfa;
            this.rev = rev;
            this.specJson = specJson;
            this.startedAt = startedAt;
            this.trigger = trigger == null ? new JSONObject() : trigger;
            this.outputs = new JSONObject();
            this.gates = new JSONArray();
        }

        public State state() { return state; }
        public int pc() { return pc; }
        public String waitStep() { return waitStep; }
        public String waitFor() { return waitFor; }
        public long waitUntil() { return waitUntil; }
        public String reason() { return reason; }
        /** 停在哪一步结束的（STOPPED / EXPIRED / FAILED 时有）。 */
        public String endStep() { return endStep; }

        public boolean finished() {
            return state != State.RUNNING && state != State.WAITING;
        }

        /** 前面某一步的产出；取不到回 null。 */
        public Object output(String stepId, String name) {
            String k = stepId + "." + name;
            return outputs.has(k) ? outputs.opt(k) : null;
        }

        /** 全部产出的副本（键「步骤id.产出名」）。 */
        public JSONObject outputs() {
            try {
                return new JSONObject(outputs.toString());
            } catch (JSONException e) {
                return new JSONObject();
            }
        }

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("run", runId).put("xinfa", xinfa).put("rev", rev).put("spec", specJson)
                    .put("started", startedAt).put("trigger", trigger).put("pc", pc)
                    .put("state", state.name()).put("out", outputs).put("gates", gates);
            if (waitStep != null) o.put("wait_step", waitStep);
            if (waitFor != null) o.put("wait_for", waitFor);
            o.put("wait_until", waitUntil).put("cont", continueOnTimeout);
            if (reason != null) o.put("reason", reason);
            if (endStep != null) o.put("end_step", endStep);
            return o;
        }

        public static Run fromJson(JSONObject o) throws JSONException {
            Run r = new Run(o.getString("run"), o.getString("xinfa"), o.optInt("rev", 0),
                    o.getString("spec"), o.optLong("started", 0), o.optJSONObject("trigger"));
            r.pc = o.optInt("pc", 0);
            r.state = State.valueOf(o.optString("state", State.RUNNING.name()));
            JSONObject out = o.optJSONObject("out");
            if (out != null) copyInto(out, r.outputs);
            JSONArray g = o.optJSONArray("gates");
            if (g != null) for (int i = 0; i < g.length(); i++) r.gates.put(g.optString(i));
            r.waitStep = o.optString("wait_step", null);
            r.waitFor = o.optString("wait_for", null);
            r.waitUntil = o.optLong("wait_until", 0);
            r.continueOnTimeout = o.optBoolean("cont", false);
            r.reason = o.optString("reason", null);
            r.endStep = o.optString("end_step", null);
            return r;
        }
    }

    /** 时段触发探条件用的空运行（不存盘、不记账，只给条件积木读心法 id）。 */
    public static Run probeRun(XinfaSpec spec) {
        return new Run("probe", spec.id(), spec.rev(), spec.toJson(), 0, null);
    }

    /**
     * 时段探条件时，把前面条件的结果记进空运行，后面的「并且 / 或者」才看得见它们（4d）。
     * 只对 probeRun 出来的运行生效，正经的运行由 advance 自己记。
     */
    public static void probeRecord(Run r, SpecStep s, BlockDef d, Result res) {
        if (r == null || !"probe".equals(r.runId) || s == null || d == null || res == null) return;
        if (d.role == BlockDef.Role.CHECK) putBool(r, s.id(), "ok", res.kind == Result.Kind.OK);
        putOutputs(r, s.id(), res.outputs);
    }

    private final BlockRegistry registry;
    private final Executor executor;
    private final Listener listener;
    private final Clock clock;

    public BlockRunner(BlockRegistry registry, Executor executor, Listener listener, Clock clock) {
        this.registry = registry;
        this.executor = executor;
        this.listener = listener;
        this.clock = clock;
    }

    /** 开始一次运行并一直走到要等待或结束。 */
    public Run start(XinfaSpec spec, String runId, JSONObject trigger) {
        Run r = new Run(runId, spec.id(), spec.rev(), spec.toJson(), clock.now(), trigger);
        advance(r);
        return r;
    }

    /** 用户回答了 stepId 那一步（弹窗按钮、写的理由、选的时间）。不是在等这一步就不理。 */
    public void answer(Run r, String stepId, JSONObject outputs) {
        if (r.state != State.WAITING || stepId == null || !stepId.equals(r.waitStep)) return;
        if (clock.now() > r.waitUntil && !r.continueOnTimeout) {
            expire(r);
            return;
        }
        Program p = program(r);
        if (p == null) return;
        Program.Ins ins = p.at(r.pc);
        SpecStep s = ins.step;
        Result res = Result.ok(outputs);
        if (listener != null) listener.onStep(r, s, res);
        putOutputs(r, s.id(), outputs);
        clearWait(r);
        if (notPassed(registry.get(s.block()), ins, outputs)) {
            end(r, State.STOPPED, s.id(), "not_passed");
            return;
        }
        r.state = State.RUNNING;
        r.pc++;
        advance(r);
    }

    /** 等待到点了：「等一会儿」接着走，弹窗没人理就过期。还没到点不理。 */
    public void timeout(Run r) {
        if (r.state != State.WAITING || clock.now() < r.waitUntil) return;
        if (r.continueOnTimeout) {
            Program p = program(r);
            if (p == null) return;
            if (listener != null) listener.onStep(r, p.at(r.pc).step, Result.ok());
            clearWait(r);
            r.state = State.RUNNING;
            r.pc++;
            advance(r);
        } else {
            expire(r);
        }
    }

    /**
     * 进程重启后接着走：先看过没过期（过了就按 timeout 处理），没过期再把之前过了的条件重查一遍，
     * 有一个不成立就 STOPPED。还在等的继续等（调用方重新出卡、重新排时）。
     */
    public void resume(Run r) {
        if (r.state == State.RUNNING) {
            advance(r);
            return;
        }
        if (r.state != State.WAITING) return;
        boolean due = clock.now() >= r.waitUntil;
        if (due && !r.continueOnTimeout) {
            timeout(r); // 弹窗过了时限：过期
            return;
        }
        if (due && clock.now() - r.waitUntil > LATE_MS) {
            expire(r); // 「等一会儿」醒来已过点太久：不接着做
            return;
        }
        if (!recheck(r)) return;
        if (due) timeout(r); // 「等一会儿」刚过点：条件还成立才接着走
    }

    /** 给执行端用：出卡前（如 AI 说一句生成完）把前面过了的条件重查一遍；不成立就结束运行并回 false。 */
    public boolean recheckGates(Run r) {
        if (r == null || r.state != State.WAITING) return false;
        return recheck(r);
    }

    /** 把之前过了的条件重查一遍；有一个不成立就结束运行并回 false。 */
    private boolean recheck(Run r) {
        Program p = program(r);
        if (p == null) return false;
        for (int i = 0; i < r.gates.length(); i++) {
            String id = r.gates.optString(i);
            int at = p.indexOf(id);
            if (at < 0) continue;
            SpecStep s = p.at(at).step;
            BlockDef d = registry.get(s.block());
            Result res = safeRun(s, d, r);
            if (res.kind != Result.Kind.OK) {
                if (listener != null) listener.onStep(r, s, res);
                end(r, res.kind == Result.Kind.FAIL ? State.FAILED : State.STOPPED, s.id(),
                        res.reason == null ? "recheck" : res.reason);
                return false;
            }
        }
        return true;
    }

    /**
     * 改等待的截止时间（弹窗真的显示出来了，从显示那一刻重新算 10 分钟；设计 11.5）。
     * 只对正在等 stepId 的运行生效；新截止要在将来、且不超过 MAX_WAIT_MS。
     */
    public void extendWait(Run r, String stepId, long until) {
        if (r.state != State.WAITING || stepId == null || !stepId.equals(r.waitStep)) return;
        long now = clock.now();
        if (until <= now || until > now + MAX_WAIT_MS) return;
        r.waitUntil = until;
    }

    /**
     * 正在等的那一步自己失败了（AI 总结断网等，离线做法是 FAIL 的积木）：记下这一步失败，整次运行算失败。
     * 只对正在等 stepId 的运行生效。
     */
    public void failWait(Run r, String stepId, String why) {
        if (r.state != State.WAITING || stepId == null || !stepId.equals(r.waitStep)) return;
        Program p = program(r);
        if (p != null && listener != null) listener.onStep(r, p.at(r.pc).step, Result.fail(why));
        clearWait(r);
        end(r, State.FAILED, stepId, why);
    }

    /** 用户或系统收掉这次运行（心法被关、改版等）。 */
    public void stop(Run r, String why) {
        if (r.finished()) return;
        end(r, State.STOPPED, r.waitStep, why);
    }

    private void advance(Run r) {
        Program p = program(r);
        if (p == null) return;
        long t0 = clock.nanos();
        int steps = 0;
        while (r.state == State.RUNNING) {
            if (r.pc >= p.size()) {
                end(r, State.DONE, null, null);
                return;
            }
            if (++steps > MAX_STEPS || clock.nanos() - t0 > MAX_NANOS) {
                end(r, State.FAILED, null, "too_long");
                return;
            }
            Program.Ins ins = p.at(r.pc);
            if (ins.op == Program.Op.JUMP) {
                r.pc = ins.target;
                continue;
            }
            if (ins.op == Program.Op.IF) {
                r.pc = Program.test(ins.step.when(), r.outputs) ? r.pc + 1 : ins.target;
                continue;
            }
            SpecStep s = ins.step;
            BlockDef d = registry.get(s.block());
            if (d == null) {
                end(r, State.FAILED, s.id(), "unknown_block");
                return;
            }
            Result res = safeRun(s, d, r);
            if (listener != null) listener.onStep(r, s, res);
            switch (res.kind) {
                case OK:
                    if (d.role == BlockDef.Role.CHECK) {
                        putBool(r, s.id(), "ok", true);
                        if (!ins.feedsIf) r.gates.put(s.id());
                    }
                    putOutputs(r, s.id(), res.outputs);
                    if (notPassed(d, ins, res.outputs)) {
                        end(r, State.STOPPED, s.id(), "not_passed");
                        return;
                    }
                    r.pc++;
                    break;
                case NO:
                    if (ins.feedsIf) {
                        putBool(r, s.id(), "ok", false);
                        putOutputs(r, s.id(), res.outputs);
                        r.pc++;
                    } else if (d.role == BlockDef.Role.ACTION) {
                        // 动作没做成（如熄屏不许震）只是这一步没做，原因已经由 onStep 记下，接着往下走；
                        // 只有条件、冷却这类才会让整条停下（设计 4.3，#41 复查）
                        putOutputs(r, s.id(), res.outputs);
                        r.pc++;
                    } else {
                        end(r, State.STOPPED, s.id(), res.reason);
                        return;
                    }
                    break;
                case WAIT:
                    if (res.until <= clock.now() || res.until > clock.now() + MAX_WAIT_MS) {
                        end(r, State.FAILED, s.id(), "bad_wait_deadline");
                        return;
                    }
                    r.state = State.WAITING;
                    r.waitStep = s.id();
                    r.waitFor = res.waitFor;
                    r.waitUntil = res.until;
                    r.continueOnTimeout = res.continueOnTimeout;
                    return;
                case FAIL:
                default:
                    end(r, State.FAILED, s.id(), res.reason == null ? "fail" : res.reason);
                    return;
            }
        }
    }

    /**
     * 产出里有 ok=false（审理由没过关、聊天没过关），而后面没有「如果」引用它：只在过关时继续，
     * 不过关就停（设计 4.1 补充）。有「如果」引用时交给「如果」分路。
     */
    private static boolean notPassed(BlockDef d, Program.Ins ins, JSONObject outputs) {
        if (ins.feedsIf || d == null || d.role == BlockDef.Role.CHECK) return false;
        Output ok = d.output("ok");
        if (ok == null || ok.type != Output.Type.BOOL || outputs == null) return false;
        return Boolean.FALSE.equals(outputs.opt("ok"));
    }

    private Result safeRun(SpecStep s, BlockDef d, Run r) {
        try {
            Result res = executor.run(s, d, r);
            return res == null ? Result.fail("null_result") : res;
        } catch (Throwable t) {
            return Result.fail(String.valueOf(t));
        }
    }

    private void expire(Run r) {
        end(r, State.EXPIRED, r.waitStep, "no_answer");
    }

    private void end(Run r, State s, String step, String reason) {
        r.state = s;
        r.endStep = step;
        r.reason = reason;
        clearWait(r);
        if (listener != null) listener.onEnd(r);
    }

    private static void clearWait(Run r) {
        r.waitStep = null;
        r.waitFor = null;
        r.waitUntil = 0;
        r.continueOnTimeout = false;
    }

    /** 编不出来（JSON 坏了）就 FAILED。 */
    private Program program(Run r) {
        try {
            return Program.compile(XinfaSpec.parse(r.specJson));
        } catch (SpecException e) {
            end(r, State.FAILED, null, "bad_spec");
            return null;
        }
    }

    private static void putBool(Run r, String stepId, String name, boolean v) {
        try {
            r.outputs.put(stepId + "." + name, v);
        } catch (JSONException ignored) {
            // 键是非空字符串，不会抛
        }
    }

    private static void putOutputs(Run r, String stepId, JSONObject outputs) {
        if (outputs == null) return;
        Iterator<String> it = outputs.keys();
        while (it.hasNext()) {
            String k = it.next();
            try {
                r.outputs.put(stepId + "." + k, outputs.opt(k));
            } catch (JSONException ignored) {
                // 值来自另一个 JSONObject，合法
            }
        }
    }

    private static void copyInto(JSONObject from, JSONObject to) throws JSONException {
        Iterator<String> it = from.keys();
        while (it.hasNext()) {
            String k = it.next();
            to.put(k, from.opt(k));
        }
    }
}
