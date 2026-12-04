package com.ti.tasktimer;

/**
 * 聊天相关「复制什么／载回什么」的纯文本口径（v2.19.0，用户 2026-12-04 亲定）：
 *
 * - 点复制，剪贴板里只能是内容本身：消息正文就是落盘原文整条，编辑框里
 *   点复制就是编辑框现行文字整段——不带任务名、场次标题等任何前缀，
 *   不加引号、标题行或任何包装。（此前笔记编辑框的悬浮「复制」钮复制的
 *   是整份任务信息，用户点名只要框里的内容，本类就是那次修正的落点。）
 * - 点自己已发送的消息载回编辑框：载回的也是落盘原文整条，一字不增减，
 *   改完按发送作为新一条发出；原消息与历史都不动。
 *
 * 本类只做「原样」这一个决定并把它钉成可测的纯函数：任何一处复制/载回
 * 都必须过这里，将来谁想再往剪贴板里拼前缀，测试会先红。
 */
public final class ChatCopyText {

    private ChatCopyText() { }

    /** 消息复制：落盘原文整条，原样进剪贴板。 */
    public static String forMessage(String storedText) {
        return storedText == null ? "" : storedText;
    }

    /** 编辑框复制：框里现行文字整段，原样进剪贴板（不拼任务信息）。 */
    public static String forEditBox(String boxText) {
        return boxText == null ? "" : boxText;
    }

    /** 自己消息载回编辑框：落盘原文整条，原样进输入框。 */
    public static String loadBack(String storedText) {
        return storedText == null ? "" : storedText;
    }
}
