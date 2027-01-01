package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.MarketSpec;
import com.ti.tasktimer.engine.block.SpecException;
import com.ti.tasktimer.engine.block.SpecReadback;
import com.ti.tasktimer.engine.block.XinfaSpec;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 心法集市：浏览、详情、拿来用、发布。所有别人写的内容都当不可信的数据，只显示、按白名单重拼。 */
public class XinfaMarketActivity extends Activity {

    private static final String EXTRA_PUBLISH = "publish_id";

    static void open(Context c) {
        c.startActivity(new Intent(c, XinfaMarketActivity.class));
    }

    static void openPublish(Context c, String localId) {
        c.startActivity(new Intent(c, XinfaMarketActivity.class).putExtra(EXTRA_PUBLISH, localId));
    }

    private LinearLayout col;
    private ScrollView scroll;
    /** 每换一屏加一；回来晚了的网络结果按它丢掉。 */
    private int screen;
    /** 列表页下面的结果区和当前条件。 */
    private LinearLayout results;
    private String query = "";
    private String tag = "";
    private boolean newest;
    /** 详情、拿到之后按返回回列表。 */
    private boolean onList;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.bg(this));
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(20), dp(20), dp(32));
        scroll.addView(col);
        setContentView(scroll);
        String publish = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PUBLISH);
        if (publish != null) showPublish(publish);
        else showList();
    }

    @Override
    public void onBackPressed() {
        boolean publishing = getIntent() != null && getIntent().getStringExtra(EXTRA_PUBLISH) != null;
        if (!onList && !publishing) showList();
        else super.onBackPressed();
    }

    // ---------------- 小部件 ----------------

    private TextView tv(String text, float size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(0, 1.25f);
        v.setPadding(0, 0, 0, dp(6));
        return v;
    }

    private TextView title(String text, float size) {
        TextView v = tv(text, size, Ui.text(this));
        v.setTypeface(Typeface.SERIF, Typeface.BOLD);
        return v;
    }

    private GradientDrawable roundBg(int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (stroke != Color.TRANSPARENT) g.setStroke(dp(1), stroke);
        return g;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(10));
        card.setBackground(roundBg(Ui.surface(this), Ui.line(this), 12));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(12);
        card.setLayoutParams(p);
        return card;
    }

    private TextView chip(String text, boolean on, View.OnClickListener l) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(14);
        v.setTextColor(on ? Ui.bg(this) : Ui.text(this));
        v.setBackground(roundBg(on ? Ui.text(this) : Ui.bg(this), on ? Ui.text(this) : Ui.line(this), 16));
        v.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.rightMargin = dp(6);
        v.setLayoutParams(p);
        v.setOnClickListener(l);
        return v;
    }

    private LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, 0, 0, dp(8));
        for (View v : views) r.addView(v);
        return r;
    }

    private HorizontalScrollView sideways(LinearLayout r) {
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(r);
        return h;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(l);
        return b;
    }

    private int begin(String back, Runnable onBack) {
        col.removeAllViews();
        scroll.scrollTo(0, 0);
        onList = false;
        TextView v = tv("‹ " + back, 15, Ui.sub(this));
        v.setPadding(0, 0, 0, dp(8));
        v.setOnClickListener(x -> onBack.run());
        col.addView(v);
        return ++screen;
    }

    private static String tagLine(String[] tags) {
        StringBuilder b = new StringBuilder();
        for (String t : tags) {
            if (b.length() > 0) b.append(" · ");
            b.append(MarketSpec.tagName(t, Strings.en()));
        }
        return b.toString();
    }

    private interface Work<T> { T run() throws Exception; }
    private interface Then<T> { void ok(T result); }

    /** 网络放后台；回来时已经换了屏或页面关了就不管。 */
    private <T> void async(Work<T> work, Then<T> then, Then<String> fail) {
        final int at = screen;
        new Thread(() -> {
            T result = null;
            String error = null;
            try {
                result = work.run();
            } catch (Exception e) {
                error = XinfaMarket.errorText(e);
            }
            final T r = result;
            final String err = error;
            runOnUiThread(() -> {
                if (at != screen || isFinishing() || isDestroyed()) return;
                if (err == null) then.ok(r);
                else fail.ok(err);
            });
        }, "xinfa-market").start();
    }

    // ---------------- 列表 ----------------

    private void showList() {
        begin(Strings.xinfaTitle(), this::finish);
        onList = true;
        col.addView(title(Strings.xinfaTitle(), 26));
        col.addView(row(chip(Strings.marketTabMine(), false, v -> finish()), chip(Strings.marketTab(), true, null)));
        if (!Supa.isLoggedIn(this)) {
            col.addView(tv(Strings.marketNeedLogin(), 14, Ui.sub(this)));
            return;
        }
        EditText search = new EditText(this);
        search.setHint(Strings.marketSearch());
        search.setText(query);
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setTextColor(Ui.text(this));
        search.setHintTextColor(Ui.sub(this));
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, action, ev) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH
                    && (ev == null || ev.getKeyCode() != KeyEvent.KEYCODE_ENTER)) return false;
            query = v.getText().toString().trim();
            showList();
            return true;
        });
        col.addView(search);
        LinearLayout tags = row(chip(Strings.marketAllTags(), tag.isEmpty(), v -> { tag = ""; showList(); }));
        for (final String t : MarketSpec.TAGS) {
            tags.addView(chip(MarketSpec.tagName(t, Strings.en()), tag.equals(t), v -> { tag = t; showList(); }));
        }
        col.addView(sideways(tags));
        col.addView(row(chip(Strings.marketSortTakes(), !newest, v -> { newest = false; showList(); }),
                chip(Strings.marketSortNew(), newest, v -> { newest = true; showList(); })));
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        col.addView(results);
        loadPage(0);
    }

    private void loadPage(final int offset) {
        final TextView wait = tv(Strings.marketLoading(), 14, Ui.sub(this));
        results.addView(wait);
        final String q = query;
        final String t = tag;
        final boolean n = newest;
        async(() -> XinfaMarket.list(this, q, t, n, offset), list -> {
            results.removeView(wait);
            if (list.length() == 0 && offset == 0) results.addView(tv(Strings.marketEmpty(), 14, Ui.sub(this)));
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.optJSONObject(i);
                if (o != null) results.addView(listCard(o));
            }
            if (list.length() == XinfaMarket.PAGE) {
                final Button more = button(Strings.marketMore(), null);
                more.setOnClickListener(v -> {
                    results.removeView(more);
                    loadPage(offset + XinfaMarket.PAGE);
                });
                results.addView(more);
            }
        }, err -> {
            results.removeView(wait);
            results.addView(tv(err, 14, Ui.sub(this)));
            final Button again = button(Strings.marketRetry(), null);
            again.setOnClickListener(v -> showList());
            results.addView(again);
        });
    }

    private View listCard(final JSONObject o) {
        LinearLayout card = card();
        card.addView(title(o.optString("name"), 19));
        String body = o.optString("body");
        int nl = body.indexOf('\n');
        if (nl >= 0) body = body.substring(0, nl);
        if (!body.isEmpty()) card.addView(tv(body, 14, Ui.text(this)));
        String line = tagLine(XinfaMarket.tags(o));
        if (o.optBoolean("locks")) line += " · " + Strings.marketLocks();
        card.addView(tv(line, 13, Ui.sub(this)));
        card.addView(tv(Strings.marketBy(o.optString("nickname")) + "　" + Strings.marketTakes(o.optInt("takes")),
                13, Ui.sub(this)));
        card.setOnClickListener(v -> showDetail(o.optString("id")));
        return card;
    }

    // ---------------- 详情、拿来用 ----------------

    private void showDetail(final String id) {
        begin(Strings.marketTab(), this::showList);
        final TextView wait = tv(Strings.marketLoading(), 14, Ui.sub(this));
        col.addView(wait);
        async(() -> XinfaMarket.get(this, id), o -> {
            col.removeView(wait);
            if (o == null) col.addView(tv(Strings.marketGone(), 14, Ui.sub(this)));
            else fillDetail(o);
        }, err -> {
            col.removeView(wait);
            col.addView(tv(err, 14, Ui.sub(this)));
        });
    }

    private void fillDetail(final JSONObject o) {
        final String id = o.optString("id");
        col.addView(title(o.optString("name"), 24));
        col.addView(tv(Strings.marketBy(o.optString("nickname")) + "　" + Strings.marketTakes(o.optInt("takes"))
                + "\n" + tagLine(XinfaMarket.tags(o)) + updated(o), 13, Ui.sub(this)));
        col.addView(tv(o.optString("body"), 17, Ui.text(this)));
        final XinfaSpec spec = parse(o.optString("spec"));
        final BlockRegistry reg = BlockRegistry.standard();
        if (spec == null || MarketSpec.refusal(spec, reg) != null) {
            col.addView(tv(Strings.marketCantTake(), 14, Ui.accent(this)));
        } else {
            addPreview(spec);
            col.addView(button(Strings.marketTake(), v -> take(id, o.optString("nickname"), spec)));
        }
        if (!o.optBoolean("mine")) {
            col.addView(button(Strings.marketReport(), v -> async(() -> {
                XinfaMarket.report(this, id);
                return null;
            }, x -> toast(Strings.marketReported()), this::toast)));
        }
    }

    /** 作者改过内容的话人数照旧，所以详情页写明最后一次改是哪天。 */
    private static String updated(JSONObject o) {
        String at = o.optString("updated_at");
        return at.length() < 10 ? "" : " · " + Strings.marketUpdated(at.substring(0, 10));
    }

    private static XinfaSpec parse(String json) {
        try {
            return XinfaSpec.parse(json);
        } catch (SpecException e) {
            android.util.Log.w("XinfaMarket", "shared spec unreadable", e);
            return null;
        }
    }

    /** 回读、作者写的字、能对手机做什么：详情页和发布页看到的是同一份。 */
    private void addPreview(XinfaSpec spec) {
        BlockRegistry reg = BlockRegistry.standard();
        LinearLayout how = card();
        how.addView(tv(Strings.marketHow(), 13, Ui.sub(this)));
        how.addView(tv(new SpecReadback(reg, Strings.en()).text(spec), 14, Ui.text(this)));
        col.addView(how);
        List<String> written = MarketSpec.writtenTexts(spec, reg);
        if (!written.isEmpty()) {
            LinearLayout w = card();
            w.addView(tv(Strings.marketWritten(), 13, Ui.sub(this)));
            for (String s : written) w.addView(tv(s, 14, Ui.text(this)));
            col.addView(w);
        }
        MarketSpec.Can can = MarketSpec.can(spec, reg, Strings.en());
        List<String> lines = new ArrayList<>();
        if (can.locks) lines.add(Strings.marketCanLock());
        if (!can.reads.isEmpty()) lines.add(Strings.marketCanRead(String.join("、", can.reads)));
        if (!can.changes.isEmpty()) lines.add(Strings.marketCanChange(String.join("、", can.changes)));
        if (can.usesAi) lines.add(Strings.marketCanAi());
        if (!can.permissions.isEmpty()) {
            lines.add(Strings.marketCanPerms(XinfaPerms.names(new ArrayList<>(can.permissions))));
        }
        if (lines.isEmpty()) lines.add(Strings.marketCanNothing());
        LinearLayout c = card();
        c.addView(tv(Strings.marketCan(), 13, Ui.sub(this)));
        for (String s : lines) c.addView(tv(s, 14, Ui.text(this)));
        col.addView(c);
    }

    private void take(final String marketId, String author, XinfaSpec shared) {
        final String newId = XinfaBlocks.newSpecId();
        String json = MarketSpec.takenJson(shared, BlockRegistry.standard(), newId, marketId, author);
        if (json == null) {
            toast(Strings.marketCantTake());
            return;
        }
        String err = XinfaBlocks.saveSpec(this, newId, json, "market");
        if (err != null) {
            toast(Strings.xinfaSaveError(err, BlockRegistry.MAX_USER_SPECS));
            return;
        }
        begin(Strings.marketTab(), this::showList);
        col.addView(title(Strings.marketTaken(), 24));
        col.addView(tv(Strings.marketTakenNote(), 14, Ui.sub(this)));
        // 打开走编辑器原来那一套：过门、确认页、要权限
        col.addView(button(Strings.marketReview(), v -> {
            XinfaEditActivity.open(this, newId);
            finish();
        }));
        col.addView(button(Strings.marketBackMine(), v -> finish()));
        // 人数记不上不影响已经拿到手的这份
        async(() -> {
            XinfaMarket.take(this, marketId);
            return null;
        }, x -> { }, this::toast);
    }

    // ---------------- 发布 ----------------

    private void showPublish(final String localId) {
        begin(Strings.marketTabMine(), this::finish);
        col.addView(title(Strings.marketPublishTitle(), 24));
        if (!Supa.isLoggedIn(this)) {
            col.addView(tv(Strings.marketNeedLogin(), 14, Ui.sub(this)));
            return;
        }
        final XinfaSpec spec = XinfaBlocks.spec(this, localId);
        if (spec == null) {
            finish();
            return;
        }
        MarketSpec.Refusal no = MarketSpec.refusal(spec, BlockRegistry.standard());
        if (no != null) {
            col.addView(tv(refusalText(no), 15, Ui.accent(this)));
            return;
        }
        final TextView wait = tv(Strings.marketLoading(), 14, Ui.sub(this));
        col.addView(wait);
        // 昵称、上次选的标签从云端拿：换手机也一样
        async(() -> XinfaMarket.loadMine(this), mine -> {
            col.removeView(wait);
            fillPublish(spec);
        }, err -> {
            col.removeView(wait);
            col.addView(tv(err, 14, Ui.sub(this)));
        });
    }

    private static String refusalText(MarketSpec.Refusal r) {
        switch (r) {
            case NET: return Strings.marketRefuseNet();
            case CHAIN: return Strings.marketRefuseChain();
            case WHOLE: return Strings.marketRefuseWhole();
            case TOO_BIG: return Strings.marketRefuseBig();
            default: return Strings.marketRefuseUnknown();
        }
    }

    private void fillPublish(final XinfaSpec spec) {
        final BlockRegistry reg = BlockRegistry.standard();
        final String localId = spec.id();
        final String shared = MarketSpec.publicJson(spec, reg);
        col.addView(title(spec.name(), 19));
        col.addView(tv(spec.body(), 15, Ui.text(this)));
        addPreview(spec);

        JSONObject before = XinfaMarket.published(this, localId);
        final Set<String> picked = new LinkedHashSet<>();
        String nickname = "";
        if (before != null) {
            for (String t : XinfaMarket.tags(before)) picked.add(t);
            nickname = before.optString("nickname");
        } else {
            for (JSONObject o : XinfaMarket.mine.values()) nickname = o.optString("nickname");
        }
        col.addView(tv(Strings.marketTagsLabel(), 13, Ui.sub(this)));
        final LinearLayout tags = row();
        fillTagChips(tags, picked);
        col.addView(sideways(tags));

        col.addView(tv(Strings.marketNickLabel(), 13, Ui.sub(this)));
        final EditText nick = new EditText(this);
        nick.setSingleLine(true);
        nick.setText(nickname);
        nick.setTextColor(Ui.text(this));
        nick.setFilters(new InputFilter[] {new InputFilter.LengthFilter(MarketSpec.MAX_NICKNAME)});
        col.addView(nick);

        col.addView(tv(Strings.marketNotShared(), 13, Ui.sub(this)));
        StringBuilder all = new StringBuilder(spec.name()).append('\n').append(spec.body());
        for (String s : MarketSpec.writtenTexts(spec, reg)) all.append('\n').append(s);
        List<String> hits = MarketSpec.personalHits(all.toString());
        col.addView(tv(hits.isEmpty() ? Strings.marketCheck()
                : Strings.marketLooksPersonal(String.join("、", hits)), 13, Ui.accent(this)));

        final Button go = button(Strings.marketConfirm(), null);
        go.setOnClickListener(v -> {
            String n = nick.getText().toString().trim();
            if (!MarketSpec.nicknameOk(n)) {
                toast(Strings.marketBadNick());
                return;
            }
            if (picked.isEmpty()) {
                toast(Strings.marketPickTag());
                return;
            }
            go.setEnabled(false);
            async(() -> {
                XinfaMarket.publish(this, localId, n, shared, new ArrayList<>(picked));
                return null;
            }, x -> {
                toast(Strings.marketDone());
                finish();
            }, err -> {
                go.setEnabled(true);
                toast(err);
            });
        });
        col.addView(go);
    }

    private void fillTagChips(final LinearLayout tags, final Set<String> picked) {
        tags.removeAllViews();
        for (final String t : MarketSpec.TAGS) {
            tags.addView(chip(MarketSpec.tagName(t, Strings.en()), picked.contains(t), v -> {
                if (!picked.remove(t) && picked.size() < MarketSpec.MAX_TAGS) picked.add(t);
                fillTagChips(tags, picked);
            }));
        }
    }

    /** 撤下前问一句（「我的」列表上用）。 */
    static void confirmUnpublish(Activity a, String localId, String name, Runnable done) {
        new AlertDialog.Builder(a)
                .setTitle(Strings.marketUnpublishTitle(name))
                .setMessage(Strings.marketUnpublishNote())
                .setNegativeButton(Strings.marketKeep(), null)
                .setPositiveButton(Strings.marketUnpublish(), (d, w) -> new Thread(() -> {
                    String error = null;
                    try {
                        XinfaMarket.unpublish(a, localId);
                    } catch (Exception e) {
                        error = XinfaMarket.errorText(e);
                    }
                    final String err = error;
                    a.runOnUiThread(() -> {
                        Toast.makeText(a, err == null ? Strings.marketUnpublished() : err, Toast.LENGTH_SHORT).show();
                        if (!a.isFinishing() && !a.isDestroyed()) done.run();
                    });
                }, "xinfa-unpublish").start())
                .show();
    }
}
