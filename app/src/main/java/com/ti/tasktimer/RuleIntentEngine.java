package com.ti.tasktimer;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 规则层意图引擎（v2.21.0）：永远可用、零依赖、只认说得清清楚楚的说法。
 * 保守口径：拿不准就返回 null（无意见），交给小模型层或云端，绝不硬猜。
 * 认出的 start_task 还要过 IntentCoordinator 的直开策略（强证据＋祈使
 * 标记＋在名单内）才真执行，规则层自己不碰计时。
 *
 * 覆盖的说法与桌面测试集对齐：列清单、做完了去下一个、不做了、暂停、
 * 加时（分钟/百分比，改口取最后一个数）、点名开始（强证据命中）。
 */
public final class RuleIntentEngine implements IntentEngine {
    private RuleIntentEngine() { }

    private static final RuleIntentEngine INSTANCE = new RuleIntentEngine();
    public static RuleIntentEngine get() { return INSTANCE; }

    @Override public String name() { return "rule"; }

    @Override public boolean available(android.content.Context c) { return true; }

    private static final Pattern P_MIN = Pattern.compile(
            "(\\d+|[一二两三四五六七八九十]+)\\s*(分钟|分|小时|钟头)");
    private static final String[] LIST_WORDS = {
            "所有任务", "全部任务", "有哪些任务", "列出来", "列一下", "任务清单"};
    private static final String[] DONE_WORDS = {
            "做完了", "做完啦", "完成了", "下一个吧", "看看下一个", "去下一个"};
    private static final String[] STOP_WORDS = {
            "不做了", "不干了", "今天就到这里", "到此为止", "先这样吧"};

    @Override
    public IntentResult recognize(android.content.Context c, String text, List<String> taskTitles) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty()) return null;
        IntentResult r = new IntentResult();
        r.source = "rule";

        // 列清单：明确要看全部任务自己挑
        for (String w : LIST_WORDS) {
            if (t.contains(w)) { r.action = "list_tasks"; return r; }
        }
        if (t.contains("任务") && (t.contains("都给我") || t.contains("给我看")
                || t.contains("我自己选") || t.contains("让我选"))) {
            r.action = "list_tasks";
            return r;
        }

        // 换任务但没点名：start_task low、无候选 → 策略层摆全清单
        if (t.contains("换个任务") || t.contains("换一个任务") || t.contains("换任务")) {
            List<String> ev = IntentFallbacks.evidenceTasks(t, taskTitles);
            if (ev.isEmpty()) {
                r.action = "start_task";
                r.confidence = "low";
                return r;
            }
        }

        // 点名开始：强证据命中（与兜底四同一证据口径）
        List<String> ev = IntentFallbacks.evidenceTasks(t, taskTitles);
        boolean wantsPause = t.contains("暂停") || t.contains("先停") || t.contains("停一下");
        if (!ev.isEmpty()) {
            if (ev.size() == 1) {
                if (IntentFallbacks.hasVolition(t) || wantsPause) {
                    r.action = "start_task";
                    r.task = ev.get(0);
                    r.confidence = "high";
                    return r;
                }
                return null; // 只是提到这个任务（陈述句），不下结论
            }
            // 并列命中多个：摆清单（与兜底四同结果）
            if (IntentFallbacks.hasVolition(t) || t.contains("哪个")) {
                r.action = "start_task";
                r.confidence = "low";
                r.candidates.addAll(ev);
                return r;
            }
            return null;
        }

        // 做完了，去下一个
        for (String w : DONE_WORDS) {
            if (t.contains(w)) { r.action = "done_next"; return r; }
        }
        // 不做了（结束性质）；带明确否定转折的（不想加时间了我想换个）上面已处理
        for (String w : STOP_WORDS) {
            if (t.contains(w) && !t.contains("换")) { r.action = "stop_all"; return r; }
        }
        // 暂停（没点名新任务）
        if (wantsPause && !IntentFallbacks.isNonImperative(t)) {
            r.action = "pause_current";
            return r;
        }

        // 加时：先看百分比（兜底六同一解析），再看分钟（改口取最后一个数）
        boolean addCtx = t.contains("加") || t.contains("延长") || t.contains("续");
        if (addCtx && !IntentFallbacks.isNonImperative(t)) {
            Integer pct = IntentFallbacks.parsePercent(t);
            if (pct != null && !t.contains("半个小时") && !t.contains("半小时")) {
                r.action = "add_time";
                r.percent = pct;
                return r;
            }
            Integer mins = parseMinutesLast(t);
            if (mins != null) {
                r.action = "add_time";
                r.minutes = mins;
                return r;
            }
        }
        return null;
    }

    /** 句中最后一个「数＋时间单位」换算成分钟（半个小时/半小时＝30，X小时＝60X）。 */
    static Integer parseMinutesLast(String t) {
        if (t.contains("半个小时") || t.contains("半小时")) {
            // 若还有别的明确分钟数，以最后出现的为准：先粗判半小时的位置
            int halfPos = Math.max(t.lastIndexOf("半个小时"), t.lastIndexOf("半小时"));
            Matcher m = P_MIN.matcher(t);
            int lastPos = -1;
            Integer lastVal = null;
            while (m.find()) {
                Integer v = toMinutes(m.group(1), m.group(2));
                if (v != null) { lastVal = v; lastPos = m.start(); }
            }
            if (lastVal != null && lastPos > halfPos) return lastVal;
            return 30;
        }
        Matcher m = P_MIN.matcher(t);
        Integer lastVal = null;
        while (m.find()) {
            Integer v = toMinutes(m.group(1), m.group(2));
            if (v != null) lastVal = v;
        }
        return lastVal;
    }

    private static Integer toMinutes(String num, String unit) {
        Integer n;
        if (num.matches("\\d+")) {
            try { n = Integer.parseInt(num); } catch (Exception e) { return null; }
        } else {
            n = IntentFallbacks.cn2int(num);
            if (n == null) return null;
        }
        if ("小时".equals(unit) || "钟头".equals(unit)) return n * 60;
        return n;
    }
}
