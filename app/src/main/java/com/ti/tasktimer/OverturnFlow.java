package com.ti.tasktimer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/**
 * 误判解释与 AI 复核（issue #4，用户 2027-01-02 改成对话）：点「这是误判」弹出
 * 悬浮聊天框，跟 AI 说清楚。AI 认可了也不自动放行，用户点「好，继续」才放行。
 * （盖屏页的简单档仍是点即放行，不经这里的聊天框。）
 * AI 不可用时倒计时后允许跳过（issue #28 起：打开时先本地预判，无网/近期
 * 失败直出跳过钮；发出后兜底超时 8 秒、跳过等待 2 秒）。
 * 可选「加到 system prompt 里」只在 AI 认可后写入全局 GuardRules。
 */
public final class OverturnFlow {
    public interface Host {
        Activity activity();
        /** 给 AI 看：App 当时看到了什么、为什么说分神。 */
        String situation();
        /** 放行（各页自己的口径）。 */
        void allow();
        void finishAfterAllow();
        /** 用户点「返回」或按返回键收起了聊天框。 */
        void onChatClosed();
    }

    private OverturnFlow() {}

    public static void allowNow(Host h) {
        h.allow();
        h.finishAfterAllow();
    }

    /** 问询页和盖屏页的放行：本次计时内这一类（或这个软件）不再问、不再盖。 */
    static void allowGuard(Context c, boolean contentMode, String category, String fgPkg) {
        if (contentMode) VerdictEngine.contentAllow(c, category);
        else FocusGuard.chooseAllow(c, fgPkg);
        // 申诉放行后本次计时内同一软件连盖屏与问询一并按包豁免
        // （issue #28，用户 2026-12-21 定 B2；集合在每次计时开始时清）
        AppBlock.addBlockExempt(c, fgPkg);
        AppBlock.clear(c);
    }

    /** 解释是否过短或明显不是一句话。 */
    public static boolean tooThin(String raw) {
        if (raw == null) return true;
        String t = raw.trim();
        if (t.length() < 4) return true;
        int letters = 0;
        boolean allSame = true;
        char first = 0;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (Character.isLetterOrDigit(ch) || ch >= 0x4E00) letters++;
            if (i == 0) first = ch;
            else if (ch != first) allSame = false;
        }
        return letters < 4 || allSame;
    }

    public static final class Box {
        final Dialog dialog;
        public final LinearLayout root;
        public final EditText input;
        public final TextView state;
        final LinearLayout card;
        final TextView talk;
        final CheckBox addToPrompt;
        final Button confirm;
        final Button send;
        public Button skip;
        private final List<String[]> history = new ArrayList<>();
        /** 第几轮：超时或收到回复后，上一轮迟到的回调作废。 */
        int turn;
        boolean busy;
        private String explanation = "";
        final Handler handler = new Handler(Looper.getMainLooper());

        Box(Context c) {
            root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            int side = Kit.dp(c, Kit.SIDE);
            root.setPadding(side, side, side, side);
            GradientDrawable panel = new GradientDrawable();
            panel.setColor(Kit.bg(c));
            panel.setCornerRadius(Kit.dp(c, 20));
            root.setBackground(panel);
            card = Kit.card(c);
            talk = Kit.body(c, "");
            talk.setPadding(0, Kit.dp(c, 12), 0, Kit.dp(c, 12));
            talk.setText(Strings.driftAi() + Strings.driftOpen());
            card.addView(talk);
            root.addView(card, full(c));
            addToPrompt = Kit.check(c, Strings.addToSystemPrompt());
            addToPrompt.setVisibility(View.GONE);
            root.addView(addToPrompt, full(c));
            confirm = Kit.primary(c, Strings.driftContinue(), null);
            confirm.setVisibility(View.GONE);
            root.addView(confirm, full(c));
            input = new EditText(c);
            input.setHint(Strings.driftHint());
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            input.setGravity(Gravity.TOP);
            input.setMaxLines(4);
            Kit.field(input);
            root.addView(input, full(c));
            send = Kit.secondary(c, Strings.pageChatSend(), null);
            root.addView(send, full(c));
            state = Kit.note(c, "");
            state.setPadding(0, Kit.dp(c, 8), 0, 0);
            root.addView(state);

            ScrollView scroll = new ScrollView(c);
            scroll.addView(root);
            dialog = new Dialog(c);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setContentView(scroll);
            dialog.setCanceledOnTouchOutside(false); // 点旁边不丢对话
        }

        boolean isShowing() { return dialog.isShowing(); }

        /** 页面销毁时收掉，不当作用户点了返回。 */
        void dismiss() {
            if (dialog.isShowing()) dialog.dismiss();
        }
    }

    private static LinearLayout.LayoutParams full(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Kit.dp(c, 10);
        return lp;
    }

    public static Box build(Host h) {
        Activity act = h.activity();
        final Box ui = new Box(act);
        ui.send.setOnClickListener(v -> submit(h, ui));
        ui.confirm.setOnClickListener(v -> {
            if (ui.addToPrompt.isChecked()) GuardRules.add(act, ui.explanation);
            // 说清楚了的这一段算正事，半小时巡查不再拿它算分神
            ActivityStream.markCurrentTempTask(act);
            ui.dismiss();
            allowNow(h);
        });
        ui.root.addView(Kit.secondary(act, Strings.driftBack(), v -> ui.dialog.cancel()), full(act));
        ui.dialog.setOnCancelListener(d -> h.onChatClosed());
        return ui;
    }

    /** 简单档的「这是误判」：点即放行；其余进聊天框。 */
    public static void onMisjudgeClicked(Host h, String difficulty, Box box) {
        if (box == null || ScreenGuardPrefs.DIFF_EASY.equals(difficulty)) {
            allowNow(h);
            return;
        }
        reveal(h, box);
    }

    /**
     * 弹出悬浮聊天框，输入框聚焦＋弹键盘（issue #28）；同时先做本地连通性
     * 预判——无网或近 10 分钟内 AI 刚失败过，直接出跳过钮（不发任何探测请求）。
     */
    static void reveal(Host h, Box box) {
        if (box.isShowing()) return;
        final Activity act = h.activity();
        if (act.isFinishing()) return;
        box.dialog.show();
        Window w = box.dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            // 键盘弹起时整个框跟着让位
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        box.input.post(() -> {
            box.input.requestFocus();
            try {
                InputMethodManager imm = (InputMethodManager)
                        act.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(box.input, InputMethodManager.SHOW_IMPLICIT);
            } catch (Exception ignored) { }
        });
        String reason = null;
        if (!hasValidatedNetwork(act)) reason = "无网";
        else if (recentAiFailed(act)) reason = "近期刚失败过";
        if (reason != null) {
            TimerState.logEvent(act, "误判申诉：AI 不可用（原因：" + reason + "），直接给出跳过");
            box.state.setText(Strings.aiUnavailableSkipNow());
            ensureSkipButton(h, box);
        }
    }

    private static void scrollTo(View v) {
        try {
            v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true);
        } catch (Exception ignored) { }
    }

    /** 当前网络是否可用（VALIDATED）；判不准时按可用处理，不误给跳过。 */
    static boolean hasValidatedNetwork(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            if (caps == null) return true;
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return true;
        }
    }

    // ---- AI 失败记忆（issue #28）：10 分钟内刚失败过，再申诉直出跳过钮 ----

    private static final String FAIL_PREF = "overturn_state";
    private static final long RECENT_FAIL_MS = 10 * 60_000L;
    /** AI 复核兜底超时（issue #28，用户 2026-12-21 定 B1：25 秒→8 秒）。 */
    static final long AI_TIMEOUT_MS = 8_000L;
    /** AI 不可用后跳过钮等待（同上：5 秒→2 秒）。 */
    static final int SKIP_WAIT_SEC = 2;

    static boolean recentAiFailed(Context c) {
        long at = c.getSharedPreferences(FAIL_PREF, Context.MODE_PRIVATE)
                .getLong("ai_fail_at", 0);
        return at > 0 && System.currentTimeMillis() - at < RECENT_FAIL_MS;
    }

    static void noteAiFailed(Context c) {
        c.getSharedPreferences(FAIL_PREF, Context.MODE_PRIVATE).edit()
                .putLong("ai_fail_at", System.currentTimeMillis()).apply();
    }

    static void clearAiFailed(Context c) {
        c.getSharedPreferences(FAIL_PREF, Context.MODE_PRIVATE).edit()
                .remove("ai_fail_at").apply();
    }

    /** 跳过钮：建一次、之后只控制可见性（放行动作与原口径一致）。 */
    static void ensureSkipButton(Host h, Box ui) {
        if (ui.skip == null) {
            Activity act = h.activity();
            ui.skip = Kit.secondary(act, Strings.skipAiUnavailable(), v -> {
                ui.dismiss();
                allowNow(h);
            });
            ui.root.addView(ui.skip, full(act));
        }
        ui.skip.setVisibility(View.VISIBLE);
    }

    static void submit(Host h, Box ui) {
        if (ui.busy) return;
        final Activity act = h.activity();
        final String said = ui.input.getText() == null
                ? "" : ui.input.getText().toString().trim();
        if (said.isEmpty()) return;
        // 第一句就敷衍的本地挡掉；接着聊时短回答（「是的」）照发
        if (ui.history.isEmpty() && tooThin(said)) {
            ui.state.setText(Strings.explainTooThin());
            return;
        }
        ui.busy = true;
        ui.explanation = ui.history.isEmpty() ? said : ui.explanation + "；" + said;
        ui.send.setEnabled(false);
        ui.confirm.setVisibility(View.GONE);
        ui.addToPrompt.setVisibility(View.GONE);
        ui.state.setText(Strings.pageChatThinking());
        append(ui, Strings.driftMe() + said);
        ui.input.setText("");

        String desc = "";
        String tid = TimerState.taskId(act);
        if (tid != null && !tid.isEmpty()) {
            TaskItem t = new TaskStore(act).byId(tid);
            if (t != null && t.description != null) desc = t.description.trim();
        }
        final int turn = ++ui.turn;
        final JSONArray msgs;
        try {
            msgs = PageAgent.messages(DriftTalk.systemPrompt(
                    TimerState.taskTitle(act), desc, h.situation()), ui.history, said);
        } catch (Exception e) {
            onAiUnavailable(h, ui, turn, said);
            return;
        }
        ui.handler.postDelayed(() -> onAiUnavailable(h, ui, turn, said), AI_TIMEOUT_MS);
        ChatClient.sendRouted(act, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) {
                if (!ui.busy || turn != ui.turn) return;
                DriftTalk.Reply r = DriftTalk.parse(fullText);
                if (r == null) {
                    onAiUnavailable(h, ui, turn, said);
                    return;
                }
                onReply(h, ui, said, r);
            }
            @Override public void onError(String friendlyMsg) {
                onAiUnavailable(h, ui, turn, said);
            }
        }, false);
    }

    private static void append(Box ui, String line) {
        CharSequence old = ui.talk.getText();
        ui.talk.setText(old + "\n\n" + line);
    }

    static void onReply(Host h, Box ui, String said, DriftTalk.Reply r) {
        ui.busy = false;
        ui.send.setEnabled(true);
        ui.history.add(new String[]{said, r.raw});
        clearAiFailed(h.activity()); // AI 刚成功过，失败记忆作废
        if (ui.skip != null) ui.skip.setVisibility(View.GONE); // 连得上了，就按它的判断来
        append(ui, Strings.driftAi() + r.say);
        ui.state.setText("");
        if (r.ok) {
            ui.addToPrompt.setVisibility(View.VISIBLE);
            ui.confirm.setVisibility(View.VISIBLE);
            try {
                InputMethodManager imm = (InputMethodManager)
                        h.activity().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(ui.root.getWindowToken(), 0);
            } catch (Exception ignored) { }
        }
        ui.root.post(() -> scrollTo(r.ok ? ui.confirm : ui.input));
    }

    /** 离线或通道出错：短倒计时后出现跳过，并注明 AI 不可用。不写入 system prompt。 */
    static void onAiUnavailable(Host h, Box ui, int turn, String said) {
        if (!ui.busy || turn != ui.turn) return;
        ui.busy = false;
        ui.send.setEnabled(true);
        ui.input.setText(said); // 话留在框里好重发
        // 失败落盘：10 分钟内再申诉直出跳过钮，不再让用户干等一轮（issue #28）
        noteAiFailed(h.activity());
        TimerState.logEvent(h.activity(), "误判申诉：AI 不可用（报错或超时），给出跳过");
        ui.state.setText(Strings.aiUnavailableWait(SKIP_WAIT_SEC));
        final int[] left = {SKIP_WAIT_SEC};
        final Runnable tick = new Runnable() {
            @Override public void run() {
                if (turn != ui.turn) return; // 又发了一轮
                left[0]--;
                if (left[0] > 0) {
                    ui.state.setText(Strings.aiUnavailableWait(left[0]));
                    ui.handler.postDelayed(this, 1000);
                    return;
                }
                ui.state.setText(Strings.aiUnavailableSkipHint());
                ensureSkipButton(h, ui);
            }
        };
        ui.handler.postDelayed(tick, 1000);
    }
}
