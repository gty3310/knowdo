package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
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
public class WorkEnvActivity extends Activity implements WorkEnvAgent.Host {
    private static final String EXTRA_ENV = "env";

    private LinearLayout body;
    private boolean direct;     // 从选环境的地方直接进来的：返回就回那里，不经过列表
    static final int PHONE_APPS = 0, MAC_APPS = 1, PHONE_SITES = 2, MAC_SITES = 3;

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
        body.setBackgroundColor(Kit.bg(this));
        int side = Kit.dp(this, Kit.SIDE);
        body.setPadding(side, Kit.dp(this, 40), side, Kit.dp(this, 8));
        // 页面在上，AI 聊天框固定在最下面（重画页面时它不动）
        LinearLayout root = column();
        root.setBackgroundColor(Kit.bg(this));
        root.addView(body, fill());
        PageChatBar chat = new PageChatBar(this, new WorkEnvAgent(this, this));
        chat.setPadding(side, 0, side, Kit.dp(this, 12));
        root.addView(chat);
        setContentView(root);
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

    // ---------------- 给 AI 聊天框用（WorkEnvAgent.Host） ----------------

    @Override
    public String env() {
        return open;
    }

    @Override
    public int tab() {
        return tab;
    }

    @Override
    public void beforeWrite() {
        if (!isDestroyed()) saveUse();
    }

    @Override
    public void show(String env, int kind) {
        if (isFinishing() || isDestroyed()) return;
        open = env;
        tab = kind;
        render();
    }

    private void render() {
        body.removeAllViews();
        use = null;
        loadSeq++;
        if (open == null) showList();
        else showOne(open);
    }

    private void showList() {
        body.addView(Kit.title(this, Strings.workEnv()));
        body.addView(spaced(Kit.note(this, Strings.workEnvSub()), 4, 20));
        LinearLayout list = Kit.card(this);
        Set<String> names = new LinkedHashSet<>(WorkEnv.names(this));
        names.addAll(new TaskStore(this).allScenarios());
        names.remove(ForceMode.TAG);
        for (final String name : names) {
            int[] n = WorkEnv.counts(this, name);
            list.addView(Kit.row(this, name, Strings.workEnvSummary(n[0], n[1]), Kit.GO, v -> {
                open = name;
                tab = PHONE_APPS;
                render();
            }));
        }
        list.addView(Kit.row(this, Strings.workEnvNew(), null, null, v -> newEnv()));
        LinearLayout other = Kit.card(this);
        other.addView(Kit.row(this, Strings.forceExitRow(ForceExit.label(this)), null, Kit.GO,
                v -> ForceExitPicker.show(this, this::render)));
        LinearLayout both = column();
        both.addView(list);
        both.addView(other, below(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(both);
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
        body.addView(Kit.back(this, direct ? Strings.workEnvBack() : Strings.workEnv(),
                v -> onBackPressed()));
        body.addView(Kit.title(this, name));
        body.addView(spaced(Kit.note(this, Strings.workEnvOneNote()), 4, 16));
        final boolean locked = GuardWhitelist.locked(this);
        if (locked) body.addView(spaced(Kit.body(this, Strings.workEnvLocked()), 0, 12));

        use = new EditText(this);
        use.setHint(Strings.workEnvUseHint());
        use.setText(WorkEnv.use(this, name));
        use.setEnabled(!locked);
        Kit.field(use);
        body.addView(use);

        body.addView(tabs(name));
        if (tab == PHONE_SITES || tab == MAC_SITES) showSites(name, locked);
        else showApps(name, locked);
    }

    /** 四页标签：正在看的那一页用朱砂红小点记着。 */
    private LinearLayout tabs(final String name) {
        String[] prefixes = {WorkEnv.PREFIX_APP, WorkEnv.PREFIX_MAC, WorkEnv.PREFIX_WEB, WorkEnv.PREFIX_MACWEB};
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setTag("tabs");
        row.setPadding(0, Kit.dp(this, 16), 0, Kit.dp(this, 8));
        for (int i = 0; i < prefixes.length; i++) {
            final int kind = i;
            LinearLayout cell = column();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setMinimumHeight(Kit.dp(this, 52));
            TextView t = Kit.note(this,
                    Strings.workEnvTab(i, WorkEnv.itemsOf(this, prefixes[i], name).size()));
            t.setGravity(Gravity.CENTER);
            if (i == tab) {
                t.setTextColor(Kit.ink(this));
                t.setTypeface(Kit.medium());
            }
            cell.addView(t);
            if (i == tab) cell.addView(Kit.dot(this));
            cell.setOnClickListener(v -> {
                saveUse();
                tab = kind;
                render();
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
        final LinearLayout list = Kit.card(this);
        final List<CheckBox> boxes = new ArrayList<>();
        final EditText search = AppSearch.box(this, q -> filter(boxes, q));
        Kit.field(search);
        body.addView(search);
        list.addView(spaced(Kit.note(this, Strings.guardWhitelistLoading()), 16, 16));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        body.addView(scroll, below(12, 0, 1f));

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
                if (apps.isEmpty() && mac) {
                    list.addView(spaced(Kit.note(this, Strings.workEnvNoMacApps()), 16, 16));
                }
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
                    body.addView(spaced(Kit.body(this, Strings.workEnvSiteBrowserOpen()), 0, 8));
                    break;
                }
            }
            body.addView(spaced(Kit.note(this, Strings.workEnvSiteNote()), 0, 12));
        }
        if (!locked) {
            LinearLayout add = new LinearLayout(this);
            add.setOrientation(LinearLayout.HORIZONTAL);
            add.setGravity(Gravity.CENTER_VERTICAL);
            final EditText input = new EditText(this);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            input.setHint(Strings.workEnvSiteHint());
            Kit.field(input);
            add.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            at.leftMargin = Kit.dp(this, 10);
            add.addView(Kit.secondary(this, Strings.workEnvSiteAdd(), v -> {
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
            }), at);
            body.addView(add);
        }
        LinearLayout list = Kit.card(this);
        for (final String site : WorkEnv.itemsOf(this, prefix, name)) {
            LinearLayout row = Kit.row(this, site, null, Strings.workEnvSiteRemove(), null);
            // 只有「删除」两个字能点，点到网址本身不删
            Kit.action(row).setOnClickListener(v -> {
                saveUse();
                WorkEnv.remove(this, prefix, name, site);
                render();
            });
            list.addView(row);
        }
        if (list.getChildCount() == 0) return; // 一个网页都没有时不摆空卡片
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        body.addView(scroll, below(12, 0, 1f));
    }

    private CheckBox box(LinearLayout list, final String prefix, final String env, final String id,
                         String label, boolean ticked, boolean locked) {
        final CheckBox b = Kit.check(this, label);
        b.setTag(new String[]{label, id});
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
        list.addView(b, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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

    /** 排在上一块下面、空开 gap 的布局参数。 */
    private LinearLayout.LayoutParams below(int gap) {
        return below(gap, ViewGroup.LayoutParams.WRAP_CONTENT, 0f);
    }

    private LinearLayout.LayoutParams below(int gap, int height, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height, weight);
        p.topMargin = Kit.dp(this, gap);
        return p;
    }

    private View spaced(View v, int top, int bottom) {
        v.setPadding(v.getPaddingLeft(), Kit.dp(this, top), v.getPaddingRight(), Kit.dp(this, bottom));
        return v;
    }
}
