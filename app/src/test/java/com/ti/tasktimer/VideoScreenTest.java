package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.Test;

/** 视频区和评论区的分别：坐标取自用户截图（1080×2424，「评论 3」在左上）。 */
public class VideoScreenTest {

    private static boolean head(String t, int l, int top, int r) {
        return VideoScreen.commentHead(t, l, top, r, 1080, 2424);
    }

    @Test public void headerOfTheCommentPanel() {
        assertTrue(head("评论 3", 145, 660, 250));
        assertTrue(head("评论", 145, 660, 230));
        assertTrue(head("评论 1.2万", 145, 660, 300));
        assertTrue(head("全部评论(12)", 40, 300, 300));
        assertTrue(head("128条评论", 40, 300, 300));
        assertTrue(head("Comments 3", 145, 660, 330));
    }

    @Test public void iconsOnTheVideoAreNotTheHeader() {
        assertFalse("右侧一列图标", head("评论 3", 950, 1500, 1060));
        assertFalse("最底下一排图标", head("评论 3", 300, 2250, 420));
        assertFalse("标题里提到评论", head("评论区里有人问这个怎么做", 40, 900, 800));
        assertFalse(head("暂无评论", 400, 900, 600));
        assertFalse(head(null, 0, 0, 0));
    }

    @Test public void keyboard() {
        assertTrue(VideoScreen.keyboardOpen(900, 2424));
        assertFalse("收起后剩的一条", VideoScreen.keyboardOpen(120, 2424));
    }

    @Test public void whichWechatPagesReallyLeave() {
        assertTrue(VideoScreen.realExit("com.tencent.mm.ui.LauncherUI"));
        assertTrue(VideoScreen.realExit("com.tencent.mm.ui.chatting.ChattingUI"));
        assertTrue(VideoScreen.realExit("com.tencent.mm.plugin.fts.ui.FTSMainUI"));
        assertFalse(VideoScreen.realExit("com.tencent.mm.ui.SomeCommentUI"));
        assertFalse(VideoScreen.realExit(null));
    }

    @Test public void comingBackSoonIsTheSameSession() {
        assertTrue(VideoScreen.resumes(1_000, VideoScreen.AWAY_MS));
        assertFalse(VideoScreen.resumes(31_000, VideoScreen.AWAY_MS));
        assertTrue(VideoScreen.resumes(5 * 60_000, VideoScreen.SIDE_MS));
    }
}
