package com.ti.tasktimer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * MdText 解析层测试（纯 JVM，只测 parse 模型，不碰 Android span）：
 * 覆盖用户 2026-11-29 截图里坏掉的形态——表格、粗体、标题——以及流式
 * 半截标记不吞字、snake_case 不被斜体吃、代码里的标记不解析。
 * 跑法与 DynUiLogicTest 相同：javac + JUnitCore 直跑（沙箱里 Gradle
 * 的 testReleaseUnitTest 死于执行器内部 NPE，与被测代码无关）。
 */
public class MdTextTest {

    private static boolean hasSpan(MdText.Parsed p, int type) {
        for (MdText.Span s : p.spans) if (s.type == type) return true;
        return false;
    }

    @Test public void boldStrippedAndSpanned() {
        MdText.Parsed p = MdText.parse("先说**重点**再说");
        assertEquals("先说重点再说", p.text);
        assertTrue(hasSpan(p, MdText.S_BOLD));
    }

    @Test public void unclosedBoldStaysLiteral() {
        MdText.Parsed p = MdText.parse("**没闭合的半截");
        assertEquals("**没闭合的半截", p.text);
        assertFalse(hasSpan(p, MdText.S_BOLD));
    }

    @Test public void unclosedItalicStaysLiteral() {
        MdText.Parsed p = MdText.parse("*半截");
        assertEquals("*半截", p.text);
        assertFalse(hasSpan(p, MdText.S_ITALIC));
    }

    @Test public void headingLevelAndBody() {
        MdText.Parsed p = MdText.parse("## 今天安排\n正文一行");
        assertEquals("今天安排\n正文一行", p.text);
        boolean lv2 = false;
        for (MdText.Span s : p.spans) {
            if (s.type == MdText.S_HEADING && s.level == 2 && s.start == 0) lv2 = true;
        }
        assertTrue(lv2);
    }

    @Test public void tableAlignsColumns() {
        String md = "| 名字 | 时长 |\n| --- | ---: |\n| 读经 | 30 |\n| 洗碗 | 5 |";
        MdText.Parsed p = MdText.parse(md);
        assertEquals("名字  时长\n读经    30\n洗碗     5", p.text);
        assertTrue(hasSpan(p, MdText.S_MONO));
        assertTrue(hasSpan(p, MdText.S_BOLD)); // 表头
    }

    @Test public void inlineCodeProtectsMarkers() {
        MdText.Parsed p = MdText.parse("写 `**不粗**` 样");
        assertEquals("写 **不粗** 样", p.text);
        assertTrue(hasSpan(p, MdText.S_CODE));
        assertFalse(hasSpan(p, MdText.S_BOLD));
    }

    @Test public void unclosedFenceStillCode() {
        MdText.Parsed p = MdText.parse("```\n半截代码");
        assertEquals("半截代码", p.text);
        assertTrue(hasSpan(p, MdText.S_CODE));
    }

    @Test public void linkKeepsTextAndUrl() {
        MdText.Parsed p = MdText.parse("看[知行](https://example.com/x)页");
        assertEquals("看知行页", p.text);
        boolean ok = false;
        for (MdText.Span s : p.spans) {
            if (s.type == MdText.S_LINK && "https://example.com/x".equals(s.arg)) ok = true;
        }
        assertTrue(ok);
    }

    @Test public void bulletListMarker() {
        MdText.Parsed p = MdText.parse("- 第一件\n- 第二件");
        assertEquals("· 第一件\n· 第二件", p.text);
    }

    @Test public void snakeCaseNotItalic() {
        MdText.Parsed p = MdText.parse("变量 a_b_c 在这");
        assertEquals("变量 a_b_c 在这", p.text);
        assertFalse(hasSpan(p, MdText.S_ITALIC));
    }

    @Test public void hrBecomesLine() {
        MdText.Parsed p = MdText.parse("上段\n\n---\n\n下段");
        assertTrue(p.text.contains("─"));
        assertTrue(p.text.startsWith("上段"));
        assertTrue(p.text.endsWith("下段"));
    }

    @Test public void quoteBlock() {
        MdText.Parsed p = MdText.parse("> 知而不行\n> 只是未知");
        assertEquals("知而不行\n只是未知", p.text);
        assertTrue(hasSpan(p, MdText.S_QUOTE));
    }

    @Test public void plainTextUnchanged() {
        MdText.Parsed p = MdText.parse("普通一句话\n第二行");
        assertEquals("普通一句话\n第二行", p.text);
        assertTrue(p.spans.isEmpty());
    }
}
