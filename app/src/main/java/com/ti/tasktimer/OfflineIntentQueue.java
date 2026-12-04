package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 离线留言队列（v2.21.0）：没网时本地意图管线听不懂/没把握的话，
 * 先存这里（按聊天场分开），联网后由聊天室模块把原话补送云端续聊，
 * 不让用户的话丢掉（全软件本地先行口径）。只存本机 prefs，不上云同步
 * ——它本身就是待发队列，发出即删。
 */
public final class OfflineIntentQueue {
    private static final String PREFS = "offline_intent_queue";
    private static final String KEY = "items";
    private static final int MAX = 50;

    public static final class Item {
        public String sessionKey;
        public String text;
        public long at;
    }

    private OfflineIntentQueue() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized void enqueue(Context c, String sessionKey, String text) {
        List<Item> all = load(c);
        Item it = new Item();
        it.sessionKey = sessionKey;
        it.text = text;
        it.at = System.currentTimeMillis();
        all.add(it);
        while (all.size() > MAX) all.remove(0);
        save(c, all);
    }

    /** 取某场的待发留言（不删，发送成功后调 remove）。 */
    public static synchronized List<Item> peek(Context c, String sessionKey) {
        List<Item> out = new ArrayList<>();
        for (Item it : load(c)) {
            if (it.sessionKey != null && it.sessionKey.equals(sessionKey)) out.add(it);
        }
        return out;
    }

    public static synchronized void remove(Context c, Item item) {
        List<Item> all = load(c);
        for (int i = 0; i < all.size(); i++) {
            Item it = all.get(i);
            if (it.at == item.at && it.text.equals(item.text)
                    && String.valueOf(it.sessionKey).equals(String.valueOf(item.sessionKey))) {
                all.remove(i);
                break;
            }
        }
        save(c, all);
    }

    public static synchronized int size(Context c) {
        return load(c).size();
    }

    private static List<Item> load(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.sessionKey = o.optString("k", "");
                it.text = o.optString("t", "");
                it.at = o.optLong("at", 0);
                out.add(it);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static void save(Context c, List<Item> all) {
        try {
            JSONArray arr = new JSONArray();
            for (Item it : all) {
                JSONObject o = new JSONObject();
                o.put("k", it.sessionKey);
                o.put("t", it.text);
                o.put("at", it.at);
                arr.put(o);
            }
            prefs(c).edit().putString(KEY, arr.toString()).apply();
        } catch (Exception ignored) { }
    }
}
