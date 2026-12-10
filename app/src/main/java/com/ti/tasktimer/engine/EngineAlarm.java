package com.ti.tasktimer.engine;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * 引擎唯一的系统闹钟（设计第 5 节）：只订在心跳时间表最早的那个点；没有待办就取消。
 * 到点由 Receiver 唤醒心跳。Manifest 注册 .engine.EngineAlarm$Receiver（exported=false）。
 */
public final class EngineAlarm {

    public static final String ACTION = "com.ti.tasktimer.ENGINE_WAKE";
    private static final int REQ = 7401;

    private EngineAlarm() {}

    static void set(Context c, long atMs, Heartbeat.ErrorSink errors) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = pending(c);
            if (atMs < 0) {
                am.cancel(pi);
                return;
            }
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi);
            } catch (SecurityException se) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi);
            }
        } catch (Exception e) {
            // 进程内泵＋无障碍事件仍会兜底，但进程死后就醒不来：留痕
            android.util.Log.w("XinfaEngine", "engine alarm set failed at " + atMs, e);
            if (errors != null) errors.onError("engine_alarm", e);
        }
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, Receiver.class).setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(c, REQ, i, flags);
    }

    public static final class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && ACTION.equals(intent.getAction())) {
                Engine.get(context).wake();
            }
        }
    }
}
