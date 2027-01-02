package com.ti.tasktimer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;

/**
 * 任务编辑页「不需要监测分神」旁边的齿轮长按后弹出的小窗（NoGuardXinfa）：列出用到屏幕监测的
 * 心法，打开的那几条在免监测任务里照常跑。素笺风格：白卡片、圆角、一张卡一列开关、一个按钮。
 * 开关一拨就存（账号设置，跟着同步），「好」只是关窗。
 */
final class NoGuardXinfaSheet {

    private NoGuardXinfaSheet() {}

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** 卡片底色：浅色模式纯白（素笺），深色模式用面板色。 */
    private static int card(Context c) {
        return Ui.dark(c) ? Ui.surface(c) : Color.WHITE;
    }

    static void show(Activity act, Runnable onClose) {
        final Context ctx = act;
        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 22), dp(ctx, 20), dp(ctx, 22), dp(ctx, 16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(card(ctx));
        bg.setCornerRadius(dp(ctx, 18));
        box.setBackground(bg);

        TextView title = new TextView(ctx);
        title.setText(Strings.noGuardXinfaTitle());
        title.setTextSize(18);
        title.setTextColor(Ui.text(ctx));
        box.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText(Strings.noGuardXinfaSub());
        sub.setTextSize(13);
        sub.setTextColor(Ui.sub(ctx));
        sub.setPadding(0, dp(ctx, 6), 0, dp(ctx, 12));
        box.addView(sub);

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        List<NoGuardXinfa.Entry> entries;
        try {
            entries = NoGuardXinfa.entries(ctx);
        } catch (Exception e) {
            android.util.Log.w("NoGuardXinfaSheet", "entries failed", e);
            entries = new java.util.ArrayList<>();
        }
        if (entries.isEmpty()) {
            TextView none = new TextView(ctx);
            none.setText(Strings.noGuardXinfaNone());
            none.setTextSize(15);
            none.setTextColor(Ui.sub(ctx));
            none.setPadding(0, dp(ctx, 10), 0, dp(ctx, 10));
            list.addView(none);
        }
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) {
                View line = new View(ctx);
                line.setBackgroundColor(Ui.line(ctx));
                list.addView(line, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1) / 2)));
            }
            list.addView(row(ctx, entries.get(i)));
        }
        ScrollView sv = new ScrollView(ctx);
        sv.addView(list);
        // 多于 6 条时列表自己滚，按钮始终看得见
        box.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                entries.size() > 6 ? dp(ctx, 6 * 56) : LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView done = new TextView(ctx);
        done.setText(Strings.noGuardXinfaDone());
        done.setTextSize(15);
        done.setGravity(Gravity.CENTER);
        GradientDrawable db = new GradientDrawable();
        db.setColor(Ui.text(ctx));
        db.setCornerRadius(dp(ctx, 22));
        done.setBackground(db);
        done.setTextColor(card(ctx));
        done.setPadding(0, dp(ctx, 11), 0, dp(ctx, 11));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(ctx, 16);
        box.addView(done, dlp);
        done.setOnClickListener(v -> dlg.dismiss());

        dlg.setContentView(box);
        dlg.setOnDismissListener(d -> { if (onClose != null) onClose.run(); });
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            lp.width = Math.min(screenW - dp(ctx, 40), dp(ctx, 420));
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            w.setAttributes(lp);
        }
        dlg.show();
    }

    /** 一行：心法名字（没开的后面小字标「没开」），右边一个开关＝照常跑。 */
    private static View row(Context ctx, NoGuardXinfa.Entry e) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(ctx, 10), 0, dp(ctx, 10));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(ctx);
        name.setText(e.name);
        name.setTextSize(16);
        name.setTextColor(Ui.text(ctx));
        texts.addView(name);
        if (!e.on) {
            TextView off = new TextView(ctx);
            off.setText(Strings.noGuardXinfaOff());
            off.setTextSize(12);
            off.setTextColor(Ui.sub(ctx));
            texts.addView(off);
        }
        r.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(ctx);
        sw.setChecked(e.kept);
        sw.setContentDescription(e.name);
        sw.setOnCheckedChangeListener((b, checked) -> {
            e.kept = checked;
            NoGuardXinfa.setKept(ctx.getApplicationContext(), e.id, checked);
        });
        r.addView(sw);
        r.setOnClickListener(v -> sw.toggle());
        return r;
    }
}
