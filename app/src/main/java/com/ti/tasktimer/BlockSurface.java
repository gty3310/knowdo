package com.ti.tasktimer;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import com.ti.tasktimer.engine.Arbiter;
import com.ti.tasktimer.engine.XIntent;

import java.util.Map;

import org.json.JSONObject;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 心法积木共用的弹窗界面（设计 4.4、11.5）：仲裁层放行后在这里出窗。
 *
 * - 亮屏、没锁、有悬浮权限、悬浮窗开着、知行自己的页面不在前台：走 99% 大窗壳（BigOverlay，
 *   KEY_XINFA / PRI_XINFA＝15，与巡查提醒同级），条件与 requestIdle 一致
 * - 其余情况（锁屏或熄屏、没悬浮权限、悬浮窗关着、自己的页面在前台）：发全屏通知拉起
 *   XinfaCardActivity，显示同样的内容。不能只等解锁：上课前手机多半锁着（11.5 复查后改）
 * - 被更高优先级的窗盖掉不等于用户关掉：内容对象按意图 id 留着，写了一半的字、聊到第几轮都在
 * - 出窗都切到主线程；仲裁层的回调在心跳线程上
 */
public final class BlockSurface implements Arbiter.Surface {

    private static final int NOTIF_ID = 4200;
    private static volatile BlockSurface instance;

    /** 意图 id → 内容对象（保住输入和聊天轮次）。卡片收掉后（XinfaBlocks.CARDS 里没了）一并清。 */
    private static final Map<String, XinfaCardContent> CONTENTS = new ConcurrentHashMap<>();

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());

    private BlockSurface(Context app) {
        this.app = app.getApplicationContext();
    }

    static BlockSurface get(Context c) {
        BlockSurface s = instance;
        if (s == null) {
            synchronized (BlockSurface.class) {
                s = instance;
                if (s == null) instance = s = new BlockSurface(c);
            }
        }
        return s;
    }

    /** 某个意图的内容对象；卡片已经收掉回 null。 */
    static XinfaCardContent content(String intentId) {
        if (XinfaTry.isTry(intentId)) {
            // 「试一下」的卡（11.10）：不在 CARDS 里，不经仲裁
            JSONObject t = XinfaTry.CARDS.get(intentId);
            if (t == null) {
                CONTENTS.remove(intentId);
                return null;
            }
            XinfaCardContent c = CONTENTS.get(intentId);
            if (c == null) {
                c = new XinfaCardContent(intentId, t);
                CONTENTS.put(intentId, c);
            }
            return c;
        }
        if (intentId == null || !XinfaBlocks.CARDS.containsKey(intentId)) {
            if (intentId != null) CONTENTS.remove(intentId);
            return null;
        }
        XinfaCardContent c = CONTENTS.get(intentId);
        if (c == null) {
            c = new XinfaCardContent(intentId, XinfaBlocks.CARDS.get(intentId));
            CONTENTS.put(intentId, c);
        }
        return c;
    }

    static void forget(String intentId) {
        if (intentId != null) CONTENTS.remove(intentId);
    }

    @Override
    public void show(final XIntent x) {
        main.post(() -> {
            XinfaCardContent content = content(x.id);
            if (content == null) return;
            // 打给我：来电页（能回桌面、能挂断），不用划不掉的大窗
            if (content.isCall()) {
                XinfaTry.closeAll();
                if (screenUsable() && (AlertHelper.canDrawOverlays(app) || KnowDoApp.ownActivityVisible())) {
                    try {
                        app.startActivity(new Intent(app, XinfaCallActivity.class)
                                .putExtra(XinfaCardActivity.EXTRA_INTENT, x.id)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        return;
                    } catch (Exception e) {
                        CrashReporter.crumb("xinfa_call_fail:" + e.getClass().getSimpleName());
                    }
                }
                fallback(x.id, XinfaCallActivity.class);
                return;
            }
            // 半屏聊天：用只占下半屏的页面。打电话中、锁着屏、没悬浮权限时走下面原来的路
            if (content.isHalf() && screenUsable() && AlertHelper.canDrawOverlays(app)
                    && !com.ti.tasktimer.engine.Engine.inCall(app) && !KnowDoApp.ownActivityVisible()) {
                XinfaTry.closeAll();
                try {
                    app.startActivity(new Intent(app, XinfaHalfActivity.class)
                            .putExtra(XinfaCardActivity.EXTRA_INTENT, x.id)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (Exception e) {
                    CrashReporter.crumb("xinfa_half_fail:" + e.getClass().getSimpleName());
                }
            }
            // 正式的弹窗优先，试的先作废（11.10）
            if (FloatingWindow.enabled(app) && AlertHelper.canDrawOverlays(app) && screenUsable()
                    && !KnowDoApp.ownActivityVisible()) {
                XinfaTry.closeAll();
                BigOverlay.requestXinfa(app, content);
            } else {
                XinfaTry.dropCards();
                // 直接拉起页面时，试卡那一页经 onNewIntent 换成正式的卡；走通知时先把试卡页关掉
                if (!fallback(x.id, XinfaCardActivity.class)) XinfaCardActivity.finishTrial();
            }
        });
    }

    @Override
    public void hide(final XIntent x) {
        main.post(() -> {
            BigOverlay.dismissXinfa(app, x.id);
            XinfaCardActivity.finishFor(x.id);
            XinfaCallActivity.finishFor(x.id);
            if (!XinfaBlocks.CARDS.containsKey(x.id)) {
                CONTENTS.remove(x.id);
                cancelNotification();
            }
        });
    }

    @Override
    public void merge(XIntent showing, XIntent extra) {
        // 同一张卡再交一次＝内容刷新；积木卡内容在 CARDS 里，下次建视图时自然是新的
    }

    /** 亮屏且没锁（与 BigOverlay.screenUsable 同口径）。 */
    private boolean screenUsable() {
        android.os.PowerManager pm = (android.os.PowerManager) app.getSystemService(Context.POWER_SERVICE);
        android.app.KeyguardManager kg = (android.app.KeyguardManager) app.getSystemService(Context.KEYGUARD_SERVICE);
        return pm != null && pm.isInteractive() && !(kg != null && kg.isKeyguardLocked());
    }

    /**
     * 悬浮窗用不了：全屏通知拉起降级页（亮屏时直接弹，锁屏时在锁屏上）。
     * @return true＝直接拉起了页面（不是发通知）
     */
    private boolean fallback(String intentId, Class<?> page) {
        try {
            AlertHelper.createChannels(app);
            Intent i = new Intent(app, page)
                    .putExtra(XinfaCardActivity.EXTRA_INTENT, intentId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            android.app.Activity top = KnowDoApp.currentActivity();
            if (top != null && screenUsable()) {
                // 知行自己的页面在前台、亮屏：全屏通知这时通常只在顶部冒一条，直接拉起那一页。
                // 前台那页正在关（比如刚关掉的试卡）时用 app context 启动，别退回发通知
                try {
                    if (top.isFinishing()) app.startActivity(i);
                    else top.startActivity(i);
                    return true;
                } catch (Exception e) {
                    CrashReporter.crumb("xinfa_direct_fail:" + e.getClass().getSimpleName());
                }
            }
            PendingIntent pi = PendingIntent.getActivity(app, NOTIF_ID, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            XinfaCardContent c = content(intentId);
            String title = c == null ? Strings.xinfaTitle() : c.title();
            // 走用户的熄屏设置（默认熄屏不出声），和 AlertHelper 其它提醒同一套频道
            Notification n = new Notification.Builder(app, AlertHelper.alertsChannel(app, false))
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(title)
                    .setContentText(Strings.xinfaCardTapToOpen())
                    .setPriority(Notification.PRIORITY_MAX)
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .setFullScreenIntent(pi, true)
                    .build();
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, n);
        } catch (Exception e) {
            CrashReporter.crumb("xinfa_fallback_fail:" + e.getClass().getSimpleName());
        }
        return false;
    }

    private void cancelNotification() {
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_ID);
    }
}
