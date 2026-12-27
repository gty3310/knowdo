package com.ti.tasktimer;

import android.app.Activity;
import android.os.Bundle;

import java.lang.ref.WeakReference;

/**
 * 心法积木弹窗的降级页（设计 11.5）：悬浮窗关着或没悬浮权限时，由全屏通知拉起，显示和大窗同样的内容。
 * 内容对象和大窗共用（BlockSurface.content），写了一半的字不会丢。卡片已经收掉（过期、心法关了）就直接关页。
 */
public class XinfaCardActivity extends Activity {

    static final String EXTRA_INTENT = "xinfa_intent";

    private static WeakReference<XinfaCardActivity> current;
    private String intentId;
    private XinfaCardContent content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        intentId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_INTENT);
        content = BlockSurface.content(intentId);
        if (content == null) {
            finish();
            return;
        }
        current = new WeakReference<>(this);
        content.attachHost(this);
        setContentView(content.createView(this));
        content.onShown(this);
    }

    @Override
    protected void onDestroy() {
        if (content != null) content.attachHost(null);
        if (current != null && current.get() == this) current = null;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // 跟大窗一样不能划掉：用卡上的按钮结束
    }

    /** 卡片收掉时把降级页也关掉。 */
    static void finishFor(String intentId) {
        XinfaCardActivity a = current == null ? null : current.get();
        if (a != null && intentId != null && intentId.equals(a.intentId)) a.finish();
    }
}
