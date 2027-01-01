package com.ti.tasktimer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** 「不能解锁」开锁前的那一次确认：看着到几点，点了才锁。 */
public class ForceStartActivity extends Activity {
    static final String EXTRA_TASK = "task";
    static final String EXTRA_END = "end";

    static Intent intent(Context c, String taskId, long end) {
        return new Intent(c, ForceStartActivity.class)
                .putExtra(EXTRA_TASK, taskId)
                .putExtra(EXTRA_END, end)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        recreate();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Strings.init(this);
        String id = getIntent().getStringExtra(EXTRA_TASK);
        final long end = getIntent().getLongExtra(EXTRA_END, 0);
        final TaskItem task = id == null ? null : new TaskStore(this).byId(id);
        if (task == null || end <= System.currentTimeMillis()) {
            finish();
            return;
        }
        setFinishOnTouchOutside(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Ui.bg(this));
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        box.addView(text(Strings.forceConfirmTitle(task.title, ForceMode.hhmm(end)), 20));
        box.addView(text(Strings.forceConfirmBody(), 15));
        Button yes = new Button(this);
        yes.setText(Strings.forceConfirmYes());
        yes.setAllCaps(false);
        yes.setOnClickListener(v -> {
            // 确认之前任务已经结束（可能是在别的设备上结束的）就不锁了
            boolean live = TimerState.isRunning(this) && task.id.equals(TimerState.taskId(this))
                    || TimerState.isPaused(this) && task.id.equals(TimerState.pausedTaskId(this));
            if (live) ForceMode.lock(this, task, end);
            else Toast.makeText(getApplicationContext(), Strings.forceTaskEnded(), Toast.LENGTH_LONG).show();
            AlertHelper.cancelForceConfirm(this);
            finish();
        });
        box.addView(yes);
        Button no = new Button(this);
        no.setText(Strings.forceConfirmNo());
        no.setAllCaps(false);
        no.setOnClickListener(v -> {
            AlertHelper.cancelForceConfirm(this);
            finish();
        });
        box.addView(no);
        setContentView(box);
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Ui.text(this));
        t.setPadding(0, 0, 0, Math.round(14 * getResources().getDisplayMetrics().density));
        return t;
    }
}
