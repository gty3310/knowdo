package com.ti.tasktimer.engine.block;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 「日历事件之前」触发的匹配（设计 11.1）。日历缓存只有当天（SyncManager.latestGcal：
 * {"date":"YYYY-MM-DD","events":[{"id","title","start":"HH:mm","end","allDay"}]}）。
 *
 * - 全天事件不算；标题含关键词（不分大小写），关键词空着等于不匹配任何事件（11.1：必填）
 * - 同一场＝日期、开始时刻、标题都相同，只弹一次（key 由调用方记已弹）
 * - 到点（开始前 N 分钟）弹；事件晚到、但还没开课：立刻补弹；已经开始就不弹
 * 纯 Java。
 */
public final class CalendarMatch {

    public static final class Hit {
        /** 同一场的标识：日期|开始|标题。 */
        public final String key;
        public final String title;
        /** 开始时刻，一天里的第几分钟。 */
        public final int startMin;
        /** 该弹的时刻，一天里的第几分钟（可能已经过了，过了就是该补弹）。 */
        public final int fireMin;

        Hit(String key, String title, int startMin, int fireMin) {
            this.key = key;
            this.title = title;
            this.startMin = startMin;
            this.fireMin = fireMin;
        }
    }

    private CalendarMatch() {}

    /**
     * 现在正在进行的、标题对得上的事件（「正在上课」，4d）。titleHas 空着＝任何不是全天的事件都算。
     * 没写结束时刻的按开始后 60 分钟算。gcal 的日期不是 today 就当没有。
     */
    public static boolean inProgress(JSONObject gcal, String today, int nowMin, String titleHas) {
        if (gcal == null || today == null || !today.equals(gcal.optString("date", ""))) return false;
        JSONArray arr = gcal.optJSONArray("events");
        if (arr == null) return false;
        String want = titleHas == null ? "" : titleHas.trim().toLowerCase();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || o.optBoolean("allDay", false)) continue;
            if (!want.isEmpty() && !o.optString("title", "").toLowerCase().contains(want)) continue;
            int s = Schedule.minuteOfDay(o.optString("start", ""));
            if (s < 0) continue;
            int e = Schedule.minuteOfDay(o.optString("end", ""));
            if (e <= s) e = s + 60;
            if (nowMin >= s && nowMin < e) return true;
        }
        return false;
    }

    /**
     * 「读日历」（4d）：今天还没开始、不是全天的事件，按开始先后。titleHas 空着＝全都算。
     * 返回 null 表示没有今天的日历缓存（没有记录），和「今天没事了」（空表）分开。
     */
    public static List<Hit> remaining(JSONObject gcal, String today, int nowMin, String titleHas) {
        if (gcal == null || today == null || !today.equals(gcal.optString("date", ""))) return null;
        List<Hit> out = new ArrayList<>();
        JSONArray arr = gcal.optJSONArray("events");
        if (arr == null) return out;
        String want = titleHas == null ? "" : titleHas.trim().toLowerCase();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || o.optBoolean("allDay", false)) continue;
            String title = o.optString("title", "");
            if (!want.isEmpty() && !title.toLowerCase().contains(want)) continue;
            String start = o.optString("start", "");
            int st = Schedule.minuteOfDay(start);
            if (st < 0 || st <= nowMin) continue;
            out.add(new Hit(today + "|" + start + "|" + title, title, st, st));
        }
        java.util.Collections.sort(out, (a, b) -> Integer.compare(a.startMin, b.startMin));
        return out;
    }

    /**
     * 今天还没开始的、标题对得上的事件，按开始先后。gcal 的日期不是 today 就当没有。
     * nowMin 是现在是一天里的第几分钟。
     */
    public static List<Hit> upcoming(JSONObject gcal, String today, int nowMin, int beforeMin, String titleHas) {
        List<Hit> out = new ArrayList<>();
        if (gcal == null || today == null || titleHas == null || titleHas.trim().isEmpty()) return out;
        if (!today.equals(gcal.optString("date", ""))) return out;
        JSONArray arr = gcal.optJSONArray("events");
        if (arr == null) return out;
        String want = titleHas.trim().toLowerCase();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null || o.optBoolean("allDay", false)) continue;
            String title = o.optString("title", "");
            if (!title.toLowerCase().contains(want)) continue;
            String start = o.optString("start", "");
            int s = Schedule.minuteOfDay(start);
            if (s < 0 || s <= nowMin) continue; // 已经开始的不弹
            out.add(new Hit(today + "|" + start + "|" + title, title, s, Math.max(0, s - beforeMin)));
        }
        java.util.Collections.sort(out, (a, b) -> Integer.compare(a.startMin, b.startMin));
        return out;
    }
}
