package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** issue #24：大致时间建议——中位数、5 分取整、样本门槛、差异门槛。 */
public class OpenEstimateTest {

    @Test public void tooFewSamples() {
        assertNull(OpenEstimate.suggest(null, 30));
        assertNull(OpenEstimate.suggest(Collections.emptyList(), 30));
        assertNull(OpenEstimate.suggest(Arrays.asList(40, 50), 30));
        assertNull(OpenEstimate.suggest(Arrays.asList(40, 0, -3), 30)); // 无效值不算样本
    }

    @Test public void medianRoundedTo5() {
        // 中位数 42 → 40；与现值 20 差 20 ≥ max(5, 4) → 建议 40
        assertEquals(Integer.valueOf(40), OpenEstimate.suggest(Arrays.asList(38, 42, 47), 20));
        // 偶数样本取中点：(30+40)/2=35 → 35
        assertEquals(Integer.valueOf(35), OpenEstimate.suggest(Arrays.asList(20, 30, 40, 90), 60));
    }

    @Test public void smallDifferenceNoSuggestion() {
        // 中位数 42→40，与现值 38 差 2 < max(5, 7.6→8) → 不建议
        assertNull(OpenEstimate.suggest(Arrays.asList(38, 42, 47), 38));
        // 与现值恰好差 5、门槛 max(5, 20% of 35=7)=7 → 不建议
        assertNull(OpenEstimate.suggest(Arrays.asList(38, 42, 47), 35));
    }

    @Test public void largeDifferenceSuggests() {
        // 中位数 90→90，与现值 30 差 60 ≥ 6 → 建议 90
        assertEquals(Integer.valueOf(90), OpenEstimate.suggest(Arrays.asList(80, 90, 100), 30));
    }
}
