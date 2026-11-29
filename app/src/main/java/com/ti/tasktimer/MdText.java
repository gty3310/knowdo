package com.ti.tasktimer;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.QuoteSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 聊天消息的 Markdown 渲染（本版新增）：AI 回复落盘的仍是原文，这里只做
 * 显示层转换——把 Markdown 文本解析成「纯文本＋样式区间」模型，再套到
 * Spannable 上。解析层（parse）是纯 Java、无 Android 依赖，可在 JVM 单测；
 * 渲染层（render）只负责把区间翻译成 span，颜色取 Ui 口径（代码块底色
 * muted、链接 link 色、引文 sub 色），与气泡样式保持一套。
 *
 * 覆盖语法：标题 #～######、粗体 ** / __、斜体 * / _、删除线 ~~、
 * 行内代码 `、代码块 ``` / ~~~、无序/有序列表（含两空格一级缩进）、
 * 引文 >、分隔线 --- / *** / ___、链接 [文字](url) 与图片 ![alt](url)
 * （按链接呈现）、自动链接 &lt;http://…&gt;、表格（按列宽对齐的等宽文本行，
 * 表头加粗；单元格内只取可见文本、不做行内样式，保对齐）。
 *
 * 容错口径：解析永不抛异常——标记没闭合（流式半截、模型写坏）就按字面
 * 文本显示；render 整体再兜一层 try/catch，失败退回原文纯文本。
 */
public final class MdText {

    private MdText() { }

    // ---------------- 解析模型（纯 Java） ----------------

    static final int S_BOLD = 1;
    static final int S_ITALIC = 2;
    static final int S_STRIKE = 3;
    static final int S_CODE = 4;    // 行内代码与代码块共用：等宽＋底色
    static final int S_MONO = 5;    // 整块等宽（表格）
    static final int S_LINK = 6;    // arg = url
    static final int S_HEADING = 7; // level = 1..6
    static final int S_QUOTE = 8;
    static final int S_SUB = 9;     // 次级色（分隔线）

    static final class Span {
        final int start, end, type;
        final String arg;
        final int level;
        Span(int start, int end, int type, String arg, int level) {
            this.start = start; this.end = end; this.type = type;
            this.arg = arg; this.level = level;
        }
    }

    static final class Parsed {
        final String text;
        final List<Span> spans;
        Parsed(String text, List<Span> spans) { this.text = text; this.spans = spans; }
    }

    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.*)$");
    private static final Pattern LIST_ITEM =
            Pattern.compile("^(\\s*)([-*+]|\\d{1,9}[.)])\\s+(.*)$");

    /** 解析入口：任何异常都退回「原文＋无样式」，保证显示层永不崩。 */
    static Parsed parse(String md) {
        try {
            return parseInner(md == null ? "" : md);
        } catch (Exception e) {
            return new Parsed(md == null ? "" : md, new ArrayList<Span>());
        }
    }

    private static Parsed parseInner(String md) {
        StringBuilder out = new StringBuilder();
        List<Span> spans = new ArrayList<>();
        String[] lines = md.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        boolean firstBlock = true;
        boolean pendingBlank = false;
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.isEmpty()) { pendingBlank = true; i++; continue; }

            // ---- 代码块 ----
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                char fence = trimmed.charAt(0);
                List<String> body = new ArrayList<>();
                i++;
                while (i < lines.length) {
                    String t = lines[i].trim();
                    if (t.length() >= 3 && t.charAt(0) == fence
                            && t.charAt(1) == fence && t.charAt(2) == fence) { i++; break; }
                    body.add(lines[i]);
                    i++;
                }
                blockSep(out, firstBlock, pendingBlank);
                int start = out.length();
                for (int k = 0; k < body.size(); k++) {
                    if (k > 0) out.append('\n');
                    out.append(body.get(k));
                }
                if (out.length() > start) spans.add(new Span(start, out.length(), S_CODE, null, 0));
                firstBlock = false; pendingBlank = false;
                continue;
            }

            // ---- 表格：本行含 | 且下一行是分隔行 ----
            if (line.contains("|") && i + 1 < lines.length && isSepRow(lines[i + 1])) {
                List<String> header = splitRow(line);
                List<String> sep = splitRow(lines[i + 1]);
                if (header.size() >= 2 && header.size() == sep.size()) {
                    List<List<String>> rows = new ArrayList<>();
                    int j = i + 2;
                    while (j < lines.length && !lines[j].trim().isEmpty()
                            && lines[j].contains("|")) {
                        List<String> r = splitRow(lines[j]);
                        while (r.size() < header.size()) r.add("");
                        rows.add(r.subList(0, header.size()));
                        j++;
                    }
                    blockSep(out, firstBlock, pendingBlank);
                    appendTable(out, spans, header, sep, rows);
                    i = j;
                    firstBlock = false; pendingBlank = false;
                    continue;
                }
            }

            // ---- 标题 ----
            Matcher hm = HEADING.matcher(trimmed);
            if (hm.matches()) {
                blockSep(out, firstBlock, pendingBlank);
                int start = out.length();
                String content = hm.group(2).replaceAll("\\s+#+\\s*$", "");
                inline(out, spans, content, false, false, false);
                spans.add(new Span(start, out.length(), S_HEADING, null, hm.group(1).length()));
                i++;
                firstBlock = false; pendingBlank = false;
                continue;
            }

            // ---- 分隔线 ----
            if (isHr(trimmed)) {
                blockSep(out, firstBlock, pendingBlank);
                int start = out.length();
                out.append("──────────────────");
                spans.add(new Span(start, out.length(), S_SUB, null, 0));
                i++;
                firstBlock = false; pendingBlank = false;
                continue;
            }

            // ---- 引文 ----
            if (trimmed.startsWith(">")) {
                blockSep(out, firstBlock, pendingBlank);
                int start = out.length();
                boolean firstLine = true;
                while (i < lines.length && lines[i].trim().startsWith(">")) {
                    String c = lines[i].trim().substring(1);
                    if (c.startsWith(" ")) c = c.substring(1);
                    if (!firstLine) out.append('\n');
                    inline(out, spans, c, false, false, false);
                    firstLine = false;
                    i++;
                }
                spans.add(new Span(start, out.length(), S_QUOTE, null, 0));
                firstBlock = false; pendingBlank = false;
                continue;
            }

            // ---- 列表 ----
            if (LIST_ITEM.matcher(line).matches()) {
                blockSep(out, firstBlock, pendingBlank);
                boolean firstItem = true;
                while (i < lines.length) {
                    Matcher lm = LIST_ITEM.matcher(lines[i]);
                    if (lm.matches()) {
                        if (!firstItem) out.append('\n');
                        int level = Math.min(3, lm.group(1).length() / 2);
                        for (int k = 0; k < level; k++) out.append("  ");
                        String marker = lm.group(2);
                        if (marker.equals("-") || marker.equals("*") || marker.equals("+")) {
                            out.append("· ");
                        } else {
                            out.append(marker.replace(')', '.')).append(' ');
                        }
                        inline(out, spans, lm.group(3), false, false, false);
                        firstItem = false;
                        i++;
                    } else if (!lines[i].trim().isEmpty()
                            && (lines[i].startsWith("  ") || lines[i].startsWith("\t"))
                            && !startsBlock(lines, i)) {
                        // 列表项的续行：跟随上一项缩进
                        out.append('\n').append("  ");
                        inline(out, spans, lines[i].trim(), false, false, false);
                        i++;
                    } else {
                        break;
                    }
                }
                firstBlock = false; pendingBlank = false;
                continue;
            }

            // ---- 普通段落：连到空行或下一块为止 ----
            blockSep(out, firstBlock, pendingBlank);
            boolean firstLine = true;
            while (i < lines.length && !lines[i].trim().isEmpty()) {
                if (!firstLine && startsBlock(lines, i)) break;
                if (!firstLine) out.append('\n');
                inline(out, spans, lines[i], false, false, false);
                firstLine = false;
                i++;
            }
            firstBlock = false; pendingBlank = false;
        }
        return new Parsed(out.toString(), spans);
    }

    /** 块间分隔：块之间一行，源文有空行时再多空一行（与纯文本时的观感一致）。 */
    private static void blockSep(StringBuilder out, boolean firstBlock, boolean pendingBlank) {
        if (firstBlock) return;
        out.append('\n');
        if (pendingBlank) out.append('\n');
    }

    /** 这一行是否开启一个新块（段落/列表续行判定用）。 */
    private static boolean startsBlock(String[] lines, int i) {
        String line = lines[i];
        String t = line.trim();
        if (t.startsWith("```") || t.startsWith("~~~")) return true;
        if (HEADING.matcher(t).matches()) return true;
        if (isHr(t)) return true;
        if (t.startsWith(">")) return true;
        if (LIST_ITEM.matcher(line).matches()) return true;
        if (line.contains("|") && i + 1 < lines.length && isSepRow(lines[i + 1])
                && splitRow(line).size() == splitRow(lines[i + 1]).size()
                && splitRow(line).size() >= 2) return true;
        return false;
    }

    private static boolean isHr(String t) {
        if (t.length() < 3) return false;
        char c = t.charAt(0);
        if (c != '-' && c != '*' && c != '_') return false;
        int count = 0;
        for (int k = 0; k < t.length(); k++) {
            char ch = t.charAt(k);
            if (ch == c) count++;
            else if (ch != ' ' && ch != '\t') return false;
        }
        return count >= 3;
    }

    // ---------------- 表格 ----------------

    private static List<String> splitRow(String line) {
        String t = line.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|") && t.length() > 1) t = t.substring(0, t.length() - 1);
        String[] parts = t.split("\\|", -1);
        List<String> cells = new ArrayList<>();
        for (String p : parts) cells.add(p.trim());
        return cells;
    }

    private static boolean isSepRow(String line) {
        if (!line.contains("-") || !line.contains("|")) return false;
        List<String> cells = splitRow(line);
        if (cells.isEmpty()) return false;
        for (String c : cells) {
            if (!c.matches(":?-{1,}:?")) return false;
        }
        return true;
    }

    /** 0=左 1=右 2=中 */
    private static int alignOf(String sepCell) {
        boolean l = sepCell.startsWith(":"), r = sepCell.endsWith(":");
        if (l && r) return 2;
        if (r) return 1;
        return 0;
    }

    private static void appendTable(StringBuilder out, List<Span> spans,
                                    List<String> header, List<String> sep,
                                    List<List<String>> rows) {
        int cols = header.size();
        // 单元格只取可见文本（剥行内标记），宽度按可见文本算，保对齐
        List<String> hVis = new ArrayList<>();
        for (String c : header) hVis.add(visibleText(c));
        List<List<String>> rVis = new ArrayList<>();
        for (List<String> r : rows) {
            List<String> rv = new ArrayList<>();
            for (String c : r) rv.add(visibleText(c));
            rVis.add(rv);
        }
        int[] w = new int[cols];
        for (int c = 0; c < cols; c++) {
            w[c] = displayWidth(hVis.get(c));
            for (List<String> r : rVis) w[c] = Math.max(w[c], displayWidth(r.get(c)));
        }
        int blockStart = out.length();
        int headerStart = out.length();
        appendRow(out, hVis, w, sep);
        spans.add(new Span(headerStart, out.length(), S_BOLD, null, 0));
        for (List<String> r : rVis) {
            out.append('\n');
            appendRow(out, r, w, sep);
        }
        spans.add(new Span(blockStart, out.length(), S_MONO, null, 0));
    }

    private static void appendRow(StringBuilder out, List<String> cells, int[] w, List<String> sep) {
        for (int c = 0; c < cells.size(); c++) {
            if (c > 0) out.append("  ");
            out.append(pad(cells.get(c), w[c], alignOf(sep.get(c))));
        }
    }

    private static String pad(String s, int width, int align) {
        int diff = width - displayWidth(s);
        if (diff <= 0) return s;
        StringBuilder sb = new StringBuilder();
        if (align == 1) {
            for (int k = 0; k < diff; k++) sb.append(' ');
            sb.append(s);
        } else if (align == 2) {
            int l = diff / 2;
            for (int k = 0; k < l; k++) sb.append(' ');
            sb.append(s);
            for (int k = 0; k < diff - l; k++) sb.append(' ');
        } else {
            sb.append(s);
            for (int k = 0; k < diff; k++) sb.append(' ');
        }
        return sb.toString();
    }

    /** 显示宽度：CJK/全角/表情按 2，其余按 1（与等宽字体排版近似）。 */
    static int displayWidth(String s) {
        int w = 0;
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (Character.isHighSurrogate(c)) { w += 2; k++; continue; }
            if ((c >= 0x1100 && c <= 0x115F) || (c >= 0x2E80 && c <= 0xA4CF)
                    || (c >= 0xAC00 && c <= 0xD7A3) || (c >= 0xF900 && c <= 0xFAFF)
                    || (c >= 0xFE30 && c <= 0xFE4F) || (c >= 0xFF00 && c <= 0xFF60)
                    || (c >= 0xFFE0 && c <= 0xFFE6)) w += 2;
            else w += 1;
        }
        return w;
    }

    /** 行内标记剥成可见文本（表格单元格宽度计算与呈现共用）。 */
    static String visibleText(String s) {
        StringBuilder sb = new StringBuilder();
        inline(sb, new ArrayList<Span>(), s, false, false, false);
        return sb.toString();
    }

    // ---------------- 行内解析 ----------------

    /**
     * 行内语法扫描：粗/斜/删靠递归继承标记位；标记找不到闭合就按字面输出，
     * 所以流式半截文本也不会崩、不会吞字。
     */
    private static void inline(StringBuilder out, List<Span> spans, String s,
                               boolean bold, boolean italic, boolean strike) {
        int i = 0;
        int n = s.length();
        StringBuilder run = new StringBuilder();
        while (i < n) {
            char c = s.charAt(i);

            // 转义：\ 后跟标点时取字面
            if (c == '\\' && i + 1 < n && isPunct(s.charAt(i + 1))) {
                run.append(s.charAt(i + 1));
                i += 2;
                continue;
            }

            // 行内代码：` 或 `` 起，同长闭合，内里不解析
            if (c == '`') {
                int open = 1;
                while (i + open < n && s.charAt(i + open) == '`') open++;
                int close = findBackticks(s, i + open, open);
                if (close > i + open) {
                    flush(out, spans, run, bold, italic, strike);
                    int start = out.length();
                    out.append(s, i + open, close);
                    spans.add(new Span(start, out.length(), S_CODE, null, 0));
                    i = close + open;
                } else {
                    run.append(c);
                    i++;
                }
                continue;
            }

            // 粗体 ** / __
            if ((c == '*' || c == '_') && i + 1 < n && s.charAt(i + 1) == c) {
                String mark = s.substring(i, i + 2);
                int close = s.indexOf(mark, i + 2);
                if (close > i + 2) {
                    flush(out, spans, run, bold, italic, strike);
                    inline(out, spans, s.substring(i + 2, close), true, italic, strike);
                    i = close + 2;
                } else {
                    run.append(c);
                    i++;
                }
                continue;
            }

            // 删除线 ~~
            if (c == '~' && i + 1 < n && s.charAt(i + 1) == '~') {
                int close = s.indexOf("~~", i + 2);
                if (close > i + 2) {
                    flush(out, spans, run, bold, italic, strike);
                    inline(out, spans, s.substring(i + 2, close), bold, italic, true);
                    i = close + 2;
                } else {
                    run.append(c);
                    i++;
                }
                continue;
            }

            // 斜体 * / _（_ 在词中不算，避免 snake_case 被吃）
            if (c == '*' || c == '_') {
                boolean wordInner = c == '_' && i > 0
                        && Character.isLetterOrDigit(s.charAt(i - 1));
                int close = wordInner ? -1 : findEmClose(s, i + 1, c);
                if (close > i + 1) {
                    flush(out, spans, run, bold, italic, strike);
                    inline(out, spans, s.substring(i + 1, close), bold, true, strike);
                    i = close + 1;
                } else {
                    run.append(c);
                    i++;
                }
                continue;
            }

            // 图片 ![alt](url) 与链接 [text](url)：都按链接呈现
            if (c == '[' || (c == '!' && i + 1 < n && s.charAt(i + 1) == '[')) {
                int bracket = (c == '[') ? i : i + 1;
                int mid = s.indexOf("](", bracket + 1);
                int close = mid < 0 ? -1 : s.indexOf(')', mid + 2);
                if (mid > bracket + 1 && close > mid + 2) {
                    flush(out, spans, run, bold, italic, strike);
                    int start = out.length();
                    inline(out, spans, s.substring(bracket + 1, mid), bold, italic, strike);
                    spans.add(new Span(start, out.length(), S_LINK,
                            s.substring(mid + 2, close).trim(), 0));
                    i = close + 1;
                } else {
                    run.append(c);
                    i++;
                }
                continue;
            }

            // 自动链接 <http://…>
            if (c == '<' && (s.startsWith("http://", i + 1) || s.startsWith("https://", i + 1))) {
                int close = s.indexOf('>', i + 1);
                if (close > i + 1) {
                    flush(out, spans, run, bold, italic, strike);
                    String url = s.substring(i + 1, close);
                    int start = out.length();
                    out.append(url);
                    spans.add(new Span(start, out.length(), S_LINK, url, 0));
                    i = close + 1;
                } else {
                    run.append(c);
                    i++;
                }
                continue;
            }

            run.append(c);
            i++;
        }
        flush(out, spans, run, bold, italic, strike);
    }

    private static void flush(StringBuilder out, List<Span> spans, StringBuilder run,
                              boolean bold, boolean italic, boolean strike) {
        if (run.length() == 0) return;
        int start = out.length();
        out.append(run);
        run.setLength(0);
        if (bold) spans.add(new Span(start, out.length(), S_BOLD, null, 0));
        if (italic) spans.add(new Span(start, out.length(), S_ITALIC, null, 0));
        if (strike) spans.add(new Span(start, out.length(), S_STRIKE, null, 0));
    }

    private static int findBackticks(String s, int from, int len) {
        int i = from;
        while (i < s.length()) {
            if (s.charAt(i) == '`') {
                int runLen = 1;
                while (i + runLen < s.length() && s.charAt(i + runLen) == '`') runLen++;
                if (runLen == len) return i;
                i += runLen;
            } else {
                i++;
            }
        }
        return -1;
    }

    /** 斜体闭合：单个标记，且不能紧贴另一个同标记（那是粗体的一部分）。 */
    private static int findEmClose(String s, int from, char mark) {
        for (int i = from; i < s.length(); i++) {
            if (s.charAt(i) == mark) {
                boolean dblBefore = i > 0 && s.charAt(i - 1) == mark;
                boolean dblAfter = i + 1 < s.length() && s.charAt(i + 1) == mark;
                if (!dblBefore && !dblAfter) return i;
            }
        }
        return -1;
    }

    private static boolean isPunct(char c) {
        return c < 0x80 && !Character.isLetterOrDigit(c) && c != ' ';
    }

    // ---------------- 渲染层（Android span） ----------------

    /** 把 Markdown 文本渲染成带样式的 CharSequence；失败退回原文。 */
    public static CharSequence render(Context ctx, String md) {
        if (md == null) return "";
        try {
            Parsed p = parse(md);
            SpannableStringBuilder sb = new SpannableStringBuilder(p.text);
            int codeBg = Ui.muted(ctx);
            int sub = Ui.sub(ctx);
            int link = Ui.link(ctx);
            for (Span sp : p.spans) {
                if (sp.start < 0 || sp.end > sb.length() || sp.start >= sp.end) continue;
                switch (sp.type) {
                    case S_BOLD:
                        sb.setSpan(new StyleSpan(Typeface.BOLD), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case S_ITALIC:
                        sb.setSpan(new StyleSpan(Typeface.ITALIC), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case S_STRIKE:
                        sb.setSpan(new StrikethroughSpan(), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case S_CODE:
                        sb.setSpan(new TypefaceSpan("monospace"), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        sb.setSpan(new BackgroundColorSpan(codeBg), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case S_MONO:
                        sb.setSpan(new TypefaceSpan("monospace"), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case S_LINK:
                        sb.setSpan(new URLSpan(sp.arg), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        sb.setSpan(new ForegroundColorSpan(link), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case S_HEADING: {
                        float scale = sp.level <= 1 ? 1.3f
                                : sp.level == 2 ? 1.2f
                                : sp.level == 3 ? 1.12f : 1.05f;
                        sb.setSpan(new StyleSpan(Typeface.BOLD), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        sb.setSpan(new RelativeSizeSpan(scale), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    }
                    case S_QUOTE:
                        sb.setSpan(new QuoteSpan(sub), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        sb.setSpan(new ForegroundColorSpan(sub), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case S_SUB:
                        sb.setSpan(new ForegroundColorSpan(sub), sp.start, sp.end,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    default:
                        break;
                }
            }
            return sb;
        } catch (Exception e) {
            return md;
        }
    }
}
