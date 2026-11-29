package com.ti.tasktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 场次列表构建器（v2.12.0）：聊聊页签与聊天记录页共用同一份列表。
 * 分组：已加星置顶一组，其余按最后活动时间落逻辑日（04:00 界，与
 * Rollover 同口径）分 今天／昨天／上周／更早，组内时间倒序。
 * 每行：标题、时间、末条消息预览、未读点（朱砂红）、星钮。
 * demo 行带「演示」标、长按可删（删了不再种，沿用 DemoChats 规矩）。
 */
public final class SessionListUi {

    private SessionListUi() { }

    public static void build(final Activity host, LinearLayout col, final Runnable onChanged) {
        col.removeAllViews();
        List<ChatSessions.Session> all = ChatSessions.sync(host);
        List<ChatSessions.Session> starred = new ArrayList<>();
        List<ChatSessions.Session> rest = new ArrayList<>();
        for (ChatSessions.Session s : all) {
            if (ChatStore.load(host, s.key).isEmpty()
                    && !ChatSessions.KIND_MAIN.equals(s.kind)) continue;
            (s.star ? starred : rest).add(s);
        }
        sortByLast(starred);
        sortByLast(rest);

        if (!starred.isEmpty()) {
            col.addView(groupHeader(host, Strings.chatGroupStarred()));
            for (ChatSessions.Session s : starred) col.addView(row(host, s, onChanged));
        }
        String today = logicalDate(System.currentTimeMillis());
        String yesterday = logicalDate(System.currentTimeMillis() - 86400000L);
        String weekEdge = logicalDate(System.currentTimeMillis() - 6L * 86400000L);
        String currentGroup = null;
        for (ChatSessions.Session s : rest) {
            String d = logicalDate(s.lastAt);
            String g;
            if (d.equals(today)) g = Strings.chatGroupToday();
            else if (d.equals(yesterday)) g = Strings.chatGroupYesterday();
            else if (d.compareTo(weekEdge) >= 0) g = Strings.chatGroupLastWeek();
            else g = Strings.chatGroupEarlier();
            if (!g.equals(currentGroup)) {
                currentGroup = g;
                col.addView(groupHeader(host, g));
            }
            col.addView(row(host, s, onChanged));
        }
    }

    private static void sortByLast(List<ChatSessions.Session> list) {
        list.sort((a, b) -> Long.compare(b.lastAt, a.lastAt));
    }

    /** 逻辑日（04:00 界）：时刻往前拨 4 小时再取日期，与全 App「今天」口径一致。 */
    static String logicalDate(long millis) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(millis);
        cal.add(Calendar.HOUR_OF_DAY, -4);
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
    }

    private static String timeLabel(long lastAt) {
        String d = logicalDate(lastAt);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(lastAt);
        String hm = new SimpleDateFormat("HH:mm", Locale.US).format(cal.getTime());
        if (d.equals(logicalDate(System.currentTimeMillis()))) {
            return (Strings.en() ? "Today " : "今天 ") + hm;
        }
        if (d.equals(logicalDate(System.currentTimeMillis() - 86400000L))) {
            return (Strings.en() ? "Yesterday " : "昨天 ") + hm;
        }
        return new SimpleDateFormat("MM-dd", Locale.US).format(cal.getTime()) + " " + hm;
    }

    private static TextView groupHeader(Activity host, String text) {
        TextView tv = new TextView(host);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Ui.sub(host));
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setPadding(0, dp(host, 16), 0, dp(host, 4));
        return tv;
    }

    private static LinearLayout row(final Activity host, final ChatSessions.Session s,
                                    final Runnable onChanged) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(host, 2), dp(host, 11), dp(host, 2), dp(host, 11));

        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        String title = ChatSessions.displayTitle(host, s);
        boolean demo = ChatSessions.KIND_DEMO.equals(s.kind);
        TextView titleTv = new TextView(host);
        titleTv.setText(title);
        titleTv.setTextSize(16.5f);
        titleTv.setTextColor(Ui.text(host));
        titleTv.setTypeface(titleTv.getTypeface(), Typeface.BOLD);
        texts.addView(titleTv);

        List<ChatStore.Msg> msgs = ChatStore.load(host, s.key);
        String preview = "";
        if (!msgs.isEmpty()) {
            String t = msgs.get(msgs.size() - 1).text;
            if (t != null) preview = t.replace('\n', ' ').trim();
        }
        String sub = timeLabel(s.lastAt);
        if (demo) sub += " · " + Strings.chatDemoTag();
        if (!preview.isEmpty()) sub += " · " + preview;
        TextView subTv = new TextView(host);
        subTv.setText(sub);
        subTv.setTextSize(12.5f);
        subTv.setTextColor(Ui.sub(host));
        subTv.setMaxLines(1);
        subTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subTv.setPadding(0, dp(host, 3), dp(host, 8), 0);
        texts.addView(subTv);
        row.addView(texts);

        int unread = demo ? 0 : ChatStore.unreadCount(host, s.key);
        if (unread > 0) {
            TextView dot = new TextView(host);
            dot.setText(String.valueOf(Math.min(unread, 99)));
            dot.setTextSize(10.5f);
            dot.setTextColor(0xFFFFFFFF);
            dot.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Ui.accent(host));
            dot.setBackground(g);
            int sz = dp(host, 18);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(sz, sz);
            dlp.rightMargin = dp(host, 8);
            dot.setLayoutParams(dlp);
            row.addView(dot);
        }

        final TextView star = new TextView(host);
        star.setText(s.star ? "★" : "☆");
        star.setTextSize(19);
        star.setTextColor(s.star ? Ui.accent(host) : Ui.sub(host));
        star.setPadding(dp(host, 8), dp(host, 4), dp(host, 2), dp(host, 4));
        star.setOnClickListener(v -> {
            ChatSessions.setStar(host, s.key, !s.star);
            if (onChanged != null) onChanged.run();
        });
        row.addView(star);

        row.setOnClickListener(v -> {
            if (demo) DemoChatActivity.open(host, s.key);
            else ChatActivity.openSession(host, s.key);
        });
        if (demo) {
            row.setOnLongClickListener(v -> {
                DemoChats.Session d = DemoChats.byKey(s.key);
                new AlertDialog.Builder(host)
                        .setTitle(d != null ? d.title() : title)
                        .setMessage(Strings.chatDemoDeleteAsk())
                        .setPositiveButton(Strings.actDeleteBtn(), (dlg, w) -> {
                            DemoChats.delete(host, s.key);
                            ChatSessions.remove(host, s.key);
                            if (onChanged != null) onChanged.run();
                        })
                        .setNegativeButton(Strings.btnCancel(), null)
                        .show();
                return true;
            });
        }
        return row;
    }

    private static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }
}
