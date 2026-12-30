package com.ti.tasktimer;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** 设置跟账号走的合并规则：用两台假手机和一份假云端跑。 */
public class SettingsMergeTest {

    /** 一台手机：本机值、上次同步记录、改动时间。 */
    private static final class Phone {
        JSONObject values = new JSONObject();
        JSONObject base = new JSONObject();
        JSONObject changed = new JSONObject();

        void set(String id, Object v, long at) throws Exception {
            if (v == null) values.remove(id);
            else values.put(id, v);
            changed.put(id, at);
        }

        /** 同步一次，返回有没有回写云端。 */
        boolean sync(Cloud cloud, long now) throws Exception {
            SettingsMerge.Plan p = SettingsMerge.plan(values, base, cloud.synced, changed,
                    id -> !id.startsWith("future_"), now);
            for (SettingsMerge.Change c : p.apply) {
                if (c.value == null) values.remove(c.id);
                else values.put(c.id, c.value);
                p.base.put(c.id, c.entry);
            }
            base = p.base;
            changed = new JSONObject();
            if (p.upload) cloud.synced = new JSONObject(p.cloud.toString());
            return p.upload;
        }
    }

    private static final class Cloud {
        JSONObject synced;
    }

    @Test public void newPhoneTakesAccountSettings() throws Exception {
        Cloud cloud = new Cloud();
        Phone a = new Phone();
        a.values.put("theme", "dark");
        a.values.put("repop", new JSONObject().put("sec", 60));
        assertTrue(a.sync(cloud, 1000));
        Phone b = new Phone();
        b.values.put("theme", "light"); // 装好后软件自己写的默认值，不算数
        assertFalse(b.sync(cloud, 2000));
        assertEquals("dark", b.values.getString("theme"));
        assertEquals(60, b.values.getJSONObject("repop").getInt("sec"));
    }

    @Test public void changeTravelsBothWaysAndSettles() throws Exception {
        Cloud cloud = new Cloud();
        Phone a = new Phone();
        Phone b = new Phone();
        a.values.put("guard", true);
        a.sync(cloud, 1000);
        b.sync(cloud, 1100);
        b.set("guard", false, 2000);
        assertTrue(b.sync(cloud, 2000));
        assertFalse(a.sync(cloud, 3000));
        assertFalse(a.values.getBoolean("guard"));
        // 之后两台怎么轮着同步都不再写云端
        for (int i = 0; i < 4; i++) {
            assertFalse(a.sync(cloud, 4000 + i));
            assertFalse(b.sync(cloud, 4100 + i));
        }
    }

    @Test public void laterChangeWinsEvenIfSyncedFirstByTheOther() throws Exception {
        Cloud cloud = new Cloud();
        Phone a = new Phone();
        Phone b = new Phone();
        a.values.put("lang", "auto");
        a.sync(cloud, 1000);
        b.sync(cloud, 1000);
        a.set("lang", "en", 2000);   // A 先改，但没网
        b.set("lang", "zh", 3000);   // B 后改
        b.sync(cloud, 3000);
        a.sync(cloud, 9000);
        assertEquals("zh", a.values.getString("lang"));
        assertEquals("zh", cloud.synced.getJSONObject("lang").getString("v"));
    }

    @Test public void slowClockChangeStillBeatsWhatItHasSeen() throws Exception {
        Cloud cloud = new Cloud();
        Phone a = new Phone();
        Phone b = new Phone();
        a.values.put("lang", "auto");
        a.changed.put("lang", 50_000);
        a.sync(cloud, 50_000);
        b.sync(cloud, 100);
        b.set("lang", "en", 200); // B 的钟慢
        b.sync(cloud, 200);
        a.sync(cloud, 60_000);
        assertEquals("en", a.values.getString("lang"));
    }

    @Test public void twoOldPhonesWithDifferentValuesConverge() throws Exception {
        Cloud cloud = new Cloud();
        Phone a = new Phone();
        Phone b = new Phone();
        a.values.put("quota", 1);
        b.values.put("quota", 3);
        a.sync(cloud, 1000);
        assertFalse(b.sync(cloud, 2000));
        assertEquals(1, b.values.getInt("quota"));
        assertFalse(a.sync(cloud, 3000));
    }

    @Test public void clearingASettingTravels() throws Exception {
        Cloud cloud = new Cloud();
        Phone a = new Phone();
        Phone b = new Phone();
        a.values.put("m_app", "allow");
        a.sync(cloud, 1000);
        b.sync(cloud, 1100);
        a.set("m_app", null, 2000);
        a.sync(cloud, 2000);
        b.sync(cloud, 3000);
        assertFalse(b.values.has("m_app"));
    }

    @Test public void cloudWipedByOldAppIsRefilled() throws Exception {
        Cloud cloud = new Cloud();
        Phone a = new Phone();
        a.values.put("theme", "dark");
        a.sync(cloud, 1000);
        cloud.synced = null; // 旧版 App 回写那一列时丢掉了 synced
        assertTrue(a.sync(cloud, 2000));
        assertEquals("dark", cloud.synced.getJSONObject("theme").getString("v"));
    }

    @Test public void unknownSettingsFromANewerAppStayUntouched() throws Exception {
        Cloud cloud = new Cloud();
        cloud.synced = new JSONObject().put("future_x", SettingsMerge.entry("1", 5));
        Phone a = new Phone();
        a.values.put("theme", "dark");
        a.sync(cloud, 1000);
        assertTrue(cloud.synced.has("future_x"));
        assertFalse(a.values.has("future_x"));
    }

    @Test public void refusedApplyDoesNotOverwriteTheAccount() throws Exception {
        Cloud cloud = new Cloud();
        cloud.synced = new JSONObject().put("guard", SettingsMerge.entry(true, 5000));
        JSONObject values = new JSONObject().put("guard", false);
        JSONObject base = new JSONObject();
        for (int i = 0; i < 3; i++) {
            SettingsMerge.Plan p = SettingsMerge.plan(values, base, cloud.synced, new JSONObject(),
                    id -> true, 9000 + i);
            assertEquals(1, p.apply.size()); // 落不了（比如模型没下好）：每次都再试
            assertFalse(p.upload);
            base = p.base; // 没落成就不记
            assertNull(base.opt("guard"));
        }
    }

    @Test public void numberAndKeyOrderDifferencesAreNotChanges() throws Exception {
        assertTrue(SettingsMerge.same(1, 1L));
        assertTrue(SettingsMerge.same(new JSONObject().put("a", 1).put("b", true),
                new JSONObject().put("b", true).put("a", 1)));
        assertFalse(SettingsMerge.same(null, false));
    }
}
