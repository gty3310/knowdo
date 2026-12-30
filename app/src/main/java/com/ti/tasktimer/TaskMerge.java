package com.ti.tasktimer;

import org.json.JSONObject;

/**
 * 同一个任务两台手机都改过时，逐项合（纯函数，可单测）：一台改名字、另一台改时间，
 * 两个都留下；改到同一项的，改得晚的那台为准。打卡日期按增删合，不会互相盖掉。
 */
final class TaskMerge {

    private TaskMerge() {}

    /** 只有两边都改过才需要合；否则回 null，照原来整行「新者胜」。 */
    static JSONObject fields(JSONObject base, JSONObject local, JSONObject remote) {
        if (base == null || local == null || remote == null) return null;
        JSONObject b = content(base), l = content(local), r = content(remote);
        if (SettingsMerge.same(l, b) || SettingsMerge.same(r, b) || SettingsMerge.same(l, r)) return null;
        long lt = local.optLong("updatedAtMs", 0), rt = remote.optLong("updatedAtMs", 0);
        boolean localLater = lt >= rt;
        JSONObject out = Merge3.merge(b, localLater ? l : r, localLater ? r : l, null);
        // 比两边都新一点，这次同步就会把合好的推上去
        SettingsMerge.put(out, "updatedAtMs", Math.max(lt, rt) + 1);
        return out;
    }

    private static JSONObject content(JSONObject o) {
        try {
            JSONObject c = new JSONObject(o.toString());
            c.remove("updatedAtMs");
            c.remove("updatedAt");
            return c;
        } catch (Exception e) {
            return o;
        }
    }
}
