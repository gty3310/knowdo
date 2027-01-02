package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

/** issue #24 定稿口径：四档归一、次数、上限取整（Math.round、最低 1 分）、放宽序、选项表。 */
public class EndTierTest {

    @Test public void normDefaultsToMedium() {
        assertEquals(EndTier.MEDIUM, EndTier.norm(null));
        assertEquals(EndTier.MEDIUM, EndTier.norm(""));
        assertEquals(EndTier.MEDIUM, EndTier.norm("weird"));
        assertEquals(EndTier.MEDIUM, EndTier.norm("medium"));
        assertEquals(EndTier.LIGHT, EndTier.norm("light"));
        assertEquals(EndTier.STRICT, EndTier.norm("strict"));
        assertEquals(EndTier.OPEN, EndTier.norm("open"));
    }

    @Test public void maxCounts() {
        assertEquals(0, EndTier.maxCount(EndTier.STRICT, 3));
        assertEquals(2, EndTier.maxCount(EndTier.MEDIUM, 3));
        assertEquals(3, EndTier.maxCount(EndTier.LIGHT, 3));
        assertEquals(5, EndTier.maxCount(EndTier.LIGHT, 9)); // 钳到 5
        assertEquals(1, EndTier.maxCount(EndTier.LIGHT, 0)); // 钳到 1，不给 0（P6）
        assertEquals(Integer.MAX_VALUE, EndTier.maxCount(EndTier.OPEN, 3));
    }

    @Test public void mediumCapsRoundHalfUpMinOne() {
        // 定稿示例：30 分钟 → 15 / 8；10 分钟 → 5 / 3
        assertEquals(15, EndTier.capMin(30, 1, EndTier.MEDIUM, 0));
        assertEquals(8, EndTier.capMin(30, 2, EndTier.MEDIUM, 0));
        assertEquals(5, EndTier.capMin(10, 1, EndTier.MEDIUM, 0));
        assertEquals(3, EndTier.capMin(10, 2, EndTier.MEDIUM, 0));
        // 最低 1 分钟：2 分钟的任务第 2 次 round(0.5)=1（Math.round 半入）
        assertEquals(1, EndTier.capMin(2, 2, EndTier.MEDIUM, 0));
        assertEquals(1, EndTier.capMin(1, 2, EndTier.MEDIUM, 0));
        // 第 3 次没有额度
        assertEquals(0, EndTier.capMin(30, 3, EndTier.MEDIUM, 0));
        assertEquals(0, EndTier.capMin(30, 0, EndTier.MEDIUM, 0));
    }

    @Test public void strictAndOpenCaps() {
        assertEquals(0, EndTier.capMin(30, 1, EndTier.STRICT, 0));
        assertEquals(EndTier.UNLIMITED, EndTier.capMin(30, 1, EndTier.OPEN, 0));
        assertEquals(EndTier.UNLIMITED, EndTier.capMin(30, 99, EndTier.OPEN, 0));
    }

    @Test public void lightCaps() {
        assertEquals(EndTier.UNLIMITED, EndTier.capMin(40, 1, EndTier.LIGHT, 0));
        assertEquals(20, EndTier.capMin(40, 1, EndTier.LIGHT, 50));
        assertEquals(10, EndTier.capMin(40, 3, EndTier.LIGHT, 25));
        assertEquals(1, EndTier.capMin(2, 1, EndTier.LIGHT, 25)); // round(0.5)=1
    }

    @Test public void loosenOrder() {
        assertTrue(EndTier.isLoosening(EndTier.STRICT, EndTier.MEDIUM));
        assertTrue(EndTier.isLoosening(EndTier.MEDIUM, EndTier.LIGHT));
        assertTrue(EndTier.isLoosening(EndTier.LIGHT, EndTier.OPEN));
        assertTrue(EndTier.isLoosening(EndTier.STRICT, EndTier.OPEN));
        assertFalse(EndTier.isLoosening(EndTier.OPEN, EndTier.LIGHT));
        assertFalse(EndTier.isLoosening(EndTier.MEDIUM, EndTier.MEDIUM));
        assertFalse(EndTier.isLoosening(null, EndTier.MEDIUM)); // null=medium，同级不算放宽
    }

    @Test public void optionsRespectCap() {
        List<Integer> o = EndTier.optionsFor(30, 8); // 中档第 2 次：cap 8
        assertTrue(o.contains(5));
        assertTrue(o.contains(8)); // cap 本身补进表
        assertFalse(o.contains(10));
        assertFalse(o.contains(15));
        List<Integer> un = EndTier.optionsFor(30, EndTier.UNLIMITED);
        assertTrue(un.contains(15)); // +50%
        assertTrue(un.contains(5) && un.contains(10));
        List<Integer> zero = EndTier.optionsFor(30, 0);
        assertTrue(zero.isEmpty());
    }

    @Test
    public void askedMinSkipsSecondChoiceOnlyWithinCap() {
        // 说过的时长在额度内：只确认，不重选
        assertEquals(10, EndTier.askedMin(600, 15));
        assertEquals(8, EndTier.askedMin(480, 8));
        assertEquals(30, EndTier.askedMin(1800, EndTier.UNLIMITED));
        assertEquals(1, EndTier.askedMin(10, 5));
        // 没说过、超额度、没额度：在流程里选
        assertEquals(0, EndTier.askedMin(0, 15));
        assertEquals(0, EndTier.askedMin(900, 8));
        assertEquals(0, EndTier.askedMin(300, 0));
    }
}
