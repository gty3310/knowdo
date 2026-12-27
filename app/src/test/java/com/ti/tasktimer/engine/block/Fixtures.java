package com.ti.tasktimer.engine.block;

/** 单测共用的心法 JSON。 */
final class Fixtures {

    private Fixtures() {}

    /** 设计稿第 3 节那种「到点睡觉」的样子，用首批积木拼。 */
    static final String BEDTIME = "{"
            + "\"v\":1,\"id\":\"bedtime\",\"name\":\"到点睡觉\",\"body\":\"说好几点睡就几点睡\","
            + "\"mode\":\"live\",\"rev\":7,"
            + "\"triggers\":[{\"id\":\"t1\",\"b\":\"trigger.window\",\"p\":{\"from\":\"23:00\",\"to\":\"06:00\"}}],"
            + "\"steps\":["
            + "{\"id\":\"s1\",\"b\":\"cond.using_class\",\"p\":{\"class\":\"normal\"}},"
            + "{\"id\":\"s2\",\"b\":\"ui.reason\",\"t\":{\"title\":\"该睡了\",\"body\":\"已经 {now} 了，你还在用 {app}\"}},"
            + "{\"id\":\"s3\",\"b\":\"ai.review_reason\",\"prompt\":\"急事才算过关\"},"
            + "{\"id\":\"s4\",\"b\":\"flow.if\",\"when\":{\"ref\":\"s3.ok\",\"op\":\"==\",\"value\":true},"
            + "\"then\":[{\"id\":\"s5\",\"b\":\"phone.notify\",\"t\":{\"text\":\"给你 10 分钟\"}}],"
            + "\"else\":[{\"id\":\"s6\",\"b\":\"act.cover\",\"p\":{\"minutes\":30}}]}"
            + "],"
            + "\"limits\":{\"cooldown_min\":0,\"max_per_day\":3},"
            + "\"lock_while\":\"window\"}";
}
