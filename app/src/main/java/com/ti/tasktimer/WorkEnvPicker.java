package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 新任务自动挑工作环境：还没填情景的任务，把标题、备注和各环境的名字、用途发给
 * AI 挑一个（也可以都不挑）。最近填过环境的任务当例子一起带上，所以用户改过的
 * 下次会跟着学。每台手机对一个任务只挑一次：挑过后用户删掉标签，不再自动加回。
 * 锁定中不挑。
 */
final class WorkEnvPicker {
    private static final String PREF = "work_env_pick";
    private static final String TAG = "WorkEnvPicker";
    private static final long SETTLE_MS = 5_000L;          // 刚建好先等一下，让用户自己填
    private static final long FRESH_MS = 48 * 3600_000L;   // 只补最近建的，旧任务不动
    private static final long RETRY_MS = 10 * 60_000L;
    private static final int EXAMPLES = 8;

    private static Handler main; // 用到才建：纯函数要能在单测里跑
    private static boolean busy;
    private static long failedAt;
    private static Runnable pending;

    private WorkEnvPicker() {}

    /** 任务清单一变就调（KnowDoApp 挂的监听）；连着改只跑最后一次。 */
    static void schedule(Context c) {
        final Context app = c.getApplicationContext();
        if (main == null) main = new Handler(Looper.getMainLooper());
        if (pending != null) main.removeCallbacks(pending);
        pending = () -> pickNext(app, null);
        main.postDelayed(pending, SETTLE_MS);
    }

    /** 开始计时时补挑：别处建的老任务也在这里补上。 */
    static void onStarted(Context c, TaskItem task) {
        if (task != null) pickNext(c.getApplicationContext(), task.id);
    }

    private static void pickNext(final Context app, final String startedId) {
        try {
            if (busy || System.currentTimeMillis() - failedAt < RETRY_MS) return;
            Set<String> names = WorkEnv.all(app).keySet();
            if (names.isEmpty() || GuardWhitelist.locked(app)) return;
            SharedPreferences p = app.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            Set<String> seen = p.getStringSet("seen", new HashSet<String>());
            TaskStore store = new TaskStore(app);
            TaskItem target = null;
            long now = System.currentTimeMillis();
            for (TaskItem t : store.tasks) {
                boolean wanted = startedId != null ? startedId.equals(t.id)
                        : now - t.createdAtMs < FRESH_MS;
                if (wanted && needsPick(t, seen)) {
                    target = t;
                    break;
                }
            }
            if (target == null) return;
            busy = true;
            ask(app, target, new ArrayList<>(names), store.tasks);
        } catch (Exception e) {
            busy = false;
            android.util.Log.w(TAG, "pick failed", e);
        }
    }

    /** 只勾了强制模式不算填了环境。 */
    private static boolean noEnv(TaskItem t) {
        for (String s : t.scenarios) if (!ForceMode.TAG.equals(s)) return false;
        return true;
    }

    static boolean needsPick(TaskItem t, Set<String> seen) {
        return t != null && t.id != null && !t.deleted && !t.isAi() && !"done".equals(t.status)
                && t.title != null && !t.title.trim().isEmpty()
                && noEnv(t) && !seen.contains(t.id);
    }

    private static void ask(final Context app, final TaskItem task, final List<String> names,
                            List<TaskItem> all) throws Exception {
        StringBuilder q = new StringBuilder("工作环境：\n");
        for (String n : names) {
            String use = WorkEnv.use(app, n);
            q.append("- ").append(n).append(use.isEmpty() ? "" : "：" + use).append('\n');
        }
        StringBuilder examples = new StringBuilder();
        int shown = 0;
        List<TaskItem> recent = new ArrayList<>(all);
        recent.sort((a, b) -> Long.compare(b.updatedAtMs, a.updatedAtMs));
        for (TaskItem t : recent) {
            if (shown >= EXAMPLES) break;
            if (t.deleted) continue;
            for (String s : t.scenarios) {
                if (!names.contains(s)) continue;
                examples.append("- ").append(SemanticJudge.minimize(t.title, 60))
                        .append(" → ").append(s).append('\n');
                shown++;
                break;
            }
        }
        if (shown > 0) q.append("用户最近的任务是这样分的：\n").append(examples);
        q.append("新任务：").append(SemanticJudge.minimize(task.title, 200));
        if (task.note != null && !task.note.trim().isEmpty()) {
            q.append("\n备注：").append(SemanticJudge.minimize(task.note, 200));
        }
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content",
                "你帮用户给任务挑工作环境，工作环境决定做这个任务时哪些软件可以直接用。"
                + "只能从给出的名字里挑最合适的一个；都不合适就回空字符串。"
                + "只回一行 JSON：{\"env\":\"名字\"}，不要别的字。"));
        msgs.put(new JSONObject().put("role", "user").put("content", q.toString()));
        final String id = task.id;
        ChatClient.sendRouted(app, msgs, new ChatClient.Callback() {
            @Override public void onModel(String modelId) { }
            @Override public void onDelta(String fullText) { }
            @Override public void onDone(String fullText) {
                busy = false;
                apply(app, id, answer(fullText, names));
            }
            @Override public void onError(String friendlyMsg) {
                busy = false;
                failedAt = System.currentTimeMillis();
                android.util.Log.w(TAG, "ai pick failed: " + friendlyMsg);
            }
        }, false);
    }

    private static final Pattern ENV = Pattern.compile("\"env\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    /** 从回复里取环境名；不在给出的名单里一律当没挑。 */
    static String answer(String text, List<String> names) {
        if (text == null) return null;
        Matcher m = ENV.matcher(text);
        if (!m.find()) return null;
        String s = m.group(1).replace("\\\"", "\"").replace("\\\\", "\\").trim();
        return names.contains(s) ? s : null;
    }

    private static void apply(Context app, String taskId, String env) {
        SharedPreferences p = app.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        Set<String> seen = new HashSet<>(p.getStringSet("seen", new HashSet<String>()));
        seen.add(taskId);
        p.edit().putStringSet("seen", seen).apply();
        if (env != null && !GuardWhitelist.locked(app)) {
            TaskStore store = new TaskStore(app);
            TaskItem t = store.byId(taskId);
            // 等回复的这会儿用户可能自己填了，以用户的为准
            if (t != null && noEnv(t)) {
                t.scenarios.add(env);
                t.touch();
                store.save();
                TimerState.logEvent(app, "工作环境：给「" + t.title + "」自动选了「" + env + "」");
                ForceMode.applyIfRunning(app, t);
            }
        }
        schedule(app); // 还有没挑的接着挑
    }
}
