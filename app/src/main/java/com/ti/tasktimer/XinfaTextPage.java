package com.ti.tasktimer;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ReplacementSpan;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.SpecReadback;
import com.ti.tasktimer.engine.block.SpecScope;
import com.ti.tasktimer.engine.block.TextVars;
import com.ti.tasktimer.engine.block.XinfaSpec;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 改一段文字或提示词（XINFA-BLOCKS 11.14）：上面预览，中间写，下面是能插入的变量。
 *
 * 输入框里存的就是原文（含 {s2.text}），只是把变量画成一小块大白话（「写一句理由：理由」），
 * 用户看不见代码，存的时候也不用换回来。引用跟着 id 走，积木挪位置、改字都不断。
 * 字数按原文算，和校验器同口径。
 */
final class XinfaTextPage {

    private static final Pattern VAR = Pattern.compile("\\{[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)?\\}");

    private final XinfaUi ui;
    private final XinfaSpec spec;
    private final String label;
    private final String def;
    private final int maxLen;
    /** 能插入的变量名（now、s2.text），按显示顺序；空＝这段不替换变量。 */
    private final List<String> vars;
    private final boolean prompt;
    private final boolean en = Strings.en();
    private final BlockRegistry reg = BlockRegistry.standard();
    private final SpecReadback rb = new SpecReadback(reg, en);

    private EditText in;
    private String text;

    /**
     * @param def 默认文字；没有默认的传 null
     */
    XinfaTextPage(XinfaUi ui, XinfaSpec spec, String label, String value, String def, int maxLen,
                  List<String> vars, boolean prompt) {
        this.ui = ui;
        this.spec = spec;
        this.label = label;
        this.text = value == null ? "" : value;
        this.def = def;
        this.maxLen = maxLen;
        this.vars = vars;
        this.prompt = prompt;
    }

    /** 现在写成了什么（原文）。 */
    String value() {
        return in == null ? text : in.getText().toString();
    }

    void build(LinearLayout col) {
        col.addView(ui.serif(label, 22));
        final boolean hasVars = !vars.isEmpty();
        final TextView preview = ui.tv("", 16, Ui.text(ui.a));
        if (hasVars) {
            col.addView(ui.section(Strings.xinfaPreview()));
            preview.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
            preview.setBackground(ui.box(Ui.muted(ui.a), android.graphics.Color.TRANSPARENT));
            col.addView(preview);
        }
        col.addView(ui.section(Strings.xinfaTextWrite()));
        if (prompt) col.addView(ui.note(Strings.xinfaPromptNotice()));
        in = ui.input(text, true);
        in.setTextColor(Ui.text(ui.a));
        final TextView count = ui.note("");
        final Runnable refresh = () -> {
            String t = value();
            int n = t.codePointCount(0, t.length());
            count.setText(Strings.xinfaTextCount(n, maxLen));
            count.setTextColor(n > maxLen ? Ui.accent(ui.a) : Ui.sub(ui.a));
            if (hasVars) preview.setText(preview(t));
        };
        chips(in.getText());
        in.setSelection(in.length()); // 直接点变量时插在最后，不是最前
        in.addTextChangedListener(new TextWatcher() {
            private boolean busy;
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (busy) return;
                busy = true;
                dropBroken(s);
                chips(s);
                busy = false;
                refresh.run();
            }
        });
        col.addView(in);
        col.addView(count);
        refresh.run();
        if (def != null) {
            col.addView(ui.button(Strings.xinfaTextDefault(), v -> {
                in.setText(def);
                in.setSelection(in.length());
            }));
        }
        if (hasVars) {
            col.addView(ui.section(Strings.xinfaInsertVar()));
            for (final String v : vars) {
                TextView t = ui.tv("＋ " + SpecScope.varLabel(reg, spec, v, en), 15, Ui.text(ui.a));
                t.setPadding(0, ui.dp(10), 0, ui.dp(10));
                t.setOnClickListener(x -> insert("{" + v + "}"));
                col.addView(t);
            }
        }
    }

    private void insert(String token) {
        int a = Math.max(0, Math.min(in.getSelectionStart(), in.getSelectionEnd()));
        int b = Math.max(a, Math.max(in.getSelectionStart(), in.getSelectionEnd()));
        in.getText().replace(a, b, token);
    }

    /** 预览：现在几点、名字、正文这些现在就有的填真的；要跑起来才有的写〔大白话〕。 */
    private String preview(String t) {
        Map<String, String> now = new HashMap<>();
        now.put("now", new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
        now.put("name", spec.name());
        now.put("body", spec.body());
        if (TimerState.isRunning(ui.a)) now.put("task", TimerState.taskTitle(ui.a));
        // 先换大白话再填真的：正文里要是有花括号，不会被再换一遍
        List<String> later = new ArrayList<>();
        for (String n : TextVars.names(t)) if (!now.containsKey(n)) later.add(n);
        Map<String, String> all = new HashMap<>(now);
        for (String n : later) all.put(n, rb.friendly("{" + n + "}", spec));
        String shown = TextVars.render(t, all);
        return shown.trim().isEmpty() ? Strings.xinfaEmptyText() : shown;
    }

    // ---------------- 变量画成一小块 ----------------

    private void chips(Editable s) {
        Matcher m = VAR.matcher(s.toString());
        while (m.find()) {
            String raw = m.group();
            String l = SpecScope.varLabel(reg, spec, raw.substring(1, raw.length() - 1), en);
            if (l == null) continue; // 不认识的照原样显示（TextVars 也是原样显示）
            if (s.getSpans(m.start(), m.end(), VarSpan.class).length > 0) continue;
            s.setSpan(new VarSpan(raw, l), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** 有的输入法退格一次只删一个字：小块缺了一角就整块删掉，不把半截代码露给用户。 */
    private static void dropBroken(Editable s) {
        for (VarSpan v : s.getSpans(0, s.length(), VarSpan.class)) {
            int a = s.getSpanStart(v);
            int b = s.getSpanEnd(v);
            if (a < 0 || b < 0 || s.subSequence(a, b).toString().equals(v.raw)) continue;
            s.removeSpan(v);
            if (b > a) s.delete(a, b);
        }
    }

    private final class VarSpan extends ReplacementSpan {
        final String raw;
        final String shown;

        VarSpan(String raw, String shown) {
            this.raw = raw;
            this.shown = shown;
        }

        @Override public int getSize(Paint p, CharSequence t, int start, int end, Paint.FontMetricsInt fm) {
            if (fm != null) p.getFontMetricsInt(fm);
            return Math.round(p.measureText(shown)) + ui.dp(12);
        }

        @Override public void draw(Canvas c, CharSequence t, int start, int end, float x, int top, int y,
                                   int bottom, Paint p) {
            int old = p.getColor();
            Paint.FontMetrics fm = p.getFontMetrics();
            float w = p.measureText(shown) + ui.dp(12);
            p.setColor(Ui.line(ui.a));
            c.drawRoundRect(new RectF(x + ui.dp(1), y + fm.ascent, x + w - ui.dp(1), y + fm.descent),
                    ui.dp(6), ui.dp(6), p);
            p.setColor(Ui.text(ui.a));
            c.drawText(shown, x + ui.dp(6), y, p);
            p.setColor(old);
        }
    }
}
