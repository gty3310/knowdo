package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 工作环境页（设置 → 守卫）：先列环境，点进去写用途，再分手机软件、电脑软件、手机网页、
 * 电脑网页四页配名单。规则见 {@link WorkEnv}。
 */
public class WorkEnvActivity extends Activity {
    private static final String EXTRA_ENV = "env";

    private LinearLayout body;
    private boolean direct;     // 从选环境的地方直接进来的：返回就回那里，不经过列表
    private static final int PHONE_APPS = 0, MAC_APPS = 1, PHONE_SITES = 2, MAC_SITES = 3;

    private String open;        // 正在看的环境；null＝列表
    private int tab = PHONE_APPS;
    private EditText use;
    private int loadSeq;

    static Intent intent(Context c, String env) {
        return new Intent(c, WorkEnvActivity.class).putExtra(EXTRA_ENV, env);
    }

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
        String env = getIntent().getStringExtra(EXTRA_ENV);
        direct = env != null;
        open = env;
        if (state != null) {
            open = state.getString("open");
            tab = state.getInt("tab", PHONE_APPS);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("open", open);
        out.putInt("tab", tab);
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
        if (open == null || direct) {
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
        Set<String> names = new LinkedHashSet<>(WorkEnv.names(this));
        names.addAll(new TaskStore(this).allScenarios());
        names.remove(ForceMode.TAG);
        for (final String name : names) {
            int[] n = WorkEnv.counts(this, name);
            TextView row = text(name + Strings.workEnvCounts(n[0], n[1]) + "  ›",
                    17, n[0] + n[1] == 0 ? Ui.sub(this) : Ui.text(this));
            row.setPadding(0, dp(12), 0, dp(12));
            row.setOnClickListener(v -> {
                open = name;
                tab = PHONE_APPS;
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
                    tab = PHONE_APPS;
                    render();
                })
                .setNegativeButton(Strings.en() ? "Cancel" : "取消", null)
                .show();
    }

    private void showOne(final String name) {
        TextView back = text("‹ " + (direct ? Strings.workEnvBack() : Strings.workEnv()), 15, Ui.sub(this));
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

        body.addView(tabs(name));
        if (tab == PHONE_SITES || tab == MAC_SITES) showSites(name, locked);
        else showApps(name, locked);
    }

    private LinearLayout tabs(final String name) {
        String[] prefixes = {WorkEnv.PREFIX_APP, WorkEnv.PREFIX_MAC, WorkEnv.PREFIX_WEB, WorkEnv.PREFIX_MACWEB};
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setTag("tabs");
        for (int i = 0; i < prefixes.length; i++) {
            final int kind = i;
            TextView t = text(Strings.workEnvTab(i, WorkEnv.itemsOf(this, prefixes[i], name).size()),
                    14, i == tab ? Ui.accent(this) : Ui.sub(this));
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(12), 0, dp(12));
            t.setOnClickListener(v -> {
                saveUse();
                tab = kind;
                render();
            });
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    /** 改完名单只换标签上的个数，不重画整页（搜索框里的字留着）。 */
    private void retab(String name) {
        for (int i = 0; i < body.getChildCount(); i++) {
            if ("tabs".equals(body.getChildAt(i).getTag())) {
                body.removeViewAt(i);
                body.addView(tabs(name), i);
                return;
            }
        }
    }

    private void showApps(final String name, final boolean locked) {
        final boolean mac = tab == MAC_APPS;
        final String prefix = mac ? WorkEnv.PREFIX_MAC : WorkEnv.PREFIX_APP;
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
        final int kind = tab;
        new Thread(() -> {
            // 这一页能挑的软件：手机上装的，或 Mac 端传上来的清单。标识 → 名字
            final Map<String, String> apps = new LinkedHashMap<>();
            if (mac) {
                List<Map.Entry<String, String>> sorted = new ArrayList<>(
                        WorkEnv.macApps(getApplicationContext()).entrySet());
                sorted.sort((a, b) -> a.getValue().compareToIgnoreCase(b.getValue()));
                for (Map.Entry<String, String> a : sorted) apps.put(a.getKey(), a.getValue());
            } else {
                for (AppLister.AppInfo a : AppLister.launchableApps(getApplicationContext())) {
                    apps.put(a.pkg, a.label);
                }
            }
            runOnUiThread(() -> {
                if (seq != loadSeq || kind != tab || isFinishing()) return;
                list.removeAllViews();
                Set<String> in = WorkEnv.itemsOf(this, prefix, name);
                if (apps.isEmpty() && mac) list.addView(text(Strings.workEnvNoMacApps(), 15, Ui.sub(this)));
                // 别的设备加的、这里的清单上没有的也列出来，移得掉
                for (String id : in) {
                    if (!apps.containsKey(id)) {
                        boxes.add(box(list, prefix, name, id,
                                mac ? id : Strings.guardWhitelistMissing(id), true, locked));
                    }
                }
                for (Map.Entry<String, String> a : apps.entrySet()) {
                    if (in.contains(a.getKey())) {
                        boxes.add(box(list, prefix, name, a.getKey(), a.getValue(), true, locked));
                    }
                }
                for (Map.Entry<String, String> a : apps.entrySet()) {
                    if (!in.contains(a.getKey())) {
                        boxes.add(box(list, prefix, name, a.getKey(), a.getValue(), false, locked));
                    }
                }
                filter(boxes, search.getText().toString());
            });
        }).start();
    }

    private void showSites(final String name, final boolean locked) {
        final boolean phone = tab == PHONE_SITES;
        final String prefix = phone ? WorkEnv.PREFIX_WEB : WorkEnv.PREFIX_MACWEB;
        if (phone) {
            for (String pkg : WorkEnv.appsOf(this, name)) {
                if (BrowserSite.known(pkg)) {
                    body.addView(text(Strings.workEnvSiteBrowserOpen(), 14, Ui.accent(this)));
                    break;
                }
            }
            body.addView(text(Strings.workEnvSiteNote(), 13, Ui.sub(this)));
        }
        if (!locked) {
            LinearLayout add = new LinearLayout(this);
            add.setOrientation(LinearLayout.HORIZONTAL);
            final EditText input = new EditText(this);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            input.setHint(Strings.workEnvSiteHint());
            input.setTextColor(Ui.text(this));
            input.setHintTextColor(Ui.sub(this));
            add.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView ok = text(Strings.workEnvSiteAdd(), 17, Ui.accent(this));
            ok.setPadding(dp(16), dp(12), 0, dp(12));
            ok.setOnClickListener(v -> {
                String host = BrowserSite.hostOf(input.getText().toString());
                if (host.isEmpty()) {
                    Toast.makeText(this, Strings.workEnvSiteBad(), Toast.LENGTH_SHORT).show();
                    return;
                }
                saveUse();
                if (!WorkEnv.add(this, prefix, name, host)) {
                    Toast.makeText(this, Strings.workEnvLocked(), Toast.LENGTH_SHORT).show();
                }
                render();
            });
            add.addView(ok);
            body.addView(add);
        }
        LinearLayout list = column();
        for (final String site : WorkEnv.itemsOf(this, prefix, name)) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView label = text(site, 17, Ui.text(this));
            label.setPadding(0, dp(12), 0, dp(12));
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView remove = text(Strings.workEnvSiteRemove(), 15, Ui.sub(this));
            remove.setPadding(dp(16), dp(12), 0, dp(12));
            remove.setOnClickListener(v -> {
                saveUse();
                WorkEnv.remove(this, prefix, name, site);
                render();
            });
            row.addView(remove);
            list.addView(row);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        body.addView(scroll, fill());
    }

    private CheckBox box(LinearLayout list, final String prefix, final String env, final String id,
                         String label, boolean ticked, boolean locked) {
        final CheckBox b = new CheckBox(this);
        b.setText(label);
        b.setTag(new String[]{label, id});
        b.setTextSize(17);
        b.setTextColor(Ui.text(this));
        b.setButtonTintList(ColorStateList.valueOf(Ui.text(this)));
        b.setPadding(dp(8), dp(10), 0, dp(10));
        b.setChecked(ticked);
        b.setEnabled(ticked || !locked);
        b.setOnClickListener(v -> {
            if (b.isChecked()) {
                // 页面开着的时候锁可能才落下来，点的这一刻再查一次
                if (!WorkEnv.add(this, prefix, env, id)) {
                    b.setChecked(false);
                    Toast.makeText(this, Strings.workEnvLocked(), Toast.LENGTH_SHORT).show();
                }
            } else {
                WorkEnv.remove(this, prefix, env, id);
                if (GuardWhitelist.locked(this)) b.setEnabled(false);
            }
            retab(env);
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
