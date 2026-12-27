package com.ti.tasktimer;

import android.app.Activity;
import android.content.Context;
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
    }

    String title() {
        String t = text("title");
        if (t.isEmpty()) t = text("opening");
        return t.isEmpty() ? card.optString("name", "") : t;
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
        name.setText(card.optString("name", ""));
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
            case "ui.chat":
                buildChat(c, root);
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

    @Override
    public void onShown(Context c) {
        Vibrator vib = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (vib != null) vib.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE));
        // 等用户回应的时限从真正显示出来算起（11.5）
        XinfaBlocks.touched(xinfa, runId, stepId);
        if ("ui.chat".equals(block) && history.isEmpty() && !aiBusy) askAi(null);
    }

    @Override
    public boolean tick(Context c) {
        // 运行结束（过期、心法被关）时卡片从 CARDS 里拿掉，壳随之收回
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
        XinfaBlocks.touched(xinfa, runId, stepId);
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
        XinfaBlocks.touched(xinfa, runId, stepId);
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
                XinfaBlocks.touched(xinfa, runId, stepId);
                rebuild();
            }
            @Override public void onError(String friendlyMsg) {
                aiBusy = false;
                aiFailed = true;
                rebuild();
            }
        }, false);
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

    // ---------------- 结束 ----------------

    private void finish(JSONObject outputs) {
        if (answered) return;
        answered = true;
        XinfaBlocks.answer(xinfa, runId, stepId, outputs);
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
