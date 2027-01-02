package com.ti.tasktimer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 选工作环境（任务表和任务编辑页共用）：从底下升起的一张纸。每行一个勾，右边写着这个环境里
 * 有几个软件，点了直接进它的设置，空名单也能进。回来时勾选不动，个数跟着更新。
 * 「强制模式」那一行是开关不是环境，没有箭头。锁定中能改什么仍按 {@link WorkEnv}。
 */
final class EnvPickList {

    private EnvPickList() {}

    /**
     * @param sel    勾着的环境；在这张纸上勾来勾去直接改它
     * @param done   主按钮上的字
     * @param onDone 点了主按钮
     * @param onNew  点了「新增环境」
     */
    static void show(final Activity act, final List<String> names, final Set<String> sel,
                     String done, final Runnable onDone, final Runnable onNew) {
        final Dialog dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final Context c = act;

        LinearLayout sheet = new LinearLayout(c);
        sheet.setOrientation(LinearLayout.VERTICAL);
        int side = Kit.dp(c, 24);
        sheet.setPadding(side, Kit.dp(c, 24), side, Kit.dp(c, 20));
        GradientDrawable paper = new GradientDrawable();
        paper.setColor(Kit.bg(c));
        float r = Kit.dp(c, 24);
        paper.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(paper);

        TextView title = Kit.title(c, Strings.workEnvPickTitle());
        title.setPadding(0, 0, 0, Kit.dp(c, 12));
        sheet.addView(title);

        final List<TextView> arrows = new ArrayList<>();
        final List<String> envs = new ArrayList<>();
        final Runnable refresh = () -> {
            for (int i = 0; i < arrows.size(); i++) {
                int[] n = WorkEnv.counts(act, envs.get(i));
                arrows.get(i).setText(Strings.workEnvArrow(n[0], n[1]));
            }
        };

        LinearLayout rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.addView(Kit.divider(c));
        for (final String name : names) {
            boolean force = ForceMode.TAG.equals(name);
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            CheckBox box = Kit.check(c, force
                    ? Kit.twoLines(c, Strings.forceShort(), Strings.forceShortNote()) : name);
            box.setChecked(sel.contains(name));
            box.setOnCheckedChangeListener((b, on) -> {
                if (on) sel.add(name);
                else sel.remove(name);
            });
            row.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (!force) {
                TextView arrow = Kit.note(c, "");
                arrow.setGravity(Gravity.CENTER_VERTICAL);
                arrow.setMinHeight(Kit.dp(c, 60));
                arrow.setPadding(Kit.dp(c, 16), 0, 0, 0);
                arrow.setOnClickListener(v -> act.startActivity(WorkEnvActivity.intent(act, name)));
                row.addView(arrow);
                arrows.add(arrow);
                envs.add(name);
            }
            rows.addView(Kit.underlined(c, row));
        }
        rows.addView(Kit.row(c, Strings.workEnvNew(), null, null, v -> {
            dialog.dismiss();
            onNew.run();
        }));
        refresh.run();

        ScrollView scroll = new ScrollView(c) {
            @Override
            public void onWindowFocusChanged(boolean hasWindowFocus) {
                super.onWindowFocusChanged(hasWindowFocus);
                if (hasWindowFocus) refresh.run();
            }
        };
        scroll.addView(rows);
        // 环境多了只压缩列表，两个按钮一直在
        sheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout buttons = new LinearLayout(c);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(0, Kit.dp(c, 16), 0, 0);
        buttons.addView(Kit.primary(c, done, (View v) -> {
            dialog.dismiss();
            onDone.run();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams second =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        second.leftMargin = Kit.dp(c, 10);
        buttons.addView(Kit.secondary(c, Strings.cancel(), v -> dialog.dismiss()), second);
        sheet.addView(buttons);

        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
        }
        dialog.show();
    }
}
