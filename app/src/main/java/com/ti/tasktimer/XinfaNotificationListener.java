package com.ti.tasktimer;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * 心法积木的通知监听（B7，设计 6.4）：默认关。内容只交给内存里的心法积木，不落盘、不记账本、不上云；
 * 没有心法在等的软件当场丢掉。
 */
public class XinfaNotificationListener extends NotificationListenerService {

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || getPackageName().equals(sbn.getPackageName()) || sbn.isOngoing()) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        Bundle b = n.extras;
        if (b == null) return;
        CharSequence title = b.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = b.getCharSequence(Notification.EXTRA_TEXT);
        XinfaBlocks.onNotification(AppLister.labelOf(this, sbn.getPackageName()),
                cut(title, 60), cut(text, 200));
    }

    private static String cut(CharSequence s, int max) {
        if (s == null) return "";
        String v = s.toString();
        return v.length() > max ? v.substring(0, max) : v;
    }
}
