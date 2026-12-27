package com.ti.tasktimer.engine.block;

import static org.junit.Assert.*;

import org.junit.Test;

/** 建表语句要能在新装和升级两条路径上重复执行：全部 IF NOT EXISTS，不碰 events。 */
public class BlockSchemaTest {

    @Test public void idempotentAndAdditiveOnly() {
        for (String sql : BlockSchema.V2) {
            assertTrue(sql, sql.startsWith("CREATE TABLE IF NOT EXISTS ") || sql.startsWith("CREATE INDEX IF NOT EXISTS "));
            assertFalse(sql, sql.toUpperCase().contains("DROP"));
            assertFalse(sql, sql.toUpperCase().contains("ALTER"));
            assertFalse(sql, sql.contains("events"));
        }
    }

    @Test public void everyTableIsCreated() {
        for (String t : BlockSchema.TABLES) {
            boolean found = false;
            for (String sql : BlockSchema.V2) {
                if (sql.startsWith("CREATE TABLE IF NOT EXISTS " + t + " (")) found = true;
            }
            assertTrue(t, found);
        }
    }
}
