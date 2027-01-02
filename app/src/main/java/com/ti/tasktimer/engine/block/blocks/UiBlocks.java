package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;
import com.ti.tasktimer.engine.block.Param;
import com.ti.tasktimer.engine.block.Rules;

/**
 * 弹窗与聊天类积木（附录「弹窗与聊天」）。都只产出 XIntent 交给 Arbiter，不自己开窗（设计 4.4）；
 * 都要等人回答，所以是 WAIT，每次等待都有截止时间（设计 4.2 第 2 条）。
 * 用户在弹窗上的回答是用户自己的决定，不带「外来」标记（设计 6.3 最后一条）。
 */
public final class UiBlocks {

    public static final String CHAT_HALF = "ui.chat_half";
    /** 打给我：像来电一样响，点了接听才出声、开麦（只在软件里打，不打真电话）。 */
    public static final String CALL = "ui.call";

    /** 两种聊天框在过关、审理由、试运行这些规矩上一样。 */
    public static boolean isChat(String block) {
        return "ui.chat".equals(block) || CHAT_HALF.equals(block);
    }

    private UiBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.waiting("ui.card", BlockDef.Category.UI)
                .name("全屏大窗", "Full-screen card")
                .say("弹出大窗「{t.title}」", "Show a card \"{t.title}\"")
                .text("title", "停一下", "Pause", 20)
                .text("body", "", "", 300)
                .text("button", "好", "OK", 8)
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
        // 聊天：用户点「聊完了」→ ok=true；点「这次不聊」或没人理 → ok=false。summary 是 AI 最后一轮的结论
        r.add(BlockDef.waiting("ui.chat", BlockDef.Category.UI)
                .name("弹出聊天框", "Open a chat")
                .say("弹出聊天，最多 {rounds} 个来回", "Open a chat, up to {rounds} rounds")
                .param(Param.integer("rounds", "来回次数", "Rounds", 3, 1, 5))
                .text("opening", "我们聊一聊", "Let's talk", 200)
                .text("done", "聊完了", "Done", 8)
                .text("skip", "这次不聊", "Not now", 8)
                .prompt("温和地问清他现在想做什么，最后给一句结论", 800)
                .output(Output.bool("ok", "聊完了", "finished"))
                .output(Output.text("summary", "结论", "summary"))
                .effect(BlockDef.Effect.SHOW)
                .offline(BlockDef.Offline.FAIL)
                .permission("overlay")
                .stage("B2").build());
        r.add(BlockDef.waiting(CHAT_HALF, BlockDef.Category.UI)
                .name("半屏聊天", "Half-screen chat")
                .say("半屏聊天，最多 {rounds} 个来回", "Half-screen chat, up to {rounds} rounds")
                .param(Param.integer("rounds", "来回次数", "Rounds", 3, 1, 5))
                .text("opening", "我们聊一聊", "Let's talk", 200)
                .text("done", "聊完了", "Done", 8)
                .text("skip", "这次不聊", "Not now", 8)
                .prompt("温和地问清他现在想做什么，最后给一句结论", 800)
                .output(Output.bool("ok", "聊完了", "finished"))
                .output(Output.text("summary", "结论", "summary"))
                .effect(BlockDef.Effect.SHOW)
                .offline(BlockDef.Offline.FAIL)
                .permission("overlay")
                .since(186).stage("B7").build());
        // 打给我：响 30 秒没接就算了，全程不出声不开麦；接起来才连语音。接了并聊过 → ok=true
        r.add(BlockDef.waiting(CALL, BlockDef.Category.UI)
                .name("打给我", "Call me")
                .say("给我打个电话，最多聊 {minutes} 分钟，一天最多 {per_day} 次",
                        "Call me, up to {minutes} min, {per_day} times a day")
                .param(Param.integer("minutes", "最长几分钟", "Max minutes", 3, 1, 10))
                .param(Param.integer("per_day", "一天最多几次", "Calls per day", 3, 1, 10))
                .text("title", "知行来电", "KnowDo calling", 20)
                .text("opening", "嗨，是我。刚才在忙什么呢？", "Hi, it's me. What were you up to?", 100)
                .prompt("他刚才可能分神了。像朋友打电话一样，温和地聊几句，帮他想清楚现在要做哪件事", 800)
                .output(Output.bool("ok", "接了电话", "answered"))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .since(188).stage("B7").build());
        // AI 说一句（11.11）：必须有兜底句；AI 报错、回空或超过 20 秒就用兜底句；生成完重查前面的条件，
        // 任务已经停了或换了就不弹；最多 200 字。产出按提示词有没有引用外来内容标外来（校验器按引用传染）
        r.add(BlockDef.waiting("ui.ai_line", BlockDef.Category.UI)
                .name("AI 说一句", "AI says a line")
                .say("让 AI 说一句「{t.title}」", "Let AI say a line \"{t.title}\"")
                .text("title", "提醒一句", "A reminder", 20)
                .text("fallback", "回到正事上来", "Back to what matters", 200)
                .text("button", "好", "OK", 8)
                .prompt("温和地提醒他回到正事上来，一两句", 800)
                .output(Output.text("line", "那一句", "the line"))
                .rule(Rules.textsFilled("fallback"))
                .effect(BlockDef.Effect.SHOW)
                .offline(BlockDef.Offline.TEMPLATE)
                .permission("overlay")
                .stage("B3").build());
        // 自问三档（11.11）：三档回答由用户写，点哪个都算答了。回答只记进心法自己的账本，
        // 不走知页的「动机至善」统计和每日评分
        r.add(BlockDef.waiting("ui.self_ask", BlockDef.Category.UI)
                .name("自问三档", "Ask myself, three answers")
                .say("问自己「{t.title}」", "Ask myself \"{t.title}\"")
                .text("title", "这件事对我重要吗", "Does this matter to me", 40)
                .text("a1", "重要", "It matters", 12)
                .text("a2", "说不清", "Not sure", 12)
                .text("a3", "只是想", "Just want to", 12)
                .output(Output.number("choice", "点了第几档", "answer chosen"))
                .output(Output.text("answer", "那一档的字", "answer text"))
                .rule(Rules.textsFilled("a1", "a2", "a3"))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B3").build());
        r.add(BlockDef.waiting("ui.options", BlockDef.Category.UI)
                .name("选项按钮", "Option buttons")
                .say("弹出选项「{t.title}」", "Ask \"{t.title}\" with options")
                .param(Param.integer("count", "几个选项", "Options", 2, 2, 4))
                .text("title", "现在要做什么", "What now", 30)
                .text("o1", "继续", "Go on", 8)
                .text("o2", "停下", "Stop", 8)
                .text("o3", "", "", 8)
                .text("o4", "", "", 8)
                .output(Output.number("choice", "选了第几个", "chosen option"))
                .rule(Rules.optionsFilled("count", "o"))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
        r.add(BlockDef.waiting("ui.reason", BlockDef.Category.UI)
                .name("写一句理由", "Write a reason")
                .say("让我写一句理由，至少 {min_chars} 字", "Ask me for a reason, at least {min_chars} characters")
                .param(Param.integer("min_chars", "最少字数", "Min characters", 5, 0, 200))
                .text("title", "为什么", "Why", 20)
                .text("body", "", "", 300)
                .output(Output.text("text", "理由", "reason"))
                .output(Output.number("chars", "字数", "length"))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
        r.add(BlockDef.waiting("ui.pick_time", BlockDef.Category.UI)
                .name("选个时间", "Pick a time")
                .say("让我选个时间，最多往后 {max_min}", "Ask me to pick a time, up to {max_min} later")
                .param(Param.minutes("max_min", "最多往后", "Up to", 120, 5, 12 * 60, 5))
                .param(Param.minutes("step", "步长", "Step", 5, 1, 60, 1))
                .text("title", "几点", "What time", 20)
                .output(Output.time("time", "选的时间", "picked time"))
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
        r.add(BlockDef.waiting("ui.read", BlockDef.Category.UI)
                .name("朗读一段原文", "Read a passage aloud")
                .say("让我朗读一段原文", "Ask me to read a passage aloud")
                .text("body", "知是行之始，行是知之成", "Knowing is the start of doing", 2000)
                .effect(BlockDef.Effect.SHOW)
                .permission("overlay")
                .stage("B2").build());
    }
}
