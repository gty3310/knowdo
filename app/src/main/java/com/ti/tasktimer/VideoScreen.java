package com.ti.tasktimer;

import java.util.regex.Pattern;

/**
 * 「一次只看一个」分清眼前是视频区还是评论区，以及离开视频号算不算真走。纯 Java，可单测。
 *
 * 两个区长得不一样的地方（按用户 2026-12-31 的截图）：
 * - 评论区：面板左上有一行「评论 3」，下面是一条条评论；写评论时有输入框在打字、键盘弹着。
 * - 视频区：没有这行字；「评论」只会是右侧或最底下一排的小图标，不在左上。
 * 所以光有「评论」两个字不够，还要看位置。文字只当场比对，不保存、不记录、不上传。
 */
final class VideoScreen {

    /** 被别的应用打断（浮窗、弹窗、切出去看一眼）：这么久内回来接着算同一趟。 */
    static final long AWAY_MS = 30_000L;
    /** 在微信里去了视频号旁边的页（写评论、看主页）：这么久内回来接着算同一趟。 */
    static final long SIDE_MS = 10 * 60_000L;

    private static final Pattern COMMENT_HEAD = Pattern.compile(
            "(全部)?评论\\s*[(（·]?\\s*[0-9.]*\\s*[万wW]?\\+?\\s*[)）]?"
                    + "|[0-9.]+\\s*[万wW]?\\+?\\s*条评论"
                    + "|(?i:comments?\\s*\\(?\\s*[0-9.,]*\\s*[km]?\\s*\\)?|[0-9.,]+\\s*[km]?\\s*comments?)");

    private VideoScreen() {}

    /** 这段文字在这个位置，是不是评论区的标题行。 */
    static boolean commentHead(CharSequence text, int left, int top, int right, int screenW, int screenH) {
        if (text == null || screenW <= 0 || screenH <= 0) return false;
        String t = text.toString().trim();
        if (t.isEmpty() || t.length() > 20 || !COMMENT_HEAD.matcher(t).matches()) return false;
        return (left + right) / 2 < screenW * 0.55 && top > screenH * 0.03 && top < screenH * 0.7;
    }

    /** 键盘真的占着屏幕（有的输入法收起后还留一条很矮的窗口，不算）。 */
    static boolean keyboardOpen(int imeHeight, int screenH) {
        return screenH > 0 && imeHeight >= screenH * 0.15;
    }

    /** 微信里哪些页算真的离开了视频号：聊天列表、聊天、搜一搜、朋友圈。其余（写评论、主页等）先不算。 */
    static boolean realExit(String className) {
        if (className == null) return false;
        String c = className.toLowerCase();
        return c.contains("launcherui") || c.contains("chatting") || c.contains("conversation")
                || c.contains("fts") || c.contains("search") || c.contains(".sns.");
    }

    /** 离开又回来，接着算同一趟（不当成刚进来、不再问来意）。 */
    static boolean resumes(long gapMs, long limitMs) {
        return gapMs >= 0 && gapMs <= limitMs;
    }
}
