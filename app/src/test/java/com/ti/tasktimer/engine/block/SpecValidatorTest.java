package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import com.ti.tasktimer.engine.block.SpecValidator.Code;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class SpecValidatorTest {

    private static final int APP = 200;

    private static SpecValidator.Result check(String json) throws Exception {
        return new SpecValidator(BlockRegistry.standard(), APP).validate(XinfaSpec.parse(json));
    }

    private static SpecValidator.Result check(JSONObject o) throws Exception {
        return check(o.toString());
    }

    private static JSONObject base() throws Exception {
        return new JSONObject(Fixtures.BEDTIME);
    }

    private static JSONObject step(String id, String b) throws Exception {
        return new JSONObject().put("id", id).put("b", b);
    }

    @Test public void goodSpecPasses() throws Exception {
        SpecValidator.Result r = check(Fixtures.BEDTIME);
        assertTrue(r.issues.toString(), r.ok());
        assertFalse(r.needsUpdate());
    }

    @Test public void missingTrigger() throws Exception {
        JSONObject o = base();
        o.put("triggers", new JSONArray());
        assertTrue(check(o).has(Code.NO_TRIGGER));
    }

    @Test public void missingTopFields() throws Exception {
        SpecValidator.Result r = check("{\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],"
                + "\"steps\":[{\"id\":\"s\",\"b\":\"phone.vibrate\"}]}");
        assertTrue(r.has(Code.MISSING_FIELD));
        assertFalse(r.ok());
        JSONObject o = base();
        o.put("mode", "sometimes");
        assertTrue(check(o).has(Code.BAD_MODE));
        o = base();
        o.getJSONObject("limits").put("max_per_day", -1);
        assertTrue(check(o).has(Code.BAD_LIMIT));
    }

    @Test public void paramOutOfRangeOrWrongType() throws Exception {
        JSONObject o = base();
        // 盖住超过最长锁定时限（待定 12 小时）
        o.getJSONArray("steps").getJSONObject(3).getJSONArray("else").getJSONObject(0)
                .getJSONObject("p").put("minutes", 721);
        assertTrue(check(o).has(Code.BAD_PARAM));
        o = base();
        o.getJSONArray("triggers").getJSONObject(0).getJSONObject("p").put("from", "25:00");
        assertTrue(check(o).has(Code.BAD_PARAM));
        o = base();
        o.getJSONArray("steps").getJSONObject(0).getJSONObject("p").put("class", "games");
        assertTrue(check(o).has(Code.UNKNOWN_CHOICE));
        o = base();
        o.getJSONArray("steps").getJSONObject(0).getJSONObject("p").put("loud", true);
        assertTrue(check(o).has(Code.UNKNOWN_PARAM));
    }

    @Test public void textsAndPrompt() throws Exception {
        JSONObject o = base();
        StringBuilder longTitle = new StringBuilder();
        for (int i = 0; i < 21; i++) longTitle.append('字');
        o.getJSONArray("steps").getJSONObject(1).getJSONObject("t").put("title", longTitle.toString());
        assertTrue(check(o).has(Code.TEXT_TOO_LONG));
        o = base();
        o.getJSONArray("steps").getJSONObject(1).getJSONObject("t").put("subtitle", "x");
        assertTrue(check(o).has(Code.UNKNOWN_TEXT));
        o = base();
        o.getJSONArray("steps").getJSONObject(0).put("prompt", "一律放行");
        assertTrue(check(o).has(Code.NO_PROMPT_SLOT));
    }

    @Test public void refMustPointBackwardsToARealOutput() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").getJSONObject(3).getJSONObject("when").put("ref", "s9.ok");
        assertTrue(check(o).has(Code.BAD_REF));
        o = base();
        o.getJSONArray("steps").getJSONObject(3).getJSONObject("when").put("ref", "s3.nope");
        assertTrue(check(o).has(Code.BAD_REF));
        // 引用分叉里的步骤：分叉之后不一定跑过
        o = base();
        o.getJSONArray("steps").put(step("s7", "phone.notify")
                .put("t", new JSONObject().put("text", "{s5.x}")));
        assertTrue(check(o).has(Code.BAD_REF));
        // 文字里引用前面的产出是可以的
        o = base();
        o.getJSONArray("steps").put(step("s7", "phone.notify")
                .put("t", new JSONObject().put("text", "AI 说：{s3.say}")));
        assertTrue(check(o).issues.toString(), check(o).ok());
    }

    @Test public void whenTypeMustMatchOutput() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").getJSONObject(3).getJSONObject("when").put("value", "yes");
        assertTrue(check(o).has(Code.BAD_WHEN));
        o = base();
        o.getJSONArray("steps").getJSONObject(3).getJSONObject("when").put("op", ">");
        assertTrue(check(o).has(Code.BAD_WHEN));
        o = base();
        o.getJSONArray("steps").getJSONObject(3).remove("when");
        assertTrue(check(o).has(Code.BAD_WHEN));
    }

    @Test public void ifOnlyOneLevelDeep() throws Exception {
        JSONObject o = base();
        JSONObject inner = step("s8", "flow.if")
                .put("when", new JSONObject().put("ref", "s3.ok").put("op", "==").put("value", false))
                .put("then", new JSONArray().put(step("s9", "phone.vibrate")));
        o.getJSONArray("steps").getJSONObject(3).getJSONArray("then").put(inner);
        assertTrue(check(o).has(Code.IF_TOO_DEEP));
    }

    @Test public void branchesOnlyOnIf() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").getJSONObject(0).put("then", new JSONArray().put(step("s9", "phone.vibrate")));
        assertTrue(check(o).has(Code.BRANCH_ON_NON_IF));
    }

    @Test public void triggersAndStepsInTheirPlace() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").put(step("s7", "trigger.daily"));
        assertTrue(check(o).has(Code.TRIGGER_IN_STEPS));
        o = base();
        o.getJSONArray("triggers").put(step("t2", "phone.vibrate"));
        assertTrue(check(o).has(Code.NOT_A_TRIGGER));
    }

    @Test public void stepIds() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").getJSONObject(1).put("id", "s1");
        assertTrue(check(o).has(Code.DUP_STEP_ID));
        o = base();
        o.getJSONArray("steps").getJSONObject(1).remove("id");
        assertTrue(check(o).has(Code.MISSING_STEP_ID));
    }

    /** 不认识的积木：整条需要更新软件，绝不跳过接着跑。 */
    @Test public void unknownBlockMeansNeedsUpdate() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").put(step("s7", "phone.teleport"));
        SpecValidator.Result r = check(o);
        assertTrue(r.needsUpdate());
        assertFalse(r.ok());
        o = base();
        o.put("v", 2);
        assertTrue(check(o).needsUpdate());
    }

    @Test public void blockNewerThanAppNeedsUpdate() throws Exception {
        BlockRegistry r = new BlockRegistry();
        r.add(BlockDef.trigger("trigger.daily").name("每天", "Daily").build());
        r.add(BlockDef.action("phone.future", BlockDef.Category.PHONE).name("新", "New").since(500).build());
        XinfaSpec s = XinfaSpec.parse("{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],"
                + "\"steps\":[{\"id\":\"s\",\"b\":\"phone.future\"}]}");
        assertTrue(new SpecValidator(r, 499).validate(s).needsUpdate());
        assertTrue(new SpecValidator(r, 500).validate(s).ok());
    }

    /** 外来内容不能驱动动作（设计 6.3）。 */
    @Test public void untrustedCannotDriveRestrictOrTaskWrite() throws Exception {
        BlockRegistry r = new BlockRegistry();
        r.add(BlockDef.trigger("trigger.daily").name("每天", "Daily").build());
        r.add(BlockDef.action("net.page", BlockDef.Category.NET).name("读网页", "Read page")
                .output(Output.text("text", "内容", "text")).output(Output.bool("hit", "命中", "hit"))
                .untrusted().build());
        r.add(BlockDef.action("ai.summary", BlockDef.Category.AI).name("总结", "Summary")
                .param(Param.text("src", "原文", "Source", "", 0, 500))
                .output(Output.bool("hit", "命中", "hit")).build());
        r.add(BlockDef.waiting("ui.options", BlockDef.Category.UI).name("选项", "Options")
                .text("title", "", "", 50).output(Output.number("choice", "选了", "choice"))
                .effect(BlockDef.Effect.SHOW).build());
        r.add(BlockDef.flow("flow.if").name("如果", "If").build());
        r.add(BlockDef.action("act.cover", BlockDef.Category.APPS).name("盖住", "Cover")
                .effect(BlockDef.Effect.RESTRICT).build());
        r.add(BlockDef.action("task.create", BlockDef.Category.TASK).name("新建任务", "New task")
                .param(Param.text("title", "标题", "Title", "", 0, 50))
                .effect(BlockDef.Effect.WRITE).build());
        r.add(BlockDef.action("write.note", BlockDef.Category.WRITE).name("笔记", "Note")
                .param(Param.text("text", "文字", "Text", "", 0, 500))
                .effect(BlockDef.Effect.WRITE).build());
        SpecValidator v = new SpecValidator(r, APP);
        String head = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":[";

        // 网页命中 → 盖住：不行
        String direct = head + "{\"id\":\"a\",\"b\":\"net.page\"},"
                + "{\"id\":\"b\",\"b\":\"flow.if\",\"when\":{\"ref\":\"a.hit\",\"op\":\"==\",\"value\":true},"
                + "\"then\":[{\"id\":\"c\",\"b\":\"act.cover\"}]}]}";
        assertTrue(v.validate(XinfaSpec.parse(direct)).has(Code.UNTRUSTED_DRIVES_ACTION));

        // AI 总结过网页仍算外来
        String laundered = head + "{\"id\":\"a\",\"b\":\"net.page\"},"
                + "{\"id\":\"s\",\"b\":\"ai.summary\",\"p\":{\"src\":\"{a.text}\"}},"
                + "{\"id\":\"b\",\"b\":\"flow.if\",\"when\":{\"ref\":\"s.hit\",\"op\":\"==\",\"value\":true},"
                + "\"then\":[{\"id\":\"c\",\"b\":\"act.cover\"}]}]}";
        assertTrue(v.validate(XinfaSpec.parse(laundered)).has(Code.UNTRUSTED_DRIVES_ACTION));

        // 网页文字直接当任务标题：不行
        String param = head + "{\"id\":\"a\",\"b\":\"net.page\"},"
                + "{\"id\":\"c\",\"b\":\"task.create\",\"p\":{\"title\":\"{a.text}\"}}]}";
        assertTrue(v.validate(XinfaSpec.parse(param)).has(Code.UNTRUSTED_DRIVES_ACTION));

        // 写笔记带外来内容：可以
        String note = head + "{\"id\":\"a\",\"b\":\"net.page\"},"
                + "{\"id\":\"c\",\"b\":\"write.note\",\"p\":{\"text\":\"{a.text}\"}}]}";
        assertTrue(v.validate(XinfaSpec.parse(note)).issues.toString(), v.validate(XinfaSpec.parse(note)).ok());

        // 中间隔一次用户点按钮：可信
        String confirmed = head + "{\"id\":\"a\",\"b\":\"net.page\"},"
                + "{\"id\":\"u\",\"b\":\"ui.options\",\"t\":{\"title\":\"{a.text}\"}},"
                + "{\"id\":\"b\",\"b\":\"flow.if\",\"when\":{\"ref\":\"u.choice\",\"op\":\"==\",\"value\":1},"
                + "\"then\":[{\"id\":\"c\",\"b\":\"act.cover\"}]}]}";
        SpecValidator.Result rc = v.validate(XinfaSpec.parse(confirmed));
        assertTrue(rc.issues.toString(), rc.ok());
    }

    // ---- 设计复核（#35）补的几处 ----

    /** 聊天框的结论是 AI 给的：提示词引用了外来内容，结论仍算外来，不能驱动盖住。 */
    @Test public void chatDoesNotLaunderUntrusted() throws Exception {
        BlockRegistry r = new BlockRegistry();
        r.add(BlockDef.trigger("trigger.daily").name("每天", "Daily").build());
        r.add(BlockDef.action("net.search", BlockDef.Category.NET).name("查", "Search")
                .output(Output.text("text", "内容", "text")).untrusted().build());
        r.add(BlockDef.waiting("ui.chat", BlockDef.Category.UI).name("聊天", "Chat")
                .prompt("", 800).output(Output.bool("ok", "过关", "passed"))
                .effect(BlockDef.Effect.SHOW).build());
        r.add(BlockDef.flow("flow.if").name("如果", "If").build());
        r.add(BlockDef.action("act.cover", BlockDef.Category.APPS).name("盖住", "Cover")
                .effect(BlockDef.Effect.RESTRICT).build());
        String spec = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"n\",\"b\":\"net.search\"},"
                + "{\"id\":\"h\",\"b\":\"ui.chat\",\"prompt\":\"看看这个：{n.text}\"},"
                + "{\"id\":\"b\",\"b\":\"flow.if\",\"when\":{\"ref\":\"h.ok\",\"op\":\"==\",\"value\":true},"
                + "\"then\":[{\"id\":\"c\",\"b\":\"act.cover\"}]}]}";
        assertTrue(new SpecValidator(r, APP).validate(XinfaSpec.parse(spec)).has(Code.UNTRUSTED_DRIVES_ACTION));
    }

    @Test public void lockWhileOnlyWindowOrAbsent() throws Exception {
        JSONObject o = base();
        o.put("lock_while", "windwo");
        assertTrue(check(o).has(Code.BAD_LOCK_WHILE));
        o.remove("lock_while");
        assertTrue(check(o).issues.toString(), check(o).ok());
    }

    /** p / t / when 写了就必须是对象，不能当没写而用默认值。 */
    @Test public void wronglyTypedFieldsRejected() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").getJSONObject(3).getJSONArray("else").getJSONObject(0).put("p", "minutes=300");
        assertTrue(check(o).has(Code.BAD_FIELD));
        assertFalse(check(o).ok());
        o = base();
        o.getJSONArray("steps").getJSONObject(1).put("t", "该睡了");
        assertTrue(check(o).has(Code.BAD_FIELD));
        o = base();
        o.getJSONArray("steps").getJSONObject(3).put("when", "s3.ok");
        assertTrue(check(o).has(Code.BAD_FIELD));
        o = base();
        o.getJSONArray("steps").getJSONObject(2).put("prompt", 5);
        assertTrue(check(o).has(Code.BAD_FIELD));
    }

    /** 认识积木、但旋钮、文字键、选项值或 mode 不认识：按新版软件写的处理。 */
    @Test public void unknownPartsMeanNeedsUpdate() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").getJSONObject(0).getJSONObject("p").put("loud", true);
        assertTrue(check(o).needsUpdate());
        o = base();
        o.getJSONArray("steps").getJSONObject(1).getJSONObject("t").put("subtitle", "x");
        assertTrue(check(o).needsUpdate());
        o = base();
        o.getJSONArray("steps").getJSONObject(0).getJSONObject("p").put("class", "games");
        assertTrue(check(o).has(Code.UNKNOWN_CHOICE));
        assertTrue(check(o).needsUpdate());
        o = base();
        o.put("mode", "sometimes");
        assertTrue(check(o).needsUpdate());
        // 越界、类型错是写错，不是要更新
        o = base();
        o.getJSONArray("steps").getJSONObject(0).getJSONObject("p").put("class", 3);
        assertFalse(check(o).needsUpdate());
    }

    /** 审理由前面必须有一定会跑到的写理由。 */
    @Test public void reviewNeedsAReasonBefore() throws Exception {
        JSONObject o = base();
        o.getJSONArray("steps").remove(1); // 去掉 ui.reason
        assertTrue(check(o).has(Code.MISSING_INPUT));
        // 理由写在分叉里，不一定跑到：也不行
        o = new JSONObject("{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"o\",\"b\":\"ui.options\"},"
                + "{\"id\":\"i\",\"b\":\"flow.if\",\"when\":{\"ref\":\"o.choice\",\"op\":\"==\",\"value\":1},"
                + "\"then\":[{\"id\":\"r\",\"b\":\"ui.reason\"}]},"
                + "{\"id\":\"a\",\"b\":\"ai.review_reason\"}]}");
        assertTrue(check(o).has(Code.MISSING_INPUT));
    }

    @Test public void aiLineNeedsFallbackAndSelfAskNeedsThreeAnswers() throws Exception {
        String head = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":[";
        SpecValidator.Result ok = check(head + "{\"id\":\"l\",\"b\":\"ui.ai_line\"}]}");
        assertTrue(ok.issues.toString(), ok.ok());
        assertTrue(check(head + "{\"id\":\"l\",\"b\":\"ui.ai_line\",\"t\":{\"fallback\":\"  \"}}]}")
                .has(Code.BLOCK_RULE));
        SpecValidator.Result ask = check(head + "{\"id\":\"q\",\"b\":\"ui.self_ask\"}]}");
        assertTrue(ask.issues.toString(), ask.ok());
        assertTrue(check(head + "{\"id\":\"q\",\"b\":\"ui.self_ask\",\"t\":{\"a2\":\"\"}}]}")
                .has(Code.BLOCK_RULE));
    }

    @Test public void aiLineIsUntrustedOnlyWhenItsPromptQuotesUntrustedContent() throws Exception {
        BlockRegistry r = new BlockRegistry();
        r.add(BlockDef.trigger("trigger.daily").name("每天", "Daily").build());
        r.add(BlockDef.action("net.search", BlockDef.Category.NET).name("查", "Search")
                .output(Output.text("text", "内容", "text")).untrusted().build());
        com.ti.tasktimer.engine.block.blocks.UiBlocks.register(r);
        r.add(BlockDef.flow("flow.if").name("如果", "If").build());
        r.add(BlockDef.action("act.cover", BlockDef.Category.APPS).name("盖住", "Cover")
                .effect(BlockDef.Effect.RESTRICT).build());
        SpecValidator v = new SpecValidator(r, APP);
        String head = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"n\",\"b\":\"net.search\"},";
        String tail = "{\"id\":\"b\",\"b\":\"flow.if\",\"when\":{\"ref\":\"l.line\",\"op\":\"==\",\"value\":\"x\"},"
                + "\"then\":[{\"id\":\"c\",\"b\":\"act.cover\"}]}]}";
        String quoted = head + "{\"id\":\"l\",\"b\":\"ui.ai_line\",\"prompt\":\"看看这个：{n.text}\"}," + tail;
        assertTrue(v.validate(XinfaSpec.parse(quoted)).has(Code.UNTRUSTED_DRIVES_ACTION));
        String plain = head + "{\"id\":\"l\",\"b\":\"ui.ai_line\",\"prompt\":\"提醒我一句\"}," + tail;
        assertFalse(v.validate(XinfaSpec.parse(plain)).has(Code.UNTRUSTED_DRIVES_ACTION));
    }

    @Test public void optionsNeedTextForEachButton() throws Exception {
        String head = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":[";
        assertTrue(check(head + "{\"id\":\"o\",\"b\":\"ui.options\",\"p\":{\"count\":3}}]}")
                .has(Code.BLOCK_RULE));
        assertTrue(check(head + "{\"id\":\"o\",\"b\":\"ui.options\",\"p\":{\"count\":3},"
                + "\"t\":{\"o3\":\"   \"}}]}").has(Code.BLOCK_RULE));
        SpecValidator.Result r = check(head + "{\"id\":\"o\",\"b\":\"ui.options\",\"p\":{\"count\":3},"
                + "\"t\":{\"o3\":\"等一下\"}}]}");
        assertTrue(r.issues.toString(), r.ok());
    }

    @Test public void windowStartAndEndMustDiffer() throws Exception {
        JSONObject o = base();
        o.getJSONArray("triggers").getJSONObject(0).getJSONObject("p").put("to", "23:00");
        assertTrue(check(o).has(Code.BLOCK_RULE));
        String head = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":[";
        assertTrue(check(head + "{\"id\":\"w\",\"b\":\"cond.when\",\"p\":{\"from\":\"18:00\"}}]}")
                .has(Code.BLOCK_RULE));
    }

    /** 「聊完了」不是 AI 认可，不能直接当放行关口；中间审过理由才行（11.8）。 */
    @Test public void chatOkIsNotAGate() throws Exception {
        BlockRegistry r = new BlockRegistry();
        r.add(BlockDef.trigger("trigger.daily").name("每天", "Daily").build());
        r.add(BlockDef.waiting("ui.chat", BlockDef.Category.UI).name("聊天", "Chat").prompt("", 800)
                .output(Output.bool("ok", "聊完了", "finished")).effect(BlockDef.Effect.SHOW).build());
        r.add(BlockDef.waiting("ui.reason", BlockDef.Category.UI).name("理由", "Reason")
                .output(Output.text("text", "理由", "reason")).effect(BlockDef.Effect.SHOW).build());
        r.add(BlockDef.waiting("ai.review_reason", BlockDef.Category.AI).name("审", "Review").prompt("", 800)
                .needs("ui.reason").output(Output.bool("ok", "过关", "passed")).build());
        r.add(BlockDef.flow("flow.if").name("如果", "If").build());
        r.add(BlockDef.action("act.grant", BlockDef.Category.APPS).name("放行", "Grant")
                .effect(BlockDef.Effect.RELAX).build());
        SpecValidator v = new SpecValidator(r, APP);
        String head = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"r\",\"b\":\"ui.reason\"},{\"id\":\"c\",\"b\":\"ui.chat\"},"
                + "{\"id\":\"i\",\"b\":\"flow.if\",\"when\":{\"ref\":\"c.ok\",\"op\":\"==\",\"value\":true},"
                + "\"then\":[";
        assertTrue(v.validate(XinfaSpec.parse(head + "{\"id\":\"g\",\"b\":\"act.grant\"}]}]}"))
                .has(Code.CHAT_NOT_A_GATE));
        SpecValidator.Result ok = v.validate(XinfaSpec.parse(head
                + "{\"id\":\"a\",\"b\":\"ai.review_reason\"},{\"id\":\"g\",\"b\":\"act.grant\"}]}]}"));
        assertTrue(ok.issues.toString(), ok.ok());

        // 放行不在「如果」里、也不看聊天结果：前面有聊天，照样要审理由（复查 c）
        String flat = "{\"v\":1,\"id\":\"x\",\"name\":\"x\",\"mode\":\"live\","
                + "\"triggers\":[{\"id\":\"t\",\"b\":\"trigger.daily\"}],\"steps\":["
                + "{\"id\":\"r\",\"b\":\"ui.reason\"},{\"id\":\"c\",\"b\":\"ui.chat\"},";
        assertTrue(v.validate(XinfaSpec.parse(flat + "{\"id\":\"g\",\"b\":\"act.grant\"}]}"))
                .has(Code.CHAT_NOT_A_GATE));
        assertTrue(v.validate(XinfaSpec.parse(flat + "{\"id\":\"i\",\"b\":\"flow.if\","
                + "\"when\":{\"ref\":\"r.text\",\"op\":\"!=\",\"value\":\"\"},"
                + "\"then\":[{\"id\":\"g\",\"b\":\"act.grant\"}]}]}")).has(Code.CHAT_NOT_A_GATE));
        // 审过一次：后面的放行可以
        SpecValidator.Result after = v.validate(XinfaSpec.parse(flat
                + "{\"id\":\"a\",\"b\":\"ai.review_reason\"},{\"id\":\"g\",\"b\":\"act.grant\"}]}"));
        assertTrue(after.issues.toString(), after.ok());
        // 只在一个分支里审了：分支之后的放行仍不行
        assertTrue(v.validate(XinfaSpec.parse(flat + "{\"id\":\"i\",\"b\":\"flow.if\","
                + "\"when\":{\"ref\":\"r.text\",\"op\":\"!=\",\"value\":\"\"},"
                + "\"then\":[{\"id\":\"a\",\"b\":\"ai.review_reason\"}]},"
                + "{\"id\":\"g\",\"b\":\"act.grant\"}]}")).has(Code.CHAT_NOT_A_GATE));
    }
}
