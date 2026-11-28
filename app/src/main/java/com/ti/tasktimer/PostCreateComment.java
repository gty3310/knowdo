package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 建任务后评价（v2.7.0）：聊天里建任务真落库后，小王阳明在同一场对话里
 * 追加一句评价/提醒。用户 2026-11-28 深夜电话亲定：有贴切的原则就关联
 * 一条原则提醒他；没有贴切原则时，按对他的了解（王阳明好友身份）给一句
 * 像朋友一样的提醒或做这件事的建议。
 *
 * 纪律：异步走现有快聊模型线（ChatClient.sendRouted，taskParsing=false，
 * data_collection=deny 口径不变），绝不阻塞建任务；模型不可用/超时/没网/
 * 回复不可解析时静默跳过——不弹窗、不留痕。一次建多件只给一条总评。
 * 原则关联走 App 现行路径 ZhiPage.addLinkExternal（规范形 a=principle、
 * b=task，先落本地缓存再入队补传），不另造写入。
 */
public final class PostCreateComment {

    /** 成功才回调 onComment；任何失败/跳过走 onSkip（调用方据此复位在飞标记）。 */
    public interface Done {
        void onComment(String text, String principleId, int taskIndex);
        void onSkip();
    }

    private PostCreateComment() { }

    /** created 至少一件；回调全在主线程（ChatClient 内部已切主线程）。 */
    public static void request(Context ctx, final List<TaskItem> created, final Done done) {
        if (created == null || created.isEmpty()) { done.onSkip(); return; }
        final Context app = ctx.getApplicationContext();
        final List<ZhiPage.Principle> principles = principlesForPrompt(app);
        JSONArray payload;
        try {
            payload = buildPayload(app, created, principles);
        } catch (Exception e) {
            done.onSkip();
            return;
        }
        ChatClient.sendRouted(app, payload, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onError(String friendlyMsg) { done.onSkip(); }
            @Override public void onDone(String fullText) {
                String[] parsed = parse(fullText, principles);
                if (parsed == null) { done.onSkip(); return; }
                int idx = 1;
                try { idx = Integer.parseInt(parsed[2]); } catch (Exception ignored) { }
                if (idx < 1 || idx > created.size()) idx = 1;
                done.onComment(parsed[0], parsed[1], idx);
            }
        }, false);
    }

    /** 原则清单：取本机缓存（云端同步下来的 zhi_principles），封顶 12 条。 */
    private static List<ZhiPage.Principle> principlesForPrompt(Context ctx) {
        List<ZhiPage.Principle> out = new ArrayList<>();
        try {
            for (ZhiPage.Principle p : ZhiPage.principlesCache(ctx)) {
                if (p == null || p.id == null || p.id.isEmpty()) continue;
                if (p.title == null || p.title.trim().isEmpty()) continue;
                out.add(p);
                if (out.size() >= 12) break;
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static JSONArray buildPayload(Context ctx, List<TaskItem> created,
                                          List<ZhiPage.Principle> principles) throws Exception {
        boolean en = Strings.en();
        JSONArray arr = new JSONArray();
        JSONObject sys = new JSONObject();
        sys.put("role", "system");
        sys.put("content", en ? SYSTEM_EN : SYSTEM_ZH);
        arr.put(sys);
        JSONObject u = new JSONObject();
        u.put("role", "user");
        u.put("content", userText(ctx, created, principles, en));
        arr.put(u);
        return arr;
    }

    private static String userText(Context ctx, List<TaskItem> created,
                                   List<ZhiPage.Principle> principles, boolean en) {
        StringBuilder sb = new StringBuilder();
        String asp = "";
        try { asp = Aspiration.get(ctx); } catch (Exception ignored) { }
        if (en) {
            sb.append("My aspiration: ").append(asp == null || asp.isEmpty() ? "(not set)" : asp).append('\n');
            sb.append("Tasks just created:\n");
            for (int i = 0; i < created.size(); i++) {
                TaskItem t = created.get(i);
                sb.append(i + 1).append(". ").append(t.title)
                        .append(" (").append(t.durationMinutes).append(" min, ")
                        .append(TaskItem.priorityLabel(t.priority, true));
                if (t.deadline != null && !t.deadline.isEmpty()) sb.append(", due ").append(t.deadline);
                sb.append(")\n");
            }
            sb.append("My principles (id | title | one-liner):\n");
            if (principles.isEmpty()) sb.append("(none)\n");
            for (ZhiPage.Principle p : principles) {
                sb.append("- ").append(p.id).append(" | ").append(p.title)
                        .append(" | ").append(oneLiner(p.body)).append('\n');
            }
        } else {
            sb.append("我的志：").append(asp == null || asp.isEmpty() ? "（未填）" : asp).append('\n');
            sb.append("刚建好的任务：\n");
            for (int i = 0; i < created.size(); i++) {
                TaskItem t = created.get(i);
                sb.append(i + 1).append("、").append(t.title)
                        .append("（").append(t.durationMinutes).append(" 分钟，")
                        .append(TaskItem.priorityLabel(t.priority, false));
                if (t.deadline != null && !t.deadline.isEmpty()) sb.append("，截止 ").append(t.deadline);
                sb.append("）\n");
            }
            sb.append("我的原则清单（id｜标题｜一句话）：\n");
            if (principles.isEmpty()) sb.append("（暂无）\n");
            for (ZhiPage.Principle p : principles) {
                sb.append("- ").append(p.id).append("｜").append(p.title)
                        .append("｜").append(oneLiner(p.body)).append('\n');
            }
        }
        return sb.toString();
    }

    /** 原则正文取第一句作一句话版（封顶 40 字）。 */
    private static String oneLiner(String body) {
        if (body == null) return "";
        String s = body.trim();
        int cut = s.length();
        for (String sep : new String[]{"。", "；", "\n"}) {
            int i = s.indexOf(sep);
            if (i >= 0 && i < cut) cut = i;
        }
        s = s.substring(0, cut).trim();
        if (s.length() > 40) s = s.substring(0, 40);
        return s;
    }

    /**
     * 解析模型回复：优先 JSON {"comment","principleId","taskIndex"}；
     * JSON 不成时纯文本足够短才当短评（不带原则）。返回
     * {清洗后的短评, principleId（校验过、没有为 ""）, taskIndex 字符串}，
     * 不可用返回 null。
     */
    private static String[] parse(String fullText, List<ZhiPage.Principle> principles) {
        if (fullText == null) return null;
        String raw = fullText.trim();
        if (raw.isEmpty()) return null;
        String comment = null, pid = "";
        int idx = 1;
        int l = raw.indexOf('{'), r = raw.lastIndexOf('}');
        if (l >= 0 && r > l) {
            try {
                JSONObject j = new JSONObject(raw.substring(l, r + 1));
                comment = j.optString("comment", "");
                String cand = j.optString("principleId", "").trim();
                if (!cand.isEmpty()) {
                    for (ZhiPage.Principle p : principles) {
                        if (cand.equals(p.id)) { pid = cand; break; }
                    }
                }
                idx = j.optInt("taskIndex", 1);
            } catch (Exception ignored) {
                comment = null;
            }
        }
        if (comment == null) {
            // 纯文本兜底：太长多半是跑偏的长回复，不当短评用
            if (raw.length() > 80) return null;
            comment = raw;
        }
        String cleaned = clean(comment);
        if (cleaned.isEmpty()) return null;
        return new String[]{cleaned, pid, String.valueOf(idx)};
    }

    /**
     * 本地清洗：只取第一句（。！？或换行断句）、去尾部句号、限长 60 字。
     * 文案规矩同样适用：不带句号收尾。
     */
    static String clean(String s) {
        if (s == null) return "";
        String t = s.trim();
        int cut = t.length();
        for (String sep : new String[]{"。", "！", "？", "\n"}) {
            int i = t.indexOf(sep);
            if (i >= 0 && i < cut) cut = i;
        }
        t = t.substring(0, cut).trim();
        while (t.endsWith(".") || t.endsWith("。") || t.endsWith("，") || t.endsWith(",")) {
            t = t.substring(0, t.length() - 1).trim();
        }
        if (t.length() > 60) t = t.substring(0, 60).trim();
        return t;
    }

    private static final String SYSTEM_ZH =
            "你是知行里的 AI 助理，是用户的一位老朋友，了解他的志向与性情，"
            + "说话像朋友，不像老师。下面用户刚在聊天里新建了任务，请你给他一句简短的回应。\n"
            + "只回一个 JSON 对象，不要任何其他文字，格式："
            + "{\"comment\":\"一句短评\",\"principleId\":\"特别贴切的原则 id，没有就留空\","
            + "\"taskIndex\":这条原则对应的任务序号（从 1 起，只有一件或拿不准就填 1)}。\n"
            + "comment 的要求：一句口语短评，像朋友随口的提醒，或给一个做这件事的小建议；"
            + "不说教，不复述任务全称，不超过 40 个字，结尾不加句号。\n"
            + "只有当某条原则明显就是在讲这件任务的事时，才填它的 id 并在 comment 里"
            + "自然带上这条原则；沾边、泛泛的都不算，没有就把 principleId 留空、"
            + "taskIndex 填 1。一次建了多件时只给一条总评，可以点名其中最重要的一件。";

    private static final String SYSTEM_EN =
            "You are the AI assistant inside KnowDo, an old friend of the user who knows "
            + "his aspiration and temperament; you talk like a friend, not a teacher. "
            + "The user just created new task(s) in chat — give him one short reaction.\n"
            + "Reply with a single JSON object and nothing else, in this shape: "
            + "{\"comment\":\"one short line\",\"principleId\":\"id of a strikingly apt "
            + "principle, or empty\",\"taskIndex\":1-based index of the task that principle "
            + "belongs to (1 if only one task or unsure)}.\n"
            + "The comment: one casual spoken line, like a friend's quick reminder or a "
            + "small tip for doing the task; no lecturing, do not repeat the full task "
            + "title, at most 40 words, no trailing period. "
            + "Fill principleId only when a principle is clearly about exactly this task, "
            + "and weave it into the comment naturally; loosely related does not count. "
            + "For several new tasks give one overall line, naming the most important one.";
}
