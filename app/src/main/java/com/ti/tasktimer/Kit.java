package com.ti.tasktimer;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 新版界面的现成零件（2026-12-30 新界面画布；用户 2027-01-02：以后每个界面改动都照它）：
 * 字只有三种大小，按钮只有两种，列表只有一种行，朱砂红只做记号。规矩见 docs/UI-RULES.md。
 * 改到哪一页，就用这里的零件，不另写样式。
 */
final class Kit {
    static final int TITLE = 26, BODY = 17, NOTE = 14;

    private Kit() {}

    static int bg(Context c)      { return Ui.bg(c); }
    static int ink(Context c)     { return Ui.text(c); }
    static int sub(Context c)     { return Ui.dark(c) ? Color.rgb(160, 171, 164) : Color.rgb(95, 107, 101); }
    static int line(Context c)    { return Ui.dark(c) ? Color.rgb(58, 74, 66)    : Color.rgb(227, 220, 207); }
    static int outline(Context c) { return Ui.dark(c) ? Color.rgb(86, 104, 95)   : Color.rgb(207, 198, 181); }
    static int field(Context c)   { return Ui.dark(c) ? Color.rgb(38, 56, 49)    : Color.rgb(255, 253, 248); }
    static int mark(Context c)    { return Ui.accent(c); }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static TextView text(Context c, CharSequence s, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    static TextView title(Context c, CharSequence s) {
        TextView t = text(c, s, TITLE, ink(c));
        t.setTypeface(medium());
        return t;
    }

    static TextView body(Context c, CharSequence s) {
        return text(c, s, BODY, ink(c));
    }

    static TextView note(Context c, CharSequence s) {
        return text(c, s, NOTE, sub(c));
    }

    /** 一组列表上面的小标题。 */
    static TextView section(Context c, CharSequence s) {
        TextView t = note(c, s);
        t.setTypeface(medium());
        t.setPadding(0, dp(c, 24), 0, dp(c, 6));
        return t;
    }

    static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    /** 「名字」下面接一句小字说明，放进一个控件里用。 */
    static CharSequence twoLines(Context c, String name, String note) {
        if (note == null || note.isEmpty()) return name;
        SpannableString s = new SpannableString(name + "\n" + note);
        int from = name.length() + 1;
        s.setSpan(new AbsoluteSizeSpan(NOTE, true), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(sub(c)), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(line(c));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(c, 1))));
        return v;
    }

    /**
     * 全应用唯一的一种列表行：左边名字和可选的一句说明，右边一个动作或箭头，下面一条线。
     *
     * @param action 右边的字（「›」「删除」…）；不要传 null
     * @param click  点整行做什么；不能点传 null
     */
    static LinearLayout row(Context c, String name, String note, String action, View.OnClickListener click) {
        LinearLayout line = new LinearLayout(c);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(c, 60));
        line.setPadding(0, dp(c, 8), 0, dp(c, 8));
        line.addView(body(c, twoLines(c, name, note)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (action != null) {
            TextView a = body(c, action);
            a.setTextColor("›".equals(action) || "▸".equals(action) || "▾".equals(action) ? sub(c) : ink(c));
            a.setTypeface(medium());
            a.setPadding(dp(c, 12), 0, 0, 0);
            line.addView(a);
        }
        if (click != null) {
            line.setBackground(ripple(c, null, new ColorDrawable(Color.WHITE)));
            line.setOnClickListener(click);
        }
        return underlined(c, line);
    }

    /** {@link #row} 右边那个动作，要让它单独能点时用。 */
    static TextView action(LinearLayout row) {
        TextView a = (TextView) ((ViewGroup) row.getChildAt(0)).getChildAt(1);
        a.setMinHeight(dp(a.getContext(), 48));
        a.setGravity(Gravity.CENTER_VERTICAL);
        return a;
    }

    /** 给一行内容配上下面那条线。 */
    static LinearLayout underlined(Context c, View content) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(divider(c));
        return box;
    }

    /** 主按钮：墨底米字。一屏最多一个。 */
    static Button primary(Context c, String s, View.OnClickListener l) {
        return button(c, s, l, pill(c, ink(c), 0), bg(c), true);
    }

    /** 次按钮：只有描边。 */
    static Button secondary(Context c, String s, View.OnClickListener l) {
        return button(c, s, l, pill(c, Color.TRANSPARENT, outline(c)), ink(c), false);
    }

    private static Button button(Context c, String s, View.OnClickListener l, GradientDrawable shape,
                                 int textColor, boolean strong) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(BODY);
        b.setTextColor(textColor);
        if (strong) b.setTypeface(medium());
        b.setStateListAnimator(null);
        b.setBackground(ripple(c, shape, null));
        b.setMinHeight(dp(c, 48));
        b.setMinimumHeight(dp(c, 48));
        b.setOnClickListener(l);
        return b;
    }

    private static GradientDrawable pill(Context c, int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(c, 26));
        d.setColor(fill);
        if (stroke != 0) d.setStroke(Math.max(1, dp(c, 1)), stroke);
        return d;
    }

    private static RippleDrawable ripple(Context c, GradientDrawable content, ColorDrawable mask) {
        return new RippleDrawable(ColorStateList.valueOf(Ui.dark(c) ? 0x33FFFFFF : 0x1F1F2F2A), content, mask);
    }

    /** 输入框：一个胶囊。 */
    static void field(EditText e) {
        Context c = e.getContext();
        e.setTextSize(BODY);
        e.setTextColor(ink(c));
        e.setHintTextColor(sub(c));
        e.setBackground(pill(c, field(c), outline(c)));
        e.setMinHeight(dp(c, 52));
        e.setPadding(dp(c, 20), dp(c, 8), dp(c, 20), dp(c, 8));
    }

    /** 勾选：一个小圆圈，勾上填实。用 CheckBox，读屏软件照样认得。 */
    static CheckBox check(Context c, CharSequence label) {
        CheckBox b = new CheckBox(c);
        b.setText(label);
        b.setTextSize(BODY);
        b.setTextColor(ink(c));
        b.setButtonDrawable(null);
        StateListDrawable circle = new StateListDrawable();
        circle.addState(new int[]{android.R.attr.state_checked}, circle(c, ink(c)));
        circle.addState(new int[]{}, circle(c, Color.TRANSPARENT));
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(circle, null, null, null);
        b.setCompoundDrawablePadding(dp(c, 14));
        b.setBackground(null);
        b.setPadding(0, dp(c, 10), 0, dp(c, 10));
        b.setMinHeight(dp(c, 60));
        return b;
    }

    private static GradientDrawable circle(Context c, int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        d.setStroke(Math.max(1, dp(c, 3) / 2), ink(c));
        d.setSize(dp(c, 22), dp(c, 22));
        return d;
    }

    /** 朱砂红小圆点：记号（你在这一页、正锁着）。 */
    static View dot(Context c) {
        View v = new View(c);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(mark(c));
        v.setBackground(d);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 6), dp(c, 6)));
        return v;
    }
}
