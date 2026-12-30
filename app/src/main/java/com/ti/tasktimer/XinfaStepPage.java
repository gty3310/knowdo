package com.ti.tasktimer;

import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;
import com.ti.tasktimer.engine.block.Param;
import com.ti.tasktimer.engine.block.SpecEdit;
import com.ti.tasktimer.engine.block.SpecException;
import com.ti.tasktimer.engine.block.SpecReadback;
import com.ti.tasktimer.engine.block.SpecScope;
import com.ti.tasktimer.engine.block.SpecStep;
import com.ti.tasktimer.engine.block.TextSlot;
import com.ti.tasktimer.engine.block.XinfaSpec;
import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 改一块积木（XINFA-BLOCKS 11.14）：参数按 Param 的类型画控件，文字和提示词点开进文字页，
 * 「如果」的条件三段选（哪一块的哪个结果、怎么比、比什么）。每改一项就落进草稿副本。
 */
final class XinfaStepPage {

    interface Change { void run(SpecEdit e) throws SpecException; }

    interface Host {
        /** 改草稿副本：记撤销、随手存、重画。 */
        void change(Change c);
        /** 打开文字页。slot 见 XinfaEditActivity.TextTarget。 */
        void openText(XinfaEditActivity.TextTarget t);
        void tryStep(String stepId);
        /** 这一块没填好的地方（大白话）。 */
        List<String> issuesOf(String stepId);
    }

    private static final String[] OPS_NUM = {"==", "!=", "<", "<=", ">", ">="};
    private static final String[] OPS_EQ = {"==", "!="};

    private final XinfaUi ui;
    private final Host host;
    private final XinfaSpec spec;
    private final SpecStep step;
    private final BlockDef d;
    private final BlockRegistry reg = BlockRegistry.standard();
    private final boolean en = Strings.en();
    private final SpecReadback rb = new SpecReadback(reg, en);
    private final SpecEdit.Pos at;

    XinfaStepPage(XinfaUi ui, Host host, XinfaSpec spec, SpecStep step) {
        this.ui = ui;
        this.host = host;
        this.spec = spec;
        this.step = step;
        this.d = reg.get(step.block());
        this.at = SpecScope.posOf(spec, step.id());
    }

    void build(LinearLayout col) {
        if (d == null) {
            col.addView(ui.warn(Strings.xinfaNeedsUpdate()));
            return;
        }
        boolean isIf = FlowBlocks.IF.equals(d.id);
        col.addView(ui.serif(SpecScope.blockName(reg, spec, step, en), 22));
        TextView say = ui.tv(isIf ? rb.condition(step, spec) : rb.step(step, spec), 14, Ui.text(ui.a));
        say.setPadding(0, ui.dp(6), 0, ui.dp(4));
        col.addView(say);
        for (String i : host.issuesOf(step.id())) col.addView(ui.warn(i));
        if (SpecScope.looksOnlyOnce(spec, step)) col.addView(ui.note(Strings.xinfaOnlyOnceHint()));
        String off = Strings.xinfaOffline(d.offline.name());
        if (off != null) col.addView(ui.note(off));

        if (isIf) {
            condition(col);
            return;
        }
        if (!d.params().isEmpty()) {
            col.addView(ui.section(Strings.xinfaParams()));
            for (Param p : d.params()) param(col, p);
        }
        if (FlowBlocks.LOGIC.equals(d.id)) {
            logicConds(col);
            return;
        }
        List<TextSlot> slots = shownTexts();
        if (!slots.isEmpty() || d.hasPrompt()) col.addView(ui.section(Strings.xinfaWords()));
        for (final TextSlot t : slots) {
            textRow(col, Strings.xinfaTextKey(t.key), d.textValue(step, t.key, en),
                    XinfaEditActivity.TextTarget.text(step.id(), t.key));
        }
        if (d.hasPrompt()) {
            textRow(col, Strings.xinfaPromptLabel(), step.prompt() != null ? step.prompt() : d.prompt,
                    XinfaEditActivity.TextTarget.prompt(step.id()));
        }
        if (d.params().isEmpty() && slots.isEmpty() && !d.hasPrompt()) {
            col.addView(ui.note(Strings.xinfaNothingToSet()));
        }
        if (d.id.startsWith("ui.")) {
            col.addView(ui.button(Strings.xinfaTry(), v -> host.tryStep(step.id())));
        }
    }

    /** 选项按钮只列前几个：选了 2 个选项就不出第 3、第 4 个的字。 */
    private List<TextSlot> shownTexts() {
        List<TextSlot> out = new ArrayList<>();
        int n = SpecScope.answerCount(d, step);
        for (TextSlot t : d.texts()) {
            if ("ui.options".equals(d.id) && t.key.matches("o[1-4]") && t.key.charAt(1) - '0' > n) continue;
            out.add(t);
        }
        return out;
    }

    private void textRow(LinearLayout col, String label, String value, XinfaEditActivity.TextTarget target) {
        LinearLayout r = ui.column();
        r.setPadding(0, ui.dp(8), 0, ui.dp(8));
        r.addView(ui.note(label));
        String shown = rb.friendly(value, spec);
        r.addView(ui.tv(shown.trim().isEmpty() ? Strings.xinfaEmptyText() : shown, 15,
                shown.trim().isEmpty() ? Ui.sub(ui.a) : Ui.text(ui.a)));
        r.setOnClickListener(v -> host.openText(target));
        col.addView(r);
    }

    // ---------------- 参数 ----------------

    private void set(String name, Object v) {
        host.change(e -> e.setParam(step.id(), name, v));
    }

    private void param(LinearLayout col, final Param p) {
        final String label = en ? p.en : p.zh;
        final Object v = d.value(step, p.name);
        final String shown = p.display(v, en);
        if (FlowBlocks.CHAIN.equals(d.id) && "target".equals(p.name)) {
            chainTarget(col, label, String.valueOf(v));
            return;
        }
        switch (p.type) {
            case INT:
            case MINUTES:
            case SECONDS:
            case PERCENT: {
                Integer n = Param.asInt(v);
                if (n == null) n = Param.asInt(p.def);
                ui.stepper(col, label, n, p.min, p.max, Math.max(1, p.step), shown, x -> set(p.name, x));
                break;
            }
            case TIME:
                ui.valueRow(col, label, shown, x -> ui.askTime(shown, t -> set(p.name, t)));
                break;
            case BOOL: {
                LinearLayout r = ui.row();
                r.addView(ui.grow(ui.tv(label, 14, Ui.text(ui.a))));
                Switch sw = new Switch(ui.a);
                sw.setChecked(Boolean.TRUE.equals(v));
                sw.setContentDescription(label);
                sw.setOnCheckedChangeListener((b, on) -> set(p.name, on));
                r.addView(sw);
                col.addView(r);
                break;
            }
            case CHOICE: {
                final String[] labels = new String[p.choiceCount()];
                int cur = -1;
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = p.display(p.choiceValue(i), en);
                    if (p.choiceValue(i).equals(v)) cur = i;
                }
                final int now = cur;
                ui.valueRow(col, label, shown, x -> ui.pick(label, labels, now, i -> set(p.name, p.choiceValue(i))));
                break;
            }
            case WEEKDAYS:
                ui.valueRow(col, label, shown, x -> askDays(label, String.valueOf(v), p.name));
                break;
            case VAR:
                ui.valueRow(col, label, shown, x -> ui.askText(label, shown, p.max, false, t -> set(p.name, t)));
                break;
            case TEXT:
            default: {
                String nice = rb.friendly(shown, spec);
                final boolean refs = !SpecScope.refs(reg, spec, at).isEmpty();
                ui.valueRow(col, label, nice.isEmpty() ? Strings.xinfaEmptyText() : nice, x -> {
                    // 前面有结果能用时进文字页，能插「用前面的结果」；没有就一个小框写完
                    if (refs) host.openText(XinfaEditActivity.TextTarget.param(step.id(), p.name));
                    else ui.askText(label, shown, p.max, p.min == 0, t -> set(p.name, t));
                });
                break;
            }
        }
    }

    /** 「接着跑另一条心法」选哪一条：列出别的心法的名字，不让用户填 id（4e）。 */
    private void chainTarget(LinearLayout col, final String label, String cur) {
        final List<XinfaSpec> others = new ArrayList<>();
        for (String b : new String[] {com.ti.tasktimer.engine.block.BuiltinSpecs.PRECLASS,
                com.ti.tasktimer.engine.block.BuiltinSpecs.NIGHT}) {
            XinfaSpec x = XinfaBlocks.spec(ui.a, b);
            if (x != null) others.add(x);
        }
        for (XinfaSpec x : XinfaBlocks.userSpecs(ui.a)) if (!x.id().equals(spec.id())) others.add(x);
        if (others.isEmpty()) {
            col.addView(ui.note(Strings.xinfaChainNone()));
            return;
        }
        final String[] names = new String[others.size()];
        int sel = -1;
        for (int i = 0; i < names.length; i++) {
            XinfaSpec x = others.get(i);
            names[i] = x.name().isEmpty() ? Xinfa.nameOf(ui.a, x.id()) : x.name();
            if (x.id().equals(cur)) sel = i;
        }
        final int now = sel;
        ui.valueRow(col, label, sel < 0 ? Strings.xinfaChainPick() : names[sel],
                x -> ui.pick(label, names, now, i -> set("target", others.get(i).id())));
    }

    private void askDays(String label, String value, final String name) {
        final boolean[] on = new boolean[7];
        String[] names = new String[7];
        for (int i = 0; i < 7; i++) {
            on[i] = value.indexOf('1' + i) >= 0;
            names[i] = Strings.xinfaWeekday(i + 1);
        }
        new AlertDialog.Builder(ui.a)
                .setTitle(label)
                .setMultiChoiceItems(names, on, (dlg, i, checked) -> on[i] = checked)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dlg, w) -> {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < 7; i++) if (on[i]) b.append((char) ('1' + i));
                    if (b.length() == 0) {
                        android.widget.Toast.makeText(ui.a, Strings.xinfaPickOneDay(),
                                android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        set(name, b.toString());
                    }
                })
                .show();
    }

    // ---------------- 「如果」的条件 ----------------

    private static void put(CondSink sink, String ref, String op, Object value) {
        try {
            sink.put(new JSONObject().put("ref", ref).put("op", op).put("value", value));
        } catch (JSONException e) {
            android.util.Log.w("XinfaStepPage", "bad when", e);
        }
    }

    /** 选了一个结果后先填一个说得通的比法，用户再改。 */
    static JSONObject defaultWhen(SpecScope.Ref r) throws JSONException {
        JSONObject w = new JSONObject().put("ref", r.key()).put("op", "==");
        switch (r.output.type) {
            case BOOL: return w.put("value", true);
            case NUMBER: return "choice".equals(r.output.name) ? w.put("value", 1) : w.put("op", ">=").put("value", 1);
            case TIME: return w.put("op", ">=").put("value", "22:00");
            case TEXT:
            default: return w.put("value", "");
        }
    }

    /** 改条件的落点：「如果」写 when，「并且 / 或者」写 conds 里的某一个。 */
    private interface CondSink { void put(JSONObject w); }

    private void condition(LinearLayout col) {
        col.addView(ui.section(Strings.xinfaCondTitle()));
        condEditor(col, step.when(), w -> host.change(e -> e.setWhen(step.id(), w)));
    }

    /** 「并且 / 或者」的几个条件（4d）：每个三段选，能删，最多 FlowBlocks.MAX_CONDS 个。 */
    private void logicConds(LinearLayout col) {
        final List<JSONObject> cs = step.conds();
        final List<SpecScope.Ref> refs = SpecScope.refs(reg, spec, at);
        for (int i = 0; i < cs.size(); i++) {
            final int idx = i;
            col.addView(ui.section(Strings.xinfaCondN(i + 1)));
            condEditor(col, cs.get(i), w -> host.change(e -> e.setConds(step.id(), replaced(cs, idx, w))));
            if (cs.size() > 1) {
                col.addView(ui.button(Strings.xinfaCondRemove(), v ->
                        host.change(e -> e.setConds(step.id(), replaced(cs, idx, null)))));
            }
        }
        if (cs.size() < FlowBlocks.MAX_CONDS && !refs.isEmpty()) {
            col.addView(ui.button("＋ " + Strings.xinfaCondAdd(), v -> {
                try {
                    final JSONObject nw = defaultWhen(refs.get(refs.size() - 1));
                    host.change(e -> e.setConds(step.id(), replaced(cs, cs.size(), nw)));
                } catch (JSONException e) {
                    android.util.Log.w("XinfaStepPage", "bad cond", e);
                }
            }));
        }
    }

    /** cs 里第 i 个换成 w（w 为 null＝删掉；i 等于长度＝加在最后）。 */
    private static org.json.JSONArray replaced(List<JSONObject> cs, int i, JSONObject w) {
        org.json.JSONArray a = new org.json.JSONArray();
        for (int k = 0; k < cs.size(); k++) {
            if (k == i) {
                if (w != null) a.put(w);
            } else {
                a.put(cs.get(k));
            }
        }
        if (i >= cs.size() && w != null) a.put(w);
        return a;
    }

    private void condEditor(LinearLayout col, JSONObject w, final CondSink sink) {
        final List<SpecScope.Ref> refs = SpecScope.refs(reg, spec, at);
        if (refs.isEmpty()) {
            col.addView(ui.note(Strings.xinfaPlaceProblem(SpecScope.Problem.NOTHING_TO_TEST.name(), "")));
            return;
        }
        String ref = w == null ? "" : w.optString("ref", "");
        SpecScope.Ref cur = null;
        final String[] labels = new String[refs.size()];
        int idx = -1;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = SpecScope.varLabel(reg, spec, refs.get(i).key(), en);
            if (refs.get(i).key().equals(ref)) {
                cur = refs.get(i);
                idx = i;
            }
        }
        final int now = idx;
        ui.valueRow(col, Strings.xinfaCondWhich(),
                cur != null ? labels[idx] : ref.isEmpty() ? Strings.xinfaCondPick() : Strings.xinfaBrokenRef(),
                v -> ui.pick(Strings.xinfaCondWhich(), labels, now, i -> {
                    try {
                        sink.put(defaultWhen(refs.get(i)));
                    } catch (JSONException e) {
                        android.util.Log.w("XinfaStepPage", "bad when", e);
                    }
                }));
        if (cur == null) return;
        final String key = ref;
        final String op = w.optString("op", "==");
        final Object value = w.opt("value");
        final Output o = cur.output;
        if (o.type == Output.Type.BOOL) {
            // 是非题只给「是 / 否」
            boolean yes = Boolean.TRUE.equals(value) == "==".equals(op);
            String zh = en ? o.en : o.zh;
            String[] yn = {zh, Strings.xinfaNot(zh)};
            ui.valueRow(col, Strings.xinfaCondIs(), yn[yes ? 0 : 1],
                    v -> ui.pick(Strings.xinfaCondIs(), yn, yes ? 0 : 1, i -> put(sink, key, "==", i == 0)));
            return;
        }
        final int answers = "choice".equals(o.name) ? SpecScope.answerCount(cur.block, cur.step) : 0;
        final String[] ops = o.type == Output.Type.TEXT || answers > 0 ? OPS_EQ : OPS_NUM;
        String[] words = new String[ops.length];
        int opAt = -1;
        for (int i = 0; i < ops.length; i++) {
            words[i] = Strings.xinfaOp(ops[i]);
            if (ops[i].equals(op)) opAt = i;
        }
        final int opNow = opAt;
        ui.valueRow(col, Strings.xinfaCondHow(), opAt < 0 ? Strings.xinfaCondPick() : words[opAt],
                v -> ui.pick(Strings.xinfaCondHow(), words, opNow, i -> put(sink, key, ops[i], value)));
        final String title = Strings.xinfaCondWhat();
        String shown = value == null ? "" : String.valueOf(value);
        if (answers > 0) {
            final String[] opts = new String[answers];
            for (int i = 0; i < answers; i++) {
                opts[i] = (i + 1) + "  " + rb.friendly(
                        SpecScope.answerText(cur.block, cur.step, o, i + 1, en), spec);
            }
            Integer n = Param.asInt(value);
            final int sel = n == null || n < 1 || n > answers ? -1 : n - 1;
            ui.valueRow(col, title, sel < 0 ? Strings.xinfaCondPick() : opts[sel],
                    v -> ui.pick(title, opts, sel, i -> put(sink, key, op, i + 1)));
        } else if (o.type == Output.Type.NUMBER) {
            Integer n = Param.asInt(value);
            ui.valueRow(col, title, shown, v -> ui.askNumber(title, n == null ? 0 : n, -1_000_000, 1_000_000,
                    x -> put(sink, key, op, x)));
        } else if (o.type == Output.Type.TIME) {
            ui.valueRow(col, title, shown, v -> ui.askTime(shown, t -> put(sink, key, op, t)));
        } else {
            ui.valueRow(col, title, shown.isEmpty() ? Strings.xinfaEmptyText() : shown,
                    v -> ui.askText(title, shown, 100, true, t -> put(sink, key, op, t)));
        }
    }

    /** 这个位置的文字里能插哪些变量：全局的几个，加前面积木的结果。 */
    static List<String> varsAt(XinfaSpec spec, String stepId, boolean globals) {
        List<String> out = new ArrayList<>();
        if (globals) Collections.addAll(out, SpecScope.GLOBALS);
        for (SpecScope.Ref r : SpecScope.refs(BlockRegistry.standard(), spec, SpecScope.posOf(spec, stepId))) {
            // 「成立 / 过关」这种是非结果放进文字里没有意义，只给「如果」用
            if (r.output.type != Output.Type.BOOL) out.add(r.key());
        }
        return out;
    }
}
