package com.ti.tasktimer;

import android.os.Bundle;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;

/**
 * 「半屏聊天」积木（B7）：内容和大窗里的聊天一样，只占屏幕下面六成，上面还看得见原来在做什么（点不到）。
 * 打电话时不用它（BlockSurface 改走大窗，大窗会让位）。
 */
public class XinfaHalfActivity extends XinfaCardActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        setFinishOnTouchOutside(false);
        Window w = getWindow();
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.6f));
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
}
