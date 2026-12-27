package com.ti.tasktimer.engine.block;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文字变量替换（设计第 9 节 TextVars）：把 {now}、{app}、{s3.say} 这类占位换成值。
 * 不认识的变量原样显示，不吞掉，用户一眼能看出哪个变量没值。纯 Java。
 */
public final class TextVars {

    private static final Pattern VAR = Pattern.compile("\\{([A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)?)\\}");

    private TextVars() {}

    public static String render(String template, Map<String, String> vars) {
        if (template == null) return "";
        Matcher m = VAR.matcher(template);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String v = vars == null ? null : vars.get(m.group(1));
            m.appendReplacement(b, Matcher.quoteReplacement(v != null ? v : m.group(0)));
        }
        m.appendTail(b);
        return b.toString();
    }

    /** 文字里用到的变量名，按出现先后，不去重。 */
    public static List<String> names(String template) {
        List<String> out = new ArrayList<>();
        if (template == null) return out;
        Matcher m = VAR.matcher(template);
        while (m.find()) out.add(m.group(1));
        return out;
    }
}
