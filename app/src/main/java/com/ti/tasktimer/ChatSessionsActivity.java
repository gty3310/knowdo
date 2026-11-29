package com.ti.tasktimer;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 聊天场次列表页（v2.6.0 建，v2.12.0 改为与聊聊页签同一份列表）。
 * 组织口径：每一个任务是一个场，场景触发的对话归到该任务场下，
 * 用户主动开的聊天归主线场「随便聊聊」，演示场次并入同列。
 * 列表本体在 SessionListUi（分组/星标/未读/点进一场都在那），本页只是薄宿主。
 */
public class ChatSessionsActivity extends Activity {

    private LinearLayout col;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        setContentView(root);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(20), dp(14), dp(20), dp(4));
        TextView back = new TextView(this);
        back.setText("‹ " + (Strings.en() ? "Back" : "返回"));
        back.setTextSize(14);
        back.setTextColor(Ui.link(this));
        back.setPadding(0, dp(2), dp(8), dp(6));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView title = new TextView(this);
        title.setText(Strings.chatSessionsTitle());
        title.setTextSize(20);
        title.setTextColor(Ui.text(this));
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        top.addView(title);
        TextView note = new TextView(this);
        note.setText(Strings.chatSessionsListNote());
        note.setTextSize(12.5f);
        note.setTextColor(Ui.sub(this));
        note.setPadding(0, dp(6), 0, dp(8));
        top.addView(note);
        root.addView(top);

        ScrollView scroll = new ScrollView(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(6), dp(20), dp(20));
        scroll.addView(col);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        rebuild();
    }

    @Override protected void onResume() {
        super.onResume();
        rebuild(); // 从某场回来，星标/未读/排序都跟上最新
    }

    private void rebuild() {
        SessionListUi.build(this, col, this::rebuild);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
