package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;

/**
 * 编辑一条心法的草稿副本（XINFA-BLOCKS 11.14，4a 的底子）：增、删、复制、上下移、进出分叉、改旋钮和文字。
 * 拖动（4c）和上下移都走 {@link #move}，不写两套。
 *
 * - 直接改原 JSON，不认识的字段原样留着
 * - 新步骤的 id 用随机短串，不用「最大号加一」：删掉再加时撞上旧 id，后面的引用会悄悄接到错的积木上。
 *   这次编辑里出现过的 id（包括删掉的）都不再发
 * - 每次改动前存一份，最多退 {@link #MAX_UNDO} 步
 * - 只改结构，不判对错（那是 SpecValidator 的事）；不加 rev（保存时才加）
 *
 * 纯 Java。
 */
public final class SpecEdit {

    public static final int MAX_UNDO = 20;
    public static final String THEN = "then";
    public static final String ELSE = "else";

    /** 位置：上层哪一串（triggers / steps），或某个「如果」的哪一段（then / else），第几个。 */
    public static final class Pos {
        public final String ifId;   // null＝顶层
        public final String list;   // 顶层时 "triggers" 或 "steps"；分叉里 "then" 或 "else"
        public final int index;

        public Pos(String ifId, String list, int index) {
            this.ifId = ifId;
            this.list = list;
            this.index = index;
        }

        public static Pos top(String list, int index) {
            return new Pos(null, list, index);
        }

        public static Pos branch(String ifId, String which, int index) {
            return new Pos(ifId, which, index);
        }
    }

    private JSONObject doc;
    private final Deque<String> undo = new ArrayDeque<>();
    private final Set<String> usedIds = new HashSet<>();
    private final SecureRandom rnd = new SecureRandom();

    public SpecEdit(String json) throws SpecException {
        try {
            doc = new JSONObject(json);
        } catch (JSONException e) {
            throw new SpecException("not json: " + e.getMessage());
        }
        collectIds(doc.optJSONArray("triggers"));
        collectIds(doc.optJSONArray("steps"));
    }

    public String json() {
        return doc.toString();
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public int undoDepth() {
        return undo.size();
    }

    /** 退一步；没得退返回 false。 */
    public boolean undo() {
        if (undo.isEmpty()) return false;
        try {
            doc = new JSONObject(undo.pop());
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    private void remember() {
        undo.push(doc.toString());
        while (undo.size() > MAX_UNDO) undo.removeLast();
    }

    // ---------------- 顶层字段 ----------------

    public void setField(String key, Object value) throws SpecException {
        remember();
        try {
            if (value == null) doc.remove(key);
            else doc.put(key, value);
        } catch (JSONException e) {
            undo.pop();
            throw new SpecException(e.getMessage());
        }
    }

    /** 改一项次数限制（limits）；0 或负数＝不限，去掉这一项，一项都不剩就去掉整个 limits。 */
    public void setLimit(String key, int value) throws SpecException {
        remember();
        try {
            JSONObject l = doc.optJSONObject("limits");
            if (l == null) l = new JSONObject();
            if (value > 0) l.put(key, value);
            else l.remove(key);
            if (l.length() == 0) doc.remove("limits");
            else doc.put("limits", l);
        } catch (JSONException e) {
            undoLast();
            throw new SpecException(e.getMessage());
        }
    }

    /** 整份换掉（「恢复成自带的样子」）；能撤销。 */
    public void replaceAll(String json) throws SpecException {
        JSONObject next;
        try {
            next = new JSONObject(json);
        } catch (JSONException e) {
            throw new SpecException("not json: " + e.getMessage());
        }
        remember();
        doc = next;
        collectIds(doc.optJSONArray("triggers"));
        collectIds(doc.optJSONArray("steps"));
    }

    // ---------------- 增删移 ----------------

    /** 在 at 加一块积木，返回新步骤的 id。 */
    public String add(Pos at, String block) throws SpecException {
        JSONArray list = listAt(at);
        if (list == null) throw new SpecException("no list at " + at.ifId + "/" + at.list);
        String id = newId(at.list.equals("triggers") ? "t" : "s");
        JSONObject o = new JSONObject();
        try {
            o.put("id", id).put("b", block);
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
        remember();
        insert(list, clampIndex(at.index, list.length()), o);
        return id;
    }

    /** 删掉一块（「如果」连同它的两段一起删）。找不到返回 false。 */
    public boolean remove(String id) {
        Loc l = locate(id);
        if (l == null) return false;
        remember();
        l.list.remove(l.index);
        return true;
    }

    /**
     * 复制一块放在它后面，返回新 id；里面的分叉步骤也换新 id，复制出来的这一份里互相的引用
     * （条件、参数、文字、提示词）跟着指到新 id。指向外面的引用不动。
     */
    public String duplicate(String id) throws SpecException {
        Loc l = locate(id);
        if (l == null) throw new SpecException("no step " + id);
        try {
            JSONObject copy = new JSONObject(l.list.getJSONObject(l.index).toString());
            String prefix = "triggers".equals(l.listName) ? "t" : "s";
            Map<String, String> ids = new HashMap<>();
            reId(copy, prefix, ids);
            remapRefs(copy, ids);
            remember();
            insert(l.list, l.index + 1, copy);
            return copy.getString("id");
        } catch (JSONException e) {
            throw new SpecException(e.getMessage());
        }
    }

    /**
     * 把 id 移到 to（拖动用；上下移也走这里）。「如果」不能进别的「如果」，触发和步骤不能互换。
     * to.index 按「先拿出来、再放进去」后的列表算。成功返回 true。
     */
    public boolean move(String id, Pos to) {
        if (!allowed(id, to.ifId, to.list)) return false;
        Loc l = locate(id);
        JSONObject o = l.list.optJSONObject(l.index);
        remember();
        l.list.remove(l.index);
        JSONArray dest = listAt(to);
        if (dest == null) {
            undoLast();
            return false;
        }
        insert(dest, clampIndex(to.index, dest.length()), o);
        return true;
    }

    /**
     * id 能不能挪进 ifId 的 list 那一串（ifId＝null 是顶层）：「如果」不能进别的「如果」，触发和步骤不能互换，
     * 不能进自己。拖动时用它分清「放不到这里」和「本来就在这儿」。
     */
    public boolean allowed(String id, String ifId, String list) {
        Loc l = locate(id);
        if (l == null) return false;
        JSONObject o = l.list.optJSONObject(l.index);
        boolean isIf = FlowBlocks.IF.equals(o.optString("b"));
        boolean isTrigger = "triggers".equals(l.listName);
        boolean toTriggers = ifId == null && "triggers".equals(list);
        if (isTrigger != toTriggers) return false;
        if (isIf && ifId != null) return false; // 只许一层
        return !id.equals(ifId);
    }

    /** 放到 targetId 旁边算不算合规（不管是不是原地）。 */
    public boolean allowedBeside(String id, String targetId) {
        Loc t = locate(targetId);
        return t != null && !targetId.equals(id) && allowed(id, t.ifId, t.listName);
    }

    /**
     * 拖动放到另一块的前面或后面（4c）：算出落点再交给 {@link #move}，规则一样（「如果」不进分叉、
     * 触发和步骤不互换）。放到自己身上、找不到返回 false。
     */
    public boolean moveBeside(String id, String targetId, boolean after) {
        if (id == null || id.equals(targetId)) return false;
        Loc l = locate(id);
        Loc t = locate(targetId);
        if (l == null || t == null) return false;
        int at = t.index + (after ? 1 : 0);
        // move 的下标按「先拿出来」后的列表算：同一串里从前往后拖，目标往前挪了一格
        if (l.list == t.list && l.index < t.index) at--;
        if (l.list == t.list && at == l.index) return false; // 没动
        return move(id, new Pos(t.ifId, t.listName, at));
    }

    /** 拖到某一串的末尾（放在「加一块」上，4c）。 */
    public boolean moveToEnd(String id, String ifId, String list) {
        Loc l = locate(id);
        if (l == null) return false;
        boolean same = ifId == null ? l.ifId == null && list.equals(l.listName)
                : ifId.equals(l.ifId) && list.equals(l.listName);
        if (same && l.index == l.list.length() - 1) return false; // 已经在最后
        return move(id, new Pos(ifId, list, Integer.MAX_VALUE));
    }

    /**
     * 上移一格。到边界时跨进或跨出分叉：顶层上面是「如果」就进它「否则」段的末尾；
     * 在「否则」段顶上再上移进「如果」段末尾；在「如果」段顶上再上移就出来，放在「如果」前面。
     */
    public boolean moveUp(String id) {
        Loc l = locate(id);
        if (l == null) return false;
        boolean isIf = FlowBlocks.IF.equals(l.list.optJSONObject(l.index).optString("b"));
        if (l.ifId == null) {
            if (l.index == 0) return false;
            JSONObject prev = l.list.optJSONObject(l.index - 1);
            if (!isIf && "steps".equals(l.listName) && FlowBlocks.IF.equals(prev.optString("b"))) {
                String pid = prev.optString("id");
                return move(id, Pos.branch(pid, ELSE, branchLen(prev, ELSE)));
            }
            return move(id, Pos.top(l.listName, l.index - 1));
        }
        if (l.index > 0) return move(id, Pos.branch(l.ifId, l.listName, l.index - 1));
        if (ELSE.equals(l.listName)) {
            Loc ifLoc = locate(l.ifId);
            JSONObject iff = ifLoc.list.optJSONObject(ifLoc.index);
            return move(id, Pos.branch(l.ifId, THEN, branchLen(iff, THEN)));
        }
        Loc ifLoc = locate(l.ifId);
        return move(id, Pos.top("steps", ifLoc.index));
    }

    /** 下移一格，跨进跨出的规则和上移对称。 */
    public boolean moveDown(String id) {
        Loc l = locate(id);
        if (l == null) return false;
        boolean isIf = FlowBlocks.IF.equals(l.list.optJSONObject(l.index).optString("b"));
        if (l.ifId == null) {
            if (l.index >= l.list.length() - 1) return false;
            JSONObject next = l.list.optJSONObject(l.index + 1);
            if (!isIf && "steps".equals(l.listName) && FlowBlocks.IF.equals(next.optString("b"))) {
                return move(id, Pos.branch(next.optString("id"), THEN, 0));
            }
            return move(id, Pos.top(l.listName, l.index + 1));
        }
        if (l.index < l.list.length() - 1) return move(id, Pos.branch(l.ifId, l.listName, l.index + 1));
        if (THEN.equals(l.listName)) return move(id, Pos.branch(l.ifId, ELSE, 0));
        Loc ifLoc = locate(l.ifId);
        // 拿出来之后「如果」的位置不变，放在它后面
        return move(id, Pos.top("steps", ifLoc.index + 1));
    }

    // ---------------- 改一块 ----------------

    public void setParam(String id, String name, Object value) throws SpecException {
        setIn(id, "p", name, value);
    }

    public void setText(String id, String key, Object value) throws SpecException {
        setIn(id, "t", key, value);
    }

    public void setPrompt(String id, String prompt) throws SpecException {
        JSONObject o = step(id);
        remember();
        try {
            if (prompt == null) o.remove("prompt");
            else o.put("prompt", prompt);
        } catch (JSONException e) {
            undoLast();
            throw new SpecException(e.getMessage());
        }
    }

    public void setWhen(String id, JSONObject when) throws SpecException {
        JSONObject o = step(id);
        remember();
        try {
            if (when == null) o.remove("when");
            else o.put("when", new JSONObject(when.toString()));
        } catch (JSONException e) {
            undoLast();
            throw new SpecException(e.getMessage());
        }
    }

    /** 「并且 / 或者」的几个条件（4d）；null 或空表去掉这个字段。 */
    public void setConds(String id, JSONArray conds) throws SpecException {
        JSONObject o = step(id);
        remember();
        try {
            if (conds == null || conds.length() == 0) o.remove("conds");
            else o.put("conds", new JSONArray(conds.toString()));
        } catch (JSONException e) {
            undoLast();
            throw new SpecException(e.getMessage());
        }
    }

    private void setIn(String id, String bag, String name, Object value) throws SpecException {
        JSONObject o = step(id);
        remember();
        try {
            JSONObject b = o.optJSONObject(bag);
            if (b == null) {
                b = new JSONObject();
                o.put(bag, b);
            }
            if (value == null) b.remove(name);
            else b.put(name, value);
            // 恢复默认后不留空的 {}：和没改过的那版比要一样，不该多问一次理由（#41 复查）
            if (b.length() == 0) o.remove(bag);
        } catch (JSONException e) {
            undoLast();
            throw new SpecException(e.getMessage());
        }
    }

    private JSONObject step(String id) throws SpecException {
        Loc l = locate(id);
        if (l == null) throw new SpecException("no step " + id);
        return l.list.optJSONObject(l.index);
    }

    // ---------------- 内部 ----------------

    private static final class Loc {
        final JSONArray list;
        final int index;
        final String ifId;
        final String listName;

        Loc(JSONArray list, int index, String ifId, String listName) {
            this.list = list;
            this.index = index;
            this.ifId = ifId;
            this.listName = listName;
        }
    }

    private Loc locate(String id) {
        if (id == null) return null;
        for (String top : new String[] {"triggers", "steps"}) {
            JSONArray a = doc.optJSONArray(top);
            if (a == null) continue;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if (id.equals(o.optString("id"))) return new Loc(a, i, null, top);
                for (String br : new String[] {THEN, ELSE}) {
                    JSONArray b = o.optJSONArray(br);
                    if (b == null) continue;
                    for (int j = 0; j < b.length(); j++) {
                        JSONObject x = b.optJSONObject(j);
                        if (x != null && id.equals(x.optString("id"))) {
                            return new Loc(b, j, o.optString("id"), br);
                        }
                    }
                }
            }
        }
        return null;
    }

    private JSONArray listAt(Pos at) {
        try {
            if (at.ifId == null) {
                JSONArray a = doc.optJSONArray(at.list);
                if (a == null) {
                    a = new JSONArray();
                    doc.put(at.list, a);
                }
                return a;
            }
            Loc l = locate(at.ifId);
            if (l == null) return null;
            JSONObject iff = l.list.optJSONObject(l.index);
            if (!FlowBlocks.IF.equals(iff.optString("b"))) return null;
            if (!THEN.equals(at.list) && !ELSE.equals(at.list)) return null;
            JSONArray a = iff.optJSONArray(at.list);
            if (a == null) {
                a = new JSONArray();
                iff.put(at.list, a);
            }
            return a;
        } catch (JSONException e) {
            return null;
        }
    }

    private static int branchLen(JSONObject iff, String which) {
        JSONArray a = iff.optJSONArray(which);
        return a == null ? 0 : a.length();
    }

    private static int clampIndex(int i, int len) {
        return Math.max(0, Math.min(len, i));
    }

    private static void insert(JSONArray a, int at, JSONObject o) {
        // JSONArray 没有 insert：从后往前挪一格
        int n = a.length();
        try {
            a.put(n, (Object) null);
            for (int i = n; i > at; i--) a.put(i, a.get(i - 1));
            a.put(at, o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void undoLast() {
        if (undo.isEmpty()) return;
        try {
            doc = new JSONObject(undo.pop());
        } catch (JSONException ignored) {
            // 存进去的就是合法 JSON
        }
    }

    private void reId(JSONObject o, String prefix, Map<String, String> ids) throws JSONException {
        String fresh = newId(prefix);
        ids.put(o.optString("id"), fresh);
        o.put("id", fresh);
        for (String br : new String[] {THEN, ELSE}) {
            JSONArray b = o.optJSONArray(br);
            if (b == null) continue;
            for (int i = 0; i < b.length(); i++) reId(b.getJSONObject(i), "s", ids);
        }
    }

    private static void remapRefs(JSONObject o, Map<String, String> ids) throws JSONException {
        java.util.List<JSONObject> conds = new java.util.ArrayList<>();
        if (o.optJSONObject("when") != null) conds.add(o.optJSONObject("when"));
        JSONArray ca = o.optJSONArray("conds");
        for (int i = 0; ca != null && i < ca.length(); i++) if (ca.optJSONObject(i) != null) conds.add(ca.optJSONObject(i));
        for (JSONObject w : conds) {
            String ref = w.optString("ref", "");
            int dot = ref.indexOf('.');
            String to = dot > 0 ? ids.get(ref.substring(0, dot)) : null;
            if (to != null) w.put("ref", to + ref.substring(dot));
        }
        for (String bag : new String[] {"p", "t"}) {
            JSONObject b = o.optJSONObject(bag);
            if (b == null) continue;
            Set<String> names = new HashSet<>();
            for (Iterator<String> it = b.keys(); it.hasNext(); ) names.add(it.next());
            for (String k : names) {
                if (b.opt(k) instanceof String) b.put(k, remapText(b.getString(k), ids));
            }
        }
        if (o.opt("prompt") instanceof String) o.put("prompt", remapText(o.getString("prompt"), ids));
        for (String br : new String[] {THEN, ELSE}) {
            JSONArray a = o.optJSONArray(br);
            for (int i = 0; a != null && i < a.length(); i++) remapRefs(a.getJSONObject(i), ids);
        }
    }

    private static String remapText(String text, Map<String, String> ids) {
        Matcher m = SpecValidator.REF.matcher(text);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String to = ids.get(m.group(1));
            m.appendReplacement(b, Matcher.quoteReplacement(
                    to == null ? m.group(0) : "{" + to + "." + m.group(2) + "}"));
        }
        m.appendTail(b);
        return b.toString();
    }

    private static final String ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789";
    private static final String LETTERS = "abcdefghijkmnpqrstuvwxyz";

    /** 随机短串 id（前缀 + 5 位，头一位是字母），这次编辑里出现过的不再发。 */
    String newId(String prefix) {
        while (true) {
            StringBuilder b = new StringBuilder(prefix);
            // 头一位只用字母：免得随机出「s23456」这种，和旧的「s1」「s2」编号长得一样
            b.append(LETTERS.charAt(rnd.nextInt(LETTERS.length())));
            for (int i = 0; i < 4; i++) b.append(ALPHABET.charAt(rnd.nextInt(ALPHABET.length())));
            String id = b.toString();
            if (usedIds.add(id)) return id;
        }
    }

    private void collectIds(JSONArray a) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            usedIds.add(o.optString("id"));
            collectIds(o.optJSONArray(THEN));
            collectIds(o.optJSONArray(ELSE));
        }
    }
}
