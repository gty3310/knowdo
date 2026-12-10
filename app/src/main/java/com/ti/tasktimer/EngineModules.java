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
        try { BedtimeLock.attach(app, e); } catch (Throwable ignored) { }
    }
}
