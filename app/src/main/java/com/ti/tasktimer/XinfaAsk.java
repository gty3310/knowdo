package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.Toast;

import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.SpecAsk;
import com.ti.tasktimer.engine.block.SpecReadback;
import com.ti.tasktimer.engine.block.SpecValidator;
import com.ti.tasktimer.engine.block.XinfaSpec;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 「跟 AI 说」（B6）：一句话 → AI 写 → 本机校验 → 另一个 AI 复查 → 给用户看回读 → 放进编辑器当草稿。
 * 这里从不保存、从不打开开关：保存和打开走编辑器和列表里原来那套（含试运行确认）。
 * 只把用户这句话和积木表发给 AI。
 */
final class XinfaAsk {

    private static final long TIMEOUT_MS = 60_000;
    private static final int NAME_MAX = 20;
    private static final int TRIES = 3;

    private final Activity a;
    private final String id = XinfaBlocks.newSpecId();
    private final Handler h = new Handler(Looper.getMainLooper());
    private AlertDialog wait;
    private boolean cancelled;
    private int writes;

    private XinfaAsk(Activity a) {
        this.a = a;
    }

    static void start(Activity a) {
        if (XinfaEditActivity.full(a)) return;
        final EditText in = new EditText(a);
        in.setHint(Strings.xinfaAskHint());
        in.setMinLines(3);
        new AlertDialog.Builder(a)
                .setTitle(Strings.xinfaAsk())
                .setView(in)
                .setNegativeButton(Strings.btnCancel(), null)
                .setPositiveButton(Strings.gateSend(), (d, w) -> {
                    String want = in.getText().toString().trim();
                    if (!want.isEmpty()) new XinfaAsk(a).write(want, new JSONArray(), null);
                })
                .show();
    }

    /** @param history 之前几轮（AI 写的和被指出的问题）；fallback 复查没通过但能用的上一版。 */
    private void write(final String want, final JSONArray history, final Draft fallback) {
        if (wait == null) {
            wait = new AlertDialog.Builder(a)
                    .setMessage(Strings.xinfaAskWriting())
                    .setNegativeButton(Strings.btnCancel(), (d, w) -> cancelled = true)
                    .setCancelable(false)
                    .show();
        }
        writes++;
        JSONArray msgs = new JSONArray();
        try {
            msgs.put(msg("system", SpecAsk.writerPrompt(BlockRegistry.standard())));
            msgs.put(msg("user", want));
            for (int i = 0; i < history.length(); i++) msgs.put(history.get(i));
        } catch (Exception ignored) {
            // 拼消息不会失败
        }
        send(msgs, reply -> {
            if (reply == null) {
                fail(Strings.xinfaAskOffline(), fallback);
                return;
            }
            XinfaSpec s = SpecAsk.fromReply(reply, id, Strings.xinfaNewName(), NAME_MAX);
            SpecValidator.Result r = s == null ? null : XinfaBlocks.check(s);
            if (r == null || !r.ok()) {
                String why = r == null ? "不是合格的 JSON" : r.issues.toString();
                again(want, history, reply, "这一版过不了校验：" + why + "。改好后只回完整的 JSON。", fallback);
                return;
            }
            review(want, history, reply, s);
        });
    }

    private void again(String want, JSONArray history, String reply, String note, Draft fallback) {
        if (writes >= TRIES) {
            fail(Strings.xinfaAskFailed(), fallback);
            return;
        }
        history.put(msg("assistant", reply));
        history.put(msg("user", note));
        write(want, history, fallback);
    }

    private void review(final String want, final JSONArray history, final String raw, final XinfaSpec s) {
        final String readback = new SpecReadback(BlockRegistry.standard(), Strings.en()).text(s);
        JSONArray msgs = new JSONArray();
        msgs.put(msg("system", SpecAsk.reviewerPrompt()));
        msgs.put(msg("user", "用户原话：" + want + "\n回读：" + readback + "\nJSON：" + s.toJson()));
        send(msgs, reply -> {
            Boolean ok = AiReply.ok(reply);
            String note = ok == null ? Strings.xinfaAskNoReview() : AiReply.reply(reply);
            Draft d = new Draft(s, readback, note, ok != null && ok);
            if (Boolean.FALSE.equals(ok) && writes < TRIES) {
                again(want, history, raw, "复查意见：" + note + "。照用户原话改好后只回完整的 JSON。", d);
                return;
            }
            show(d);
        });
    }

    private static final class Draft {
        final XinfaSpec spec;
        final String readback;
        final String note;
        final boolean passed;

        Draft(XinfaSpec spec, String readback, String note, boolean passed) {
            this.spec = spec;
            this.readback = readback;
            this.note = note;
            this.passed = passed;
        }
    }

    private void fail(String why, Draft fallback) {
        if (fallback != null) {
            show(fallback);
            return;
        }
        dismiss();
        Toast.makeText(a, why, Toast.LENGTH_LONG).show();
    }

    private void show(final Draft d) {
        dismiss();
        String note = d.note == null || d.note.isEmpty() ? "" : "\n\n"
                + (d.passed ? Strings.xinfaAskReview() : Strings.xinfaAskDoubt()) + d.note;
        new AlertDialog.Builder(a)
                .setTitle(d.spec.name())
                .setMessage(d.readback + note)
                .setNegativeButton(Strings.btnCancel(), null)
                .setPositiveButton(Strings.xinfaAskOpen(), (x, w) -> {
                    XinfaDrafts.put(a, id, d.spec.toJson(), 0);
                    XinfaEditActivity.open(a, id);
                })
                .show();
    }

    private void dismiss() {
        if (wait != null && wait.isShowing()) wait.dismiss();
        wait = null;
    }

    private interface Reply {
        void on(String text);
    }

    /** 回调在主线程，只回一次；null＝AI 不通。用户点了取消就不再回。 */
    private void send(JSONArray msgs, final Reply cb) {
        final boolean[] done = {false};
        final Runnable timeout = () -> {
            if (done[0]) return;
            done[0] = true;
            if (!cancelled && !a.isFinishing() && !a.isDestroyed()) cb.on(null);
        };
        h.postDelayed(timeout, TIMEOUT_MS);
        ChatClient.sendRouted(a, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) {
                end(fullText);
            }
            @Override public void onError(String friendlyMsg) {
                end(null);
            }
            private void end(String text) {
                if (done[0]) return;
                done[0] = true;
                h.removeCallbacks(timeout);
                if (!cancelled && !a.isFinishing() && !a.isDestroyed()) cb.on(text);
            }
        }, false, id);
    }

    private static JSONObject msg(String role, String content) {
        try {
            return new JSONObject().put("role", role).put("content", content);
        } catch (Exception e) {
            return new JSONObject();
        }
    }
}
