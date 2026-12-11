package com.ti.tasktimer;

import static org.junit.Assert.*;

import java.util.Arrays;

import org.junit.Test;

public class VideoTitleTest {
    @Test public void picksLongestNonCount() {
        assertEquals("今天带大家走一遍杭州老街的早点铺",
                VideoTitle.pick(Arrays.asList("1.2万", "345", "关注", "今天带大家走一遍杭州老街的早点铺", "12:30", "分享给朋友")));
    }

    @Test public void countsAreNotTitles() {
        assertTrue(VideoTitle.looksLikeCount("1.2万"));
        assertTrue(VideoTitle.looksLikeCount("10,345"));
        assertTrue(VideoTitle.looksLikeCount("03:21"));
        assertFalse(VideoTitle.looksLikeCount("第3集 老街早点"));
        assertNull(VideoTitle.pick(Arrays.asList("赞", "1.2万", "评论")));
    }

    @Test public void hashIsStableAndHidesText() {
        String a = VideoTitle.hash("今天带大家走一遍杭州老街的早点铺");
        assertEquals(a, VideoTitle.hash("今天带大家走一遍杭州老街的早点铺"));
        assertNotEquals(a, VideoTitle.hash("另一个视频的标题文字"));
        assertEquals(16, a.length());
        assertFalse(a.contains("杭州"));
        assertNull(VideoTitle.hash(null));
    }
}
