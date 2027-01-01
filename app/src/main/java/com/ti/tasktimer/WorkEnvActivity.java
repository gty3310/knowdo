package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** 工作环境页（设置 → 守卫）：先列环境，点进去写用途、勾软件。规则见 {@link WorkEnv}。 */
public class WorkEnvActivity extends Activity {
    private LinearLayout body;
    private String open;        // 正在看的环境；null＝列表
    private EditText use;
    private int loadSeq;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Strings.init(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackgroundColor(Ui.bg(this));
        int pad = dp(24);
        body.setPadding(pad, dp(40), pad, pad);
        setContentView(body);
        if (state != null) open = state.getString("open");
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("open", open);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onPause() {
        saveUse();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (open == null) {
            super.onBackPressed();
            return;
        }
        saveUse();
        open = null;
        render();
    }

    private void saveUse() {
        if (open != null && use != null && !WorkEnv.setUse(this, open, use.getText().toString())) {
            Toast.makeText(this, Strings.workEnvLocked(), Toast.LENGTH_SHORT).show();
        }
    }

    private void render() {
        body.removeAllViews();
        use = null;
        loadSeq++;
        if (open == null) showList();
        else showOne(open);
    }

    private void showList() {
        body.addView(text(Strings.workEnv(), 26, Ui.text(this)));
        body.addView(text(Strings.workEnvSub(), 14, Ui.sub(this)));
        LinearLayout list = column();
        Map<String, Set<String>> envs = WorkEnv.all(this);
        Set<String> names = new LinkedHashSet<>(envs.keySet());
        names.addAll(new TaskStore(this).allScenarios());
        names.remove(ForceMode.TAG);
        for (final String name : names) {
            Set<String> apps = envs.get(name);
            TextView row = text(name + (apps == null ? "" : Strings.workEnvAppCount(apps.size())) + "  ›",
                    17, apps == null ? Ui.sub(this) : Ui.text(this));
            row.setPadding(0, dp(12), 0, dp(12));
            row.setOnClickListener(v -> {
                open = name;
                render();
            });
            list.addView(row);
        }
        TextView add = text(Strings.workEnvNew(), 17, Ui.accent(this));
        add.setPadding(0, dp(12), 0, dp(12));
        add.setOnClickListener(v -> newEnv());
        list.addView(add);
        TextView exit = text(Strings.forceExitRow(ForceExit.label(this)) + "  ›", 17, Ui.text(this));
        exit.setPadding(0, dp(24), 0, dp(12));
        exit.setOnClickListener(v -> ForceExitPicker.show(this, this::render));
        list.addView(exit);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        body.addView(scroll, fill());
    }

    private void newEnv() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(Strings.workEnvNameHint());
        new AlertDialog.Builder(this)
                .setTitle(Strings.workEnvNew())
                .setView(input)
                .setPositiveButton(Strings.en() ? "Add" : "添加", (d, w) -> {
                    // 名单键用竖线分隔环境名和包名，名字里的竖线换掉
                    String s = input.getText().toString().trim().replace('|', '/');
                    if (s.isEmpty()) return;
                    open = s;
                    render();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    private void showOne(final String name) {
        TextView back = text("‹ " + Strings.workEnv(), 15, Ui.sub(this));
        back.setOnClickListener(v -> onBackPressed());
        body.addView(back);
        body.addView(text(name, 24, Ui.text(this)));
        body.addView(text(Strings.workEnvOneNote(), 13, Ui.sub(this)));
        final boolean locked = GuardWhitelist.locked(this);
        if (locked) body.addView(text(Strings.workEnvLocked(), 14, Ui.accent(this)));

        use = new EditText(this);
        use.setHint(Strings.workEnvUseHint());
        use.setText(WorkEnv.use(this, name));
        use.setEnabled(!locked);
        use.setTextColor(Ui.text(this));
        use.setHintTextColor(Ui.sub(this));
        body.addView(use);

        final LinearLayout list = column();
        final List<CheckBox> boxes = new ArrayList<>();
        final EditText search = AppSearch.box(this, q -> filter(boxes, q));
        search.setTextColor(Ui.text(this));
        search.setHintTextColor(Ui.sub(this));
        body.addView(search);
        list.addView(text(Strings.guardWhitelistLoading(), 15, Ui.sub(this)));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        body.addView(scroll, fill());

        final int seq = loadSeq;
        new Thread(() -> {
            final List<AppLister.AppInfo> apps = AppLister.launchableApps(getApplicationContext());
            runOnUiThread(() -> {
                if (seq != loadSeq || isFinishing()) return;
                list.removeAllViews();
                Set<String> in = WorkEnv.appsOf(this, name);
                Set<String> missing = new TreeSet<>(in);
                for (AppLister.AppInfo a : apps) missing.remove(a.pkg);
                // 别的手机加的、这台没装的也列出来，移得掉
                for (String pkg : missing) {
                    boxes.add(box(list, name, pkg, Strings.guardWhitelistMissing(pkg), true, locked));
                }
                for (AppLister.AppInfo a : apps) {
                    if (in.contains(a.pkg)) boxes.add(box(list, name, a.pkg, a.label, true, locked));
                }
                for (AppLister.AppInfo a : apps) {
                    if (!in.contains(a.pkg)) boxes.add(box(list, name, a.pkg, a.label, false, locked));
                }
                filter(boxes, search.getText().toString());
            });
        }).start();
    }

    private CheckBox box(LinearLayout list, final String env, final String pkg, String label,
                         boolean ticked, boolean locked) {
        final CheckBox b = new CheckBox(this);
        b.setText(label);
        b.setTag(new String[]{label, pkg});
        b.setTextSize(17);
        b.setTextColor(Ui.text(this));
        b.setButtonTintList(ColorStateList.valueOf(Ui.text(this)));
        b.setPadding(dp(8), dp(10), 0, dp(10));
        b.setChecked(ticked);
        b.setEnabled(ticked || !locked);
        b.setOnClickListener(v -> {
            if (b.isChecked()) {
                // 页面开着的时候锁可能才落下来，点的这一刻再查一次
                if (!WorkEnv.add(this, env, pkg)) {
                    b.setChecked(false);
                    Toast.makeText(this, Strings.workEnvLocked(), Toast.LENGTH_SHORT).show();
                }
            } else {
                WorkEnv.remove(this, env, pkg);
                if (GuardWhitelist.locked(this)) b.setEnabled(false);
            }
        });
        list.addView(b);
        return b;
    }

    private static void filter(List<CheckBox> boxes, String query) {
        for (CheckBox b : boxes) {
            String[] t = (String[]) b.getTag();
            b.setVisibility(AppSearch.matches(t[0], t[1], query) ? View.VISIBLE : View.GONE);
        }
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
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
