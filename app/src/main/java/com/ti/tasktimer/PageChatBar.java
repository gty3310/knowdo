package com.ti.tasktimer;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/**
 * 页面底部那一条 AI 聊天框。哪一页要用，就给它一个 {@link PageAgent.Page}，放在页面最下面。
 * 说过的话只在这一页开着时记着，不存盘。
 */
final class PageChatBar extends LinearLayout {

    private final Activity act;
    private final PageAgent.Page page;
    private final TextView out;
    private final ScrollView outScroll;
    private final LinearLayout buttons;
    private final EditText input;
    private final Button send;
    private final List<String[]> history = new ArrayList<>();
    private boolean busy;

    PageChatBar(Activity act, PageAgent.Page page) {
        super(act);
        this.act = act;
        this.page = page;
        setOrientation(VERTICAL);
        out = Kit.body(act, "");
        out.setPadding(0, Kit.dp(act, 10), 0, Kit.dp(act, 10));
        // 结果多了自己滚，不把上面的页面顶没
        outScroll = new ScrollView(act) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(Kit.dp(getContext(), 150),
                        MeasureSpec.AT_MOST));
            }
        };
        LinearLayout card = Kit.card(act);
        card.addView(out);
        outScroll.addView(card);
        outScroll.setVisibility(GONE);
        addView(outScroll);

        buttons = new LinearLayout(act);
        buttons.setOrientation(HORIZONTAL);
        buttons.setPadding(0, Kit.dp(act, 8), 0, 0);
        addView(buttons);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Kit.dp(act, 8), 0, 0);
        input = new EditText(act);
        input.setHint(Strings.pageChatHint());
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v, id, e) -> {
            if (id != EditorInfo.IME_ACTION_SEND) return false;
            submit();
            return true;
        });
        Kit.field(input);
        row.addView(input, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        send = Kit.secondary(act, Strings.pageChatSend(), v -> submit());
        LayoutParams at = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        at.leftMargin = Kit.dp(act, 10);
        row.addView(send, at);
        addView(row);
    }

    private boolean gone() {
        return act.isFinishing() || act.isDestroyed();
    }

    private void setBusy(boolean b) {
        busy = b;
        send.setEnabled(!b);
        send.setAlpha(b ? 0.4f : 1f);
    }

    private void show(String text) {
        out.setText(text);
        outScroll.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void submit() {
        final String said = input.getText().toString().trim();
        if (said.isEmpty() || busy) return;
        setBusy(true);
        buttons.removeAllViews();
        show(said + "\n" + Strings.pageChatThinking());
        final List<PageAgent.Action> actions = page.actions();
        new Thread(() -> {
            JSONArray messages = null;
            try {
                messages = PageAgent.messages(
                        PageAgent.systemPrompt(page.title(), page.state(), actions), history, said);
            } catch (Exception e) {
                android.util.Log.w("PageChatBar", "build prompt failed", e);
            }
            final JSONArray built = messages;
            act.runOnUiThread(() -> ask(said, built, actions));
        }).start();
    }

    private void ask(final String said, JSONArray messages, final List<PageAgent.Action> actions) {
        if (gone()) return;
        if (messages == null) {
            fail(said, Strings.pageChatFailed());
            return;
        }
        ChatClient.sendRouted(act, messages, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) {
                if (gone()) return;
                PageAgent.Plan plan = PageAgent.parse(fullText, actions);
                if (plan == null) {
                    fail(said, Strings.pageChatNotUnderstood());
                    return;
                }
                input.setText("");
                if (!plan.calls.isEmpty()) show(said + "\n" + Strings.pageChatWorking());
                PageAgent.run(plan.calls, result -> finish(said, plan.say, result));
            }
            @Override public void onError(String friendlyMsg) {
                if (!gone()) fail(said, friendlyMsg);
            }
        }, false);
    }

    /** 没做成：说清楚，话留在框里好重发。 */
    private void fail(String said, String why) {
        setBusy(false);
        show(said + "\n" + why);
    }

    private void finish(String said, String say, final PageAgent.Result result) {
        if (gone()) return;
        setBusy(false);
        StringBuilder sb = new StringBuilder();
        for (String line : result.lines) sb.append(line).append('\n');
        sb.append(say);
        String text = sb.toString().trim();
        if (text.isEmpty() && result.waiting.isEmpty()) text = Strings.pageChatNotUnderstood();
        show(text);
        history.add(new String[]{said, text});
        showUndo(result.undos);
        for (final PageAgent.Call call : result.waiting) {
            addButton(call.action.confirm, v -> {
                v.setVisibility(GONE);
                PageAgent.perform(call, (line, undo) -> {
                    if (gone()) return;
                    show(line);
                    if (undo != null) {
                        result.undos.add(undo);
                        showUndo(result.undos);
                    }
                });
            });
        }
    }

    private void showUndo(final List<PageAgent.Undo> undos) {
        View old = buttons.findViewWithTag("undo");
        if (old != null) buttons.removeView(old);
        if (undos.isEmpty()) return;
        addButton(Strings.pageChatUndo(), v -> {
            buttons.removeAllViews();
            show(PageAgent.undo(undos) ? Strings.pageChatUndone() : Strings.pageChatUndoPartly());
        }).setTag("undo");
    }

    private Button addButton(String label, OnClickListener click) {
        Button b = Kit.secondary(act, label, click);
        LayoutParams at = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        at.rightMargin = Kit.dp(act, 10);
        buttons.addView(b, at);
        return b;
    }
}
