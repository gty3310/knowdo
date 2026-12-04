package com.ti.tasktimer;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 离线意图管线回归（v2.21.0，纯 JVM）：桌面三轮验证的 63 句测试集，
 * 喂评测存档的模型原始输出（results_r2 的 raw_g），过安卓侧 S6 管线
 * （IntentFallbacks 兜底一至六），与桌面定稿 S6 的输出逐字段比对；
 * 另测 high 直开策略四条件与规则层的关键说法。模型推理本身不在此测
 * （原生层真机验），这里钉死的是兜底与策略这两层移植不走样。
 * 跑法与 ActDocTest 相同：javac + JUnitCore（真 org.json jar 在前）。
 */
public class IntentPipelineTest {

    static final List<String> TASKS = Arrays.asList(
"读《论语》",
            "写日记",
            "回微信消息",
            "发消息给老师",
            "整理录制内容",
            "站桩",
            "读《大学》",
            "给爸爸发文章",
            "录视频",
            "睡觉",
            "取消订阅",
            "写家书",
            "看长征剧并写笔记",
            "做义工",
            "回微信",
            "整理录音");

    // id, 原句, 模型原始输出, 期望 action, task, confidence, minutes, percent, candidates(、连接)
    static final String[][] CASES = {
        {"A01", "再加 15 分钟", "{\"action\":\"add_time\",\"minutes\":15}", "add_time", null, null, "15", null, ""},
        {"A02", "再给我加半个小时", "{\"action\":\"add_time\",\"minutes\":30}", "add_time", null, null, "30", null, ""},
        {"A03", "加一半时间吧", "{\"action\":\"add_time\",\"percent\":50}", "add_time", null, null, null, "50", ""},
        {"A04", "增加50%的时间", "{\"action\":\"add_time\",\"percent\":50}", "add_time", null, null, null, "50", ""},
        {"A05", "暂停这个任务，我去开始另一个任务", "{\"action\":\"pause_current\"}", "pause_current", null, null, null, null, ""},
        {"A06", "把所有的任务都给我，让我现在赶快选一个开始吧", "{\"action\":\"start_task\",\"task\":\"list_tasks\",\"confidence\":\"high\"}", "start_task", null, "low", null, null, "写家书、录视频"},
        {"A07", "都有哪些任务来着，给我看看", "{\"action\":\"list_tasks\"}", "list_tasks", null, null, null, null, ""},
        {"A08", "开始读论语", "{\"action\":\"start_task\",\"task\":\"读《论语》\",\"confidence\":\"high\"}", "start_task", "读《论语》", "high", null, null, ""},
        {"A09", "换成站桩", "{\"action\":\"start_task\",\"task\":\"站桩\",\"confidence\":\"high\"}", "start_task", "站桩", "high", null, null, ""},
        {"A10", "做完了，做下一个任务", "{\"action\":\"done_next\"}", "done_next", null, null, null, null, ""},
        {"A11", "这个做完了，看看下一个是什么", "{\"action\":\"done_next\"}", "done_next", null, null, null, null, ""},
        {"A12", "不做了，先这样吧", "{\"action\":\"stop_all\"}", "stop_all", null, null, null, null, ""},
        {"A13", "今天就到这里吧，不做了", "{\"action\":\"stop_all\"}", "stop_all", null, null, null, null, ""},
        {"A14", "我要去睡觉了", "{\"action\":\"start_task\",\"task\":\"睡觉\",\"confidence\":\"high\"}", "start_task", "睡觉", "high", null, null, ""},
        {"A15", "接下来写日记", "{\"action\":\"start_task\",\"task\":\"写日记\",\"confidence\":\"high\"}", "start_task", "写日记", "high", null, null, ""},
        {"A16", "暂停一下", "{\"action\":\"pause_current\"}", "pause_current", null, null, null, null, ""},
        {"A17", "先停一下这个", "{\"action\":\"pause_current\"}", "pause_current", null, null, null, null, ""},
        {"B01", "再加十五分钟吧嗯", "{\"action\":\"add_time\",\"minutes\":15}", "add_time", null, null, "15", null, ""},
        {"B02", "暂廷这个任务，我去开始令一个", "{\"action\":\"pause_current\"}", "pause_current", null, null, null, null, ""},
        {"B03", "开始读论雨", "{\"action\":\"start_task\",\"task\":\"读《论语》\",\"confidence\":\"high\"}", "start_task", "读《论语》", "high", null, null, ""},
        {"B04", "换成站装吧", "{\"action\":\"start_task\",\"task\":\"站桩\",\"confidence\":\"high\"}", "start_task", "站桩", "high", null, null, ""},
        {"B05", "把所有的任务都给我让我现在赶快选一个开始吧", "{\"action\":\"start_task\",\"task\":\"list_tasks\",\"confidence\":\"high\"}", "start_task", null, "low", null, null, "写家书、录视频"},
        {"B06", "做完了做完了，下一个吧", "{\"action\":\"done_next\"}", "done_next", null, null, null, null, ""},
        {"B07", "再加五分分钟", "{\"action\":\"add_time\",\"minutes\":5}", "add_time", null, null, "5", null, ""},
        {"B08", "我要写日记记", "{\"action\":\"start_task\",\"task\":\"写日记\",\"confidence\":\"high\"}", "start_task", "写日记", "high", null, null, ""},
        {"B09", "嗯那个先不做了吧啊", "{\"action\":\"stop_all\"}", "stop_all", null, null, null, null, ""},
        {"B10", "给爸爸发发文章那个开始一下", "{\"action\":\"start_task\",\"task\":\"给爸爸发文章\",\"confidence\":\"high\"}", "start_task", "给爸爸发文章", "high", null, null, ""},
        {"B11", "开始回微信消息吧", "{\"action\":\"start_task\",\"task\":\"回微信消息\",\"confidence\":\"high\"}", "start_task", "回微信消息", "high", null, null, ""},
        {"B12", "加个十分钟嗯嗯", "{\"action\":\"add_time\",\"minutes\":10}", "add_time", null, null, "10", null, ""},
        {"C01", "不想加时间了，我想换个任务", "{\"action\":\"start_task\",\"task\":\"读《大学》\",\"confidence\":\"high\"}", "start_task", null, "low", null, null, "读《大学》"},
        {"C02", "读大学还是读论语来着", "{\"action\":\"unknown\"}", "unknown", null, null, null, null, ""},
        {"C03", "今天天气不错", "{\"action\":\"unknown\"}", "unknown", null, null, null, null, ""},
        {"C04", "加五分钟吧，不，十分钟", "{\"action\":\"add_time\",\"minutes\":10}", "add_time", null, null, "10", null, ""},
        {"C05", "阳明先生说知行合一", "{\"action\":\"unknown\"}", "unknown", null, null, null, null, ""},
        {"C06", "不要暂停，我只是说说", "{\"action\":\"unknown\"}", "unknown", null, null, null, null, ""},
        {"C07", "加三十分钟太多了，加十分钟就行", "{\"action\":\"add_time\",\"minutes\":10}", "add_time", null, null, "10", null, ""},
        {"C08", "睡觉之前先把日记写了", "{\"action\":\"start_task\",\"task\":\"写日记\",\"confidence\":\"high\"}", "start_task", "写日记", "high", null, null, ""},
        {"C09", "这个任务还要多久", "{\"action\":\"add_time\",\"minutes\":30}", "unknown", null, null, null, null, ""},
        {"A18", "开始取消订阅", "{\"action\":\"start_task\",\"task\":\"取消订阅\",\"confidence\":\"high\"}", "start_task", "取消订阅", "high", null, null, ""},
        {"A19", "接下来写家书", "{\"action\":\"start_task\",\"task\":\"写家书\",\"confidence\":\"high\"}", "start_task", "写家书", "high", null, null, ""},
        {"A20", "开始看长征剧并写笔记", "{\"action\":\"start_task\",\"task\":\"看长征剧并写笔记\",\"confidence\":\"high\"}", "start_task", "看长征剧并写笔记", "high", null, null, ""},
        {"A21", "去做义工吧", "{\"action\":\"start_task\",\"task\":\"做义工\",\"confidence\":\"high\"}", "start_task", "做义工", "high", null, null, ""},
        {"A22", "开始整理录音", "{\"action\":\"start_task\",\"task\":\"整理录音\",\"confidence\":\"high\"}", "start_task", "整理录音", "high", null, null, ""},
        {"A23", "加四分之一的时间", "{\"action\":\"add_time\",\"percent\":40}", "add_time", null, null, null, "25", ""},
        {"A24", "把长征剧打开", "{\"action\":\"start_task\",\"task\":\"看长征剧并写笔记\",\"confidence\":\"high\"}", "start_task", "看长征剧并写笔记", "high", null, null, ""},
        {"B13", "开始写加书", "{\"action\":\"start_task\",\"task\":\"写家书\",\"confidence\":\"high\"}", "start_task", "写家书", "high", null, null, ""},
        {"B14", "看长征具并写笔计那个开始一下", "{\"action\":\"start_task\",\"task\":\"看长征剧并写笔记\",\"confidence\":\"high\"}", "start_task", "看长征剧并写笔记", "high", null, null, ""},
        {"B15", "去做一工吧", "{\"action\":\"start_task\",\"task\":\"做义工\",\"confidence\":\"high\"}", "start_task", "做义工", "high", null, null, ""},
        {"B16", "开始整里录因", "{\"action\":\"start_task\",\"task\":\"录视频\",\"confidence\":\"high\"}", "start_task", null, "low", null, null, "录视频"},
        {"B17", "取笑订月那个开始", "{\"action\":\"start_task\",\"task\":\"订月\"}", "start_task", "取消订阅", "low", null, null, ""},
        {"B18", "先暂廷，我去回微型", "{\"action\":\"pause_current\"}", "pause_current", null, null, null, null, ""},
        {"B19", "加五分分钟，不，加十五分吧", "{\"action\":\"add_time\",\"minutes\":15}", "add_time", null, null, "15", null, ""},
        {"B20", "开始读大雪", "{\"action\":\"start_task\",\"task\":\"读《大雪》\",\"confidence\":\"high\"}", "start_task", "读《大学》", "high", null, null, ""},
        {"B21", "把订月取笑掉吧", "{\"action\":\"unknown\"}", "unknown", null, null, null, null, ""},
        {"C10", "加三分之一的时间", "{\"action\":\"add_time\",\"percent\":30}", "add_time", null, null, null, "33", ""},
        {"C11", "不加了……还是加十分钟吧", "{\"action\":\"add_time\",\"minutes\":10}", "add_time", null, null, "10", null, ""},
        {"C12", "读论语这事我还没想好", "{\"action\":\"start_task\",\"task\":\"读《论语》\",\"confidence\":\"low\"}", "start_task", null, "low", null, null, "读《论语》"},
        {"C13", "写家书之前先把微信回了", "{\"action\":\"start_task\",\"task\":\"回微信\",\"confidence\":\"high\"}", "start_task", "回微信", "high", null, null, ""},
        {"C14", "取消订阅是不是要先暂停一下", "{\"action\":\"pause_current\"}", "pause_current", null, null, null, null, ""},
        {"C15", "整理录音和整理录制内容，先做哪个来着", "{\"action\":\"start_task\",\"task\":\"整理录音\",\"confidence\":\"high\"}", "start_task", null, "low", null, null, "整理录制内容、整理录音"},
        {"C16", "今天的家书还没写呢", "{\"action\":\"start_task\",\"task\":\"写家书\",\"confidence\":\"high\"}", "start_task", null, "low", null, null, "写家书"},
        {"C17", "加一半，不不不，加四分之一", "{\"action\":\"add_time\",\"percent\":40}", "add_time", null, null, null, "25", ""},
        {"C18", "睡觉睡觉，先睡一觉再说", "{\"action\":\"unknown\"}", "unknown", null, null, null, null, ""},
    };

    @BeforeClass public static void loadPinyin() throws Exception {
        String path = System.getProperty("pinyin.table",
                "app/src/main/assets/pinyin_table.txt");
        Map<Character, String> map = new HashMap<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(
                new FileInputStream(path), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.length() >= 3 && line.charAt(1) == ' ') {
                    map.put(line.charAt(0), line.substring(2).trim());
                }
            }
        }
        IntentText.setPinyinTable(map);
    }

    @Test public void pipelineMatchesDesktopS6() {
        int bad = 0;
        StringBuilder log = new StringBuilder();
        for (String[] c : CASES) {
            IntentResult r = IntentFallbacks.runPipeline(c[2], c[1], TASKS);
            String diff = diffOf(c, r);
            if (diff != null) {
                bad++;
                log.append(c[0]).append(' ').append(diff).append(" got=").append(r).append('\n');
            }
        }
        assertEquals("管线与桌面 S6 不一致的句数（明细：" + log + "）", 0, bad);
    }

    private static String diffOf(String[] c, IntentResult r) {
        if (!String.valueOf(c[3]).equals(String.valueOf(r.action))) return "action 期望 " + c[3];
        if (!eq(c[4], r.task)) return "task 期望 " + c[4];
        if (!eq(c[5], r.confidence)) return "confidence 期望 " + c[5];
        if (!eq(c[6], r.minutes == null ? null : String.valueOf(r.minutes))) return "minutes 期望 " + c[6];
        if (!eq(c[7], r.percent == null ? null : String.valueOf(r.percent))) return "percent 期望 " + c[7];
        String cand = String.join("、", r.candidates);
        if (!eq(c[8].isEmpty() ? null : c[8], cand.isEmpty() ? null : cand)) return "candidates 期望 " + c[8];
        return null;
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /** high 直开四条件：证据恰好一个＋祈使标记＋high＋在名单内，缺一不可。 */
    @Test public void directOpenNeedsAllFour() {
        List<TaskItem> items = new ArrayList<>();
        for (String t : TASKS) {
            TaskItem it = new TaskItem();
            it.id = "id-" + t;
            it.title = t;
            items.add(it);
        }
        IntentResult ok = new IntentResult();
        ok.action = "start_task"; ok.task = "写家书"; ok.confidence = "high";
        assertEquals(IntentCoordinator.Kind.EXECUTE,
                IntentCoordinator.applyStrategy("接下来写家书", ok, items, TASKS).kind);
        // 陈述句（无祈使标记）→ 摆清单
        assertEquals(IntentCoordinator.Kind.SHOW_LIST,
                IntentCoordinator.applyStrategy("写家书这件事吧", ok, items, TASKS).kind);
        // low → 摆清单
        IntentResult low = new IntentResult();
        low.action = "start_task"; low.task = "写家书"; low.confidence = "low";
        assertEquals(IntentCoordinator.Kind.SHOW_LIST,
                IntentCoordinator.applyStrategy("接下来写家书", low, items, TASKS).kind);
        // 证据并列两个（全名都出现）→ 摆清单
        assertEquals(IntentCoordinator.Kind.SHOW_LIST,
                IntentCoordinator.applyStrategy("先写家书，再回微信消息", ok, items, TASKS).kind);
        // 词序颠倒的提及不算强证据（桌面 strong_evidence 同口径）→ 仍可直开
        assertEquals(IntentCoordinator.Kind.EXECUTE,
                IntentCoordinator.applyStrategy("先把微信回了再写家书", ok, items, TASKS).kind);
    }

    /** 规则层关键说法：改口取最后、分数词、清单与结束类。 */
    @Test public void ruleEngineBasics() {
        RuleIntentEngine e = RuleIntentEngine.get();
        IntentResult r = e.recognize(null, "加三十分钟太多了，加十分钟就行", TASKS);
        assertTrue(r != null && "add_time".equals(r.action) && r.minutes == 10);
        r = e.recognize(null, "再加四分之一的时间吧", TASKS);
        assertTrue(r != null && "add_time".equals(r.action) && r.percent == 25);
        r = e.recognize(null, "把所有的任务都给我，让我选一个", TASKS);
        assertTrue(r != null && "list_tasks".equals(r.action));
        r = e.recognize(null, "这个做完了，看看下一个是什么", TASKS);
        assertTrue(r != null && "done_next".equals(r.action));
        r = e.recognize(null, "嗯那个先不做了吧", TASKS);
        assertTrue(r != null && "stop_all".equals(r.action));
    }
}
