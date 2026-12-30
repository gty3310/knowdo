package com.ti.tasktimer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** 两台手机同时改：只合改过的部分，打卡不互相盖，丢了本机数据不删云端。 */
public class Merge3Test {

    private static JSONObject json(String s) throws Exception {
        return new JSONObject(s.replace('\'', '"'));
    }

    private static JSONObject union(JSONObject l, JSONObject r) {
        return WeeklyData.merge(l, r);
    }

    private static JSONObject habits(JSONObject base, JSONObject local, JSONObject remote) {
        return DocMerge.merge(base, local, remote, Merge3Test::union, DocMerge.habitCounter(local, remote));
    }

    private static final String BASE = "{'habits':[{'id':'r','type':'read','name':'读','reminder':'08:00'},"
            + "{'id':'y','type':'min','name':'走路','reminder':null}],'logs':{'d1':{'r':1}},'diary':{}}";

    @Test public void differentFieldsOfTheSameHabitBothStay() throws Exception {
        JSONObject l = json(BASE);
        l.getJSONArray("habits").getJSONObject(0).put("name", "晨读");
        JSONObject r = json(BASE);
        r.getJSONArray("habits").getJSONObject(0).put("reminder", "07:00");
        JSONObject h = habits(json(BASE), l, r).getJSONArray("habits").getJSONObject(0);
        assertEquals("晨读", h.getString("name"));
        assertEquals("07:00", h.getString("reminder"));
    }

    @Test public void readingPassesFromBothPhonesAddUp() throws Exception {
        JSONObject l = json(BASE);
        l.getJSONObject("logs").getJSONObject("d1").put("r", 2);
        JSONObject r = json(BASE);
        r.getJSONObject("logs").getJSONObject("d1").put("r", 2);
        assertEquals(3, habits(json(BASE), l, r).getJSONObject("logs").getJSONObject("d1").getInt("r"));
    }

    @Test public void firstPassesOfANewDayAddUp() throws Exception {
        JSONObject l = json(BASE);
        l.getJSONObject("logs").put("d2", new JSONObject().put("r", 1));
        JSONObject r = json(BASE);
        r.getJSONObject("logs").put("d2", new JSONObject().put("r", 1));
        assertEquals(2, habits(json(BASE), l, r).getJSONObject("logs").getJSONObject("d2").getInt("r"));
    }

    @Test public void yesNoCheckInsAreNotSummed() throws Exception {
        JSONObject l = json(BASE);
        l.getJSONObject("logs").getJSONObject("d1").put("y", 1);
        JSONObject r = json(BASE);
        r.getJSONObject("logs").getJSONObject("d1").put("y", 1);
        assertEquals(1, habits(json(BASE), l, r).getJSONObject("logs").getJSONObject("d1").getInt("y"));
    }

    @Test public void retryAfterAFailedWriteDoesNotCountTwice() throws Exception {
        // 合好了（base＝云端那版、本机＝合并结果），写云端失败；云端没变，再合一次还是同一个数
        JSONObject remote = json(BASE);
        JSONObject local = json(BASE);
        local.getJSONObject("logs").getJSONObject("d1").put("r", 3);
        JSONObject again = habits(json(BASE), local, remote);
        assertEquals(3, again.getJSONObject("logs").getJSONObject("d1").getInt("r"));
    }

    @Test public void deletingAHabitTravelsAndDoesNotComeBack() throws Exception {
        JSONObject r = json(BASE);
        JSONArray left = new JSONArray().put(r.getJSONArray("habits").getJSONObject(1));
        JSONObject l = json(BASE).put("habits", left);
        assertEquals(1, habits(json(BASE), l, r).getJSONArray("habits").length());
        // 另一台没动过：跟着删
        assertEquals(1, habits(json(BASE), json(BASE), l).getJSONArray("habits").length());
    }

    @Test public void editBeatsDelete() throws Exception {
        JSONObject l = json(BASE);
        l.put("habits", new JSONArray().put(l.getJSONArray("habits").getJSONObject(1)));
        JSONObject r = json(BASE);
        r.getJSONArray("habits").getJSONObject(0).put("name", "改过");
        assertEquals(2, habits(json(BASE), l, r).getJSONArray("habits").length());
    }

    @Test public void aBlankLocalCopyNeverWipesTheCloud() throws Exception {
        JSONObject blank = json("{'habits':[],'logs':{},'diary':{},'morning':{'enabled':false}}");
        JSONObject out = habits(json(BASE), blank, json(BASE));
        assertFalse(out.getJSONObject("logs").length() == 0);
    }

    @Test public void stalePageSaveKeepsWhatSyncBroughtIn() throws Exception {
        JSONObject page = json(BASE);
        DocMerge.remember(page);
        JSONObject disk = json(BASE);
        disk.getJSONObject("logs").put("d9", new JSONObject().put("y", 1)); // 同步带进来的
        page.getJSONObject("logs").put("d2", new JSONObject().put("y", 1)); // 页面上新记的
        DocMerge.rebase(page, disk, null);
        assertTrue(page.getJSONObject("logs").has("d9"));
        assertTrue(page.getJSONObject("logs").has("d2"));
    }

    @Test public void taskRenameAndRetimeBothStay() throws Exception {
        JSONObject base = json("{'id':'t','title':'a','durationMinutes':25,'doneDates':['d1'],'updatedAtMs':1}");
        JSONObject l = json("{'id':'t','title':'改名','durationMinutes':25,'doneDates':['d1','d2'],'updatedAtMs':5}");
        JSONObject r = json("{'id':'t','title':'a','durationMinutes':40,'doneDates':['d1','d3'],'updatedAtMs':9}");
        JSONObject out = TaskMerge.fields(base, l, r);
        assertEquals("改名", out.getString("title"));
        assertEquals(40, out.getInt("durationMinutes"));
        assertEquals(3, out.getJSONArray("doneDates").length());
        assertEquals(10, out.getLong("updatedAtMs"));
    }

    @Test public void oneSidedTaskChangeIsLeftToTheOldRule() throws Exception {
        JSONObject base = json("{'id':'t','title':'a','updatedAtMs':1}");
        JSONObject l = json("{'id':'t','title':'a','updatedAtMs':7}");
        JSONObject r = json("{'id':'t','title':'b','updatedAtMs':9}");
        assertNull(TaskMerge.fields(base, l, r));
    }

    @Test public void appListHandEditsFromBothPhonesStay() throws Exception {
        JSONObject l = json("{'t':{'at':10,'manual':true,'manualPkgs':['a'],"
                + "'apps':{'a':{'tier':'white','at':10},'b':{'tier':'grey'}}}}");
        JSONObject r = json("{'t':{'at':20,'manual':true,'manualPkgs':['b'],"
                + "'apps':{'a':{'tier':'grey'},'b':{'tier':'white','at':20}}}}");
        JSONObject apps = AppListsMerge.merge(l, r).getJSONObject("t").getJSONObject("apps");
        assertEquals("white", apps.getJSONObject("a").getString("tier"));
        assertEquals("white", apps.getJSONObject("b").getString("tier"));
    }

    @Test public void appListKeepsAppsThisPhoneDoesNotHaveAndSkipsDeletedTasks() throws Exception {
        JSONObject all = AppListsMerge.merge(new JSONObject(),
                json("{'t':{'at':1,'apps':{'not.installed':{'tier':'white'}}},'gone':{'at':2,'apps':{}}}"));
        JSONObject cloud = AppListsMerge.forCloud(all, java.util.Collections.singleton("gone"));
        assertTrue(cloud.getJSONObject("t").getJSONObject("apps").has("not.installed"));
        assertFalse(cloud.has("gone"));
    }

    @Test public void wholeValueSettingsMergeFieldByField() throws Exception {
        JSONObject was = json("{'days':{}}");
        JSONObject base = new JSONObject().put("day_avail", SettingsMerge.entry(was, 100));
        JSONObject remote = new JSONObject().put("day_avail",
                SettingsMerge.entry(json("{'days':{'mon':1}}"), 200));
        JSONObject current = new JSONObject().put("day_avail", json("{'days':{'tue':2}}"));
        SettingsMerge.Plan p = SettingsMerge.plan(current, base, remote, new JSONObject(), id -> true, 300);
        JSONObject days = p.cloud.getJSONObject("day_avail").getJSONObject("v").getJSONObject("days");
        assertTrue(days.has("mon") && days.has("tue"));
        assertTrue(p.upload);
    }
}
