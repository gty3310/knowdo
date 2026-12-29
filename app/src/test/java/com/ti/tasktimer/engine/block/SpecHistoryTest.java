package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class SpecHistoryTest {

    private final SpecReadback rb = new SpecReadback(BlockRegistry.standard(), false);

    private static XinfaSpec night(String body, String at, String mode, int rev) throws Exception {
        JSONObject o = BuiltinSpecs.template(BuiltinSpecs.NIGHT, body);
        o.put("mode", mode).put("rev", rev);
        o.getJSONArray("triggers").getJSONObject(0).getJSONObject("p").put("at", at);
        return XinfaSpec.parse(o.toString());
    }

    @Test public void lineDiff() {
        List<SpecHistory.Line> d = SpecHistory.diff(Arrays.asList("a", "b", "c"), Arrays.asList("a", "x", "c", "d"));
        assertEquals("[  a, - b, + x,   c, + d]", d.toString());
        assertTrue(SpecHistory.differs(d));
        assertFalse(SpecHistory.differs(SpecHistory.diff(Arrays.asList("a"), Arrays.asList("a"))));
        assertEquals("[+ a]", SpecHistory.diff(Arrays.<String>asList(), Arrays.asList("a")).toString());
    }

    @Test public void revertKeepsIdModeAndRevOfNow() throws Exception {
        XinfaSpec now = night("新的", "23:00", XinfaSpec.MODE_LIVE, 9);
        XinfaSpec old = night("旧的", "22:00", XinfaSpec.MODE_OFF, 4);
        XinfaSpec back = XinfaSpec.parse(SpecHistory.revertJson(old, now));
        assertEquals(now.id(), back.id());
        assertEquals(XinfaSpec.MODE_LIVE, back.mode()); // 退回不改开着关着
        assertEquals(9, back.rev()); // 保存那一步再加一
        assertEquals("旧的", back.body());
        assertTrue(new SpecValidator(BlockRegistry.standard(), Integer.MAX_VALUE).validate(back).ok());
    }

    @Test public void diffShowsWhatTheRollbackChangesButNotTheSwitch() throws Exception {
        XinfaSpec now = night("新的", "23:00", XinfaSpec.MODE_LIVE, 9);
        XinfaSpec old = night("旧的", "22:00", XinfaSpec.MODE_OFF, 4);
        List<SpecHistory.Line> d = SpecHistory.diff(rb, now, old, false);
        String all = d.toString();
        assertTrue(all, all.contains("- 正文：新的"));
        assertTrue(all, all.contains("+ 正文：旧的"));
        assertTrue(all, all.contains("22:00"));
        for (SpecHistory.Line l : d) {
            // 开关不跟着退：状态那一行（如果有）两边一样
            if (l.text.contains("关") && l.kind != SpecHistory.Kind.SAME) fail("mode line differs: " + all);
        }
        // 同样的内容、只差开关：没差别
        assertFalse(SpecHistory.differs(SpecHistory.diff(rb, now, night("新的", "23:00", XinfaSpec.MODE_OFF, 2), false)));
    }

    @Test public void longBodyIsCut() throws Exception {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 100; i++) b.append('字');
        List<String> l = SpecHistory.lines(rb, night(b.toString(), "22:00", XinfaSpec.MODE_OFF, 1), false);
        assertTrue(l.get(1).endsWith("…"));
        assertTrue(l.get(1).length() < 60);
    }

    @Test public void whyInPlainWords() {
        assertEquals("在编辑器里改", SpecHistory.why("user_edit", false));
        assertEquals("退回到以前的一版", SpecHistory.why("revert", false));
        assertEquals("改过", SpecHistory.why("something_new", false));
        assertEquals("改过", SpecHistory.why(null, false));
    }

    /** 回读里看不出的改动（提示词、卡片上的字、正文 40 字以后）也算差别，要能退回。 */
    @Test public void sameContentSeesWhatReadbackHides() throws Exception {
        XinfaSpec now = night("新的", "22:00", XinfaSpec.MODE_LIVE, 9);
        JSONObject o = new JSONObject(now.toJson());
        o.getJSONArray("steps").getJSONObject(0).put("prompt", "换一种说法");
        XinfaSpec promptOnly = XinfaSpec.parse(o.toString());
        assertFalse(SpecHistory.differs(SpecHistory.diff(rb, now, promptOnly, false)));
        assertFalse(SpecHistory.sameContent(now, promptOnly));

        o = new JSONObject(now.toJson());
        o.getJSONArray("steps").getJSONObject(0).getJSONObject("t").put("skip", "不聊了");
        assertFalse(SpecHistory.sameContent(now, XinfaSpec.parse(o.toString())));

        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 50; i++) b.append('字');
        XinfaSpec longNow = night(b + "甲", "22:00", XinfaSpec.MODE_LIVE, 9);
        XinfaSpec longOld = night(b + "乙", "22:00", XinfaSpec.MODE_OFF, 3);
        assertFalse(SpecHistory.differs(SpecHistory.diff(rb, longNow, longOld, false)));
        assertFalse(SpecHistory.sameContent(longNow, longOld));

        // 只差开关、rev：一样；键的顺序、3 和 3.0 不算差别
        assertTrue(SpecHistory.sameContent(now, night("新的", "22:00", XinfaSpec.MODE_OFF, 2)));
        JSONObject a = new JSONObject().put("x", 3).put("y", new JSONObject().put("b", 1).put("a", "s"));
        JSONObject c = new JSONObject().put("y", new JSONObject().put("a", "s").put("b", 1.0)).put("x", 3.0);
        assertEquals(SpecHistory.canon(a), SpecHistory.canon(c));
    }
}
