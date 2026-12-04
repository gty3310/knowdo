package com.ti.tasktimer;

import java.util.ArrayList;
import java.util.List;

/**
 * 统一结构化意图（v2.21.0）：离线管线（规则层/小模型层）与执行策略层
 * 之间的唯一数据形状。action 取值与桌面验证管线一致：
 * add_time / pause_current / start_task / list_tasks / done_next /
 * stop_all / unknown。task 存任务原名（执行前再对本地任务库校验换 id）。
 */
public final class IntentResult {
    public String action = "unknown";
    public String task;                 // start_task 的目标任务原名，可空
    public String confidence;           // "high" / "low" / null
    public Integer minutes;             // add_time 分钟
    public Integer percent;             // add_time 百分比
    public final List<String> candidates = new ArrayList<>();
    public String source = "";          // rule / llm（留痕用，不参与判定）

    public boolean isHigh() { return "high".equals(confidence); }

    @Override public String toString() {
        StringBuilder b = new StringBuilder("{action:").append(action);
        if (task != null) b.append(", task:").append(task);
        if (confidence != null) b.append(", conf:").append(confidence);
        if (minutes != null) b.append(", minutes:").append(minutes);
        if (percent != null) b.append(", percent:").append(percent);
        if (!candidates.isEmpty()) b.append(", candidates:").append(candidates);
        return b.append("}").toString();
    }
}
