package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.json.JSONObject;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** issue #25：元数据合并规则（设计稿 3.5.5）与显示排序——墓碑胜、本地待传不被
 *  覆盖、SYNCED 云端查无此行标 MISSING、三级排序键跨设备稳定、超 9 张全保留。 */
public class ZhiPhotosMergeTest {

    private static JSONObject rec(String id, String state, long deletedAt, long updatedAt) throws Exception {
        JSONObject r = new JSONObject();
        r.put("id", id);
        r.put("state", state);
        r.put("deletedAt", deletedAt);
        r.put("updatedAt", updatedAt);
        return r;
    }

    @Test public void remoteOnlyBecomesRemote() throws Exception {
        JSONObject remote = rec("a", "", 0, 100);
        assertEquals(ZhiPhotos.M_ADD_REMOTE, ZhiPhotos.mergeDecision(null, remote, false));
    }

    @Test public void tombstoneWins() throws Exception {
        JSONObject local = rec("a", ZhiPhotos.ST_SYNCED, 0, 100);
        JSONObject remote = rec("a", "", 200, 200);
        assertEquals(ZhiPhotos.M_TOMBSTONE, ZhiPhotos.mergeDecision(local, remote, false));
    }

    @Test public void localPendingNeverOverridden() throws Exception {
        // 本地有待执行 op：哪怕云端是墓碑或更新的元数据，都以本地为准
        JSONObject local = rec("a", ZhiPhotos.ST_PENDING, 0, 100);
        JSONObject remoteTomb = rec("a", "", 200, 200);
        assertEquals(ZhiPhotos.M_KEEP, ZhiPhotos.mergeDecision(local, remoteTomb, true));
        JSONObject remoteNewer = rec("a", "", 0, 300);
        assertEquals(ZhiPhotos.M_KEEP, ZhiPhotos.mergeDecision(local, remoteNewer, true));
    }

    @Test public void syncedButGoneOnServerMarksMissing() throws Exception {
        JSONObject local = rec("a", ZhiPhotos.ST_SYNCED, 0, 100);
        assertEquals(ZhiPhotos.M_MARK_MISSING, ZhiPhotos.mergeDecision(local, null, false));
        // 本地未上云的不受影响（云端本来就没有它）
        JSONObject pending = rec("a", ZhiPhotos.ST_PENDING, 0, 100);
        assertEquals(ZhiPhotos.M_KEEP, ZhiPhotos.mergeDecision(pending, null, false));
        // REMOTE（本机没文件、云端来的）查无此行时不标 MISSING，走 KEEP 等下轮收敛
        JSONObject remoteState = rec("a", ZhiPhotos.ST_REMOTE, 0, 100);
        assertEquals(ZhiPhotos.M_KEEP, ZhiPhotos.mergeDecision(remoteState, null, false));
    }

    @Test public void newerRemoteMetaUpdatesOlderDoesNot() throws Exception {
        JSONObject local = rec("a", ZhiPhotos.ST_SYNCED, 0, 100);
        assertEquals(ZhiPhotos.M_UPDATE_META,
                ZhiPhotos.mergeDecision(local, rec("a", "", 0, 101), false));
        assertEquals(ZhiPhotos.M_KEEP,
                ZhiPhotos.mergeDecision(local, rec("a", "", 0, 100), false));
        assertEquals(ZhiPhotos.M_KEEP,
                ZhiPhotos.mergeDecision(local, rec("a", "", 0, 99), false));
    }

    @Test public void sortIsStableAcrossDevices() throws Exception {
        // 两台设备离线各加一张导致 sort 相同：createdAt 再 id 依次裁决，两端同序
        JSONObject a = new JSONObject();
        a.put("id", "bbb"); a.put("sort", 1); a.put("createdAt", 100L);
        JSONObject b = new JSONObject();
        b.put("id", "aaa"); b.put("sort", 1); b.put("createdAt", 100L);
        JSONObject c = new JSONObject();
        c.put("id", "ccc"); c.put("sort", 0); c.put("createdAt", 999L);
        JSONObject d = new JSONObject();
        d.put("id", "ddd"); d.put("sort", 1); d.put("createdAt", 50L);
        List<JSONObject> list = new ArrayList<>();
        list.add(a); list.add(b); list.add(c); list.add(d);
        list.sort(ZhiPhotos::comparePhotos);
        assertEquals("ccc", list.get(0).getString("id"));   // sort 最小
        assertEquals("ddd", list.get(1).getString("id"));   // sort 同、createdAt 早
        assertEquals("aaa", list.get(2).getString("id"));   // 全同 → id 序
        assertEquals("bbb", list.get(3).getString("id"));
    }

    @Test public void rowToRecNormalizesServerRow() throws Exception {
        JSONObject row = new JSONObject();
        row.put("id", "p1");
        row.put("owner_type", "person");
        row.put("owner_id", "o1");
        row.put("path", "u/p1.jpg");
        row.put("thumb_path", "u/p1_t.jpg");
        row.put("backend", "sb");
        row.put("sort", 2);
        row.put("created_at", "2026-12-14T05:00:00.000Z");
        row.put("updated_at", "2026-12-14T05:00:01.500Z");
        JSONObject r = ZhiPhotos.rowToRec(row);
        assertEquals("person", r.getString("ownerType"));
        assertEquals("u/p1_t.jpg", r.getString("thumbPath"));
        assertEquals(2, r.getInt("sort"));
        assertEquals(0L, r.getLong("deletedAt"));
        assertTrue(r.getLong("createdAt") > 0);
        assertTrue(r.getLong("updatedAt") > r.getLong("createdAt"));
        // 墓碑行：deleted_at 非空 → deletedAt>0（mergeDecision 据此判 M_TOMBSTONE）
        row.put("deleted_at", "2026-12-14T06:00:00.000Z");
        JSONObject dead = ZhiPhotos.rowToRec(row);
        assertTrue(dead.getLong("deletedAt") > 0);
    }

    @Test public void parseIsoHandlesPostgrestShapes() {
        long a = ZhiPhotos.parseIsoMs("2026-12-14T05:00:00.123456+00:00");
        long b = ZhiPhotos.parseIsoMs("2026-12-14T05:00:00.123Z");
        assertTrue(a > 0);
        assertEquals(a, b);
        assertEquals(0, ZhiPhotos.parseIsoMs(""));
        assertEquals(0, ZhiPhotos.parseIsoMs("garbage"));
    }
}
