package com.ti.tasktimer;

import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.SpecEdit;
import com.ti.tasktimer.engine.block.SpecException;
import com.ti.tasktimer.engine.block.SpecReadback;
import com.ti.tasktimer.engine.block.SpecScope;
import com.ti.tasktimer.engine.block.XinfaSpec;

import java.util.Locale;

/**
 * 积木库（XINFA-BLOCKS 11.14）：按 12 类分组，能搜名字；这个位置放不了的置灰、写原因。
 * 只列执行代码做好了的（BlockDef.ready），看得见的每一块都真的能用。
 */
final class XinfaLibrary {

    interface Pick { void on(BlockDef d); }

    private final XinfaUi ui;
    private final XinfaSpec spec;
    private final SpecEdit.Pos at;
    private final Pick pick;
    private final BlockRegistry reg = BlockRegistry.standard();

    XinfaLibrary(XinfaUi ui, XinfaSpec spec, SpecEdit.Pos at, Pick pick) {
        this.ui = ui;
        this.spec = spec;
        this.at = at;
        this.pick = pick;
    }

    void build(LinearLayout col) {
        final LinearLayout list = ui.column();
        EditText find = ui.input("", false);
        find.setHint(Strings.xinfaLibSearch());
        find.setSingleLine(true);
        find.setTextColor(Ui.text(ui.a));
        find.setHintTextColor(Ui.sub(ui.a));
        find.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { fill(list, s.toString()); }
        });
        col.addView(find);
        col.addView(list);
        fill(list, "");
    }

    private void fill(LinearLayout list, String query) {
        list.removeAllViews();
        String q = query.trim().toLowerCase(Locale.ROOT);
        boolean triggers = "triggers".equals(at.list);
        boolean any = false;
        for (BlockDef.Category c : BlockDef.Category.values()) {
            // 「什么时候」只列触发；「然后」里触发排最后（置灰写明放哪），免得一进来先看到一排灰的
            if (triggers != (c == BlockDef.Category.TRIGGER)) continue;
            any |= group(list, c, q);
        }
        if (!triggers) any |= group(list, BlockDef.Category.TRIGGER, q);
        if (!any) list.addView(ui.note(Strings.xinfaLibNone()));
    }

    private boolean group(LinearLayout list, BlockDef.Category c, String q) {
        boolean any = false;
        for (BlockDef d : reg.all()) {
            if (d.category != c || !d.ready) continue;
            if (!q.isEmpty() && !(d.nameZh + " " + d.nameEn).toLowerCase(Locale.ROOT).contains(q)) continue;
            if (!any) list.addView(ui.section(Strings.en() ? c.en : c.zh));
            any = true;
            list.addView(rowOf(d));
        }
        return any;
    }

    private LinearLayout rowOf(final BlockDef d) {
        final SpecScope.Problem p = SpecScope.placeProblem(reg, spec, at, d);
        LinearLayout card = ui.card();
        card.addView(ui.tv(d.name(Strings.en()), 16, Ui.text(ui.a)));
        String say = example(d);
        if (p == null && !say.equals(d.name(Strings.en()))) card.addView(ui.tv(say, 13, Ui.sub(ui.a)));
        StringBuilder needs = new StringBuilder();
        if (d.permission != null) needs.append(Strings.xinfaLibPerm(Strings.xinfaPermName(d.permission)));
        String off = Strings.xinfaOffline(d.offline.name());
        if (off != null) {
            if (needs.length() > 0) needs.append(Strings.en() ? "; " : "；");
            needs.append(off);
        }
        if (needs.length() > 0) card.addView(ui.note(needs.toString()));
        if (p != null) {
            final String why = Strings.xinfaPlaceProblem(p.name(), needName(d));
            for (int i = 0; i < card.getChildCount(); i++) card.getChildAt(i).setAlpha(0.45f);
            card.addView(ui.note(why));
            card.setOnClickListener(v -> Toast.makeText(ui.a, why, Toast.LENGTH_SHORT).show());
        } else {
            card.setOnClickListener(v -> pick.on(d));
        }
        return card;
    }

    private String needName(BlockDef d) {
        BlockDef n = reg.get(d.needs);
        return n == null ? "" : n.name(Strings.en());
    }

    /** 一句话说明：用默认参数填好的那句回读。 */
    private String example(BlockDef d) {
        // 「如果」单独念没有内容
        if (com.ti.tasktimer.engine.block.blocks.FlowBlocks.IF.equals(d.id)) return d.name(Strings.en());
        try {
            XinfaSpec one = XinfaSpec.parse("{\"steps\":[{\"id\":\"x\",\"b\":\"" + d.id + "\"}]}");
            return new SpecReadback(reg, Strings.en()).step(one.steps().get(0), one);
        } catch (SpecException e) {
            return d.name(Strings.en());
        }
    }
}
