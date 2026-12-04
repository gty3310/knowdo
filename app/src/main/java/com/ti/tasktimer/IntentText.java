package com.ti.tasktimer;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
* 离线意图管线的文本归一工具（v2.21.0）：与桌面验证管线（第二/三轮评测
* 脚本）逐条同口径移植——标点剥除＋同音近形映射（fix2 的 CHAR_MAP）、
* 拼音归一、编辑距离、最长公共子串。纯逻辑，不依赖 Android 运行时
* （拼音表可注入，桌面 JVM 单测用同一份 assets/pinyin_table.txt）。
*
* 拼音表 assets/pinyin_table.txt 由桌面评测同源的 pypinyin 生成
* （U+4E00–U+9FA5 共 20892 字，无声调连写），与评测口径一致。
*/
public final class IntentText {
private IntentText() {}

// 同音近形子串修正（与 run_eval_r2.py 的 CHAR_MAP 逐字一致）
private static final String[][] CHAR_MAP = {
{"长征具", "长征剧"}, {"论雨", "论语"}, {"论玉", "论语"},
{"站装", "站桩"}, {"占装", "站桩"}, {"笔计", "笔记"},
{"加书", "家书"}, {"一工", "义工"}, {"微型", "微信"},
{"威信", "微信"}, {"录因", "录音"}, {"整里", "整理"},
{"大雪", "大学"}, {"取笑", "取消"}, {"订月", "订阅"},
{"丁月", "订阅"}, {"暂廷", "暂停"},
};

private static final String PUNCT = "《》「」『』（）()[]、，。！？；：·…—-\"'“”‘’ \t\n\r";

/** 归一：去标点空白＋同音近形替换（与评测 norm_text 一致）。 */
public static String norm(String s) {
if (s == null) return "";
StringBuilder b = new StringBuilder(s.length());
for (int i = 0; i < s.length(); i++) {
char ch = s.charAt(i);
if (PUNCT.indexOf(ch) < 0 &&!Character.isWhitespace(ch)) b.append(ch);
}
String out = b.toString();
for (String[] pair: CHAR_MAP) out = out.replace(pair[0], pair[1]);
return out;
}

// ---------------- 拼音 ----------------

private static volatile Map<Character, String> PINYIN;

/** Android 侧：从 assets 懒加载拼音表（后台线程调）。 */
public static void ensurePinyin(Context c) {
if (PINYIN!= null) return;
synchronized (IntentText.class) {
if (PINYIN!= null) return;
Map<Character, String> m = new HashMap<>(32768);
try {
BufferedReader r = new BufferedReader(new InputStreamReader(
c.getAssets().open("pinyin_table.txt"), StandardCharsets.UTF_8));
String line;
while ((line = r.readLine())!= null) {
if (line.length() >= 3 && line.charAt(1) == ' ') {
m.put(line.charAt(0), line.substring(2).trim());
}
}
r.close();
} catch (Exception ignored) {}
PINYIN = m;
}
}

/** 桌面单测注入：直接给一张表（格式同 assets 文件的逐行内容）。 */
public static void setPinyinTable(Map<Character, String> m) { PINYIN = m;}

public static boolean pinyinReady() { return PINYIN!= null &&!PINYIN.isEmpty();}

/** 无声调连写拼音；表中没有的字：ASCII 字母数字原样（小写），其余丢弃。 */
public static String pinyin(String s) {
if (s == null) return "";
Map<Character, String> m = PINYIN;
StringBuilder b = new StringBuilder(s.length() * 4);
for (int i = 0; i < s.length(); i++) {
char ch = s.charAt(i);
String py = m == null? null: m.get(ch);
if (py!= null) { b.append(py); continue;}
if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) b.append(ch);
else if (ch >= 'A' && ch <= 'Z') b.append((char) (ch - 'A' + 'a'));
}
return b.toString();
}

// ---------------- 距离与证据 ----------------

public static int editDist(String a, String b) {
if (a.equals(b)) return 0;
int la = a.length(), lb = b.length();
int[] prev = new int[lb + 1];
for (int j = 0; j <= lb; j++) prev[j] = j;
for (int i = 1; i <= la; i++) {
int[] cur = new int[lb + 1];
cur[0] = i;
for (int j = 1; j <= lb; j++) {
cur[j] = Math.min(Math.min(prev[j] + 1, cur[j - 1] + 1),
prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1)? 0: 1));
}
prev = cur;
}
return prev[lb];
}

/** 最长公共子串长度（与评测 lcs_sub_len 一致）。 */
public static int lcsSubLen(String a, String b) {
int best = 0;
int[][] dp = new int[a.length() + 1][b.length() + 1];
for (int i = 1; i <= a.length(); i++) {
for (int j = 1; j <= b.length(); j++) {
if (a.charAt(i - 1) == b.charAt(j - 1)) {
dp[i][j] = dp[i - 1][j - 1] + 1;
if (dp[i][j] > best) best = dp[i][j];
}
}
}
return best;
}

/**
* 兜底三的证据核查（与评测 has_evidence 一致）：归一名是原句归一形的
* 子串，或拼音子串命中，或任务名每个字都在原句里，或最长公共子串 ≥3。
*/
public static boolean hasEvidence(String sentence, String task) {
String ns = norm(sentence);
String nt = norm(task);
if (nt.isEmpty()) return false;
if (ns.contains(nt)) return true;
String pnt = pinyin(nt);
if (!pnt.isEmpty() && pinyin(ns).contains(pnt)) return true;
boolean all = true;
for (int i = 0; i < nt.length(); i++) {
if (ns.indexOf(nt.charAt(i)) < 0) { all = false; break;}
}
if (all) return true;
return lcsSubLen(nt, ns) >= 3;
}

/**
* 兜底四的强证据（严于兜底三，与评测 strong_evidence 一致）：只有
* 子串命中（原文或拼音）才算。
*/
public static boolean strongEvidence(String sentence, String task) {
String ns = norm(sentence);
String nt = norm(task);
if (nt.isEmpty()) return false;
if (ns.contains(nt)) return true;
String pnt = pinyin(nt);
return!pnt.isEmpty() && pinyin(ns).contains(pnt);
}
}
