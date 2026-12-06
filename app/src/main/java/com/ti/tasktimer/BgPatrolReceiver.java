package com.ti.tasktimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 后台分神巡查闹钟到点：转交 BgPatrol 巡查一轮（判定＋按需弹大窗＋排下一轮）。 */
public class BgPatrolReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && BgPatrol.ACTION.equals(intent.getAction())) {
            BgPatrol.onAlarmFired(context.getApplicationContext());
        }
    }
}
