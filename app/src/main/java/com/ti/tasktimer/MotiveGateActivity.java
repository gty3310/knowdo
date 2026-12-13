package com.ti.tasktimer;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * 页外加时入口的全屏宿主（v1.72.0 起为动机门，issue #24 起换 ExtendFlow）：
 * 行页/日历任务行的「+15 分钟」走这里——全流程（动机门＋说下一步＋查额度＋
 * 带凭证加时）与检查页内同一套 ExtendFlow，EXTRA_ADD_SEC 是意向时长，
 * 在额度内时置顶为首选。取消/返回即放弃这次加时，不会绕过流程把时间加上。
 */
public class MotiveGateActivity extends Activity {
    public static final String EXTRA_ADD_SEC = "add_sec";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        final int addSec = getIntent().getIntExtra(EXTRA_ADD_SEC, 0);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        int pad = dp(28);
        root.setPadding(pad, dp(56), pad, pad);
        setContentView(root);
        ExtendFlow.start(this, root, addSec, new ExtendFlow.Host() {
            @Override public void onExtended(int sec) {
                Toast.makeText(MotiveGateActivity.this, Strings.en()
                        ? "Extended by " + (sec / 60) + " minutes"
                        : "已加时 " + (sec / 60) + " 分钟", Toast.LENGTH_SHORT).show();
                finish();
            }
            @Override public void onCancelled() { finish(); }
        });
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
