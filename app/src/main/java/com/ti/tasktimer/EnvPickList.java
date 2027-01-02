package com.ti.tasktimer;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 选工作环境的多选列表（任务表和任务编辑页共用）：每行一个勾，右边一个小箭头写着这个环境里
 * 有几个软件，点了直接进它的设置，空名单也能进。回来时勾选不动，个数跟着更新。
 * 「强制模式」那一行是开关不是环境，没有箭头。锁定中能改什么仍按 {@link WorkEnv}。
 */
final class EnvPickList {

    private EnvPickList() {}

    /** @param context 弹窗自己的 context（颜色跟弹窗走） */
    static View of(final Activity act, Context context, final List<String> names, final Set<String> sel) {
        final List<TextView> arrows = new ArrayList<>();
        final List<String> envs = new ArrayList<>();
        final Runnable refresh = () -> {
            for (int i = 0; i < arrows.size(); i++) {
                int[] n = WorkEnv.counts(act, envs.get(i));
                arrows.get(i).setText(Strings.workEnvArrow(n[0], n[1]));
            }
        };
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(act, 20), dp(act, 4), dp(act, 12), 0);
        for (final String name : names) {
            boolean force = ForceMode.TAG.equals(name);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            CheckBox box = new CheckBox(context);
            box.setText(force ? Strings.forceOption() : name);
            box.setTextSize(17);
            box.setPadding(dp(act, 8), dp(act, 10), 0, dp(act, 10));
            box.setChecked(sel.contains(name));
            box.setOnCheckedChangeListener((b, on) -> {
                if (on) sel.add(name);
                else sel.remove(name);
            });
            row.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (!force) {
                TextView arrow = new TextView(context);
                arrow.setTextSize(15);
                arrow.setTextColor(Ui.accent(act));
                arrow.setPadding(dp(act, 12), dp(act, 12), dp(act, 8), dp(act, 12));
                arrow.setOnClickListener(v -> act.startActivity(WorkEnvActivity.intent(act, name)));
                row.addView(arrow);
                arrows.add(arrow);
                envs.add(name);
            }
            rows.addView(row);
        }
        refresh.run();
        ScrollView scroll = new ScrollView(context) {
            @Override
            public void onWindowFocusChanged(boolean hasWindowFocus) {
                super.onWindowFocusChanged(hasWindowFocus);
                if (hasWindowFocus) refresh.run();
            }
        };
        scroll.addView(rows);
        return scroll;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
