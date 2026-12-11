package com.ti.tasktimer;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 AI 的一行 JSON 回复里取字段（模型偶尔前后多说几个字，所以用正则找，不整段 parse）。
 * 读不出一律回 null，调用方当作 AI 没应答。纯 Java，可单测。
 */
final class AiReply {

    private AiReply() {}

    private static final Pattern ALLOW = Pattern.compile("\"allow\"\\s*:\\s*\\[([^\\]]*)\\]");
    private static final Pattern OK = Pattern.compile("\"ok\"\\s*:\\s*(true|false)");
    private static final Pattern REPLY = Pattern.compile("\"reply\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    /** 软件分类：{"allow":[编号,...]} 里 1..max 的编号。 */
    static Set<Integer> allow(String text, int max) {
        if (text == null) return null;
        Matcher m = ALLOW.matcher(text);
        if (!m.find()) return null;
        Set<Integer> out = new HashSet<>();
        for (String part : m.group(1).split(",")) {
            String t = part.trim().replace("\"", "");
            if (t.isEmpty()) continue;
            try {
                int v = Integer.parseInt(t);
                if (v >= 1 && v <= max) out.add(v);
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    /** 那道门：{"ok":true/false,...} 的结论。 */
    static Boolean ok(String text) {
        if (text == null) return null;
        Matcher m = OK.matcher(text);
        return m.find() ? Boolean.valueOf("true".equals(m.group(1))) : null;
    }

    /** 那道门：AI 回给用户的话。 */
    static String reply(String text) {
        if (text == null) return null;
        Matcher m = REPLY.matcher(text);
        if (!m.find()) return null;
        return m.group(1).replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
    }
}
