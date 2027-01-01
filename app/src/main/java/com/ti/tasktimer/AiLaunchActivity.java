package com.ti.tasktimer;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/**
* 「AI」按钮的中转页（透明、瞬间关闭）：在悬浮窗里点 AI 后由它执行——
* 1) 把当前任务的全部信息整理成一段文字，复制到剪贴板（必须由前台 Activity 做，系统才允许）；
* 2) 打开用户设定的 AI 助手（现在是权限页里选的 Muse 应用）：
* 先试「分享文本」直达（对方若支持，文字会直接进输入框），不行就普通打开，粘贴即可。
*/
public class AiLaunchActivity extends Activity {
public static final String EXTRA_TASK_ID = "task_id";
/** 通用文本模式：调用方把现成文字放进这个 extra（如日历页「问 AI」拼好的今日日程），本页照常复制+打开助手。 */
public static final String EXTRA_TEXT = "text";
/** 只复制模式：只把任务信息复制到剪贴板并 Toast 提示，不打开助手（编辑框右上角「复制」按钮用，v1.6.1）。 */
public static final String EXTRA_COPY_ONLY = "copy_only";
public static final String EXTRA_NOTE_COPY = "note_copy"; // v2.19.0：复制的是笔记原文（悬浮窗笔记区复制钮），文案/标签按笔记走

@Override
protected void onCreate(Bundle savedInstanceState) {
super.onCreate(savedInstanceState);
String prebuilt = getIntent().getStringExtra(EXTRA_TEXT);
boolean textMode = prebuilt != null && !prebuilt.isEmpty();
final String info;
final String what = textMode ? "日程信息" : "任务信息";
if (textMode) {
info = prebuilt;
} else {
String taskId = getIntent().getStringExtra(EXTRA_TASK_ID);
TaskItem t = new TaskStore(this).byId(taskId);
if (t == null) {
Toast.makeText(this, "没有可发送的任务", Toast.LENGTH_SHORT).show();
finish();
return;
}
info = buildInfo(this, t);
}
boolean copyOnly = getIntent().getBooleanExtra(EXTRA_COPY_ONLY, false);
boolean noteCopy = getIntent().getBooleanExtra(EXTRA_NOTE_COPY, false);
ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
if (cm!= null) cm.setPrimaryClip(ClipData.newPlainText(textMode ? (noteCopy ? "知行笔记" : "知行日程") : "知行任务", info));
if (copyOnly) {
Toast.makeText(this, noteCopy ? "已复制笔记" : "已复制任务信息", Toast.LENGTH_SHORT).show();
finish();
return;
}

String pkg = FocusGuard.musePackage(this);
if (pkg == null) {
Toast.makeText(this, what + "已复制。先去「权限」页选一下你的 AI 助手是哪个应用，我再帮你直接打开它",
Toast.LENGTH_LONG).show();
Intent p = new Intent(this, PermActivity.class);
p.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
startActivity(p);
finish();
return;
}
// 先试分享直达：Muse 若接收 ACTION_SEND，文字直接进它的输入框
Intent send = new Intent(Intent.ACTION_SEND);
send.setType("text/plain");
send.putExtra(Intent.EXTRA_TEXT, info);
send.setPackage(pkg);
boolean sent = false;
try {
if (send.resolveActivity(getPackageManager())!= null) {
startActivity(send);
sent = true;
}
} catch (Exception ignored) {}
if (!sent) {
Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
if (launch!= null) {
launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
try { startActivity(launch);} catch (Exception ignored) {}
}
Toast.makeText(this, what + "已复制到剪贴板，在你的 AI 助手里粘贴即可", Toast.LENGTH_LONG).show();
} else {
Toast.makeText(this, what + "已同时复制到剪贴板（若没自动填入，粘贴即可）", Toast.LENGTH_SHORT).show();
}
finish();
}

/** 任务全字段文案（AI 按钮与各处「复制」按钮共用同一份，v1.6.1 起抽为静态供复用）。 */
static String buildInfo(Context ctx, TaskItem t) {
StringBuilder sb = new StringBuilder();
sb.append("\n");
sb.append("任务：").append(t.title).append('\n');
if (t.scenarios!= null &&!t.scenarios.isEmpty()) {
sb.append("工作环境：").append(String.join("、", t.scenarios)).append('\n');
}
if (t.isDaily()) sb.append("截止：每日重复\n");
else if (t.isWeekly()) sb.append("截止：").append(t.weeklyLabel()).append("\n");
else if (t.deadline!= null) {
    sb.append("截止：").append(t.deadline);
    if (t.deadlineTime != null) sb.append(" ").append(t.deadlineTime).append(" 前");
    sb.append('\n');
}
sb.append("计划时长：").append(t.durationMinutes).append(" 分钟\n");
if (t.actualMinutes > 0) sb.append("实际用时：").append(t.actualMinutes).append(" 分钟\n");
sb.append("优先级：").append(TaskItem.priorityLabel(t.priority, false)).append('\n');
if (t.focusRule!= null &&!t.focusRule.isEmpty()) {
sb.append("专注规则：").append(t.focusRule).append('\n');
}
// 当前计时状态
if (TimerState.isRunning(ctx) && t.id.equals(TimerState.taskId(ctx))) {
long remain = Math.max(0, (TimerState.endAt(ctx) - System.currentTimeMillis()) / 1000);
sb.append("状态：正在计时，剩余 ").append(remain / 60).append(" 分 ").append(remain % 60).append(" 秒\n");
} else if (t.id.equals(TimerState.pausedTaskId(ctx))) {
long remain = Math.max(0, TimerState.pausedRemainMs(ctx) / 1000);
sb.append("状态：已暂停，剩余 ").append(remain / 60).append(" 分 ").append(remain % 60).append(" 秒\n");
} else {
sb.append("状态：未开始\n");
}
sb.append("今日：").append(t.isDoneToday()? "已完成": "未完成").append('\n');
if (t.note!= null &&!t.note.trim().isEmpty()) {
sb.append("笔记：\n").append(t.note).append('\n');
}
return sb.toString();
}
}
