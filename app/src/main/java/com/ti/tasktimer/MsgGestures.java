package com.ti.tasktimer;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Selection;
import android.text.Spannable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 聊天消息的手势（本版新增，用户 2026-11-29 定死口径，ChatPanel 与
 * TodayPlanActivity 的 AI 面板共用）：
 *
 * - 轻点一条消息 → 消息上方弹一个小浮层，只有一个「复制」钮，点它把这条
 *   消息的**落盘原文**整条复制到剪贴板（不是渲染后的可见文本——AI 回复
 *   复制到的是带 Markdown 标记的原文）。浮层点别处即收，不盖输入框
 *   （锚在被点消息的上方，消息区本身就在输入框之上）。
 * - 长按一条消息 → 这条消息进入文字选择状态：先整条选中、亮出系统选择
 *   手柄，用户可拖动手柄改成任意一段，再用系统浮动工具栏复制。选择状态
 *   只挂在这条消息的 TextView 上，消息列表一重画（renderAll）就复位。
 *
 * 冲突处理：手势只挂在消息正文 TextView 上，提案卡、活卡片与「重新生成」
 * 钮都是独立 View、不在正文的触摸区里，互不误触；长按返回 true 吃掉事件，
 * 不会再触发轻点的复制浮层；链接点击走 URLSpan（LinkMovementMethod），
 * 点在链接外仍落到轻点手势上。
 */
public final class MsgGestures {

    private MsgGestures() { }

    /** 给一条消息的正文 View 挂上轻点/长按手势；originalText 是落盘原文。 */
    public static void attach(final Context ctx, final TextView tv, final String originalText) {
        if (tv == null || originalText == null) return;
        tv.setOnClickListener(v -> showCopyPopup(ctx, tv, originalText));
        tv.setOnLongClickListener(v -> {
            enterSelection(tv);
            return true;
        });
    }

    /** 长按：把这条消息切成可选状态并整条选中，系统手柄随之出现供拖选。 */
    private static void enterSelection(TextView tv) {
        try {
            tv.setTextIsSelectable(true);
            tv.requestFocus();
            CharSequence t = tv.getText();
            if (t instanceof Spannable) {
                Selection.setSelection((Spannable) t, 0, t.length());
            }
        } catch (Exception ignored) { }
    }

    private static void showCopyPopup(final Context ctx, View anchor, final String text) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4));
        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setCornerRadius(dp(ctx, 12));
        boxBg.setColor(Ui.surface(ctx));
        boxBg.setStroke(1, Ui.line(ctx));
        box.setBackground(boxBg);

        TextView btn = new TextView(ctx);
        btn.setText(Strings.chatCopy());
        btn.setTextSize(14);
        btn.setGravity(Gravity.CENTER);
        btn.setTextColor(Ui.text(ctx));
        btn.setPadding(dp(ctx, 18), dp(ctx, 7), dp(ctx, 18), dp(ctx, 7));
        box.addView(btn);

        final PopupWindow pw = new PopupWindow(box,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setOutsideTouchable(true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        btn.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager)
                        ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("knowdo", text));
                    Toast.makeText(ctx, Strings.chatCopied(), Toast.LENGTH_SHORT).show();
                }
            } catch (Exception ignored) { }
            pw.dismiss();
        });

        box.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int x = Math.max(0, anchor.getWidth() / 2 - box.getMeasuredWidth() / 2);
        int y = -(anchor.getHeight() + box.getMeasuredHeight() + dp(ctx, 4));
        try {
            pw.showAsDropDown(anchor, x, y);
        } catch (Exception ignored) { }
    }

    private static int dp(Context ctx, int v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }
}
