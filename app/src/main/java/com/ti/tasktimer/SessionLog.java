package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 本地计时段记录（sessions）：每次计时开始落一个“打开的段”，暂停/停止时关闭成一段
 * {taskId, title, startMs, endMs}，存 SharedPreferences 的 JSON 数组，只存 App 本地、不进桥文件
 * （与桥 fieldGuide 的口径一致）。同一任务分段做就有多段，日历页按天取段画“实际投入”。
 * 本类 v1.6.0 新增——此前 App 只有文字流水日志，没有结构化的段记录，所以实际段从本版装上后开始积累。
 */
public final class SessionLog {
    private static final String PREF = "sessions";
    private static final String KEY_LIST = "list";
    private static final String KEY_OPEN_TASK = "open_task";
    private static final String KEY_OPEN_TITLE = "open_title";
    private static final String KEY_OPEN_START = "open_start";
    private static final int MAX_SEGS = 500;

    private SessionLog() { }

    public static class Seg {
        public String taskId = "";
        public String title = "";
        public long startMs;
        public long endMs;   // -1 表示进行中（打开的段，endMs 尚未落定）
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 计时开始/继续时调用：打开一段。若已有一段没关（异常路径，如直接切换任务），先以当前时刻关闭它。 */
    public static synchronized void open(Context c, String taskId, String title) {
        close(c);
        sp(c).edit()
                .putString(KEY_OPEN_TASK, taskId == null ? "" : taskId)
                .putString(KEY_OPEN_TITLE, title == null ? "" : title)
                .putLong(KEY_OPEN_START, System.currentTimeMillis())
                .apply();
    }

    /** 计时暂停/停止时调用：把打开的段以当前时刻关闭并存档。没有打开的段就什么都不做。 */
    public static synchronized void close(Context c) {
        SharedPreferences p = sp(c);
        long start = p.getLong(KEY_OPEN_START, 0);
        if (start <= 0) return;
        long now = System.currentTimeMillis();
        Seg s = new Seg();
        s.taskId = p.getString(KEY_OPEN_TASK, "");
        s.title = p.getString(KEY_OPEN_TITLE, "");
        s.startMs = start;
        s.endMs = Math.max(now, start);
        List<Seg> all = readAll(c);
        all.add(s);
        while (all.size() > MAX_SEGS) all.remove(0);
        writeAll(c, all);
        p.edit().remove(KEY_OPEN_TASK).remove(KEY_OPEN_TITLE).remove(KEY_OPEN_START).apply();
    }

    /**
     * 以指定时刻关段（issue #24 硬停用）：实际用时止于 endMs，不把到点后
     * 结束页挂着的时间算进已用。没有打开的段就什么都不做（与 close 同口径）。
     */
    public static synchronized void closeAt(Context c, long endMs) {
        SharedPreferences p = sp(c);
        long start = p.getLong(KEY_OPEN_START, 0);
        if (start <= 0) return;
        Seg s = new Seg();
        s.taskId = p.getString(KEY_OPEN_TASK, "");
        s.title = p.getString(KEY_OPEN_TITLE, "");
        s.startMs = start;
        s.endMs = Math.max(start, endMs);
        List<Seg> all = readAll(c);
        all.add(s);
        while (all.size() > MAX_SEGS) all.remove(0);
        writeAll(c, all);
        p.edit().remove(KEY_OPEN_TASK).remove(KEY_OPEN_TITLE).remove(KEY_OPEN_START).apply();
    }

    /** 当前打开段的开始时刻；没有打开的段返回 0。 */
    public static long openStart(Context c) {
        return sp(c).getLong(KEY_OPEN_START, 0);
    }

    public static String openTaskId(Context c) {
        String s = sp(c).getString(KEY_OPEN_TASK, "");
        return s == null ? "" : s;
    }

    /**
     * 某任务累计计时过的总毫秒（悬浮窗 EDIT 卡「已用 / 计划总」用，v1.6.1）：
     * 全部已关闭段（不限日期）＋当前打开段（若正是这个任务、计到此刻）。
     * 注意口径：段记录从 v1.6.0 起才积累，且全表上限 500 段、超了丢最旧的，
     * 所以这是「v1.6.0 装上之后、本机记录还在的范围内」的累计，不是任务全生命累计。
     */
    public static synchronized long totalMsForTask(Context c, String taskId) {
        if (taskId == null || taskId.isEmpty()) return 0;
        long sum = 0;
        for (Seg s : readAll(c)) {
            if (taskId.equals(s.taskId)) sum += Math.max(0, s.endMs - s.startMs);
        }
        long os = openStart(c);
        if (os > 0 && taskId.equals(openTaskId(c))) {
            sum += Math.max(0, System.currentTimeMillis() - os);
        }
        return sum;
    }

    /** 某任务的已关闭段总数（不限日期；展开面板「已用 N 分（M 段）」的段数用，v1.8.0）。 */
    public static synchronized int countForTask(Context c, String taskId) {
        if (taskId == null || taskId.isEmpty()) return 0;
        int n = 0;
        for (Seg s : readAll(c)) if (taskId.equals(s.taskId)) n++;
        return n;
    }

    /** 某任务今天已计时的毫秒（已关闭段按当天裁剪＋打开段若正是它且是今天开的，计到此刻）。 */
    public static synchronized long todayMsForTask(Context c, String taskId) {
        if (taskId == null || taskId.isEmpty()) return 0;
        long sum = 0;
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(new java.util.Date());
        for (Seg s : segmentsForDay(c, today)) {
            if (taskId.equals(s.taskId)) sum += Math.max(0, s.endMs - s.startMs);
        }
        long os = openStart(c);
        if (os > 0 && taskId.equals(openTaskId(c))) {
            long dayStart = dayStartMs(today);
            if (os >= dayStart) sum += Math.max(0, System.currentTimeMillis() - os);
        }
        return sum;
    }

    /**
     * 某任务今天的段数（与 todayMsForTask 同口径的段数版，v1.65.0）：今天的已关闭段
     * （按当天裁剪）按 taskId 计数，当前打开段若正是这个任务且是今天开的，再计 1 段。
     * 每日重复任务的「已用 N 分（M 段）」用它，保证段数与已用分钟数数的是同一批段。
     */
    public static synchronized int todayCountForTask(Context c, String taskId) {
        if (taskId == null || taskId.isEmpty()) return 0;
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(new java.util.Date());
        int n = 0;
        for (Seg s : segmentsForDay(c, today)) {
            if (taskId.equals(s.taskId)) n++;
        }
        long os = openStart(c);
        if (os > 0 && taskId.equals(openTaskId(c)) && os >= dayStartMs(today)) n++;
        return n;
    }

    /**
     * 某任务今天、且只算 sinceMs 之后那部分的已用毫秒（v1.21.1 开始抵扣的基数）：
     * 已关闭段先按今天裁剪，再只计与 [sinceMs, 段尾] 重叠的部分；打开段若正是它，
     * 同口径计到此刻。完成/重置的时间戳由 StartBaseline 提供——基线时刻之前做过的
     * 分段不抵扣（完成后再开始、或重置后，都从完整时长开始）。
     */
    public static synchronized long todayMsForTaskSince(Context c, String taskId, long sinceMs) {
        if (taskId == null || taskId.isEmpty()) return 0;
        long sum = 0;
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(new java.util.Date());
        for (Seg s : segmentsForDay(c, today)) {
            if (!taskId.equals(s.taskId)) continue;
            long from = Math.max(s.startMs, sinceMs);
            if (s.endMs > from) sum += s.endMs - from;
        }
        long os = openStart(c);
        if (os > 0 && taskId.equals(openTaskId(c))) {
            long from = Math.max(Math.max(os, sinceMs), dayStartMs(today));
            long now = System.currentTimeMillis();
            if (now > from) sum += now - from;
        }
        return sum;
    }

    /** 取与某一天（yyyy-MM-dd，本地时区）有重叠的已关闭段，起止已裁剪到当天范围内，按开始时间排序。 */
    public static List<Seg> segmentsForDay(Context c, String date) {
        long dayStart = dayStartMs(date);
        long dayEnd = dayStart + 24L * 3600 * 1000;
        List<Seg> out = new ArrayList<>();
        for (Seg s : readAll(c)) {
            if (s.endMs <= dayStart || s.startMs >= dayEnd) continue;
            Seg clipped = new Seg();
            clipped.taskId = s.taskId;
            clipped.title = s.title;
            clipped.startMs = Math.max(s.startMs, dayStart);
            clipped.endMs = Math.min(s.endMs, dayEnd);
            out.add(clipped);
        }
        out.sort((a, b) -> Long.compare(a.startMs, b.startMs));
        return out;
    }

    private static long dayStartMs(String date) {
        try {
            String[] p = date.split("-");
            Calendar cal = Calendar.getInstance();
            cal.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]), 0, 0, 0);
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        } catch (Exception e) {
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            return cal.getTimeInMillis();
        }
    }

    private static String parsedRaw;
    private static List<Seg> parsed = new ArrayList<>();
    private static final Object PARSE_LOCK = new Object();

    /** 全部已关闭段。主界面每秒按任务逐个查用时，原文没变就复用上次解析结果。
     *  返回的列表可增删；里面的 Seg 是共享的，调用方只读。 */
    private static List<Seg> readAll(Context c) {
        String s = sp(c).getString(KEY_LIST, null);
        if (s == null) return new ArrayList<>();
        synchronized (PARSE_LOCK) {
            if (!s.equals(parsedRaw)) {
                parsed = parse(s);
                parsedRaw = s;
            }
            return new ArrayList<>(parsed);
        }
    }

    private static List<Seg> parse(String s) {
        List<Seg> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Seg seg = new Seg();
                seg.taskId = o.optString("taskId", "");
                seg.title = o.optString("title", "");
                seg.startMs = o.optLong("startMs", 0);
                seg.endMs = o.optLong("endMs", 0);
                if (seg.startMs > 0 && seg.endMs >= seg.startMs) out.add(seg);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static void writeAll(Context c, List<Seg> segs) {
        try {
            JSONArray arr = new JSONArray();
            for (Seg s : segs) {
                JSONObject o = new JSONObject();
                o.put("taskId", s.taskId);
                o.put("title", s.title);
                o.put("startMs", s.startMs);
                o.put("endMs", s.endMs);
                arr.put(o);
            }
            sp(c).edit().putString(KEY_LIST, arr.toString()).apply();
        } catch (Exception ignored) { }
    }
}
