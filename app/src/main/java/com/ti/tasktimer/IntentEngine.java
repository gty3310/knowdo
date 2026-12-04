package com.ti.tasktimer;

import android.content.Context;

import java.util.List;

/**
 * 离线意图引擎接口（v2.21.0）：规则层（RuleIntentEngine，永远可用）与
 * 小模型层（LlmIntentEngine，模型在位时可用）共用这一口。
 * recognize 返回 null＝本引擎没意见（不是 unknown——unknown 是管线
 * 明确判不出的结论，两者由 IntentCoordinator 分开处置）。
 * recognize 可能阻塞（模型推理），调用方须在后台线程。
 */
public interface IntentEngine {
    String name();

    boolean available(Context c);

    IntentResult recognize(Context c, String text, List<String> taskTitles);
}
