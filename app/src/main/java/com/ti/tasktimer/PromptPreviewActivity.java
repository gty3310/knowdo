package com.ti.tasktimer;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 档案页「查看原文」：只读展示聊天 system prompt 的当下完整组装结果。
 * 文本由 ChatPanel.previewSystemPrompt 走与发送时同一条组装路径生成
 * （不带任务、空历史的示例上下文），不是另写的一份假原文——四格改了，
 * 这里和实际发给模型的都会一起变。
 */
public class PromptPreviewActivity extends Activity {

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.bg(this));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(32));
        scroll.addView(col);
        setContentView(scroll);

        TextView back = new TextView(this);
        back.setText("‹ " + (Strings.en() ? "Back" : "返回"));
        back.setTextSize(15);
        back.setTextColor(Ui.sub(this));
        back.setPadding(0, 0, 0, dp(8));
        back.setOnClickListener(v -> finish());
        col.addView(back);

        TextView title = new TextView(this);
        title.setText(Strings.promptPreviewTitle());
        title.setTextSize(20);
        title.setTextColor(Ui.text(this));
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        col.addView(title);

        TextView body = new TextView(this);
        String text;
        try {
            text = ChatPanel.previewSystemPrompt(this);
        } catch (Exception e) {
            text = "";
        }
        body.setText(text == null || text.isEmpty()
                ? (Strings.en() ? "Could not assemble it just now" : "这会儿没拼出来，回去再试一次")
                : text);
        body.setTextSize(13);
        body.setTextColor(Ui.text(this));
        body.setLineSpacing(0, 1.35f);
        body.setPadding(0, dp(14), 0, 0);
        body.setTextIsSelectable(true);
        col.addView(body);
    }
}
