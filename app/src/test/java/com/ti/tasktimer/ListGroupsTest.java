package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * issue #29 行页分组在场的纯判定（2026-12-21 19:11 最终定案）：
 * 按组判在场、每组最多一份；跳过与重复任务今日已完成（19:23 拍板）
 * 都只摘今天组；默认只有今天组展开。
 * 基准日 2026-12-21（周一），本周周日为 2026-12-27。
 */
public class ListGroupsTest {

    private static final String MON = "2026-12-21"; // 周一
    private static final List<Integer> NONE = Collections.emptyList();

    private static boolean[] one(String deadline, boolean scheduled) {
        return ListGroups.presence(deadline, false, NONE, false, false, scheduled, MON);
    }

    @Test public void defaultOpenOnlyToday() {
        assertTrue(ListGroups.defaultOpen(ListGroups.TODAY));
        assertFalse(ListGroups.defaultOpen(ListGroups.TOMORROW));
        assertFalse(ListGroups.defaultOpen(ListGroups.WEEK));
        assertFalse(ListGroups.defaultOpen(ListGroups.LATER));
    }

    @Test public void weekEndIsSundayOfSameIsoWeek() {
        assertEquals("2026-12-27", ListGroups.weekEndOf(MON));
        assertEquals("2026-12-27", ListGroups.weekEndOf("2026-12-25")); // 周五
        assertEquals("2026-12-27", ListGroups.weekEndOf("2026-12-27")); // 周日当天
    }

    @Test public void oneTimeTaskLandsInExactlyOneGroup() {
        boolean[] p = one(MON, false); // 今天到期：只在今天组
        assertTrue(p[ListGroups.TODAY]);
        assertFalse(p[ListGroups.TOMORROW] || p[ListGroups.WEEK] || p[ListGroups.LATER]);

        p = one("2026-12-19", false); // 逾期：归今天组
        assertTrue(p[ListGroups.TODAY]);
        assertFalse(p[ListGroups.TOMORROW] || p[ListGroups.WEEK] || p[ListGroups.LATER]);

        p = one("2026-12-22", false); // 明天
        assertTrue(p[ListGroups.TOMORROW]);
        assertFalse(p[ListGroups.TODAY] || p[ListGroups.WEEK] || p[ListGroups.LATER]);

        p = one("2026-12-24", false); // 本周内
        assertTrue(p[ListGroups.WEEK]);
        assertFalse(p[ListGroups.TODAY] || p[ListGroups.TOMORROW] || p[ListGroups.LATER]);

        p = one("2026-12-27", false); // 本周周日仍算本周
        assertTrue(p[ListGroups.WEEK]);

        p = one("2026-12-28", false); // 下周一 → 以后
        assertTrue(p[ListGroups.LATER]);
        assertFalse(p[ListGroups.TODAY] || p[ListGroups.TOMORROW] || p[ListGroups.WEEK]);

        p = one(null, false); // 无日期 → 以后
        assertTrue(p[ListGroups.LATER]);
        assertFalse(p[ListGroups.TODAY] || p[ListGroups.TOMORROW] || p[ListGroups.WEEK]);
    }

    @Test public void scheduledTodayAddsTodayPresence() {
        boolean[] p = one("2026-12-30", true); // 落日在以后，但今天排了时段块
        assertTrue(p[ListGroups.TODAY]);
        assertTrue(p[ListGroups.LATER]); // 落日组照常在场
    }

    @Test public void dailyTaskPresentInEveryGroupOnce() {
        boolean[] p = ListGroups.presence(null, true, NONE, false, false, false, MON);
        assertTrue(p[ListGroups.TODAY] && p[ListGroups.TOMORROW]
                && p[ListGroups.WEEK] && p[ListGroups.LATER]);
    }

    @Test public void skippedTodayOnlyLosesTodayPresence() {
        // 每日任务今天跳过：今天组没有，明天/本周/以后照常
        boolean[] p = ListGroups.presence(null, true, NONE, false, true, false, MON);
        assertFalse(p[ListGroups.TODAY]);
        assertTrue(p[ListGroups.TOMORROW] && p[ListGroups.WEEK] && p[ListGroups.LATER]);

        // 一次性任务今天到期又被跳过：今天不在任何组（明天起按逾期回到今天组，
        // 那是明天的判定，不在本用例内）
        p = ListGroups.presence(MON, false, NONE, false, true, false, MON);
        assertFalse(p[ListGroups.TODAY] || p[ListGroups.TOMORROW]
                || p[ListGroups.WEEK] || p[ListGroups.LATER]);

        // 一次性任务明天到期、今天被顺手跳过：明天组在场不受影响
        p = ListGroups.presence("2026-12-22", false, NONE, false, true, false, MON);
        assertTrue(p[ListGroups.TOMORROW]);

        // 已完成又被标跳过（19:23 拍板后）：完成与跳过同等待遇，今天组摘除
        p = ListGroups.presence(null, true, NONE, true, true, false, MON);
        assertFalse(p[ListGroups.TODAY]);
    }

    @Test public void doneTodayRecurringLosesOnlyTodayPresence() {
        // 每日任务今日已完成（19:23 拍板）：今天组摘除，明天/本周/以后照常
        boolean[] p = ListGroups.presence(null, true, NONE, true, false, false, MON);
        assertFalse(p[ListGroups.TODAY]);
        assertTrue(p[ListGroups.TOMORROW] && p[ListGroups.WEEK] && p[ListGroups.LATER]);

        // 每周一三五今日已完成：今天摘除；明天（周二）本不在场、
        // 本周（周三）在场、以后在场——其他组判定不受完成影响
        p = ListGroups.presence(null, false, Arrays.asList(1, 3, 5), true, false, false, MON);
        assertFalse(p[ListGroups.TODAY]);
        assertFalse(p[ListGroups.TOMORROW]);
        assertTrue(p[ListGroups.WEEK] && p[ListGroups.LATER]);

        // 今日完成＋今日跳过互不干扰：两个标记都在，也只是摘除今天组
        p = ListGroups.presence(null, true, NONE, true, true, false, MON);
        assertFalse(p[ListGroups.TODAY]);
        assertTrue(p[ListGroups.TOMORROW] && p[ListGroups.WEEK] && p[ListGroups.LATER]);

        // 今日已完成且今天排了时段块：完成摘除优先于排程加在场（与跳过同等待遇）
        p = ListGroups.presence(null, true, NONE, true, false, true, MON);
        assertFalse(p[ListGroups.TODAY]);
        assertTrue(p[ListGroups.TOMORROW] && p[ListGroups.WEEK] && p[ListGroups.LATER]);

        // 一次性任务 status 已完成（调用方传 doneToday=true、weekdays=null）：
        // 不在此列，维持现行落点——今天到期仍在今天组、明天到期仍在明天组
        p = ListGroups.presence(MON, false, null, true, false, false, MON);
        assertTrue(p[ListGroups.TODAY]);
        assertFalse(p[ListGroups.TOMORROW] || p[ListGroups.WEEK] || p[ListGroups.LATER]);
        p = ListGroups.presence("2026-12-22", false, null, true, false, false, MON);
        assertTrue(p[ListGroups.TOMORROW]);
        assertFalse(p[ListGroups.TODAY]);
    }

    @Test public void pastDoneOneTimeTaskLeavesTodayGroup() {
        // issue #30（2026-12-27）：截止早于今天、已做完的一次性任务不在任何组
        boolean[] p = ListGroups.presence("2026-12-19", false, null, true, false, false, MON);
        assertFalse(p[ListGroups.TODAY] || p[ListGroups.TOMORROW]
                || p[ListGroups.WEEK] || p[ListGroups.LATER]);
        // 没做完的逾期任务照旧在今天组
        p = ListGroups.presence("2026-12-19", false, null, false, false, false, MON);
        assertTrue(p[ListGroups.TODAY]);
        // 今天日程里还有它的块：今天组照常在场
        p = ListGroups.presence("2026-12-19", false, null, true, false, true, MON);
        assertTrue(p[ListGroups.TODAY]);
    }

    @Test public void weeklyPresenceFollowsWeekdays() {
        // 每周一三五：今天（周一）在场、明天（周二）不在场、本周（周三）在场、以后在场
        boolean[] p = ListGroups.presence(null, false, Arrays.asList(1, 3, 5),
                false, false, false, MON);
        assertTrue(p[ListGroups.TODAY]);
        assertFalse(p[ListGroups.TOMORROW]);
        assertTrue(p[ListGroups.WEEK]);
        assertTrue(p[ListGroups.LATER]);

        // 只周日：今天/明天不在场、本周在场（27 日周日）
        p = ListGroups.presence(null, false, Arrays.asList(7), false, false, false, MON);
        assertFalse(p[ListGroups.TODAY]);
        assertFalse(p[ListGroups.TOMORROW]);
        assertTrue(p[ListGroups.WEEK]);
        assertTrue(p[ListGroups.LATER]);

        // 只周一：本周组区间（22–27 日）无周一 → 本周不在场，以后在场
        p = ListGroups.presence(null, false, Arrays.asList(1), false, false, false, MON);
        assertTrue(p[ListGroups.TODAY]);
        assertFalse(p[ListGroups.TOMORROW]);
        assertFalse(p[ListGroups.WEEK]);
        assertTrue(p[ListGroups.LATER]);

        // 每周未选星期：无出现，只在「以后」（同无日期口径）
        p = ListGroups.presence(null, false, NONE, false, false, false, MON);
        assertTrue(p[ListGroups.LATER]);
        assertFalse(p[ListGroups.TODAY] || p[ListGroups.TOMORROW] || p[ListGroups.WEEK]);
    }

    @Test public void skipButtonOnlyOnTodayGroupIdleTask() {
        // 今天组＋未计时＋未暂停＋未完成＋未跳过 → 显示
        assertTrue(ListGroups.skipButtonVisible(
                ListGroups.TODAY, false, false, false, false));
        // 其他组一律不显示（哪怕任务本身可跳）
        assertFalse(ListGroups.skipButtonVisible(
                ListGroups.TOMORROW, false, false, false, false));
        assertFalse(ListGroups.skipButtonVisible(
                ListGroups.WEEK, false, false, false, false));
        assertFalse(ListGroups.skipButtonVisible(
                ListGroups.LATER, false, false, false, false));
        assertFalse(ListGroups.skipButtonVisible(
                -1, false, false, false, false)); // 分组区外（历史行等）
        // 计时中/暂停中不显示（计时流程自有出口）
        assertFalse(ListGroups.skipButtonVisible(
                ListGroups.TODAY, true, false, false, false));
        assertFalse(ListGroups.skipButtonVisible(
                ListGroups.TODAY, false, true, false, false));
        // 今日已完成/已跳过不显示
        assertFalse(ListGroups.skipButtonVisible(
                ListGroups.TODAY, false, false, true, false));
        assertFalse(ListGroups.skipButtonVisible(
                ListGroups.TODAY, false, false, false, true));
    }

    @Test public void skipHidesTodayPresenceForWeeklyToo() {
        // 每周一三五、今天（周一）被跳过：今天组摘除，本周（周三）与以后照常
        boolean[] p = ListGroups.presence(null, false, Arrays.asList(1, 3, 5),
                false, true, false, MON);
        assertFalse(p[ListGroups.TODAY]);
        assertTrue(p[ListGroups.WEEK]);
        assertTrue(p[ListGroups.LATER]);
    }
}
