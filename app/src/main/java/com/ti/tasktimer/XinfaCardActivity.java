package com.ti.tasktimer;

import android.app.Activity;
import android.content.Intent;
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

    /**
     * 这个页面是 singleInstance：已经开着时再拉起（比如试的卡还开着、正式的卡到了）会走这里。
     * 换成新卡的内容和 intentId，旧内容先摘掉，正式的那张一定显示出来（11.10）。
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String id = intent == null ? null : intent.getStringExtra(EXTRA_INTENT);
        XinfaCardContent next = BlockSurface.content(id);
        if (next == null) {
            if (content == null) finish();
            return;
        }
        if (next == content) return;
        if (content != null) content.attachHost(null);
        intentId = id;
        content = next;
        current = new java.lang.ref.WeakReference<>(this);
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
        // 跟大窗一样不能划掉：用卡上的按钮结束。「试一下」的卡按返回就关
        if (content != null && content.isTrial()) content.close();
    }

    /** 正在显示的是「试一下」的卡就关掉（正式的弹窗走悬浮窗或通知时用）。 */
    static void finishTrial() {
        XinfaCardActivity a = current == null ? null : current.get();
        if (a != null && a.content != null && a.content.isTrial()) a.finish();
    }

    /** 卡片收掉时把降级页也关掉。 */
    static void finishFor(String intentId) {
        XinfaCardActivity a = current == null ? null : current.get();
        if (a != null && intentId != null && intentId.equals(a.intentId)) a.finish();
    }
}
