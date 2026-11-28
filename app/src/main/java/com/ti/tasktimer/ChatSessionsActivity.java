package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * 聊天记录（v2.6.0）：场次列表页。组织口径——每一个任务都是一个对话，
 * 场景触发的对话也归到一个任务底下，用户主动开的聊天回到正在做的任务上；
 * 现行真实对话只有一条主线，列在演示场次之后（「现在的对话」）。
 * 演示场次：带 star 的永远置顶（组内按预置顺序），普通的排其后；
 * 点开回看（只读），长按可删，删了不再重新种（DemoChats 记标记）。
 */
public class ChatSessionsActivity extends Activity {

    private LinearLayout col;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        DemoChats.ensureSeeded(this);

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
        note.setText(Strings.chatSessionsNote());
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

    private void rebuild() {
        col.removeAllViews();
        List<DemoChats.Session> sessions = DemoChats.visibleSessions(this);
        for (DemoChats.Session s : sessions) col.addView(sessionRow(s));

        // 分隔线：演示场次与真实对话之间
        TextView line = new TextView(this);
        line.setText("———");
        line.setTextSize(11);
        line.setTextColor(Ui.sub(this));
        line.setGravity(Gravity.CENTER);
        line.setPadding(0, dp(14), 0, dp(6));
        col.addView(line);

        // 真实场次：现行主线一条，点开走现行聊天页
        LinearLayout row = rowBox();
        LinearLayout texts = textCol();
        texts.addView(rowTitle(Strings.chatMainRow(), false));
        texts.addView(rowSub(Strings.chatMainRowSub()));
        row.addView(texts);
        row.setOnClickListener(v -> ChatActivity.openGeneral(this));
        col.addView(row);
    }

    private LinearLayout sessionRow(final DemoChats.Session s) {
        LinearLayout row = rowBox();
        LinearLayout texts = textCol();
        texts.addView(rowTitle((s.star ? "★ " : "") + s.title(), s.star));
        texts.addView(rowSub(s.when() + " · " + Strings.chatDemoTag()));
        row.addView(texts);
        row.setOnClickListener(v -> DemoChatActivity.open(this, s.key));
        row.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle(s.title())
                    .setMessage(Strings.chatDemoDeleteAsk())
                    .setPositiveButton(Strings.actDeleteBtn(), (d, w) -> {
                        DemoChats.delete(this, s.key);
                        rebuild();
                    })
                    .setNegativeButton(Strings.btnCancel(), null)
                    .show();
            return true;
        });
        return row;
    }

    private LinearLayout rowBox() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(12), dp(2), dp(12));
        return row;
    }

    private LinearLayout textCol() {
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return texts;
    }

    private TextView rowTitle(String text, boolean star) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(16.5f);
        tv.setTextColor(star ? Ui.accent(this) : Ui.text(this));
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        return tv;
    }

    private TextView rowSub(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12.5f);
        tv.setTextColor(Ui.sub(this));
        tv.setPadding(0, dp(3), 0, 0);
        return tv;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
