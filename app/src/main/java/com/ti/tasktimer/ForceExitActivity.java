package com.ti.tasktimer;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.security.SecureRandom;

/** 强制模式盖屏上「退出一会」进来的页：先过选好的那一关，再说解锁几分钟。规则见 {@link ForceExit}。 */
public class ForceExitActivity extends Activity implements SensorEventListener {
    static final String EXTRA_ID = "id";
    static final String EXTRA_NAME = "name";

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout body;
    private String id;
    private String method;
    private int param;
    private TextView progress;
    private SensorManager sensors;
    private ForceExit.Walk walk;
    private boolean passed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Strings.init(this);
        id = getIntent().getStringExtra(EXTRA_ID);
        String[] exit = id == null ? null : XinfaLock.exitOf(this, id);
        if (exit == null) {
            finish();
            return;
        }
        method = ForceExit.norm(exit[0]);
        param = Integer.parseInt(exit[1]);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackgroundColor(Ui.bg(this));
        int pad = dp(28);
        body.setPadding(pad, dp(48), pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.bg(this));
        scroll.addView(body);
        setContentView(scroll);
        body.addView(text(Strings.forceExitTitle(getIntent().getStringExtra(EXTRA_NAME)), 22, true));
        if (ForceExit.WALK.equals(method) && !canCountSteps()) {
            method = ForceExit.WAIT;
            param = ForceExit.param(this, ForceExit.WAIT);
            body.addView(text(Strings.forceExitNoSteps(), 14, false));
        }
        if (ForceExit.NONE.equals(method)) {
            finish();
            return;
        }
        if (ForceExit.TYPE.equals(method)) showType();
        else if (ForceExit.WALK.equals(method)) showWalk();
        else showWait();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (walk != null && !passed) {
            Sensor s = sensors.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR);
            if (s != null) sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_FASTEST);
        }
        if (ForceExit.WAIT.equals(method) && progress != null && !passed) tick();
    }

    @Override
    protected void onPause() {
        if (sensors != null) sensors.unregisterListener(this);
        main.removeCallbacksAndMessages(null);
        super.onPause();
    }

    // ---- 等几分钟（离开这页照样在走；等够后 5 分钟内没用就作废重等） ----

    private SharedPreferences runtime() {
        return getSharedPreferences("xinfa_lock", Context.MODE_PRIVATE);
    }

    private long waitStart() {
        long now = SystemClock.elapsedRealtime();
        long at = runtime().getLong("wait_" + id, -1);
        if (at < 0 || at > now || now - at > param * 60_000L + ForceExit.WAIT_VALID_MS) {
            at = now;
            runtime().edit().putLong("wait_" + id, at).apply();
        }
        return at;
    }

    private void showWait() {
        body.addView(text(Strings.forceExitWaitHint(param), 16, false));
        progress = text("", 34, true);
        body.addView(progress);
        addBack();
    }

    private void tick() {
        long left = waitStart() + param * 60_000L - SystemClock.elapsedRealtime();
        if (left <= 0) {
            askMinutes();
            return;
        }
        long sec = (left + 999) / 1000;
        progress.setText(String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60));
        main.postDelayed(this::tick, 500);
    }

    // ---- 打够随机字符 ----

    private void showType() {
        final String target = ForceExit.random(param, new SecureRandom());
        body.addView(text(Strings.forceExitTypeHint(param), 16, false));
        StringBuilder shown = new StringBuilder();
        for (int i = 0; i < target.length(); i++) {
            if (i > 0 && i % 5 == 0) shown.append(' ');
            shown.append(target.charAt(i));
        }
        TextView t = text(shown.toString(), 20, false);
        t.setTypeface(Typeface.MONOSPACE);
        body.addView(t);
        // 不许粘贴：打字这一关就是要一个个敲
        final EditText input = new EditText(this) {
            @Override public boolean onTextContextMenuItem(int item) {
                if (item == android.R.id.paste || item == android.R.id.pasteAsPlainText
                        || item == android.R.id.autofill) return false;
                return super.onTextContextMenuItem(item);
            }
        };
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setLongClickable(false);
        input.setCustomSelectionActionModeCallback(new ActionMode.Callback() {
            @Override public boolean onCreateActionMode(ActionMode m, Menu menu) { return false; }
            @Override public boolean onPrepareActionMode(ActionMode m, Menu menu) { return false; }
            @Override public boolean onActionItemClicked(ActionMode m, MenuItem i) { return false; }
            @Override public void onDestroyActionMode(ActionMode m) { }
        });
        body.addView(input);
        body.addView(button(Strings.forceExitDone(), v -> {
            if (ForceExit.matches(input.getText().toString(), target)) askMinutes();
            else Toast.makeText(this, Strings.forceExitTypeWrong(), Toast.LENGTH_SHORT).show();
        }));
        addBack();
    }

    // ---- 走够路（计步传感器，靠加速度计，不用定位） ----

    private boolean canCountSteps() {
        sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensors == null || sensors.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) == null) return false;
        return Build.VERSION.SDK_INT < 29
                || checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED;
    }

    private void showWalk() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        walk = new ForceExit.Walk(0);
        body.addView(text(Strings.forceExitWalkHint(param), 16, false));
        progress = text(Strings.forceExitSteps(0, param), 34, true);
        body.addView(progress);
        addBack();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (walk == null || passed) return;
        walk.step(e.timestamp / 1_000_000L);
        progress.setText(Strings.forceExitSteps(Math.min(walk.counted, param), param));
        if (walk.counted >= param) {
            sensors.unregisterListener(this);
            askMinutes();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    // ---- 过关以后：解锁几分钟 ----

    private void askMinutes() {
        if (passed) return;
        passed = true;
        main.removeCallbacksAndMessages(null);
        body.removeAllViews();
        body.addView(text(Strings.forceExitHowLong(), 22, true));
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText("5");
        input.setSelectAllOnFocus(true);
        body.addView(input);
        body.addView(button(Strings.forceExitUnlock(), v -> {
            int min;
            try {
                min = Integer.parseInt(input.getText().toString().trim());
            } catch (NumberFormatException ex) {
                return;
            }
            if (min <= 0) return;
            min = Math.min(min, 720);
            runtime().edit().remove("wait_" + id).apply();
            XinfaLock.grant(this, id, min * 60_000L);
            Toast.makeText(getApplicationContext(), Strings.forceExitUnlocked(min), Toast.LENGTH_LONG).show();
            finish();
        }));
        addBack();
    }

    private void addBack() {
        body.addView(button(Strings.xinfaEscapeBack(), v -> finish()));
    }

    private TextView text(String s, int size, boolean serif) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Ui.text(this));
        if (serif) t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        t.setPadding(0, dp(8), 0, dp(8));
        return t;
    }

    private Button button(String s, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        lp.topMargin = dp(12);
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
