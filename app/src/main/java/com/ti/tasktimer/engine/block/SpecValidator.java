package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.blocks.FlowBlocks;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 保存前的全部静态检查（设计 XINFA-BLOCKS 第 3、5.4、6.3 节，第 14 节 SpecValidatorTest）。
 *
 * 两种结论：
 * - needsUpdate：有不认识的积木、积木比本机软件新、或格式版本更高。整条心法不跑，JSON 原样保留、
 *   不许回写；绝不跳过不认识的积木接着跑（跳过一个条件可能把「有条件地锁」变成「无条件地锁」）。
 * - 其他问题：这一版不能保存（也不能跑）。
 *
 * 只做静态检查，不碰存储和系统。纯 Java。
 */
public final class SpecValidator {

    public enum Code {
        NEEDS_UPDATE,
        UNKNOWN_BLOCK,
        MISSING_FIELD,
        BAD_MODE,
        BAD_LIMIT,
        NO_TRIGGER,
        NOT_A_TRIGGER,
        TRIGGER_IN_STEPS,
        NO_STEP,
        MISSING_STEP_ID,
        DUP_STEP_ID,
        UNKNOWN_PARAM,
        BAD_PARAM,
        UNKNOWN_TEXT,
        TEXT_TOO_LONG,
        NO_PROMPT_SLOT,
        PROMPT_TOO_LONG,
        BAD_WHEN,
        BAD_REF,
        BRANCH_ON_NON_IF,
        IF_TOO_DEEP,
        UNTRUSTED_DRIVES_ACTION,
        TOO_MANY_STEPS,
        /** 选项值不认识（可能是新版软件加的选项）。 */
        UNKNOWN_CHOICE,
        /** p / t / when / prompt 写了但类型不对（不能当没写而用默认值）。 */
        BAD_FIELD,
        BAD_LOCK_WHILE,
        /** 前面缺一定会跑到的前置积木（如审理由前没有写理由）。 */
        MISSING_INPUT,
        /** 积木自己的额外规矩没过（时段起止相同、选项文字空着等）。 */
        BLOCK_RULE,
        /** 拿「聊完了」当放行关口：聊天的 ok 是用户点的，不是 AI 认可，放行前必须先审理由（11.8）。 */
        CHAT_NOT_A_GATE,
        /** 「接着跑」绕成了圈，或接得超过 FlowBlocks.MAX_CHAIN 层（4e）。 */
        CHAIN_LOOP,
        /** 动任务（修改、开始、暂停、完成、加时）之前，这一次运行里没有一定会被用户答过的弹窗（11.16）。 */
        NEEDS_USER_TAP,
        /** 只能留在本机的内容（通知）被写进了给 AI 或会上云的积木里。 */
        PRIVATE_STAYS_LOCAL
    }

    public static final class Issue {
        public final Code code;
        /** 出问题的步骤 id；整条心法的问题为 null。 */
        public final String step;
        public final String detail;

        Issue(Code code, String step, String detail) {
            this.code = code;
            this.step = step;
            this.detail = detail;
        }

        @Override public String toString() {
            return code + (step == null ? "" : "@" + step) + (detail == null ? "" : ": " + detail);
        }
    }

    public static final class Result {
        public final List<Issue> issues;

        Result(List<Issue> issues) {
            this.issues = Collections.unmodifiableList(issues);
        }

        /** 没有任何问题：能存、（mode 允许时）能跑。 */
        public boolean ok() {
            return issues.isEmpty();
        }

        /**
         * 需要更新软件：整条不跑、不回写（设计 5.4）。认识积木、但旋钮、文字键、选项值或 mode
         * 不认识，也按新版软件写的处理，不当成用户写错。
         */
        public boolean needsUpdate() {
            for (Issue i : issues) {
                switch (i.code) {
                    case NEEDS_UPDATE:
                    case UNKNOWN_BLOCK:
                    case UNKNOWN_PARAM:
                    case UNKNOWN_TEXT:
                    case UNKNOWN_CHOICE:
                    case BAD_MODE:
                        return true;
                    default:
                        break;
                }
            }
            return false;
        }

        public boolean has(Code c) {
            for (Issue i : issues) if (i.code == c) return true;
            return false;
        }
    }

    /** 一条心法最多几个触发、几个步骤（含分叉里的）。防手滑和坏数据，不是给正常使用设的限。 */
    public static final int MAX_TRIGGERS = 10;
    public static final int MAX_STEPS = 100;

    private static final Set<String> MODES = new HashSet<>();
    static {
        Collections.addAll(MODES, XinfaSpec.MODE_DRAFT, XinfaSpec.MODE_SHADOW,
                XinfaSpec.MODE_LIVE, XinfaSpec.MODE_OFF);
    }

    private static final Set<String> OPS = new HashSet<>();
    static {
        Collections.addAll(OPS, "==", "!=", "<", "<=", ">", ">=");
    }

    /** 文字和旋钮里的 {步骤id.产出名} 引用。{now} 这类不带点的是全局变量，不在这里管。 */
    static final Pattern REF = Pattern.compile("\\{([A-Za-z0-9_]+)\\.([A-Za-z0-9_]+)\\}");
    private static final Pattern REF_WHOLE = Pattern.compile("^([A-Za-z0-9_]+)\\.([A-Za-z0-9_]+)$");
    private static final Pattern HHMM = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");

    private final BlockRegistry registry;
    private final int appVersionCode;

    public SpecValidator(BlockRegistry registry, int appVersionCode) {
        this.registry = registry;
        this.appVersionCode = appVersionCode;
    }

    /** 同 validate，另查「接着跑」有没有绕圈、接得太深（要看别的心法，所以单给一个 lookup）。 */
    public Result validate(XinfaSpec spec, SpecDiff.Lookup others) {
        Result r = validate(spec);
        if (r.needsUpdate()) return r;
        SpecChain.Problem p = SpecChain.check(spec, others);
        if (p == null) return r;
        List<Issue> out = new ArrayList<>(r.issues);
        out.add(new Issue(Code.CHAIN_LOOP, null, p.name()));
        return new Result(out);
    }

    public Result validate(XinfaSpec spec) {
        List<Issue> out = new ArrayList<>();
        if (spec.v() > XinfaSpec.FORMAT) {
            out.add(new Issue(Code.NEEDS_UPDATE, null, "format v" + spec.v()));
            return new Result(out);
        }
        if (spec.v() < 1) out.add(new Issue(Code.MISSING_FIELD, null, "v"));
        if (spec.id().trim().isEmpty()) out.add(new Issue(Code.MISSING_FIELD, null, "id"));
        if (spec.name().trim().isEmpty()) out.add(new Issue(Code.MISSING_FIELD, null, "name"));
        if (!MODES.contains(spec.mode())) out.add(new Issue(Code.BAD_MODE, null, spec.mode()));
        checkLimits(spec, out);
        if (spec.hasField("lock_while")) {
            Object lw = spec.field("lock_while");
            if (!XinfaSpec.LOCK_WINDOW.equals(lw)) out.add(new Issue(Code.BAD_LOCK_WHILE, null, String.valueOf(lw)));
        }

        // 先看积木认不认识：有一块不认识，整条都要更新软件，后面的细查没有意义
        List<SpecStep> all = new ArrayList<>(spec.triggers());
        all.addAll(spec.allSteps());
        boolean unknown = false;
        for (SpecStep s : all) {
            BlockDef d = registry.get(s.block());
            if (s.block().isEmpty()) {
                out.add(new Issue(Code.MISSING_FIELD, s.id(), "b"));
                unknown = true;
            } else if (d == null) {
                out.add(new Issue(Code.UNKNOWN_BLOCK, s.id(), s.block()));
                unknown = true;
            } else if (d.since > appVersionCode) {
                out.add(new Issue(Code.NEEDS_UPDATE, s.id(), s.block() + " since " + d.since));
                unknown = true;
            }
        }
        if (unknown) return new Result(out);

        if (spec.triggers().isEmpty()) out.add(new Issue(Code.NO_TRIGGER, null, null));
        if (spec.triggers().size() > MAX_TRIGGERS) out.add(new Issue(Code.TOO_MANY_STEPS, null, "triggers"));
        if (spec.steps().isEmpty()) out.add(new Issue(Code.NO_STEP, null, null));
        if (spec.allSteps().size() > MAX_STEPS) out.add(new Issue(Code.TOO_MANY_STEPS, null, "steps"));

        Set<String> ids = new HashSet<>();
        for (SpecStep s : all) {
            String id = s.id();
            if (id.trim().isEmpty()) out.add(new Issue(Code.MISSING_STEP_ID, null, s.block()));
            else if (!ids.add(id)) out.add(new Issue(Code.DUP_STEP_ID, id, null));
        }

        for (SpecStep t : spec.triggers()) {
            BlockDef d = registry.get(t.block());
            if (d.role != BlockDef.Role.TRIGGER) out.add(new Issue(Code.NOT_A_TRIGGER, t.id(), t.block()));
            if (t.hasBranches() || t.hasWhenField()) out.add(new Issue(Code.BRANCH_ON_NON_IF, t.id(), null));
            checkStepBody(t, d, out);
        }

        Map<String, SpecStep> byId = new HashMap<>();
        for (SpecStep s : spec.allSteps()) byId.put(s.id(), s);
        walk(spec.steps(), 0, new HashSet<String>(), byId, out);
        chatGate(spec.steps(), false, out);
        tapGate(spec.steps(), false, out);

        checkUntrusted(spec, byId, out);
        checkLocalOnly(spec, out);
        return new Result(out);
    }

    private void checkLimits(XinfaSpec spec, List<Issue> out) {
        JSONObject l = spec.limitsRaw();
        if (l == null) {
            if (spec.hasField("limits")) out.add(new Issue(Code.BAD_LIMIT, null, "limits"));
            return;
        }
        for (String k : new String[] {"cooldown_min", "max_per_day"}) {
            if (!l.has(k) || l.isNull(k)) continue;
            Integer n = Param.asInt(l.opt(k));
            if (n == null || n < 0) out.add(new Issue(Code.BAD_LIMIT, null, k));
        }
    }

    /** 按执行顺序走一遍：avail＝这一步之前在每条路上都已经跑过的步骤 id。 */
    private void walk(List<SpecStep> steps, int depth, Set<String> avail,
                      Map<String, SpecStep> byId, List<Issue> out) {
        for (SpecStep s : steps) {
            BlockDef d = registry.get(s.block());
            if (d.role == BlockDef.Role.TRIGGER) out.add(new Issue(Code.TRIGGER_IN_STEPS, s.id(), s.block()));
            checkStepBody(s, d, out);
            checkTextRefs(s, avail, byId, out);
            boolean isIf = FlowBlocks.IF.equals(d.id);
            if (!isIf && (s.hasBranches() || s.hasWhenField())) {
                out.add(new Issue(Code.BRANCH_ON_NON_IF, s.id(), null));
            }
            boolean isLogic = FlowBlocks.LOGIC.equals(d.id);
            if (isLogic) checkConds(s, avail, byId, out);
            else if (s.hasCondsField()) out.add(new Issue(Code.BAD_FIELD, s.id(), "conds"));
            if (d.needs != null && !ranBefore(d.needs, avail, byId)) {
                out.add(new Issue(Code.MISSING_INPUT, s.id(), "needs " + d.needs));
            }
            if (isIf) {
                if (depth >= 1) out.add(new Issue(Code.IF_TOO_DEEP, s.id(), null));
                checkWhen(s, avail, byId, out);
                walk(s.thenSteps(), depth + 1, new HashSet<>(avail), byId, out);
                walk(s.elseSteps(), depth + 1, new HashSet<>(avail), byId, out);
            }
            avail.add(s.id());
        }
    }

    private boolean ranBefore(String blockId, Set<String> avail, Map<String, SpecStep> byId) {
        for (String id : avail) {
            SpecStep x = byId.get(id);
            if (x != null && blockId.equals(x.block())) return true;
        }
        return false;
    }

    private void checkStepBody(SpecStep s, BlockDef d, List<Issue> out) {
        for (String f : s.badlyTypedFields()) out.add(new Issue(Code.BAD_FIELD, s.id(), f));
        for (String name : s.paramNames()) {
            Param p = d.param(name);
            if (p == null) {
                out.add(new Issue(Code.UNKNOWN_PARAM, s.id(), name));
                continue;
            }
            Object v = s.param(name);
            if (v == null) continue; // 显式 null 等于没设，用默认值
            if (v instanceof String && REF.matcher((String) v).find() && p.type == Param.Type.TEXT) continue;
            String err = p.check(v);
            if (err == null) continue;
            Code c = p.type == Param.Type.CHOICE && v instanceof String ? Code.UNKNOWN_CHOICE : Code.BAD_PARAM;
            out.add(new Issue(c, s.id(), name + " " + err));
        }
        for (BlockDef.Rule rule : d.rules()) {
            String err = rule.check(s, d);
            if (err != null) out.add(new Issue(Code.BLOCK_RULE, s.id(), err));
        }
        for (String key : s.textKeys()) {
            TextSlot t = d.text(key);
            if (t == null) {
                out.add(new Issue(Code.UNKNOWN_TEXT, s.id(), key));
                continue;
            }
            String v = s.text(key);
            if (v != null && v.codePointCount(0, v.length()) > t.maxLen) {
                out.add(new Issue(Code.TEXT_TOO_LONG, s.id(), key + " > " + t.maxLen));
            }
        }
        if (s.hasPromptField()) {
            if (!d.hasPrompt()) {
                out.add(new Issue(Code.NO_PROMPT_SLOT, s.id(), null));
            } else {
                String pr = s.prompt();
                if (pr != null && pr.codePointCount(0, pr.length()) > d.promptMaxLen) {
                    out.add(new Issue(Code.PROMPT_TOO_LONG, s.id(), "> " + d.promptMaxLen));
                }
            }
        }
    }

    /** 「并且 / 或者」：1 到 FlowBlocks.MAX_CONDS 个条件，每个按「如果」的条件同样查（引用前面跑过的、类型对得上）。 */
    private void checkConds(SpecStep s, Set<String> avail, Map<String, SpecStep> byId, List<Issue> out) {
        List<JSONObject> cs = s.conds();
        if (cs.isEmpty()) {
            out.add(new Issue(Code.BAD_WHEN, s.id(), "conds missing"));
            return;
        }
        if (cs.size() > FlowBlocks.MAX_CONDS) out.add(new Issue(Code.BAD_WHEN, s.id(), "conds > " + FlowBlocks.MAX_CONDS));
        for (JSONObject w : cs) checkCond(s, w, avail, byId, out);
    }

    private void checkWhen(SpecStep s, Set<String> avail, Map<String, SpecStep> byId, List<Issue> out) {
        JSONObject w = s.when();
        if (w == null) {
            out.add(new Issue(Code.BAD_WHEN, s.id(), "missing"));
            return;
        }
        checkCond(s, w, avail, byId, out);
    }

    private void checkCond(SpecStep s, JSONObject w, Set<String> avail, Map<String, SpecStep> byId, List<Issue> out) {
        String ref = w.optString("ref", "");
        String op = w.optString("op", "==");
        Object value = w.opt("value");
        Matcher m = REF_WHOLE.matcher(ref);
        if (!m.matches()) {
            out.add(new Issue(Code.BAD_WHEN, s.id(), "ref"));
            return;
        }
        Output o = resolve(m.group(1), m.group(2), s.id(), avail, byId, out);
        if (o == null) return;
        if (!OPS.contains(op)) {
            out.add(new Issue(Code.BAD_WHEN, s.id(), "op " + op));
            return;
        }
        boolean eq = "==".equals(op) || "!=".equals(op);
        switch (o.type) {
            case BOOL:
                if (!eq || !(value instanceof Boolean)) out.add(new Issue(Code.BAD_WHEN, s.id(), "bool"));
                break;
            case NUMBER:
                if (!(value instanceof Number)) out.add(new Issue(Code.BAD_WHEN, s.id(), "number"));
                break;
            case TIME:
                if (!(value instanceof String) || !HHMM.matcher((String) value).matches()) {
                    out.add(new Issue(Code.BAD_WHEN, s.id(), "time"));
                }
                break;
            case TEXT:
            default:
                if (!eq || !(value instanceof String)) out.add(new Issue(Code.BAD_WHEN, s.id(), "text"));
                break;
        }
    }

    /**
     * 聊天不能直接当放行的关口（11.8，复查 c）：放松类积木前面只要跑过「弹出聊天框」，
     * 中间就必须有「审一审理由」，不管放松积木在不在「如果」的分支里。
     * 分支各自从进来时的状态走；分支走完，任一条路上还欠着审理由，就算还欠着（保守）。
     * @return 走完这一串后是否还欠着审理由
     */
    private boolean chatGate(List<SpecStep> steps, boolean pending, List<Issue> out) {
        for (SpecStep st : steps) {
            BlockDef bd = registry.get(st.block());
            if (bd == null) continue;
            if (com.ti.tasktimer.engine.block.blocks.UiBlocks.isChat(bd.id)) pending = true;
            else if ("ai.review_reason".equals(bd.id)) pending = false;
            else if (bd.effect == BlockDef.Effect.RELAX && pending) {
                out.add(new Issue(Code.CHAT_NOT_A_GATE, st.id(), "after ui.chat"));
            }
            if (FlowBlocks.IF.equals(bd.id)) {
                boolean a = chatGate(st.thenSteps(), pending, out);
                boolean b = chatGate(st.elseSteps(), pending, out);
                pending = a || b;
            }
        }
        return pending;
    }

    /**
     * 动任务要先有人点过（11.16）：修改、开始、暂停、完成、加时前面，必须有一定跑过、等用户答了才往下走的弹窗
     * （大窗、选项、理由、选时间、自问一句）。聊天不算，理由同 6.3。「如果」的两路各自从进来时的状态走；
     * 走完两路都答过才算答过（保守）。
     * @return 走完这一串后是否一定答过
     */
    private boolean tapGate(List<SpecStep> steps, boolean answered, List<Issue> out) {
        for (SpecStep st : steps) {
            BlockDef bd = registry.get(st.block());
            if (bd == null) continue;
            if (com.ti.tasktimer.engine.block.blocks.TaskBlocks.NEEDS_TAP.contains(bd.id) && !answered) {
                out.add(new Issue(Code.NEEDS_USER_TAP, st.id(), bd.id));
            }
            if (com.ti.tasktimer.engine.block.blocks.TaskBlocks.USER_TAPS.contains(bd.id)) answered = true;
            if (FlowBlocks.IF.equals(bd.id)) {
                boolean a = tapGate(st.thenSteps(), answered, out);
                boolean b = tapGate(st.elseSteps(), answered, out);
                answered = a && b;
            }
        }
        return answered;
    }

    private void checkTextRefs(SpecStep s, Set<String> avail, Map<String, SpecStep> byId, List<Issue> out) {
        for (String v : s.stringValues()) {
            Matcher m = REF.matcher(v);
            while (m.find()) resolve(m.group(1), m.group(2), s.id(), avail, byId, out);
        }
    }

    /** 引用要指向一个在此之前一定跑过的步骤、且那块积木有这个产出。 */
    private Output resolve(String stepId, String outName, String at, Set<String> avail,
                           Map<String, SpecStep> byId, List<Issue> out) {
        SpecStep target = byId.get(stepId);
        if (target == null || !avail.contains(stepId)) {
            out.add(new Issue(Code.BAD_REF, at, stepId + "." + outName + " not before"));
            return null;
        }
        Output o = registry.get(target.block()).output(outName);
        if (o == null) out.add(new Issue(Code.BAD_REF, at, stepId + "." + outName + " no such output"));
        return o;
    }

    /**
     * 外来内容不能驱动动作（设计 6.3）：
     * 带「外来」标记的积木产出、以及引用了它的步骤的产出，都算外来（AI 总结过也一样）；
     * 中间隔一次用户在弹窗上的回答就算可信（那是用户自己的决定）。
     * 「如果」的条件引用了外来值，分叉里又有写任务、收紧、放松类积木；或这类积木自己的旋钮、
     * 文字引用了外来值：都不让保存。
     */
    private void checkUntrusted(XinfaSpec spec, Map<String, SpecStep> byId, List<Issue> out) {
        Set<String> tainted = new HashSet<>();
        for (SpecStep s : spec.allSteps()) {
            BlockDef d = registry.get(s.block());
            // 用户点按钮、写字、选时间是用户自己的决定，算可信；聊天这类带提示词的，结论是 AI 给的，不算
            boolean userAnswer = d.role == BlockDef.Role.WAIT && d.effect == BlockDef.Effect.SHOW
                    && !d.hasPrompt();
            if (d.untrusted || (!userAnswer && refsTainted(s, tainted))) tainted.add(s.id());
        }
        if (tainted.isEmpty()) return;
        for (SpecStep s : spec.allSteps()) {
            BlockDef d = registry.get(s.block());
            if (FlowBlocks.IF.equals(d.id) && whenTainted(s, tainted)) {
                List<SpecStep> branch = new ArrayList<>(s.thenSteps());
                branch.addAll(s.elseSteps());
                for (SpecStep b : branch) {
                    if (drivesAction(registry.get(b.block()))) {
                        out.add(new Issue(Code.UNTRUSTED_DRIVES_ACTION, s.id(), "branch " + b.id()));
                        break;
                    }
                }
            } else if (drivesAction(d) && textRefsTainted(s, tainted)) {
                out.add(new Issue(Code.UNTRUSTED_DRIVES_ACTION, s.id(), "params"));
            }
        }
    }

    private static boolean drivesAction(BlockDef d) {
        if (d == null) return false;
        return d.effect == BlockDef.Effect.RESTRICT || d.effect == BlockDef.Effect.RELAX
                || (d.effect == BlockDef.Effect.WRITE && d.category == BlockDef.Category.TASK);
    }

    /** 通知内容只进本机显示的积木：引用它的其它步骤（给 AI 的话、笔记、任务）一律不让保存。 */
    private void checkLocalOnly(XinfaSpec spec, List<Issue> out) {
        Set<String> kept = new HashSet<>();
        for (SpecStep s : spec.allSteps()) {
            if (!mayUseLocal(s.block()) && textRefsTainted(s, kept)) {
                out.add(new Issue(Code.PRIVATE_STAYS_LOCAL, s.id(), s.block()));
            }
            keep(registry, s, kept);
        }
    }

    /** 这种积木能不能引用只许留在本机的内容。 */
    static boolean mayUseLocal(String block) {
        return FlowBlocks.IF.equals(block) || FlowBlocks.LOGIC.equals(block) || LOCAL_SHOW.contains(block);
    }

    /** s 的产出要不要也留在本机：它本身是通知内容，或是一张引用了通知内容的卡（回答里可能带着原文）。 */
    static void keep(BlockRegistry reg, SpecStep s, Set<String> kept) {
        BlockDef d = reg.get(s.block());
        if (d == null) return;
        if (d.localOnly || d.role == BlockDef.Role.WAIT && LOCAL_SHOW.contains(d.id) && textRefsTainted(s, kept)) {
            kept.add(s.id());
        }
    }

    private static final Set<String> LOCAL_SHOW = new HashSet<>(java.util.Arrays.asList(
            "ui.card", "ui.options", "phone.notify", "phone.float"));

    private static boolean refsTainted(SpecStep s, Set<String> tainted) {
        return whenTainted(s, tainted) || textRefsTainted(s, tainted);
    }

    private static boolean whenTainted(SpecStep s, Set<String> tainted) {
        for (JSONObject w : s.conditions()) {
            Matcher m = REF_WHOLE.matcher(w.optString("ref", ""));
            if (m.matches() && tainted.contains(m.group(1))) return true;
        }
        return false;
    }

    private static boolean textRefsTainted(SpecStep s, Set<String> tainted) {
        for (String v : s.stringValues()) {
            Matcher m = REF.matcher(v);
            while (m.find()) if (tainted.contains(m.group(1))) return true;
        }
        return false;
    }
}
