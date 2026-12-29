package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 心法编辑器几页共用的小部件（XINFA-BLOCKS 11.14）。颜色只用三基色，尺寸和心法页原有的控件一致。 */
final class XinfaUi {

    interface OnText { void on(String text); }

    interface OnNumber { void on(int value); }

    final Activity a;

    XinfaUi(Activity a) {
        this.a = a;
    }

    int dp(int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    GradientDrawable box(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(12));
        if (stroke != Color.TRANSPARENT) g.setStroke(dp(1), stroke);
        return g;
    }

    TextView tv(String text, float size, int color) {
        TextView v = new TextView(a);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(0, 1.25f);
        return v;
    }

    TextView serif(String text, float size) {
        TextView v = tv(text, size, Ui.text(a));
        v.setTypeface(Typeface.SERIF, Typeface.BOLD);
        return v;
    }

    /** 小字说明。 */
    TextView note(String text) {
        return tv(text, 12, Ui.sub(a));
    }

    /** 要用户注意的一句（没填好、不起作用）：朱砂红。 */
    TextView warn(String text) {
        return tv(text, 12, Ui.accent(a));
    }

    TextView section(String text) {
        TextView v = tv(text, 13, Ui.accent(a));
        v.setPadding(0, dp(18), 0, dp(6));
        return v;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout card() {
        LinearLayout l = column();
        l.setPadding(dp(14), dp(12), dp(14), dp(12));
        l.setBackground(box(Ui.surface(a), Ui.line(a)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(8);
        l.setLayoutParams(p);
        return l;
    }

    /** 占满一行剩下的宽度。 */
    <T extends View> T grow(T v) {
        v.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return v;
    }

    Button button(String text, View.OnClickListener l) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    /** 「标签　　按钮」一行，点按钮改。 */
    void valueRow(LinearLayout parent, String label, String value, View.OnClickListener l) {
        LinearLayout r = row();
        r.addView(grow(tv(label, 14, Ui.text(a))));
        Button b = button(value, l);
        b.setContentDescription(label + " " + value);
        r.addView(b);
        parent.addView(r);
    }

    /**
     * 「标签　−　值　＋」一行；点中间的值能直接输入（范围大时不用一下一下按）。
     * shown＝值的大白话（「1 小时 30 分钟」）。
     */
    void stepper(LinearLayout parent, String label, int value, int min, int max, int step,
                 String shown, OnNumber on) {
        LinearLayout r = row();
        r.addView(grow(tv(label, 14, Ui.text(a))));
        Button minus = button("−", v -> on.on(Math.max(min, value - step)));
        minus.setContentDescription(Strings.xinfaLess(label));
        minus.setEnabled(value > min);
        r.addView(minus);
        TextView val = tv(shown, 16, Ui.text(a));
        val.setPadding(dp(8), dp(8), dp(8), dp(8));
        val.setContentDescription(label + " " + shown);
        val.setOnClickListener(v -> askNumber(label, value, min, max, on));
        r.addView(val);
        Button plus = button("+", v -> on.on(Math.min(max, value + step)));
        plus.setContentDescription(Strings.xinfaMore(label));
        plus.setEnabled(value < max);
        r.addView(plus);
        parent.addView(r);
    }

    void askNumber(String title, int value, int min, int max, OnNumber on) {
        final EditText in = input(String.valueOf(value), false);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | (min < 0 ? InputType.TYPE_NUMBER_FLAG_SIGNED : 0));
        in.setSelectAllOnFocus(true);
        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(Strings.xinfaKnobRange(String.valueOf(min), String.valueOf(max)))
                .setView(in)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long n;
            try {
                n = Long.parseLong(in.getText().toString().trim());
            } catch (NumberFormatException e) {
                n = Long.MIN_VALUE;
            }
            if (n < min || n > max) {
                in.setError(Strings.xinfaKnobRange(String.valueOf(min), String.valueOf(max)));
                return;
            }
            d.dismiss();
            on.on((int) n);
        }));
        d.show();
    }

    /** 改一小段文字（名字这类）；不能空。 */
    void askText(String title, String value, int maxLen, boolean allowEmpty, OnText on) {
        final EditText in = input(value, false);
        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(Strings.xinfaTextMax(maxLen))
                .setView(in)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        d.setOnShowListener(x -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String t = in.getText().toString().trim();
            int n = t.codePointCount(0, t.length());
            if (n > maxLen) {
                in.setError(Strings.xinfaTextTooLong(maxLen, n));
                return;
            }
            if (n == 0 && !allowEmpty) {
                in.setError(Strings.xinfaNotEmpty());
                return;
            }
            d.dismiss();
            on.on(t);
        }));
        d.show();
    }

    void askTime(String value, OnText on) {
        int m = com.ti.tasktimer.engine.block.Schedule.minuteOfDay(value);
        if (m < 0) m = 22 * 60;
        new android.app.TimePickerDialog(a, (tp, h, mm) ->
                on.on(String.format(java.util.Locale.US, "%02d:%02d", h, mm)), m / 60, m % 60, true).show();
    }

    /** 单选。 */
    void pick(String title, String[] labels, int current, OnNumber on) {
        new AlertDialog.Builder(a)
                .setTitle(title)
                .setSingleChoiceItems(labels, current, (d, which) -> {
                    d.dismiss();
                    on.on(which);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    EditText input(String value, boolean multiline) {
        EditText in = new EditText(a);
        in.setText(value);
        in.setTextSize(16);
        if (multiline) {
            in.setMinLines(4);
            in.setGravity(Gravity.TOP);
        }
        return in;
    }
}
