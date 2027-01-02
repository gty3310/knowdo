package com.ti.tasktimer;

/**
 * 设置清单：哪些跟账号走、哪些只留在本机、为什么。
 *
 * 铁律（见 AGENTS.md）：用户的设置一律跟账号走。新加一项设置就在 {@link #PREFS}（或
 * {@link SettingsSync} 的专用项）里登记；确实带不走的才放进 {@link #LOCAL_KEYS}/
 * {@link #LOCAL_STORES}，写明原因。SettingsCatalogTest 会扫源码，漏登记就不过。
 */
final class SettingsCatalog {

    private SettingsCatalog() {}

    static final char BOOL = 'b';
    static final char INT = 'i';
    static final char TEXT = 's';

    /** 跟账号走的普通开关和选项：{存储名, 键, 类型}。键以 * 结尾＝这个前缀下的所有键。 */
    static final Object[][] PREFS = {
            // 外观与列表
            {"ui_prefs", "lang", TEXT},
            {"ui_prefs", "theme", TEXT},
            {"ui_prefs", "cal_panel_pct", INT},
            {"ui_prefs", "act_view_mode", INT},
            {"ui_prefs", "col_vis_*", BOOL},
            {"ui_prefs", "col_w_*", INT},
            {"habit_page_mode", "compact", BOOL},
            {"zhi2_mode", "page*", TEXT},
            {"ui", "float_enabled", BOOL},
            // 今天安排页当天挑的最重要几件、拖出来的顺序、昨天剩下的定过哪些
            {"day_picks", "picks", TEXT},
            {"day_picks", "order", TEXT},
            {"day_picks", "decided", TEXT},
            // 屏幕守卫与提醒
            {"screenguard", "enabled", BOOL},
            {"screenguard", "nsfw_one_shot", BOOL},
            {"screenguard", "grace_action", TEXT},
            {"screenguard", "guard_difficulty", TEXT},
            {"screenguard", "hard_grace_quota", INT},
            {"screenguard", "semantic_enabled", BOOL},
            {"screenguard", "app_lists_enabled", BOOL},
            // 必要工具：一个软件一个键
            {"screenguard", "wl_*", BOOL},
            // 工作环境：一项一个键，每个环境一句说明；手机和电脑的软件、网页各一类
            {"screenguard", "envapp_*", BOOL},
            {"screenguard", "envweb_*", BOOL},
            {"screenguard", "envmac_*", BOOL},
            {"screenguard", "envmacweb_*", BOOL},
            {"screenguard", "envuse_*", TEXT},
            // Mac 端传上来的已装软件清单，手机上挑电脑软件时用
            {"screenguard", "macapp_*", TEXT},
            // 免监测任务里照常跑的心法（用到屏幕监测的默认停）：一条心法一个键
            {"screenguard", "ngkeep_*", BOOL},
            // 强制模式怎么解锁，和各自的数
            {"screenguard", "force_exit", TEXT},
            {"screenguard", "force_steps", INT},
            {"screenguard", "force_chars", INT},
            {"screenguard", "force_wait_min", INT},
            {"screen_off_policy", "sound_allowed", BOOL},
            {"screen_off_policy", "vibrate_allowed", BOOL},
            {"idle_guard", "enabled", BOOL},
            {"update_prefs", "auto_check", BOOL},
            // 助理与陪修
            {"profile_cells", "origin", TEXT},
            {"profile_cells", "about_user", TEXT},
            {"profile_cells", "speaking_rules", TEXT},
            {"profile_cells", "reminder_line", TEXT},
            {"peixiu", "paused_*", BOOL},
            {"guard", "muse_pkg", TEXT},
            // 锁定时放行哪些软件（手动改过的）
            {"app_class", "m_*", TEXT},
            // 三条旧心法改过的文字和「锁软件」（开关另由心法同步管）
            {"xinfa_prefs", "body_*", TEXT},
            {"xinfa_prefs", "trigger_*", TEXT},
            {"xinfa_prefs", "lock_*", BOOL},
            // 心法弹页上自己改过的标题、问句、提示词
            {"xinfa_prefs", "text_*", TEXT},
            // 心法卡片上显不显示花了多少；用量每台设备各记自己那一格，相加显示
            {"xinfa_prefs", "show_usage", BOOL},
            {"xinfa_usage", "d_*", TEXT},
            // 「打给我」当天打了几次：每台设备记自己那一格，相加才是账号的次数
            {"xinfa_call", "d_*", TEXT},
    };

    /** 上面那些存储里，只留本机的键：{存储名/键（* 结尾＝前缀）, 原因}。 */
    static final String[][] LOCAL_KEYS = {
            {"screenguard/test_*", "守卫测试开关，临时调试用"},
            {"screenguard/unblock_*", "今天用没用过提前解封，当天记账"},
            {"screenguard/semantic_fail_streak", "出错退避，运行状态"},
            {"screenguard/semantic_backoff_until", "出错退避，运行状态"},
            {"screenguard/semantic_note_backoff", "出错退避，运行状态"},
            {"screenguard/diag_mode*", "测试者模式另走 update_prefs.diag_mode"},
            {"idle_guard/snooze_until", "暂缓到几点，运行状态"},
            {"update_prefs/has_local", "内部标记"},
            {"update_prefs/wifi_only", "下载网络走专用项"},
            {"xinfa_prefs/on_*", "心法开关由心法同步管"},
            {"xinfa_prefs/cloud_prefs", "严格度另走 xinfa_prefs 列"},
            {"ui/float_mode2", "悬浮窗现在是大是小，跟手头操作走"},
            {"ui/float_dock_side", "悬浮窗贴哪边，跟屏幕走"},
            {"ui/chatwin_*", "聊天小窗的位置大小，跟屏幕走"},
            {"ui_prefs/act_card_mode", "旧版的视图开关，已被 act_view_mode 取代"},
            {"ui_prefs/list_group_open_*", "分组折叠状态"},
            {"screenguard/guard_enable_pending", "等模型下载完再开守卫的标记"},
            {"screenguard/grace_action_quit", "旧版键，读到时迁成 grace_action"},
            {"app_class/a_*", "自动分好的类，每台手机按装了什么重新分"},
            {"app_class/auto_done", "自动分类做过没有"},
            {"app_class/lock_picked", "问过没有：每台手机装的软件不同，新手机再问一次"},
            {"guard/cooldown_until", "弹页冷却，运行状态"},
            {"guard/grace_*", "宽限倒计时，运行状态"},
            {"guard/session_allow", "本次计时内放行，运行状态"},
            {"guard/last_popup_*", "刚弹过什么，运行状态"},
    };

    /** 整个存储只留本机的：{存储名, 原因}。 */
    static final String[][] LOCAL_STORES = {
            {"ai_reply_fill", "一次性待填文字"},
            {"activity_stream_state", "使用记录的处理进度"},
            {"app_update", "这台手机的下载进度"},
            {"bg_patrol_state", "巡查节拍"},
            {"bedtime_lock", "今晚的锁定进度"},
            {"bottom_chat_bar", "拖出来的高度，跟屏幕大小走"},
            {"bystander_mute", "临时静音状态"},
            {"chat_demo", "示例对话是否放过"},
            {"chat_history", "AI 对话记录是内容不是设置"},
            {"chat_hooks", "弹过没有"},
            {"chat_panel", "没发出去的草稿"},
            {"chat_sessions", "对话记录目录"},
            {"cloud_patch_applied", "云端补丁做过没有"},
            {"end_nag_state", "催促节拍"},
            {"find_next_timer", "进行中的倒计时"},
            {"float_snooze", "暂时收起到几点"},
            {"guard_counts", "今天用掉的次数"},
            {"guard_pending", "还没处理完的弹页"},
            {"habit_remind", "系统闹钟编号"},
            {"idle_nag_state", "催促节拍"},
            {"morning_cards", "这台手机上看过哪些晨间卡"},
            {"morning_gate", "今早的进行状态"},
            {"offline_intent_queue", "断网时还没发的话"},
            {"open_watch", "进行中的计时检查"},
            {"over_plan_gate", "弹过没有"},
            {"overturn_state", "出错记录"},
            {"pause_lock", "进行中的暂停"},
            {"quick_reschedule", "撤销用的快照"},
            {"rollover", "今天滚动过没有"},
            {"sbsync", "同步进度"},
            {"sbtimer", "设备编号和计时对账"},
            {"score_daily", "分数缓存"},
            {"screenguard_state", "进行中的拦截"},
            {"sessions", "计时记录缓存"},
            {"settings_sync", "本机的同步记录"},
            {"sleep_retry", "重读睡眠数据的进度"},
            {"start_baseline", "计时起点"},
            {"suggested_settings", "建议页弹过没有（每台手机的系统开关要各自开）"},
            {"supa", "登录凭证"},
            {"sync", "同步状态和日程缓存"},
            {"task_switch_undo", "撤销用的快照"},
            {"test_plan", "测试清单勾选（另走云端）"},
            {"timer_state", "计时器（另走云端实时同步）"},
            {"today_advice", "云端写的缓存"},
            {"wechat_watch", "进行中的视频检查"},
            {"whats_new", "更新日志弹过没有"},
            {"wiki_cache", "缓存"},
            {"new_app_prompt", "这台手机见过哪些软件、还有哪个没问归类"},
            {"work_env_pick", "这台手机挑过工作环境的任务，挑过不再挑"},
            {"xinfa_blocks", "心法积木，由心法同步管"},
            {"xinfa_cloud", "心法云同步的本机记录"},
            {"xinfa_drafts", "没存的心法草稿"},
            {"xinfa_earn", "这把锁上「做事换时间」的提议"},
            {"xinfa_phone", "静音、勿扰到点恢复用的原状态，只对这台手机有意义"},
            {"xinfa_lock", "进行中的锁定"},
            {"force_used", "强制任务里用过哪些软件，只用来排列表，是这台手机的使用记录"},
            {"zhi_cache", "缓存"},
            {"zhi_photo_pick", "选照片的临时状态"},
    };

    /** 走专用项（{@link SettingsSync}）或自己那一列同步的存储。 */
    static final String[] SYNCED_ELSEWHERE = {
            "accountability", "act_doc_store", "app_lists", "aspiration", "day_avail", "diary_titles_store",
            "end_prefs", "habit_display", "habit_store", "health_store", "idle_nag",
            "prompt_repop", "weekly_store",
    };

    static boolean isSynced(String store, String key) {
        for (Object[] p : PREFS) {
            if (p[0].equals(store) && matches((String) p[1], key)) return true;
        }
        return false;
    }

    static boolean isLocalKey(String store, String key) {
        String full = store + "/" + key;
        for (String[] k : LOCAL_KEYS) if (matches(k[0], full)) return true;
        return false;
    }

    static boolean matches(String pattern, String key) {
        return pattern.endsWith("*")
                ? key.startsWith(pattern.substring(0, pattern.length() - 1))
                : pattern.equals(key);
    }
}
