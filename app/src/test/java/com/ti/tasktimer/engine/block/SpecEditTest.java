package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SpecEditTest {

    private static List<String> ids(String json, String list) throws Exception {
        List<String> out = new ArrayList<>();
        JSONArray a = new JSONObject(json).optJSONArray(list);
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.getJSONObject(i).getString("id"));
        return out;
    }

    private static List<String> branch(String json, String ifId, String which) throws Exception {
        for (SpecStep s : XinfaSpec.parse(json).steps()) {
            if (s.id().equals(ifId)) {
                List<String> out = new ArrayList<>();
                for (SpecStep x : SpecEdit.THEN.equals(which) ? s.thenSteps() : s.elseSteps()) out.add(x.id());
                return out;
            }
        }
        return null;
    }

    @Test public void addRemoveDuplicateKeepUnknownFields() throws Exception {
        JSONObject o = new JSONObject(Fixtures.BEDTIME);
        o.put("future_field", "keep me");
        SpecEdit e = new SpecEdit(o.toString());
        String id = e.add(SpecEdit.Pos.top("steps", 1), "phone.vibrate");
        assertEquals(id, ids(e.json(), "steps").get(1));
        assertEquals("keep me", new JSONObject(e.json()).getString("future_field"));
        String copy = e.duplicate("s4");
        assertNotEquals("s4", copy);
        Set<String> all = new HashSet<>();
        for (SpecStep s : XinfaSpec.parse(e.json()).allSteps()) assertTrue("dup id " + s.id(), all.add(s.id()));
        assertTrue(e.remove(id));
        assertFalse(ids(e.json(), "steps").contains(id));
    }

    @Test public void newIdsNeverReuseRemovedOnes() throws Exception {
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String id = e.add(SpecEdit.Pos.top("steps", 0), "phone.vibrate");
            assertTrue(seen.add(id));
            assertFalse(id.matches("s[0-9]+"));
            e.remove(id);
        }
    }

    @Test public void moveAcrossBranchBoundaries() throws Exception {
        // s1 s2 s3 s4(if: then s5, else s6)
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        assertTrue(e.moveDown("s3")); // 下面是「如果」：进它的「如果」段开头
        assertEquals(java.util.Arrays.asList("s3", "s5"), branch(e.json(), "s4", SpecEdit.THEN));
        assertTrue(e.moveDown("s3"));
        assertEquals(java.util.Arrays.asList("s5", "s3"), branch(e.json(), "s4", SpecEdit.THEN));
        assertTrue(e.moveDown("s3")); // 段尾再下移：进「否则」段开头
        assertEquals(java.util.Arrays.asList("s3", "s6"), branch(e.json(), "s4", SpecEdit.ELSE));
        assertTrue(e.moveDown("s3"));
        assertTrue(e.moveDown("s3")); // 「否则」段尾：出来放在「如果」后面
        assertEquals(java.util.Arrays.asList("s1", "s2", "s4", "s3"), ids(e.json(), "steps"));
        assertFalse(e.moveDown("s3"));
        // 反过来上移一路回去
        assertTrue(e.moveUp("s3")); // 进「否则」段末尾
        assertEquals(java.util.Arrays.asList("s6", "s3"), branch(e.json(), "s4", SpecEdit.ELSE));
        assertTrue(e.moveUp("s3"));
        assertTrue(e.moveUp("s3")); // 「否则」段顶：进「如果」段末尾
        assertEquals(java.util.Arrays.asList("s5", "s3"), branch(e.json(), "s4", SpecEdit.THEN));
        assertTrue(e.moveUp("s3"));
        assertTrue(e.moveUp("s3")); // 「如果」段顶：出来放在「如果」前面
        assertEquals(java.util.Arrays.asList("s1", "s2", "s3", "s4"), ids(e.json(), "steps"));
    }

    @Test public void ifCannotEnterAnotherIfAndTriggersStayTriggers() throws Exception {
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        String if2 = e.add(SpecEdit.Pos.top("steps", 4), "flow.if");
        assertTrue(e.moveUp(if2)); // 「如果」只和邻居换位，不进别的「如果」
        assertEquals(java.util.Arrays.asList("s1", "s2", "s3", if2, "s4"), ids(e.json(), "steps"));
        assertFalse(e.move(if2, SpecEdit.Pos.branch("s4", SpecEdit.THEN, 0)));
        assertFalse(e.move("t1", SpecEdit.Pos.top("steps", 0)));
        assertFalse(e.move("s1", SpecEdit.Pos.top("triggers", 0)));
    }

    @Test public void undoGoesBackToTheOriginal() throws Exception {
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        String before = SpecDiff.canonical(new JSONObject(e.json()));
        e.setParam("s6", "minutes", 10);
        e.setText("s2", "title", "睡吧");
        e.setPrompt("s3", "随便");
        e.moveUp("s2");
        e.remove("s5");
        e.add(SpecEdit.Pos.top("steps", 0), "phone.vibrate");
        e.setWhen("s4", new JSONObject().put("ref", "s2.chars").put("op", ">").put("value", 3));
        while (e.undo()) { }
        assertEquals(before, SpecDiff.canonical(new JSONObject(e.json())));
    }

    @Test public void undoKeepsAtMostTwentySteps() throws Exception {
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        for (int i = 0; i < 30; i++) e.setParam("s6", "minutes", i + 1);
        assertEquals(SpecEdit.MAX_UNDO, e.undoDepth());
        while (e.undo()) { }
        assertEquals(10, XinfaSpec.parse(e.json()).allSteps().get(5).param("minutes"));
    }

    @Test public void failedMoveChangesNothing() throws Exception {
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        String before = e.json();
        assertFalse(e.move("s1", SpecEdit.Pos.branch("nope", SpecEdit.THEN, 0)));
        assertEquals(before, e.json());
        assertFalse(e.canUndo());
        assertFalse(e.allowedBeside("s4", "s5"));
        assertFalse(e.allowedBeside("t1", "s1"));
        assertTrue(e.allowedBeside("s1", "s2")); // 原地也算合规，只是不动
        assertTrue(e.allowedBeside("s1", "s6"));
        assertTrue(e.allowed("s1", "s4", SpecEdit.ELSE));
        assertFalse(e.allowed("s4", "s4", SpecEdit.THEN));
    }

    @Test public void duplicatedIfPointsAtItsOwnSteps() throws Exception {
        // 「如果」里：写理由 → 审理由 → 文字和提示词都引用里面的那块，外面引用 s0
        String json = "{\"v\":1,\"id\":\"u1\",\"name\":\"x\",\"mode\":\"draft\",\"rev\":0,"
                + "\"triggers\":[{\"id\":\"t1\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"s0\",\"b\":\"ui.options\"},"
                + "{\"id\":\"s1\",\"b\":\"flow.if\",\"when\":{\"ref\":\"s0.choice\",\"op\":\"==\",\"value\":1},\"then\":["
                + "{\"id\":\"s2\",\"b\":\"ui.reason\"},"
                + "{\"id\":\"s3\",\"b\":\"ui.ai_line\",\"prompt\":\"他说{s2.text}，选了{s0.choice}\"},"
                + "{\"id\":\"s4\",\"b\":\"phone.notify\",\"t\":{\"text\":\"{s3.line} {now}\"}},"
                + "{\"id\":\"s5\",\"b\":\"write.ledger\",\"p\":{\"type\":\"{s2.text}\"}}]}]}";
        SpecEdit e = new SpecEdit(json);
        String copy = e.duplicate("s1");
        XinfaSpec s = XinfaSpec.parse(e.json());
        assertTrue(new SpecValidator(BlockRegistry.standard(), 1).validate(s).issues.toString(),
                new SpecValidator(BlockRegistry.standard(), 1).validate(s).ok());
        SpecStep c = s.steps().get(2);
        assertEquals(copy, c.id());
        assertEquals("s0.choice", c.when().getString("ref")); // 指向外面的不动
        String reason = c.thenSteps().get(0).id();
        String line = c.thenSteps().get(1).id();
        assertEquals("他说{" + reason + ".text}，选了{s0.choice}", c.thenSteps().get(1).prompt());
        assertEquals("{" + line + ".line} {now}", c.thenSteps().get(2).text("text"));
        assertEquals("{" + reason + ".text}", c.thenSteps().get(3).param("type"));
        // 原来那份没被带着改
        assertEquals("他说{s2.text}，选了{s0.choice}", s.steps().get(1).thenSteps().get(1).prompt());
    }

    @Test public void backToDefaultLeavesNoEmptyBag() throws Exception {
        SpecEdit e = new SpecEdit("{\"steps\":[{\"id\":\"a\",\"b\":\"ui.reason\"}]}");
        String before = e.json();
        e.setParam("a", "min_chars", 9);
        e.setText("a", "title", "嗯");
        e.setParam("a", "min_chars", null);
        e.setText("a", "title", null);
        assertEquals(before, e.json());
    }

    @Test public void limitsAndReplaceAllCanBeUndone() throws Exception {
        SpecEdit e = new SpecEdit("{\"steps\":[]}");
        String before = e.json();
        e.setLimit("max_per_day", 3);
        assertEquals(3, XinfaSpec.parse(e.json()).maxPerDay());
        e.setLimit("max_per_day", 0);
        assertFalse(new JSONObject(e.json()).has("limits"));
        e.replaceAll(Fixtures.BEDTIME);
        assertEquals("bedtime", XinfaSpec.parse(e.json()).id());
        assertTrue(e.undo());
        assertTrue(e.undo());
        assertTrue(e.undo());
        assertEquals(before, e.json());
    }

    // ---------------- 拖动（4c）：和上下移走同一个 move ----------------

    @Test public void dragBesideAnotherBlock() throws Exception {
        // s1 s2 s3 s4(if: then s5, else s6)
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        assertTrue(e.moveBeside("s1", "s3", true)); // 往后拖：放在 s3 后面
        assertEquals(java.util.Arrays.asList("s2", "s3", "s1", "s4"), ids(e.json(), "steps"));
        assertTrue(e.moveBeside("s1", "s2", false)); // 往前拖：放在 s2 前面
        assertEquals(java.util.Arrays.asList("s1", "s2", "s3", "s4"), ids(e.json(), "steps"));
        assertFalse(e.moveBeside("s1", "s2", false)); // 已经在那儿：不动、不占撤销
        assertFalse(e.moveBeside("s1", "s1", true));
        assertTrue(e.moveBeside("s2", "s6", false)); // 拖进「否则」段
        assertEquals(java.util.Arrays.asList("s2", "s6"), branch(e.json(), "s4", SpecEdit.ELSE));
        assertTrue(e.moveBeside("s5", "s1", false)); // 从分叉拖出来
        assertEquals(java.util.Arrays.asList("s5", "s1", "s3", "s4"), ids(e.json(), "steps"));
        assertEquals(4, e.undoDepth());
    }

    @Test public void dragKeepsTheSameRulesAsMove() throws Exception {
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        String before = e.json();
        assertFalse(e.moveBeside("s4", "s5", true)); // 「如果」不进分叉
        assertFalse(e.moveBeside("t1", "s1", true)); // 触发和步骤不互换
        assertFalse(e.moveBeside("s1", "t1", false));
        assertFalse(e.moveBeside("nope", "s1", false));
        assertFalse(e.moveBeside("s1", "nope", false));
        assertEquals(before, e.json());
        assertFalse(e.canUndo());
        assertFalse(e.allowedBeside("s4", "s5"));
        assertFalse(e.allowedBeside("t1", "s1"));
        assertTrue(e.allowedBeside("s1", "s2")); // 原地也算合规，只是不动
        assertTrue(e.allowedBeside("s1", "s6"));
        assertTrue(e.allowed("s1", "s4", SpecEdit.ELSE));
        assertFalse(e.allowed("s4", "s4", SpecEdit.THEN));
    }

    @Test public void dragToTheEndOfAList() throws Exception {
        SpecEdit e = new SpecEdit(Fixtures.BEDTIME);
        assertFalse(e.moveToEnd("s4", null, "steps")); // 已经在最后
        assertTrue(e.moveToEnd("s1", null, "steps"));
        assertEquals(java.util.Arrays.asList("s2", "s3", "s4", "s1"), ids(e.json(), "steps"));
        assertTrue(e.moveToEnd("s2", "s4", SpecEdit.THEN));
        assertEquals(java.util.Arrays.asList("s5", "s2"), branch(e.json(), "s4", SpecEdit.THEN));
        assertFalse(e.moveToEnd("s4", "s4", SpecEdit.ELSE));
        assertTrue(e.undo());
        assertTrue(e.undo());
        assertEquals(java.util.Arrays.asList("s1", "s2", "s3", "s4"), ids(e.json(), "steps"));
    }
}
