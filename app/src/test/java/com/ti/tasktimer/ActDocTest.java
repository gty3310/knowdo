package com.ti.tasktimer;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * ActDoc 纯逻辑测试（纯 JVM）：钉住 v2.20.0 便签文档的往返、对账与绑定
 * 口径——段落序列是文档的账，任务本体在 tasks 表，这里只管顺序与字段解析。
 * 跑法与 ChatCopyTextTest 相同：javac + JUnitCore 直跑（org.json 用真 jar）。
 */
public class ActDocTest {

    private static ActDoc.TaskLine tl(String id, String title, String pri, int dur, boolean done) {
        return new ActDoc.TaskLine(id, title, pri, dur, done);
    }

    private static Map<String, ActDoc.TaskLine> byId(ActDoc.TaskLine... tls) {
        Map<String, ActDoc.TaskLine> m = new HashMap<>();
        for (ActDoc.TaskLine t : tls) m.put(t.id, t);
        return m;
    }

    @Test public void markdownRoundTrip() {
        List<ActDoc.Seg> segs = new ArrayList<>();
        segs.add(ActDoc.Seg.text(ActDoc.T_H1, "今天"));
        segs.add(ActDoc.Seg.task("a"));
        segs.add(ActDoc.Seg.task("b"));
        segs.add(ActDoc.Seg.text(ActDoc.T_TEXT, "先静心，再动手"));
        segs.add(ActDoc.Seg.text(ActDoc.T_BULLET, "备忘一条"));
        segs.add(ActDoc.Seg.task("c"));
        Map<String, ActDoc.TaskLine> m = byId(
                tl("a", "太极", "must", 30, false),
                tl("b", "回微信消息", null, 8, false),
                tl("c", "给爸爸发文章", "important", 10, true));
        String md = ActDoc.toMarkdown(segs, m);
        assertEquals("# 今天\n"
                + "- [ ] 太极 [必] [30分]\n"
                + "- [ ] 回微信消息 [8分]\n"
                + "先静心，再动手\n"
                + "- 备忘一条\n"
                + "- [x] 给爸爸发文章 [重要] [10分]", md);
        List<ActDoc.Seg> back = ActDoc.parseMarkdown(md);
        assertEquals(6, back.size());
        assertEquals(ActDoc.T_H1, back.get(0).type);
        assertEquals("今天", back.get(0).text);
        assertEquals("太极", back.get(1).pTitle);
        assertEquals("must", back.get(1).pPriority);
        assertEquals(30, back.get(1).pDuration);
        assertEquals(false, back.get(1).pDone);
        assertEquals("回微信消息", back.get(2).pTitle);
        assertNull(back.get(2).pPriority);
        assertEquals(8, back.get(2).pDuration);
        assertEquals(ActDoc.T_TEXT, back.get(3).type);
        assertEquals(ActDoc.T_BULLET, back.get(4).type);
        assertEquals("给爸爸发文章", back.get(5).pTitle);
        assertEquals("important", back.get(5).pPriority);
        assertEquals(true, back.get(5).pDone);
    }

    @Test public void tailMarksUnparseableKeptInTitle() {
        Object[] r = ActDoc.parseTaskTail("整理 [相册] 照片 [20分]");
        assertEquals("整理 [相册] 照片", r[0]);
        assertEquals(20, r[2]);
        Object[] r2 = ActDoc.parseTaskTail("买票 [必]");
        assertEquals("买票", r2[0]);
        assertEquals("must", r2[1]);
        assertEquals(-1, r2[2]);
        Object[] r3 = ActDoc.parseTaskTail("散步 [休闲] [15分钟]");
        assertEquals("散步", r3[0]);
        assertEquals("leisure", r3[1]);
        assertEquals(15, r3[2]);
    }

    @Test public void reconcileDropsDeletedAndAppendsMissing() {
        List<ActDoc.Seg> segs = new ArrayList<>();
        segs.add(ActDoc.Seg.text(ActDoc.T_H1, "今天"));
        segs.add(ActDoc.Seg.task("gone"));
        segs.add(ActDoc.Seg.task("b"));
        segs.add(ActDoc.Seg.task("b")); // 重复引用只留一次
        List<ActDoc.Seg> out = ActDoc.reconcile(segs, Arrays.asList("a", "b", "c"));
        assertEquals(4, out.size());
        assertEquals(ActDoc.T_H1, out.get(0).type);
        assertEquals("b", out.get(1).taskId);
        assertEquals("a", out.get(2).taskId);
        assertEquals("c", out.get(3).taskId);
    }

    @Test public void bindByTitleThenByOrder() {
        List<ActDoc.TaskLine> old = Arrays.asList(
                tl("1", "太极", "must", 30, false),
                tl("2", "回微信", null, 8, false),
                tl("3", "读书", null, 20, false));
        // 改序＋改名＋新增：太极挪到最后、回微信改名、读书删行、新任务一行
        String md = "- [ ] 回微信消息 [8分]\n"
                + "- [ ] 新任务一则 [15分]\n"
                + "- [ ] 太极 [必] [30分]";
        List<ActDoc.Seg> parsed = ActDoc.parseMarkdown(md);
        List<String> bind = ActDoc.bindTasks(parsed, old);
        assertEquals("2", bind.get(0)); // 改名按序对位认回「回微信」
        assertNull(bind.get(1));        // 新任务
        assertEquals("1", bind.get(2)); // 太极按标题精确匹配（哪怕挪了位置）
    }

    @Test public void jsonRoundTripAndMerge() throws Exception {
        List<ActDoc.Seg> segs = new ArrayList<>();
        segs.add(ActDoc.Seg.text(ActDoc.T_H2, "上午"));
        segs.add(ActDoc.Seg.task("x"));
        JSONObject j = ActDoc.toJson(segs, 1234L);
        List<ActDoc.Seg> back = ActDoc.fromJson(new JSONObject(j.toString()));
        assertTrue(ActDoc.segsEqual(segs, back));
        JSONObject older = ActDoc.toJson(segs, 1000L);
        JSONObject newer = ActDoc.toJson(segs, 2000L);
        assertEquals(2000L, ActDoc.merge(older, newer).optLong("updated_at"));
        assertEquals(2000L, ActDoc.merge(newer, older).optLong("updated_at"));
        assertEquals(older, ActDoc.merge(older, null));
        assertEquals(newer, ActDoc.merge(null, newer));
    }
}
