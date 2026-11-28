package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 演示聊天场次（v2.6.0）：「聊天记录」列表里预置的几段示例对话，让人一点开
 * 就明白知行是怎么用的（给人展示、自己上手前先看个样子）。
 *
 * 存储与主线完全同构：每段就是 ChatStore 的一条分键历史（hist_<key>，
 * Msg JSON 同格式），回看走 ChatPanel 同一条渲染路径，不另造平行系统。
 * 只存本机：种子标记与删除记录在 chat_demo prefs，永不上云。
 *
 * 规矩：首次需要时种一次（seeded_v2600 标记），种过永不再种——用户删掉
 * 的场次不会自己长回来。demo 里出现的任务只活在对话文字与展示卡里，
 * 不进真实任务库：①号场次的任务卡是「已应用的批量提案、tasks 不带
 * createdId」，渲染时落回静态展示卡，零任务库写入。
 */
public final class DemoChats {

    private static final String PREF = "chat_demo";
    private static final String KEY_SEEDED = "seeded_v2600";
    private static final String KEY_DELETED = "deleted_keys";

    public static final class Session {
        public final String key;
        public final String titleZh, titleEn;
        public final String whenZh, whenEn;
        public final boolean star;

        Session(String key, String titleZh, String titleEn,
                String whenZh, String whenEn, boolean star) {
            this.key = key;
            this.titleZh = titleZh; this.titleEn = titleEn;
            this.whenZh = whenZh; this.whenEn = whenEn;
            this.star = star;
        }

        public String title() { return Strings.en() ? titleEn : titleZh; }
        public String when() { return Strings.en() ? whenEn : whenZh; }
    }

    /** 预置顺序即列表顺序：三段 star 在前，两段普通在后。 */
    public static final List<Session> ALL = new ArrayList<>();
    static {
        ALL.add(new Session("demo_star_plan",
                "给今天排好安排", "Planning the day",
                "今天", "Today", true));
        ALL.add(new Session("demo_star_distraction",
                "被判分神，来解释", "Explaining a distraction flag",
                "今天", "Today", true));
        ALL.add(new Session("demo_star_evening",
                "晚间收束", "Evening wind-down",
                "昨天", "Yesterday", true));
        ALL.add(new Session("demo_plain_retime",
                "改一个任务的时间", "Moving a task",
                "昨天", "Yesterday", false));
        ALL.add(new Session("demo_plain_principle",
                "问一句原则", "Asking about a principle",
                "上周", "Last week", false));
    }

    private DemoChats() { }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 首次调用时种入全部场次；种过（标记在）永不再种，删掉的也不补。 */
    public static void ensureSeeded(Context c) {
        SharedPreferences p = sp(c);
        if (p.getBoolean(KEY_SEEDED, false)) return;
        for (Session s : ALL) {
            ChatStore.save(c, s.key, buildMessages(s.key));
        }
        p.edit().putBoolean(KEY_SEEDED, true).apply();
    }

    /** 还在的场次（已删或历史已被清掉的不算），保持预置顺序。 */
    public static List<Session> visibleSessions(Context c) {
        ensureSeeded(c);
        Set<String> deleted = sp(c).getStringSet(KEY_DELETED, new HashSet<>());
        List<Session> out = new ArrayList<>();
        for (Session s : ALL) {
            if (deleted.contains(s.key)) continue;
            if (ChatStore.load(c, s.key).isEmpty()) continue;
            out.add(s);
        }
        return out;
    }

    public static Session byKey(String key) {
        for (Session s : ALL) if (s.key.equals(key)) return s;
        return null;
    }

    /** 删除一段 demo：删历史＋记进 deleted 集合，永不再种。 */
    public static void delete(Context c, String key) {
        ChatStore.deleteHistory(c, key);
        SharedPreferences p = sp(c);
        Set<String> deleted = new HashSet<>(p.getStringSet(KEY_DELETED, new HashSet<>()));
        deleted.add(key);
        p.edit().putStringSet(KEY_DELETED, deleted).apply();
    }

    // ---------------- 对话内容（展示文案：口语短句，不含真实任务名/人名） ----------------

    private static ChatStore.Msg u(String text) { return new ChatStore.Msg("user", text); }
    private static ChatStore.Msg a(String text) { return new ChatStore.Msg("assistant", text); }

    private static List<ChatStore.Msg> buildMessages(String key) {
        List<ChatStore.Msg> ms = new ArrayList<>();
        switch (key) {
            case "demo_star_plan": {
                ms.add(u("早上好，今天事有点多，帮我理一下"));
                ms.add(a("好，你先说，我来排"));
                ms.add(u("上午要把读书笔记整理出来，大概四十分钟；下午有个材料要交，五点之前；晚上想读一会儿书，半小时"));
                ChatStore.Msg card = a("记下了，我按轻重排了三件，你看看");
                card.proposal = planCardJson();
                card.propKind = "task";
                card.propState = ChatStore.PROP_APPLIED;
                ms.add(card);
                ms.add(u("材料的截止改到四点吧"));
                ms.add(a("改好了，四点之前交。先从读书笔记开始？"));
                ms.add(u("好，就这么排"));
                ms.add(a("排好了。做的时候一件一件来，我陪着你"));
                break;
            }
            case "demo_star_distraction": {
                ChatStore.Msg first = a("刚才这几分钟，好像没在做手头这件");
                first.origin = ChatStore.ORIGIN_DISTRACTION;
                ms.add(first);
                ms.add(u("我在查资料，这件任务要先弄清一个概念"));
                ms.add(a("是我看岔了。你查的是跟这件任务有关的，我放行"));
                ms.add(u("对，查完就接着写"));
                ms.add(a("好，我记下了：查资料算这件任务的一部分，下次不拦你"));
                ms.add(u("嗯，继续计时吧"));
                ms.add(a("已经继续了，安心做"));
                break;
            }
            case "demo_star_evening": {
                ms.add(a("下课了。今天先收一收——今晚打算几点睡"));
                ms.add(u("十一点吧"));
                ms.add(a("睡之前，还有什么想做完的"));
                ms.add(u("把今天的日记写了，再把明天的书准备好"));
                ms.add(a("好。记着你那句：早上比晚上要好——能早上做的，就别熬夜做"));
                ms.add(u("日记写个大概就行，书准备好就睡"));
                ms.add(a("就这么定。到了十一点，购物、视频那些软件我会先拦住，你安心睡"));
                ms.add(u("好，晚安"));
                ms.add(a("晚安，明早见"));
                break;
            }
            case "demo_plain_retime": {
                ms.add(u("下午那件读书的任务，往后推半小时"));
                ms.add(a("好，开始时间往后推了半小时，其他不动"));
                ms.add(u("时长也改成四十分钟吧"));
                ms.add(a("改好了：四十分钟，开始时间也顺延了"));
                ms.add(u("行"));
                ms.add(a("排好了，到点我提醒你"));
                break;
            }
            case "demo_plain_principle": {
                ms.add(u("我有条原则是说，答应别人的事之前先问问自己的心，是什么意思来着"));
                ms.add(a("就是：先别急着答应。问问自己——这件事，是真心想做，还是怕拒绝了不好意思"));
                ms.add(u("怕不好意思的时候多"));
                ms.add(a("那就更要先停一停。答应了做不到，比当时拒绝更伤人"));
                ms.add(u("记住了，下次先问心再开口"));
                ms.add(a("对。慢一点答应，快一点做到"));
                break;
            }
            default:
                break;
        }
        return ms;
    }

    /**
     * ①号场次的任务卡：已应用的 create_batch 提案，tasks 不带 createdId——
     * 渲染时不会去绑真实任务（活卡片），只落回静态展示卡，不碰任务库。
     */
    private static String planCardJson() {
        try {
            JSONArray tasks = new JSONArray();
            tasks.put(new JSONObject()
                    .put("title", "整理读书笔记")
                    .put("durationMinutes", 40)
                    .put("priority", "must")
                    .put("deadline", "今天"));
            tasks.put(new JSONObject()
                    .put("title", "准备要交的材料")
                    .put("durationMinutes", 60)
                    .put("priority", "must")
                    .put("deadline", "今天"));
            tasks.put(new JSONObject()
                    .put("title", "晚上读一会儿书")
                    .put("durationMinutes", 30)
                    .put("priority", "secondary"));
            return new JSONObject()
                    .put("action", "create_batch")
                    .put("tasks", tasks)
                    .toString();
        } catch (Exception e) {
            return null;
        }
    }
}
