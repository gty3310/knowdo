package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 锁定中想松开约束（关心法、把软件改成放行）时的一道门：先跟 AI 说理由。
 *
 * - AI 认可 → 放行。
 * - AI 不认可：严格档 → 不放行；宽松档 → 可以坚持（「我还是要」），坚持记账本。
 * - 断网 / AI 不应答 / 25 秒没结果 → 退回「写理由＋等 30 秒」。
 *
 * 每次结果都记引擎账本 gate_pass / gate_denied / gate_override / gate_offline（带理由与 AI 回话）。
 * 理由只发给 AI 判这一次，不另存别处。
 */
public final class XinfaGate {

    public interface Pass { void on(String reason, String how); }

    private static final long AI_TIMEOUT_MS = 25_000;
    private static final int WAIT_S = 30;

    private XinfaGate() {}

    /**
     * @param xinfaId 哪条心法（取正文给 AI 看、记账本用）
     * @param title   对话框标题（如「现在关掉到点睡觉？」）
     * @param action  要做的事，一句话，给 AI 看（如「锁定中关掉到点睡觉」）
     */
    public static void ask(final Activity a, final String xinfaId, String title, final String action, final Pass pass) {
        ask(a, xinfaId, title, action, Strings.bedtimeEscapeHint(), Strings.bedtimeEscapeCancel(), pass);
    }

    /** 同上，理由框提示和「算了」按钮的字由入口给（改数字的入口不该写「为什么现在要关」）。 */
    public static void ask(final Activity a, final String xinfaId, String title, final String action,
                           String hint, final String cancel, final Pass pass) {
        final EditText reason = new EditText(a);
        reason.setHint(hint);
        reason.setMinLines(2);
        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(XinfaPrefs.isStrict(a) ? Strings.gateMsgStrict() : Strings.gateMsgLenient())
                .setView(reason)
                .setNegativeButton(cancel, null)
                .setPositiveButton(Strings.gateSend(), null)
                .create();
        d.setOnShowListener(x -> {
            final Button ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
            ok.setOnClickListener(v -> {
                final String r = reason.getText().toString().trim();
                if (r.isEmpty()) {
                    Toast.makeText(a, Strings.bedtimeEscapeNeedReason(), Toast.LENGTH_SHORT).show();
                    return;
                }
                ok.setEnabled(false);
                reason.setEnabled(false);
                ok.setText(Strings.gateThinking());
                judge(a, xinfaId, action, r, (verdict, reply) -> {
                    if (!d.isShowing()) return;
                    d.dismiss();
                    if (verdict == null) offline(a, xinfaId, r, cancel, pass);
                    else if (verdict) {
                        log(a, "gate_pass", xinfaId, r, reply);
                        pass.on(r, "ai");
                    } else denied(a, xinfaId, r, reply, pass);
                });
            });
        });
        d.show();
    }

    private static void denied(final Activity a, final String xinfaId, final String r, final String reply, final Pass pass) {
        String msg = (reply == null || reply.isEmpty()) ? Strings.gateDeniedDefault() : reply;
        if (XinfaPrefs.isStrict(a)) {
            log(a, "gate_denied", xinfaId, r, reply);
            new AlertDialog.Builder(a)
                    .setTitle(Strings.gateDeniedTitle())
                    .setMessage(msg + "\n\n" + Strings.gateStrictNote())
                    .setPositiveButton(Strings.gateOk(), null)
                    .show();
            return;
        }
        new AlertDialog.Builder(a)
                .setTitle(Strings.gateDeniedTitle())
                .setMessage(msg)
                .setNegativeButton(Strings.gateGiveUp(), (dd, w) -> log(a, "gate_denied", xinfaId, r, reply))
                .setPositiveButton(Strings.gateInsist(), (dd, w) -> {
                    log(a, "gate_override", xinfaId, r, reply);
                    pass.on(r, "override");
                })
                .show();
    }

    /** AI 不通：写好的理由沿用，等 30 秒再确认。 */
    private static void offline(final Activity a, final String xinfaId, final String r, String cancel,
                                final Pass pass) {
        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle(Strings.gateOfflineTitle())
                .setMessage(Strings.gateOfflineMsg())
                .setNegativeButton(cancel, null)
                .setPositiveButton(Strings.bedtimeEscapeWait(WAIT_S), null)
                .create();
        d.setOnShowListener(x -> {
            final Button ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
            ok.setEnabled(false);
            final Handler h = new Handler(Looper.getMainLooper());
            final int[] left = {WAIT_S};
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!d.isShowing()) return;
                    left[0]--;
                    if (left[0] > 0) {
                        ok.setText(Strings.bedtimeEscapeWait(left[0]));
                        h.postDelayed(this, 1000);
                    } else {
                        ok.setText(Strings.gateOk());
                        ok.setEnabled(true);
                    }
                }
            }, 1000);
            ok.setOnClickListener(v -> {
                log(a, "gate_offline", xinfaId, r, null);
                d.dismiss();
                pass.on(r, "offline");
            });
        });
        d.show();
    }

    interface Verdict { void on(Boolean ok, String reply); }

    /** 问 AI 认不认这个理由。回调在主线程，只回一次；null＝AI 不通。 */
    private static void judge(Activity a, String xinfaId, String action, String reason, final Verdict cb) {
        final boolean[] done = {false};
        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(() -> {
            if (!done[0]) { done[0] = true; cb.on(null, null); }
        }, AI_TIMEOUT_MS);
        // 用户自建的心法 Xinfa.byId 认不出，要从 specs 取正文，不能给 AI 一段空的（11.13）
        String body = Xinfa.bodyOf(a, xinfaId);
        JSONArray msgs = new JSONArray();
        try {
            msgs.put(new JSONObject().put("role", "system").put("content",
                    "用户事先给自己立了一条约束（心法），现在约束生效中，他想松开它。你替他事先的自己把关："
                    + "真有正当需要（急事、安全、工作上必须、身体不适等）就认可；只是想玩、想看、找借口就不认可。"
                    + "说话温和、简短，像朋友提醒。只回一行 JSON：{\"ok\":true或false,\"reply\":\"一两句话\"}。\n"
                    + "心法正文：" + body + "\n要做的事：" + action));
            msgs.put(new JSONObject().put("role", "user").put("content", "我的理由：" + reason));
        } catch (Exception ignored) { }
        ChatClient.sendRouted(a, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) {
                if (done[0]) return;
                done[0] = true;
                Boolean ok = AiReply.ok(fullText);
                cb.on(ok, ok == null ? null : AiReply.reply(fullText));
            }
            @Override public void onError(String friendlyMsg) {
                if (done[0]) return;
                done[0] = true;
                cb.on(null, null);
            }
        }, false, xinfaId);
    }

    private static void log(Activity a, String type, String xinfaId, String reason, String reply) {
        try {
            JSONObject d = new JSONObject();
            d.put("reason", reason);
            if (reply != null) d.put("reply", reply);
            d.put("mode", XinfaPrefs.strictness(a));
            com.ti.tasktimer.engine.Engine.get(a).log(type, null, xinfaId, d);
        } catch (Exception e) {
            android.util.Log.w("XinfaGate", "ledger log failed: " + type, e);
        }
    }
}
