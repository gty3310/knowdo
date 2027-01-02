package com.ti.tasktimer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.ti.tasktimer.engine.block.blocks.UiBlocks;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 心法积木弹窗的内容（BigOverlay.Content，也给降级页 XinfaCardActivity 用）：按积木画
 * 全屏大窗、选项按钮、写一句理由、选个时间、朗读一段原文、弹出聊天框。
 *
 * 状态（写了一半的字、聊天记录、轮次）存在这个对象里，被别的窗盖掉再出来时还在（11.5）。
 * 每种都有一个能结束的按钮（壳不能划掉）。只用米白底、墨青黑主色（朱砂红留给以后带限制的卡）。
 */
public final class XinfaCardContent implements BigOverlay.Content {

    private static final int BG = Color.rgb(247, 243, 236);
    private static final int INK = Color.rgb(31, 47, 42);
    private static final int SUB = Color.rgb(117, 117, 117);

    final String intentId;
    private final JSONObject card;
    private final String xinfa;
    private final String runId;
    private final String stepId;
    private final String block;
    /** 「试一下」的卡（11.10）：不报回答、不震动、不算次数，随时能关。 */
    private final boolean trial;

    /** 降级页里显示时由页面设；悬浮窗里为 null。 */
    private Activity host;
    private Context ctx;
    private boolean answered;
    /** 上一次报「用户动过」的时刻：打字、拖动时几秒报一次，不每个字都读写库（复查第 9 条）。 */
    private long lastTouch;
    private static final long TOUCH_EVERY_MS = 5_000L;

    // 写一句理由 / 聊天输入
    private String draft = "";
    // 选个时间：往后推几格
    private int pickSteps = 0;
    // 聊天
    private final List<ChatStore.Msg> history = new ArrayList<>();
    private boolean aiBusy;
    private boolean aiFailed;
    private int userTurns;
    private LinearLayout chatList;
    private ScrollView chatScroll;

    XinfaCardContent(String intentId, JSONObject card) {
        this.intentId = intentId;
        this.card = card == null ? new JSONObject() : card;
        this.xinfa = this.card.optString("xinfa", "");
        this.runId = this.card.optString("run", "");
        this.stepId = this.card.optString("step", "");
        this.block = this.card.optString("block", "");
        this.trial = this.card.optBoolean("try", false);
    }

    String title() {
        String t = text("title");
        if (t.isEmpty()) t = text("opening");
        return t.isEmpty() ? card.optString("name", "") : t;
    }

    boolean isTrial() {
        return trial;
    }

    boolean isCall() {
        return UiBlocks.CALL.equals(block);
    }

    JSONObject card() {
        return card;
    }

    /** 试的卡：关掉（返回键、正式的卡到了）。 */
    void close() {
        finish(new JSONObject());
    }

    private void touch() {
        if (!trial) XinfaBlocks.touched(xinfa, runId, stepId);
    }

    void attachHost(Activity a) {
        host = a;
    }

    private String text(String key) {
        return card.optString("t_" + key, "");
    }

    private int param(String key, int dflt) {
        return card.optInt("p_" + key, dflt);
    }

    // ---------------- BigOverlay.Content ----------------

    @Override
    public View createView(Context c) {
        ctx = c;
        Strings.init(c);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        int pad = dp(c, 28);
        root.setPadding(pad, dp(c, 48), pad, pad);

        TextView name = new TextView(c);
        name.setText(trial ? Strings.xinfaTryTag(card.optString("name", "")) : card.optString("name", ""));
        name.setTextSize(13);
        name.setTextColor(SUB);
        root.addView(name);

        TextView title = new TextView(c);
        title.setText(title());
        title.setTextSize(26);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        title.setTextColor(INK);
        title.setPadding(0, dp(c, 6), 0, dp(c, 12));
        root.addView(title);

        switch (block) {
            case "try.bedtime":
                buildTryBedtime(c, root);
                break;
            case "try.one_video":
                buildTryOneVideo(c, root);
                break;
            case "try.distract":
                buildTryDistract(c, root);
                break;
            case "ui.ai_line": {
                if (trial && tryLine == null) {
                    // 试的时候没有事先生成好的那一句：现场调，和正式的一样 20 秒没回就用兜底句（11.14）
                    addSmall(c, root, Strings.xinfaChatThinking());
                    break;
                }
                String line = trial ? tryLine : text("line");
                if (line.isEmpty()) line = text("fallback");
                addBody(c, root, line);
                final String said = line;
                String bt = text("button");
                root.addView(primary(c, bt.isEmpty() ? Strings.xinfaOk() : bt, v -> finish(json("line", said))));
                break;
            }
            case "ui.self_ask":
                for (int i = 1; i <= 3; i++) {
                    final int choice = i;
                    final String label = text("a" + i);
                    Button ab = i == 1 ? primary(c, label, null) : secondary(c, label, null);
                    ab.setOnClickListener(v -> {
                        try {
                            finish(new JSONObject().put("choice", choice).put("answer", label));
                        } catch (Exception e) {
                            finish(json("choice", choice));
                        }
                    });
                    root.addView(ab);
                }
                break;
            case "ui.chat":
            case "ui.chat_half":
                buildChat(c, root);
                break;
            case "ui.call":
                // 正式的来电走 XinfaCallActivity（BlockSurface）；这里只有「试一下」会画到
                addBody(c, root, text("opening"));
                root.addView(primary(c, Strings.xinfaCallTryNow(), v -> {
                    Intent i = new Intent(c, XinfaCallActivity.class)
                            .putExtra(XinfaCardActivity.EXTRA_INTENT, intentId);
                    if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(i);
                    if (host != null) host.finish();
                }));
                break;
            case "ui.options":
                addBody(c, root, text("body"));
                buildOptions(c, root);
                break;
            case "ui.reason":
                addBody(c, root, text("body"));
                buildReason(c, root);
                break;
            case "ui.pick_time":
                buildPickTime(c, root);
                break;
            case "write.diary":
                // 写进日记自带的确认卡（11.16）：点了「写进日记」才追加，点「不要」这一步就不写
                addSmall(c, root, Strings.xinfaDiaryAsk());
                addBody(c, root, text("text"));
                root.addView(primary(c, Strings.xinfaDiaryAdd(), v -> finish(json("added", true))));
                root.addView(secondary(c, Strings.xinfaDiarySkip(), v -> finish(json("added", false))));
                break;
            case "ui.read":
                addBody(c, root, text("body"));
                root.addView(primary(c, Strings.xinfaReadDone(), v -> finish(new JSONObject())));
                break;
            case "ui.card":
            default:
                addBody(c, root, text("body"));
                String b = text("button");
                root.addView(primary(c, b.isEmpty() ? Strings.xinfaOk() : b, v -> finish(new JSONObject())));
                break;
        }

        if (trial) {
            String notes = card.optString("try_notes", "");
            if (!notes.isEmpty()) addSmall(c, root, notes);
            root.addView(secondary(c, Strings.xinfaTryClose(), v -> finish(new JSONObject())));
        }

        ScrollView sv = new ScrollView(c);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        sv.addView(root);
        LinearLayout page = new LinearLayout(c);
        page.setBackgroundColor(BG);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return page;
    }

    boolean isHalf() {
        return UiBlocks.CHAT_HALF.equals(block);
    }

    @Override
    public void onShown(Context c) {
        if (trial) {
            // 试一下：不震动、不计时限，聊天和 AI 话照常真调
            if (UiBlocks.isChat(block) && history.isEmpty() && !aiBusy) askAi(null);
            if ("try.distract".equals(block) && !aiBusy && tryLine == null) askDistract();
            if ("ui.ai_line".equals(block) && !aiBusy && tryLine == null) {
                askTryLine(card.optString("prompt", "") + "\n\n" + Strings.xinfaAiLineFixed(),
                        Strings.xinfaAiLineAsk(), text("fallback"));
            }
            return;
        }
        Vibrator vib = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (vib != null) vib.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE));
        // 等用户回应的时限从真正显示出来算起（11.5）
        touch();
        if (UiBlocks.isChat(block) && history.isEmpty() && !aiBusy) askAi(null);
    }

    @Override
    public boolean tick(Context c) {
        // 运行结束（过期、心法被关）时卡片从 CARDS 里拿掉，壳随之收回
        if (trial) return !answered && XinfaTry.CARDS.containsKey(intentId);
        return !answered && XinfaBlocks.CARDS.containsKey(intentId);
    }

    @Override
    public void onDismissed(Context c) {
        if (host == null) FloatingWindow.endOverlayInputFocus(c);
    }

    // ---------------- 各种卡 ----------------

    private void addBody(Context c, LinearLayout root, String body) {
        if (body == null || body.trim().isEmpty()) return;
        TextView t = new TextView(c);
        t.setText(body);
        t.setTextSize(22);
        t.setLineSpacing(0, 1.35f);
        t.setTextColor(INK);
        root.addView(t);
    }

    private void buildOptions(Context c, LinearLayout root) {
        int n = Math.max(2, Math.min(4, param("count", 2)));
        for (int i = 1; i <= n; i++) {
            final int choice = i;
            String label = text("o" + i);
            Button b = i == 1 ? primary(c, label, null) : secondary(c, label, null);
            b.setOnClickListener(v -> finish(json("choice", choice)));
            root.addView(b);
        }
    }

    private void buildReason(Context c, LinearLayout root) {
        final int min = param("min_chars", 5);
        final EditText in = input(c, Strings.xinfaReasonHint());
        in.setText(draft);
        root.addView(in);
        final TextView count = new TextView(c);
        count.setTextSize(13);
        count.setTextColor(SUB);
        count.setPadding(0, dp(c, 6), 0, 0);
        root.addView(count);
        final Button send = primary(c, Strings.xinfaReasonSend(), null);
        Runnable refresh = () -> {
            int n = draft.trim().codePointCount(0, draft.trim().length());
            count.setText(Strings.xinfaReasonCount(n, min));
            send.setEnabled(n >= min);
            send.setAlpha(n >= min ? 1f : 0.4f);
        };
        in.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable s) {
                draft = s.toString();
                refresh.run();
                touchSoon();
            }
        });
        refresh.run();
        send.setOnClickListener(v -> {
            String t = draft.trim();
            JSONObject o = json("text", t);
            try {
                o.put("chars", t.codePointCount(0, t.length()));
            } catch (Exception ignored) {
                // put 不会抛
            }
            finish(o);
        });
        root.addView(send);
    }

    private void buildPickTime(Context c, LinearLayout root) {
        final int max = Math.max(5, param("max_min", 120));
        final int step = Math.max(1, param("step", 5));
        final TextView shown = new TextView(c);
        shown.setTextSize(40);
        shown.setTypeface(Typeface.SERIF, Typeface.BOLD);
        shown.setTextColor(INK);
        shown.setGravity(Gravity.CENTER);
        shown.setPadding(0, dp(c, 16), 0, dp(c, 16));
        root.addView(shown);
        SeekBar bar = new SeekBar(c);
        bar.setMax(max / step);
        bar.setProgress(pickSteps);
        final Runnable show = () -> shown.setText(timeAfter(pickSteps * step));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                pickSteps = p;
                show.run();
                if (user) touchSoon();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        show.run();
        root.addView(bar);
        root.addView(primary(c, Strings.xinfaOk(), v -> finish(json("time", timeAfter(pickSteps * step)))));
    }

    private static String timeAfter(int minutes) {
        return new SimpleDateFormat("HH:mm", Locale.US)
                .format(new Date(System.currentTimeMillis() + minutes * 60_000L));
    }

    // ---------------- 聊天 ----------------

    private void buildChat(Context c, LinearLayout root) {
        chatScroll = new ScrollView(c);
        // 聊天区套在整页的滚动里：手指在聊天区上时让它自己滚，不被外层抢走（复查第 13 条，真机待验）
        chatScroll.setOnTouchListener((v, e) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        chatList = new LinearLayout(c);
        chatList.setOrientation(LinearLayout.VERTICAL);
        chatScroll.addView(chatList);
        root.addView(chatScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 320)));
        for (ChatStore.Msg m : history) addBubble(c, m);
        if (aiBusy) addThinking(c);
        if (aiFailed) addNote(c, Strings.xinfaChatOffline());

        final int rounds = Math.max(1, Math.min(5, param("rounds", 3)));
        boolean canType = userTurns < rounds && !aiFailed;
        if (canType) {
            final EditText in = input(c, Strings.xinfaChatHint());
            in.setText(draft);
            in.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int d) { }
                @Override public void afterTextChanged(Editable s) {
                    draft = s.toString();
                    touchSoon();
                }
            });
            root.addView(in);
            Button send = secondary(c, Strings.xinfaChatSend(), v -> {
                String t = draft.trim();
                if (t.isEmpty() || aiBusy) return;
                draft = "";
                userTurns++;
                ChatStore.Msg m = new ChatStore.Msg("user", t);
                history.add(m);
                askAi(t);
                rebuild();
            });
            root.addView(send);
        } else if (!aiFailed) {
            addNote(c, Strings.xinfaChatRoundsUsed());
        }
        String done = text("done");
        root.addView(primary(c, done.isEmpty() ? Strings.xinfaChatDone() : done, v -> {
            // 一句都没说就点「聊完了」，记没聊（11.2 复查后补）
            JSONObject o = json("ok", userTurns > 0);
            try {
                o.put("summary", lastAi());
            } catch (Exception ignored) {
                // put 不会抛
            }
            finish(o);
        }));
        String skip = text("skip");
        root.addView(secondary(c, skip.isEmpty() ? Strings.xinfaChatSkip() : skip,
                v -> finish(json("ok", false))));
    }

    private void touchSoon() {
        long now = System.currentTimeMillis();
        if (now - lastTouch < TOUCH_EVERY_MS) return;
        lastTouch = now;
        touch();
    }

    private String lastAi() {
        for (int i = history.size() - 1; i >= 0; i--) {
            if ("assistant".equals(history.get(i).role)) {
                String t = history.get(i).text;
                return t.length() > 200 ? t.substring(0, 200) : t;
            }
        }
        return "";
    }

    /** 请 AI 说下一句。userText 为 null 表示开场（AI 先开口）。回调在主线程。 */
    private void askAi(String userText) {
        final Context c = ctx;
        if (c == null) return;
        aiBusy = true;
        aiFailed = false;
        touch();
        String system = card.optString("prompt", "") + "\n\n" + card.optString("fixed", "");
        JSONArray msgs;
        try {
            List<ChatStore.Msg> prior = new ArrayList<>(history);
            if (userText != null && !prior.isEmpty()) prior.remove(prior.size() - 1);
            msgs = ChatClient.toMessagesJson(system, prior, userText == null ? Strings.xinfaChatStart() : userText);
        } catch (Exception e) {
            aiBusy = false;
            aiFailed = true;
            rebuild();
            return;
        }
        ChatClient.sendRouted(c, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) {
                aiBusy = false;
                String t = fullText == null ? "" : fullText.trim();
                if (t.isEmpty()) aiFailed = true;
                else history.add(new ChatStore.Msg("assistant", t));
                touch();
                rebuild();
            }
            @Override public void onError(String friendlyMsg) {
                aiBusy = false;
                aiFailed = true;
                rebuild();
            }
        }, false, xinfa);
    }

    private void addBubble(Context c, ChatStore.Msg m) {
        TextView t = new TextView(c);
        t.setText(m.text);
        t.setTextSize(17);
        t.setLineSpacing(0, 1.3f);
        boolean me = "user".equals(m.role);
        t.setTextColor(me ? Color.WHITE : INK);
        GradientDrawable g = new GradientDrawable();
        g.setColor(me ? INK : Color.WHITE);
        g.setCornerRadius(dp(c, 12));
        t.setBackground(g);
        int p = dp(c, 12);
        t.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = me ? Gravity.END : Gravity.START;
        lp.bottomMargin = dp(c, 8);
        chatList.addView(t, lp);
    }

    private void addThinking(Context c) {
        addNote(c, Strings.xinfaChatThinking());
    }

    private void addNote(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(SUB);
        t.setPadding(0, dp(c, 4), 0, dp(c, 8));
        if (chatList != null) chatList.addView(t);
    }

    /** 状态变了重画一遍（主线程）。悬浮窗里换整个视图；降级页里重设页面内容。 */
    private void rebuild() {
        Context c = ctx;
        if (c == null || answered) return;
        if (host != null) {
            host.setContentView(createView(host));
        } else if (BigOverlay.isShowing(BigOverlay.KEY_XINFA)) {
            BigOverlay.requestXinfaRefresh(c, this);
        }
        if (chatScroll != null) chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    // ---------------- 「试一下」：三条旧心法只看样子 ----------------

    /** 试的卡上 AI 说的那一句（分神提醒、AI 说一句）；还没回来是 null。 */
    private String tryLine;
    private static final long TRY_AI_TIMEOUT_MS = 20_000L;

    private void addSmall(Context c, LinearLayout root, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(SUB);
        t.setPadding(0, dp(c, 14), 0, dp(c, 4));
        root.addView(t);
    }

    private void addHead(Context c, LinearLayout root, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(20);
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        t.setTextColor(INK);
        root.addView(t);
    }

    /** 试的卡上按钮只看样子，不起作用。 */
    private Button inert(Context c, String label, boolean main) {
        Button b = main ? primary(c, label, null) : secondary(c, label, null);
        b.setOnClickListener(v -> android.widget.Toast.makeText(c, Strings.xinfaTryInert(), android.widget.Toast.LENGTH_SHORT).show());
        return b;
    }

    private void buildTryBedtime(Context c, LinearLayout root) {
        String time = card.optString("p_time", "23:00");
        String n = String.valueOf(card.optInt("p_delay", 120));
        addBody(c, root, text("body"));
        addSmall(c, root, Strings.xinfaTryBedAsk());
        addHead(c, root, text(XinfaTexts.BED_ASK_HEAD));
        root.addView(inert(c, text(XinfaTexts.BED_ASK_OK), true));
        addSmall(c, root, Strings.xinfaTryBedConfirm());
        addHead(c, root, XinfaTexts.fill(text(XinfaTexts.BED_CONFIRM_HEAD), "time", time));
        root.addView(inert(c, text(XinfaTexts.BED_SLEEP_NOW), true));
        root.addView(inert(c, XinfaTexts.fill(text(XinfaTexts.BED_CHANGE_ONCE), "n", n), false));
        root.addView(inert(c, text(XinfaTexts.BED_CHANGE_OK), false));
        addSmall(c, root, Strings.xinfaTryBedLock());
        addHead(c, root, XinfaTexts.fill(text(XinfaTexts.BED_LOCK_HEAD), "time", time));
        addSmall(c, root, Strings.bedtimeAllowNote());
        root.addView(inert(c, text(XinfaTexts.BED_LOCK_SCREEN), true));
        root.addView(inert(c, text(XinfaTexts.BED_OPEN_WECHAT), false));
    }

    private void buildTryOneVideo(Context c, LinearLayout root) {
        addBody(c, root, text("body"));
        addSmall(c, root, Strings.xinfaTryVideoAsk());
        addHead(c, root, text(XinfaTexts.OV_HEAD_ENTRY));
        addHead(c, root, XinfaTexts.fill(text(XinfaTexts.OV_HEAD_FINDER), "n", "1"));
        addBody(c, root, text(XinfaTexts.OV_ASK) + "\n" + text(XinfaTexts.OV_ASK_ARTICLE));
        root.addView(inert(c, text(XinfaTexts.OV_IMPORTANT), true));
        root.addView(inert(c, text(XinfaTexts.OV_JUST_LOOK), false));
        root.addView(inert(c, text(XinfaTexts.OV_BACK), false));
        addSmall(c, root, Strings.xinfaTryVideoMid());
        addHead(c, root, text(XinfaTexts.OV_HEAD_MID));
        addSmall(c, root, Strings.xinfaTryVideoHeavy());
        addHead(c, root, text(XinfaTexts.OV_HEAD_HEAVY));
        addBody(c, root, text(XinfaTexts.OV_BREATH_DONE));
        EditText in = input(c, text(XinfaTexts.OV_REASON_HINT));
        root.addView(in);
        root.addView(inert(c, text(XinfaTexts.OV_REASON_GO), true));
        addSmall(c, root, text(XinfaTexts.OV_HEAD_ARTICLE));
    }

    private void buildTryDistract(Context c, LinearLayout root) {
        if (tryLine == null) {
            addSmall(c, root, Strings.xinfaChatThinking());
        } else {
            addBody(c, root, tryLine);
        }
        root.addView(inert(c, text(XinfaTexts.DI_RIGHT), false));
        root.addView(inert(c, text(XinfaTexts.DI_GOT), true));
    }

    /** 分神提醒试卡：真调 AI，提示词和正式的一样（说明＋固定那一句）。 */
    private void askDistract() {
        final Context c = ctx;
        if (c == null) return;
        String task = TimerState.isRunning(c) ? TimerState.taskTitle(c) : "";
        askTryLine(card.optString("prompt", "") + card.optString("fixed", ""),
                BgPatrol.userMessage(c, text("body"), task, Strings.xinfaTryPatrolDetail()),
                text(XinfaTexts.DI_FALLBACK));
    }

    /** 试卡上请 AI 说一句，最多 200 字；20 秒没回、报错或回空用兜底句。 */
    private void askTryLine(String system, String user, final String fallback) {
        final Context c = ctx;
        if (c == null) return;
        aiBusy = true;
        final boolean[] done = {false};
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final java.util.function.Consumer<String> finishLine = line -> {
            if (done[0]) return;
            done[0] = true;
            aiBusy = false;
            String t = line == null ? "" : line.trim();
            if (t.length() > 200) t = t.substring(0, 200);
            tryLine = t.isEmpty() ? fallback : t;
            rebuild();
        };
        h.postDelayed(() -> finishLine.accept(null), TRY_AI_TIMEOUT_MS);
        JSONArray msgs;
        try {
            msgs = ChatClient.toMessagesJson(system, new ArrayList<ChatStore.Msg>(), user);
        } catch (Exception e) {
            finishLine.accept(null);
            return;
        }
        ChatClient.sendRouted(c, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) { h.post(() -> finishLine.accept(fullText)); }
            @Override public void onError(String friendlyMsg) { h.post(() -> finishLine.accept(null)); }
        }, false, xinfa);
    }

    // ---------------- 结束 ----------------

    private void finish(JSONObject outputs) {
        if (answered) return;
        answered = true;
        if (trial) XinfaTry.done(intentId);
        else XinfaBlocks.answer(xinfa, runId, stepId, outputs);
        Context c = ctx;
        if (host != null) {
            host.finish();
        } else if (c != null) {
            BigOverlay.dismissXinfa(c, intentId);
        }
    }

    // ---------------- 小部件 ----------------

    private EditText input(Context c, String hint) {
        final EditText in = new EditText(c);
        in.setHint(hint);
        in.setMinLines(2);
        in.setGravity(Gravity.TOP);
        in.setTextSize(17);
        in.setTextColor(INK);
        in.setHintTextColor(SUB);
        if (host == null) {
            // 悬浮窗平时不抢焦点，点中输入框才取键盘（与检查页同一套窗口标志处理）
            in.setOnTouchListener((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) FloatingWindow.focusOverlayInput(c, in);
                return false;
            });
        }
        return in;
    }

    private Button primary(Context c, String label, View.OnClickListener l) {
        Button b = button(c, label, l);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(INK);
        return b;
    }

    private Button secondary(Context c, String label, View.OnClickListener l) {
        Button b = button(c, label, l);
        b.setTextColor(INK);
        GradientDrawable g = new GradientDrawable();
        g.setColor(BG);
        g.setStroke(dp(c, 1), INK);
        b.setBackground(g);
        return b;
    }

    private Button button(Context c, String label, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(18);
        b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 56));
        lp.topMargin = dp(c, 16);
        b.setLayoutParams(lp);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    private static JSONObject json(String k, Object v) {
        try {
            return new JSONObject().put(k, v);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }
}
