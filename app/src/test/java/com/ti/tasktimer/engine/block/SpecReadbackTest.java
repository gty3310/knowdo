package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class SpecReadbackTest {

    @Test public void readsBedtimeInPlainChinese() throws Exception {
        XinfaSpec s = XinfaSpec.parse(Fixtures.BEDTIME);
        List<String> l = new SpecReadback(BlockRegistry.standard(), false).lines(s);
        assertEquals("当 每天 23:00 到 06:00", l.get(0));
        assertEquals("1. 正在用普通软件", l.get(1));
        assertEquals("2. 让我写一句理由，至少 5 字", l.get(2));
        assertEquals("3. 让 AI 审一审理由", l.get(3));
        assertEquals("4. 如果「审一审理由」过关", l.get(4));
        assertEquals("   - 发一条通知「给你 10 分钟」", l.get(5));
        assertEquals("   否则", l.get(6));
        assertEquals("   - 盖住正在用的软件 30 分钟", l.get(7));
        assertEquals("每天最多 3 次", l.get(8));
        assertEquals("生效的时段里不能改这条心法", l.get(9));
        assertEquals(10, l.size());
    }

    @Test public void readsInEnglish() throws Exception {
        XinfaSpec s = XinfaSpec.parse(Fixtures.BEDTIME);
        String t = new SpecReadback(BlockRegistry.standard(), true).text(s);
        assertTrue(t, t.startsWith("When Every day 23:00 to 06:00\n1. Using an ordinary app"));
        assertTrue(t, t.contains("4. If \"Review the reason\" passed"));
        assertTrue(t, t.contains("   otherwise"));
        assertTrue(t, t.contains("Cover the current app for 30 min"));
    }

    @Test public void negativeBranchAndModes() throws Exception {
        JSONObject o = new JSONObject(Fixtures.BEDTIME);
        o.getJSONArray("steps").getJSONObject(3).getJSONObject("when").put("value", false);
        o.put("mode", "shadow");
        o.getJSONObject("limits").put("cooldown_min", 90).put("max_per_day", 0);
        List<String> l = new SpecReadback(BlockRegistry.standard(), false).lines(XinfaSpec.parse(o.toString()));
        assertEquals("只记录，不弹窗", l.get(0));
        assertTrue(l.contains("4. 如果「审一审理由」没有过关"));
        assertEquals("每次之后 1 小时 30 分钟内不再出手", l.get(l.size() - 2));
        o.put("lock_while", "windwo");
        l = new SpecReadback(BlockRegistry.standard(), false).lines(XinfaSpec.parse(o.toString()));
        assertEquals("（不能改的时段没写对）", l.get(l.size() - 1));
    }

    @Test public void defaultsAndOptionalSegments() throws Exception {
        SpecReadback rb = new SpecReadback(BlockRegistry.standard(), false);
        XinfaSpec s = XinfaSpec.parse("{\"triggers\":["
                + "{\"id\":\"a\",\"b\":\"trigger.calendar\"},"
                + "{\"id\":\"b\",\"b\":\"trigger.calendar\",\"p\":{\"before\":5,\"title\":\"课\"}},"
                + "{\"id\":\"c\",\"b\":\"trigger.every\",\"p\":{\"minutes\":60}}],"
                + "\"steps\":[{\"id\":\"d\",\"b\":\"cond.when\",\"p\":{\"days\":\"12345\"}}]}");
        assertEquals("日历事件开始前 10 分钟", rb.step(s.triggers().get(0)));
        assertEquals("日历事件开始前 5 分钟，标题含「课」", rb.step(s.triggers().get(1)));
        assertEquals("每隔 1 小时", rb.step(s.triggers().get(2)));
        assertEquals("周一到周五 09:00 到 18:00", rb.step(s.steps().get(0)));
        assertEquals("草稿，还没生效", rb.lines(s).get(0));
        assertEquals("当 日历事件开始前 10 分钟，或 日历事件开始前 5 分钟，标题含「课」，或 每隔 1 小时",
                rb.lines(s).get(1));
    }

    @Test public void unknownBlockSaysNeedsUpdate() throws Exception {
        XinfaSpec s = XinfaSpec.parse("{\"steps\":[{\"id\":\"a\",\"b\":\"phone.teleport\"}]}");
        String t = new SpecReadback(BlockRegistry.standard(), false).text(s);
        assertTrue(t, t.contains("（这块积木需要更新软件：phone.teleport）"));
        assertTrue(t, t.contains("（还没有触发）"));
    }

    @Test public void userTextWinsOverDefault() throws Exception {
        SpecReadback rb = new SpecReadback(BlockRegistry.standard(), false);
        XinfaSpec s = XinfaSpec.parse("{\"steps\":[{\"id\":\"a\",\"b\":\"ui.card\"},"
                + "{\"id\":\"b\",\"b\":\"ui.card\",\"t\":{\"title\":\"该上课了\"}}]}");
        assertEquals("弹出大窗「停一下」", rb.step(s.steps().get(0)));
        assertEquals("弹出大窗「该上课了」", rb.step(s.steps().get(1)));
    }

    @Test public void readsBuiltins() throws Exception {
        SpecReadback rb = new SpecReadback(BlockRegistry.standard(), false);
        assertEquals("已关\n当 日历事件开始前 10 分钟，标题含「张老师」\n1. 弹出大窗「上课之前」",
                rb.text(XinfaSpec.parse(BuiltinSpecs.template(BuiltinSpecs.PRECLASS, "x").toString())));
        String night = rb.text(XinfaSpec.parse(BuiltinSpecs.template(BuiltinSpecs.NIGHT, "x").toString()));
        assertTrue(night, night.contains("当 每天 22:00\n1. 弹出聊天，最多 3 个来回\n2. 如果「弹出聊天框」聊完了"));
        assertTrue(night, night.endsWith("每天最多 1 次"));
    }

    @Test public void variablesAreReadInPlainWords() throws Exception {
        XinfaSpec s = XinfaSpec.parse("{\"mode\":\"live\",\"steps\":["
                + "{\"id\":\"a\",\"b\":\"ui.reason\"},{\"id\":\"b\",\"b\":\"ui.reason\"},"
                + "{\"id\":\"c\",\"b\":\"ui.card\",\"t\":{\"title\":\"{now} 你说 {b.text}\"}},"
                + "{\"id\":\"d\",\"b\":\"phone.notify\",\"t\":{\"text\":\"{gone.text} {body}\"}},"
                + "{\"id\":\"e\",\"b\":\"ui.options\",\"t\":{\"o2\":\"歇会儿\"}},"
                + "{\"id\":\"f\",\"b\":\"flow.if\",\"when\":{\"ref\":\"e.choice\",\"op\":\"==\",\"value\":2}},"
                + "{\"id\":\"g\",\"b\":\"flow.if\",\"when\":{\"ref\":\"b.chars\",\"op\":\">=\",\"value\":2}}]}");
        String t = new SpecReadback(BlockRegistry.standard(), false).text(s);
        assertTrue(t, t.contains("弹出大窗「〔现在几点〕 你说 〔写一句理由 2：理由〕」"));
        assertTrue(t, t.contains("发一条通知「〔引用断了〕 〔心法文字〕」"));
        assertTrue(t, t.contains("如果「选项按钮」选了第 2 个「歇会儿」"));
        assertTrue(t, t.contains("如果「写一句理由 2」的字数至少 2"));
        assertFalse(t, t.contains("{"));
    }
}
