package com.ti.tasktimer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 任务 Agent 通道（docs/STRUCTURED-OUTPUT-RESEARCH.zh.md 落地第 3 步的 App 侧）：
 * App → Supabase Edge Function task-agent → OpenRouter（strict tool calling）。
 *
 * - 只在路由判成「要动任务」时调用（ChatPanel.looksLikeTaskWork）；非流式、一次回一个结果。
 * - 既有任务只下发临时序号 ref（1、2、3…），真实 taskId 只留在本机的 {@link Refs} 里，
 *   模型拿不到真实 id，也就编造不出来；回来的 ref 再由 {@link Refs#idOf} 映射回去。
 * - 任何失败（函数没部署、网络、校验两次不过 fail-closed）一律回 onFallback，
 *   由调用方退回老的 chat-proxy 流式通道，用户体验不比原来差。函数没部署（404）时
 *   本进程 10 分钟内不再尝试，免得每句话都多等一跳。
 * 回调全部切回主线程。
 */
public final class TaskAgentClient {

    public interface Callback {
        /** 模型出了提案（proposal 已带 ref，调用方用 Refs 映射成 taskId 再校验）。 */
        void onProposal(String modelId, String reply, JSONObject proposal);
        /** 要改/删的任务找不到或指代不清（action=ask_clarify）：reply 是给用户的一句反问，不出卡。 */
        void onClarify(String modelId, String reply);
        /** 模型判定这句不是任务操作（action=none）：调用方改走普通聊天。 */
        void onNotTask(String modelId);
        /** 通道不可用或 fail-closed：调用方退回老通道。why 只用于留痕。 */
        void onFallback(String why);
    }

    /** ref ↔ 真实 taskId 的本机映射；序号从 1 起。 */
    public static final class Refs {
        private final List<String> ids = new ArrayList<>();
        int add(String id) { ids.add(id); return ids.size(); }
        /** 序号对应的真实 id；越界返回 null。 */
        public String idOf(int ref) {
            return ref >= 1 && ref <= ids.size() ? ids.get(ref - 1) : null;
        }
        public int refOf(String id) {
            int i = ids.indexOf(id);
            return i < 0 ? -1 : i + 1;
        }
    }

    private static final long UNAVAILABLE_BACKOFF_MS = 10 * 60 * 1000L;
    private static volatile long unavailableUntil = 0;

    private TaskAgentClient() { }

    /** 当前是否值得一试（没部署被记下的 10 分钟内返回 false）。 */
    public static boolean available() {
        return System.currentTimeMillis() >= unavailableUntil;
    }

    /**
     * 组装任务清单：当前在聊的任务（若有）排第一，其余按 store 的可见排序取前若干件。
     * 返回的 JSONArray 只含 ref/标题/少量属性，不含真实 id。
     */
    public static JSONArray buildTaskList(TaskStore store, String currentTaskId, Refs refs, int max) {
        JSONArray arr = new JSONArray();
        try {
            if (currentTaskId != null) {
                TaskItem cur = store.byId(currentTaskId);
                if (cur != null && !cur.deleted) arr.put(taskJson(cur, refs.add(cur.id)));
            }
            for (TaskItem t : store.visibleSorted()) {
                if (arr.length() >= max) break;
                if (t.id.equals(currentTaskId)) continue;
                arr.put(taskJson(t, refs.add(t.id)));
            }
        } catch (Exception ignored) { }
        return arr;
    }

    private static JSONObject taskJson(TaskItem t, int ref) throws Exception {
        JSONObject o = new JSONObject();
        o.put("ref", ref);
        o.put("title", t.title == null ? "" : t.title);
        o.put("done", t.isDoneToday());
        if (t.deadline != null) o.put("deadline", t.deadline);
        o.put("durationMinutes", t.durationMinutes);
        if (t.priority != null) o.put("priority", t.priority);
        if (t.repeat != null) o.put("repeat", t.repeat);
        return o;
    }

    /** 发起一次任务 Agent 调用（自带后台线程）。 */
    public static void propose(Context ctx, JSONObject request, Callback cb) {
        final Handler main = new Handler(Looper.getMainLooper());
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            HttpURLConnection con = null;
            try {
                con = (HttpURLConnection) new URL(Supa.BASE + "/functions/v1/task-agent").openConnection();
                con.setRequestMethod("POST");
                con.setConnectTimeout(8_000);
                con.setReadTimeout(70_000); // 两条模型线×各重试一次的上限
                con.setRequestProperty("Content-Type", "application/json");
                con.setRequestProperty("apikey", SupaSecrets.PUBLISHABLE_KEY);
                String at = null;
                try { at = Supa.accessToken(app); } catch (Exception ignored) { }
                con.setRequestProperty("Authorization", "Bearer "
                        + (at != null ? at : SupaSecrets.PUBLISHABLE_KEY));
                con.setDoOutput(true);
                OutputStream out = con.getOutputStream();
                out.write(request.toString().getBytes(StandardCharsets.UTF_8));
                out.close();

                int status = con.getResponseCode();
                if (status == 404) {
                    unavailableUntil = System.currentTimeMillis() + UNAVAILABLE_BACKOFF_MS;
                    post(main, () -> cb.onFallback("not_deployed"));
                    return;
                }
                InputStream in = status >= 400 ? con.getErrorStream() : con.getInputStream();
                String text = in == null ? "" : Supa.readAll(in);
                JSONObject res;
                try { res = new JSONObject(text); } catch (Exception e) {
                    post(main, () -> cb.onFallback("http_" + status));
                    return;
                }
                if (!res.optBoolean("ok", false)) {
                    String why = res.optString("reason", "http_" + status);
                    post(main, () -> cb.onFallback(why));
                    return;
                }
                final String model = res.optString("model", "");
                final String action = res.optString("action", "none");
                final String reply = res.optString("reply", "");
                final JSONObject proposal = res.optJSONObject("proposal");
                if ("ask_clarify".equals(action) && !reply.trim().isEmpty()) {
                    post(main, () -> cb.onClarify(model, reply));
                } else if ("none".equals(action) || proposal == null) {
                    post(main, () -> cb.onNotTask(model));
                } else {
                    post(main, () -> cb.onProposal(model, reply, proposal));
                }
            } catch (Exception e) {
                final String why = "io:" + e.getClass().getSimpleName();
                post(main, () -> cb.onFallback(why));
            } finally {
                if (con != null) con.disconnect();
            }
        }).start();
    }

    private static void post(Handler main, Runnable r) { main.post(r); }
}
