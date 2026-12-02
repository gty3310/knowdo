package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 出卡失败原文留存（v2.17.1）：聊天回复带了提案围栏却没收成卡时，把失败证据
 * 存到 App 本地文件 prop_failures.log（逐条 JSON 行，只留最近 50 条）。
 * 此前失败原文在解析层被直接丢弃、事后无从定类；留存只为日后定位根因。
 *
 * 只存本地 files 目录：绝不上云、绝不进同步（里面是聊天原文）。
 * 失败分三类（classify 纯函数，可单测）：
 * - UNCLOSED：围栏出现但没闭合
 * - JSON_INVALID：围栏闭合，但 JSON 原文＋安全修复后仍解不开
 * - NORMALIZE_NULL：JSON 解开了，但规范化校验没过、提案被丢
 */
public final class PropFailLog {

    public static final String UNCLOSED = "UNCLOSED";
    public static final String JSON_INVALID = "JSON_INVALID";
    public static final String NORMALIZE_NULL = "NORMALIZE_NULL";

    static final int MAX_ENTRIES = 50;
    static final int MAX_REPLY_CHARS = 8000;
    private static final String FILE_NAME = "prop_failures.log";

    private PropFailLog() { }

    /**
     * 纯分类：输入围栏定位与两次解析的结果，输出失败类；
     * 没出围栏、或提案已成功收下时返回 null（不留存）。
     * fenceClosed/jsonParsed 只在围栏出现时有意义，normalized＝最终收成提案。
     */
    public static String classify(boolean fenceFound, boolean fenceClosed,
                                  boolean jsonParsed, boolean normalized) {
        if (!fenceFound || normalized) return null;
        if (!fenceClosed) return UNCLOSED;
        if (!jsonParsed) return JSON_INVALID;
        return NORMALIZE_NULL;
    }

    /** 纯滚动裁剪：只留最近 max 条，旧的先删。 */
    static List<String> trimToRecent(List<String> lines, int max) {
        if (lines.size() <= max) return lines;
        return new ArrayList<>(lines.subList(lines.size() - max, lines.size()));
    }

    /**
     * 留存一条失败证据（JSON 行追加，超 50 条滚动删旧）。
     * model 拿不到时不写 model 字段、改写 modelNote 说明；reply 过长截到
     * MAX_REPLY_CHARS 并标 truncated。留存失败绝不能影响聊天主流程，全程吞异常。
     */
    public static void record(Context c, String failClass, String kind, String sessionKey,
                              String taskId, String model, String reply) {
        try {
            long now = System.currentTimeMillis();
            JSONObject o = new JSONObject();
            o.put("ts", now);
            o.put("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    .format(new Date(now)));
            o.put("failClass", failClass);
            o.put("kind", kind == null ? "" : kind);
            o.put("session", sessionKey == null ? JSONObject.NULL : sessionKey);
            o.put("taskId", taskId == null ? JSONObject.NULL : taskId);
            if (model != null && !model.isEmpty()) {
                o.put("model", model);
            } else {
                o.put("modelNote", "本轮未拿到模型 id");
            }
            String r = reply == null ? "" : reply;
            boolean truncated = r.length() > MAX_REPLY_CHARS;
            o.put("truncated", truncated);
            o.put("reply", truncated ? r.substring(0, MAX_REPLY_CHARS) : r);
            appendLine(c, o.toString());
        } catch (Exception ignored) { }
    }

    /** 读旧行＋新行 → 裁到最近 MAX_ENTRIES 条 → 整文件写回（条数少，整写最稳）。 */
    private static void appendLine(Context c, String line) throws Exception {
        File f = new File(c.getFilesDir(), FILE_NAME);
        List<String> lines = new ArrayList<>();
        if (f.exists()) {
            BufferedReader br = new BufferedReader(new InputStreamReader(
                    new FileInputStream(f), StandardCharsets.UTF_8));
            try {
                String l;
                while ((l = br.readLine()) != null) {
                    if (!l.trim().isEmpty()) lines.add(l);
                }
            } finally {
                br.close();
            }
        }
        lines.add(line);
        lines = trimToRecent(lines, MAX_ENTRIES);
        OutputStreamWriter w = new OutputStreamWriter(
                new FileOutputStream(f, false), StandardCharsets.UTF_8);
        try {
            for (String l : lines) {
                w.write(l);
                w.write('\n');
            }
        } finally {
            w.close();
        }
    }
}
