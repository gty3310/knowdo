package com.ti.tasktimer;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 「到点睡觉」「一次只看一个」的数字旋钮（XINFA-BLOCKS 11.9）。
 *
 * 规则仍从「触发时机」那段话里读（BedtimeRules / OneVideoRules），那段话是唯一的一份，不另存数字。
 * 旋钮改数字＝只替换那句话里的数字，用户写的其它字不动；那句话没了就在末尾补一句标准说法；
 * 开关关掉＝删掉对应的说法，打开＝补回来。改完用 parse 再读一遍：要改的那项等于新值、其它项都没变，
 * 才算成功（返回新文字）；否则返回 null，由界面提示用户直接改那段话。
 *
 * 英文文字不解析（一律按默认），所以没有中文字的文字一律以中文默认文字为底再改。
 *
 * 纯 Java，可在 JVM 上单测。
 */
public final class TriggerKnobs {

    private TriggerKnobs() {}

    /** 「到点睡觉」中文默认触发文字（Xinfa.STARTERS 引用这里，单测也用这一份）。 */
    public static final String BEDTIME_ZH =
            "每天晚上 10:30 问我今晚几点睡；到了睡觉点再问一遍，可以再改一次，最多再推 120 分钟，之后不能再推。"
            + "到点后打开任何软件都全屏提醒，只留微信聊天、微信通话和电话，到早上 6:00 解除";

    /** 「一次只看一个」中文默认触发文字。 */
    public static final String ONE_VIDEO_ZH =
            "在微信里打开视频号或公众号文章时问；每换到一个新视频都问（看标题判断，标题只在手机里比对、不存不传），认不出标题时 300 秒没问过也再问。"
            + "朋友发来的、搜出来的视频，第一个直接放行。"
            + "连续 2 次「只是想看看」，或连着 3 个不到 10 秒就划走：亮出看了几个、多久，等 5 秒才能继续。"
            + "这一趟连刷满 10 分钟，或正在计时做事：先呼吸 10 秒，要继续得写一句「我要看这个，因为……」";

    // 到点睡觉
    public static final String ASK = "ask";
    public static final String DELAY = "delay";
    public static final String UNLOCK = "unlock";
    public static final String[] BEDTIME = {ASK, DELAY, UNLOCK};

    // 一次只看一个
    public static final String PASS = "pass";
    public static final String REASK = "reask";
    public static final String JUSTLOOK = "justlook";
    public static final String FAST_N = "fast_n";
    public static final String FAST_S = "fast_s";
    public static final String WAIT = "wait";
    public static final String HEAVY = "heavy";
    public static final String TIMER = "timer";
    public static final String BREATH = "breath";
    public static final String[] ONE_VIDEO = {PASS, REASK, JUSTLOOK, FAST_N, FAST_S, WAIT, HEAVY, TIMER, BREATH};

    /** 开关类旋钮（值 0/1）。 */
    public static boolean isSwitch(String knob) {
        return PASS.equals(knob) || TIMER.equals(knob);
    }

    /** 旋钮可取的范围 {最小, 最大}。时间类按一天中的分钟数。一次只看一个照 OneVideoRules 现有的上下限。 */
    public static int[] range(String knob) {
        switch (knob) {
            case ASK: return new int[] {18 * 60, 23 * 60 + 59};
            case DELAY: return new int[] {0, 180};
            case UNLOCK: return new int[] {0, 11 * 60 + 59};
            case REASK: return new int[] {10, 3600};
            case JUSTLOOK: return new int[] {1, 50};
            case FAST_N: return new int[] {1, 50};
            case FAST_S: return new int[] {1, 600};
            case WAIT: return new int[] {0, 120};
            case HEAVY: return new int[] {1, 600};
            case BREATH: return new int[] {0, 300};
            case PASS:
            case TIMER: return new int[] {0, 1};
            default: return new int[] {0, 0};
        }
    }

    /** 这段文字里这个旋钮现在生效的值。 */
    public static int get(String text, String knob) {
        if (isBedtime(knob)) {
            BedtimeRules r = BedtimeRules.parse(text);
            switch (knob) {
                case ASK: return r.askMin;
                case DELAY: return r.maxDelayMin;
                default: return r.unlockMin;
            }
        }
        OneVideoRules r = OneVideoRules.parse(text);
        switch (knob) {
            case PASS: return r.passPurposeful ? 1 : 0;
            case REASK: return r.reaskS;
            case JUSTLOOK: return r.justLookStreak;
            case FAST_N: return r.fastStreak;
            case FAST_S: return r.fastS;
            case WAIT: return r.midWaitS;
            case HEAVY: return r.heavyMin;
            case TIMER: return r.heavyWhenTimer ? 1 : 0;
            case BREATH: return r.breathS;
            default: return -1;
        }
    }

    static boolean isBedtime(String knob) {
        return ASK.equals(knob) || DELAY.equals(knob) || UNLOCK.equals(knob);
    }

    /**
     * 把 text 里的 knob 改成 value。zhDefault＝这条心法的中文默认触发文字（text 没有中文时以它为底）。
     * @return 改好的文字；值越界、或改完读回来不对（要改的没变成新值、或别的项跟着变了）时返回 null
     */
    public static String set(String text, String zhDefault, String knob, int value) {
        int[] rg = range(knob);
        if (value < rg[0] || value > rg[1]) return null;
        String base = text == null || !hasHan(text) ? zhDefault : text;
        if (base == null) return null;
        String out;
        try {
            out = rewrite(base, knob, value);
        } catch (RuntimeException e) {
            return null;
        }
        if (out == null) return null;
        String[] all = isBedtime(knob) ? BEDTIME : ONE_VIDEO;
        for (String k : all) {
            int want = k.equals(knob) ? value : get(base, k);
            if (get(out, k) != want) return null;
        }
        return out;
    }

    private static boolean hasHan(String s) {
        return s.matches("(?s).*[\\u4e00-\\u9fff].*");
    }

    private static String rewrite(String t, String knob, int v) {
        switch (knob) {
            case ASK: return replaceTime(t, BedtimeRules.P_ASK, hm12(v), "每天晚上 " + hm12(v) + " 问我今晚几点睡");
            case UNLOCK: return replaceTime(t, BedtimeRules.P_UNLOCK, hm(v), "到早上 " + hm(v) + " 解除");
            case DELAY: {
                Matcher m = BedtimeRules.P_DELAY.matcher(t);
                if (m.find()) return t.substring(0, m.start(1)) + v + " 分钟" + t.substring(m.end(2));
                return append(t, "到点可以再改一次，最多再推 " + v + " 分钟");
            }
            case REASK: return replaceNum(t, OneVideoRules.P_REASK, 1, v, "认不出标题时 " + v + " 秒没问过也再问");
            case JUSTLOOK: return replaceNum(t, OneVideoRules.P_JUSTLOOK, 1, v, "连续 " + v + " 次「只是想看看」时升到中档");
            case FAST_N: return replaceNum(t, OneVideoRules.P_FAST, 1, v, null);
            case FAST_S: return replaceNum(t, OneVideoRules.P_FAST, 2, v, null);
            case WAIT: return replaceNum(t, OneVideoRules.P_WAIT, 1, v, "中档等 " + v + " 秒才能继续");
            case HEAVY: return replaceNum(t, OneVideoRules.P_HEAVY, 1, v, "这一趟连刷满 " + v + " 分钟就到重档");
            case BREATH: return replaceNum(t, OneVideoRules.P_BREATH, 1, v, "重档先呼吸 " + v + " 秒");
            case PASS: return v == 1 ? passOn(t) : passOff(t);
            case TIMER: return v == 1 ? timerOn(t) : timerOff(t);
            default: return null;
        }
    }

    /** 快划那句两个数一起：缺了就补一句，另一个数用现在生效的值。 */
    private static String fastSentence(String t, String knob, int v) {
        OneVideoRules r = OneVideoRules.parse(t);
        int n = FAST_N.equals(knob) ? v : r.fastStreak;
        int s = FAST_S.equals(knob) ? v : r.fastS;
        return append(t, "连着 " + n + " 个不到 " + s + " 秒就划走时升到中档");
    }

    private static String replaceNum(String t, Pattern p, int group, int v, String fallback) {
        Matcher m = p.matcher(t);
        if (m.find()) return t.substring(0, m.start(group)) + v + t.substring(m.end(group));
        if (fallback == null) return fastSentence(t, group == 1 ? FAST_N : FAST_S, v);
        return append(t, fallback);
    }

    /** 时间那几个字（数字＋可有可无的「点/:」和分钟）整段换掉。 */
    private static String replaceTime(String t, Pattern p, String hm, String fallback) {
        Matcher m = p.matcher(t);
        if (!m.find()) return append(t, fallback);
        int start = m.start(1);
        int end;
        if (m.group(2) != null) {
            end = m.end(2);
        } else {
            end = m.end(1);
            int e = end;
            while (e < t.length() && Character.isWhitespace(t.charAt(e))) e++;
            if (e < t.length() && ":：点".indexOf(t.charAt(e)) >= 0) end = e + 1;
        }
        return t.substring(0, start) + hm + t.substring(end);
    }

    private static final Pattern PASS_SENTENCE = Pattern.compile("[^。！？!?\\n]*放行[^。！？!?\\n]*[。！？!?]?");
    private static final Pattern TIMER_PHRASE = Pattern.compile("[，,、]?\\s*或?\\s*正在计时(做事)?");

    private static String passOn(String t) {
        if (t.contains("放行")) return t;
        return append(t, "朋友发来的、搜出来的视频，第一个直接放行");
    }

    private static String passOff(String t) {
        return PASS_SENTENCE.matcher(t).replaceAll("");
    }

    private static String timerOn(String t) {
        if (t.contains("正在计时")) return t;
        Matcher m = OneVideoRules.P_HEAVY.matcher(t);
        if (m.find()) return t.substring(0, m.end()) + "，或正在计时做事" + t.substring(m.end());
        return append(t, "正在计时做事时直接到重档");
    }

    private static String timerOff(String t) {
        return TIMER_PHRASE.matcher(t).replaceAll("");
    }

    private static String append(String t, String sentence) {
        String s = t.replaceAll("\\s+$", "");
        if (!s.isEmpty() && "。！？!?；;".indexOf(s.charAt(s.length() - 1)) < 0) s += "。";
        return s + sentence + "。";
    }

    /** 晚上的时间写成 12 小时制（「晚上 10:30」），BedtimeRules 按晚上读。 */
    static String hm12(int min) {
        int h = min / 60;
        return String.format(Locale.US, "%d:%02d", h > 12 ? h - 12 : h, min % 60);
    }

    static String hm(int min) {
        return String.format(Locale.US, "%d:%02d", min / 60, min % 60);
    }
}
