package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 心法积木「呼吸几秒」「倒数几秒才能继续」的那一层（4f，XINFA-BLOCKS 11.16）：盖一层倒数，到点自己收起。
 * 最长 60 秒（积木参数管）；通话中由调用方跳过。不抢焦点，返回键、桌面键照常能用，不把人困住。
 */
final class XinfaPauseOverlay {

    private static final String TAG = "XinfaPauseOverlay";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static View shown;

    private XinfaPauseOverlay() {}

    /** 任意线程：盖 sec 秒。没有悬浮窗权限返回 false。 */
    static boolean show(final Context c, final String text, final int sec) {
        if (!AlertHelper.canDrawOverlays(c)) return false;
        final Context app = c.getApplicationContext();
        MAIN.post(() -> attach(app, text, sec));
        return true;
    }

    private static void attach(final Context c, String text, int sec) {
        hide(c);
        final WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.rgb(240, 236, 226));
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(24);
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        t.setTextColor(Color.rgb(40, 34, 28));
        t.setGravity(Gravity.CENTER);
        root.addView(t);
        final TextView n = new TextView(c);
        n.setTextSize(48);
        n.setTextColor(Color.rgb(110, 100, 90));
        n.setGravity(Gravity.CENTER);
        root.addView(n);
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE);
        try {
            wm.addView(root, lp);
            shown = root;
        } catch (Exception e) {
            Log.w(TAG, "add failed", e);
            return;
        }
        final View mine = root;
        final long end = System.currentTimeMillis() + sec * 1000L;
        MAIN.post(new Runnable() {
            @Override public void run() {
                if (shown != mine) return;
                long left = end - System.currentTimeMillis();
                if (left <= 0) {
                    hide(c);
                    return;
                }
                n.setText(String.valueOf((left + 999) / 1000));
                MAIN.postDelayed(this, 250);
            }
        });
    }

    private static void hide(Context c) {
        if (shown == null) return;
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeView(shown);
        } catch (Exception e) {
            Log.w(TAG, "remove failed", e);
        }
        shown = null;
    }
}
