package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 编辑器问的「这个位置」：能用哪些结果、放不放得了，和校验器说的要一致（11.14）。 */
public class SpecScopeTest {

    private static final BlockRegistry REG = BlockRegistry.standard();

    private static List<String> keys(XinfaSpec s, SpecEdit.Pos at, Output.Type... types) {
        List<String> out = new ArrayList<>();
        for (SpecScope.Ref r : SpecScope.refs(REG, s, at, types)) out.add(r.key());
        return out;
    }

    @Test public void onlyResultsThatSurelyRanBefore() throws Exception {
        // s1 s2 s3 s4(如果: s5 / 否则: s6)
        XinfaSpec s = XinfaSpec.parse(Fixtures.BEDTIME);
        assertTrue(keys(s, SpecEdit.Pos.top("steps", 0)).isEmpty());
        assertTrue(keys(s, SpecEdit.Pos.top("triggers", 1)).isEmpty());
        assertEquals("[s1.ok, s2.text, s2.chars]", keys(s, SpecEdit.Pos.top("steps", 2)).toString());
        assertEquals("[s2.text, s3.say]", keys(s, SpecEdit.Pos.branch("s4", SpecEdit.ELSE, 0), Output.Type.TEXT).toString());
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        String in = e.add(SpecEdit.Pos.branch("s4", SpecEdit.THEN, 0), "ui.reason");
        s = XinfaSpec.parse(e.json());
        assertTrue(keys(s, SpecEdit.Pos.branch("s4", SpecEdit.THEN, 1)).contains(in + ".text"));
        assertFalse(keys(s, SpecEdit.Pos.branch("s4", SpecEdit.ELSE, 1)).contains(in + ".text"));
        assertFalse(keys(s, SpecEdit.Pos.top("steps", 4)).contains(in + ".text"));
    }

    @Test public void saysWhyABlockDoesNotFit() throws Exception {
        XinfaSpec s = XinfaSpec.parse(Fixtures.BEDTIME);
        SpecEdit.Pos first = SpecEdit.Pos.top("steps", 0);
        assertEquals(SpecScope.Problem.TRIGGER_IN_STEPS, SpecScope.placeProblem(REG, s, first, REG.get("trigger.daily")));
        assertEquals(SpecScope.Problem.NOT_A_TRIGGER,
                SpecScope.placeProblem(REG, s, SpecEdit.Pos.top("triggers", 0), REG.get("ui.card")));
        assertEquals(SpecScope.Problem.NOTHING_TO_TEST, SpecScope.placeProblem(REG, s, first, REG.get("flow.if")));
        assertEquals(SpecScope.Problem.NEEDS_BLOCK, SpecScope.placeProblem(REG, s, first, REG.get("ai.review_reason")));
        assertNull(SpecScope.placeProblem(REG, s, SpecEdit.Pos.top("steps", 2), REG.get("ai.review_reason")));
        assertEquals(SpecScope.Problem.IF_TOO_DEEP, SpecScope.placeProblem(REG, s,
                SpecEdit.Pos.branch("s4", SpecEdit.THEN, 0), REG.get("flow.if")));
        assertNull(SpecScope.placeProblem(REG, s, SpecEdit.Pos.top("steps", 3), REG.get("flow.if")));
    }

    /** 库里说能放的，放下去以后新的那块不能有「放错地方」这类毛病；列得出的引用，校验都得过。 */
    @Test public void agreesWithTheValidator() throws Exception {
        Random rnd = new Random(7);
        SpecValidator v = new SpecValidator(REG, Integer.MAX_VALUE);
        int placed = 0;
        for (int round = 0; round < 400; round++) {
            SpecEdit e = new SpecEdit(BuiltinSpecs.blank("u1", "x"));
            e.add(SpecEdit.Pos.top("triggers", 0), "trigger.window");
            for (int k = 0; k < 8; k++) {
                XinfaSpec s = XinfaSpec.parse(e.json());
                SpecEdit.Pos at = SpecEdit.Pos.top("steps", rnd.nextInt(s.steps().size() + 1));
                for (SpecStep x : s.steps()) {
                    if ("flow.if".equals(x.block()) && rnd.nextBoolean()) {
                        at = SpecEdit.Pos.branch(x.id(), rnd.nextBoolean() ? SpecEdit.THEN : SpecEdit.ELSE, rnd.nextInt(3));
                    }
                }
                BlockDef d = REG.all().get(rnd.nextInt(REG.size()));
                if (SpecScope.placeProblem(REG, s, at, d) != null) continue;
                String id = e.add(at, d.id);
                s = XinfaSpec.parse(e.json());
                SpecEdit.Pos now = SpecScope.posOf(s, id);
                List<SpecScope.Ref> refs = SpecScope.refs(REG, s, now);
                if ("flow.if".equals(d.id)) {
                    SpecScope.Ref r = refs.get(rnd.nextInt(refs.size()));
                    JSONObject w = new JSONObject().put("ref", r.key()).put("op", "==");
                    switch (r.output.type) {
                        case BOOL: w.put("value", true); break;
                        case NUMBER: w.put("value", 1); break;
                        case TIME: w.put("value", "22:00"); break;
                        default: w.put("value", ""); break;
                    }
                    e.setWhen(id, w);
                } else if ("flow.chain".equals(d.id)) {
                    e.setParam(id, "target", "u2");
                } else if ("flow.logic".equals(d.id)) {
                    org.json.JSONArray cs = new org.json.JSONArray();
                    for (int c = 0, n = 1 + rnd.nextInt(3); c < n; c++) {
                        SpecScope.Ref r = refs.get(rnd.nextInt(refs.size()));
                        cs.put(XinfaStepPageless.defaultWhen(r));
                    }
                    e.setConds(id, cs);
                } else if (!refs.isEmpty() && d.hasPrompt()) {
                    e.setPrompt(id, "{" + refs.get(rnd.nextInt(refs.size())).key() + "}");
                }
                placed++;
                SpecValidator.Result r = v.validate(XinfaSpec.parse(e.json()));
                for (SpecValidator.Issue i : r.issues) {
                    assertNotEquals(i + "\n" + e.json(), id, i.step);
                }
            }
        }
        assertTrue("placed " + placed, placed > 1000);
    }

    @Test public void warnsWhenOnlyCheckedOnce() throws Exception {
        XinfaSpec s = XinfaSpec.parse(Fixtures.BEDTIME);
        assertFalse(SpecScope.looksOnlyOnce(s, s.steps().get(0)));
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        e.add(SpecEdit.Pos.top("triggers", 1), "trigger.daily");
        s = XinfaSpec.parse(e.json());
        assertTrue(SpecScope.looksOnlyOnce(s, s.steps().get(0)));
        assertFalse(SpecScope.looksOnlyOnce(s, s.steps().get(1)));
    }

    @Test public void blankAndCopyAreDrafts() throws Exception {
        XinfaSpec b = XinfaSpec.parse(BuiltinSpecs.blank("u1", "新心法"));
        assertEquals(XinfaSpec.MODE_DRAFT, b.mode());
        SpecValidator.Result r = new SpecValidator(REG, 1).validate(b);
        assertFalse(r.needsUpdate());
        assertTrue(r.has(SpecValidator.Code.NO_TRIGGER));
        assertTrue(r.has(SpecValidator.Code.NO_STEP));
        XinfaSpec shadow = XinfaSpec.parse(BuiltinSpecs.template(BuiltinSpecs.DISTRACT_SHADOW, null).toString());
        XinfaSpec c = XinfaSpec.parse(BuiltinSpecs.copyOf(shadow, "u2", "副本"));
        assertEquals("u2", c.id());
        assertEquals(XinfaSpec.MODE_DRAFT, c.mode());
        assertEquals(0, c.rev());
        assertFalse(c.hidden());
        assertFalse(c.hasDrivenBy());
        assertEquals(shadow.allSteps().size(), c.allSteps().size());
    }

    /** 看得见的都要真能用：现在只有「盖住软件」没做好（4f）。 */
    @Test public void libraryHidesUnfinishedBlocks() {
        for (BlockDef d : REG.all()) assertEquals(d.id, !"act.cover".equals(d.id), d.ready);
    }

    /** 带提示词的积木不一定有「轮数」：出卡时取轮数不能空指针（「AI 说一句」就没有）。 */
    @Test public void chatRoundsForEveryBlockWithAPrompt() throws Exception {
        for (BlockDef d : REG.all()) {
            if (!d.hasPrompt()) continue;
            SpecStep bare = XinfaSpec.parse("{\"steps\":[{\"id\":\"x\",\"b\":\"" + d.id + "\"}]}").steps().get(0);
            assertTrue(d.id, SpecScope.chatRounds(d, bare) >= 1);
        }
        SpecStep chat = XinfaSpec.parse("{\"steps\":[{\"id\":\"x\",\"b\":\"ui.chat\",\"p\":{\"rounds\":5}}]}")
                .steps().get(0);
        assertEquals(5, SpecScope.chatRounds(REG.get("ui.chat"), chat));
        SpecStep line = XinfaSpec.parse("{\"steps\":[{\"id\":\"x\",\"b\":\"ui.ai_line\"}]}").steps().get(0);
        assertEquals(3, SpecScope.chatRounds(REG.get("ui.ai_line"), line));
    }

    @Test public void permissionsListedOnce() throws Exception {
        assertEquals("[accessibility, overlay, notification]",
                SpecScope.permissions(REG, XinfaSpec.parse(Fixtures.BEDTIME)).toString());
    }
}
