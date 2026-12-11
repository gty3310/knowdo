package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 测试清单（测试者模式用）：每个版本要测的几条，由开发者写在云端 test_plans 表（按 versionCode，
 * 取「不高于本机版本的最新一份」，发包后发现漏写也能补，不用重新打包）。
 *
 * 测试者每条点 ✓ 或 ✗（✗ 带一句「发生了什么」），结果先存本机，登录了就同步到 test_results 表
 * （只本人可读写），开发者直接看。每条结果自动附诊断：版本、机型、系统版本，以及这条对应心法
 * 在引擎账本里最近 20 条记录（只是软件名和事件，没有屏幕内容）。
 *
 * 清单条目格式：{"id":"bed1","zh":"…","en":"…","xinfa":"bedtime"(可选),"action":"bedtime_soon"(可选)}
 */
public final class TestPlan {

    public static final String PASS = "pass";
    public static final String FAIL = "fail";

    private static final String PREF = "test_plan";
    private static final String TAG = "TestPlan";

    private TestPlan() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static int versionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** 当前清单所属的版本号；还没拉到回 0。 */
    public static int planVersion(Context c) {
        return prefs(c).getInt("plan_vc", 0);
    }

    public static JSONArray items(Context c) {
        try {
            return new JSONArray(prefs(c).getString("items", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static JSONObject results(Context c) {
        try {
            return new JSONObject(prefs(c).getString("results_" + planVersion(c), "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** 这一条的结果：pass / fail / null（还没测）。 */
    public static String status(Context c, String id) {
        JSONObject r = results(c).optJSONObject(id);
        return r == null ? null : r.optString("status", null);
    }

    public static String note(Context c, String id) {
        JSONObject r = results(c).optJSONObject(id);
        return r == null ? "" : r.optString("note", "");
    }

    public static int doneCount(Context c) {
        JSONArray it = items(c);
        int n = 0;
        for (int i = 0; i < it.length(); i++) {
            if (status(c, it.optJSONObject(i).optString("id")) != null) n++;
        }
        return n;
    }

    /** 从云端拉清单和自己已交的结果。回调在主线程，ok=false 表示没拉到（沿用本机缓存）。 */
    public static void refresh(Context c, final java.util.function.Consumer<Boolean> done) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok = false;
            try {
                int vc = versionCode(app);
                JSONArray arr = Supa.restGet(app, "test_plans?select=version_code,items&version_code=lte." + vc
                        + "&order=version_code.desc&limit=1");
                if (arr.length() > 0) {
                    JSONObject row = arr.getJSONObject(0);
                    int pvc = row.getInt("version_code");
                    JSONArray items = row.optJSONArray("items");
                    prefs(app).edit().putInt("plan_vc", pvc)
                            .putString("items", items == null ? "[]" : items.toString()).apply();
                    if (Supa.isLoggedIn(app)) {
                        JSONArray mine = Supa.restGet(app, "test_results?select=item_id,status,note&version_code=eq." + pvc);
                        JSONObject local = results(app);
                        for (int i = 0; i < mine.length(); i++) {
                            JSONObject m = mine.getJSONObject(i);
                            String id = m.getString("item_id");
                            if (!local.has(id)) {
                                local.put(id, new JSONObject().put("status", m.getString("status"))
                                        .put("note", m.isNull("note") ? "" : m.getString("note")));
                            }
                        }
                        prefs(app).edit().putString("results_" + pvc, local.toString()).apply();
                    }
                }
                ok = true;
            } catch (Exception e) {
                android.util.Log.w(TAG, "refresh failed", e);
            }
            final boolean r = ok;
            if (done != null) main.post(() -> done.accept(r));
        }).start();
    }

    /** 记一条结果：先存本机，再在后台交到云端（带诊断）。 */
    public static void mark(Context c, JSONObject item, String status, String note) {
        final Context app = c.getApplicationContext();
        final String id = item.optString("id");
        final int pvc = planVersion(app);
        try {
            JSONObject local = results(app);
            local.put(id, new JSONObject().put("status", status).put("note", note == null ? "" : note));
            prefs(app).edit().putString("results_" + pvc, local.toString()).apply();
        } catch (Exception e) {
            android.util.Log.w(TAG, "save local failed", e);
        }
        final String xinfa = item.optString("xinfa", "");
        new Thread(() -> {
            try {
                if (!Supa.isLoggedIn(app)) return;
                JSONObject row = new JSONObject();
                row.put("user_id", Supa.userId(app));
                row.put("version_code", pvc);
                row.put("item_id", id);
                row.put("status", status);
                row.put("note", note == null ? "" : note);
                row.put("diag", diag(app, xinfa));
                row.put("updated_at", new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX",
                        java.util.Locale.US).format(new java.util.Date()));
                Supa.restUpsertOne(app, "test_results", "user_id,version_code,item_id", row);
            } catch (Exception e) {
                android.util.Log.w(TAG, "upload result failed", e);
            }
        }).start();
    }

    private static JSONObject diag(Context c, String xinfa) throws Exception {
        JSONObject d = new JSONObject();
        d.put("version", versionName(c) + " (" + versionCode(c) + ")");
        d.put("device", Build.MANUFACTURER + " " + Build.MODEL);
        d.put("sdk", Build.VERSION.SDK_INT);
        if (!xinfa.isEmpty()) {
            JSONArray rows = new JSONArray();
            try {
                for (String r : com.ti.tasktimer.engine.Engine.get(c).ledger().recent(xinfa, 20)) rows.put(r);
            } catch (Exception e) {
                rows.put("ledger read failed: " + e);
            }
            d.put("ledger", rows);
        }
        return d;
    }
}
