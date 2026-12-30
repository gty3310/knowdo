package com.ti.tasktimer.engine;

/**
 * Engine.event 的事件类型（XINFA-BLOCKS 第 8 节：第一阶段就开始记，做到试运行时才有 7 天可重放）。
 * 只记包名、任务 id 和时刻，不记窗口标题、视频标题、任务标题、屏幕文字。账本保留 Ledger.KEEP_DAYS 天。
 * 类型名一经写进账本就不改名、不挪作他用。纯 Java。
 */
public final class EngineEvents {

    private EngineEvents() {}

    /** 前台换了软件（去重：同一个软件连续来的窗口事件只记一次）。pkg＝新软件，data.from＝原来的。 */
    public static final String APP_SWITCH = "app_switch";
    /** 开始计时（含不定型、按已用抵扣、另一台设备开始）。data.task＝任务 id，data.how＝start / open / deduct / mirror。 */
    public static final String TASK_START = "task_start";
    /** 暂停后继续计时。data.task、data.how＝resume / open。 */
    public static final String TASK_RESUME = "task_resume";
    /** 暂停。data.task；另一台设备暂停时 data.how＝mirror。 */
    public static final String TASK_PAUSE = "task_pause";
    /** 停止 / 完成。data.task；另一台设备停止时 data.how＝mirror。 */
    public static final String TASK_STOP = "task_stop";
    /** 计时到点。data.task，data.how＝hard（硬停）/ ask（弹结束检查）。 */
    public static final String TASK_DUE = "task_due";
    /** 解锁手机。 */
    public static final String UNLOCK = "unlock";
    /** 熄屏。重放时靠它知道软件没在被用（不然锁屏放一夜会算成用了一夜）。 */
    public static final String SCREEN_OFF = "screen_off";
    /** 亮屏。 */
    public static final String SCREEN_ON = "screen_on";
    /** 日历缓存（云端 gcal）更新了，日历类触发要重排。 */
    public static final String CALENDAR_SYNC = "calendar_sync";
    /** data.how 的取值之一：另一台设备开始 / 暂停 / 停止的计时，本机跟随。 */
    public static final String HOW_MIRROR = "mirror";
    /** 心法弹窗被收起（用户处理完或失效）。xinfa＝哪条心法，data.intent。 */
    public static final String INTENT_CLOSED = "intent_closed";

    // ---- 心法积木 4d 旁听的事件（XINFA 11.16）：在原功能出手的同一处发，原功能照旧；都只在本机发 ----
    /** 从别处进到微信视频号或文章页。pkg＝微信，data.kind＝finder / article。 */
    public static final String WECHAT_FEED = "wechat_feed";
    /** 视频号里换到下一个视频。pkg＝微信。不带标题。 */
    public static final String NEW_VIDEO = "new_video";
    /** 用户点了给任务加时（还没过加时那几问）。data.task。 */
    public static final String TASK_EXTEND = "task_extend";
    /** 一个任务正计时时开始了另一个。data.task＝新任务，data.from＝原来的。 */
    public static final String TASK_SWITCH = "task_switch";
    /** 暂停到点了，人还没回来。data.task。 */
    public static final String PAUSE_OVER = "pause_over";
    /** 空档提醒到点（手上没任务）。data.minutes＝空了多久，data.anchor＝这一段空档从几时算。 */
    public static final String IDLE = "idle";
    /** 被判分神（记进分神记录的那一条，不含备注）。data.task，data.category。 */
    public static final String DRIFT = "drift";
    /** 分神宽限到期。data.acted＝这时还在那个软件上、被处理了。 */
    public static final String GRACE_END = "grace_end";
}
