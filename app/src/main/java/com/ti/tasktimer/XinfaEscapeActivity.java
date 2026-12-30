package com.ti.tasktimer;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 心法盖屏上「我要用一下」的出口（4f，XINFA-BLOCKS 11.16）：写一句理由过 XinfaGate，过了就解开这条心法的锁；
 * 断网时 XinfaGate 自己退回写理由加等 30 秒。点「算了」或返回就回去，锁照旧。
 */
public class XinfaEscapeActivity extends Activity {
    static final String EXTRA_XINFA = "xinfa";
    static final String EXTRA_NAME = "name";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        final String xinfa = getIntent().getStringExtra(EXTRA_XINFA);
        final String name = getIntent().getStringExtra(EXTRA_NAME);
        if (xinfa == null || xinfa.isEmpty()) {
            finish();
            return;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        int pad = dp(28);
        root.setPadding(pad, dp(56), pad, pad);

        TextView title = new TextView(this);
        title.setText(Strings.xinfaEscapeTitle(name == null ? "" : name));
        title.setTextSize(24);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        root.addView(title);

        TextView body = new TextView(this);
        body.setText(Strings.xinfaEscapeBody());
        body.setTextSize(16);
        body.setPadding(0, dp(12), 0, dp(20));
        root.addView(body);

        Button say = new Button(this);
        say.setText(Strings.xinfaEscapeSay());
        say.setAllCaps(false);
        say.setOnClickListener(v -> XinfaGate.ask(this, xinfa, Strings.xinfaEscapeTitle(name == null ? "" : name),
                Strings.xinfaEscapeAction(name == null ? "" : name), (reason, how) -> {
                    XinfaLock.escape(this, xinfa, reason, how);
                    finish();
                }));
        root.addView(say, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        Button back = new Button(this);
        back.setText(Strings.xinfaEscapeBack());
        back.setAllCaps(false);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        lp.topMargin = dp(12);
        root.addView(back, lp);

        setContentView(root);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
