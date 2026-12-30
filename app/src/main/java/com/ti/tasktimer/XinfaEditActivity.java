package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.DragEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.BuiltinSpecs;
import com.ti.tasktimer.engine.block.Param;
import com.ti.tasktimer.engine.block.SpecEdit;
import com.ti.tasktimer.engine.block.SpecException;
import com.ti.tasktimer.engine.block.SpecHistory;
import com.ti.tasktimer.engine.block.SpecReadback;
import com.ti.tasktimer.engine.block.SpecScope;
import com.ti.tasktimer.engine.block.SpecStep;
import com.ti.tasktimer.engine.block.SpecTemplates;
import com.ti.tasktimer.engine.block.SpecValidator;
import com.ti.tasktimer.engine.block.TextSlot;
import com.ti.tasktimer.engine.block.XinfaSpec;
import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 心法编辑器（XINFA-BLOCKS 11.14，第 4 步 4b）：竖链一页，点一块进参数页、点文字进文字页、「加一块」进积木库。
 *
 * - 所有改动只动草稿副本（SpecEdit），每改一下存一份到 XinfaDrafts；按「保存」才写进 specs
 * - 存、开、关一律走 XinfaSaver（锁、过门、没填好都在那里说明白）
 * - 4c：长按拖动（和上下移走同一个 SpecEdit.move）、历史版本页（退回就是存一个新版，照样校验、过门）、从模板新建
 * - lock_while 没有逃生口前不在这里开放（#41 复查），原来写了的原样留着
 */
public class XinfaEditActivity extends Activity implements XinfaStepPage.Host {

    private static final String EXTRA_ID = "xinfa_id";
    private static final String TAG = "XinfaEdit";
    private static final int NAME_MAX = 20;
    private static final int BODY_MAX = 2000;

    /** 文字页改的是哪一段。 */
    static final class TextTarget {
        final String step;  // null＝心法文字
        final String bag;   // "t" / "p" / "prompt" / "body"
        final String key;

        private TextTarget(String step, String bag, String key) {
            this.step = step;
            this.bag = bag;
            this.key = key;
        }

        static TextTarget body() { return new TextTarget(null, "body", null); }

        static TextTarget text(String step, String key) { return new TextTarget(step, "t", key); }

        static TextTarget param(String step, String name) { return new TextTarget(step, "p", name); }

        static TextTarget prompt(String step) { return new TextTarget(step, "prompt", null); }
    }

    private enum Page { CHAIN, STEP, TEXT, LIBRARY, HISTORY }

    private final XinfaUi ui = new XinfaUi(this);
    private final BlockRegistry reg = BlockRegistry.standard();
    private ScrollView scroll;
    private LinearLayout col;

    private String id;
    /** 打开时库里那版的 rev；新建的为 0。 */
    private int base;
    /** 打开时库里那版（和 SpecEdit.json() 同一种写法，拿来比有没有改过）。 */
    private String saved;
    private boolean isNew;
    /** 这次是接着上回没存的改。 */
    private boolean resumed;
    private SpecEdit edit;

    private Page page = Page.CHAIN;
    private String stepId;
    private TextTarget textTarget;
    private XinfaTextPage textPage;
    private SpecEdit.Pos addAt;
    private int chainScroll;
    /** 正在拖的那一块；没在拖为 null。 */
    private String dragId;
    /** 这次保存记成什么原因：退回存的记 revert，别的改动一律 user_edit。 */
    private String saveWhy = "user_edit";

    // ---------------- 打开 ----------------

    static void open(Context c, String id) {
        c.startActivity(new Intent(c, XinfaEditActivity.class).putExtra(EXTRA_ID, id));
    }

    /** 新建一条空白的。满了就说明白，不开。 */
    static void create(Activity a) {
        if (full(a)) return;
        String id = XinfaBlocks.newSpecId();
        try {
            // 先放一份草稿副本：被系统杀掉再进来认得出这个 id
            XinfaDrafts.put(a, id, BuiltinSpecs.blank(id, Strings.xinfaNewName()), 0);
        } catch (SpecException e) {
            Log.w(TAG, "blank failed", e);
            return;
        }
        open(a, id);
    }

    /** 复制一条自建的，进编辑器，还没存。 */
    static void copy(Activity a, XinfaSpec from) {
        if (full(a)) return;
        String id = XinfaBlocks.newSpecId();
        try {
            XinfaDrafts.put(a, id, BuiltinSpecs.copyOf(from, id, Strings.xinfaCopyName(from.name())), 0);
        } catch (SpecException e) {
            Log.w(TAG, "copy failed", e);
            return;
        }
        open(a, id);
    }

    /** 从模板新建（11.14）：拷一份、换新 id、草稿，进编辑器，还没存。 */
    static void fromTemplate(Activity a, String key) {
        if (full(a)) return;
        SpecTemplates.Template t = SpecTemplates.byKey(key);
        if (t == null) return;
        String id = XinfaBlocks.newSpecId();
        // 课前自勉、晚间收束用软件里那两条的原文，和自带的一样
        String body = null;
        if (SpecTemplates.PRECLASS.equals(key) || SpecTemplates.NIGHT.equals(key)) {
            Xinfa.Item it = Xinfa.byId(SpecTemplates.PRECLASS.equals(key) ? BuiltinSpecs.PRECLASS : BuiltinSpecs.NIGHT);
            if (it != null) body = it.bodyZh;
        }
        try {
            XinfaDrafts.put(a, id, SpecTemplates.make(key, id, t.name(Strings.en()), body), 0);
        } catch (SpecException e) {
            Log.w(TAG, "template failed: " + key, e);
            return;
        }
        open(a, id);
    }

    private static boolean full(Activity a) {
        if (XinfaBlocks.userSpecs(a).size() + XinfaDrafts.unsaved(a).size() < BlockRegistry.MAX_USER_SPECS) return false;
        Toast.makeText(a, Strings.xinfaSaveError(XinfaBlocks.ERR_TOO_MANY, BlockRegistry.MAX_USER_SPECS),
                Toast.LENGTH_LONG).show();
        return true;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Strings.init(this);
        id = getIntent().getStringExtra(EXTRA_ID);
        if (!load()) {
            toast(Strings.xinfaSaveError("not_found", 0));
            finish();
            return;
        }
        if (XinfaBlocks.check(spec()).needsUpdate()) {
            // 新版软件写的：这里看不全，改了会弄丢，整条不让改（5.4）
            toast(Strings.xinfaNeedsUpdate());
            finish();
            return;
        }
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.bg(this));
        scroll.setFillViewport(true);
        col = ui.column();
        col.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(40));
        scroll.addView(col);
        setContentView(scroll);
        render();
    }

    private boolean load() {
        if (id == null) return false;
        XinfaSpec s = XinfaBlocks.spec(this, id);
        XinfaDrafts.Draft d = XinfaDrafts.get(this, id);
        if (s == null && d == null) return false;
        try {
            isNew = s == null;
            // 新建的拿空白那份当「没改过」：什么都没加就退出时不用问
            String origin = s != null ? s.toJson() : BuiltinSpecs.blank(id, Strings.xinfaNewName());
            saved = new SpecEdit(origin).json();
            base = d != null ? d.base : s.rev();
            // 草稿副本只认改过的内容；开着关着以库里现在的为准（存了草稿以后可能在列表上拨过）
            String json = d != null ? d.json : origin;
            if (d != null && s != null) json = new JSONObject(json).put("mode", s.mode()).toString();
            edit = new SpecEdit(json);
            resumed = !isNew && d != null && dirty();
            return true;
        } catch (SpecException | org.json.JSONException e) {
            Log.w(TAG, "load failed: " + id, e);
            return false;
        }
    }

    // ---------------- 草稿副本 ----------------

    private XinfaSpec spec() {
        try {
            return XinfaSpec.parse(edit.json());
        } catch (SpecException e) {
            // SpecEdit 只增删合法的步骤，不会解析不出来；真出了就让崩溃报告看见
            throw new IllegalStateException(e);
        }
    }

    private boolean dirty() {
        return !saved.equals(edit.json());
    }

    private void keep() {
        if (dirty()) XinfaDrafts.put(this, id, edit.json(), base);
        else if (!isNew) XinfaDrafts.clear(this, id);
    }

    @Override
    public void change(XinfaStepPage.Change c) {
        saveWhy = "user_edit";
        try {
            c.run(edit);
        } catch (SpecException e) {
            Log.w(TAG, "edit failed", e);
            toast(Strings.xinfaSaveError(String.valueOf(e.getMessage()), 0));
        }
        keep();
        render();
    }

    /** 把文字页上写的落进草稿副本；没变就不动（不多占一步撤销）。 */
    private void commitText() {
        if (page != Page.TEXT || textPage == null) return;
        String v = textPage.value();
        XinfaSpec s = spec();
        TextTarget t = textTarget;
        SpecStep st = t.step == null ? null : SpecScope.find(s, t.step);
        try {
            if (t.step == null) {
                if (!v.equals(s.body())) edit.setField("body", v);
            } else if (st == null) {
                return;
            } else {
                BlockDef d = reg.get(st.block());
                if ("t".equals(t.bag)) {
                    String now = d.textValue(st, t.key, Strings.en());
                    if (!v.equals(now)) edit.setText(t.step, t.key, v.equals(d.text(t.key).def(Strings.en())) ? null : v);
                } else if ("p".equals(t.bag)) {
                    if (!v.equals(d.value(st, t.key))) edit.setParam(t.step, t.key, v);
                } else {
                    String now = st.prompt() != null ? st.prompt() : d.prompt;
                    // 清空＝用默认的：没有提示词的 AI 不知道该干什么
                    if (!v.equals(now)) edit.setPrompt(t.step, v.trim().isEmpty() || v.equals(d.prompt) ? null : v);
                }
            }
        } catch (SpecException e) {
            Log.w(TAG, "commit text failed", e);
            toast(Strings.xinfaSaveError(String.valueOf(e.getMessage()), 0));
        }
        keep();
    }

    @Override
    protected void onPause() {
        // 写到一半切出去、被系统杀掉，文字也要在
        if (edit != null) commitText();
        super.onPause();
    }

    // ---------------- 翻页 ----------------

    private void go(Page p) {
        if (page == Page.CHAIN && p != Page.CHAIN) chainScroll = scroll.getScrollY();
        page = p;
        render();
        final int y = p == Page.CHAIN ? chainScroll : 0;
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    @Override
    public void onBackPressed() {
        switch (page) {
            case TEXT:
                commitText();
                textPage = null;
                go(textTarget.step == null ? Page.CHAIN : Page.STEP);
                break;
            case STEP:
            case LIBRARY:
            case HISTORY:
                go(Page.CHAIN);
                break;
            case CHAIN:
            default:
                leave();
                break;
        }
    }

    /** 退出：有没存的改动就问一句（11.14）。 */
    private void leave() {
        if (!dirty()) {
            XinfaDrafts.clear(this, id);
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.xinfaLeaveTitle())
                .setPositiveButton(Strings.xinfaSave(), (d, w) -> save(null))
                .setNegativeButton(Strings.xinfaDiscard(), (d, w) -> {
                    XinfaDrafts.clear(this, id);
                    finish();
                })
                .setNeutralButton(Strings.xinfaKeepEditing(), null)
                .show();
    }

    private void render() {
        col.removeAllViews();
        XinfaSpec s = spec();
        if (page == Page.STEP) {
            SpecStep st = SpecScope.find(s, stepId);
            if (st == null) page = Page.CHAIN;
            else {
                back(Strings.xinfaBackToChain());
                new XinfaStepPage(ui, this, s, st).build(col);
                col.addView(ui.button(Strings.xinfaOk(), v -> onBackPressed()));
                return;
            }
        }
        if (page == Page.HISTORY) {
            history();
            return;
        }
        if (page == Page.LIBRARY) {
            back(Strings.xinfaBackToChain());
            col.addView(ui.serif("triggers".equals(addAt.list) ? Strings.xinfaAddTrigger() : Strings.xinfaAddStep(), 22));
            new XinfaLibrary(ui, s, addAt, this::addBlock).build(col);
            return;
        }
        if (page == Page.TEXT) {
            textPage = makeTextPage(s, textTarget);
            if (textPage != null) {
                back(Strings.xinfaBack());
                textPage.build(col);
                col.addView(ui.button(Strings.xinfaOk(), v -> onBackPressed()));
                return;
            }
            page = Page.CHAIN;
        }
        chain(s);
    }

    private void back(String label) {
        TextView b = ui.tv("‹ " + label, 15, Ui.sub(this));
        b.setPadding(0, 0, 0, ui.dp(10));
        b.setOnClickListener(v -> onBackPressed());
        col.addView(b);
    }

    private void toast(String t) {
        Toast.makeText(this, t, Toast.LENGTH_LONG).show();
    }

    // ---------------- 文字页 ----------------

    @Override
    public void openText(TextTarget t) {
        textTarget = t;
        go(Page.TEXT);
    }

    private XinfaTextPage makeTextPage(XinfaSpec s, TextTarget t) {
        if (t.step == null) {
            // 正文不替换变量（替换只做一遍，11.6），所以不给插
            return new XinfaTextPage(ui, s, Strings.xinfaBodyLabel(), s.body(), null, BODY_MAX,
                    Collections.<String>emptyList(), false);
        }
        SpecStep st = SpecScope.find(s, t.step);
        BlockDef d = st == null ? null : reg.get(st.block());
        if (d == null) return null;
        if ("t".equals(t.bag)) {
            TextSlot slot = d.text(t.key);
            return new XinfaTextPage(ui, s, Strings.xinfaTextKey(t.key), d.textValue(st, t.key, Strings.en()),
                    slot.def(Strings.en()), slot.maxLen, XinfaStepPage.varsAt(s, t.step, true), false);
        }
        if ("p".equals(t.bag)) {
            Param p = d.param(t.key);
            return new XinfaTextPage(ui, s, Strings.en() ? p.en : p.zh, String.valueOf(d.value(st, t.key)),
                    String.valueOf(p.def), p.max, XinfaStepPage.varsAt(s, t.step, false), false);
        }
        return new XinfaTextPage(ui, s, Strings.xinfaPromptLabel(), st.prompt() != null ? st.prompt() : d.prompt,
                d.prompt, d.promptMaxLen, XinfaStepPage.varsAt(s, t.step, true), true);
    }

    // ---------------- 竖链 ----------------

    private void chain(XinfaSpec s) {
        LinearLayout top = ui.row();
        TextView b = ui.grow(ui.tv("‹ " + Strings.xinfaTitle(), 15, Ui.sub(this)));
        b.setOnClickListener(v -> leave());
        top.addView(b);
        Button undo = ui.button(Strings.xinfaUndo(), v -> {
            edit.undo();
            keep();
            render();
        });
        undo.setEnabled(edit.canUndo());
        top.addView(undo);
        top.addView(ui.button(Strings.xinfaSave(), v -> save(null)));
        col.addView(top);

        TextView name = ui.serif(s.name().isEmpty() ? Strings.xinfaNewName() : s.name(), 24);
        name.setPadding(0, ui.dp(8), 0, 0);
        name.setOnClickListener(v -> ui.askText(Strings.xinfaNameLabel(), s.name(), NAME_MAX, false,
                t -> change(e -> e.setField("name", t))));
        col.addView(name);
        col.addView(ui.note(Strings.xinfaState(s.mode()) + (dirty() ? " · " + Strings.xinfaNotSaved() : "")));
        if (resumed) col.addView(ui.note(Strings.xinfaResumed()));
        if (TimerState.isRunning(this)) col.addView(ui.note(Strings.xinfaTimerHint()));

        SpecValidator.Result check = XinfaBlocks.check(s);

        TextView rb = ui.tv(new SpecReadback(reg, Strings.en()).text(s), 14, Ui.text(this));
        rb.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        rb.setBackground(ui.box(Ui.muted(this), android.graphics.Color.TRANSPARENT));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = ui.dp(12);
        col.addView(rb, rp);
        if (!s.triggerNote().isEmpty()) {
            col.addView(ui.note(Strings.xinfaTriggerNoteLabel() + "\n" + s.triggerNote()));
        }

        col.addView(ui.section(Strings.xinfaBodyLabel()));
        TextView body = ui.tv(s.body().trim().isEmpty() ? Strings.xinfaBodyEmpty() : s.body(), 15,
                s.body().trim().isEmpty() ? Ui.sub(this) : Ui.text(this));
        body.setOnClickListener(v -> openText(TextTarget.body()));
        col.addView(body);

        col.setOnDragListener(this::onDragBackground);
        col.addView(ui.section(Strings.xinfaWhen()));
        for (SpecStep t : s.triggers()) stepCard(col, s, t, check);
        addButton(col, Strings.xinfaAddTrigger(), SpecEdit.Pos.top("triggers", s.triggers().size()));

        col.addView(ui.section(Strings.xinfaThen()));
        if (s.steps().size() + s.triggers().size() > 1) {
            col.addView(ui.note(Strings.xinfaDragHint()));
        }
        for (SpecStep st : s.steps()) {
            if (FlowBlocks.IF.equals(st.block())) ifCard(s, st, check);
            else stepCard(col, s, st, check);
        }
        addButton(col, Strings.xinfaAddStep(), SpecEdit.Pos.top("steps", s.steps().size()));

        limits(s);
        states(s, check);
    }

    private void addButton(LinearLayout parent, String label, SpecEdit.Pos at) {
        Button b = ui.button("＋ " + label, v -> {
            addAt = at;
            go(Page.LIBRARY);
        });
        // 拖到「加一块」上＝放到这一串的最后
        b.setOnDragListener((v, e) -> onDrop(v, e, null, at));
        parent.addView(b);
    }

    private void openStep(String sid) {
        stepId = sid;
        go(Page.STEP);
    }

    /** 分类、名字、填好参数的那句话；没填好的标红；右边「⋮」是上移、下移、复制、删除。 */
    private LinearLayout head(final XinfaSpec s, final SpecStep st, SpecValidator.Result check) {
        BlockDef d = reg.get(st.block());
        LinearLayout r = ui.row();
        LinearLayout words = ui.grow(ui.column());
        if (d != null) {
            words.addView(ui.note((Strings.en() ? d.category.en : d.category.zh) + " · "
                    + SpecScope.blockName(reg, s, st, Strings.en())));
        }
        SpecReadback rb = new SpecReadback(reg, Strings.en());
        words.addView(ui.tv(FlowBlocks.IF.equals(st.block()) ? rb.condition(st, s) : rb.step(st, s), 16, Ui.text(this)));
        for (String i : issuesOf(check, st.id())) words.addView(ui.warn(i));
        if (SpecScope.looksOnlyOnce(s, st)) words.addView(ui.note(Strings.xinfaOnlyOnceHint()));
        words.setOnClickListener(v -> openStep(st.id()));
        words.setOnLongClickListener(v -> startDrag(r, st.id()));
        r.addView(words);
        TextView more = ui.tv("⋮", 22, Ui.sub(this));
        more.setPadding(ui.dp(16), ui.dp(8), ui.dp(4), ui.dp(8));
        more.setContentDescription(Strings.xinfaMenu());
        more.setOnClickListener(v -> menu(s, st));
        r.addView(more);
        return r;
    }

    private void stepCard(LinearLayout parent, XinfaSpec s, SpecStep st, SpecValidator.Result check) {
        LinearLayout c = ui.card();
        c.addView(head(s, st, check));
        c.setOnDragListener((v, e) -> onDrop(v, e, st.id(), null));
        parent.addView(c);
    }

    /** 「如果 / 否则」画成上下两段，各有自己的「加一块」。 */
    private void ifCard(XinfaSpec s, SpecStep st, SpecValidator.Result check) {
        LinearLayout c = ui.card();
        LinearLayout h = head(s, st, check);
        // 放在「如果」那一行上＝放在整个「如果」前后；两段里的各块自己接
        h.setOnDragListener((v, e) -> onDrop(v, e, st.id(), null));
        c.addView(h);
        branch(c, s, st, SpecEdit.THEN, Strings.xinfaThenBranch(), st.thenSteps(), check);
        branch(c, s, st, SpecEdit.ELSE, Strings.xinfaElseBranch(), st.elseSteps(), check);
        col.addView(c);
    }

    private void branch(LinearLayout card, XinfaSpec s, SpecStep iff, String which, String label,
                        List<SpecStep> steps, SpecValidator.Result check) {
        LinearLayout in = ui.column();
        in.setPadding(ui.dp(10), 0, 0, 0);
        in.addView(ui.section(label));
        for (SpecStep x : steps) stepCard(in, s, x, check);
        addButton(in, Strings.xinfaAddStep(), SpecEdit.Pos.branch(iff.id(), which, steps.size()));
        card.addView(in);
    }

    // ---------------- 拖动（4c） ----------------

    private boolean startDrag(View shadow, String sid) {
        dragId = sid;
        boolean ok = shadow.startDragAndDrop(ClipData.newPlainText("xinfa_step", sid),
                new View.DragShadowBuilder(shadow), sid, 0);
        if (!ok) dragId = null;
        else shadow.setAlpha(0.35f);
        return ok;
    }

    /** 落在某一块上（targetId）或某一串的「加一块」上（end）。上半截放前面，下半截放后面。 */
    private boolean onDrop(View v, DragEvent e, final String targetId, final SpecEdit.Pos end) {
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return dragId != null;
            case DragEvent.ACTION_DRAG_ENTERED:
                v.setAlpha(0.6f);
                return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                edgeScroll(v, e.getY());
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
            case DragEvent.ACTION_DRAG_ENDED:
                v.setAlpha(1f);
                return true;
            case DragEvent.ACTION_DROP:
                v.setAlpha(1f);
                final String sid = dragId;
                final boolean after = e.getY() > v.getHeight() / 2f;
                dragId = null;
                if (sid == null) return false;
                // 拖放事件还在分发，等它走完再重画
                col.post(() -> change(x -> {
                    boolean moved = targetId != null ? x.moveBeside(sid, targetId, after)
                            : x.moveToEnd(sid, end.ifId, end.list);
                    boolean legal = targetId != null ? x.allowedBeside(sid, targetId)
                            || sid.equals(targetId) : x.allowed(sid, end.ifId, end.list);
                    if (!moved && !legal) toast(Strings.xinfaCantDrop());
                }));
                return true;
            default:
                return false;
        }
    }

    /** 落在两块之间的空处：不算数，只管靠边时滚动，和拖完复原。 */
    private boolean onDragBackground(View v, DragEvent e) {
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                return dragId != null;
            case DragEvent.ACTION_DRAG_LOCATION:
                edgeScroll(v, e.getY());
                return true;
            case DragEvent.ACTION_DRAG_ENDED:
                if (!e.getResult()) {
                    dragId = null;
                    col.post(this::render); // 被拖的那块变淡了，没放成就画回来
                }
                return true;
            case DragEvent.ACTION_DROP:
                return false;
            default:
                return true;
        }
    }

    /** 拖到屏幕上下边缘时自己滚。y 是在 v 里的位置。 */
    private void edgeScroll(View v, float y) {
        int[] a = new int[2];
        int[] b = new int[2];
        v.getLocationOnScreen(a);
        scroll.getLocationOnScreen(b);
        float inScroll = a[1] - b[1] + y;
        int edge = ui.dp(64);
        if (inScroll < edge) scroll.scrollBy(0, -ui.dp(18));
        else if (inScroll > scroll.getHeight() - edge) scroll.scrollBy(0, ui.dp(18));
    }

    private void menu(XinfaSpec s, SpecStep st) {
        final String sid = st.id();
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        labels.add(Strings.xinfaMoveUp());
        acts.add(() -> change(e -> { if (!e.moveUp(sid)) toast(Strings.xinfaCantMove()); }));
        labels.add(Strings.xinfaMoveDown());
        acts.add(() -> change(e -> { if (!e.moveDown(sid)) toast(Strings.xinfaCantMove()); }));
        labels.add(Strings.xinfaCopy());
        acts.add(() -> change(e -> e.duplicate(sid)));
        labels.add(Strings.xinfaInsertAbove());
        acts.add(() -> {
            addAt = SpecScope.posOf(s, sid);
            go(Page.LIBRARY);
        });
        if (st.block().startsWith("ui.")) {
            labels.add(Strings.xinfaTry());
            acts.add(() -> tryStep(sid));
        }
        labels.add(Strings.xinfaDelete());
        acts.add(() -> change(e -> e.remove(sid)));
        new AlertDialog.Builder(this)
                .setItems(labels.toArray(new String[0]), (d, i) -> acts.get(i).run())
                .show();
    }

    private void addBlock(BlockDef d) {
        final XinfaSpec s = spec();
        final String[] made = {null};
        change(e -> {
            made[0] = e.add(addAt, d.id);
            boolean isIf = FlowBlocks.IF.equals(d.id);
            if (!isIf && !FlowBlocks.LOGIC.equals(d.id)) return;
            // 「如果」「并且 / 或者」先接上最近的那个结果，参数页上看得见、能改
            List<SpecScope.Ref> refs = SpecScope.refs(reg, s, addAt);
            if (refs.isEmpty()) return;
            try {
                org.json.JSONObject w = XinfaStepPage.defaultWhen(refs.get(refs.size() - 1));
                if (isIf) e.setWhen(made[0], w);
                else e.setConds(made[0], new org.json.JSONArray().put(w));
            } catch (org.json.JSONException x) {
                throw new SpecException(x.getMessage());
            }
        });
        if (made[0] == null) return;
        boolean nothing = d.params().isEmpty() && d.texts().isEmpty() && !d.hasPrompt() && !FlowBlocks.IF.equals(d.id);
        if (nothing) go(Page.CHAIN);
        else openStep(made[0]);
    }

    // ---------------- 次数、状态 ----------------

    private void limits(XinfaSpec s) {
        col.addView(ui.section(Strings.xinfaLimits()));
        ui.stepper(col, Strings.xinfaMaxPerDay(), s.maxPerDay(), 0, 50, 1,
                s.maxPerDay() <= 0 ? Strings.xinfaNoLimit() : String.valueOf(s.maxPerDay()),
                n -> change(e -> e.setLimit("max_per_day", n)));
        ui.stepper(col, Strings.xinfaCooldownMin(), s.cooldownMin(), 0, 24 * 60, 10,
                s.cooldownMin() <= 0 ? Strings.xinfaNoLimit() : Param.duration(s.cooldownMin(), Strings.en()),
                n -> change(e -> e.setLimit("cooldown_min", n)));
    }

    private void states(final XinfaSpec s, SpecValidator.Result check) {
        col.addView(ui.section(Strings.xinfaStateTitle()));
        for (String i : issuesOf(check, null)) col.addView(ui.warn(i));
        for (final String p : XinfaPerms.missing(this, s)) {
            TextView t = ui.warn(Strings.xinfaMissingPerm(Strings.xinfaPermName(p)));
            t.setPadding(0, ui.dp(6), 0, ui.dp(6));
            t.setOnClickListener(v -> XinfaPerms.open(this, p));
            col.addView(t);
        }
        boolean live = XinfaSpec.MODE_LIVE.equals(s.mode());
        boolean shadow = XinfaSpec.MODE_SHADOW.equals(s.mode());
        // 打开有两个按钮，不替用户选（11.14）
        if (!shadow) col.addView(ui.button(live ? Strings.xinfaToShadow() : Strings.xinfaGoShadow(),
                v -> save(XinfaSpec.MODE_SHADOW)));
        if (!live) col.addView(ui.button(Strings.xinfaGoLive(), v -> save(XinfaSpec.MODE_LIVE)));
        if (live || shadow) col.addView(ui.button(Strings.xinfaTurnOff(), v -> save(XinfaSpec.MODE_OFF)));
        col.addView(ui.note(Strings.xinfaShadowNote()));
        col.addView(ui.button(Strings.xinfaTry(), v -> tryStep(null)));
        if (XinfaBlocks.isBlockXinfa(id)) {
            col.addView(ui.button(Strings.xinfaRestoreBuiltin(), v -> restoreBuiltin(s)));
        }
        if (!isNew) col.addView(ui.button(Strings.xinfaHistory(), v -> go(Page.HISTORY)));
    }

    /** 恢复成自带的样子：只换草稿副本，能撤销，按「保存」才算；开着关着不变。 */
    private void restoreBuiltin(XinfaSpec s) {
        Xinfa.Item it = Xinfa.byId(id);
        try {
            final JSONObject o = BuiltinSpecs.template(id, it == null ? "" : it.bodyZh);
            o.put("mode", s.mode()).put("rev", s.rev());
            change(e -> e.replaceAll(o.toString()));
            toast(Strings.xinfaRestored());
        } catch (org.json.JSONException e) {
            Log.w(TAG, "restore failed", e);
        }
    }

    @Override
    public void tryStep(String only) {
        if (!XinfaTry.show(this, id, XinfaBlocks.tryCardFor(this, spec(), only))) toast(Strings.xinfaTryNoCard());
    }

    @Override
    public List<String> issuesOf(String sid) {
        return issuesOf(XinfaBlocks.check(spec()), sid);
    }

    /** sid 为 null＝整条心法的问题。同一句只说一次。 */
    private static List<String> issuesOf(SpecValidator.Result r, String sid) {
        List<String> out = new ArrayList<>();
        for (SpecValidator.Issue i : r.issues) {
            if (sid == null ? i.step != null : !sid.equals(i.step)) continue;
            String t = XinfaSaver.issue(i);
            if (!out.contains(t)) out.add(t);
        }
        return out;
    }

    // ---------------- 历史版本（4c） ----------------

    /** 最近 20 版：什么时候换下来的、为什么、和现在差在哪；退回＝存一个新版（11.14）。 */
    private void history() {
        back(Strings.xinfaBackToChain());
        col.addView(ui.serif(Strings.xinfaHistory(), 22));
        col.addView(ui.note(Strings.xinfaHistoryNote(com.ti.tasktimer.engine.BlockStore.KEEP_REVS)));
        XinfaSpec now = XinfaBlocks.spec(this, id);
        List<String[]> revs = now == null ? Collections.<String[]>emptyList()
                : com.ti.tasktimer.engine.Engine.get(this).blockStore().revs(id);
        if (revs.isEmpty()) {
            col.addView(ui.tv(Strings.xinfaHistoryNone(), 15, Ui.sub(this)));
            return;
        }
        SpecReadback rb = new SpecReadback(reg, Strings.en());
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                Strings.en() ? "MMM d HH:mm" : "M月d日 HH:mm", java.util.Locale.getDefault());
        for (String[] r : revs) {
            final XinfaSpec old;
            final int rev;
            long at;
            try {
                old = XinfaSpec.parse(r[1]);
                rev = Integer.parseInt(r[0]);
                at = Long.parseLong(r[2]);
            } catch (SpecException | NumberFormatException e) {
                Log.w(TAG, "rev unreadable: " + id, e);
                continue;
            }
            LinearLayout c = ui.card();
            c.addView(ui.tv(Strings.xinfaRevTitle(rev, f.format(new java.util.Date(at))), 15, Ui.text(this)));
            c.addView(ui.note(Strings.xinfaRevWhy(SpecHistory.why(r[3], Strings.en()))));
            List<SpecHistory.Line> d;
            boolean same;
            try {
                d = SpecHistory.diff(rb, now, old, Strings.en());
                // 有没有差别按存着的内容判，回读只用来说差在哪：提示词、卡片上的字在回读里看不出
                same = SpecHistory.sameContent(now, old);
            } catch (SpecException e) {
                Log.w(TAG, "rev diff failed: " + id, e);
                continue;
            }
            if (same) {
                c.addView(ui.note(Strings.xinfaRevSame()));
            } else {
                for (SpecHistory.Line l : d) {
                    if (l.kind == SpecHistory.Kind.REMOVED) c.addView(ui.tv(Strings.xinfaRevNow(l.text), 13, Ui.sub(this)));
                    else if (l.kind == SpecHistory.Kind.ADDED) c.addView(ui.tv(Strings.xinfaRevBack(l.text), 13, Ui.text(this)));
                }
                if (!SpecHistory.differs(d)) c.addView(ui.note(Strings.xinfaRevHidden()));
                c.addView(ui.button(Strings.xinfaRevert(), v -> confirmRevert(old, rev)));
            }
            col.addView(c);
        }
    }

    private void confirmRevert(final XinfaSpec old, int rev) {
        new AlertDialog.Builder(this)
                .setTitle(Strings.xinfaRevertTitle(rev))
                .setMessage(Strings.xinfaRevertMsg(dirty()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(Strings.xinfaRevert(), (dlg, w) -> {
                    XinfaSpec now = XinfaBlocks.spec(this, id);
                    if (now == null) {
                        toast(Strings.xinfaSaveError("not_found", 0));
                        return;
                    }
                    try {
                        // 只换草稿副本（能撤销），再走一遍正常保存：校验、核对版本、过门都在那里
                        edit.replaceAll(SpecHistory.revertJson(old, now));
                    } catch (SpecException e) {
                        Log.w(TAG, "revert failed", e);
                        toast(Strings.xinfaSaveError(String.valueOf(e.getMessage()), 0));
                        return;
                    }
                    keep();
                    page = Page.CHAIN;
                    render();
                    saveWhy = "revert";
                    save(null);
                })
                .show();
    }

    // ---------------- 存 ----------------

    /** mode＝null 保持现在的状态。 */
    private void save(String mode) {
        commitText();
        try {
            if (mode != null && !mode.equals(spec().mode())) {
                // 状态跟着这次保存走，不进撤销：没存成就还是原来的状态
                write(XinfaSpec.parse(new JSONObject(edit.json()).put("mode", mode).toString()), base, true);
            } else {
                write(spec(), base, mode != null);
            }
        } catch (SpecException | org.json.JSONException e) {
            Log.w(TAG, "save failed", e);
            toast(Strings.xinfaSaveError(String.valueOf(e.getMessage()), 0));
        }
    }

    /** pickedMode＝这次是点状态按钮存的；只按「保存」的不算。 */
    private void write(final XinfaSpec s, int baseRev, final boolean pickedMode) {
        XinfaSaver.save(this, id, s.toJson(), saveWhy, baseRev, err -> {
            if (err == null) savedOk(s);
            else if (err.equals(XinfaBlocks.ERR_CONFLICT)) conflict(s, pickedMode);
            else if (err.startsWith(XinfaBlocks.ERR_INVALID)) invalid(s);
            // 其余原因 XinfaSaver 已经说了，停在这一页，改动不丢
        });
    }

    private void savedOk(XinfaSpec s) {
        XinfaDrafts.clear(this, id);
        boolean runs = XinfaSpec.MODE_LIVE.equals(s.mode()) || XinfaSpec.MODE_SHADOW.equals(s.mode());
        final List<String> lack = runs ? XinfaPerms.missing(this, s) : Collections.<String>emptyList();
        toast(Strings.xinfaSavedAs(s.mode()));
        if (lack.isEmpty()) {
            finish();
            return;
        }
        // 权限在打开心法时才要，不在加积木时要（11.14）
        new AlertDialog.Builder(this)
                .setTitle(Strings.xinfaMissingPerm(XinfaPerms.names(lack)))
                .setPositiveButton(Strings.xinfaGoGrant(), (d, w) -> {
                    XinfaPerms.open(this, lack.get(0));
                    finish();
                })
                .setNegativeButton(Strings.xinfaLater(), (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
    }

    /** 没填好：只有草稿能带着错存（11.14）。 */
    private void invalid(final XinfaSpec s) {
        StringBuilder b = new StringBuilder();
        for (SpecValidator.Issue i : XinfaBlocks.check(s).issues) {
            String t = XinfaSaver.issue(i);
            if (b.indexOf(t) < 0) b.append(b.length() == 0 ? "" : "\n").append(t);
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.xinfaInvalidTitle())
                .setMessage(b.toString())
                .setPositiveButton(Strings.xinfaSaveDraft(), (d, w) -> save(XinfaSpec.MODE_DRAFT))
                .setNegativeButton(Strings.xinfaKeepEditing(), null)
                .show();
    }

    /** 库里已经不是打开时那版：不直接盖，让用户选；没选的进历史（11.14）。 */
    private void conflict(final XinfaSpec mine, final boolean pickedMode) {
        new AlertDialog.Builder(this)
                .setTitle(Strings.xinfaConflictTitle())
                .setMessage(Strings.xinfaConflictMsg())
                .setPositiveButton(Strings.xinfaUseMine(), (d, w) -> {
                    XinfaSpec cur = XinfaBlocks.spec(this, id);
                    base = cur == null ? 0 : cur.rev(); // 库里那版由 putSpec 放进历史
                    XinfaSpec next = mine;
                    if (cur != null && !pickedMode) {
                        // 只按了「保存」：开着关着跟库里现在的走，别把刚在列表上关掉的又打开
                        try {
                            next = XinfaSpec.parse(mine.with("mode", cur.mode()));
                        } catch (SpecException e) {
                            Log.w(TAG, "keep mode failed", e);
                            toast(Strings.xinfaSaveError(String.valueOf(e.getMessage()), 0));
                            return;
                        }
                    }
                    write(next, base, pickedMode);
                })
                .setNegativeButton(Strings.xinfaUseOther(), (d, w) -> {
                    com.ti.tasktimer.engine.Engine.get(this).blockStore()
                            .addRev(id, base, mine.toJson(), "conflict_mine");
                    XinfaDrafts.clear(this, id);
                    if (!load()) finish();
                    else render();
                })
                .setNeutralButton(Strings.xinfaKeepEditing(), null)
                .show();
    }
}
