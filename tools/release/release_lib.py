#!/usr/bin/env python3
"""KnowDo split-release editor: applies per-version release/docs edits to the repo tree.
Usage:
  release_lib.py release <vn> <vc>   # build.gradle bump + Changelog.java prepend (run BEFORE release commit)
  release_lib.py docs <vn> <vc> <rshort> <prev_vn>   # CHANGELOG.md + README.md (run AFTER release commit)
All edits are anchor-checked; any missing anchor aborts."""
import sys, os

REPO = os.path.expanduser("~/workspace/task-timer")
DATE = "2026-10-28"

# ---------------- Changelog.java entry blocks (bilingual, house style) ----------------
JAVA = {
"1.28.0": '''        Entry e1280 = new Entry("v1.28.0", "2026-10-28");
        e1280.add(new Group(s("新增", "New"),
                s("累积型习惯可以填「起始数字」了：编辑一个累积型习惯（比如「做善事」），填上起始数字，卡片上的累计总数、总量目标的进度和「还差多少」，都从这个数开始往上加；新建累积型习惯时也能直接填。不填就是 0，和以前一样",
                  "Cumulative habits can take a starting number now: edit a cumulative habit (good deeds, say), enter a starting number, and the card's running total, its progress toward the total goal and its \\u201chow far left\\u201d all count upward from that number. You can set it when creating the habit too; leave it empty and it is 0, exactly as before")));
        e1280.why = s("像做善事这种、你用知行之前就已经在做的事，累计不该从零开始数——从你真正已经做到的那个数接着数，才对得起已经做过的那些",
                "Some things — good deeds above all — were already being done before KnowDo existed, and their count must not restart at zero. It continues from the number you had actually reached, so what you already did still counts");
        e1280.tryIt = s("打开习惯页，编辑你的累积型习惯（比如做善事），把起始数字填成之前已经累计的件数，保存后看卡片上的总数是不是从这个数起算",
                "Open the Habits tab, edit a cumulative habit (good deeds, say), set its starting number to what you had already accumulated, save, and check the card's total now counts from that number");
        out.add(e1280);

''',
"1.29.0": '''        Entry e1290 = new Entry("v1.29.0", "2026-10-28");
        e1290.add(new Group(s("新增", "New"),
                s("设置里多了「习惯显示口径」：一个设置管全部习惯卡的主行数字——按今天、本周、上周或本月显示，不用再一个个习惯去切。默认本周，和你现在看到的一样；累积型习惯的累计总数不受这个设置影响，知行指数的算法也没有动",
                  "Settings gains a \\u201cHabit display window\\u201d: one setting governs the main count on every habit card — reckoned by today, this week, last week or this month — instead of switching each habit one by one. The default is this week, just what you see now. Cumulative totals are not affected by it, and the Zhixing index math is untouched")));
        e1290.why = s("你定的：显示口径要一个总设置管全部，省得每个习惯单独设、还容易设得各不一样",
                "Your call: one global setting for the display window, instead of a per-habit switch that is fiddly and easy to leave inconsistent");
        e1290.tryIt = s("打开设置 → 习惯显示口径，切到「本月」，回习惯页看卡片主行的数字是不是按本月算了；再切回「本周」",
                "Open Settings \\u2192 Habit display window, switch to \\u201cThis month\\u201d, go back to the Habits tab and see the cards' main counts reckoned by the month; then switch back to \\u201cThis week\\u201d");
        out.add(e1290);

''',
"1.30.0": '''        Entry e1300 = new Entry("v1.30.0", "2026-10-28");
        e1300.add(new Group(s("新增", "New"),
                s("习惯页顶部多了「展开｜精简」切换：精简模式下每个习惯只占一行——名字、本周七个小圆点（点哪天就补记哪天）、右边直接写本周还差多少（达标写「已达标」；至多型超了写「超了 N 次」，不会出现负数）。点一行进编辑；习惯多了，一页就能看完，第一眼就知道哪个还没达标",
                  "The Habits tab gains a Full | Compact switch at the top. In Compact mode each habit takes one line: its name, this week's seven dots (tap a dot to back-fill that day), and on the right how far it still is from this week's goal (\\u201cDone\\u201d when reached; an at-most habit over its limit says \\u201cN over\\u201d, never a negative \\u201cleft\\u201d). Tap a row to edit it. With many habits, one page shows them all, and the one falling behind is obvious at a glance")));
        e1300.why = s("习惯攒多了，展开模式一页看不完、还得往下翻；精简模式一眼扫过去，哪个没达标清清楚楚",
                "As habits pile up, the full cards no longer fit on one page. Compact mode lets one glance show which habit is falling behind");
        e1300.tryIt = s("打开习惯页，点顶部的「精简」：看每个习惯是不是变成一行、右边写着本周还差多少；点某个小圆点能补记那一天",
                "Open the Habits tab and tap \\u201cCompact\\u201d at the top: each habit should become one line with this week's remaining distance on the right, and tapping a dot back-fills that day");
        out.add(e1300);

''',
"1.31.0": '''        Entry e1310 = new Entry("v1.31.0", "2026-10-28");
        e1310.add(new Group(s("新增", "New"),
                s("新习惯类型「每日提醒」：新建习惯时选它，写一段提醒自己的话，长短不限。每天早上，晨间门里会完整显示这段话，读完点「读过了」就算当天完成；在晨间门的昨日必答里，昨天的这段话也会连全文一起问你读过没有。习惯页的卡片显示全文，精简模式只露一行。它和其它习惯一样计入习惯达成率",
                  "A new habit type, \\u201cDaily Reminder\\u201d: pick it when creating a habit and write a passage to yourself, any length. Every morning the morning gate shows the passage in full; read it and tap \\u201cRead\\u201d and today counts as done. In the gate's must-answer section for yesterday, yesterday's passage appears in full too, asking whether you read it. Habit cards show the full text (one truncated line in Compact mode), and the type counts toward the habit rate like the others")));
        e1310.why = s("有些话需要每天看一遍提醒自己，光记次数记不住话本身——让这段话每天早上自己出现在你面前",
                "Some words need to be read again every day, not counted. A reminder is only kept if the passage itself shows up in front of you each morning; counting alone cannot carry the words");
        e1310.tryIt = s("新建一个习惯，类型选「每日提醒」，填一句话保存；明早打开晨间门，昨日必答之后会有这段话的全文，读完点「读过了」",
                "Create a habit, choose the \\u201cDaily Reminder\\u201d type, write one sentence and save. Tomorrow morning the morning gate will show the passage in full — read it and tap \\u201cRead\\u201d");
        out.add(e1310);

''',
}

# ---------------- CHANGELOG.md sections (R short hash substituted) ----------------
CHANGELOG = {
"1.28.0": '''## [1.28.0] - 2026-10-28（versionCode 65）

为什么：用户定——累积型习惯（如做善事 100 天 500 件）在用知行之前就已经在做，累计从零起算等于抹掉已做过的部分。本版给累积型习惯加「起始数字」，累计从这个数接着数。本版只含这一件（本日起每个主要 feature 单独发一个版本，v1.28.0 起）。

发布提交：`__R__`（本版 APK 的构建提交，应用内版本行短号与之一致）· [v1.27.1...v1.28.0 比较](https://github.com/gty3310/knowdo/compare/v1.27.1...v1.28.0)

### 新增

**累积型习惯起始数字（`HabitData.startValue`＋`HabitPage.sumTotal`）**

习惯定义新增 `startValue` 字段，随 habit_data 一起存、随云同步；旧数据无此字段时 `fromJson` 默认 0，天然兼容。唯一总数计算 `HabitPage.sumTotal()` 的初值改为起始数字，于是卡片大字、总量目标进度与「还差多少」自动全部含起始值，不存在第二处总数口径。新建累积型习惯的表单与已有累积型习惯的编辑对话框各加一个「起始数字」输入。其余习惯类型、知行指数与晨间门零改动。注意（未验）：Mac 端读同一份 habit_data，若它按自有结构重写习惯定义，可能丢掉 startValue 字段，待 Mac 联调时验。

''',
"1.29.0": '''## [1.29.0] - 2026-10-28（versionCode 66）

为什么：用户改定——习惯卡的显示口径不做每习惯单独设（太碎、容易设得各不一样），改成设置里一个总设置管全部习惯卡：今天／本周／上周／本月四选一。本版即此总设置；知行指数口径与晨间门一律不动。

发布提交：`__R__`（本版 APK 的构建提交，应用内版本行短号与之一致）· [v1.28.0...v1.29.0 比较](https://github.com/gty3310/knowdo/compare/v1.28.0...v1.29.0)

### 新增

**习惯显示口径总设置（新类 `HabitDisplay`＋`ZhixingCalc.habitPeriod`＋云端 `user_state.habit_display`）**

新类 `HabitDisplay` 管一个全局口径（today／week／lastWeek／month，默认 week，与改前观感一致）。口径只管习惯卡主行计数：`ZhixingCalc` 新增 `habitPeriod` 按所选窗口统计，习惯页主行改走它；`ZhixingCalc` 既有计算删除行为 0，知行指数零影响；累积型卡片整支未改（累计总数不随口径变）；晨间门不引用新设置（已 grep 实证零命中）。设置页加口径选择行；云端存 `{"scope":"week"}` 一份，`SbSync` 接线仿 `prompt_repop`／`update_prefs` 的探测纪律：列不存在时 App 完全不碰该字段、只用本地（列已由 Jarvis 于发版前加好并独立回读验证）。本机没存过时采用云端，本机有值且与云端不同则回写。

''',
"1.30.0": '''## [1.30.0] - 2026-10-28（versionCode 67）

为什么：习惯多了，展开卡片一页装不下，还得往下翻才看得全。用户定：习惯页加精简模式，一行一个习惯，右侧不写计数、直接写「本周还差多少」，一眼看出哪个习惯没达标。

发布提交：`__R__`（本版 APK 的构建提交，应用内版本行短号与之一致）· [v1.29.0...v1.30.0 比较](https://github.com/gty3310/knowdo/compare/v1.29.0...v1.30.0)

### 新增

**习惯卡片双模式：展开／精简（`HabitPage.compactRow`）**

习惯页副标题下加「展开｜精简」分段切换，模式存本地 SharedPreferences（`habit_page_mode`，默认展开）；展开分支走原卡片渲染、一行未动。精简行：习惯名（单行省略）＋本周 7 个点＋右侧状态，行高约 40dp；点行进编辑，点某个点补记那一天（沿用既有编辑／补记对话框）。右侧「还差」恒按本周目标算，不随 v1.29.0 的总设置口径变：至少型＝距周目标还差的天数（达标显示「已达标」）；至多型＝显示剩余额度，超了显示「超了 N 次」，绝不出现负数「还差」；数值型＝把日目标按已过天数（含今天）折算成应达进度，显示与实际的差额（日目标为 0 时退化为本周日均）；累积型＝按含起始数字的总量距总量目标算（没设总量目标时退化为本周增量）。晨间门与设置页零改动（已 grep 实证）。

''',
"1.31.0": '''## [1.31.0] - 2026-10-28（versionCode 68）

为什么：有些话需要每天看一遍提醒自己，光记次数不够——话本身得每天出现在眼前。用户定新习惯类型「每日提醒」：写一段提醒自己的话，每天在晨间门里完整读一遍、点「读过了」才算完成。

发布提交：`__R__`（本版 APK 的构建提交，应用内版本行短号与之一致）· [v1.30.0...v1.31.0 比较](https://github.com/gty3310/knowdo/compare/v1.30.0...v1.31.0)

### 新增

**每日提醒型习惯（`HabitData.TYPE_REMIND`＋晨间门今日阅读区）**

第五种习惯类型：习惯定义新增 `remindText`（必填、长短不限、随 habit_data 同步），logs 语义同至少型（1＝已读／0＝没读），计入习惯达成率（读过 100%、未读 0%）。`ZhixingCalc.habitWeek／habitPeriod／habitDayRate` 加提醒口径（周率＝已读天数÷已过天数），指数权重不变。习惯页：新建表单第五类卡＋文本必填校验、编辑对话框可改文本、展开卡显示全文＋「读过了」按钮、精简行一行截断＋本周还差口径、点年格走是非对话框、年格颜色。晨间门：昨日必答区显示提醒全文＋「读过了／没读」二选；新增今日阅读区（全文＋「读过了」，写入当日 session 记录，不拦「开启今天」），不让用户为了完成提醒再去习惯页点第二次。知行页补类型名／对照行／落差行，帮助文案同步为五种类型与晨间两节说明。

''',
}

# ---------------- README changelog subsections ----------------
README_SEC = {
"1.28.0": '''### v1.28.0 — 2026-10-28

**Why:** Some counts did not start with KnowDo — good deeds, above all, were already being done before the app existed, and starting their total at zero erases what was already done. A cumulative habit must be able to continue from the number it had actually reached. Build commit `__R__` · [compare v1.27.1...v1.28.0](https://github.com/gty3310/knowdo/compare/v1.27.1...v1.28.0) · full notes in [CHANGELOG.md](CHANGELOG.md).

**New**
- **Cumulative habits get a starting number.** A cumulative habit's definition now carries `startValue`, stored in `habit_data` and synced with it (old data defaults to 0). The one total computation seeds itself with the starting number, so the card's big total, its total-goal progress and its "how far left" all count from it; the create form and the edit dialog both expose the field. No other habit type, the Zhixing index and the morning gate are untouched.

Not yet verified on a real device: entering or editing a starting number and watching the card totals follow, the morning gate adding increments on top of it, and whether the Mac app preserves the new field when it rewrites habit data.

''',
"1.29.0": '''### v1.29.0 — 2026-10-28

**Why:** The user reversed the per-habit plan — a display window per habit is fiddly and easy to leave inconsistent — and ruled instead: one global setting governs every habit card's count, reckoned by today, this week, last week or this month. Build commit `__R__` · [compare v1.28.0...v1.29.0](https://github.com/gty3310/knowdo/compare/v1.28.0...v1.29.0) · full notes in [CHANGELOG.md](CHANGELOG.md).

**New**
- **One display window for all habit cards.** A new Settings row (Habit display window: today / this week / last week / this month, default this week — the previous look) drives every habit card's main count through a new `ZhixingCalc.habitPeriod`. The Zhixing index math is untouched (no existing calculation changed), cumulative cards ignore the setting, and the morning gate never reads it. The choice syncs through cloud `user_state.habit_display` (`{"scope":"week"}`), probed and merged like the other optional cloud keys and silently local-only when the column is unavailable.

Not yet verified on a real device: the four windows rendering on real habit cards, the settings picker interaction, and the setting syncing across devices.

''',
"1.30.0": '''### v1.30.0 — 2026-10-28

**Why:** With habits piling up, the full cards no longer fit on one page. In compact mode — one line per habit, with how far it still is from this week's goal stated plainly on the right — one glance shows which habit is falling behind. Build commit `__R__` · [compare v1.29.0...v1.30.0](https://github.com/gty3310/knowdo/compare/v1.29.0...v1.30.0) · full notes in [CHANGELOG.md](CHANGELOG.md).

**New**
- **Habit cards get a compact mode.** A Full | Compact toggle under the Habits tab's subtitle (a local preference, default Full; the full cards render exactly as before). A compact row is one line: the habit's name, this week's seven dots (tap a dot to back-fill that day, tap the row to edit) and a right-side status that always reckons against this week's goal, independent of the global display window — at-least shows days still short (or "Done"), at-most shows the allowance left or "N over", never a negative "left", numeric pro-rates the daily target over the days elapsed so far, and cumulative measures its total (starting number included) against its total goal.

Not yet verified on a real device: the compact rows' look and dot colours (including dark mode), the small dots as tap targets, and a real habit list fitting on one page.

''',
"1.31.0": '''### v1.31.0 — 2026-10-28

**Why:** Some words need to be read again every day, not counted — a reminder is only kept if the passage itself shows up in front of you each morning. Counting alone cannot carry the words. Build commit `__R__` · [compare v1.30.0...v1.31.0](https://github.com/gty3310/knowdo/compare/v1.30.0...v1.31.0) · full notes in [CHANGELOG.md](CHANGELOG.md).

**New**
- **A fifth habit type: Daily Reminder.** You write a passage to yourself (any length; the text is required) and the habit is done for the day when you tap "Read". The morning gate shows yesterday's reminder in full in its must-answer section (Read / Not read) and today's full text in a new reading section — reading it there completes today, with no second tap waiting in the Habits tab. Habit cards show the full text (one truncated line in compact mode), and the type counts toward the habit rate like the others (read = 100%, unread = 0%). The KnowDo (Zhixing) page's per-type rows and the in-app help (five types, the gate's two reminder sections) are updated to match.

Not yet verified on a real device: creating a reminder habit, reading it in the morning gate (both yesterday's check and today's reading section), and its effect on the habit rate and Zhixing index on a live account.

''',
}

HABITS_BULLET_V128 = '- **Habits and the morning gate** — a Habits tab of self-chosen habits in four goal types (at least N days a week, at most N times, a daily number, or a cumulative total toward a goal), each with its own reminder time, a year grid for back-filling, and progress toward the week on every card; habits feed half of the Zhixing index on the KnowDo tab. The day opens with a fullscreen morning gate: yesterday\'s habits answered one by one, a short read-only report on yesterday, and a morning diary, all before "Start today" unlocks the day. Since v1.28.0, a cumulative habit can carry a starting number, so a count begun before KnowDo continues from where it actually reached instead of from zero.'

def read(p):
    with open(os.path.join(REPO, p), encoding="utf-8") as f: return f.read()
def write(p, s):
    with open(os.path.join(REPO, p), "w", encoding="utf-8") as f: f.write(s)
def must(cond, msg):
    if not cond: raise SystemExit("ANCHOR FAIL: " + msg)

def do_release(vn, vc):
    g = read("app/build.gradle")
    import re
    g2 = re.sub(r"versionCode \d+", f"versionCode {vc}", g, count=1)
    g2 = re.sub(r"versionName '[0-9.]+'", f"versionName '{vn}'", g2, count=1)
    must(g2 != g, "build.gradle unchanged")
    write("app/build.gradle", g2)
    cj = read("app/src/main/java/com/ti/tasktimer/Changelog.java")
    anchor = "        List<Entry> out = new ArrayList<>();\n\n"
    must(anchor in cj, "Changelog.java anchor")
    cj = cj.replace(anchor, anchor + JAVA[vn], 1)
    write("app/src/main/java/com/ti/tasktimer/Changelog.java", cj)
    print(f"release edits ok for {vn} vc{vc}")

def do_docs(vn, vc, rshort, prev):
    cl = read("CHANGELOG.md")
    import re
    m = re.search(r"^## \[", cl, flags=re.M)
    must(m, "CHANGELOG first section")
    sec = CHANGELOG[vn].replace("__R__", rshort)
    cl = cl[:m.start()] + sec + cl[m.start():]
    write("CHANGELOG.md", cl)

    rm = read("README.md")
    must(f"## Features (Android, v{prev})" in rm, "README features header")
    rm = rm.replace(f"## Features (Android, v{prev})", f"## Features (Android, v{vn})", 1)
    must(f"Current version: **v{prev}**." in rm, "README current version")
    rm = rm.replace(f"Current version: **v{prev}**.", f"Current version: **v{vn}**.", 1)

    # habits feature bullet: insert at v1.28.0, amend afterwards
    if vn == "1.28.0":
        anchor = '- **Bilingual UI and themes**'
        must(anchor in rm, "README bullet anchor")
        rm = rm.replace(anchor, HABITS_BULLET_V128 + "\n" + anchor, 1)
    elif vn == "1.29.0":
        old = "instead of from zero."
        must(old in rm, "README habits bullet tail")
        rm = rm.replace(old, old + " Since v1.29.0, one global setting (Settings → Habit display window) chooses whether every card's main count reckons by today, this week, last week or this month.", 1)
    elif vn == "1.30.0":
        old = "or this month."
        must(old in rm, "README v1.29.0 sentence")
        rm = rm.replace(old, old + " Since v1.30.0 the tab also has a compact mode — one line per habit with this week's seven dots and, on the right, how far the habit still is from this week's goal.", 1)
    elif vn == "1.31.0":
        old4 = "in four goal types (at least N days a week, at most N times, a daily number, or a cumulative total toward a goal)"
        must(old4 in rm, "README four types")
        rm = rm.replace(old4, "in five goal types (at least N days a week, at most N times, a daily number, a cumulative total toward a goal, or — since v1.31.0 — a daily reminder: a passage you write to yourself)", 1)
        old5 = "how far the habit still is from this week's goal."
        must(old5 in rm, "README v1.30.0 sentence")
        rm = rm.replace(old5, old5 + " A daily reminder's full text appears in the morning gate — yesterday's in the must-answer section, today's in a reading section — and tapping \"Read\" completes it for the day.", 1)

    # changelog subsection: prepend after "Latest release:", drop the oldest (keep 3)
    anchor = "Latest release:\n\n"
    must(anchor in rm, "README Latest release anchor")
    sec = README_SEC[vn].replace("__R__", rshort)
    rm = rm.replace(anchor, anchor + sec, 1)
    heads = [m.start() for m in re.finditer(r"^### v[0-9]", rm, flags=re.M)]
    must(len(heads) == 4, f"README version subsections = {len(heads)}, expected 4 before trim")
    build_idx = rm.index("\n## Build")
    rm = rm[:heads[3]] + rm[build_idx+1:]
    write("README.md", rm)
    print(f"docs edits ok for {vn} (R={rshort})")

if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "release":
        do_release(sys.argv[2], int(sys.argv[3]))
    elif cmd == "docs":
        do_docs(sys.argv[2], int(sys.argv[3]), sys.argv[4], sys.argv[5])
