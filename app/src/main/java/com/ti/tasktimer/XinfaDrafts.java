package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 编辑器里还没按「保存」的改动（XINFA-BLOCKS 11.14）：每改一下就存一份在本机，被系统杀掉再进来接着改。
 * 只有按「保存」才写进 specs；存好或放弃就删掉这一份。不上云。
 *
 * base＝打开时库里的 rev（新建的为 0），保存时拿它对一下库里有没有变。
 */
final class XinfaDrafts {

    private static final String PREF = "xinfa_drafts";

    static final class Draft {
        final String id;
        final String json;
        final int base;

        Draft(String id, String json, int base) {
            this.id = id;
            this.json = json;
            this.base = base;
        }
    }

    private XinfaDrafts() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static void put(Context c, String id, String json, int base) {
        try {
            sp(c).edit().putString(id, new JSONObject().put("json", json).put("base", base).toString()).apply();
        } catch (Exception e) {
            Log.w("XinfaDrafts", "put failed: " + id, e);
        }
    }

    /** 没有回 null；存的坏了就删掉并留日志。 */
    static Draft get(Context c, String id) {
        String v = sp(c).getString(id, null);
        if (v == null) return null;
        try {
            JSONObject o = new JSONObject(v);
            return new Draft(id, o.getString("json"), o.optInt("base", 0));
        } catch (Exception e) {
            Log.w("XinfaDrafts", "unreadable: " + id, e);
            clear(c, id);
            return null;
        }
    }

    static boolean has(Context c, String id) {
        return sp(c).contains(id);
    }

    static void clear(Context c, String id) {
        sp(c).edit().remove(id).apply();
    }

    /** 新建了还从没存过的（库里没有这个 id），先建的在前。列表上要看得见，不然被杀掉就找不回来了。 */
    static List<Draft> unsaved(Context c) {
        List<String> ids = new ArrayList<>(sp(c).getAll().keySet());
        Collections.sort(ids);
        List<Draft> out = new ArrayList<>();
        for (String id : ids) {
            if (!XinfaBlocks.isUserSpec(id) || XinfaBlocks.spec(c, id) != null) continue;
            Draft d = get(c, id);
            if (d != null) out.add(d);
        }
        return out;
    }
}
