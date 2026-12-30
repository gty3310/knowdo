package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** 第 5 步试运行：给定事件，算出的出手时间和次数与预期一致（第 8 节、14 节 ReplayTest）。 */
public class ReplayTest {

    private static final TimeZone TZ = TimeZone.getTimeZone("Asia/Shanghai");
    private static final BlockRegistry REG = BlockRegistry.standard();
    private static final Replay.World WORLD = pkg -> pkg.startsWith("game") ? "normal" : "allow";

    private static long at(int d, int h, int m) {
        Calendar c = Calendar.getInstance(TZ);
        c.clear();
        c.set(2026, 11, d, h, m);
        return c.getTimeInMillis();
    }

    private static XinfaSpec spec(JSONArray triggers, JSONArray steps, JSONObject limits) throws Exception {
        JSONObject o = new JSONObject(BuiltinSpecs.blank("x", "x")).put("mode", "live");
        o.put("triggers", triggers).put("steps", steps);
        if (limits != null) o.put("limits", limits);
        return XinfaSpec.parse(o.toString());
    }

    private static JSONObject step(String id, String b, JSONObject p) throws Exception {
        JSONObject s = new JSONObject().put("id", id).put("b", b);
        if (p != null) s.put("p", p);
        return s;
    }

    private static Replay.Event ev(long ts, String type, String pkg) {
        return new Replay.Event(ts, type, pkg, null);
    }

    @Test public void dailyFiresOncePerDay() throws Exception {
        XinfaSpec s = spec(new JSONArray().put(step("t1", "trigger.daily", new JSONObject().put("at", "22:00"))),
                new JSONArray().put(step("s1", "phone.vibrate", null)), null);
        Replay.Report r = Replay.run(REG, s, new ArrayList<>(), at(20, 0, 0), at(27, 0, 0), TZ, WORLD, true);
        assertEquals(7, r.fired);
        assertEquals(7, r.acts.size());
        assertEquals(at(20, 22, 0), r.acts.get(0).at);
    }

    /** 时段里正在用普通软件满 1 分钟才出手；锁屏放下不算在用；成立过一次要先不成立才再出手。 */
    @Test public void windowWithUsingAndLasted() throws Exception {
        XinfaSpec s = spec(new JSONArray().put(step("t1", "trigger.window",
                        new JSONObject().put("from", "21:00").put("to", "23:00"))),
                new JSONArray()
                        .put(step("s1", "cond.using_class", new JSONObject().put("class", "normal")))
                        .put(step("s2", "cond.lasted", new JSONObject().put("minutes", 1)))
                        .put(step("s3", "ui.card", null)), null);
        List<Replay.Event> evs = new ArrayList<>();
        evs.add(ev(at(20, 21, 10), "app_switch", "game.a"));
        evs.add(ev(at(20, 21, 10) + 30_000, "screen_on", null)); // 还没满 1 分钟
        evs.add(ev(at(20, 21, 12), "screen_on", null)); // 亮屏重算：又没满
        evs.add(ev(at(20, 21, 14), "app_switch", "other.b")); // 换走
        evs.add(ev(at(20, 21, 20), "app_switch", "game.a"));
        evs.add(ev(at(20, 21, 22), "screen_on", null)); // 这次距 21:20 换进来满 2 分钟？亮屏重新算，不满
        evs.add(ev(at(20, 21, 25), "app_switch", "game.b")); // 同类换软件，fgSince 重算
        evs.add(ev(at(20, 21, 27), "app_switch", "game.b")); // 同一个：不算换，满 2 分钟 → 出手
        evs.add(ev(at(20, 21, 30), "app_switch", "game.b")); // 还成立：不再出手
        evs.add(ev(at(20, 22, 0), "screen_off", null)); // 锁屏放下
        evs.add(ev(at(20, 22, 59), "unlock", null)); // 熄着屏：不算在用
        Replay.Report none = Replay.run(REG, s, evs, at(20, 0, 0), at(21, 0, 0), TZ, WORLD, false);
        assertEquals(1, none.fired);
        assertEquals(at(20, 21, 27), none.acts.get(0).at);
    }

    @Test public void cooldownAndMaxPerDayAreCounted() throws Exception {
        XinfaSpec s = spec(new JSONArray().put(step("t1", "trigger.every", new JSONObject().put("minutes", 30))),
                new JSONArray().put(step("s1", "phone.vibrate", null)),
                new JSONObject().put("max_per_day", 3));
        Replay.Report r = Replay.run(REG, s, new ArrayList<>(), at(20, 4, 0), at(21, 4, 0), TZ, WORLD, true);
        assertEquals(3, r.fired);
        assertTrue(r.skipped > 0);
    }

    /** 等回答的两种算：都不理就停在第一张卡；都过关就走到底。审理由读不到 AI：写明猜不出来。 */
    @Test public void bothAnswersAndGuesses() throws Exception {
        XinfaSpec s = spec(new JSONArray().put(step("t1", "trigger.daily", new JSONObject().put("at", "22:00"))),
                new JSONArray()
                        .put(step("s1", "ui.reason", null))
                        .put(step("s2", "ai.review_reason", null))
                        .put(step("s3", "phone.vibrate", null)), null);
        Replay.Report none = Replay.run(REG, s, new ArrayList<>(), at(20, 0, 0), at(21, 0, 0), TZ, WORLD, false);
        Replay.Report pass = Replay.run(REG, s, new ArrayList<>(), at(20, 0, 0), at(21, 0, 0), TZ, WORLD, true);
        assertEquals(1, none.acts.size()); // 只有那张卡
        assertEquals(3, pass.acts.size());
        assertTrue(pass.guessed.contains("ai.review_reason"));
        assertFalse(none.guessed.contains("ai.review_reason"));
    }

    @Test public void eventTriggersSkipMirroredStarts() throws Exception {
        XinfaSpec s = spec(new JSONArray().put(step("t1", "trigger.task_start", null)),
                new JSONArray().put(step("s1", "phone.vibrate", null)), null);
        List<Replay.Event> evs = new ArrayList<>();
        evs.add(new Replay.Event(at(20, 9, 0), "task_start", null, new JSONObject().put("how", "start")));
        evs.add(new Replay.Event(at(20, 10, 0), "task_start", null, new JSONObject().put("how", "mirror")));
        Replay.Report r = Replay.run(REG, s, evs, at(20, 0, 0), at(21, 0, 0), TZ, WORLD, true);
        assertEquals(1, r.fired);
    }

    @Test public void calendarAndDataAreGuesses() throws Exception {
        XinfaSpec s = spec(new JSONArray().put(step("t1", "trigger.calendar", new JSONObject().put("title", "课"))),
                new JSONArray().put(step("s1", "phone.vibrate", null)), null);
        Replay.Report r = Replay.run(REG, s, new ArrayList<>(), at(20, 0, 0), at(21, 0, 0), TZ, WORLD, true);
        assertEquals(0, r.fired);
        assertTrue(r.guessed.contains("trigger.calendar"));
    }
}
