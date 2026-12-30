package com.ti.tasktimer.engine.block;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * 「跟 AI 说」（B6，设计第 7 节）：一个 AI 照用户的话写心法 JSON，另一个 AI 复查。这里只有纯文字部分
 * ——给两个 AI 的话怎么写、回来的东西怎么收。写出来的和拖积木的是同一种 JSON，走同一套校验、试运行、确认。
 * AI 写的东西不可信：只收认得的顶层字段，一律是草稿，不带「锁定中不许改」。纯 Java。
 */
public final class SpecAsk {

    private SpecAsk() {}

    private static final String[] KEEP = {"body", "triggers", "steps", "limits"};

    /** 给写心法的 AI：格式＋积木表。用户的话另放在 user 消息里。 */
    public static String writerPrompt(BlockRegistry reg) {
        return "你帮用户把一句话写成一条「心法」（手机自动化规则）。只回一个 JSON 对象，不要解释，不要代码围栏。\n"
                + "格式：{\"name\":\"最多 20 字\",\"body\":\"这条心法提醒自己的一两句话，用用户的语气\","
                + "\"triggers\":[步骤],\"steps\":[步骤],\"limits\":{\"cooldown_min\":0,\"max_per_day\":0}}\n"
                + "步骤：{\"id\":\"全条唯一，如 t1、s1\",\"b\":\"积木id\",\"p\":{旋钮},\"t\":{显示文字},\"prompt\":\"给 AI 的话\"}；"
                + "不改默认值的键不用写。触发类积木只能放 triggers，其它只能放 steps，按先后执行。\n"
                + "分叉：{\"id\":..,\"b\":\"flow.if\",\"when\":{\"ref\":\"前面步骤id.产出\",\"op\":\"== != < <= > >=\",\"value\":..},"
                + "\"then\":[步骤],\"else\":[步骤]}，只许一层。flow.logic 把几个这样的条件写在 \"conds\":[..]。\n"
                + "文字里可用 {步骤id.产出} 和 {now} {app} {task} {name} {body}。\n"
                + "只能用下面表里的积木和旋钮；表里做不到的事不要编，做最接近的。用户没提就不要加锁定、盖住软件这类限制。\n"
                + "积木表（id｜名字｜类别｜旋钮=默认(范围)｜文字键｜产出）：\n" + catalog(reg);
    }

    static String catalog(BlockRegistry reg) {
        StringBuilder b = new StringBuilder();
        for (BlockDef d : reg.all()) {
            if (!d.ready) continue;
            b.append(d.id).append('｜').append(d.nameZh).append('｜')
                    .append(d.role == BlockDef.Role.TRIGGER ? "触发" : d.category.zh).append('｜');
            for (Param p : d.params()) {
                b.append(p.name).append('=').append(p.def);
                if (p.type == Param.Type.CHOICE) {
                    b.append('(');
                    for (int i = 0; i < p.choiceCount(); i++) b.append(i > 0 ? "/" : "").append(p.choiceValue(i));
                    b.append(')');
                } else if (p.type == Param.Type.INT || p.type == Param.Type.MINUTES || p.type == Param.Type.SECONDS
                        || p.type == Param.Type.PERCENT) {
                    b.append('(').append(p.min).append('-').append(p.max).append(')');
                } else if (p.type == Param.Type.TIME) {
                    b.append("(HH:mm)");
                } else if (p.type == Param.Type.WEEKDAYS) {
                    b.append("(1-7 的组合，1=周一)");
                }
                b.append(' ');
            }
            b.append('｜');
            for (TextSlot t : d.texts()) b.append(t.key).append(' ');
            if (d.hasPrompt()) b.append("prompt");
            b.append('｜');
            for (Output o : d.outputs()) b.append(o.name).append(':').append(o.type.name().toLowerCase(java.util.Locale.ROOT)).append(' ');
            if (d.needs != null) b.append("（前面要有 ").append(d.needs).append('）');
            b.append('\n');
        }
        return b.toString();
    }

    /** 给复查的 AI。 */
    public static String reviewerPrompt() {
        return "你复查另一个 AI 写的心法。对照用户原话和这条心法的回读（回读说的就是实际会执行的）："
                + "有没有做用户要的事；有没有加用户没要的限制（锁定、盖住软件、响铃、改任务）；次数会不会过于频繁。"
                + "只回一行 JSON：{\"ok\":true或false,\"reply\":\"一两句大白话，说哪里不对；没问题就说它会做什么\"}。";
    }

    /**
     * 从 AI 的回话里取出心法，换上本机给的 id、草稿状态。取不出回 null。
     * 内容合不合格由调用方再跑 SpecValidator。
     */
    public static XinfaSpec fromReply(String reply, String id, String fallbackName, int nameMax) {
        if (reply == null) return null;
        int a = reply.indexOf('{');
        int z = reply.lastIndexOf('}');
        if (a < 0 || z <= a) return null;
        try {
            JSONObject in = new JSONObject(reply.substring(a, z + 1));
            String name = in.optString("name", "").trim();
            if (name.isEmpty()) name = fallbackName;
            if (name.codePointCount(0, name.length()) > nameMax) {
                name = name.substring(0, name.offsetByCodePoints(0, nameMax));
            }
            JSONObject o = new JSONObject().put("v", XinfaSpec.FORMAT).put("id", id).put("name", name)
                    .put("body", "").put("mode", XinfaSpec.MODE_DRAFT).put("rev", 0);
            for (String k : KEEP) {
                if (in.has(k) && !in.isNull(k)) o.put(k, in.get(k));
            }
            return XinfaSpec.parse(o.toString());
        } catch (JSONException | SpecException e) {
            return null;
        }
    }
}
