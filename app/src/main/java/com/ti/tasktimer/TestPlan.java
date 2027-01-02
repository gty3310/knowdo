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
 * 更早的版本可以在面板里往下翻：版本号分页列出，点开哪版才拉哪版。
 *
 * 测试者每条点 ✓、✗ 或「跳过」（✗ 带一句「发生了什么」），结果先存本机，登录了就同步到 test_results 表
 * （只本人可读写），开发者直接看。每条结果自动附诊断：版本、机型、系统版本，以及这条对应心法
 * 在引擎账本里最近 20 条记录（只是软件名和事件，没有屏幕内容）。
 *
 * 清单条目格式：{"id":"bed1","zh":"…","en":"…","xinfa":"bedtime"(可选),"action":"bedtime_soon"(可选)}
 */
public final class TestPlan {

    public static final String PASS = "pass";
    public static final String FAIL = "fail";
    /** 不够重要，这次先不测。云端 status 约束放行 skip 之前，这一项只存本机。 */
    public static final String SKIP = "skip";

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

    private static JSONObject results(Context c, int vc) {
        try {
            return new JSONObject(prefs(c).getString("results_" + vc, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** 这一条的结果：pass / fail / skip / null（还没测）。 */
    public static String status(Context c, int vc, String id) {
        JSONObject r = results(c, vc).optJSONObject(id);
        return r == null ? null : r.optString("status", null);
    }

    public static String note(Context c, int vc, String id) {
        JSONObject r = results(c, vc).optJSONObject(id);
        return r == null ? "" : r.optString("note", "");
    }

    public static int doneCount(Context c, int vc, JSONArray items) {
        int n = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it != null && status(c, vc, it.optString("id")) != null) n++;
        }
        return n;
    }

    /** 云端交过的结果并进本机记录；本机已有的条目以本机为准。 */
    static void mergeCloud(JSONObject local, JSONArray mine) throws org.json.JSONException {
        for (int i = 0; i < mine.length(); i++) {
            JSONObject m = mine.getJSONObject(i);
            String id = m.getString("item_id");
            if (!local.has(id)) {
                local.put(id, new JSONObject().put("status", m.getString("status"))
                        .put("note", m.isNull("note") ? "" : m.getString("note")));
            }
        }
    }

    private static JSONArray cloudResults(Context c, int vc) throws Exception {
        if (!Supa.isLoggedIn(c)) return new JSONArray();
        return Supa.restGet(c, "test_results?select=item_id,status,note&version_code=eq." + vc);
    }

    private static void saveMerged(Context c, int vc, JSONArray mine) throws org.json.JSONException {
        JSONObject local = results(c, vc);
        mergeCloud(local, mine);
        prefs(c).edit().putString("results_" + vc, local.toString()).apply();
    }

    // ---- 以前版本：只列版本号，点开哪版才拉哪版 ----

    public static final int VERSIONS_PAGE = 5;

    /** 清单里还没带版本名的老几版（versionCode 176 起），名字照 CHANGELOG。 */
    private static final String[] OLD_NAMES = {"2.24.0", "2.24.1", "2.25.0", "2.26.0", "2.27.0",
            "2.28.0", "2.29.0", "2.30.0", "2.31.0", "2.31.1", "2.32.0"};
    private static final int OLD_FIRST = 176;

    /** 版本怎么称呼：清单自带的名字优先，其次老版本对照表，都没有就写版本号。 */
    static String label(String ver, int vc) {
        if (ver != null && !ver.isEmpty() && !"null".equals(ver)) return ver;
        int i = vc - OLD_FIRST;
        return i >= 0 && i < OLD_NAMES.length ? OLD_NAMES[i] : "#" + vc;
    }

    public static final class Version {
        public final int code;
        public final String name;
        Version(int code, String name) { this.code = code; this.name = name; }
    }

    /** 拉比 below 更早的一页版本（只要版本号和名字）。回调在主线程；page=null 表示没拉到。 */
    public static void loadVersions(Context c, int below,
            final java.util.function.BiConsumer<java.util.List<Version>, Boolean> done) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            java.util.List<Version> page = null;
            boolean more = false;
            try {
                // 名字取第一条清单项里的 ver（items->0->>ver），不把整份清单拉下来
                JSONArray arr = Supa.restGet(app, "test_plans?select=version_code,ver:items-%3E0-%3E%3Ever"
                        + "&version_code=lt." + below + "&order=version_code.desc&limit=" + (VERSIONS_PAGE + 1));
                page = new java.util.ArrayList<>();
                for (int i = 0; i < Math.min(arr.length(), VERSIONS_PAGE); i++) {
                    JSONObject row = arr.getJSONObject(i);
                    int vc = row.getInt("version_code");
                    page.add(new Version(vc, label(row.isNull("ver") ? null : row.optString("ver"), vc)));
                }
                more = arr.length() > VERSIONS_PAGE;
            } catch (Exception e) {
                android.util.Log.w(TAG, "load versions failed", e);
                page = null;
            }
            final java.util.List<Version> r = page;
            final boolean m = more;
            main.post(() -> done.accept(r, m));
        }).start();
    }

    /** 拉某一版的清单和自己交过的结果。回调在主线程；null 表示没拉到。 */
    public static void loadItems(Context c, int vc, final java.util.function.Consumer<JSONArray> done) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            JSONArray items = null;
            JSONArray mine = new JSONArray();
            try {
                JSONArray arr = Supa.restGet(app, "test_plans?select=items&version_code=eq." + vc);
                JSONArray got = arr.length() > 0 ? arr.getJSONObject(0).optJSONArray("items") : null;
                mine = cloudResults(app, vc);
                items = got == null ? new JSONArray() : got;
            } catch (Exception e) {
                android.util.Log.w(TAG, "load items failed", e);
            }
            final JSONArray r = items;
            final JSONArray res = mine;
            main.post(() -> {
                try {
                    saveMerged(app, vc, res); // 和 mark 一样在主线程写，免得互相盖掉
                } catch (Exception e) {
                    android.util.Log.w(TAG, "merge results failed", e);
                }
                done.accept(r);
            });
        }).start();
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
                    saveMerged(app, pvc, cloudResults(app, pvc));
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
    public static void mark(Context c, int vc, JSONObject item, String status, String note) {
        final Context app = c.getApplicationContext();
        final String id = item.optString("id");
        final int pvc = vc;
        try {
            JSONObject local = results(app, pvc);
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
