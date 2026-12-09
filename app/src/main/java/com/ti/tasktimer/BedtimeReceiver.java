package com.ti.tasktimer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 心法「到点睡觉」的闹钟到点（22:30 问、睡觉点、早上解除）：转交 BedtimeLock 评估一次并排下一个。 */
public class BedtimeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && BedtimeLock.ACTION.equals(intent.getAction())) {
            BedtimeLock.onAlarm(context.getApplicationContext());
        }
    }
}
