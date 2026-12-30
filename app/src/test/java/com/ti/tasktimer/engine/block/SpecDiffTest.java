package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import com.ti.tasktimer.engine.block.SpecDiff.Verdict;

import org.json.JSONObject;
import org.junit.Test;

public class SpecDiffTest {

    private final SpecDiff diff = new SpecDiff(BlockRegistry.standard(), null);

    private static String edit(String json, Edit e) throws Exception {
        SpecEdit x = new SpecEdit(json);
        e.apply(x);
        return x.json();
    }

    private interface Edit { void apply(SpecEdit e) throws Exception; }

    private static final String LIVE = Fixtures.BEDTIME; // 含 act.cover（RESTRICT），lock_while=window

    @Test public void lockedBlocksEverything() throws Exception {
        assertEquals(Verdict.BLOCKED, diff.check(LIVE, LIVE, true));
        assertEquals(Verdict.BLOCKED, diff.check(LIVE, null, true));
    }

    @Test public void looseningARestrictingSpecNeedsTheGate() throws Exception {
        // 删掉盖住
        assertEquals(Verdict.GATE, diff.check(LIVE, edit(LIVE, e -> e.remove("s6")), false));
        // 改时间
        assertEquals(Verdict.GATE, diff.check(LIVE, edit(LIVE, e -> e.setParam("t1", "from", "23:30")), false));
        // 改提示词
        assertEquals(Verdict.GATE, diff.check(LIVE, edit(LIVE, e -> e.setPrompt("s3", "什么理由都算")), false));
        // 改 limits
        assertEquals(Verdict.GATE, diff.check(LIVE, edit(LIVE, e -> e.setField("limits",
                new JSONObject().put("max_per_day", 1))), false));
        // 删 lock_while
        assertEquals(Verdict.GATE, diff.check(LIVE, edit(LIVE, e -> e.setField("lock_while", null)), false));
    }

    @Test public void displayOnlyChangesNeedNoGate() throws Exception {
        assertEquals(Verdict.OK, diff.check(LIVE, edit(LIVE, e -> e.setField("name", "早点睡")), false));
        assertEquals(Verdict.OK, diff.check(LIVE, edit(LIVE, e -> e.setText("s5", "text", "去吧")), false));
        String rev = XinfaSpec.parse(LIVE).with("rev", 99);
        assertEquals(Verdict.OK, diff.check(LIVE, rev, false));
    }

    @Test public void bodyQuotedByAPromptCounts() throws Exception {
        String live = edit(LIVE, e -> e.setPrompt("s3", "按他的话判：{body}"));
        assertEquals(Verdict.GATE, diff.check(live, edit(live, e -> e.setField("body", "随便")), false));
    }

    @Test public void bodyCountsWhenReviewReasonSendsIt() throws Exception {
        // Fixtures.BEDTIME 有「审一审理由」：它总把正文发给 AI，改正文要过门（#41 复查）
        assertEquals(Verdict.GATE, diff.check(LIVE, edit(LIVE, e -> e.setField("body", "什么理由都算急事")), false));
        String noReview = edit(LIVE, e -> {
            e.remove("s3");
            e.setWhen("s4", new JSONObject().put("ref", "s2.chars").put("op", ">").put("value", 3));
        });
        assertEquals(Verdict.OK, diff.check(noReview, edit(noReview, e -> e.setField("body", "随便")), false));
    }

    @Test public void nameCountsWhenAPromptQuotesIt() throws Exception {
        String live = edit(LIVE, e -> e.setPrompt("s3", "这条心法叫{name}，急事才算"));
        assertEquals(Verdict.GATE, diff.check(live, edit(live, e -> e.setField("name", "随便看")), false));
        assertEquals(Verdict.OK, diff.check(LIVE, edit(LIVE, e -> e.setField("name", "随便看")), false));
    }

    @Test public void textOfAReferencedBlockCounts() throws Exception {
        // s2 的产出被提示词引用：它的文字也算影响执行
        String live = edit(LIVE, e -> e.setPrompt("s3", "他写的是：{s2.text}"));
        assertEquals(Verdict.GATE, diff.check(live, edit(live, e -> e.setText("s2", "title", "写什么都行")), false));
    }

    @Test public void unknownFieldsCount() throws Exception {
        assertEquals(Verdict.GATE, diff.check(LIVE, edit(LIVE, e -> e.setField("future", 1)), false));
    }

    @Test public void turningOffOrDeletingIsFreeOutsideTheLock() throws Exception {
        String off = XinfaSpec.parse(LIVE).with("mode", XinfaSpec.MODE_OFF);
        assertEquals(Verdict.OK, diff.check(LIVE, off, false));
        assertEquals(Verdict.OK, diff.check(LIVE, null, false));
        String draft = edit(off, e -> e.remove("s6"));
        assertEquals(Verdict.OK, diff.check(LIVE, draft, false));
    }

    @Test public void offLoosenOnIsStillComparedWithTheLastLiveVersion() throws Exception {
        // 关掉、改松、改 25 次草稿、再打开：和 spec_live 比，仍要过门
        String cur = XinfaSpec.parse(LIVE).with("mode", XinfaSpec.MODE_OFF);
        cur = edit(cur, e -> e.remove("s6"));
        for (int i = 0; i < 25; i++) {
            final int n = i;
            cur = edit(cur, e -> e.setText("s5", "text", "第 " + n + " 版"));
        }
        String back = XinfaSpec.parse(cur).with("mode", XinfaSpec.MODE_LIVE);
        assertEquals(Verdict.GATE, diff.check(LIVE, back, false));
    }

    @Test public void addingARestrictionIsFree() throws Exception {
        String noRestrict = edit(LIVE, e -> e.remove("s6"));
        assertFalse(diff.hasRestrict(XinfaSpec.parse(noRestrict)));
        assertEquals(Verdict.OK, diff.check(noRestrict, LIVE, false));
        assertEquals(Verdict.OK, diff.check(null, LIVE, false));
    }

    @Test public void chainTargetWithRestrictCounts() throws Exception {
        final String target = LIVE;
        SpecDiff d = new SpecDiff(BlockRegistry.standard(), id -> "bedtime".equals(id) ? target : null);
        String chain = "{\"v\":1,\"id\":\"c\",\"name\":\"c\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],"
                + "\"steps\":[{\"id\":\"s\",\"b\":\"flow.chain\",\"p\":{\"target\":\"bedtime\"}}]}";
        assertTrue(d.hasRestrict(XinfaSpec.parse(chain)));
    }

    @Test public void canonicalIgnoresKeyOrderAndNumberForm() throws Exception {
        assertEquals(SpecDiff.canonical(new JSONObject("{\"a\":1,\"b\":{\"c\":2.0,\"d\":[1,\"x\"]}}")),
                SpecDiff.canonical(new JSONObject("{\"b\":{\"d\":[1.0,\"x\"],\"c\":2},\"a\":1.0}")));
    }

    /** 改了又改回去、按两下「＋」「−」回到原处：执行起来一样，不该过门（#41 复查留给 4b）。 */
    @Test public void changedAndChangedBackIsNotAChange() throws Exception {
        SpecDiff d = new SpecDiff(BlockRegistry.standard(), null);
        SpecEdit e = new SpecEdit(LIVE);
        e.setParam("s2", "min_chars", 9);
        e.setParam("s2", "min_chars", null);
        assertEquals(SpecDiff.Verdict.OK, d.check(LIVE, e.json(), false));
        e.setParam("s2", "min_chars", 5); // 明写出来的默认值
        assertEquals(SpecDiff.Verdict.OK, d.check(LIVE, e.json(), false));
        e.setParam("s2", "min_chars", 4);
        assertEquals(SpecDiff.Verdict.GATE, d.check(LIVE, e.json(), false));
        // 往分叉里加一块又删掉，留下空的 else
        String noElse = LIVE.replace(",\"else\":[{\"id\":\"s6\",\"b\":\"act.cover\",\"p\":{\"minutes\":30}}]", "")
                .replace("phone.notify\",\"t\":{\"text\":\"给你 10 分钟\"}", "act.cover\"");
        SpecEdit f = new SpecEdit(noElse);
        f.remove(f.add(SpecEdit.Pos.branch("s4", SpecEdit.ELSE, 0), "phone.vibrate"));
        assertTrue(f.json(), f.json().contains("\"else\":[]"));
        assertEquals(SpecDiff.Verdict.OK, d.check(noElse, f.json(), false));
    }
}
