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
    }
}
