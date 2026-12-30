package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Param;

/**
 * 流程类积木（附录「流程」）。没有「跳回前面」，也没有循环（设计 4.2 第 4 条）。
 * 「如果 / 否则」的条件写在步骤的 when 里，分叉写在 then / else 里，首版只许一层。
 */
public final class FlowBlocks {

    public static final String IF = "flow.if";
    /** 并且 / 或者（4d）：conds 里最多 MAX_CONDS 个条件，全成立或任一成立，产出 ok。 */
    public static final String LOGIC = "flow.logic";
    public static final int MAX_CONDS = 5;
    /** 接着跑另一条心法（4e）：target＝那条心法的 id；最多接 MAX_CHAIN 层，不许绕圈。 */
    public static final String CHAIN = "flow.chain";
    public static final int MAX_CHAIN = 3;

    private FlowBlocks() {}

    public static void register(BlockRegistry r) {
        r.add(BlockDef.flow(IF)
                .name("如果 / 否则", "If / else")
                .say("如果", "If")
                .stage("B2").build());
        r.add(BlockDef.waiting("flow.wait", BlockDef.Category.FLOW)
                .name("等一会儿", "Wait")
                .say("等 {minutes}", "Wait {minutes}")
                .param(Param.minutes("minutes", "多久", "How long", 5, 1, 12 * 60, 1))
                .stage("B2").build());
        // 没有「如果」引用时不成立就停，和条件积木一样；时段触发把它当门槛（11.16）。
        // conds 里的引用只许指前面跑过的步骤，校验器查（#41 复查留下的事）
        r.add(BlockDef.check(LOGIC, BlockDef.Category.FLOW)
                .name("并且 / 或者", "All / any of")
                .say("几个条件一起看", "Several conditions together")
                .param(Param.choice("how", "怎么算", "How", "all", new String[][] {
                        {"all", "都成立", "all hold"},
                        {"any", "任一成立", "any holds"}}))
                .output(com.ti.tasktimer.engine.block.Output.bool("ok", "成立", "holds"))
                .since(186)
                .stage("B4").build());
        r.add(BlockDef.action(CHAIN, BlockDef.Category.FLOW)
                .name("接着跑另一条心法", "Run another rule")
                .say("接着跑另一条心法", "Then run another rule")
                .param(Param.text("target", "哪一条", "Which rule", "", 0, 40))
                .rule((s, d) -> String.valueOf(d.value(s, "target")).trim().isEmpty() ? "target empty" : null)
                .since(186).stage("B4").build());
        r.add(BlockDef.action("flow.trend", BlockDef.Category.FLOW)
                .name("平均和趋势", "Average and trend")
                .say("看「{name}」过去 {days} 天的平均和变化", "Average and change of \"{name}\" over {days} days")
                .param(Param.var("name", "名字", "Name", "次数"))
                .param(Param.integer("days", "几天", "Days", 7, 2, 30))
                .output(com.ti.tasktimer.engine.block.Output.bool("has", "记录够算", "has enough records"))
                .output(com.ti.tasktimer.engine.block.Output.number("avg", "平均", "average"))
                .output(com.ti.tasktimer.engine.block.Output.number("change", "变化了多少", "change"))
                .since(186).stage("B5").build());
        r.add(BlockDef.action("flow.week_compare", BlockDef.Category.FLOW)
                .name("和上周比", "Compare with last week")
                .say("「{name}」最近 7 天和再前 7 天比", "Compare \"{name}\": last 7 days vs the 7 before")
                .param(Param.var("name", "名字", "Name", "次数"))
                .output(com.ti.tasktimer.engine.block.Output.bool("has", "两段都有记录", "both weeks have records"))
                .output(com.ti.tasktimer.engine.block.Output.number("this_week", "近 7 天平均", "last 7 days average"))
                .output(com.ti.tasktimer.engine.block.Output.number("last_week", "再前 7 天平均", "7 days before average"))
                .output(com.ti.tasktimer.engine.block.Output.number("diff", "差多少", "difference"))
                .since(186).stage("B5").build());
        r.add(BlockDef.flow("flow.cooldown")
                .name("冷却时间", "Cooldown")
                .say("{minutes} 内只出手一次", "At most once per {minutes}")
                .param(Param.minutes("minutes", "多久", "How long", 60, 1, 24 * 60, 5))
                .stage("B2").build());
    }
}
