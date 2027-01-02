package com.ti.tasktimer.engine.block;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 一块积木的唯一定义（设计 XINFA-BLOCKS 第 1、2 节）。编辑器、校验器、解释器、试运行、写心法的 AI
 * 都读这一份，加一块积木只改一处。
 *
 * 第 1 步（地基）只有定义，没有执行代码；执行代码第 2 步按类别加在 blocks/*Blocks 里。
 * id 发布后不许改名、不许挪作他用（旧心法和账本都靠它）。
 *
 * say 是回读模板：{旋钮名} 换成旋钮的大白话，{t.键} 换成显示文字；方括号 [ ... ] 里的片段
 * 只要有一个占位是空的，整段省略。纯 Java。
 */
public final class BlockDef {

    /** 12 类，只影响展示。 */
    public enum Category {
        TRIGGER("触发", "Triggers"),
        CONDITION("条件", "Conditions"),
        READ("读数据", "Read data"),
        WRITE("写数据", "Write data"),
        FLOW("流程", "Flow"),
        UI("弹窗与聊天", "Cards and chat"),
        PHONE("手机", "Phone"),
        APPS("管住软件", "Apps"),
        TASK("任务", "Tasks"),
        AI("AI 判断", "AI"),
        NET("上网", "Web"),
        CONNECTOR("连接器", "Connectors");

        public final String zh;
        public final String en;

        Category(String zh, String en) {
            this.zh = zh;
            this.en = en;
        }
    }

    /** 决定能放在哪、怎么执行。 */
    public enum Role { TRIGGER, CHECK, ACTION, WAIT, FLOW }

    /** 校验和守门用：只显示 / 写数据 / 收紧（盖住、锁定）/ 放松（放行）。 */
    public enum Effect { NONE, SHOW, WRITE, RESTRICT, RELAX }

    /** 断网时：照常 / 用模板句 / 走失败路。 */
    public enum Offline { NORMAL, TEMPLATE, FAIL }

    private static final Pattern ID = Pattern.compile("^[a-z]+\\.[a-z][a-z0-9_]*$");

    /**
     * 一块积木自己的额外规矩（旋钮之间的关系等）。合格回 null，不合格回一句英文原因。
     * 只看这一步自己的值，纯计算。
     */
    public interface Rule {
        String check(SpecStep s, BlockDef d);
    }

    public final String id;
    public final Category category;
    public final Role role;
    public final String nameZh;
    public final String nameEn;
    public final String sayZh;
    public final String sayEn;
    /** 提示词默认值；没有 AI 的积木为 null。 */
    public final String prompt;
    public final int promptMaxLen;
    public final boolean untrusted;
    /** 需要的系统权限（如 "accessibility"）；不需要为 null。 */
    public final String permission;
    public final Effect effect;
    public final Offline offline;
    /** 产出只能留在本机显示，不能进给 AI 或会上云的积木（读通知内容，设计 6.4）。 */
    public final boolean localOnly;
    /** 从哪个 versionCode 起支持（设计 5.4）；0＝引擎一出就有。 */
    public final int since;
    /** 计划在哪个阶段做好执行代码（"B2" 等），只作说明。 */
    public final String stage;
    /** 前面必须有一定会跑到的哪块积木（如审理由要先写理由）；不需要为 null。 */
    public final String needs;

    /** 执行代码做好了没有；没做好的不进积木库（11.12：库里看见的每一块都真的能用）。 */
    public final boolean ready;

    /**
     * 这块积木「看屏幕」：读前台是哪个软件、屏幕上是什么，或读屏幕守卫的分神判定。
     * 用了这种积木的心法就是用到屏幕监测的心法：任务勾了「不需要监测分神」时默认一起停
     * （NoGuardXinfa）。只管动作的（盖住、锁定、回桌面）不算看屏幕。
     */
    public final boolean watchesScreen;

    private final Map<String, Param> params;
    private final Map<String, TextSlot> texts;
    private final Map<String, Output> outputs;
    private final List<Rule> rules;

    private BlockDef(Builder b) {
        this.id = b.id;
        this.category = b.category;
        this.role = b.role;
        this.nameZh = b.nameZh;
        this.nameEn = b.nameEn;
        this.sayZh = b.sayZh != null ? b.sayZh : b.nameZh;
        this.sayEn = b.sayEn != null ? b.sayEn : b.nameEn;
        this.prompt = b.prompt;
        this.promptMaxLen = b.promptMaxLen;
        this.untrusted = b.untrusted;
        this.localOnly = b.localOnly;
        this.permission = b.permission;
        this.effect = b.effect;
        this.offline = b.offline;
        this.since = b.since;
        this.stage = b.stage;
        this.needs = b.needs;
        this.ready = b.ready;
        this.watchesScreen = b.watchesScreen;
        this.rules = Collections.unmodifiableList(new ArrayList<>(b.rules));
        this.params = Collections.unmodifiableMap(new LinkedHashMap<>(b.params));
        this.texts = Collections.unmodifiableMap(new LinkedHashMap<>(b.texts));
        this.outputs = Collections.unmodifiableMap(new LinkedHashMap<>(b.outputs));
    }

    public String name(boolean en) { return en ? nameEn : nameZh; }

    public String say(boolean en) { return en ? sayEn : sayZh; }

    public Param param(String name) { return params.get(name); }

    public List<Param> params() { return new ArrayList<>(params.values()); }

    public TextSlot text(String key) { return texts.get(key); }

    public List<TextSlot> texts() { return new ArrayList<>(texts.values()); }

    public Output output(String name) { return outputs.get(name); }

    public List<Output> outputs() { return new ArrayList<>(outputs.values()); }

    public boolean hasPrompt() { return prompt != null; }

    public List<Rule> rules() { return rules; }

    /** 这一步旋钮的实际值：设了用设的，没设用默认值。 */
    public Object value(SpecStep s, String param) {
        Object v = s.param(param);
        if (v != null) return v;
        Param p = params.get(param);
        return p == null ? null : p.def;
    }

    /** 这一步显示文字的实际值：改过用改过的，没改用默认值。 */
    public String textValue(SpecStep s, String key, boolean en) {
        String v = s.text(key);
        if (v != null) return v;
        TextSlot t = texts.get(key);
        return t == null ? null : t.def(en);
    }

    /** 用户能等这块积木（弹窗等人回答、等一会儿）。 */
    public boolean waits() { return role == Role.WAIT; }

    public static Builder trigger(String id) { return new Builder(id, Category.TRIGGER, Role.TRIGGER); }

    public static Builder check(String id) { return new Builder(id, Category.CONDITION, Role.CHECK); }

    /** 条件一样的走法（不成立就停、能被「如果」引用），但放在别的类里（如流程里的「并且 / 或者」）。 */
    public static Builder check(String id, Category c) { return new Builder(id, c, Role.CHECK); }

    public static Builder action(String id, Category c) { return new Builder(id, c, Role.ACTION); }

    public static Builder waiting(String id, Category c) { return new Builder(id, c, Role.WAIT); }

    public static Builder flow(String id) { return new Builder(id, Category.FLOW, Role.FLOW); }

    public static final class Builder {
        private final String id;
        private final Category category;
        private final Role role;
        private String nameZh;
        private String nameEn;
        private String sayZh;
        private String sayEn;
        private String prompt;
        private int promptMaxLen = 500;
        private boolean untrusted;
        private boolean localOnly;
        private String permission;
        private Effect effect = Effect.NONE;
        private Offline offline = Offline.NORMAL;
        private int since;
        private String stage = "";
        private String needs;
        private boolean ready = true;
        private boolean watchesScreen;
        private final List<Rule> rules = new ArrayList<>();
        private final Map<String, Param> params = new LinkedHashMap<>();
        private final Map<String, TextSlot> texts = new LinkedHashMap<>();
        private final Map<String, Output> outputs = new LinkedHashMap<>();

        private Builder(String id, Category category, Role role) {
            this.id = id;
            this.category = category;
            this.role = role;
        }

        public Builder name(String zh, String en) { nameZh = zh; nameEn = en; return this; }

        public Builder say(String zh, String en) { sayZh = zh; sayEn = en; return this; }

        public Builder param(Param p) {
            if (params.put(p.name, p) != null) throw new IllegalStateException(id + ": duplicate param " + p.name);
            return this;
        }

        public Builder text(String key, String zh, String en, int maxLen) {
            if (texts.put(key, new TextSlot(key, zh, en, maxLen)) != null) {
                throw new IllegalStateException(id + ": duplicate text " + key);
            }
            return this;
        }

        public Builder prompt(String def, int maxLen) { prompt = def; promptMaxLen = maxLen; return this; }

        public Builder output(Output o) {
            if (outputs.put(o.name, o) != null) throw new IllegalStateException(id + ": duplicate output " + o.name);
            return this;
        }

        public Builder untrusted() { untrusted = true; return this; }
        public Builder localOnly() { localOnly = true; return this; }

        public Builder permission(String p) { permission = p; return this; }

        public Builder effect(Effect e) { effect = e; return this; }

        public Builder offline(Offline o) { offline = o; return this; }

        public Builder since(int versionCode) { since = versionCode; return this; }

        public Builder stage(String s) { stage = s; return this; }

        public Builder needs(String blockId) { needs = blockId; return this; }

        public Builder notReady() { ready = false; return this; }

        /** 看屏幕的积木（见 {@link BlockDef#watchesScreen}）。 */
        public Builder watchesScreen() { watchesScreen = true; return this; }

        public Builder rule(Rule r) { rules.add(r); return this; }

        public BlockDef build() {
            if (id == null || !ID.matcher(id).matches()) throw new IllegalStateException("bad block id: " + id);
            if (nameZh == null || nameEn == null) throw new IllegalStateException(id + ": missing name");
            if (role == Role.TRIGGER && category != Category.TRIGGER) {
                throw new IllegalStateException(id + ": trigger outside trigger category");
            }
            return new BlockDef(this);
        }
    }
}
