package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class SpecTemplatesTest {

    private final BlockRegistry reg = BlockRegistry.standard();

    private static List<String> keys(List<SpecTemplates.Template> ts) {
        List<String> out = new ArrayList<>();
        for (SpecTemplates.Template t : ts) out.add(t.key);
        return out;
    }

    @Test public void firstBatchIsThere() {
        List<String> k = keys(SpecTemplates.available(reg));
        assertTrue(k.contains(SpecTemplates.PRECLASS));
        assertTrue(k.contains(SpecTemplates.NIGHT));
        assertTrue(k.contains(SpecTemplates.LONG_SCROLL));
        assertTrue(k.contains(SpecTemplates.TASK_WRAP));
    }

    /** 用到的积木没做好，那个模板不出现：每周回顾等 4d，到点放下手机等 4f。 */
    @Test public void templatesWithUnfinishedBlocksStayHidden() {
        for (String key : new String[] {SpecTemplates.WEEKLY, SpecTemplates.PHONE_DOWN}) {
            boolean blocksReady = true;
            try {
                XinfaSpec s = XinfaSpec.parse(SpecTemplates.make(key, "u1", "x", null));
                List<SpecStep> all = new ArrayList<>(s.triggers());
                all.addAll(s.allSteps());
                for (SpecStep st : all) {
                    BlockDef d = reg.get(st.block());
                    if (d == null || !d.ready) blocksReady = false;
                }
            } catch (SpecException e) {
                fail(e.getMessage());
            }
            assertEquals(key, blocksReady, keys(SpecTemplates.available(reg)).contains(key));
        }
    }

    /** 每个模板拷出来都要校验通过；以后积木做好了出现的那些，这里也一起查到。 */
    @Test public void everyAvailableTemplateValidates() throws Exception {
        SpecValidator v = new SpecValidator(reg, Integer.MAX_VALUE);
        assertFalse(SpecTemplates.available(reg).isEmpty());
        for (SpecTemplates.Template t : SpecTemplates.available(reg)) {
            for (String body : new String[] {null, "我自己写的正文"}) {
                XinfaSpec s = XinfaSpec.parse(SpecTemplates.make(t.key, "u9", t.zh, body));
                assertTrue(t.key + " " + v.validate(s).issues, v.validate(s).ok());
                assertEquals("u9", s.id());
                assertEquals(t.zh, s.name());
                assertEquals(XinfaSpec.MODE_DRAFT, s.mode());
                assertEquals(0, s.rev());
                assertFalse(s.hidden());
                assertFalse(s.hasDrivenBy());
                if (body != null) assertEquals(body, s.body());
                assertFalse(t.key, s.body().trim().isEmpty());
                assertFalse(t.desc(false).isEmpty());
                assertFalse(t.name(true).isEmpty());
            }
        }
    }

    @Test public void copiesAreIndependent() throws Exception {
        String a = SpecTemplates.make(SpecTemplates.LONG_SCROLL, "ua", "一", null);
        String b = SpecTemplates.make(SpecTemplates.LONG_SCROLL, "ub", "二", null);
        assertNotEquals(new JSONObject(a).getString("id"), new JSONObject(b).getString("id"));
        new SpecEdit(a).remove("s3");
        assertEquals(a, SpecTemplates.make(SpecTemplates.LONG_SCROLL, "ua", "一", null));
    }

    @Test public void unknownTemplate() {
        try {
            SpecTemplates.make("nope", "u1", "x", null);
            fail();
        } catch (SpecException expected) {
            // ok
        }
        assertNull(SpecTemplates.byKey("nope"));
        assertNotNull(SpecTemplates.byKey(SpecTemplates.TASK_WRAP));
    }
}
