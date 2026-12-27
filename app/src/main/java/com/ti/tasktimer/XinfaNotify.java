package com.ti.tasktimer;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * 心法积木「发一条通知」（phone.notify）。走习惯提醒那条通知渠道，点开回到心法页。
 * 没有通知权限时系统不显示：这里照常发、由账本记 block_result，卡片上看得到没生效（权限第一次用到才申请）。
 */
final class XinfaNotify {

    private static final int BASE_ID = 4100;

    private XinfaNotify() {}

    static void post(Context c, String xinfaId, String text) {
        AlertHelper.createChannels(c);
        Intent open = new Intent(c, XinfaActivity.class).putExtra(XinfaActivity.EXTRA_ITEM, xinfaId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, BASE_ID + (xinfaId.hashCode() & 0xff), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Xinfa.Item it = Xinfa.byId(xinfaId);
        String title = it == null ? Strings.xinfaTitle() : (Strings.en() ? it.nameEn : it.nameZh);
        Notification n = new Notification.Builder(c, AlertHelper.CHANNEL_HABIT)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(BASE_ID + (xinfaId.hashCode() & 0xff), n);
    }
}
