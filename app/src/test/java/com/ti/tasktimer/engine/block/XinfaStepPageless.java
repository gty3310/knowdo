package com.ti.tasktimer.engine.block;

import org.json.JSONException;
import org.json.JSONObject;

/** 单测里给条件填一个说得通的值（和编辑器 XinfaStepPage.defaultWhen 同样的选法）。 */
final class XinfaStepPageless {

    private XinfaStepPageless() {}

    static JSONObject defaultWhen(SpecScope.Ref r) throws JSONException {
        JSONObject w = new JSONObject().put("ref", r.key()).put("op", "==");
        switch (r.output.type) {
            case BOOL: return w.put("value", true);
            case NUMBER: return "choice".equals(r.output.name) ? w.put("value", 1) : w.put("op", ">=").put("value", 1);
            case TIME: return w.put("op", ">=").put("value", "22:00");
            case TEXT:
            default: return w.put("value", "");
        }
    }
}
