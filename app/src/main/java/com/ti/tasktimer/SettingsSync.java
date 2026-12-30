package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 设置跟账号走（2026-12-30）：换手机、重装、几台一起用，设置都一样。
 *
 * 云端放在现成的 user_state.update_prefs 列里的 synced 键下（不改表、不多拉一列）：
 * {"wifi_only":…, "diag_mode":…, "synced": {"设置名": {"v":值, "at":毫秒}}}。
 * 合并规则见 {@link SettingsMerge}，清单见 {@link SettingsCatalog}。
 *
 * 有些设置原来有自己的列（空档催促、立志、习惯口径……），那些列照旧写（云端和别处在读），
 * 但两台手机之间以这里的改动时间为准：本类先于各列合并执行，把新值落到本机，
 * 各列再按本机值回写，就不会两台各守各的、来回覆盖。
 */
final class SettingsSync {

    static final String COLUMN = "update_prefs";
    static final String KEY = "synced";

    private static final String TAG = "SettingsSync";
    private static final String PREF = "settings_sync";
    private static final long KICK_DELAY_MS = 2500L;

    /** 不是单个开关、要整份读写的设置。 */
    private abstract static class Special {
        /** 本机现值；没设置过回 null。 */
        abstract Object get(Context c);
        /** 落到本机；现在落不了回 false，下次同步再试。 */
        abstract boolean set(Context c, Object v);
    }

    private static final Map<String, Special> SPECIALS = new LinkedHashMap<>();
    /** 专用项背后的偏好存储：改了就记时间。 */
    private static final Map<String, String> SPECIAL_STORES = new LinkedHashMap<>();

    static {
        SPECIALS.put("idle_nag", new Special() {
            Object get(Context c) { return IdleNag.hasLocal(c) ? IdleNag.toCloudJson(c) : null; }
            boolean set(Context c, Object v) {
                if (!(v instanceof JSONObject)) return false;
                IdleNag.adoptCloud(c, (JSONObject) v);
                IdleAlarm.reevaluate(c);
                EndNag.reevaluate(c);
                return true;
            }
        });
        SPECIALS.put("prompt_repop", new Special() {
            Object get(Context c) { return PromptRepop.hasLocal(c) ? PromptRepop.toCloudJson(c) : null; }
            boolean set(Context c, Object v) {
                if (!(v instanceof JSONObject)) return false;
                PromptRepop.adoptCloud(c, (JSONObject) v);
                return true;
            }
        });
        SPECIALS.put("habit_display", new Special() {
            Object get(Context c) { return HabitDisplay.hasLocal(c) ? HabitDisplay.toCloudJson(c) : null; }
            boolean set(Context c, Object v) {
                if (!(v instanceof JSONObject)) return false;
                HabitDisplay.adoptCloud(c, (JSONObject) v);
                return true;
            }
        });
        SPECIALS.put("accountability", new Special() {
            Object get(Context c) { return Accountability.hasLocal(c) ? Accountability.toCloudJson(c) : null; }
            boolean set(Context c, Object v) {
                if (!(v instanceof JSONObject)) return false;
                Accountability.adoptCloud(c, (JSONObject) v);
                return true;
            }
        });
        SPECIALS.put("day_avail", new Special() {
            Object get(Context c) { return DayAvail.hasLocal(c) ? DayAvail.toCloudJson(c) : null; }
            boolean set(Context c, Object v) {
                if (!(v instanceof JSONObject)) return false;
                DayAvail.adoptCloud(c, (JSONObject) v);
                return true;
            }
        });
        SPECIALS.put("aspiration", new Special() {
            Object get(Context c) { return Aspiration.hasLocal(c) ? Aspiration.get(c) : null; }
            boolean set(Context c, Object v) {
                Aspiration.setLocal(c, v instanceof String ? (String) v : "");
                return true;
            }
        });
        SPECIALS.put("wifi_only", new Special() {
            Object get(Context c) { return UpdatePrefs.hasLocal(c) ? UpdatePrefs.wifiOnly(c) : null; }
            boolean set(Context c, Object v) {
                if (!(v instanceof Boolean)) return false;
                JSONObject o = new JSONObject();
                SettingsMerge.put(o, "wifi_only", v);
                UpdatePrefs.adoptCloud(c, o);
                return true;
            }
        });
        // 晨间页开关和每天从几点算：在习惯数据里，整份合并是本机优先，改动传不到另一台
        SPECIALS.put("morning", new Special() {
            Object get(Context c) {
                return HabitData.hasLocal(c) ? HabitData.load(c).optJSONObject("morning") : null;
            }
            boolean set(Context c, Object v) {
                // 本机还没有习惯数据时等整份采用，别先写一个空壳进去
                if (!(v instanceof JSONObject) || !HabitData.hasLocal(c)) return false;
                JSONObject root = HabitData.load(c);
                SettingsMerge.put(root, "morning", v);
                HabitData.saveQuiet(c, root);
                return true;
            }
        });
        // 睡眠目标：同上，在健康数据里
        SPECIALS.put("sleep_goals", new Special() {
            Object get(Context c) {
                return HealthStore.hasLocal(c) ? HealthStore.load(c).optJSONObject("settings") : null;
            }
            boolean set(Context c, Object v) {
                if (!(v instanceof JSONObject) || !HealthStore.hasLocal(c)) return false;
                JSONObject root = HealthStore.load(c);
                SettingsMerge.put(root, "settings", v);
                HealthStore.saveQuiet(c, root);
                return true;
            }
        });
        for (String s : new String[]{"idle_nag", "prompt_repop", "habit_display", "accountability",
                "day_avail", "aspiration"}) {
            SPECIAL_STORES.put(s, s);
        }
        SPECIAL_STORES.put("update_prefs", "wifi_only");
    }

    private static final List<SharedPreferences.OnSharedPreferenceChangeListener> WATCHERS = new ArrayList<>();
    private static Handler main;
    private static Context app;

    private SettingsSync() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ---------------- 记改动时间 ----------------

    /** 进程启动时挂上：设置一改就记下时间，并很快同步一次。 */
    static synchronized void watch(Context context) {
        if (!WATCHERS.isEmpty()) return;
        app = context.getApplicationContext();
        main = new Handler(Looper.getMainLooper());
        Map<String, Boolean> stores = new LinkedHashMap<>();
        for (Object[] p : SettingsCatalog.PREFS) stores.put((String) p[0], true);
        for (String s : SPECIAL_STORES.keySet()) stores.put(s, true);
        stores.remove(XinfaUsage.PREF); // 每调一次 AI 就改一次，不为它单独同步
        for (final String store : stores.keySet()) {
            SharedPreferences.OnSharedPreferenceChangeListener l = (prefs, key) -> {
                if (key == null) return;
                if (SettingsCatalog.isSynced(store, key)) noteChange(store + "/" + key);
                else if (SPECIAL_STORES.containsKey(store)) noteChange(SPECIAL_STORES.get(store));
            };
            app.getSharedPreferences(store, Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(l);
            WATCHERS.add(l); // 系统只弱引用监听器，这里得拿着
        }
    }

    private static final Runnable KICK = () -> GuardRules.kickSync(app);

    private static void noteChange(String id) {
        try {
            JSONObject base = json(sp(app).getString("base_" + Supa.userId(app), null));
            JSONObject b = base.optJSONObject(id);
            Object cur = get(app, id);
            // 和上次同步的一样：是同步自己落下来的，不是用户改的
            if (b != null && SettingsMerge.same(cur, SettingsMerge.value(b))) return;
            JSONObject changed = json(sp(app).getString("changed", null));
            changed.put(id, System.currentTimeMillis());
            sp(app).edit().putString("changed", changed.toString()).apply();
            main.removeCallbacks(KICK);
            main.postDelayed(KICK, KICK_DELAY_MS);
        } catch (Exception e) {
            android.util.Log.w(TAG, "note change failed: " + id, e);
        }
    }

    // ---------------- 同步 ----------------

    /**
     * 用云端这一列对一遍本机：新的落下来。
     *
     * @param column 云端 update_prefs 的现值；还没有这一行传 null
     * @return 云端要回写的 synced；不用写回 null
     */
    static synchronized JSONObject merge(Context c, String uid, JSONObject column) {
        JSONObject remote = column == null ? null : column.optJSONObject(KEY);
        SharedPreferences p = sp(c);
        JSONObject base = json(p.getString("base_" + uid, null));
        JSONObject changed = json(p.getString("changed", null));
        SettingsMerge.Plan plan = SettingsMerge.plan(current(c), base, remote, changed,
                SettingsSync::known, System.currentTimeMillis());
        for (SettingsMerge.Change ch : plan.apply) {
            try {
                if (!set(c, ch.id, ch.value)) continue;
                SettingsMerge.put(plan.base, ch.id,
                        SettingsMerge.entry(get(c, ch.id), ch.entry.optLong("at", 0)));
            } catch (Exception e) {
                android.util.Log.w(TAG, "apply failed: " + ch.id, e);
            }
        }
        for (java.util.Iterator<String> it = plan.base.keys(); it.hasNext(); ) changed.remove(it.next());
        p.edit().putString("base_" + uid, plan.base.toString())
                .putString("changed", changed.toString()).apply();
        return plan.upload ? plan.cloud : null;
    }

    static synchronized void forget(Context c, String uid) {
        sp(c).edit().remove("base_" + uid).remove("changed").apply();
    }

    /** 把要回写的 synced 并进这次的 upsert：保留本轮已经改过的别的键。 */
    static void putInto(JSONObject write, JSONObject column, JSONObject synced) {
        try {
            JSONObject out = write.optJSONObject(COLUMN);
            if (out == null) out = column == null ? new JSONObject() : new JSONObject(column.toString());
            out.put(KEY, synced);
            write.put(COLUMN, out);
        } catch (Exception e) {
            android.util.Log.w(TAG, "build write failed", e);
        }
    }

    private static JSONObject json(String s) {
        try {
            return s == null ? new JSONObject() : new JSONObject(s);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    // ---------------- 读写单项 ----------------

    private static JSONObject current(Context c) {
        JSONObject out = new JSONObject();
        for (Object[] p : SettingsCatalog.PREFS) {
            String store = (String) p[0];
            for (String key : c.getSharedPreferences(store, Context.MODE_PRIVATE).getAll().keySet()) {
                if (!SettingsCatalog.matches((String) p[1], key)) continue;
                Object v = get(c, store + "/" + key);
                if (v != null) SettingsMerge.put(out, store + "/" + key, v);
            }
        }
        for (String id : SPECIALS.keySet()) {
            Object v = get(c, id);
            if (v != null) SettingsMerge.put(out, id, v);
        }
        return out;
    }

    static boolean known(String id) {
        if (SPECIALS.containsKey(id)) return true;
        int i = id.indexOf('/');
        return i > 0 && SettingsCatalog.isSynced(id.substring(0, i), id.substring(i + 1));
    }

    private static Object get(Context c, String id) {
        Special s = SPECIALS.get(id);
        if (s != null) return s.get(c);
        int i = id.indexOf('/');
        Object v = c.getSharedPreferences(id.substring(0, i), Context.MODE_PRIVATE)
                .getAll().get(id.substring(i + 1));
        return v instanceof Boolean || v instanceof Integer || v instanceof String ? v : null;
    }

    private static char typeOf(String store, String key) {
        for (Object[] p : SettingsCatalog.PREFS) {
            if (p[0].equals(store) && SettingsCatalog.matches((String) p[1], key)) return (Character) p[2];
        }
        return 0;
    }

    private static boolean set(Context c, String id, Object v) {
        Special s = SPECIALS.get(id);
        if (s != null) return s.set(c, v);
        int i = id.indexOf('/');
        String store = id.substring(0, i);
        String key = id.substring(i + 1);
        SharedPreferences.Editor e = c.getSharedPreferences(store, Context.MODE_PRIVATE).edit();
        char type = typeOf(store, key);
        if (v == null) e.remove(key);
        else if (type == SettingsCatalog.BOOL && v instanceof Boolean) e.putBoolean(key, (Boolean) v);
        else if (type == SettingsCatalog.INT && v instanceof Number) e.putInt(key, ((Number) v).intValue());
        else if (type == SettingsCatalog.TEXT && v instanceof String) e.putString(key, (String) v);
        else return false;

        // 守卫开关要先有识别模型，和设置页同一道门：没下好就先不开，下好后下次同步自动开
        if (id.equals("screenguard/enabled") && Boolean.TRUE.equals(v)
                && !ModelManager.isReady(c, ModelManager.ID_NUDENET)) return false;
        // 到点睡觉锁着时心法页本来就不让改；别的手机改的也等解锁后再落，不能隔空解锁
        if (heldWhileSleeping(id) && BedtimeLock.lockedNow(c)) return false;
        e.apply();
        effects(c.getApplicationContext(), id, v);
        return true;
    }

    static boolean heldWhileSleeping(String id) {
        return id.equals("xinfa_prefs/lock_bedtime") || id.equals("xinfa_prefs/trigger_bedtime")
                || id.equals("xinfa_prefs/body_bedtime");
    }

    /** 有些开关光改值不够，得让正在跑的东西知道。 */
    private static void effects(final Context c, String id, final Object v) {
        final boolean on = Boolean.TRUE.equals(v);
        Runnable r = null;
        if (id.equals("ui/float_enabled")) {
            r = () -> FloatingWindow.setEnabled(c, v == null || on);
        } else if (id.equals("idle_guard/enabled")) {
            r = () -> IdleGuard.setEnabled(c, v == null || on);
        } else if (id.equals("screenguard/enabled")) {
            r = () -> {
                if (!on) KnowDoAccessibilityService.onTimerStopped(c);
                else if (TimerState.isRunning(c)) KnowDoAccessibilityService.onTimerStarted(c);
            };
        }
        if (r == null) return;
        final Runnable run = r;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                run.run();
            } catch (Exception e) {
                android.util.Log.w(TAG, "effect failed: " + id, e);
            }
        });
    }
}
