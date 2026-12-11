package com.ti.tasktimer;

import java.security.MessageDigest;
import java.util.List;

/**
 * 「一次只看一个」判断换没换视频（用户 2026-12-11 同意）：读当前视频的标题，立刻变成看不出原文的校验码，
 * 只和上一个比一不一样。原文不保存、不写记录、不上传、不打日志；只在内存里留校验码。纯 Java，可单测。
 */
final class VideoTitle {

    static final int MIN_LEN = 6;

    private VideoTitle() {}

    /** 从屏幕下半部的若干段文字里挑「像标题」的：够长、不是计数（1.2万、345、12:30），取最长的。没有返回 null。 */
    static String pick(List<String> candidates) {
        String best = null;
        for (String s : candidates) {
            if (s == null) continue;
            String t = s.trim();
            if (t.length() < MIN_LEN || looksLikeCount(t)) continue;
            if (best == null || t.length() > best.length()) best = t;
        }
        return best;
    }

    /** 数字、标点占一半以上：点赞数、评论数、时长这类会边看边变的，不能当标题。 */
    static boolean looksLikeCount(String t) {
        int n = 0;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (Character.isDigit(ch) || ch == '.' || ch == ':' || ch == '万' || ch == 'w' || ch == 'W'
                    || ch == '+' || ch == ',' || Character.isWhitespace(ch)) n++;
        }
        return n * 2 >= t.length();
    }

    /** 不可逆的短校验码（SHA-256 前 16 位十六进制）。 */
    static String hash(String title) {
        if (title == null) return null;
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(title.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(String.format("%02x", d[i]));
            return b.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
