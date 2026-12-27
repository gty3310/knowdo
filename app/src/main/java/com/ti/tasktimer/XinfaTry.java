package com.ti.tasktimer;

import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 「试一下」（XINFA-BLOCKS 11.10）：用眼前的草稿真弹一次，不用先保存。
 *
 * 走 XinfaCardActivity（知行自己的页面在前台时悬浮窗不出），角上标「试一下」，随时能关。
 * 不经仲裁、不算每天次数和冷却、不占打扰次数、不建 runs，写的理由和聊天不留；账本只记一条 try_run。
 * 会真调 AI，固定提示词和正式的一样。有实际作用的步骤不做，卡上写一句「这里会……」。
 * 到点睡觉只看三张卡的样子、按钮不起作用、绝不真锁；一次只看一个只看卡、不改这一趟的计数。
 * 试的时候正式的弹窗到了，先关掉试的（closeAll），正式的优先。
 */
public final class XinfaTry {

    static final String PREFIX = "try:";
    static final Map<String, JSONObject> CARDS = new ConcurrentHashMap<>();
    private static final AtomicInteger SEQ = new AtomicInteger();

    private XinfaTry() {}

    static boolean isTry(String intentId) {
        return intentId != null && intentId.startsWith(PREFIX);
    }

    /** 弹出一张试的卡。card 为 null（草稿里没有弹窗）时返回 false。 */
    static boolean show(Context c, String xinfaId, JSONObject card) {
        if (card == null) return false;
        dropCards(); // 上一张试卡的页面还开着时，新卡在同一页上换上去
        String id = PREFIX + SEQ.incrementAndGet();
        try {
            card.put("try", true);
        } catch (Exception ignored) {
            // put 一个布尔不会失败
        }
        CARDS.put(id, card);
        log(c, xinfaId, card.optString("block", ""));
        Intent i = new Intent(c, XinfaCardActivity.class)
                .putExtra(XinfaCardActivity.EXTRA_INTENT, id);
        if (!(c instanceof android.app.Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
        return true;
    }

    /** 正式的弹窗要出了：把试的卡都关掉。 */
    static void closeAll() {
        dropCards();
        // 在主线程就当场关，不排队：免得正式的卡拉起页面后，排着的关页把正式的一起关掉
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) XinfaCardActivity.finishTrial();
        else MAIN.post(XinfaCardActivity::finishTrial);
    }

    /**
     * 只把试的卡作废、页面不关：接着要在同一个页面（singleInstance）上换成新卡时用，
     * 新卡经 onNewIntent 换上去，不会出现「先关后开」把新卡一起关掉。
     */
    static void dropCards() {
        for (String id : CARDS.keySet()) {
            CARDS.remove(id);
            BlockSurface.forget(id);
        }
    }

    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    static void done(String intentId) {
        if (intentId != null) {
            CARDS.remove(intentId);
            BlockSurface.forget(intentId);
        }
    }

    private static void log(Context c, String xinfaId, String block) {
        try {
            com.ti.tasktimer.engine.Engine.get(c).log("try_run", null, xinfaId,
                    new JSONObject().put("block", block));
        } catch (Exception e) {
            android.util.Log.w("XinfaTry", "ledger log failed", e);
        }
    }

    // ---------------- 三条旧心法的试卡 ----------------

    /**
     * 到点睡觉 / 一次只看一个 / 分神提醒：按详情页眼前的草稿（没动过的槽位用已存的或默认的）拼一张只看样子的卡。
     * texts＝详情页里还没保存的文字草稿（值为 null＝要恢复默认）。
     */
    static JSONObject legacyCard(Context c, Xinfa.Item it, String body, String trigger, Map<String, String> texts) {
        JSONObject card = new JSONObject();
        try {
            String block = BedtimeLock.XINFA_ID.equals(it.id) ? "try.bedtime"
                    : WechatVideoWatch.XINFA_ID.equals(it.id) ? "try.one_video" : "try.distract";
            card.put("xinfa", it.id).put("block", block).put("try", true)
                    .put("name", Strings.en() ? it.nameEn : it.nameZh)
                    .put("t_body", body == null ? "" : body);
            for (XinfaTexts.Slot s : XinfaTexts.of(it.id)) {
                String v;
                if (texts != null && texts.containsKey(s.id)) {
                    v = texts.get(s.id);
                    if (v == null || v.trim().isEmpty()) v = s.def();
                } else {
                    v = XinfaTexts.get(c, s.id);
                }
                card.put("t_" + s.id, v);
            }
            if (BedtimeLock.XINFA_ID.equals(it.id)) {
                BedtimeRules r = BedtimeRules.parse(trigger);
                card.put("p_delay", r.maxDelayMin);
                card.put("p_time", BedtimeRules.hhmm(r.askMin + 30));
            }
            if ("try.distract".equals(card.optString("block"))) {
                String prompt = card.optString("t_" + XinfaTexts.DI_PROMPT, "").trim();
                if (prompt.isEmpty()) prompt = XinfaTexts.DISTRACT_PROMPT_DEFAULT;
                card.put("prompt", prompt);
                card.put("fixed", XinfaTexts.DISTRACT_PROMPT_FIXED);
            }
        } catch (Exception ignored) {
            // put 字符串不会失败
        }
        return card;
    }
}
