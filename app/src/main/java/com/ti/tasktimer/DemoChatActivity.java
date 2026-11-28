package com.ti.tasktimer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 演示对话回看（v2.6.0）：薄宿主，仿 ChatActivity——返回＋场次标题＋
 * ChatPanel（分键历史＋只读）。回看走与真实聊天完全同一条渲染路径，
 * 只是输入框置灰、发不出消息、不落账。
 */
public class DemoChatActivity extends Activity {
    public static final String EXTRA_KEY = "demo_key";

    private ChatPanel panel;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        String key = getIntent().getStringExtra(EXTRA_KEY);
        DemoChats.Session s = key == null ? null : DemoChats.byKey(key);
        if (s == null) { finish(); return; }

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
        title.setText((s.star ? "★ " : "") + s.title());
        title.setTextSize(20);
        title.setTextColor(Ui.text(this));
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        top.addView(title);
        TextView sub = new TextView(this);
        sub.setText(s.when() + " · " + Strings.chatDemoTag());
        sub.setTextSize(12.5f);
        sub.setTextColor(Ui.sub(this));
        sub.setPadding(0, dp(4), 0, dp(2));
        top.addView(sub);
        root.addView(top);

        LinearLayout host = new LinearLayout(this);
        host.setOrientation(LinearLayout.VERTICAL);
        root.addView(host, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        panel = new ChatPanel(this, host, false, s.key, true);
    }

    @Override protected void onDestroy() {
        if (panel != null) panel.detach();
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    public static void open(Context ctx, String key) {
        Intent i = new Intent(ctx, DemoChatActivity.class);
        i.putExtra(EXTRA_KEY, key);
        ctx.startActivity(i);
    }
}
