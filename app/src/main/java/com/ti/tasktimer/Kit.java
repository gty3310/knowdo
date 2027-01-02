package com.ti.tasktimer;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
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
 * 全软件的现成零件（样子见 docs/UI-RULES.md）：宣纸底上放不画边框的浅色卡片；标题用衬线字；
 * 要紧的那一处用墨色填满，其余浅底。改到哪一页，就用这里的零件，不另写样式。
 */
final class Kit {
    static final int TITLE = 28, BODY = 16, NOTE = 13;
    static final int RADIUS = 20;
    /** {@link #row} 右边传这三个就画成箭头：进去、点开、收起。 */
    static final String GO = "go", DOWN = "down", UP = "up";
    /** 页面左右边距；卡片外的标题和说明再缩 {@link #INSET}，和卡片里的字对齐。 */
    static final int SIDE = 16, INSET = 8;

    private Kit() {}

    static int bg(Context c)      { return Ui.bg(c); }
    static int ink(Context c)     { return Ui.text(c); }
    static int sub(Context c)     { return Ui.sub(c); }
    static int line(Context c)    { return Ui.line(c); }
    static int outline(Context c) { return Ui.dark(c) ? Color.rgb(112, 113, 104) : Color.rgb(138, 134, 124); }
    static int field(Context c)   { return Ui.surface(c); }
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
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        t.setPadding(dp(c, INSET), 0, dp(c, INSET), 0);
        return t;
    }

    static TextView body(Context c, CharSequence s) {
        return text(c, s, BODY, ink(c));
    }

    static TextView note(Context c, CharSequence s) {
        return text(c, s, NOTE, sub(c));
    }

    /** 卡片上面的小标题。 */
    static TextView section(Context c, CharSequence s) {
        TextView t = note(c, s);
        t.setTypeface(medium());
        t.setPadding(dp(c, INSET), dp(c, 20), dp(c, INSET), dp(c, 8));
        return t;
    }

    /** 浅色圆角卡片，不画边框：一组行放在一张里，行间不画线。卡片不套卡片。 */
    static LinearLayout card(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(c, field(c), 0, RADIUS));
        box.setPadding(dp(c, 16), dp(c, 4), dp(c, 16), dp(c, 4));
        return box;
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

    /**
     * 全应用唯一的一种列表行：左边名字和可选的一句说明，右边一个动作或箭头。放在 {@link #card} 里。
     *
     * @param action 右边的字（「删除」…）或 {@link #GO}／{@link #DOWN}／{@link #UP}；不要传 null
     * @param click  点整行做什么；不能点传 null
     */
    static LinearLayout row(Context c, String name, String note, String action, View.OnClickListener click) {
        LinearLayout line = new LinearLayout(c);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(c, 66));
        line.setPadding(0, dp(c, 10), 0, dp(c, 10));
        line.addView(body(c, twoLines(c, name, note)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (action != null) {
            TextView a;
            if (GO.equals(action) || DOWN.equals(action) || UP.equals(action)) {
                a = body(c, "");
                arrow(a, action);
            } else {
                a = body(c, action);
                a.setTypeface(medium());
            }
            a.setPadding(dp(c, 12), 0, 0, 0);
            line.addView(a);
        }
        if (click != null) {
            line.setBackground(ripple(c, null, new ColorDrawable(Color.WHITE)));
            line.setOnClickListener(click);
        }
        return line;
    }

    /** {@link #row} 右边那个动作，要让它单独能点时用。 */
    static TextView action(LinearLayout row) {
        TextView a = (TextView) row.getChildAt(1);
        a.setMinHeight(dp(a.getContext(), 48));
        a.setGravity(Gravity.CENTER_VERTICAL);
        return a;
    }

    /** 在文字右边画一个箭头（画出来的，不用文字符号）。 */
    static void arrow(TextView t, String dir) {
        Context c = t.getContext();
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, new Chevron(c, dir, sub(c)), null);
        t.setCompoundDrawablePadding(dp(c, 6));
    }

    /** 左边带箭头的「返回」。 */
    static TextView back(Context c, CharSequence s, View.OnClickListener l) {
        TextView t = note(c, s);
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(new Chevron(c, "back", sub(c)), null, null, null);
        t.setCompoundDrawablePadding(dp(c, 6));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(c, 48));
        t.setPadding(dp(c, INSET), 0, dp(c, INSET), 0);
        t.setOnClickListener(l);
        return t;
    }

    /** 主按钮：墨底米字。一屏最多一个。 */
    static Button primary(Context c, String s, View.OnClickListener l) {
        return button(c, s, l, pill(c, ink(c), 0), Ui.onAccent(c), true);
    }

    /** 次按钮：浅底，无描边。 */
    static Button secondary(Context c, String s, View.OnClickListener l) {
        return button(c, s, l, pill(c, Ui.muted(c), 0), ink(c), false);
    }

    /** 一排次按钮里选中了哪个：墨色填满。 */
    static void chosen(Button b, boolean on) {
        Context c = b.getContext();
        b.setBackground(ripple(c, pill(c, on ? ink(c) : Ui.muted(c), 0), null));
        b.setTextColor(on ? Ui.onAccent(c) : ink(c));
        b.setTypeface(on ? medium() : Typeface.DEFAULT);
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
        b.setMinHeight(dp(c, 52));
        b.setMinimumHeight(dp(c, 52));
        b.setOnClickListener(l);
        return b;
    }

    private static GradientDrawable pill(Context c, int fill, int stroke) {
        return round(c, fill, stroke, 26);
    }

    private static GradientDrawable round(Context c, int fill, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(c, radius));
        d.setColor(fill);
        if (stroke != 0) d.setStroke(Math.max(1, dp(c, 1)), stroke);
        return d;
    }

    private static RippleDrawable ripple(Context c, GradientDrawable content, ColorDrawable mask) {
        return new RippleDrawable(ColorStateList.valueOf(Ui.dark(c) ? 0x33FFFFFF : 0x1F1D1D1B), content, mask);
    }

    /** 输入框：浅色圆角。放在宣纸底上用，不放进卡片里。 */
    static void field(EditText e) {
        Context c = e.getContext();
        e.setTextSize(BODY);
        e.setTextColor(ink(c));
        e.setHintTextColor(sub(c));
        e.setBackground(pill(c, field(c), 0));
        e.setMinHeight(dp(c, 52));
        e.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
    }

    /** 勾选：圆角小方块，勾上填墨色打勾。用 CheckBox，读屏软件照样认得。 */
    static CheckBox check(Context c, CharSequence label) {
        CheckBox b = new CheckBox(c);
        b.setText(label);
        b.setTextSize(BODY);
        b.setTextColor(ink(c));
        b.setButtonDrawable(null);
        StateListDrawable box = new StateListDrawable();
        box.addState(new int[]{android.R.attr.state_checked}, new Tick(c, true));
        box.addState(new int[]{}, new Tick(c, false));
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(box, null, null, null);
        b.setCompoundDrawablePadding(dp(c, 14));
        b.setBackground(null);
        b.setPadding(0, dp(c, 10), 0, dp(c, 10));
        b.setMinHeight(dp(c, 66));
        return b;
    }

    /** 小墨点：记号（你在这一页、正锁着）。 */
    static View dot(Context c) {
        View v = new View(c);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(mark(c));
        v.setBackground(d);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 6), dp(c, 6)));
        return v;
    }

    /** 画箭头和勾用的底子：固定大小，只管画。 */
    private abstract static class Line extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float unit;
        private final int size;

        Line(Context c, int sizeDp) {
            unit = c.getResources().getDisplayMetrics().density;
            size = dp(c, sizeDp);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        /** 按 dp 坐标画一条折线。 */
        void path(Canvas canvas, float... xy) {
            Path p = new Path();
            Rect b = getBounds();
            p.moveTo(b.left + xy[0] * unit, b.top + xy[1] * unit);
            for (int i = 2; i + 1 < xy.length; i += 2) {
                p.lineTo(b.left + xy[i] * unit, b.top + xy[i + 1] * unit);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * unit);
            canvas.drawPath(p, paint);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class Chevron extends Line {
        private final String dir;

        Chevron(Context c, String dir, int color) {
            super(c, 16);
            this.dir = dir;
            paint.setColor(color);
        }

        @Override public void draw(Canvas canvas) {
            if (DOWN.equals(dir)) path(canvas, 3, 6, 8, 11, 13, 6);
            else if (UP.equals(dir)) path(canvas, 3, 10, 8, 5, 13, 10);
            else if (GO.equals(dir)) path(canvas, 6, 3, 11, 8, 6, 13);
            else path(canvas, 10, 3, 5, 8, 10, 13);
        }
    }

    private static final class Tick extends Line {
        private final boolean on;
        private final int ink, paper, edge;

        Tick(Context c, boolean on) {
            super(c, 24);
            this.on = on;
            ink = Kit.ink(c);
            paper = Kit.bg(c);
            edge = outline(c);
        }

        @Override public void draw(Canvas canvas) {
            RectF r = new RectF(getBounds());
            r.inset(unit, unit);
            paint.setStyle(on ? Paint.Style.FILL : Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * unit);
            paint.setColor(on ? ink : edge);
            canvas.drawRoundRect(r, 8 * unit, 8 * unit, paint);
            if (!on) return;
            paint.setColor(paper);
            path(canvas, 7, 12.5f, 10.5f, 16, 17, 8.5f);
        }
    }
}
