package com.ti.tasktimer;

import android.content.Context;

import com.ti.tasktimer.engine.Engine;

/**
 * 接到新心法引擎上的模块清单（v3 第 2 步起）。每次新建引擎（包括进程被杀后被系统闹钟唤醒）都会调一次，
 * 让各模块重新登记界面、局面来源、重新排时。一个模块出错不影响其他模块。
 */
public final class EngineModules {

    private EngineModules() {}

    public static void install(Context app, Engine e) {
        // 感知层：知行自己、系统界面、输入法（弹键盘不算换软件）不改前台
        final String own = app.getPackageName();
        e.foreground().setIgnore(p -> p.equals(own) || "com.android.systemui".equals(p) || SysPkgs.isIme(app, p));
        try {
            BedtimeLock.attach(app, e);
        } catch (Throwable t) {
            android.util.Log.w("EngineModules", "bedtime attach failed", t);
            try {
                e.log("engine_error", null, BedtimeLock.XINFA_ID,
                        new org.json.JSONObject().put("where", "attach").put("error", String.valueOf(t)));
            } catch (Exception ignoredJson) {
                // JSON 拼不出来时上面的系统日志已留痕
            }
        }
        // 心法积木（XINFA-BLOCKS 第 2 步）：课前自勉、晚间收束、分神提醒新版（只记录）
        try {
            XinfaBlocks.attach(app, e);
        } catch (Throwable t) {
            android.util.Log.w("EngineModules", "xinfa blocks attach failed", t);
            try {
                e.log("engine_error", null, null,
                        new org.json.JSONObject().put("where", "xblocks_attach").put("error", String.valueOf(t)));
            } catch (Exception ignoredJson) {
                // JSON 拼不出来时上面的系统日志已留痕
            }
        }
    }
}
