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

    /** 晚间收束拷出来换了 id，写死的那几句（只商量、不锁软件、别问几点睡）照样带着。 */
    @Test public void nightCopyKeepsTheNightGuard() throws Exception {
        XinfaSpec copy = XinfaSpec.parse(SpecTemplates.make(SpecTemplates.NIGHT, "u7", "晚间收束", null));
        String note = "「到点睡觉」开着，22:30 会另外问他几点睡。";
        String p = BuiltinSpecs.fixedChatPrompt(copy, 3, note);
        assertEquals(BuiltinSpecs.fixedChatPrompt(BuiltinSpecs.NIGHT, 3, note), p);
        assertTrue(p.contains("不会锁软件"));
        assertTrue(p.contains("不要问他几点睡"));
        // 再复制一份也还带着；别的模板不带
        XinfaSpec again = XinfaSpec.parse(BuiltinSpecs.copyOf(copy, "u8", "副本"));
        assertTrue(BuiltinSpecs.fixedChatPrompt(again, 3, null).contains("不会锁软件"));
        XinfaSpec other = XinfaSpec.parse(SpecTemplates.make(SpecTemplates.LONG_SCROLL, "u6", "x", null));
        assertFalse(BuiltinSpecs.fixedChatPrompt(other, 3, null).contains("不会锁软件"));
    }

    /** 任务到点收尾那张卡没有输入框，文字不能叫人写。 */
    @Test public void taskWrapDoesNotAskToWrite() throws Exception {
        XinfaSpec s = XinfaSpec.parse(SpecTemplates.make(SpecTemplates.TASK_WRAP, "u5", "x", null));
        assertFalse(s.body().contains("写"));
        assertFalse(SpecTemplates.byKey(SpecTemplates.TASK_WRAP).desc(false).contains("记下"));
    }
}
