package com.ti.tasktimer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class BrowserSiteTest {

    @Test
    public void readsTheHostFromAnAddress() {
        assertEquals("zhihu.com", BrowserSite.hostOf("https://www.Zhihu.com/question/1?a=b"));
        assertEquals("zhuanlan.zhihu.com", BrowserSite.hostOf("zhuanlan.zhihu.com:443/p"));
        assertEquals("example.com", BrowserSite.hostOf("example.com."));
        // @ 前面的是用户名，开的是后面那个
        assertEquals("other.net", BrowserSite.hostOf("http://zhihu.com@other.net/x"));
    }

    @Test
    public void searchWordsAndHintsAreNotSites() {
        assertEquals("", BrowserSite.hostOf("知乎 怎么用"));
        assertEquals("", BrowserSite.hostOf("Search or type URL"));
        assertEquals("", BrowserSite.hostOf("zhihu"));
        assertEquals("", BrowserSite.hostOf("chrome://newtab"));
        assertEquals("", BrowserSite.hostOf(""));
        assertEquals("", BrowserSite.hostOf(null));
    }

    @Test
    public void subdomainsCountButLookalikesDoNot() {
        Set<String> sites = Collections.singleton("zhihu.com");
        assertTrue(BrowserSite.covers(sites, "zhihu.com"));
        assertTrue(BrowserSite.covers(sites, "zhuanlan.zhihu.com"));
        assertFalse(BrowserSite.covers(sites, "notzhihu.com"));
        assertFalse(BrowserSite.covers(sites, "zhihu.com.other.net"));
        assertFalse(BrowserSite.covers(sites, ""));
    }

    @Test
    public void unknownBrowserIsNeverListed() {
        assertEquals(BrowserSite.State.OTHER,
                BrowserSite.state("com.other.browser", Collections.singleton("zhihu.com")));
    }

    @Test
    public void environmentNamesComeFromAllFourLists() {
        Map<String, Object> all = new HashMap<>();
        all.put("envapp_手机|com.x", true);
        all.put("envweb_网页|zhihu.com", true);
        all.put("envmac_电脑|com.apple.Notes", true);
        all.put("envmacweb_电脑网页|github.com", true);
        all.put("envmacweb_电脑|github.com", true);
        all.put("envuse_只有说明", "x");
        all.put("macapp_com.apple.Notes", "备忘录");
        assertEquals(4, WorkEnv.namesIn(all).size());
        assertEquals(1, WorkEnv.countsIn(all, "电脑")[0]);
        assertEquals(1, WorkEnv.countsIn(all, "电脑")[1]);
        assertEquals("备忘录", WorkEnv.macAppsIn(all).get("com.apple.Notes"));
        // 手机上放行只看手机那两类
        assertEquals(Collections.singleton("手机"), WorkEnv.appsIn(all).keySet());
    }

    @Test
    public void newListsFollowTheAccount() {
        for (String key : new String[]{"envweb_a|zhihu.com", "envmac_a|com.x", "envmacweb_a|x.com", "macapp_com.x"}) {
            assertTrue(key, SettingsSync.known("screenguard/" + key));
        }
    }
}
