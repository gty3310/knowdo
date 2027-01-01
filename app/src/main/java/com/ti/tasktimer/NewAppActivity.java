package com.ti.tasktimer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.LinkedHashSet;
import java.util.Set;

/** 「新装了某某，归到哪一类」小窗。点一项即归类；按返回＝这次不归。规则见 {@link NewApps}。 */
public class NewAppActivity extends Activity {
    private String pkg;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Strings.init(this);
        next();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        next();
    }

    @Override
    public void onBackPressed() {
        if (pkg != null) NewApps.done(this, pkg);
        next();
    }

    private void next() {
        pkg = null;
        for (String p : NewApps.pending(this)) {
            if (getPackageManager().getLaunchIntentForPackage(p) == null) {
                NewApps.done(this, p); // 已经卸载了
                continue;
            }
            pkg = p;
            break;
        }
        if (pkg == null || GuardWhitelist.locked(this)) {
            finish();
            return;
        }
        final String app = pkg;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Ui.bg(this));
        box.setPadding(dp(24), dp(20), dp(24), dp(12));
        box.addView(text(Strings.newAppTitle(AppLister.labelOf(this, app)), 20, Ui.text(this)));

        box.addView(choice(Strings.guardWhitelist(), Ui.text(this),
                () -> apply(GuardWhitelist.add(this, app))));
        Set<String> envs = new LinkedHashSet<>(WorkEnv.all(this).keySet());
        envs.addAll(new TaskStore(this).allScenarios());
        envs.remove(ForceMode.TAG);
        for (final String env : envs) {
            box.addView(choice(env, Ui.text(this), () -> {
                // 归进环境＝不再按默认当必要工具
                apply(WorkEnv.add(this, env, app));
            }));
        }
        box.addView(choice(Strings.newAppNone(), Ui.sub(this), () -> {
            GuardWhitelist.decline(this, app);
            apply(true);
        }));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        setContentView(scroll);
    }

    private void apply(boolean ok) {
        if (!ok) {
            Toast.makeText(this, Strings.workEnvLocked(), Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        NewApps.done(this, pkg);
        next();
    }

    private View choice(String label, int color, final Runnable onClick) {
        TextView t = text(label, 17, color);
        t.setPadding(0, dp(12), 0, dp(12));
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, 0, 0, dp(8));
        return t;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
