package com.ti.tasktimer.engine.block;

/**
 * 心法积木在本机库里的表（设计 XINFA-BLOCKS 5.1），建在 Ledger 的 xinfa_engine.db 里（库版本 2）。
 * 全部用 IF NOT EXISTS：新装（onCreate）和升级（onUpgrade）走同一份语句，重复执行也不出错，
 * 退回旧版再升回来也安全。只加表，不动 events。
 *
 * 第 1 步只建表，还没有代码读写它们（第 2 步起由 SpecStore / RunStore / VarStore / NoteStore 读写）。
 * runs.ctx 可能含用户写的理由，跑完即删；账本里只记过没过关和字数。纯 Java。
 */
public final class BlockSchema {

    private BlockSchema() {}

    /** 加进库版本 2 的语句，按顺序执行。 */
    public static final String[] V2 = {
            // 当前每条心法一行
            "CREATE TABLE IF NOT EXISTS specs ("
                    + "xinfa TEXT PRIMARY KEY,"
                    + "json TEXT NOT NULL,"
                    + "rev INTEGER NOT NULL DEFAULT 0,"
                    + "updated_at INTEGER NOT NULL,"
                    + "deleted INTEGER NOT NULL DEFAULT 0,"
                    + "synced INTEGER NOT NULL DEFAULT 0)",
            // 改动历史，每条心法留最近 20 版，用来一键退回
            "CREATE TABLE IF NOT EXISTS spec_revs ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "xinfa TEXT NOT NULL,"
                    + "rev INTEGER NOT NULL,"
                    + "json TEXT NOT NULL,"
                    + "saved_at INTEGER NOT NULL,"
                    + "why TEXT)",
            "CREATE INDEX IF NOT EXISTS idx_spec_revs_xinfa ON spec_revs(xinfa, rev)",
            // 没跑完的运行；同一条心法同时只有一次运行
            "CREATE TABLE IF NOT EXISTS runs ("
                    + "run TEXT PRIMARY KEY,"
                    + "xinfa TEXT NOT NULL UNIQUE,"
                    + "rev INTEGER NOT NULL,"
                    + "step TEXT,"
                    + "ctx TEXT,"
                    + "wait_for TEXT,"
                    + "wait_until INTEGER,"
                    + "started_at INTEGER NOT NULL)",
            // 心法自己的数字（当前值）和每天的值
            "CREATE TABLE IF NOT EXISTS vars ("
                    + "xinfa TEXT NOT NULL,"
                    + "name TEXT NOT NULL,"
                    + "value REAL NOT NULL,"
                    + "updated_at INTEGER NOT NULL,"
                    + "PRIMARY KEY (xinfa, name))",
            "CREATE TABLE IF NOT EXISTS var_history ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "xinfa TEXT NOT NULL,"
                    + "name TEXT NOT NULL,"
                    + "day TEXT NOT NULL,"
                    + "value REAL NOT NULL,"
                    + "ts INTEGER NOT NULL)",
            "CREATE INDEX IF NOT EXISTS idx_var_history ON var_history(xinfa, name, day)",
            // 心法笔记；外来内容写进来要带来源
            "CREATE TABLE IF NOT EXISTS notes ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "xinfa TEXT NOT NULL,"
                    + "ts INTEGER NOT NULL,"
                    + "day TEXT NOT NULL,"
                    + "text TEXT NOT NULL,"
                    + "source TEXT)",
            "CREATE INDEX IF NOT EXISTS idx_notes_xinfa ON notes(xinfa, ts)",
    };

    /**
     * 库版本 3（4a，XINFA-BLOCKS 11.15）：spec_live 存每条心法最后一次生效的那版，改动过门拿它比。
     * 不从 spec_revs 找：那里只留 20 版，改几次草稿就挤掉了。
     * specs 另加 deleted_at 列（删除后留 30 天能恢复），由 Ledger 先查有没有再加（退回旧版再升回来时已经有了）。
     */
    public static final String[] V3 = {
            "CREATE TABLE IF NOT EXISTS spec_live ("
                    + "xinfa TEXT PRIMARY KEY,"
                    + "json TEXT NOT NULL,"
                    + "saved_at INTEGER NOT NULL)",
    };

    /** 第 3 版加到 specs 上的列。 */
    public static final String V3_SPECS_DELETED_AT = "ALTER TABLE specs ADD COLUMN deleted_at INTEGER";

    /** 第 2 版新加的表名，给诊断和测试核对用。 */
    public static final String[] TABLES = {"specs", "spec_revs", "runs", "vars", "var_history", "notes"};

    /**
     * 库版本 4（4g，XINFA-BLOCKS 11.17）：云端同步要的列和表。
     * specs 加 edited_at（用户按保存的时刻，两边都改了谁赢）、seeded（软件自己种的、用户没改过，不推）、
     * cloud_at（上次见到的云端 updated_at，推的时候带着当条件）。列由 Ledger 先查有没有再加。
     * spec_pending：锁着时云端来的新版先存这里，解开后再换上。
     */
    public static final String[][] V4_SPECS_COLUMNS = {
            {"edited_at", "ALTER TABLE specs ADD COLUMN edited_at INTEGER NOT NULL DEFAULT 0"},
            {"seeded", "ALTER TABLE specs ADD COLUMN seeded INTEGER NOT NULL DEFAULT 0"},
            {"cloud_at", "ALTER TABLE specs ADD COLUMN cloud_at TEXT"},
    };

    public static final String[] V4 = {
            "CREATE TABLE IF NOT EXISTS spec_pending ("
                    + "xinfa TEXT PRIMARY KEY,"
                    + "json TEXT NOT NULL,"
                    + "rev INTEGER NOT NULL,"
                    + "edited_at INTEGER NOT NULL,"
                    + "cloud_at TEXT,"
                    + "deleted INTEGER NOT NULL DEFAULT 0)",
    };
}
