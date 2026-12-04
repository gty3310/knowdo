package com.ti.tasktimer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * ChatCopyText 纯逻辑测试（纯 JVM，不碰 Android）：钉住 v2.19.0 的复制
 * 纯净度口径——消息复制、编辑框复制、载回编辑，三条路都只能是内容本身，
 * 不许拼任务名/标题等任何前缀或包装。
 * 跑法与 PropFailLogTest 相同：javac + JUnitCore 直跑。
 */
public class ChatCopyTextTest {

    @Test public void messageCopyIsVerbatim() {
        String stored = "## 标题\n- 一行 **加粗** 的原文\n第二行";
        assertEquals(stored, ChatCopyText.forMessage(stored));
    }

    @Test public void messageCopyAddsNoTaskNamePrefix() {
        // 正文里就算自己带了任务名样式的字样，也原样保留——函数不增不删
        String stored = "正在聊：打扫房间卫生\n这是正文";
        assertEquals(stored, ChatCopyText.forMessage(stored));
    }

    @Test public void editBoxCopyIsBoxTextOnly() {
        String box = "笔记里写的几行字\n第二行";
        assertEquals(box, ChatCopyText.forEditBox(box));
    }

    @Test public void loadBackIsVerbatim() {
        String stored = "现在正在做的任务 增加 15min";
        assertEquals(stored, ChatCopyText.loadBack(stored));
    }

    @Test public void nullBecomesEmpty() {
        assertEquals("", ChatCopyText.forMessage(null));
        assertEquals("", ChatCopyText.forEditBox(null));
        assertEquals("", ChatCopyText.loadBack(null));
    }

    @Test public void emptyStaysEmpty() {
        assertEquals("", ChatCopyText.forMessage(""));
        assertEquals("", ChatCopyText.forEditBox(""));
        assertEquals("", ChatCopyText.loadBack(""));
    }
}
