package com.ti.tasktimer;

import android.app.AlertDialog;
import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 挑软件的地方共用的搜索（用户 2027-01-01 提）：搜索框、匹配口径、带搜索的单选／多选弹窗。 */
final class AppSearch {

    interface Query { void on(String query); }

    interface One { void on(String pkg); }

    private AppSearch() {}

    /** 软件名或包名里带这几个字就算（不分大小写）；没输字全算。 */
    static boolean matches(String label, String pkg, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return true;
        return (label != null && label.toLowerCase(Locale.ROOT).contains(q))
                || (pkg != null && pkg.toLowerCase(Locale.ROOT).contains(q));
    }

    static EditText box(Context c, final Query onChange) {
        EditText e = new EditText(c);
        e.setSingleLine(true);
        e.setHint(Strings.guardWhitelistSearch());
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { onChange.on(s.toString()); }
        });
        return e;
    }

    /** 多选：点「确定」才把结果写回 target；名单里这台没装的软件原样留着。 */
    static void multi(Context c, String title, List<AppLister.AppInfo> apps,
                      final List<String> target, final Runnable onDone) {
        final Set<String> sel = new LinkedHashSet<>(target);
        AlertDialog.Builder b = new AlertDialog.Builder(c);
        Context dc = b.getContext();
        final LinearLayout rows = column(dc);
        for (final AppLister.AppInfo a : apps) {
            CheckBox box = new CheckBox(dc);
            box.setText(a.label);
            box.setTextSize(17);
            box.setPadding(dp(dc, 8), dp(dc, 10), 0, dp(dc, 10));
            box.setTag(a);
            box.setChecked(sel.contains(a.pkg));
            box.setOnCheckedChangeListener((v, checked) -> {
                if (checked) sel.add(a.pkg);
                else sel.remove(a.pkg);
            });
            rows.addView(box);
        }
        b.setTitle(title)
                .setView(panel(dc, rows))
                .setPositiveButton("确定", (d, w) -> {
                    target.clear();
                    target.addAll(sel);
                    onDone.run();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 单选：点一行就选中并关窗。noneLabel 不为空时最上面多一行，选它回 null。 */
    static void single(Context c, String title, String noneLabel, List<AppLister.AppInfo> apps,
                       final One picked) {
        AlertDialog.Builder b = new AlertDialog.Builder(c);
        Context dc = b.getContext();
        final LinearLayout rows = column(dc);
        final AlertDialog[] dialog = new AlertDialog[1];
        if (noneLabel != null) rows.addView(row(dc, noneLabel, v -> {
            dialog[0].dismiss();
            picked.on(null);
        }));
        for (final AppLister.AppInfo a : apps) {
            View row = row(dc, a.label, v -> {
                dialog[0].dismiss();
                picked.on(a.pkg);
            });
            row.setTag(a);
            rows.addView(row);
        }
        dialog[0] = b.setTitle(title)
                .setView(panel(dc, rows))
                .setNegativeButton("取消", null)
                .show();
    }

    /** 挂了 {@link AppLister.AppInfo} 标记的行按输入显隐；没挂标记的行一直在。 */
    private static View panel(Context c, final LinearLayout rows) {
        LinearLayout panel = column(c);
        panel.setPadding(dp(c, 20), dp(c, 8), dp(c, 20), 0);
        panel.addView(box(c, q -> {
            for (int i = 0; i < rows.getChildCount(); i++) {
                View v = rows.getChildAt(i);
                if (!(v.getTag() instanceof AppLister.AppInfo)) continue;
                AppLister.AppInfo a = (AppLister.AppInfo) v.getTag();
                v.setVisibility(matches(a.label, a.pkg, q) ? View.VISIBLE : View.GONE);
            }
        }));
        ScrollView scroll = new ScrollView(c);
        scroll.addView(rows);
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return panel;
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static TextView row(Context c, String label, View.OnClickListener onClick) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(17);
        t.setPadding(dp(c, 4), dp(c, 14), 0, dp(c, 14));
        t.setOnClickListener(onClick);
        return t;
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
