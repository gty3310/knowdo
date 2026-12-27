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
}
