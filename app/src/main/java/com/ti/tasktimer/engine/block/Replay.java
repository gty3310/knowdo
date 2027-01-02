package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.BlockRunner.Result;
import com.ti.tasktimer.engine.block.BlockRunner.Run;
import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * 试运行（第 5 步，XINFA-BLOCKS 第 8 节）：拿最近 7 天账本里的事件重放一条心法，看会出手几次。纯 Java。
 *
 * - 条件照算：在计时没有、正在用哪类软件、已持续多久、星期几和时段、今天第几次、冷却，都从事件里推出来
 * - 动作只记「会在几点做什么」，什么都不真做
 * - 等用户回答的（弹窗、审理由）按两种算：「你都不理」（第一张卡就过期）和「你都过关」
 * - 读不到历史的（AI 的话、读数据、日历、正在通话、主线占比……）照「成立」往下算，并写明「这几步猜不出来」，不假装算得准
 * - 熄屏和亮屏都在账本里，锁屏放一夜不会算成用了一夜（第 8 节）；另一台设备的计时也算（how=mirror）
 */
public final class Replay {

    /** 账本里的一件事。 */
    public static final class Event {
        public final long ts;
        public final String type;
        public final String pkg;
        public final JSONObject data;

        public Event(long ts, String type, String pkg, JSONObject data) {
            this.ts = ts;
            this.type = type;
            this.pkg = pkg;
            this.data = data == null ? new JSONObject() : data;
        }
    }

    /** 重放时要问外面的：这个软件算哪一类（AppClass）。 */
    public interface World {
        String appClass(String pkg);
    }

    /** 一个会做的动作。 */
    public static final class Act {
        public final long at;
        public final String block;

        Act(long at, String block) {
            this.at = at;
            this.block = block;
        }
    }

    /** 重放的结果。 */
    public static final class Report {
        /** 开始了几次（过了次数限制和冷却）。 */
        public int runs;
        /** 真出手了几次：至少弹了一张卡或做了一个动作。 */
        public int fired;
        /** 因为每天最多几次、冷却、上一次还没跑完而没开的次数。 */
        public int skipped;
        public final List<Act> acts = new ArrayList<>();
        /** 猜不出来的积木 id（按出现先后）。 */
        public final Set<String> guessed = new LinkedHashSet<>();
        /** 每天出手几次，键是 yyyy-MM-dd（按 tz）。 */
        public final Map<String, Integer> perDay = new HashMap<>();
        /** 账本里最早一件事的时刻（0＝一件都没有：试运行没东西可放）。 */
        public long firstEventAt;
    }

    private static final String[] EVENT_TRIGGERS = {
            "trigger.task_due", "trigger.task_start", "trigger.task_extend", "trigger.task_switch",
            "trigger.pause_over", "trigger.idle", "trigger.drift", "trigger.grace_end",
            "trigger.wechat_feed", "trigger.new_video", "trigger.first_unlock", "trigger.app_open"};

    private Replay() {}

    /**
     * 重放 [from, to)。events 按时刻排好；userPasses＝按「你都过关」算，否则按「你都不理」。
     */
    public static Report run(BlockRegistry reg, XinfaSpec spec, List<Event> events, long from, long to,
                             TimeZone tz, World world, boolean userPasses) {
        Sim sim = new Sim(reg, spec, events, tz, world, userPasses);
        sim.report.firstEventAt = events.isEmpty() ? 0 : events.get(0).ts;
        List<long[]> fires = new ArrayList<>(); // {时刻, 第几个触发}
        List<SpecStep> trig = spec.triggers();
        for (int i = 0; i < trig.size(); i++) planTrigger(reg, trig.get(i), i, events, from, to, tz, world, fires, sim);
        Collections.sort(fires, (a, b) -> Long.compare(a[0], b[0]));
        for (long[] f : fires) sim.fire(f[0], trig.get((int) f[1]));
        return sim.report;
    }

    // ---------------- 触发在什么时候 ----------------

    private static void planTrigger(BlockRegistry reg, SpecStep t, int idx, List<Event> events, long from, long to,
                                    TimeZone tz, World world, List<long[]> out, Sim sim) {
        BlockDef d = reg.get(t.block());
        if (d == null) return;
        switch (t.block()) {
            case "trigger.daily": {
                for (long day = startOfDay(from, tz); day < to; day += DAY) {
                    long at = atTime(day, String.valueOf(d.value(t, "at")), tz);
                    if (at >= from && at < to) out.add(new long[] {at, idx});
                }
                return;
            }
            case "trigger.weekly": {
                String days = String.valueOf(d.value(t, "days"));
                for (long day = startOfDay(from, tz); day < to; day += DAY) {
                    long at = atTime(day, String.valueOf(d.value(t, "at")), tz);
                    if (at >= from && at < to && Schedule.onDay(days, at, tz)) out.add(new long[] {at, idx});
                }
                return;
            }
            case "trigger.every": {
                long step = Param.asInt(d.value(t, "minutes")) * 60_000L;
                int n = 0;
                for (long at = from + step; at < to && n < 5000; at += step, n++) out.add(new long[] {at, idx});
                return;
            }
            case "trigger.window": {
                // 时段里每件事和每段开头都看一次；成立的那一刻出手，要先不成立过才再出手（4.1）
                String a = String.valueOf(d.value(t, "from"));
                String b = String.valueOf(d.value(t, "to"));
                for (long day = startOfDay(from, tz) - DAY; day < to; day += DAY) {
                    long s = atTime(day, a, tz);
                    if (s >= from && s < to) out.add(new long[] {s, idx});
                }
                for (Event e : events) {
                    if (e.ts >= from && e.ts < to && Schedule.inWindow(a, b, e.ts, tz)) out.add(new long[] {e.ts, idx});
                }
                return;
            }
            case "trigger.calendar":
                sim.report.guessed.add(t.block()); // 没有日历的历史：猜不出来
                return;
            case "trigger.manual":
                return; // 只有用户点了才跑
            default:
                break;
        }
        boolean known = false;
        for (String k : EVENT_TRIGGERS) known |= k.equals(t.block());
        if (!known) {
            sim.report.guessed.add(t.block());
            return;
        }
        Map<String, Long> leftAt = new HashMap<>();
        String lastUnlockDay = "";
        long lastIdleAnchor = -1;
        for (Event e : events) {
            if (e.ts < from || e.ts >= to) continue;
            String how = e.data.optString("how", "");
            boolean mirror = "mirror".equals(how);
            switch (t.block()) {
                case "trigger.task_due":
                    if ("task_due".equals(e.type)) out.add(new long[] {e.ts, idx});
                    break;
                case "trigger.task_start":
                    if ("task_start".equals(e.type) && !mirror && !e.data.optBoolean("by_xinfa")) out.add(new long[] {e.ts, idx});
                    break;
                case "trigger.task_extend":
                    if ("task_extend".equals(e.type)) out.add(new long[] {e.ts, idx});
                    break;
                case "trigger.task_switch":
                    if ("task_switch".equals(e.type)) out.add(new long[] {e.ts, idx});
                    break;
                case "trigger.pause_over":
                    if ("pause_over".equals(e.type)) out.add(new long[] {e.ts, idx});
                    break;
                case "trigger.drift":
                    if ("drift".equals(e.type)) out.add(new long[] {e.ts, idx});
                    break;
                case "trigger.grace_end":
                    if ("grace_end".equals(e.type) && (e.data.optBoolean("acted")
                            || !"stayed".equals(d.value(t, "acted")))) out.add(new long[] {e.ts, idx});
                    break;
                case "trigger.new_video":
                    if ("new_video".equals(e.type)) out.add(new long[] {e.ts, idx});
                    break;
                case "trigger.wechat_feed": {
                    Object want = d.value(t, "kind");
                    if ("wechat_feed".equals(e.type) && ("any".equals(want) || want.equals(e.data.optString("kind"))))
                        out.add(new long[] {e.ts, idx});
                    break;
                }
                case "trigger.idle": {
                    if (!"idle".equals(e.type)) break;
                    long anchor = e.data.optLong("anchor", 0);
                    if (e.data.optLong("minutes", 0) >= Param.asInt(d.value(t, "minutes")) && anchor != lastIdleAnchor) {
                        lastIdleAnchor = anchor;
                        out.add(new long[] {e.ts, idx});
                    }
                    break;
                }
                case "trigger.first_unlock": {
                    if (!"unlock".equals(e.type)) break;
                    int after = Schedule.minuteOfDay(String.valueOf(d.value(t, "after")));
                    String day = dayKey(e.ts - 4 * 3_600_000L, tz); // 日界 4 点（Rollover 的默认）
                    if (after >= 0 && Schedule.minuteOfDay(e.ts, tz) >= after && !day.equals(lastUnlockDay)) {
                        lastUnlockDay = day;
                        out.add(new long[] {e.ts, idx});
                    }
                    break;
                }
                case "trigger.app_open": {
                    if (!"app_switch".equals(e.type) || e.pkg == null) break;
                    Object want = d.value(t, "class");
                    String to2 = world.appClass(e.pkg);
                    String fromPkg = e.data.optString("from", "");
                    String from2 = fromPkg.isEmpty() ? null : world.appClass(fromPkg);
                    if (want.equals(from2)) leftAt.put("x", e.ts);
                    if (!want.equals(to2) || want.equals(from2)) break;
                    Long left = leftAt.get("x");
                    if (left != null && e.ts - left < 60_000L) break; // 离开不到 60 秒又回来不算新的一次
                    out.add(new long[] {e.ts, idx});
                    break;
                }
                default:
                    break;
            }
        }
    }

    // ---------------- 模拟 ----------------

    private static final long DAY = 24 * 3_600_000L;

    private static final class Sim implements BlockRunner.Executor, BlockRunner.Listener, BlockRunner.Clock {
        final BlockRegistry reg;
        final XinfaSpec spec;
        final List<Event> events;
        final TimeZone tz;
        final World world;
        final boolean pass;
        final BlockRunner runner;
        final Report report = new Report();

        long now;
        int cursor;
        String fg;
        long fgSince;
        boolean screenOn = true;
        boolean timer;
        long lastActed;
        long busyUntil;
        final Map<String, Integer> runsByDay = new HashMap<>();
        final Map<String, Boolean> windowOk = new HashMap<>();
        boolean actedThisRun;
        boolean probing;
        boolean probeReached;

        Sim(BlockRegistry reg, XinfaSpec spec, List<Event> events, TimeZone tz, World world, boolean pass) {
            this.reg = reg;
            this.spec = spec;
            this.events = events;
            this.tz = tz;
            this.world = world;
            this.pass = pass;
            this.runner = new BlockRunner(reg, this, this, this);
        }

        /** 把 t 以前的事都算进当前状态。 */
        void advance(long t) {
            while (cursor < events.size() && events.get(cursor).ts <= t) apply(events.get(cursor++));
            now = Math.max(now, t);
        }

        void apply(Event e) {
            switch (e.type) {
                case "app_switch":
                    if (e.pkg != null && !e.pkg.equals(fg)) {
                        fg = e.pkg;
                        fgSince = e.ts;
                    }
                    break;
                case "screen_off":
                    screenOn = false;
                    break;
                case "screen_on":
                    screenOn = true;
                    fgSince = e.ts; // 亮屏重新算「已持续」
                    break;
                case "task_start":
                case "task_resume":
                    timer = true;
                    break;
                case "task_pause":
                case "task_stop":
                    timer = false;
                    break;
                default:
                    break;
            }
        }

        void fire(long t, SpecStep trigger) {
            if (t < busyUntil) return;
            advance(t);
            String day = dayKey(t - 4 * 3_600_000L, tz);
            if ("trigger.window".equals(trigger.block())) {
                // 先只看条件：成立且之前不成立才出手
                boolean ok = probe(trigger);
                String key = trigger.id() + "|" + windowStart(trigger, t);
                Boolean was = windowOk.get(key);
                windowOk.put(key, ok);
                if (!ok || Boolean.TRUE.equals(was)) return;
            }
            int n = runsByDay.containsKey(day) ? runsByDay.get(day) : 0;
            if (spec.maxPerDay() > 0 && n >= spec.maxPerDay()) {
                report.skipped++;
                return;
            }
            if (spec.cooldownMin() > 0 && lastActed > 0 && t - lastActed < spec.cooldownMin() * 60_000L) {
                report.skipped++;
                return;
            }
            runsByDay.put(day, n + 1);
            report.runs++;
            actedThisRun = false;
            Run r;
            try {
                JSONObject tr = new JSONObject().put("trigger", trigger.id());
                r = runner.start(spec, "replay" + report.runs, tr);
            } catch (Exception e) {
                return;
            }
            drive(r);
            if (actedThisRun) {
                report.fired++;
                Integer c = report.perDay.get(dayKey(t, tz));
                report.perDay.put(dayKey(t, tz), c == null ? 1 : c + 1);
            }
            busyUntil = now;
        }

        long windowStart(SpecStep t, long at) {
            BlockDef d = reg.get(t.block());
            long s = atTime(startOfDay(at, tz), String.valueOf(d.value(t, "from")), tz);
            return s > at ? s - DAY : s;
        }

        /** 只算前面的条件：走到第一块不是条件的就算成立。 */
        boolean probe(SpecStep trigger) {
            probing = true;
            probeReached = false;
            try {
                Run r = runner.start(spec, "probe", new JSONObject().put("trigger", trigger.id()));
                return probeReached || r.state() == BlockRunner.State.DONE;
            } catch (Exception e) {
                return false;
            } finally {
                probing = false;
            }
        }

        /** 一次运行一直走到底：等回答的按「都不理」或「都过关」，「等一会儿」把时钟往后拨。 */
        void drive(Run r) {
            for (int guard = 0; guard < 200 && !r.finished(); guard++) {
                if (r.state() != BlockRunner.State.WAITING) break;
                String wf = r.waitFor();
                if ("ui".equals(wf) || "ai".equals(wf)) {
                    actedThisRun = true;
                    report.acts.add(new Act(now, blockOf(r.waitStep())));
                    if (pass) {
                        runner.answer(r, r.waitStep(), passAnswer(blockOf(r.waitStep())));
                    } else {
                        advance(r.waitUntil());
                        runner.timeout(r);
                    }
                } else {
                    advance(r.waitUntil());
                    runner.timeout(r);
                }
            }
        }

        String blockOf(String stepId) {
            for (SpecStep s : spec.allSteps()) if (s.id().equals(stepId)) return s.block();
            return "";
        }

        JSONObject passAnswer(String block) {
            JSONObject o = new JSONObject();
            try {
                switch (block) {
                    case "ui.options":
                    case "ui.self_ask":
                        o.put("choice", 1);
                        break;
                    case "ui.reason":
                        o.put("text", "……").put("chars", 10);
                        break;
                    case "ui.pick_time": {
                        int m = (Schedule.minuteOfDay(now, tz) + 30) % (24 * 60);
                        o.put("time", String.format(java.util.Locale.US, "%02d:%02d", m / 60, m % 60));
                        break;
                    }
                    case "ui.chat":
                    case "ui.chat_half":
                        o.put("ok", true).put("summary", "");
                        report.guessed.add(block);
                        break;
                    case "ai.task_solo":
                    case "ui.call":
                        o.put("ok", true);
                        report.guessed.add(block);
                        break;
                    case "ai.review_reason":
                        o.put("ok", true).put("say", "");
                        report.guessed.add(block);
                        break;
                    case "ai.summary":
                        o.put("summary", "");
                        report.guessed.add(block);
                        break;
                    case "ui.ai_line":
                        o.put("line", "");
                        break;
                    case "write.diary":
                        o.put("added", true);
                        break;
                    default:
                        break;
                }
            } catch (Exception ignored) {
                // put 不会抛
            }
            return o;
        }

        // ---- 执行每块积木：只算，不做 ----

        @Override
        public Result run(SpecStep step, BlockDef d, Run run) throws Exception {
            if (probing && d.role != BlockDef.Role.CHECK && !FlowBlocks.LOGIC.equals(d.id)
                    && !FlowBlocks.IF.equals(d.id) && !"flow.cooldown".equals(d.id)) {
                probeReached = true;
                return Result.fail("probe_reached");
            }
            switch (d.id) {
                case "cond.timer_running":
                    return timer ? Result.ok() : Result.no("no_timer");
                case "cond.when":
                    if (!Schedule.onDay((String) d.value(step, "days"), now, tz)) return Result.no("weekday");
                    return Schedule.inWindow((String) d.value(step, "from"), (String) d.value(step, "to"), now, tz)
                            ? Result.ok() : Result.no("hours");
                case "cond.using_class":
                    if (!screenOn || fg == null) return Result.no("screen_off");
                    return d.value(step, "class").equals(world.appClass(fg)) ? Result.ok() : Result.no("other_class");
                case "cond.lasted":
                    if (!screenOn || fg == null) return Result.no("screen_off");
                    return now - fgSince >= Param.asInt(d.value(step, "minutes")) * 60_000L ? Result.ok() : Result.no("not_long");
                case "cond.nth_today": {
                    Integer c = runsByDay.get(dayKey(now - 4 * 3_600_000L, tz));
                    int n = (c == null ? 0 : c) + (probing ? 1 : 0);
                    int want = Param.asInt(d.value(step, "count"));
                    boolean ok = "ge".equals(d.value(step, "how")) ? n >= want : n <= want;
                    JSONObject out = new JSONObject().put("n", n);
                    return ok ? Result.ok(out) : Result.no("nth", out);
                }
                case "flow.logic":
                    return Program.testAll(step.conds(), !"any".equals(d.value(step, "how")), run.outputs())
                            ? Result.ok() : Result.no("logic");
                case "flow.cooldown":
                    return lastActed > 0 && now - lastActed < Param.asInt(d.value(step, "minutes")) * 60_000L
                            ? Result.no("cooldown") : Result.ok();
                case "flow.wait":
                    return Result.waitUntil(now + Param.asInt(d.value(step, "minutes")) * 60_000L);
                case "flow.trend":
                case "flow.week_compare":
                    report.guessed.add(d.id); // 只读心法自己的数字：不知道那时是多少
                    return Result.ok();
                case "act.breathe":
                case "act.hold":
                    act(d.id);
                    return Result.waitUntil(now + Param.asInt(d.value(step, "sec")) * 1000L);
                default:
                    break;
            }
            if (d.role == BlockDef.Role.CHECK) {
                // 读不到历史的条件：照成立算，写明猜不出来
                report.guessed.add(d.id);
                return Result.ok();
            }
            if (d.role == BlockDef.Role.WAIT) {
                if (d.category == BlockDef.Category.NET) {
                    report.guessed.add(d.id); // 上网：不知道那时查到什么，也不为试运行真去查
                    return Result.ok();
                }
                if (d.category == BlockDef.Category.AI) report.guessed.add(d.id);
                return Result.waitAnswer(d.category == BlockDef.Category.AI ? "ai" : "ui", now + 10 * 60_000L);
            }
            if (d.category == BlockDef.Category.READ) {
                report.guessed.add(d.id); // 读数据：不知道那时读到什么
                return Result.ok();
            }
            if (d.role == BlockDef.Role.ACTION || "flow.chain".equals(d.id)) act(d.id);
            return Result.ok();
        }

        void act(String block) {
            actedThisRun = true;
            lastActed = now;
            report.acts.add(new Act(now, block));
        }

        @Override public void onStep(Run run, SpecStep step, Result result) { }

        @Override public void onEnd(Run run) { }

        @Override public long now() { return now; }

        @Override public long nanos() { return System.nanoTime(); }
    }

    // ---------------- 时刻 ----------------

    static long startOfDay(long ms, TimeZone tz) {
        java.util.Calendar c = java.util.Calendar.getInstance(tz);
        c.setTimeInMillis(ms);
        c.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static long atTime(long dayStart, String hhmm, TimeZone tz) {
        int m = Schedule.minuteOfDay(hhmm);
        if (m < 0) return -1;
        java.util.Calendar c = java.util.Calendar.getInstance(tz);
        c.setTimeInMillis(dayStart);
        c.set(java.util.Calendar.HOUR_OF_DAY, m / 60);
        c.set(java.util.Calendar.MINUTE, m % 60);
        return c.getTimeInMillis();
    }

    static String dayKey(long ms, TimeZone tz) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        f.setTimeZone(tz);
        return f.format(new java.util.Date(ms));
    }
}
