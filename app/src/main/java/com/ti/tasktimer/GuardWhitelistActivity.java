package com.ti.tasktimer;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 守卫白名单页（设置 → 守卫）：勾上＝加进名单，取消勾选＝移除。规则见 {@link GuardWhitelist}。 */
public class GuardWhitelistActivity extends Activity {
    private LinearLayout list;
    private EditText search;
    private TextView lockNote;
    private final List<CheckBox> boxes = new ArrayList<>();
    private int loadSeq;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Strings.init(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.bg(this));
        int pad = dp(24);
        root.setPadding(pad, dp(40), pad, pad);

        root.addView(text(Strings.guardWhitelist(), 26, Ui.text(this)));
        root.addView(text(Strings.guardWhitelistSub(), 14, Ui.sub(this)));
        lockNote = text(Strings.guardWhitelistLocked(), 14, Ui.accent(this));
        root.addView(lockNote);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint(Strings.guardWhitelistSearch());
        search.setTextColor(Ui.text(this));
        search.setHintTextColor(Ui.sub(this));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { filter(); }
        });
        root.addView(search);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load(); // 锁可能刚解开、别的手机加的可能刚同步回来，回来就重读
    }

    private void load() {
        final int seq = ++loadSeq;
        if (boxes.isEmpty()) {
            list.removeAllViews();
            list.addView(text(Strings.guardWhitelistLoading(), 15, Ui.sub(this)));
        }
        new Thread(() -> {
            final List<AppLister.AppInfo> apps = AppLister.launchableApps(getApplicationContext());
            runOnUiThread(() -> {
                if (seq == loadSeq && !isFinishing()) show(apps);
            });
        }).start();
    }

    /** 名单里的排最前，其余按名字；勾选时不重排，免得手底下的行跑掉。 */
    private void show(List<AppLister.AppInfo> apps) {
        list.removeAllViews();
        boxes.clear();
        boolean locked = GuardWhitelist.locked(this);
        lockNote.setVisibility(locked ? View.VISIBLE : View.GONE);
        Set<String> listed = GuardWhitelist.all(this);
        Set<String> missing = new java.util.TreeSet<>(listed);
        for (AppLister.AppInfo a : apps) missing.remove(a.pkg);
        // 别的手机加的、这台没装的：也要看得到、移得掉
        for (String pkg : missing) addBox(pkg, Strings.guardWhitelistMissing(pkg), true, locked);
        for (AppLister.AppInfo a : apps) if (listed.contains(a.pkg)) addBox(a.pkg, a.label, true, locked);
        for (AppLister.AppInfo a : apps) if (!listed.contains(a.pkg)) addBox(a.pkg, a.label, false, locked);
        filter();
    }

    private void addBox(final String pkg, String label, boolean ticked, boolean locked) {
        final CheckBox b = new CheckBox(this);
        b.setText(label);
        b.setTag(label.toLowerCase(Locale.ROOT));
        b.setTextSize(17);
        b.setTextColor(Ui.text(this));
        b.setButtonTintList(ColorStateList.valueOf(Ui.text(this)));
        b.setPadding(dp(8), dp(10), 0, dp(10));
        b.setChecked(ticked);
        b.setEnabled(ticked || !locked);
        b.setOnClickListener(v -> toggle(b, pkg));
        boxes.add(b);
        list.addView(b);
    }

    private void toggle(CheckBox b, String pkg) {
        if (b.isChecked()) {
            // 页面开着的时候锁可能才落下来，点的这一刻再查一次
            if (!GuardWhitelist.add(this, pkg)) {
                b.setChecked(false);
                Toast.makeText(this, Strings.guardWhitelistLocked(), Toast.LENGTH_SHORT).show();
                load();
            }
        } else {
            GuardWhitelist.remove(this, pkg);
            if (GuardWhitelist.locked(this)) b.setEnabled(false);
        }
    }

    private void filter() {
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        for (CheckBox b : boxes) {
            b.setVisibility(q.isEmpty() || ((String) b.getTag()).contains(q) ? View.VISIBLE : View.GONE);
        }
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
