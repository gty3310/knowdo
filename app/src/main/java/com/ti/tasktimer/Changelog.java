package com.ti.tasktimer;

import java.util.ArrayList;
import java.util.List;

/**
 * 更新日志内容（内置数据，随版维护）：最近 5 个版本，最新在最上。
 * 每版一块：版本名＋发布日期＋「改了什么」（按 新功能／改进／修复 分组的大白话）
 * ＋「为什么改」（一句）＋最新版另加「怎么试」。
 * 维护规矩：每发一版，在 ENTRIES 最前面加新版一块，保留最近至少 5 版；
 * 文案从仓库 CHANGELOG.md 提炼，只写真实做过的功能，不许编造。
 * 弹框（升级后首次打开）与设置页「更新日志」入口共用这份数据（WhatsNew 渲染）。
 */
public final class Changelog {

    private Changelog() {}

    public static final class Group {
        public final String cat;
        public final String[] items;
        Group(String cat, String... items) { this.cat = cat; this.items = items; }
    }

    public static final class Entry {
        public final String version;
        public final String date;
        public final List<Group> groups = new ArrayList<>();
        public String why;
        public String tryIt; // 只有最新版有
        Entry(String version, String date) { this.version = version; this.date = date; }
        Entry add(Group g) { groups.add(g); return this; }
    }

    private static String s(String zh, String en) { return Strings.en() ? en : zh; }

    public static List<Entry> entries() {
        List<Entry> out = new ArrayList<>();

        Entry e2_33_0 = new Entry("v2.33.0", "2027-01-02");
        e2_33_0.add(new Group(s("新增", "Added"),
                s("任务可以开「强制模式」：计时内只能开这个任务环境里的软件，回到桌面只列能用的；解锁四选一（走或跑够步数、打随机字符、等几分钟、不能解锁），默认走 250 步",
                  "Forced mode: during a task you can only open apps in its environment; unlock by steps, typing, waiting, or not at all (250 steps by default)"),
                s("工作环境：给任务配一份软件名单和一句用途，环境里的软件打开不拦、只查里面的内容；新任务会自动挑一个环境",
                  "Work environments: give a task an app list and a one-line purpose; those apps open freely and only their content is checked"),
                s("环境分四类名单：手机软件、电脑软件、手机网页、电脑网页，名单里的网页打开不拦",
                  "Environments hold four lists: phone apps, computer apps, phone sites and computer sites; listed sites open freely"),
                s("必要工具：电话、短信、相机、计算器、日历、相册、VPN、输入法默认放行，永远不看也不拦，跟账号走",
                  "Essential tools (phone, messages, camera, calculator, calendar, photos, VPN, keyboard) are always allowed, never watched, and follow your account"),
                s("别的设备开始任务时，手机也跟着开屏幕守卫、工作环境和强制模式",
                  "When a task starts on another device, this phone turns on the guard, environment and forced mode too"),
                s("文字心法可以选个时间，每天到点全屏弹出这段话提醒你",
                  "A written rule can remind you: pick a time and it pops up full-screen every day"),
                s("心法集市：可以公开自己写的心法，也能看别人的、拿一份来用（拿来的默认关着；要等云端建表后才能用）",
                  "Rule market: publish your own rules and take others' to use (taken rules start off; needs the cloud table before it works)"),
                s("装了新软件会问归到哪一类；挑软件的地方都能搜了",
                  "Newly installed apps ask which group they belong to; every app picker now has search")));
        e2_33_0.add(new Group(s("改进", "Changed"),
                s("强制模式下电话和微信、WhatsApp、Messenger、Signal 来电照样能接，别的软件的悬浮窗照常用",
                  "In forced mode, calls (phone, WeChat, WhatsApp, Messenger, Signal) still come through and other apps' floating windows keep working"),
                s("「知」里的原则并进心法、排在第一位，界面上的「原则」改叫「心法」",
                  "Principles moved into Rules at the front of the Know tab; the label now reads Rules"),
                s("测试面板变成贴在右边的半透明小标签，能上下拖；测试清单能翻以前版本的，每条能点「跳过」",
                  "The test panel is now a small translucent edge tab you can drag; test lists keep older versions and each item can be skipped")));
        e2_33_0.add(new Group(s("修复", "Fixed"),
                s("微信视频号里看评论、写评论时，「一次只看一个」不再弹出来",
                  "Watching or writing comments in WeChat Channels no longer triggers the one-at-a-time prompt"),
                s("键盘浮在别的软件上面不再被当成「换了软件」；选环境时还没任务用过的环境也列得出来",
                  "A keyboard floating over another app no longer counts as switching apps; unused environments now show in the picker")));
        e2_33_0.why = s("把守卫从拦软件升级成按工作环境放行加任务强制模式，并让心法能定时提醒、能互相分享",
                  "Upgrade the guard from blocking apps to per-environment allowances plus a forced mode, and let rules remind you and be shared");
        e2_33_0.tryIt = s("给一个任务开强制模式开始计时，再试着打开环境外的软件，看会不会被挡回来",
                  "Turn on forced mode for a task, start it, then try opening an app outside its environment");
        out.add(e2_33_0);

        Entry e2_32_0 = new Entry("v2.32.0", "2026-12-30");
        e2_32_0.add(new Group(s("新增", "Added"),
                s("心法积木：可以一块一块自己拼心法，也可以「跟 AI 说」一句话生成；打开前按最近 7 天试运行",
                  "Rule blocks: build a rule piece by piece, or describe it to AI; dry-run over the last 7 days before turning it on"),
                s("积木能管住软件、动任务、读通知和电量、定闹钟、调振动和勿扰、上网查资料和天气、半屏聊天",
                  "Blocks can limit apps, act on tasks, read notifications and battery, set alarms, switch vibrate and do-not-disturb, search the web and weather, and chat in half a screen"),
                s("心法跟着账号走，换手机、重装都不丢",
                  "Rules follow your account across phones and reinstalls")));
        e2_32_0.add(new Group(s("修复", "Fixed"),
                s("到点睡觉锁住时可以回桌面，电话和闹钟不会被盖住，第一次锁屏前先勾白名单",
                  "Bedtime lock lets you go home, never covers calls or alarms, and asks for an allow list before the first lock"),
                s("两台手机同时改不再整份互相盖掉",
                  "Two phones editing at once no longer overwrite each other wholesale"),
                s("设置和任务软件名单跟账号走",
                  "Settings and the task-app list follow your account")));
        e2_32_0.why = s("把心法从固定几条变成自己能拼的积木，并修掉锁屏出不来、多设备互相覆盖这两个大问题",
                  "Turn fixed rules into blocks you can assemble, and fix being stuck on the lock screen and devices overwriting each other");
        e2_32_0.tryIt = s("到「心法」页点「新建心法」，选「跟 AI 说」，说一句「每晚十点半提醒我放下手机」，看回读再打开",
                  "Open Rules, tap New rule, choose Tell AI, say one sentence, check the readback and turn it on");
        out.add(e2_32_0);

        Entry e23110 = new Entry("v2.31.1", "2026-12-28");
        e23110.add(new Group(s("修复", "Fixed"),
                s("同步大幅省流量：以前每 30 秒把全部数据整份拉一遍，一天约 1.5GB，超了 Supabase 免费额度被限过一次；现在改动靠实时推送到达，推送连着时每 15 分钟补查一次、断开时每 3 分钟；任务只拉改过的、设置那一行没变就不重下，每天整份核对一次；写回云端不再整行回传，同步也不再反复重推同一批任务。合并规则不变",
                  "Sync uses far less traffic: the app used to pull everything in full every 30 seconds (about 1.5GB a day, which once blew the Supabase free quota). Changes now arrive by realtime push, with a catch-up check every 15 minutes while connected and every 3 minutes while disconnected; only changed tasks are pulled, an unchanged settings row is not re-downloaded, a full check runs once a day, writes no longer send whole rows back, and the same batch is no longer re-pushed again and again. Merge rules are unchanged"),
                s("心法积木五处修补：一次运行弹两张卡时第二张能排上；「持续多久」满点那刻会触发；弹过聊天框后放松类积木都要先审理由；晚间收束在 22:00 到 22:15 之间打开开关不再立刻补弹、卡上「明天」对得上；到点睡觉「先关、改数字、再打开」要先过门，锁没锁以点下去那一刻为准",
                  "Five Xinfa block fixes: when one run pops two cards the second one queues properly; a duration-based block fires at the exact moment it fills up; after a chat card has popped, relaxation blocks must pass the reason review first; switching on Evening wrap-up between 22:00 and 22:15 no longer fires it immediately and the card's tomorrow matches; Bedtime's close-change-reopen path now passes the gate, and whether it is locked is judged at the moment of the tap")));
        e23110.add(new Group(s("说明", "Notes"),
                s("装上 2.30.0 或之后的版本后不要退回 v2.29 或更早版本",
                  "After installing 2.30.0 or later, do not go back to v2.29 or earlier"),
                s("常驻通知文字改为「Supabase 实时同步中：云端推送 + 定时对账」",
                  "The persistent notification now reads: Supabase realtime sync - cloud push plus scheduled reconciliation")));
        e23110.why = s("旧版同步太费流量、一天约 1.5GB 还被限过一次；心法积木的五处修补是设计复查时提出来的，赶在第 4 步之前补齐",
                "The old sync burned about 1.5GB a day and was throttled once; the five Xinfa fixes came out of the design review and are landed before step 4");
        e23110.tryIt = s("在手机上改一个任务（比如勾完成），看另一端或云端几秒内能不能看到；断网改两个任务，联网后 3 分钟内应都同步上云；今晚 22:00 到 22:15 之间去打开晚间收束开关，应不马上弹、卡上写「明天 22:00」；到点睡觉开着时先关掉、改「最多再推」、保存、再打开，应要先写理由。记住：装上 2.30.0 或之后的版本后不要退回 v2.29 或更早版本",
                "Change a task on the phone (tick it done) and check the other end or the cloud sees it within seconds; edit two tasks offline and both should sync within 3 minutes of reconnecting. Between 22:00 and 22:15 tonight, switch on Evening wrap-up: it should not pop immediately and the card should say tomorrow 22:00. With Bedtime on, switch it off, change Max push, save and switch it back on: a reason should be required first. Remember: after installing 2.30.0 or later, do not go back to v2.29 or earlier");
        out.add(e23110);

        Entry e23100 = new Entry("v2.31.0", "2026-12-28");
        e23100.add(new Group(s("新增", "Added"),
                s("课前自勉和晚间收束真的会自己弹了：在心法页打开后，课前自勉会在日历里标题带「张老师」的课开始前 10 分钟弹出全屏大窗；晚间收束每天 22:00 弹聊天框，最多聊 3 个来回，还有「今晚不聊」可以收尾",
                  "Pre-class encouragement and the evening wrap-up now really fire on their own once switched on in Xinfa: pre-class pops a full-screen card 10 minutes before a calendar class whose title contains Zhang Laoshi, and the evening wrap-up opens a chat at 22:00 for up to 3 exchanges, with a Not tonight option"),
                s("三条老心法（到点睡觉、一次只看一个、分神提醒）都能调了：详情页有数字旋钮，拨一下那段话里的数字跟着变；卡片上显示的字也能改、跟着正文一起保存；每条心法都有「试一下」，拿眼前的草稿真弹一次，不保存、也不算今天的次数",
                  "The three legacy rules (Bedtime, One video at a time, Distraction reminder) are now adjustable: number knobs in the detail page change the matching number inside the rule text, the words shown on cards can be edited and saved with the text, and every rule has a Try it button that fires the current draft once without saving or counting"),
                s("多了两块新积木：一块让 AI 现场说一句，一块是自问三档；这一版还没有接进任何一条心法，先备着",
                  "Two new building blocks arrive: one lets the AI say a line on the spot, one is a three-level self-question. Neither is wired into any rule yet in this version")));
        e23100.add(new Group(s("改进", "Improved"),
                s("到点睡觉的三个数（几点问、几点解除、最多再推）改动时要先过一道门：写一句为什么要改，AI 看过才保存，免得困了随手把锁松掉",
                  "Changing any of Bedtime's three numbers (ask time, release time, max push) now passes a gate first: write one line on why, and the AI reviews it before saving, so the lock is not loosened on a sleepy impulse"),
                s("分神提醒在后台并排跑了一个新版，只记账、不弹窗，拿来和旧版比比谁判得准；旧版的行为一点没变",
                  "A new version of the distraction reminder now runs side by side in the background, logging only and never popping up, to compare its judgement with the old one — whose behaviour is unchanged"),
                s("心法卡片上能直接改数字，不用再点进详情页翻那段话",
                  "Numbers can now be changed right on the Xinfa list cards, without opening the detail page to hunt through the rule text")));
        e23100.add(new Group(s("修复", "Fixed"),
                s("凌晨 0 点到 4 点的换日缝修好了：以前半夜日历已经是新一天，今天列表会把新一天日程里的任务算进今天，页头的时间也对不上；现在今天列表、自动排程和页头三处都按凌晨 4 点换日，0 到 4 点新一天的任务留在明天组、这段时间不往新一天自动排、「今天还剩」记 0；页头「全部还剩」也改名叫「任务还剩」，前两个数只算今天组里的任务",
                  "The 0:00-4:00 day-boundary gap is fixed: after midnight the calendar had already rolled to the new day, so the Today list pulled the new day's scheduled tasks into today and the header numbers disagreed. Now the Today list, auto-scheduling and the header all roll the day at 04:00 — between 0 and 4 the new day's tasks stay in Tomorrow, nothing is auto-scheduled into the new day, and time left today reads 0. The header's All remaining is renamed Tasks remaining, and the first two numbers now count only the Today group")));
        e23100.add(new Group(s("说明", "Notes"),
                s("重要：装上这一版后，不要退回 v2.30.0 或更早的版本。这一版的心法开始真的自己跑、还存了新的运行记录，旧版本读不了，退回去可能出问题",
                  "Important: after installing this version, do not go back to v2.30.0 or earlier. This version's rules really run on their own and keep new run records that older versions cannot read")));
        e23100.why = s("心法积木前两步是打地基，这一版让课前自勉和晚间收束真的动起来、三条老心法也能自己调；顺手把凌晨换日的缝补上，免得半夜看今天列表越看越糊涂",
                "The first Xinfa block steps laid the foundation; this version makes pre-class encouragement and the evening wrap-up actually run, lets the three legacy rules be tuned by hand, and seals the after-midnight day-boundary gap");
        e23100.tryIt = s("先在日历里加一节 10 分钟后、标题带「张老师」的课，再去心法页打开课前自勉，等它自己弹出来；今晚 22:00 留意晚间收束弹不弹，点「今晚不聊」应能收尾、当天不再弹；再去到点睡觉详情页拨一下「最多再推」，看那段话里的数字跟着变、保存时要先写一句理由；最后挑一条心法点「试一下」，不保存也能真弹一次，关掉后今天的次数不变。记住：装上后不要退回 v2.30.0 或更早版本",
                "Add a calendar class 10 minutes from now with Zhang Laoshi in the title, switch on Pre-class encouragement in Xinfa, and wait for it to pop by itself. Watch for the evening wrap-up at 22:00 — Not tonight should end it for the day. In Bedtime's detail page, turn the Max push knob and check the number in the rule text follows, and that saving asks for a reason first. Finally tap Try it on any rule: the draft should really pop once without saving, and today's count stays unchanged. Remember: do not downgrade to v2.30.0 or earlier after installing");
        out.add(e23100);

        Entry e23000 = new Entry("v2.30.0", "2026-12-27");
        e23000.add(new Group(s("修复", "Fixed"),
                s("今天组只放今天的事：截止日在明天的任务不再被排进今天、也不再混进今天组；今天必做只放今天要做的，逾期的单独成一行可以展开，今天不做的进「未来」",
                  "The Today group now holds only today's work: tasks due tomorrow or later are no longer scheduled into today or mixed into the Today group. Overdue tasks get their own expandable row, and things not for today go to Later"),
                s("日期快捷钮不再撞日子：以前「明天」和「下周一」有时是同一天、两个钮一起标红，点「下周一」日期也不变；现在四个钮各是不同的日子、只亮一个，点哪个就改到哪天、看得见变化",
                  "Date shortcut chips no longer collide: Tomorrow and Next Monday used to sometimes be the same day, both lit, and tapping Next Monday changed nothing. Now the four chips are four different days, only one is lit, and tapping one visibly moves the date"),
                s("卸载重装不再丢「每日自读」全文：以前重装后可能被一份旧的云端补丁盖回去、显示旧版；现在重装后显示的是你最新改好的那一版",
                  "A reinstall no longer loses your Daily Self-Reading text: an old cloud patch used to be re-applied over the newer text after reinstall. Now a reinstall shows the latest version you saved")));
        e23000.add(new Group(s("改进", "Improved"),
                s("到点睡觉最多可以往后推 120 分钟（原来上限更小），推迟的余地更大",
                  "Bedtime can now be pushed back by up to 120 minutes, giving more room than the old smaller cap"),
                s("睡觉测试的快进时间改对了：快进按你在卡片上选的时间走，卡片上写的时间和真正上锁的时间一致",
                  "The bedtime test fast-forward now follows the time picked on the cards, so the time shown and the actual lock time agree")));
        e23000.add(new Group(s("说明", "Notes"),
                s("重要：装上这一版后，不要退回 v2.29 或更早的版本。这一版在后台换了新的记账地基，旧版本读不了新数据，退回去可能出问题",
                  "Important: after installing this version, do not go back to v2.29 or earlier. This version lays a new bookkeeping foundation in the background that older versions cannot read"),
                s("这一版还给以后的「心法积木」打了地基：你看不到界面变化，软件会在后台开始攒使用记录，为下一步做准备",
                  "This version also lays the groundwork for the upcoming Xinfa building blocks: nothing changes on screen, the app simply starts keeping usage records in the background")));
        e23000.why = s("今天组混进未来的事、日期钮点下去没反应、重装丢自读全文，这三件都是你亲口报的毛病，这一版一起修掉；睡觉能推多久也按你定的放宽到 120 分钟",
                "Future tasks leaking into Today, a date chip that changed nothing, and the self-reading text lost on reinstall were all reported by you personally — this version fixes all three, and widens the bedtime push to the 120 minutes you set");
        e23000.tryIt = s("先看行页今天组：应该只剩今天的事，未来的任务去「未来」组找；再随手点一张卡的「下周一」，日期应真的跳到下周一、且只有它一个标红；晚上到点睡觉时试着往后推，最大能推到 120 分钟。记住：装上后不要退回旧版",
                "Check the Today group first: only today's tasks should remain, future ones live under Later. Tap Next Monday on any card — the date should really move to next Monday with only that chip lit. At bedtime, try pushing it back — up to 120 minutes now. And remember: do not downgrade after installing");
        out.add(e23000);

        Entry e22900 = new Entry("v2.29.0", "2026-12-22");
        e22900.add(new Group(s("新功能", "New"),
                s("行页今天组的卡片（列表展开区也一样）多了一个红字的「跳过」按钮：点一下，这个任务今天就不做了，当场离开今天组，到它下一次出现的那一组还能找到；正在计时或暂停中的任务不显示这个按钮",
                  "Cards in the Today group (and the expanded list rows) gain a red Skip button: tap it and the task is done for today — it leaves the Today group at once and stays findable in the group of its next occurrence. Tasks being timed or paused don't show it"),
                s("删除换成红色垃圾桶图标，点一下就删、不再弹确认框；删完页面底部会浮出一条「已删除『任务名』」加「撤销」，6 秒内点撤销就能把刚删的任务找回；连着删几件时，只有最近删的那一件能撤销",
                  "Delete is now a red trash-can icon and deletes immediately, no confirmation dialog. A bar appears at the bottom — Deleted 'task name' with an Undo button — for 6 seconds; tap Undo to bring the task back. If you delete several in a row, only the most recent one can be undone")));
        e22900.add(new Group(s("说明", "Notes"),
                s("撤销只找回任务本身：删任务时一并解除的「知」关联不会跟着恢复；需要的话到知页重新关联",
                  "Undo restores the task itself only: Zhi links removed along with the deletion are not reconnected — relink from the Zhi page if needed")));
        e22900.why = s("跳过今天还要绕路去别的页面、删除又要多点一次确认，都太慢；今天组里顺手就能跳过，删错了 6 秒内还能反悔",
                "Skipping today used to mean detouring to another page, and deleting took an extra confirmation tap. Now skipping is right there in the Today group, and a mistaken delete can be undone within 6 seconds");
        e22900.tryIt = s("打开行页今天组：随便找一张卡点红字「跳过」，它应该当场离开今天组（每日任务到明天组还能找到）；再点一张卡右边的红色垃圾桶，卡片立刻消失、底部浮出撤销条，趁 6 秒内点「撤销」，任务应回到原位；再删一件别管它，等撤销条自己消失",
                "In the Today group, tap the red Skip on any card — it should leave Today at once (a daily task shows up under Tomorrow). Then tap the red trash can on another card: it vanishes, an undo bar appears at the bottom — tap Undo within 6 seconds and the task returns. Delete once more and just watch the bar expire");
        out.add(e22900);

        Entry e22800 = new Entry("v2.28.0", "2026-12-21");
        e22800.add(new Group(s("新功能", "New"),
                s("行页的任务按「今天／明天／本周／以后」分成四组：默认只展开今天，其他组收起来，点组头才展开；每组展开还是收起会记住，下次打开还是你留下的样子",
                  "The task list is grouped into Today / Tomorrow / This week / Later. Only Today is expanded by default; tap a group header to open the rest. Each group remembers whether you left it open or folded"),
                s("什么时候有，就在什么时候能看到：重复任务在它会出现的那一组里都有一份，但同一组里只出现一次；今天跳过或做完的任务不再留在今天组，到它下一次该出现的那一组就能找到它",
                  "A task shows wherever it occurs: a repeating task appears once in every group it occurs in, never twice in the same group. Tasks you skip or finish today leave the Today group and can be found in the group of their next occurrence")));
        e22800.add(new Group(s("改进", "Improved"),
                s("卡片视图压扁了：按钮、标签和卡片本身都更扁更紧凑，一屏能看下更多，字号没有变小；列表和便签视图保持原样，便签不分组",
                  "The card view is flatter: buttons, chips and the cards themselves are slimmer and more compact, so more fits on screen — type size unchanged. The list and note views are untouched, and notes stay ungrouped")));
        e22800.why = s("任务一多，今天真正要做的事就被明天和以后的事淹住了；先只看见今天，其他先收起来，要看再展开",
                "With many tasks, what today actually needs drowns in tomorrow's and later's. See today first; the rest stays folded until you want it");
        e22800.tryIt = s("打开行页：默认应该只展开今天；点开「明天」组头看看明天的事，再收回去；把一个每日任务点跳过，它会从今天组消失、到明天组能找到；最后切到卡片视图，看卡片是不是明显变扁了",
                "Open the task list: only Today should be expanded. Open the Tomorrow header and fold it back. Skip a daily task — it leaves Today and shows up under Tomorrow. Then switch to the card view and check the cards feel flatter");
        out.add(e22800);

        Entry e22700 = new Entry("v2.27.0", "2026-12-21");
        e22700.add(new Group(s("新功能", "New"),
                s("任务可以勾「不需要监测分神」：编辑任务时在「分神监测」一节勾上，这个任务计时中不再弹问询、不盖屏、不巡查；专注规则和软件名单都还在、只是暂不生效，取消勾选原样恢复",
                  "A task can now opt out of distraction watching: tick 'No distraction watch' in the task editor and, while it runs, there are no prompts, no cover screens and no patrols. Focus rules and app lists stay configured, just paused, and unticking restores them as they were"),
                s("正计时的任务也能改：把正在跑的任务改成免监测，保存后立刻解除在身的盖屏和问询，不用先停表",
                  "You can change it mid-timer too: switching the running task to no-watch lifts any cover screen or prompt already up, right away, without stopping the timer first")));
        e22700.add(new Group(s("修复", "Fixed"),
                s("盖屏页的申诉死循环修了：申诉区现在能上下滚动，点开就聚焦、弹键盘写原因；从大窗点「这是误判」直接进申诉态，不用再点一次；写了一半被切走，草稿还在",
                  "The block-screen appeal loop is fixed: the appeal area scrolls now, opens focused with the keyboard up; tapping 'False alarm' on the big overlay goes straight into the appeal form instead of making you tap again; a half-written explanation survives being switched away"),
                s("AI 复核连不上时不再干等：没网、或刚失败过，直接给跳过钮；其余情况 8 秒还没回就作罢，再等 2 秒就能跳过；申诉放行后，同一软件在本次计时内盖屏和问询都不再来",
                  "When the AI review is unreachable there is no more long wait: offline, or right after a recent failure, the skip button appears at once; otherwise an 8-second timeout applies and skipping opens after 2 more seconds. Once an appeal is granted, that app is left alone — no covers, no prompts — for the rest of this session")));
        e22700.add(new Group(s("说明", "Notes"),
                s("免监测只留一条底线：黄图检测照常跑（只在这台手机本地判，不上云端），真撞上黄图照常记录和处置；其余监测全停",
                  "One bottom line stays on even for no-watch tasks: explicit-image detection keeps running, judged locally on this phone only, nothing uploaded — a real hit is still recorded and handled as before. Everything else is off"),
                s("这个开关先在本机生效，换手机的云端同步等服务恢复后自动补上，不用你再操作",
                  "The switch takes effect on this phone immediately; cross-device cloud sync for it follows automatically once the service is back, nothing for you to do")));
        e22700.why = s("有些任务本来就要用微信、用浏览器办事，被自己的守卫拦住反而办不成事；申诉是给误判留的出口，出口自己卡死就成了困局——这一版把开关交回你手里，也把出口修通",
                "Some tasks are done inside WeChat or a browser, and being blocked by your own guard defeats the task itself; an appeal is the exit for false alarms, and an exit that jams shut becomes a trap. This release hands the switch back to you and unjams the exit");
        e22700.tryIt = s("编辑一个要回微信消息的任务，勾上「不需要监测分神」再开始计时，去微信里正常打字回复，应该全程不被盖屏；再故意触发一次盖屏，点「这是误判」，看能不能一次点到输入框、写完提交",
                "Edit a task that involves replying on WeChat, tick 'No distraction watch', start it and type a reply — no cover screen should appear. Then trigger a block on purpose and tap 'False alarm': you should land in the explanation box in one tap and be able to finish and submit");
        out.add(e22700);

        Entry e22600 = new Entry("v2.26.0", "2026-12-14");
        e22600.add(new Group(s("新功能", "New"),
                s("「知」的笔记能贴照片了：原则、问题、人物，每一条都能加照片（拍照或从相册选，每条最多 9 张），照片排在正文下方，点开全屏看、左右滑切换",
                  "Notes in Zhi can hold photos now: every principle, question and person entry can carry photos (camera or gallery, up to 9 per entry), shown under the text — tap to view full screen and swipe between them"),
                s("删照片直接在照片上操作；整条笔记删掉时，它的照片跟着一起删",
                  "Delete a photo right where it sits; deleting the whole entry removes its photos with it")));
        e22600.add(new Group(s("说明", "Notes"),
                s("照片会自动压缩后存到云端（只传压缩版，原图留在你手机相册里），换手机登录同一个账号就能看到；没网时先存手机里，有网自动补传，不丢图",
                  "Photos are compressed and stored in the cloud (only the compressed copy is uploaded; originals stay in your gallery), so a new phone on the same account sees them. Offline, they wait on the phone and upload automatically once back online")));
        e22600.why = s("手写笔记、课堂板书、人物照片，光靠文字记不全——拍下来贴进对应的那一条，以后翻笔记时图文都在",
                "Handwritten notes, blackboard shots and people's faces do not fit in text alone — snap them into the entry they belong to, and words and pictures stay together");
        e22600.tryIt = s("打开「知」，开任意一条原则或人物，拉到正文下方点「＋」加一张照片；再点缩略图进全屏，左右滑看下一张",
                "Open Zhi, open any principle or person, scroll below the text and tap + to add a photo; then tap a thumbnail for full screen and swipe");
        out.add(e22600);

        Entry e22500 = new Entry("v2.25.0", "2026-12-13");
        e22500.add(new Group(s("新功能", "New"),
                s("结束难度：每个任务可以选轻、中、重、不定四档，定任务的时候就把「到点能加多少」定死——重：到点直接停表结束；中：每天可加 2 次，第 1 次最多加原计划的一半、第 2 次最多四分之一；轻：次数和每次上限由一份全局设置定（默认 3 次、不限量），在设置页「结束难度」里改",
                  "End difficulty: every task gets a tier — Light, Medium, Strict or Open — so how much you may extend is decided when you plan, not when the timer rings. Strict stops the timer on the dot; Medium allows 2 extensions a day, the first up to half the plan, the second up to a quarter; Light follows one global setting (default 3 times, unlimited each), editable in Settings"),
                s("不定型：时长估不准的任务（上课拖堂、改 bug）只给一个大致时间，时间内不打扰；到点只给一个安静的全屏页（不响铃、不长震，熄屏只震一下），加多少你自选；过了大致时间，守卫照常替你看有没有分神，被判分神要写解释给 AI 判",
                  "Open tier: for tasks whose length nobody can know (a class running over, a stubborn bug) give a rough time only — no disturbance inside it; at the rough time a quiet full-screen page appears (no ringing, no long vibration, one short buzz if the screen is off) and you pick how much longer; past the rough time the guard watches for drifting as usual, and appeals need a written explanation judged by AI"),
                s("加时统一流程：不管从哪个页面加时，都先过动机门、说一句下一步，再按这个任务今天还剩的次数和上限选时长；次数按云端事件账算，手机和 Mac 同一份，切走再切回、暂停恢复，三个数都不变",
                  "One extension flow everywhere: motive gate first, one sentence on the next step, then pick a length within today's remaining count and cap for that task. Counts come from the shared cloud event ledger — phone and Mac read the same numbers, and switching away, pausing or resuming changes nothing")));
        e22500.add(new Group(s("改进", "Improved"),
                s("同日重开只能接着剩余：今天的计划和加时都用完时，这个任务当天不能再开始，会直接告诉你；想放宽档位（比如把重改成轻），当天已经计过时的任务要先过 AI 把关门，收紧随时可以",
                  "Restarting the same day resumes from what is left: once today's plan plus extensions are used up, the task cannot start again that day and tells you so. Loosening a tier (say Strict to Light) on a task already timed today must pass the AI gate first; tightening is always free"),
                s("计时中不能再把计划时长改大：以前到点后改大计划能把结束页收回去接着计，等于绕过加时——现在改大不生效，改小可以，加时请走上面的统一流程",
                  "The plan can no longer be enlarged mid-timer: enlarging it after the end page appeared used to dismiss the page and keep counting, bypassing extension limits — enlarging now does nothing, shrinking still works, and extending goes through the unified flow above")));
        e22500.why = s("让「定任务时清醒的我」管住「到点时停不下来的我」——规则提前定好，到点照章办事",
                "Let the clear-headed self who plans the task govern the self who cannot stop when time is up — rules set in advance, followed on the dot");
        e22500.tryIt = s("编辑一个任务，把结束难度设成「重」，开始后在测试者模式里用「立刻到点」试一次：到点直接停表、没有加时入口；再把「上课」设成不定、大致时间填短一点，到点看安静页，选还在做、过门继续",
                "Edit a task, set its tier to Strict, start it and use End now in tester mode: it stops on the dot with no extension entry. Then set a class to Open with a short rough time and watch the quiet page arrive; choose Still working and pass the gate to keep going");
        out.add(e22500);

        Entry e22410 = new Entry("v2.24.1", "2026-12-12");
        e22410.add(new Group(s("修复", "Fixed"),
                s("修好「到点睡觉」和「一次只看一个」悄悄失效的根子：守卫在后台线程里误动了悬浮窗界面、把整个进程崩掉；进程一崩，系统就把无障碍服务记成出过问题、不再自动拉起——设置里看着开着，其实没在跑。现在守卫线程不再直接动界面，处理每一帧多加一层兜底，出错只丢这一帧、记一条非致命报错，服务继续活着",
                  "Fixed the root cause that silently killed Bedtime lock and One video at a time: the guard touched overlay UI from its background thread and crashed the whole process; once the process crashes, Android marks the accessibility service as crashed and never rebinds it — it still looks on in Settings but is not running. The guard thread no longer touches UI directly, and each frame is handled behind a safety net: an error drops that frame, records a non-fatal report, and the service stays alive"),
                s("顺带修了两个同类崩溃：主页统计和闹钟重排遍历任务表时，同步线程同时在改表、会把进程崩掉——现在都先拿一份快照再遍历",
                  "Also fixed two crashes of the same kind: the home stats and the alarm rescheduler iterated the task list while the sync thread was mutating it and could crash the process — both now iterate a snapshot")));
        e22410.add(new Group(s("新功能", "New"),
                s("无障碍健康检查：打开知行时若发现「到点睡觉」或「一次只看一个」开着、无障碍在设置里也开着、却没在运行，会弹一次提醒，点一下就去设置里把它关了再开、恢复过来",
                  "Accessibility health check: when KnowDo opens, if Bedtime lock or One video at a time is on and the accessibility service is enabled in Settings but not actually running, a one-time dialog offers a button to the accessibility settings so you can toggle it off and on to revive it"),
                s("测试者模式加了本版测试清单：悬浮小圆点展开就是这一版要试的条目，每条可打勾或打叉、写一句备注，结果自动存云端；睡觉锁的条目带快进按钮，白天也能试",
                  "Tester mode gains this version's test checklist: the floating bubble expands into the items to try for this build, each can be marked pass or fail with a one-line note, and results are saved to the cloud; bedtime items carry a fast-forward button so they can be tested in the daytime")));
        e22410.why = s("让守约的工具先保证自己不倒下——真倒下了也要出声，不许悄悄失效",
                "The tool that keeps your pledges must first keep itself standing — and if it falls, it must say so, never fail silently");
        e22410.tryIt = s("装上后先打开一次知行：若弹出去设置恢复无障碍的提醒，照着关了再开；今晚开着「到点睡觉」，看 22:30 问卡来不来、到点锁不锁",
                "After installing, open KnowDo once: if the dialog offers to revive the accessibility service in Settings, toggle it off and on there; tonight keep Bedtime lock on and check whether the 22:30 ask card comes and the lock engages on time");
        out.add(e22410);

        Entry e22400 = new Entry("v2.24.0", "2026-12-11");
        e22400.add(new Group(s("新功能", "New"),
                s("锁定中想松开约束多了一道门：关掉「到点睡觉」、或把某个软件改成放行，先写一句理由给小王阳明看——他认可就放行；宽松档（默认）他不认可你也可以坚持，但会记进账本；严格档他不认可就关不掉；断网或他不应答时退回老办法：写理由＋等 30 秒",
                  "Loosening a lock now passes a gate: to turn off Bedtime lock mid-lock, or to allow an app, first write a one-line reason for Xiao Wang Yangming — if he accepts, it passes; in lenient mode (the default) you may insist even if he declines, and the insistence is written into the ledger; in strict mode his no is final; offline or no answer falls back to the old way: a reason plus a 30-second wait"),
                s("心法页多了严格度开关和软件分类：软件分成放行、微信、普通三类，睡觉锁定时只有放行的能打开；分类先自动分一遍（只把软件名发给 AI 判断，不发包名、不发使用记录，AI 不应答就全按普通），你在分类页随时能改，改动会记进账本",
                  "The mind-rules page gains a strictness switch and app categories: apps are grouped into allowed, WeChat, and normal, and during the bedtime lock only allowed ones open; a first pass classifies automatically (only app names are sent to the AI — no package names, no usage records — and if the AI does not answer everything counts as normal), and you can change any of them on the category page, with changes written into the ledger")));
        e22400.add(new Group(s("改进", "Improved"),
                s("「一次只看一个」改成看标题认新视频：标题只在手机里当场比对、立刻变成校验码，原文不存、不传、不记；认不出标题时改成 300 秒没问过再问",
                  "One video at a time now spots a new video by its title: the title is compared on the phone only and turned into a checksum at once — the original text is never stored, sent, or logged; when no title can be read, it asks again after 300 seconds without asking"),
                s("「到点睡觉」放行名单补上各厂商自带的时钟和电话（只认系统预装的，第三方软件冒充不了）；填问卡时微信页面抖动不再把卡冲掉",
                  "Bedtime lock now also lets through each maker's own clock and phone apps (system-preinstalled only, so third-party apps cannot fake it); and the ask card no longer vanishes when the WeChat page shifts while you are typing"),
                s("心法引擎的感知层共用一份前台记录，睡觉锁的判定抽成纯函数并配了单元测试，后面的心法都走这套",
                  "The engine sensing layer now keeps one shared record of the foreground app, and the bedtime decision is a pure function with unit tests; later mind-rules will all run on this")));
        e22400.why = s("让锁既守得住、又讲道理——松开约束之前，先跟当初立约的那个自己说句话；同时把认视频、认软件的本事做扎实",
                "To keep the lock firm but reasonable — before loosening a rule, say a word to the self who made the pledge; and to make recognising videos and apps solid");
        e22400.tryIt = s("今晚开着「到点睡觉」，锁定中试着关掉它，看那道跟 AI 说理由的门走不走得通；再去心法页的软件分类里，把一个常用软件改成放行，看锁定时它能不能打开",
                "Tonight, with Bedtime lock on, try turning it off mid-lock and see how the say-your-reason-to-the-AI gate feels; then open the app categories on the mind-rules page, set an app you use often to allowed, and check whether it opens during the lock");
        out.add(e22400);

        Entry e22300 = new Entry("v2.23.0", "2026-12-10");
        e22300.add(new Group(s("新功能", "New"),
                s("心法「到点睡觉」接上真触发：晚上 22:30 弹卡问你今晚几点睡，到点再确认一次、可以改一次，之后全屏盖住其他软件，只放行微信聊天与通话、电话和时钟，直到早上你定的解锁时间；默认是关的，在心法页打开才生效",
                  "Bedtime lock is live: at 22:30 a card asks when you will sleep tonight; at that time it confirms once more and you may change it once, then it covers other apps full screen — only WeChat chats and calls, phone and clock apps pass — until your morning unlock time; it is off by default, turn it on from the mind-rules page"),
                s("锁定中真要关也有路：点关闭要写一句理由、再等 30 秒才能确认，关掉这件事会记进账本",
                  "There is a way out during the lock: turning it off asks for a one-line reason and a 30-second wait before it confirms, and the escape is written into the ledger"),
                s("心法「一次只看一个」接上真触发：在微信视频号、公众号里看视频，每看完一个先弹卡问一句「这个对我重要吗」，看太久或连着「只是看看」会升级提醒；同样默认关，在心法页打开才生效",
                  "One video at a time is live: in WeChat Channels and articles, after each video a card asks whether it mattered to you; longer sessions or repeated just-looking escalate the reminder; also off by default, turn it on from the mind-rules page"),
                s("聊天里要改或删的任务对不上号时，小王阳明会给一份点选清单，点一下就知道是哪件，不再靠猜",
                  "When a chat request to change or delete a task matches nothing clearly, he now shows a tap-to-pick list of candidates instead of guessing")));
        e22300.add(new Group(s("改进", "Improved"),
                s("心法引擎换了新地基：几条心法共用一本只追加的账本、一个心跳和一个仲裁层，谁先提醒、谁让位有统一规矩，后面的心法都走这套",
                  "The mind-rules share a new engine foundation: one append-only ledger, one heartbeat and one arbiter that decides who speaks first and who yields; later rules will all run on it"),
                s("离线意图的文法改成由同一份结构定义自动生成，和云端任务 Agent 共用一份契约；默认仍走旧文法，行为不变",
                  "The offline intent grammar is now generated from the same schema the cloud task agent uses, so both share one contract; the default still runs the old grammar, so behavior is unchanged")));
        e22300.why = s("把「到点睡觉、一次只看一个」从纸面心法变成真能出手的约束，同时留得出得来的逃生口——锁得住，也关得掉",
                "To make bedtime and one-video rules act for real instead of sitting on paper — with an escape hatch that works: firm enough to hold, possible to leave");
        e22300.tryIt = s("今晚去心法页把「到点睡觉」打开，看 22:30 问卡是否出现、到你定的时间是否盖屏；再试一次锁定中关掉它，看写理由加等 30 秒的流程顺不顺",
                "Tonight, turn on Bedtime lock from the mind-rules page; check the 22:30 ask card and the full-screen cover at your chosen time; then try turning it off mid-lock and see how the reason-plus-30-seconds escape feels");
        out.add(e22300);

        Entry e22200 = new Entry("v2.22.0", "2026-12-06");
        e22200.add(new Group(s("新功能", "New"),
                s("后台多了分神巡查：有任务在跑、守卫开着时，它每半小时回看一次你的活动流水——近半小时主线占比不到一半，或半小时里被判分神两段以上，就判定你在分神",
                  "A background drift patrol is in: while a task is running and the guard is on, it looks back over your activity stream every half hour — if less than half of the last half hour was on the main line, or two or more segments in that half hour were judged drifting, it counts you as distracted"),
                s("判定分神就弹出 99% 大窗，话不写死——小王阳明结合你刚才的活动小结和当前任务自己说，一到三句；没网或生成失败时，才显示心法里的那句固定提醒",
                  "When it fires, a 99% big window pops up and the words are not canned — Xiao Wang Yangming speaks for himself in one to three sentences, from your recent activity summary and your current task; only with no network or a failed generation does it show the fixed line from the mind-rule"),
                s("弹窗留两个出口：「我在做正事」按申诉放行处理并记一笔，「知道了」记一次分神自检；弹过一次至少隔一小时才再弹，夜里 23 点到早上 6 点不弹",
                  "The window leaves two exits: I am doing the right thing is handled as an appeal and logged as one, Got it logs a distraction self-check; once it has popped, at least an hour passes before it can pop again, and it never pops between 23:00 and 06:00"),
                s("聊天时小王阳明能看到你的活动小结了：近半小时、近一小时和今天早些时候三档，外加今天的主线占比；滑出三小时窗口的活动会先在本地浓缩成小时小结，只存手机、不上云",
                  "In chat he can now see your activity summary: the last half hour, the last hour and earlier today, plus today's main-line share; activity sliding out of the three-hour window is first condensed on-device into hourly summaries, stored on the phone only, never uploaded"),
                s("心法「分神提醒」接上真触发：巡查每轮先看这条心法开没开、正文是什么，你改了正文他的话就跟着走，关了就不弹；这条心法的编辑页多了一个启用开关",
                  "The Distraction reminder mind-rule is wired to a real trigger: each patrol round first checks whether the rule is on and what its text currently says — edit the text and his words follow it, turn it off and nothing pops; the rule's edit page gains an enable switch")));
        e22200.why = s("用户要 AI 能看见他一天的活动、发现分神主动拉他回修身，而不是等他自己发现",
                "The user wants the AI to see his day's activity and, when it spots drifting, pull him back to cultivation on its own — instead of waiting for him to notice himself");
        e22200.tryIt = s("正常用手机半小时，分神过线时看大窗是否弹出、话是否对得上你刚才在干的事；再打开聊天问他「我今天都在干什么」，看他答得对不对",
                "Use the phone normally for half an hour; when you drift past the line, check that the big window pops up and its words match what you were actually doing; then open a chat and ask him what you have been doing today, and see whether he gets it right");
        out.add(e22200);

        Entry e22101 = new Entry("v2.21.1", "2026-12-05");
        e22101.add(new Group(s("修复", "Fixed"),
                s("聊天建任务换新通道——判成要动任务的话先走结构化任务 Agent 出卡，出不了卡会自动退回原来的聊天方式，不再出现说了没反应",
                  "Creating tasks in chat goes through a new channel: anything that reads as a task action first goes to a structured task agent that returns a proper proposal card, and if no card can be produced it falls back to the previous chat path automatically — no more saying it and hearing nothing back"),
                s("要改或删的任务找不到时，小王阳明会反问一句是哪件，不乱猜",
                  "When the task you want to change or delete cannot be found, Xiao Wang Yangming asks which one you mean instead of guessing"),
                s("删除任务收紧，必须明确指到哪一件才出卡",
                  "Deleting a task is stricter now: a card is only produced when the exact task is clearly identified")));
        e22101.why = s("之前聊天里建任务会偶发不出卡、说了跟没说一样，这版从协议层把出卡做扎实",
                "Creating tasks in chat used to fail silently now and then — said, and nothing happened; this release makes card production solid at the protocol level");
        e22101.tryIt = s("在任意聊天里说「帮我新建一个任务：明早九点跑步 30 分钟」，看是否直接出提案卡；再对着某个任务说「给它加 15 分钟」试改时长",
                "In any chat, say create a new task for me: run tomorrow at 9 for 30 minutes, and watch for a proposal card right away; then, on some task, say add 15 minutes to it and try changing its duration");
        out.add(e22101);

        Entry e22100 = new Entry("v2.21.0", "2026-12-04");
        e22100.add(new Group(s("新功能", "New"),
                s("任务到点弹出的检查页，整页变成了一个聊天室：在聊哪个任务写在最上面，聊天记录全都在、能一直往上翻；加时钮排在输入框上方（点之前照旧先问一句动机），红色大钮「做完了，做下一个任务」钉在最下面",
                  "The task-end check page is now a full chat room: the task you are talking about is named at the top, the whole chat history is there and scrolls all the way back; the extend buttons sit in a row above the input box (still asking the motive question first, as before), and the big red Done, next task button is pinned at the bottom"),
                s("在检查页聊天里说人话就能办事：说「开始 写家书」就真的切过去开始计时，还会留一张撤销卡给你反悔；说想换个任务，聊天里会摆出任务清单，点哪个开哪个；AI 自己提的建议照旧先出提案卡，你点应用才生效",
                  "In the check-page chat you can just say things in plain words: say start writing the family letter and it really switches over and starts timing, leaving an undo card in case you change your mind; say you want to switch tasks and a task list appears in the chat — tap one to start it; suggestions the AI makes on its own still come as proposal cards that only apply when you tap"),
                s("办成即退场：加时成功或者新任务开始，检查页自己消失，你落回正在跑的任务，聊天转到悬浮窗里接着聊同一场；在悬浮窗里把消息拉到顶再使劲拉，先补本场更早的消息，再拉出之前的对话（先是今天的），点一张卡就进那一场接着聊，左上有「回到当前对话」可以回来",
                  "Once it is done, the page leaves on its own: a successful extend or a newly started task dismisses the check page, you land back on the running task, and the chat continues in the floating window on the same session; in the floating window, pull the messages to the top and keep pulling — first the earlier messages of this session load, then cards of previous chats appear (today first), tap a card to enter that chat and keep talking, with a back-to-current entry at the top"),
                s("离线意图小样：没网时在检查页说「加 10 分钟」「开始 XX」「做完了」这类明确的话，本地就能办，不用等网络；听不懂的话先替你记下来，联网后接着聊；让它能听懂更多说法的小模型随后在「模型管理」里开放下载，约 1.1GB、只在 Wi-Fi 下下载",
                  "Offline intent, first sample: with no connection, plain clear phrases in the check page — add 10 minutes, start X, done — are handled on-device with no network at all; anything it cannot understand is kept for you and sent when you are back online; the small model that understands a wider range of phrasing will open for download in Model Manager later, about 1.1 GB, Wi-Fi only")));
        e22100.why = s("你定的规矩：知行里所有提示页以后都拼成聊天室的样子，检查页是第一个落地的；到点那一刻你只想说一句话就把事办了，不想在一排按钮里找来找去；书院里没网的时候也不该哑火，所以先把本地能听懂的部分做出来",
                "Your rule: every prompt page in KnowDo becomes a chat room from now on, and the check page is the first to land; at the moment a task ends you want to just say one sentence and have it done, not hunt through rows of buttons; and when there is no signal at the academy it should not go mute, so the on-device understanding ships first");
        e22100.tryIt = s("等一个任务到点进检查页，直接在输入框打「开始 写家书」（换成你自己的任务名）：应看到那个任务开始计时、检查页消失、悬浮窗里接着是同一场对话，卡上有「撤销切换」可以反悔；再打开悬浮窗，把消息拉到顶再拉：先补更早的消息，再拉出今天之前的对话卡，点一张进去，左上有「回到当前对话」",
                "When a task ends and the check page opens, type start writing the family letter in the input box (use one of your own task names): that task should start timing, the check page should disappear, and the floating window should continue the same chat, with an undo-switch card if you change your mind; then open the floating window and pull the messages to the top and beyond: earlier messages load first, then today's earlier chat cards — tap one to enter it, and use back to current chat at the top to return");
        out.add(e22100);

        Entry e22000 = new Entry("v2.20.0", "2026-12-04");
        e22000.add(new Group(s("新功能", "New"),
                s("行页多了第三个视图「便签」：整页就是一页渲染好的文档，没有卡片、没有分隔线——任务是带勾选框的文本行，行首一个圆钮点下去直接开始计时，必做的任务是朱砂红，时长是行尾一个淡色小字；中间可以起标题分段，也可以写留给自己的话，那些话不是任务、不计时、不进统计",
                  "The Act page gains a third view, Note: the whole page is one rendered document with no cards and no dividers — a task is a text line with a checkbox, a round button at the line head starts its timer with one tap, must-do tasks are vermilion, the duration sits at the line end as small pale text; headings can split the page into sections and you can write notes to yourself between tasks, and those lines are not tasks — untimed and uncounted"),
                s("点页面任意一处，同一页就地变回文档原文、像写文档一样改：回车新起一行默认就是一个任务，行尾用方括号写 [必] 和 [30分]，空行按一下删除就变回纯文字；写完一行另起一行时，AI 会顺手把上一行整理成一句标准说法；编辑时选字、复制、剪切、粘贴、全选都是系统那一套，和聊天框一个标准",
                  "Tap anywhere on the page and the same page turns back into its source text to edit like a document: Enter starts a new line that is a task by default, priority and duration go in brackets at the line end, and deleting the prefix on an empty line turns it back into plain text; when you finish a line and start the next, AI tidies the line you left into a standard task title; selecting, copying, cutting, pasting and select-all use the standard system editing set, the same standard as the chat box")));
        e22000.add(new Group(s("改进", "Improved"),
                s("三个视图（卡片、列表、便签）切到哪个就一直停在哪个，关掉重开也不变；第一次装这个软件，行页默认就是便签这个最简单的样子",
                  "Whichever of the three views (Cards, List, Note) you switch to stays selected, across restarts too; on a fresh install the Act page opens in Note, the simplest of the three")));
        e22000.why = s("你想把行页变成一个笔记本：一页看全所有的任务和要紧信息，编辑起来像改一篇文章一样顺手，还能在任务中间写提示自己的话；卡片和列表都做不到这种一页纸的手感，所以照你点过头的样子做了这个便签视图，文档归文档、任务本体还是原来那一份，不另起一本账",
                "You wanted the Act page to work like a notebook: every task and the important bits on one page, editing as smooth as revising a document, and room to write reminders to yourself between tasks; neither cards nor the list give that one-sheet feel, so this Note view follows the mockups you approved — the document is the document, and tasks stay single-sourced in the same task store with no second ledger");
        e22000.tryIt = s("到行页点右上角的「便签」：应看到一页文档式的任务。点一行最前面的圆钮：那个任务开始计时。点方框：任务完成、划线变淡。再点页面空白处：整页变回原文，写一行新任务、按回车，看上一行被整理成标准说法，点右上角「完成」退回文档的样子。最后切到卡片再切回来：视图选择应被记住",
                "On the Act page tap Note at the top right: you should see your tasks as one document. Tap the round button at a line head: that task starts timing. Tap the checkbox: the task completes, struck through and faded. Then tap a blank spot: the whole page turns into its source text — write a new task line, press Enter and watch the previous line get tidied into a standard title, then tap Done at the top right to return to the document. Finally switch to Cards and back: your view choice should be remembered");
        out.add(e22000);

        Entry e21900 = new Entry("v2.19.0", "2026-12-04");
        e21900.add(new Group(s("新功能", "New"),
                s("点一下自己发出去的消息，原文会回到下面的输入框里、光标停在最后，改一改就能当新的一条重新发出去；原来那条留着不动，历史也不改",
                  "Tap a message you sent and its original text lands back in the input box with the cursor at the end — edit it and send it as a new message; the original stays put and history is untouched"),
                s("聊天里的文字能好好选了：输入框长按就是普通聊天软件那套，复制、剪切、全选、粘贴和选择手柄都在；AI 的回复轻点弹复制、长按整条选中还能拖手柄改选区，主页面和大号悬浮窗里都一样",
                  "Text in chat is properly selectable now: long-press in the input box brings the standard editing set — copy, cut, select all, paste and selection handles; an AI reply copies from the tap popup and long-press selects the whole message with draggable handles, in the main pages and in the big floating window alike")));
        e21900.add(new Group(s("改进", "Improved"),
                s("复制变干净了：点复制只有内容本身，不再夹带任务名这些背景信息；悬浮窗笔记区和任务编辑页的「复制」钮以前复制出整份任务信息，现在只复制框里写的字",
                  "Copy is clean now: copying gives you the content itself with no task names or other background wrapped around it; the Copy buttons over the floating-window note area and the task editor used to copy the whole task info sheet and now copy just the words in the box"),
                s("悬浮窗里写笔记不再被打断：同步刷新不会再冲掉正在写的光标和选区，进编辑状态时长按选字也不会被半路的窗口调整打断",
                  "Writing notes in the floating window is no longer interrupted: sync refreshes stop wiping the cursor and selection mid-edit, and long-press selection is not broken up by window adjustments on the way into edit mode")));
        e21900.why = s("你在电话里把聊天编辑这五条一条条说清：编辑框要能像普通聊天框那样选字复制，AI 的消息轻点能复制、长按能选，自己发的消息点一下就能拿回来改，复制只复制正文、不要背景信息，大号悬浮窗的「聊一聊」留着不动；大窗里选不了字、复制夹带整份任务信息，是你 11 月 20 号就提过的问题，这次一并收口",
                "On the call you spelled out five things for chat editing: the input box should select and copy text like any normal chat box, AI replies should copy on tap and select on long-press, a message you sent should come back for editing with one tap, copying should carry the content only with no background attached, and the big floating window's Chat button stays as it is; text that could not be selected in the big window and copies that dragged a whole task sheet along were first raised on Nov 20, and this release closes both");
        e21900.tryIt = s("随便发一条消息，再点它一下：应回到输入框里、能改、改完点发送是新的一条。在输入框里长按：应出现复制、剪切、全选、粘贴。长按一条 AI 回复：应整条选中、能拖手柄。再打开悬浮窗写两行笔记点「复制」，到别处粘贴：应只有笔记那几行字。最后点悬浮窗的「聊一聊」：大窗照常打开",
                "Send any message, then tap it: it should be back in the input box, editable, and sending makes a new message. Long-press in the input box: copy, cut, select all and paste should appear. Long-press an AI reply: the whole message selects and the handles drag. Then write two lines in the floating-window note area, tap Copy and paste somewhere: only those lines should come out. Finally tap the floating window's Chat button: the big window opens as before");
        out.add(e21900);

        Entry e21800 = new Entry("v2.18.0", "2026-12-04");
        e21800.add(new Group(s("新功能", "New"),
                s("新版下载好后的安装提示框换了样子：顶部写清这一版更新了什么，下面一行对照「当前版本 → 待安装」把两个版本号标得明明白白，再往下还能翻过去 5 次的更新内容，装不装当场就能掂量",
                  "The install prompt that appears once a new version has downloaded is rebuilt: the top spells out what this version changes, a comparison line marks out the current version against the one to install, and the last 5 updates follow below — decide on the spot whether to install")));
        e21800.add(new Group(s("改进", "Improved"),
                s("点了「先不装」不再石沉大海：隔 24 小时它会再提醒一次，同一版本最多提醒 3 次；设置页的更新行也一直能点进去装",
                  "Tapping Later no longer makes it vanish for good: it asks again after 24 hours, at most 3 times for the same version, and the Updates row in Settings can always install it"),
                s("小王阳明的头像从圆形改成圆角方形：方形的动画帧完整显示，帽子两边的翅膀和朱砂簪子不再被圆边切掉一截",
                  "Little Wang Yangming's avatar is a rounded square now instead of a circle: the square animation frames show in full, and the hat wings and the vermilion pin are no longer sliced by a round edge")));
        e21800.why = s("你说弦歌那样下完自己弹、弹框里写清更新内容才方便；知行原来的弹框只有一句「已下载好」，点过先不装就再也不出现，清单里的本版说明发到了手机上也没人接。这次把说明接回来、把版本对照和过去 5 次更新一并摆进弹框，复弹的节奏也按你定的来；头像的圆边切图也是你指出的违和",
                "You pointed at how Xiange pops up on its own with the changes written in the box; KnowDo's prompt carried a single line, never came back after Later, and the per-version notes in the manifest reached the phone and were dropped unread. This release wires the notes back in, puts the version comparison and the last 5 updates in the same box, and re-prompts on the rhythm you set; the round crop slicing the avatar was the other eyesore you flagged");
        e21800.tryIt = s("看顶栏和点头像页的头像：应是圆角方形，帽翅和簪子完整不切边。再等下一版下载好后看安装弹框：顶部是新版的更新内容、对照行里「待安装」标着朱砂红、下面能翻过去 5 次更新；点「先不装」，把系统时间往后调一天再打开，弹框应再出现一次",
                "Look at the avatar in the top bar and on the profile page: it should be a rounded square with the hat wings and pin whole. Then, when the next version has downloaded, read the install prompt: the new version's changes on top, the to-install tag in vermilion on the comparison line, the last 5 updates below; tap Later, move the system clock a day ahead and reopen — the prompt should appear once more");
        out.add(e21800);

        Entry e21703 = new Entry("v2.17.3", "2026-12-04");
        e21703.add(new Group(s("改进", "Improved"),
                s("小王阳明待机动画按定版重做：眼睛睁得稍大一些、精神专注像在等你说话，嘴是合拢的微微笑；全程完全静止、没有呼吸起伏；约 13 秒只眨一次眼，一次约 0.4 秒、慢在睁开闭上的过渡里，闭眼只停一瞬",
                  "Little Wang Yangming's idle animation is redone to the approved final cut: eyes a touch wider, attentive as if waiting for you to speak, and a gentle closed-lip smile; he stays completely still with no breathing motion; in a loop of about 13 seconds he blinks just once, about 0.4 seconds with the slowness in the opening and closing, the eyes shut only for a moment")));
        e21703.why = s("上一版是剪接拼出来的，眨眼处有跳变；这次从一张定版底帧本身生成闭眼，全程同一张脸，不剪接、不拼段、也不靠拉长帧时长降速",
                "The last cut was spliced together and jumped at the blinks; this time the closed eyes are generated from one approved base frame itself — the same face throughout, no splicing, no stitched segments, no slowing by stretching frame durations");
        e21703.tryIt = s("打开软件看左上角小王阳明待机：应当全程安安静静不动，隔约 13 秒慢慢眨一次眼，眼睛精神、嘴角带一点合拢的微笑",
                "Open the app and watch Little Wang Yangming idle at the top left: he should stay perfectly still, blink slowly once about every 13 seconds, eyes bright and a slight closed-lip smile");
        out.add(e21703);

        Entry e21702 = new Entry("v2.17.2", "2026-12-02");
        e21702.add(new Group(s("改进", "Improved"),
                s("小王阳明待机动画重做：眨眼回到自然节奏，全帧播放不再卡顿",
                  "Little Wang Yangming's idle animation is redone: blinks are back to a natural rhythm and every frame plays, no more stutter")));
        e21702.why = s("上一版靠拉长每帧时间来降速，眨眼被拖得又慢又卡，这次按眨眼的自然时长重新剪辑",
                "The last version slowed the animation by stretching each frame's duration, which dragged every blink out slow and choppy; this time it is re-edited at the blink's natural length");
        e21702.tryIt = s("打开软件看左上角小王阳明待机时的眨眼：隔几秒自然眨一下，动作流畅",
                "Open the app and watch Little Wang Yangming's blinks while he idles at the top left: one natural blink every few seconds, moving smoothly");
        out.add(e21702);

        Entry e21701 = new Entry("v2.17.1", "2026-12-02");
        e21701.add(new Group(s("修复", "Fixed"),
                s("聊天出卡失败时，会把模型那次回复的原文存进手机本地日志，并标明坏在哪一类（没写完／格式坏了／对不上任务）；只存本地、不上云",
                  "When a chat proposal card fails to build, the model's reply is now kept in a local on-device log, tagged with which of the three ways it broke (left unfinished / malformed / aimed at no real task); local only, never uploaded")));
        e21701.why = s("以前失败原文当场就丢了，出事只能猜；先把证据留住",
                "The failed text used to be thrown away on the spot, leaving every incident a guessing game; keep the evidence first");
        e21701.tryIt = s("平时用起来没变化；下次再看到「这张卡没生成成功」，把情况告诉我，我按日志查原因",
                "Nothing changes in daily use; next time you see \u201cthe card could not be built\u201d, tell me and I will read the cause from the log");
        out.add(e21701);

        Entry e21700 = new Entry("v2.17.0", "2026-12-02");
        e21700.add(new Group(s("新功能", "New"),
                s("设置「提醒」页新添「熄屏时」一组，两个开关——允许声音（默认关）、允许震动（默认开）",
                  "Settings → Reminders gains a Screen off group with two switches — allow sound (off by default) and allow vibration (on by default)"),
                s("熄屏时普通提醒只震不出声，正在响的铃一熄屏立刻停",
                  "With the screen off, ordinary alerts vibrate only and stay silent, and a bell that is already ringing stops the moment the screen goes off"),
                s("任务自己设了「声音」的当闹钟用，不受这里管、照样响",
                  "A task you set to Sound yourself works as an alarm clock: this group does not govern it, and it rings as always")));
        e21700.why = s("熄屏时不想要声音、只要震动，但当闹钟用的任务必须能响",
                "No sound wanted with the screen off, vibration only — but a task serving as an alarm clock still has to ring");
        e21700.tryIt = s("设置→提醒→熄屏时，看两个开关；开个普通任务计时，熄屏等它结束，只震不响；铃响时按熄屏，声音立刻停；再给一个任务设「声音」闹钟，熄屏到点照样响",
                "Settings → Reminders → Screen off, and look at the two switches; start timing an ordinary task, turn the screen off and wait for it to end — vibration only, no sound; press the power button while a bell rings and the sound stops at once; then set a task's alarm to Sound and let it go off with the screen off — it rings as always");
        out.add(e21700);

        Entry e21600 = new Entry("v2.16.0", "2026-11-29");
        e21600.add(new Group(s("新功能", "New"),
                s("点头像不再直进设置，先见到小王阳明本人：大头像、名字和状态行，下面三签——档案、陪修、设置。档案签上是他的来历、他眼里的你、说话的规矩、他最常提醒你的一句话，再加上心法，全在同一页；陪修签列你立的规矩、他陪你一起守的四件事，每件都能暂停；设置签把常用入口收齐，旧设置一项不少，末行还有「全部设置」回原设置页",
                  "Tapping the avatar no longer drops you straight into Settings — you meet Xiao Wang Yangming first: a large avatar, his name and a status line, then three tabs: Profile, Companionship and Settings. The Profile tab holds his origin, how he sees you, his speaking rules and the one line he reminds you of most, with the mind-rules on the same page; the Companionship tab lists the rules you set and the four things he keeps alongside you, each pausable; the Settings tab gathers the common entries and loses nothing from the old settings, with a last row opening the full Settings page"),
                s("档案四格拼起来就是他跟你说话的规矩，而且是真的：改任意一格，聊天里他的口吻当场跟着变，不再是藏在代码里的写死话；点格子下方的「查看原文」，能看到组装好的完整规矩原文。心法从设置页搬到档案页，原先改过的内容原样保留",
                  "The four profile cells really are his speaking rules, not decoration: edit any cell and his tone in chat changes with it — the wording is no longer hard-coded out of sight. Tap View original under the cells to read the full assembled rules exactly as he receives them. The mind-rules moved from Settings into the Profile tab, with everything you had edited kept as it was"),
                s("陪修四件事里有两件是真接上的：暂停「睡眠补读」，睡眠没读全时就不再自动补读；暂停「晨间打卡」，晨间页打开不再自动起十分钟倒计时（页面照常能填）。晚间对今晚几点睡、每周复盘守卫误判这两件先把开关存好，触发在后面接",
                  "Two of the four companionship items are wired for real: pause sleep re-read and a half-synced night no longer tops itself up automatically; pause morning check-in and the morning page opens without starting the ten-minute countdown, the page itself still working as before. The evening bedtime check-in and the weekly guard-misjudgement review store their switches for now; their triggers land later")));
        e21600.why = s("让他是谁、陪你做什么，一页看清；四格拼起来就是他跟你说话的规矩，改格子即改他，不再是藏在代码里的写死话",
                "So who he is and what he keeps you company on fits on one page; the four cells are his speaking rules — edit a cell and you edit him, instead of words buried in code");
        e21600.tryIt = s("点头像→档案签改任意一格（比如给「说话的规矩」加一句「回答先给结论」），回聊聊问他一句，看口吻变没变；点格子下方的「查看原文」，应能找到刚改的那句；陪修签里把「睡眠补读」暂停，次日看睡眠数字还自不自动补全",
                "Tap the avatar, edit any Profile cell (add \"give the conclusion first\" to his speaking rules, say), then ask him something in chat and watch his tone change; tap View original under the cells and find the line you just edited; pause sleep re-read on the Companionship tab and check next morning whether the sleep numbers still top themselves up");
        out.add(e21600);

        Entry e21500 = new Entry("v2.15.0", "2026-11-29");
        e21500.add(new Group(s("改进", "Improved"),
                s("「行」页顶部统计合成一行：必做还剩 · 全部还剩 · 今天还剩，一眼看全；排超了行尾挂一个朱砂小标。以前顶上和卡片页头各有一套统计、口径不同数字对不上，现在只剩这一行",
                  "The Act page's header stats are one line now — must-do remaining · all remaining · today remaining — with a small vermilion overbooked tag at the end of the line when the plan overflows the day. The header and the card summary used to keep two sets of numbers that never agreed; now there is exactly one line"),
                s("筛选和卡片/列表切换并成一行，页面少占一行；卡片整体小了一号，按钮只剩两排：第一排是日期，第二排是重要性（一个下拉钮，只显当前档）、时长、完成、删除和开始；任务进行中开始钮变暂停、暂停中变继续，不再有占地方的大圆钮",
                  "The filter and the card/list switch share one row, and cards shrank a size: two button rows only — dates on the first; on the second, priority as a single dropdown showing just the current level, plus duration, done, delete and start. Start turns into pause while timing and resume while paused; the big round play button is gone"),
                s("点一张卡就地展开，任务的全部内容都在卡里直接改：标题、备注、说明、子任务增删改、截止日期、开始时间、提醒、提醒方式、情景、专注、重要性和重复，不用再跳去单独的编辑页来回跑",
                  "Tap a card and it expands in place into the full editor: title, note, description, subtasks (add, edit, delete), deadline, start time, reminder, reminder mode, contexts, focus settings, priority and repeat — everything edits right on the card, no more trips to a separate edit page"),
                s("昨天以前已完成的任务收进页面底部一条折叠条，平时根本不渲染，点开才逐日加载；行页打开和滑动都快了。今天已完成的任务照旧留在列表里",
                  "Tasks finished before today collapse into a single fold strip at the bottom of the Act page — not rendered at all until you tap it open, then loaded day by day. The page opens and scrolls faster; today's finished tasks stay in the list as before")));
        e21500.why = s("行页是每天打开最多的页，毛病攒了四处：两套统计数字打架、卡片按钮挤成一团、改任何一个字段都要跳编辑页、历史完成任务全量渲染让打开就卡。这一版把统计收口到一处计算、把编辑收口到卡片本身、把历史收进折叠条——行页一页之内把看数和改事都办完",
                "The Act page is the most-opened page of the day and had four accumulated aches: two sets of statistics that disagreed, cards crowded with buttons, a separate edit page for changing any field, and every long-finished task rendered up front so the page opened with a stutter. This release computes the stats in one place, moves all editing onto the card itself, and folds history away — the Act page now shows the numbers and takes the edits without sending you anywhere else");
        e21500.tryIt = s("打开「行」页，点任意一张卡：卡片就地展开，试着改一个时长或加一条子任务，改完收起，数字应当已经落盘；再滑到页面最底下，点开「更早已完成的任务」折叠条，看看昨天以前完成的历史是不是点开才出现",
                "Open the Act page and tap any card: it expands in place — change a duration or add a subtask, collapse it, and the change should already be saved. Then scroll to the very bottom and tap the earlier-finished fold strip: history from before today should appear only after that tap");
        out.add(e21500);

        Entry e21401 = new Entry("v2.14.1", "2026-11-29");
        e21401.add(new Group(s("修复", "Fixed"),
                s("修好「计时中改时长不生效」：以前计时一开始就把当时的时长抄下来定死，之后不管在聊天里说再加 15 分钟、还是在任务里直接改时长，悬浮窗的总时长和结束时刻都还是旧的，到点了结束提醒还会一轮轮反复催；现在改成时长以任务为准——计时中或暂停中改了任务时长，悬浮窗分母、剩余时间和结束时刻立刻跟着变",
                  "Fixed \"changing the duration mid-timer does nothing\": starting a timer used to freeze a copy of the duration, so neither asking in chat to add 15 minutes nor editing the task's duration changed the floating window's total or the end time — and once the old end time passed, the end reminder kept nagging round after round. The task's duration is now the single source of truth: change it while a timer is running or paused and the floating total, the remaining time and the end moment move with it at once"),
                s("已经到点、结束页已经弹出来了，这时候再加时间：结束页会收起来、反复催的提醒停掉，接着按新时长继续计时；把时长改小改到已经过了点，则照常走结束流程、只催一轮",
                  "If the timer has already ended and the end page is up, adding time now folds the end page away, stops the repeated nagging and keeps timing toward the new total; shrinking the duration to a point already passed runs the normal end flow, with a single round of reminders"),
                s("检查页里临时加时和改任务的计划时长从此分开记账：先加了时、再改计划，两边叠加、互不冲掉；带子任务的任务改子任务分钟的老路（队列重建）不受影响",
                  "One-off extensions from the check page and edits to the task's planned duration are now kept in separate ledgers: extend first and then change the plan, and the two stack instead of overwriting each other. Subtask-driven queue rebuilds work exactly as before")));
        e21401.why = s("时长在软件里其实存了两份：任务里一份、计时器开跑时抄走一份。抄走那份之后就再没人管它，改任务等于改了一份没人看的账——这就是悬浮窗和任务对不上的全部原因。这一版不给每个改时长的入口逐个打补丁，而是加了一条统一对账：任务时长一变，正在跑的计时按差值平移过去，所有入口（聊天提案、软件里改、另一台设备改）都走这一条路",
                "The duration effectively lived in two places: on the task, and in a copy the timer took when it started. Nothing ever updated that copy afterwards, so editing the task edited a ledger nobody was reading — the whole reason the floating window and the task disagreed. Instead of patching every duration-editing entry point one by one, this release adds a single reconciliation: whenever the task's duration changes, the running timer shifts by the difference, and every entry point — chat proposals, in-app edits, edits synced from another device — flows through that one path");
        e21401.tryIt = s("随便开一个任务开始计时，在悬浮窗的聊天里说「再加 15 分钟」并应用：悬浮窗上的总时长应当立刻变大、剩余时间跟着跳上去；再到任务里把时长改小一点，分母也应当立刻变小。要是已经到点、结束页弹出来了，再加一次时间，结束页应当收起来接着计时",
                "Start timing any task, then in the floating window's chat ask to add 15 minutes and apply it: the floating total should grow at once and the remaining time jump up with it. Then edit the task's duration down a little and watch the total shrink just as immediately. Or let a timer run out so the end page appears, then add time — the end page should fold away and timing continue");
        out.add(e21401);

        Entry e21400 = new Entry("v2.14.0", "2026-11-29");
        e21400.add(new Group(s("新增", "New"),
                s("聊天里的回复现在按 Markdown 排版：标题、粗体、列表、表格、代码块、引文都正常显示，不再是一堆竖线和星号符号；排版只在显示时做，存下来的原文一字不动，回复一边生成一边排版也不会乱",
                  "Chat replies now render as Markdown: headings, bold, lists, tables, code blocks and quotes display properly instead of a pile of pipes and asterisks. Rendering happens at display time only — the stored text is untouched — and a reply still streaming in formats itself as it grows without breaking"),
                s("轻点任何一条消息（自己发的、他回的都行），消息上方会浮出一个「复制」钮，点一下就把整条消息复制走；复制到的是原文，之后粘到哪里都行",
                  "Tap any message — yours or his — and a small Copy button floats up above it; one tap copies the whole message. What lands on the clipboard is the original text, ready to paste anywhere"),
                s("长按一条消息，可以像在别的软件里一样拖动两头的把手，选中其中一段再复制；提案卡和按钮不在这个手势里，不会互相误触",
                  "Long-press a message and the system selection handles appear, so you can drag to select just a passage and copy that. Proposal cards and their buttons live outside this gesture, so nothing misfires")));
        e21400.why = s("之前 AI 的回复是按纯文本显示的，模型爱用的表格、标题、加粗全都原样露着符号，一条带表格的回复根本没法看；要摘一句话出来也没办法，只能整屏截图——这一版把排版补上，再把复制做成轻点整条、长按选段两种，聊天里看到的东西从此能读、能拿走",
                "Assistant replies used to display as raw text, so the tables, headings and bold the model loves showed their markup — a reply with a table was unreadable, and lifting one sentence out of it was impossible short of a screenshot. This release adds proper rendering, plus two ways to copy: tap for the whole message, long-press to select a passage — what you read in chat is now readable, and portable");
        e21400.tryIt = s("去聊聊里问他一件需要列个表的事（比如「把我今天的任务按优先级列个表」）：回复里的表格应当对齐成形、标题加粗；然后轻点那条回复，点上方浮出的「复制」，去别处粘贴看看；再长按同一条，拖把手选中间一句复制试试。「今天安排」页里问 AI 的面板也是同一套",
                "In Chat, ask him something that calls for a table (for example, list today's tasks by priority in a table): the reply's table should come out aligned, headings bold. Then tap that reply and use the Copy button that floats up, and paste it somewhere; long-press the same reply, drag the handles to select one sentence in the middle and copy that. The AI panel on the Today Plan page works the same way");
        out.add(e21400);

        Entry e21303 = new Entry("v2.13.3", "2026-11-29");
        e21303.add(new Group(s("修复", "Fixed"),
                s("睡眠没读全会自动补读：早上第一次没读到完整的昨晚睡眠（手表数据同步到手机有延迟，先到的常是没分期的半截）时，过半小时自动再读一次，还不全就过一小时再读，之后每小时读一次，直到读到带完整分期的那一晚为止；当天最晚到晚上十点收手，不会整夜折腾",
                  "An incomplete first read of last night's sleep now heals itself: when the morning read only gets a partial night (watch data reaches the phone with a sync delay, and the first piece often has no sleep stages), the app reads again after half an hour, then after an hour, then hourly, until a night with full staging arrives. It gives up for the day at 22:00 and never churns all night"),
                s("读全之后，今天页和晨间页的睡眠数字会自动跟着更新，不用你再手动点重新读取；整个补读过程安安静静，不弹任何界面打扰你；手填的睡眠算读全，不会跟手填数据反复较劲",
                  "Once a complete night lands, the sleep numbers on the Today page and the morning check-in update on their own — no manual re-read needed. The whole retry runs silently with no pop-ups, and a night you filled in by hand counts as complete, so it never argues with manual entries")));
        e21303.why = s("手表数据要经手表厂商的云再同步进手机的健康数据，早上刚起床时往往只到半截；旧版一天只自动读一次，第一次读到半截，晨间页和今天页的睡眠数字就整天停在错的数上，你还得想起来去手动重读——这一版让它自己按节奏补读，直到读全",
                "Watch data travels through the maker's cloud before it lands in the phone's health store, so right after waking you often get only half a night. The old version read automatically just once a day: catch a partial night first and the morning and Today pages showed wrong sleep numbers all day unless you remembered to re-read by hand. Now the app retries on a schedule until the night is whole");
        e21303.tryIt = s("明早起床后先别手动刷新：打开今天页看睡眠数字——如果先是半截（时长不全或没有深睡浅睡分期），过大约半小时到一小时再看，应已自动补全；要是你先在设置页手动「重新读取」读到了完整的，也没关系，读全之后当天就不会再自动补读了",
                "Tomorrow morning, don't refresh by hand first: open the Today page and look at the sleep numbers — if they start out partial (short duration or no deep/light staging), check again in about half an hour to an hour and they should have completed themselves. If you re-read manually in Settings and get a full night, that counts too: no more automatic retries that day");
        out.add(e21303);

        Entry e21302 = new Entry("v2.13.2", "2026-11-29");
        e21302.add(new Group(s("改进", "Improved"),
                s("小王阳明回话前先分步想一遍：第一步判断你这句是在建任务、改安排还是聊天；判出是建任务，就直接出提案卡，不再先写一篇拆解长文陪你聊——子任务的拆解只写进卡里",
                  "Before replying, Xiao Wang Yangming now thinks in steps: first it works out whether your line is creating tasks, changing a plan, or just chatting. If it is a task, the proposal card comes straight out — no long breakdown essay first; subtask splits live inside the card only"),
                s("带子任务的复杂一句话也能成卡了：建一个任务、里面分四五步这种说法，现在会老老实实生成一张带子任务的卡；一次说好几件事，还是一张批量卡一次出完",
                  "A complex one-liner with subtasks now becomes a card: ask for one task split into four or five steps and you get a single create card carrying those subtasks; name several things at once and they still arrive on one batch card")));
        e21302.add(new Group(s("修复", "Fixed"),
                s("万一卡没生成成功，不再悄无声息：消息下面会明说「这张卡没生成成功」，并给一个「重新生成」按钮，点一下就把你上一句原话重发一次",
                  "If a card ever fails to generate, it no longer fails silently: the message says so — \u201cthis card did not come out\u201d — and offers a Regenerate button that resends your last line as-is"),
                s("模型吐出的提案格式有点小毛病（多了逗号、混了杂字、藏了不可见字符）时，先自动修一遍再收卡，不再整张丢掉",
                  "Small format slips in a proposal (a stray comma, extra text mixed in, invisible characters) are now repaired automatically before the card is accepted, instead of the whole proposal being thrown away")));
        e21302.why = s("简单一句话能建任务、复杂一句话建不出来：模型一复杂就先写长文，提案块要么没吐出来、要么格式不合法被默默丢弃，你只看到长文、没有卡，还不知道它失败了——这一版把「先判意图、建任务直接出卡」写进他的思考步骤，再给失败留一条明路",
                "A simple line created a task but a complex one could not: faced with complexity the model wrote an essay first, and the proposal block either never appeared or was silently discarded for a format slip — you saw a long reply, no card, and no sign anything had failed. This release writes \u201cjudge the intent first, card straight away for tasks\u201d into its thinking steps, and gives failure a visible way out");
        e21302.tryIt = s("更新后在聊聊里说一句复杂的话：「建一个任务：整理下周的分享，包含准备提纲、做演示稿、约时间三个子任务」→ 看它直接出带子任务的卡、正文只有一句话 → 再试一次说好几件事，看是不是一张批量卡 → 要是碰上出卡失败，看消息下面有没有失败提示和「重新生成」，点它看能不能补出卡",
                "After updating, say something complex in Chat: \u201ccreate a task: prepare next week's share, with subtasks outline, slides, and booking a time\u201d → the card with subtasks should appear directly, with just one line of text → name several things at once and check for a single batch card → if a card ever fails, look for the failure note and the Regenerate button under the message and tap it to retry");
        out.add(e21302);

        Entry e21301 = new Entry("v2.13.1", "2026-11-29");
        e21301.add(new Group(s("修复", "Fixed"),
                s("悬浮窗的未读角标改成只数你正在做的这个任务这一场的没看消息——其他任务的消息不再挂在悬浮窗上晃你，它们的未读留在「聊聊」页的场次列表里，你想看时自己去翻",
                  "The floating window's unread badge now counts only the session of the task you are on — other tasks' messages no longer dangle on the floating window; their unread stays in the Chat tab's session list, there when you choose to look"),
                s("打开一场看完，返回场次列表，那一行的未读数立刻清零——之前其实清了，只是列表没跟着刷新，数字还挂在那儿",
                  "Open a session, read it, come back to the session list and its unread count now clears on the spot — it was being cleared before, but the list never refreshed, so the number stayed"),
                s("亲手把一个任务标完成、或者取消完成，那个任务的未读一并清零——你都动手处理它了，它的提醒就不再挂着",
                  "Mark a task done yourself, or un-mark it, and that task's unread clears along with it — you have handled the task, so its reminders stop hanging around")));
        e21301.add(new Group(s("新功能", "New"),
                s("缩小版悬浮窗的右上角多了小红点：这个任务有没看的消息就亮，读完就灭，只亮点、不写数字",
                  "The docked mini floating window gains a small red dot at its top-right: it lights when this task has unread messages and goes out once you have read them — a dot only, no number")));
        e21301.why = s("你在别的软件里专心做一个任务时，悬浮窗只该操心这一个任务的事；别的任务的消息看得见却点不开，只会添烦——通知的口径按「当前这一场」收干净",
                "When you are heads-down on one task inside another app, the floating window should mind that one task only; other tasks' messages you could see but never open were pure annoyance — unread is now scoped to the session you are in");
        e21301.tryIt = s("更新后在悬浮窗里做一个任务 → 让另一个任务攒一条主动消息，看角标不跟着涨 → 回「聊聊」页场次列表点进一场看完，返回看那一行数字消失 → 把一个有未读的任务标完成，看它的未读跟着清零 → 把悬浮窗收成缩小版，看右上角红点亮起与消失",
                "After updating, work on one task in the floating window → let another task collect a proactive message and watch the badge not move → in the Chat tab's session list, open a session, read it and come back to see its count gone → mark a task with unread as done and watch its unread clear too → dock the floating window and check the red dot at its top-right lights and goes out");
        out.add(e21301);

        Entry e21300 = new Entry("v2.13.0", "2026-11-29");
        e21300.add(new Group(s("新功能", "New"),
                s("「行」页最上方多了今日时段条：从今晨起床到明晨的一整天，一条看全——锁时段、空闲、睡觉照旧，现在把今天排进日程的任务块也画在条上，块里写着任务名",
                  "The Act page now opens with today's time strip: one strip for the whole day, from this morning's wake-up to tomorrow morning — locked segments, free time and sleep as before, and now today's scheduled task blocks drawn on the strip itself, each labelled with the task's name"),
                s("做完的任务块压淡，正在做的那块描朱砂边，现在的位置一条红线、过去的时段压灰；点一下条就跳到今天安排页",
                  "Finished blocks fade, the block of the task you are timing gets a vermilion outline, a red line marks now and the hours behind you sit under a grey wash; tap the strip to jump to the Today Plan page")));
        e21300.add(new Group(s("改进", "Improved"),
                s("今天安排页用的是同一条条、同步升级：任务块也上条，正在做的任务同样描朱砂边；条下方的任务卡行照旧",
                  "The Today Plan page runs the very same strip, upgraded together: task blocks on the strip there too, the running task outlined the same way, and the task card rows below the strip unchanged")));
        e21300.why = s("你夸今天安排的时段条好——任务排进哪个时段一眼可见；那就把它放到你最常看的「行」页最上方，打开行页先看见今天的全貌",
                "You praised the Today Plan strip — which slot each task sits in, visible at a glance — so it now sits at the top of the Act page you look at most: open Act and the whole day is the first thing you see");
        e21300.tryIt = s("更新后打开「行」页看最上方 → 对照条上的任务块和下面的卡片，看排程对不对得上 → 点条跳今天安排页，拖一个锁时段 → 回行页看条跟着变",
                "After updating, open the Act page and look at the top → compare the blocks on the strip with the cards below and check the schedule lines up → tap the strip to the Today Plan page and drag a locked segment → come back and watch the strip follow");
        out.add(e21300);

        Entry e21200 = new Entry("v2.12.0", "2026-11-29");
        e21200.add(new Group(s("新功能", "New"),
                s("聊天按场存了：点「聊聊」先看到场次列表——加星的场置顶，其余按今天／昨天／上周／更早分组，每行有标题、时间和最后一句的预览",
                  "Chat is kept by session now: the Chat tab opens on a session list — starred sessions pinned on top, the rest grouped by Today / Yesterday / Last week / Earlier, each row with its title, time and a preview of the last line"),
                s("每个任务有自己的一场：被判分神来解释、做完一个任务选下一步，这些对话都归到那个任务名下，不再全挤在一条主线里",
                  "Every task has a session of its own: explaining a distraction flag and picking the next step after finishing land under that task's name instead of piling into one main line"),
                s("没挂在任务上的随便聊，归常驻场「随便聊聊」，随时点进去接着聊",
                  "Chats that belong to no task live in the standing \"Just chatting\" session — open it any time and carry on"),
                s("之前的演示场次并进了同一个列表，带「演示」标，长按可以删",
                  "The earlier demo sessions are merged into the same list, badged as demos, and a long press removes one for good"),
                s("每一场都能加星，点进任何一场都能回看、续聊，新说的话就落进那一场",
                  "Any session can be starred, and opening one lets you read back and continue — new lines land in that session")));
        e21200.add(new Group(s("改进", "Improved"),
                s("聊聊页签和悬浮窗小窗上的未读角标，改成数全部场次的未读之和；进页签先看列表，打开哪一场才清哪一场的未读",
                  "The unread badges on the Chat tab and the floating window's chat button now count unread lines across all sessions; entering the tab shows the list first, and opening a session clears only that session's unread")));
        e21200.why = s("你定的组织法：每一个任务就是一个对话，场景里触发的对话也归到那个任务下——日后找一段旧对话，先想它是哪件事的就行",
                "Your organising rule: every task is one conversation, and scene-triggered chats file under that task too — to find an old conversation later, just recall which job it belonged to");
        e21200.tryIt = s("更新后点「聊聊」看场次列表 → 给最常回看的一场加星 → 点开一个任务的场续聊一句 → 下次被判分神时去解释，回列表看那段对话是不是落进了那个任务名下",
                "After updating, open Chat and look at the session list → star the session you revisit most → open a task's session and continue it with one line → next time a distraction flag asks for an explanation, check afterwards that the exchange landed under that task");
        out.add(e21200);

        Entry e21101 = new Entry("v2.11.1", "2026-11-29");
        e21101.add(new Group(s("修复", "Fixed"),
                s("点「改现在的任务」「改今天的安排」会闪退——根子在 v2.6.0 引入的一处落账递归，聊天主线每次存记录都会自己调自己，连发送消息、应用提案卡也一起受影响；已改回正确的存法，这一类闪退一次修净",
                  "Tapping \"Change current task\" or \"Change today's plan\" crashed the app — the root was a self-recursion in the main-line chat save path introduced in v2.6.0, which also affected sending messages and applying proposal cards; it now saves the right way, and this whole class of crash is fixed at the root")));
        e21101.add(new Group(s("新功能", "New"),
                s("设置页里也能聊天了——点头像进设置，底部照样有聊天 bar，和主页是同一条对话，这边打一半的字回主页接着打，不丢",
                  "You can chat from Settings now — the same bottom chat bar lives there too, on the same conversation; a draft typed in Settings is still there back on the main page")));
        e21101.add(new Group(s("改进", "Improved"),
                s("小王阳明的动画大幅放慢：静置时约慢四倍，听你说话、想事情也都慢下来，不再抢注意力",
                  "Wang Yangming's animations are much slower — idle is about four times slower, and listening and thinking are slowed down too, so he no longer steals your attention"),
                s("顶部栏加高约一半，头像和页签胶囊都更大更好点",
                  "The top bar is about half again as tall, with a bigger avatar and bigger tab capsules that are easier to tap"),
                s("底部聊天 bar 改成悬浮式：四周留边、大圆角、带阴影，像 Notion 那样浮在页面上，不再贴着屏幕边",
                  "The bottom chat bar floats now — margins on all sides, large rounded corners and a soft shadow, hovering over the page like Notion's instead of hugging the screen edge"),
                s("悬浮窗的「聊一聊」改成米白气泡按钮，去掉了原来的红色，没看的消息角标还在右上角",
                  "The floating window's chat button is now a cream bubble button instead of the red pill; the unread badge still sits at its top-right"),
                s("聊天窗的三档吸附更跟手：拖的时候随手走，甩一下就顺势进上一档或下一档，松手基本不动就吸到最近的一档；拖到喜欢的高度后单击一下拖柄，就把这个高度定成你的中间档",
                  "The chat layer's three snap heights follow your hand better: a flick moves it up or down a stop, a quiet release settles to the nearest stop, and after dragging to a height you like, a single tap on the handle pins that height as your middle stop"),
                s("去掉了左上角的三横杠抽屉菜单——账号、语言、外观、帮助、设置这些入口在设置页里都有，不再需要它占地方",
                  "The top-left hamburger drawer is gone — account, language, appearance, help and settings all live in Settings now, so it no longer takes up space")));
        e21101.why = s("这一版是你装上 v2.11.0 实测后提的：先把闪退这个硬伤修掉，再把动得太急的动画和几处版式调到不打扰、用着顺手的样子",
                "This release comes from your hands-on pass over v2.11.0: first the crash, then the too-busy animation and several layout touches, tuned to stay out of your way");
        e21101.tryIt = s("更新后先点底部 bar 的「改今天的安排」和「改现在的任务」，确认不闪退 → 点头像进设置，在设置里发一句话试试 → 把聊天窗甩上去、再拖到喜欢的高度单击拖柄定住 → 看左上角的小王阳明是不是慢下来了",
                "After updating, tap \"Change today's plan\" and \"Change current task\" on the bottom bar and confirm no crash → open Settings from the avatar and send a message there → flick the chat layer up, then drag it to a height you like and tap the handle once to pin it → check that the top-left Yangming has slowed down");
        out.add(e21101);

        Entry e21100 = new Entry("v2.11.0", "2026-11-29");
        e21100.add(new Group(s("新功能", "New"),
                s("左上角的小王阳明活了——他有了十种样子：平时安静站着，打开聊天先翻开本子再认真听你说",
                  "The little Wang Yangming in the top-left corner is alive now, with ten animated states: standing by quietly, and opening his notebook when you start a chat, then listening to you"),
                s("你发消息他先点头再埋头想，回复到了会开口说话；聊天里建好、改好任务，他会拿笔记上一笔；你把任务做完，他就合上本子",
                  "When you send a message he nods first, then thinks it over; when his reply arrives he speaks; when a task is created or changed in chat he writes it down in his notebook; and when you finish a task he closes the notebook")));
        e21100.why = s("他是陪你的教练和伙伴，不该只是一张静图；他在干什么，写在动作上，你一眼就知道",
                "He is your coach and companion, not a static picture — what he is doing is written in his movements, readable at a glance");
        e21100.tryIt = s("打开知行看左上角 → 点底部「我想…」或进聊聊页签 → 发一句话给他 → 在聊天里让他建一个任务、点应用 → 回行页把一件任务点成完成",
                "Open KnowDo and watch the top-left corner → tap the bottom chat bar or the Chat tab → send him a message → let him create a task in chat and apply it → mark a task done on the Act page");
        out.add(e21100);

        Entry e21000 = new Entry("v2.10.0", "2026-11-29");
        e21000.add(new Group(s("新功能", "New"),
                s("左上角多了小王阳明的头像，点它直接进设置",
                  "A small Wang Yangming avatar now sits at the top-left — tap it to open Settings"),
                s("五个页签（今天／行／知／合一／聊聊）从屏幕底部搬到顶部，做成一排悬浮胶囊，点胶囊切换页面，聊聊有新消息时胶囊右上角照样有红点角标",
                  "The five tabs (Today / Act / Know / Unity / Chat) moved from the bottom to a floating capsule group at the top; tap a capsule to switch pages, and the Chat capsule still carries its unread badge")));
        e21000.add(new Group(s("改进", "Improved"),
                s("底部聊天条改为贴在屏幕最下方，位置更顺手",
                  "The bottom chat bar now rests flush at the very bottom of the screen, easier to reach")));
        e21000.why = s("页签和头像放上面，底部只留聊天一层，界面更清爽，也给小王阳明留了一个常驻的位置",
                "Tabs and the avatar live at the top so the bottom holds only the chat layer — a cleaner layout, and a permanent place for your assistant");
        e21000.tryIt = s("打开 App 看顶部——点胶囊切换页面；点头像直接进设置；底部「我想…」聊天条位置不变低、更好按",
                "Open the app and look at the top — switch pages with the capsules, tap the avatar to open Settings, and try the \"I want to…\" chat bar resting at the very bottom");
        out.add(e21000);

        Entry e2900 = new Entry("v2.9.0", "2026-11-29");
        e2900.add(new Group(s("新功能", "New"),
                s("主界面最底部多了一条常驻的聊天 bar，左侧朱砂点会轻轻呼吸，点它升起聊天层，上方有「创建一个任务／改今天的安排／改现在的任务」三个快捷钮",
                  "A persistent chat bar now sits at the bottom of the main screen, with a gently breathing vermilion dot. Tap it to raise the chat layer with three quick actions: Create a task / Change today's plan / Change current task"),
                s("聊天层能拖高拖低，发消息后涨到全屏，拉到最低收起；它和聊聊页签、悬浮窗是同一个聊天，在哪聊的另一处都能接着看；打一半的字切到别的页签再回来，字还在",
                  "Drag the chat layer taller or shorter; sending a message expands it to full height, and pulling it all the way down tucks it away. It is the same conversation as the Chat tab and the floating window — start in one place, continue in another — and a half-typed draft survives switching tabs")));
        e2900.why = s("聊天是知行的主入口，不该只住在一个页签里；让它成为罩在所有页面上的一层，人在哪儿，它就在哪儿",
                "Chat is KnowDo's front door and should not live inside a single tab; as a layer over every page, it is wherever you are");
        e2900.tryIt = s("随便在哪个页签点一下底部「我想…」；点「改今天的安排」，它会先把今天还没做完的事列给你；正在做任务时点「改现在的任务」，那件任务的卡片会直接出现在对话里，点卡就能改",
                "Tap \"I want to…\" on any tab; tap \"Change today's plan\" and it first lists what is still open today; while a task is running, tap \"Change current task\" and that task's card appears right in the conversation, editable in place");
        out.add(e2900);

        Entry e2800 = new Entry("v2.8.0", "2026-11-29");
        e2800.add(new Group(s("新功能", "New"),
                s("小悬浮窗的「聊一聊」钮右上角多了一个未读角标——小王阳明发来新消息、你还没看时，角标亮起并写着没看的条数；没有未读时不显示",
                  "The Chat pill on the small floating window now carries an unread badge — when the assistant sends a new message you have not seen, the badge shows with the count; nothing shows when there is no unread message"),
                s("点开聊天大窗看过主线，角标就清零消失；收起大窗后来了新消息，角标会自己重新亮起；角标带一道白圈，压在朱砂红的钮上也看得清",
                  "Open the big chat window and read the main conversation and the badge clears to zero; after you close the window, a new message lights the badge again on its own. The badge carries a thin white ring so it stays visible on the vermilion pill")));
        e2800.why = s("新消息以前只有进 App 看聊聊页签才知道，人在别的 App 里就错过了；现在悬浮窗上直接亮点，点开就是那段对话",
                "New messages used to be visible only on the in-app chat tab, so they were easy to miss while using other apps; now the floating window lights up and one tap opens that very conversation");
        e2800.tryIt = s("让 AI 给你发一条消息（比如等一次分神提醒或建任务后的评价），别点开聊天，先看小悬浮窗「聊一聊」钮右上角有没有红点；再点开聊天窗看完，收起后红点应当已经消失",
                "Let the AI send you a message (a distraction reminder or a post-create comment, for example), check the red badge on the Chat pill before opening the chat window, then open the window, read, and close it — the badge should be gone");
        out.add(e2800);

        Entry e2700 = new Entry("v2.7.0", "2026-11-29");
        e2700.add(new Group(s("新功能", "New"),
                s("聊天里新建任务后，小王阳明会紧接着说一句：有特别贴切的原则，就把那条原则关联到任务上并提醒你；没有时，就按他对你的了解给一句朋友式的提醒或做这件事的小建议。一次建好几件只说一条总评，不刷屏",
                  "After you create a task in chat, your assistant now adds one short line right away: when a principle of yours fits the task strikingly well, it links that principle to the task and reminds you of it; otherwise it gives a friend-like nudge or a small tip based on what it knows about you. Several tasks created at once get one overall line, never a flood"),
                s("评价只在聊天里建任务时出现；手动建任务本版不带评价；没网或模型没应答时这句会静默跳过，建任务本身不受影响",
                  "The line appears only for tasks created in chat — tasks created by hand do not get one in this version; offline or with no AI answer it is skipped silently and creating the task itself is never affected")));
        e2700.why = s("建任务只是把「知」记下来，他在旁边搭一句话，才更像一个陪着你知行合一的朋友，而不是一个录入工具",
                "Creating a task only writes down what you know; a word from him beside it makes him feel like a friend walking the knowing-doing path with you, not a data-entry tool");
        e2700.tryIt = s("在聊聊里说一件要做的事，提案卡点「都加上」（或单件点应用）；任务卡下方稍等片刻，紧跟着会出现他的一句评价；若带了原则，去任务的编辑页或「知」页能看到这条任务已关联那条原则",
                "In Chat, say something you need to do and tap Add all on the proposal card; a moment later his line appears under the task card. If it names a principle, the task is linked to it (see the task's edit sheet or the Zhi tab)");
        out.add(e2700);

        Entry e2600 = new Entry("v2.6.0", "2026-11-29");
        e2600.add(new Group(s("新功能", "New"),
                s("「聊聊」页签右上角多了「聊天记录」，点开是场次列表——置顶三段带 ★ 的演示对话（给今天排好安排、被判分神来解释、晚间收束），下面还有两段日常对话示例；点开任意一段能完整回看，演示对话只能看、发不出消息；长按演示对话可以删掉，删了不会再自己回来",
                  "A Chat history entry now sits at the top right of the Chat tab — a session list with three starred demo chats pinned on top (planning the day, explaining a distraction flag, evening wind-down) plus two everyday examples; tap any demo to replay it read-only, and long-press to delete a demo for good")));
        e2600.why = s("让第一次打开知行的人（和来请教的学长）不用真聊一轮，就能一眼看懂这软件平时是怎么陪人做事的",
                "So a first-time viewer can grasp how KnowDo works day to day in a minute, without having to run a real conversation first");
        e2600.tryIt = s("切到「聊聊」页签，点右上角「聊天记录 ›」；点带 ★ 的第一段，看一句话排出三件任务的样子；再点第二段，看被判分神时怎么解释放行",
                "Open the Chat tab, tap Chat history at the top right; open the first starred chat to see a day planned from one sentence, then the second to see a distraction flag explained and cleared");
        out.add(e2600);

        Entry e2500 = new Entry("v2.5.0", "2026-11-29");
        e2500.add(new Group(s("新功能", "New"),
                s("多了「心法」页：给知行里的助理预装了三条法则的样子——分神提醒、课前自勉、晚间收束；每条能点开改文字，也能先演示一遍到点时会怎么出现",
                  "A new Inner Rules page preloads three demo rules for the assistant — distraction reminder, before-class resolve, evening wind-down; each can be edited and previewed the way it will appear when it fires"),
                s("这是 demo：先把样子定下来、能上手改，真触发（定时提醒、分神时弹出、到点锁软件）在后续版本再接；改动只存本机",
                  "This is a demo: the shape comes first and stays tangible; real triggers (timed reminders, distraction pop-ups, app locking at bedtime) land in later versions, and edits stay on this device")));
        e2500.why = s("先把样子定下来、能上手改，真触发在后续版本再接",
                "Settle the shape first and make it tangible; real triggers land in later versions");
        e2500.tryIt = s("打开设置，点「心法」；点任意一条改一改文字、存下来，再点「演示」看它到点时的样子",
                "Open Settings and tap Inner Rules; edit a rule's words, save, then tap Preview to see how it will show up");
        out.add(e2500);

        Entry e2400 = new Entry("v2.4.0", "2026-11-29");
        e2400.add(new Group(s("新功能", "New"),
                s("「行」页多了卡片式：每件任务一张卡，页头一眼看到未完成还剩与今天还剩，排超了会有红字提醒",
                  "The Act page gains a card view — one card per task, with unfinished-left and left-today at the top and a red warning when the day is over-planned"),
                s("在卡上直接点小片改截止（今天／明天／周六／下周一／挑选日期／取消截止）和重要性（必做／重要／次要／休息），或点完成、删除；点任务名打开与列表同一个编辑页",
                  "Change due dates (today / tomorrow / Saturday / next Monday / pick a date / clear) and priority (must / important / secondary / leisure) right on the card, or tap Done or Delete; tapping the task name opens the same editor as the list"),
                s("点「列表」随时切回原来的表格，App 会记住你的选择",
                  "Tap List anytime to switch back to the original table — the app remembers your choice")));
        e2400.why = s("今天装不装得下，先一眼看清；改任务不用再展开表格逐格点",
                "See at a glance whether today fits, and edit tasks without opening the table cell by cell");
        e2400.tryIt = s("打开「行」页，点顶部的「卡片」；在卡上改一次截止和重要性，再点「列表」切回表格，看同一件任务是不是新值",
                "Open the Act tab and tap Cards; change a due date and a priority on a card, then tap List and check the same task in the table carries the new values");
        out.add(e2400);

        Entry e2300 = new Entry("v2.3.0", "2026-11-29");
        e2300.add(new Group(s("新功能", "New"),
                s("聊天里建好的任务变成活卡片：每件任务一张卡，嵌在对话里，不再只剩一张静态的「已建好」清单",
                  "Tasks created in chat are now live cards — each created task becomes a card right inside the conversation instead of a static \"created\" summary"),
                s("卡上点「改」就在原地展开小表单（标题、时长、截止、重要性都是点选），保存后改的就是任务列表里的同一件任务",
                  "Tap Edit on a card to open a small form in place (title, length, deadline, priority — all taps, no typing except the title); saving changes the same task you see in the task list"),
                s("卡上点「开始」直接开始计时",
                  "Tap Start on a card to start its timer")));
        e2300.add(new Group(s("改进", "Improved"),
                s("任务在列表里被改掉或删掉，聊天里那张卡会跟着变，不会留着旧样子",
                  "If a task is edited or deleted in the list, its card in chat follows — no stale copies"),
                s("关掉聊天再打开、滚回上面，那组卡还是原来那组，显示最新值，可以接着改",
                  "Close and reopen the chat, or scroll back up: the same card group is still there, showing the latest values, ready to edit again")));
        e2300.why = s("以前聊天建完任务只剩一行字，想改只能去列表里翻；现在对话里生成的东西就留在对话里、随时能接着改，对话和列表管的是同一份任务",
                "Chat-created work used to collapse into one line of text; now what the conversation creates stays in the conversation and stays editable, while chat and list keep editing one shared set of tasks");
        e2300.tryIt = s("悬浮窗点「聊一聊」，说一件要做的事（如「明天下午三点前写完周报，大概 45 分钟」），点「都加上」，再在卡上点「改」试着改时长，然后去任务列表看同一件任务",
                "Open Chat from the floating window, describe a task, tap Add all, then tap Edit on its card and change the length; check the same task in the list");
        out.add(e2300);

        Entry e2200 = new Entry("v2.2.0", "2026-11-28");
        e2200.add(new Group(s("新功能", "New"),
                s("小悬浮窗上多了一个红色的「聊一聊」钮，点开就是一个能浮在任何 App 上面的聊天窗；窗的大小和位置可以自己拖着改，下次打开照旧",
                  "The small floating window gains a vermilion Chat button that opens a chat window floating above any app; drag its corner to resize it and its title bar to move it — size and place are remembered"),
                s("在窗里跟 AI 说话就能改正在做的任务：改之前先出对照卡（旧值 → 新值），你点确认才改；也能一次建好几个新任务，批量卡上每件都能先去掉再点「都加上」",
                  "From inside the chat window you can change the running task — a before/after card shows old and new values and nothing changes until you confirm — and create several tasks at once, dropping single items from the batch card before tapping Add all"),
                s("聊天请求已带上更快的模型线（快聊 GPT-OSS 120B、解析任务 Qwen3-32B 分工），服务端通道切换完成后生效；回复边写边显示",
                  "Chat requests now carry a faster model route (GPT-OSS 120B for chat, Qwen3-32B for task parsing), which takes effect once the server-side channel switch is deployed; replies stream in as they are written")));
        e2200.why = s("你真正需要聊天的只有两处——建任务、被判分神时解释；把聊天收进随叫随到的悬浮窗，就不用为了说一句话先切回 App 翻页签。问询和选下一个仍是原来的 99% 大窗，不受影响",
                "Chat is really needed in just two moments — creating tasks and explaining a false distraction verdict; keeping it in an always-at-hand floating window removes the trip back into the app, while inquiry and next-task flows keep their existing full-attention windows");
        e2200.tryIt = s("开始一个任务计时，点小悬浮窗上的「聊一聊」，拖右下角把窗改小一点，再在窗里说「把这个任务改成 45 分钟」，看对照卡点确认；再说一句「帮我加上买菜和回邮件两件事」，在批量卡上去掉一件，点「都加上」",
                "Start a timer, tap Chat on the small window, resize it, say \"make this task 45 minutes\" and confirm the before/after card; then name two new tasks, drop one on the batch card and tap Add all");
        out.add(e2200);

        Entry e2100 = new Entry("v2.1.0", "2026-11-28");
        e2100.add(new Group(s("改进", "Improved"),
                s("说明书大修：软件内的帮助页整体重写成 30 节——第一节用最白的话讲清知行是什么、第一天五步就能上手；中间是按五个页签排的操作说明，全部校订到现行版本（守卫的难度、宽松与申诉，健康与恢复分，知页六组，聊聊批量加任务都补齐了）；最后四节标明「给专家看」，分别讲行为改变的设计、阳明心学与知行的对应、设计原则、给程序员的架构与数据设计。旧帮助里已经作废的说法（专注规则的黑名单模式、旧页签位置）都已删改",
                  "The manual release: the in-app Help is rewritten end to end as 30 sections — the first section explains in the plainest words what KnowDo is and gets you started in five steps on day one; the middle is the operating reference arranged by the five tabs, all corrected to the current version (guard difficulty, leniency and appeals, health and the recovery score, the six Know groups, batch-adding in Chat are all covered now); the last four sections are labelled for experts — the behaviour-change design, the Yangming mapping, the design principles, and a for-programmers section on architecture and data design. Outdated claims in the old help (a focus-rule blacklist mode, old tab positions) are removed"),
                s("GitHub 上的 README 同步重写：开头先让完全没见过这个软件的人看懂它是什么、为谁、解决什么；新增「它如何工作」的五组机制、11 条设计原则、多 Agent 协作开发一节，以及给专家的两节（行为改变、阳明心学）；下一步方向只留一小段并明确标注还没有做出来。软件功能本身没有任何变化",
                  "The GitHub README is rewritten alongside: its opening now lets someone who has never seen the app understand what it is, who it is for, and what it solves; new sections cover the five mechanism groups under How it works, the 11 design principles, how the app is built with multiple AI agents, and two expert sections (behaviour change, the Yangming mapping); what's next is one short paragraph, explicitly marked not yet built. No app behaviour changes in this release")));
        e2100.why = s("帮助页的主体还停在一年多以前的版本：后面一百多个版本的功能大多没写进去，还留着已经作废的旧说法；README 的愿景也还是最早的框架，没写后来定型的两本账与三层。这一版把两个说明书按现行软件整体重写一遍，并按你的要求分层——普通用户看前面，专家内容单独成节标明",
                "The Help's body was still the version from over a year ago: most features from the hundred-plus releases since were missing, and claims already retired were still in it; the README's vision was likewise still the earliest framing, without the two ledgers and three layers that later became the product's core. This release rewrites both documents against the current app, layered as ruled — everyday users read the front, expert material stands in its own labelled sections");
        e2100.tryIt = s("打开设置或抽屉里的「帮助」：先读第一节，五步就能开始用；往下翻到第二十七节起是给专家看的四节。软件里没有任何功能变化，不用重新学任何操作",
                "Open Help from Settings or the drawer: read section 1 first — five steps and you are started; sections 27 onwards are the four expert sections. Nothing about how the app works has changed, so there is nothing new to learn operationally");
        out.add(e2100);

        Entry e2002 = new Entry("v2.0.2", "2026-11-27");
        e2002.add(new Group(s("修复", "Fixed"),
                s("补上系统要求的健康授权登记：知行现在会出现在『健康数据共享』的应用列表里，点『去授权』能正常弹出系统授权页",
                  "Added the system-required Health Connect registration: KnowDo now appears in Health Connect's app list, and tapping Authorize opens the system authorization page as expected")));
        e2002.why = s("上一版把授权的打开方式修好了，却少了系统要求的一处登记——没登记的应用在健康数据共享里根本不出现，授权页也弹不出来；这版把登记补上",
                "The previous release fixed how authorization is opened but missed a registration the system requires — without it the app never appears in Health Connect at all and the grant page cannot open. This release adds that registration");
        e2002.tryIt = s("设置 → 健康 → 点『去授权』，应弹出系统授权页，把睡眠、静息心率、步数、活动热量打开，回来点『重新读取』，状态变成已连接就通了；也能在系统『健康数据共享 → 应用权限』里找到知行",
                "Settings → Health → tap Authorize: the system page should open — switch on sleep, resting heart rate, steps and active calories, come back and tap Read now; Connected means it works. You can also find KnowDo under the system's Health Connect app permissions");
        out.add(e2002);

        Entry e2001 = new Entry("v2.0.1", "2026-11-27");
        e2001.add(new Group(s("修复", "Fixed"),
                s("修复健康数据共享授权点不开的问题：安卓 14 以上点『去授权』没反应、还误报这台设备用不了；设置页健康组新增『打开健康数据共享设置』一行，底部多了一行诊断信息（状态码与最近错误）",
                  "Fixed Health Connect authorization never opening: on Android 14 and above, tapping Authorize did nothing and wrongly claimed this device cannot use Health Connect. The Health section in Settings gains an 'Open Health Connect settings' row, and a diagnostics line at the bottom showing the status code and the most recent error")));
        e2001.why = s("旧版拉起授权的方式与知行的页面不兼容，请求根本没递到系统，错误又被吞掉报了假消息；这版改走系统直连，错误也留在明处方便查",
                "The old way of opening the authorization screen did not fit how KnowDo's pages are built, so the request never reached the system at all, and the error was swallowed and turned into a false 'device unsupported' message. This release goes through the system directly, and errors stay visible so problems can be diagnosed");
        e2001.tryIt = s("设置 → 健康 → 点『去授权』，在系统页把睡眠、静息心率、步数、活动热量打开，回来点『重新读取』，状态变成已连接就通了",
                "Settings → Health → tap Authorize, switch on sleep, resting heart rate, steps and active calories on the system page, then come back and tap Read now — when the status turns to Connected, it works");
        out.add(e2001);

        Entry e2000 = new Entry("v2.0.0", "2026-11-27");
        e2000.add(new Group(s("新功能", "New"),
                s("知行能自己读健康数据了：在设置 → 健康里授权一次，它就直接读手机里「健康数据共享」的睡眠、静息心率、步数和活动热量，不再绕 Muse 中转。原始记录和睡眠分期永不离开手机，上云的只有每天一小行汇总（几点睡、睡多久、达没达标）。不授权也完全不影响其他功能",
                  "KnowDo now reads health data itself: authorize once under Settings → Health and it reads sleep, resting heart rate, steps and active calories straight from Health Connect, no more relaying through Muse. Raw records and sleep stages never leave the phone; only a one-line daily summary (bedtime, duration, goal met or not) syncs to your own account. Declining changes nothing else in the app"),
                s("晨间页换了顺序，先意义、后数据：第一眼是你的志和「给今晚的话」（今晚的小计划，比如 22:30 还在刷就去洗漱，每周一会轻轻提醒你重写），往下才是昨晚几点睡、睡了多久、达没达标，再确认今晚几点上床（只改今晚，不动设置），最后填一个 HRV。晨间倒计时也补上了：第一次打开自动倒数 10 分钟，能加时，退出页面也不会停",
                  "The morning page is reordered — meaning first, numbers after: your aspiration and a 'line for tonight' (tonight's if-then plan, with a gentle rewrite nudge on Mondays) come first, then last night's sleep (in bed when, how long, goal met), then tonight's bedtime to confirm (tonight only, settings untouched), then one HRV field. The morning countdown is finally in, too: 10 minutes from first open, extendable, and it keeps running when you leave the page"),
                s("睡眠目标你自己设：目标上床、起床、午睡时长都在设置 → 健康里，全软件的达标判定都按这一份算；改了只管以后，已经记下的日子不重算。没有手表或没授权时，晨间页里手填入睡和起床时间也照样记账",
                  "Sleep goals are yours to set: bedtime, wake-up and nap length under Settings → Health, and every goal judgement in the app reads that one setting. Changes count from now on — recorded days are never re-scored. With no watch or no permission, filling in bed and wake times by hand on the morning page still books the night"),
                s("今天页多了健康总览和恢复分：昨晚睡眠、恢复分圆环、今日步数、午睡和今天的任务在同一页，进度条为主、数字为辅。恢复分是知行版的算法——睡眠时长、入睡时间点、深睡占比、静息心率、HRV、昨日活动六项加权，点圆环能看到完整公式和每一项的得分；缺哪项就按缺项折算并注明，不糊弄",
                  "The Today page gains a health overview and a recovery score: last night's sleep, a recovery ring, today's steps and the nap sit on the same page as today's tasks, bars first and numbers second. The score is KnowDo's own — sleep duration, bedtime, deep-sleep share, resting heart rate, HRV and yesterday's activity, weighted; tap the ring for the full formula and each part's points. A missing part is redistributed and named, never faked"),
                s("HRV 这一版先手填：佳明不把 HRV 传给健康数据共享，晨间页留了一格，在佳明 App 里看一眼昨晚平均值抄进来就行；不填恢复分就按缺项算。佳明个人 API 自动拉取是下一步",
                  "HRV is hand-filled for now: Garmin does not pass HRV to Health Connect, so the morning page has one field for last night's average from the Garmin app. Leave it blank and the score counts it as missing. Automatic pull via Garmin's personal API comes later")));
        e2000.why = s("这一版是你定的方向：通过意义改变行为——晨间第一眼先让你看见自己的志和给今晚的话，数据退后；睡眠数据也不再绕 Muse 中转，知行自己直连，这样记账、提醒、周报都在软件里闭环。恢复分不照搬手表厂商的黑箱，做知行版、公式全公开。本版未经真机验证（健康授权流程必须真机走），有问题回滚 v1.99.0",
                "This release follows your ruling: change behaviour through meaning — the morning page opens on your aspiration and your line for tonight, with numbers after; and sleep data no longer relays through Muse, KnowDo connects directly so booking, reminders and weekly reviews close the loop inside the app. The recovery score is KnowDo's own with its formula fully shown, not a vendor black box. Not verified on a real device (the health permission flow needs hardware); if anything is wrong, roll back to v1.99.0");
        e2000.tryIt = s("先去设置 → 健康点「去授权」，在系统页里把四项都打开；再打开晨间页：第一眼应是你的志和给今晚的话，往下昨晚的入睡时间和时长已经自动填好；回今天页点恢复分圆环，看公式和本周汇总",
                "Go to Settings → Health and tap Authorize, allow all four in the system page; then open the morning page: your aspiration and tonight's line should come first, with last night's bedtime and duration already filled in below. Back on Today, tap the recovery ring for the formula and this week's rollup");
        out.add(e2000);

        Entry e1990 = new Entry("v1.99.0", "2026-11-26");
        e1990.add(new Group(s("新功能", "New"),
                s("聊聊里能一口气加好几个任务了：一次把几件事说给它，它会整理成一张编号汇总卡——每件的标题、时长、优先级、截止、重复都列清楚，哪件是给 AI 做的也标出来；你点一次「全部建好」，整批一次建完，不用再一件一件分开发",
                  "Chat can now add several tasks in one go: name a few things in one message and it lays them out on one numbered summary card — title, length, priority, deadline and repeat for each, with AI-bound ones marked. One tap on Create all builds the whole batch; no more sending them one by one"),
                s("没说清的地方不卡住整批：哪件的时长或优先级没说，它按默认补上（30 分钟、次要），并在卡上那件的行尾标明「按默认补：时长、优先级」，你回头一眼能挑出来改；实在没看懂的件会单独注明没建，其余照建",
                  "Gaps no longer stall the batch: an item whose length or priority you did not state is filled with the usual defaults (30 minutes, secondary) and marked on its card line as defaulted, so you can spot and fix it later. An item it cannot make sense of is noted as skipped — the rest are still created"),
                s("建完能接着按编号改：回它一句「第 2 个改成必做」它就知道是哪件（编号就是卡上的顺序，对应关系它记着）；每件还能带重复（每天/每周）和「给 AI 做」，在话里点明即可",
                  "You can keep editing by number afterwards: reply 'make #2 a must-do' and it knows which task that is — the numbering is the card order and the mapping is remembered. Each item can also carry a repeat (daily/weekly) and an 'AI does it' flag, just say so in your message")));
        e1990.why = s("原先在聊聊里加任务，一次只能出一张单件卡，攒了好几件事就得反复说、反复点。这次把「一次说清、一次建完」补上：还是先出卡给你核对（它不会自己动你的东西），但一张卡装整批、点一次全落库。本版未经模拟器/真机验证（本机模拟器跑不起来），有问题回滚 v1.98.1",
                "Adding tasks in Chat used to mean one single-item card per message — several errands meant repeating yourself again and again. This release adds say-it-once, build-it-all: still a card for your review first (it never changes anything on its own), but one card holds the whole batch and one tap creates it all. Not verified on an emulator or a real device (the VM emulator cannot boot); if anything is wrong, roll back to v1.98.1");
        e1990.tryIt = s("去「聊聊」一口气说三件事，比如「明天回老师消息，10 分钟，必做；把笔记整理完；给姐姐的微信拟个草稿，这件给 AI 做」：应出一张编号卡列着三件，点「全部建好」后回任务列表看三件都在；再回聊聊说「第 2 个改成必做」，它应认出是整理笔记那件",
                "In Chat, name three things in one message — e.g. 'reply to my teacher tomorrow, 10 minutes, must-do; finish organising my notes; draft a WeChat message to my cousin — that one is for the AI'. You should get one numbered card with all three; tap Create all and check the task list. Then say 'make #2 a must-do' and it should pick the notes task");
        out.add(e1990);

        Entry e1981 = new Entry("v1.98.1", "2026-11-26");
        e1981.add(new Group(s("修复", "Fixed"),
                s("问询大窗不再反复崩溃：上一版把问询页搬进大窗后，在别的软件里触发问询时，页面刚出来软件就崩、还一遍遍自己重弹接着崩。本版把出窗切回主线程、堵上另一个重开必崩的点、并给未决问询的自动重出加了次数上限——最多重出两轮就停，不再循环",
                  "The inquiry overlay no longer crashes in a loop: after the inquiry moved into the big overlay, triggering it from another app crashed the app the moment the page appeared, and it kept re-popping and crashing. This release moves the overlay back onto the main thread, closes a second crash on rebuild, and caps automatic re-showing of an unanswered inquiry at two rounds")));
        e1981.add(new Group(s("新功能", "New"),
                s("测试者模式多了崩溃上报：开着这个模式时，软件内部报错和崩溃会自己记下来（同一种毛病一天只记一份详情、再犯只数次数），跟着平时的同步传上来供远程排查；关着时完全不记、不传。设置里照旧是那个「测试者模式」开关",
                  "Tester mode gains crash reporting: with the mode on, internal errors and crashes are recorded on-device (one detail per kind of fault per day; repeats only add to a counter) and uploaded with the usual sync for remote debugging. With the mode off, nothing is recorded or sent. It is the same 'Tester mode' switch in Settings")));
        e1981.why = s("问询大窗化是上一版刚落地的，第一次在真机上连环触发就暴露了线程错误——页面在守卫的后台线程里搭起来，主线程每秒刷新一碰就崩；偏偏未决问询的自动重出又不断给它续命，才成了「屡次停止运行」。崩溃上报是配套补的：以前这类问题只能靠你截图口述，以后开着测试者模式，崩溃详情自己会传上来。本版未经模拟器/真机验证（本机模拟器跑不起来），有问题回滚 v1.98.0",
                "The overlay migration had just landed when real-device use exposed a threading error: the page was built on the guard's background thread, and the main thread's per-second refresh crashed on contact; the unanswered-inquiry re-show then kept renewing it, producing the repeated 'keeps stopping' loop. Crash reporting comes with it: until now this kind of fault could only be reported by screenshot and description; with tester mode on, the crash details now upload themselves. Not verified on an emulator or a real device (the VM emulator cannot boot); if anything is wrong, roll back to v1.98.0");
        e1981.tryIt = s("装上后照常计时，去别的软件触发一次问询：页面应稳稳停住、能正常选宽限或回到任务，不再弹「屡次停止运行」。再故意让问询不回答、杀掉进程重开，问询最多再自动出现两次。再到设置里确认「测试者模式」开着，用一阵后崩溃记录会随同步传上来",
                "After updating, time a task as usual and trigger an inquiry from another app: the page should stay put and let you pick a grace option or return — no more 'keeps stopping'. Leave an inquiry unanswered and force-stop the app: it should reappear at most twice more. Check that 'Tester mode' is on in Settings; crash records then upload with the usual sync");
        out.add(e1981);

        Entry e1980 = new Entry("v1.98.0", "2026-11-26");
        e1980.add(new Group(s("新功能", "New"),
                s("守卫开始看「这段时间在干什么」：判定不再只看当前一帧——本地攒起最近 3 小时的活动流水（只存文字、只存本机），判定带上它，学着分清真分神和假分神",
                  "The guard now looks at what you have been doing: verdicts no longer see just the current frame — a local activity stream of the last 3 hours (text only, on-device only) goes with each verdict, so it can learn to tell real distraction from a brief errand"),
                s("假分神快速放行：专注中短暂岔去处理一件要事（回重要消息这类），判定明确时不弹窗、只留一条记录；大概是时只弹一个大按钮「在忙正事」，点一下就过，不用写解释、不用记分神",
                  "Fake distractions pass fast: a brief errand during focused work (replying to an important message) raises no popup at all when the verdict is clear, and only a minimal one-big-button inquiry ('Busy with real work') when it is likely — one tap, no explanation, no distraction record"),
                s("真分神全额停稳：判定明确是真分神时，问询先让你跟着呼吸一会儿、再点一下「刚才是什么把你带走的」，都做完宽限按钮才解开——不是罚时，是把自动驾驶的状态打断",
                  "Real distractions stop fully: when the verdict is clearly a real distraction, the inquiry first walks you through a short breathing pause and a one-tap reflection ('what pulled you away?'); grace buttons unlock only after both — not a punishment, a way to break autopilot"),
                s("宽松有本地把关：你清醒时定的难度档是地板，真分神的停稳时长不缩水；近 1 小时主线占比太低、或一小时内已两次真分神时，宽松自动封顶回标准问询，AI 绕不过",
                  "Leniency has local guardrails: the difficulty tier you set while clear-headed is the floor, and a real-distraction stop never shrinks. If your main-task share in the last hour drops too low, or you already had two real distractions in an hour, leniency is capped back to the standard inquiry — the AI cannot override this")));
        e1980.why = s("原先的守卫只看单帧：做任务以外的事就弹，一天要解释很多遍；可主线被反复打断、每件单看都是「正事」的那种分神反而抓不住。现在它看最近 3 小时的模式再定宽严。注意：AI 真正开始给宽松档要等服务端判定升级部署（还差一步授权），在那之前所有判定照旧走标准问询，不会乱放行。本版未经模拟器/真机验证，有问题回滚 v1.97.0",
                "The guard used to judge a single frame: anything off-task raised an inquiry, so you explained yourself many times a day — while the sneakier pattern, a main task chopped up by 'important' side errands, slipped through. Now it reads the last 3 hours before deciding how strict to be. Note: the AI only starts returning leniency tiers once the server-side judge upgrade is deployed (one authorization step away); until then every verdict follows the standard inquiry, nothing is waved through. Not verified on an emulator or a real device; if anything is wrong, roll back to v1.97.0");
        e1980.tryIt = s("先照常用几天：守卫判定请求里会带上你的活动流水（设置里开诊断可看判定留痕多了 leniency 字段的位置）。等服务端升级部署后：专注做任务时短暂去回一条重要消息，应直接放行或只弹「在忙正事」大按钮；反复跳去刷别的，应弹全额停稳（先呼吸、再点反思标签）",
                "Just use it as usual for a few days: verdict requests now carry your activity stream. Once the server upgrade is deployed: a brief reply to an important message during focused work should pass silently or with the single 'Busy with real work' button; repeated drifting should raise the full stop (breathing first, then a reflection tag)");
        out.add(e1980);

        Entry e1970 = new Entry("v1.97.0", "2026-11-26");
        e1970.add(new Group(s("新功能", "New"),
                s("守卫问询页搬进大窗：问询不再是能划走的普通页面——返回手势、Home 键都退不掉，必须正面回答（回到任务、宽限、申诉选一个）才消失；悬浮窗工程至此收尾，全屏页全部大窗化",
                  "The guard inquiry moves into the big overlay: it is no longer a page you can swipe away — back gestures and Home do nothing; it only leaves when you answer it (return, grace, or appeal). This completes the overlay migration of all full-screen pages"),
                s("进程被杀也不丢问询：还没回答的问询会记下来，进程重启后在两分钟内、且你还停在触发它的应用上时，会重新弹出来",
                  "An unanswered inquiry survives a process kill: it is remembered and reappears after a restart if it is still fresh (within two minutes) and you are still in the app that triggered it"),
                s("问询内容与口径不变：暂停期的问询照样对着暂停目的、不算分神；要打字写解释的申诉，点「这是误判」会转到原来的问询页写，功能一个不少",
                  "Nothing about the inquiry itself changes: pause-time inquiries still refer to your pause purpose and are not counted as distractions; appeals that need a written explanation open the original inquiry page, with every option intact")));
        e1970.add(new Group(s("修复", "Fixed"),
                s("暂停卡不再闪烁：从暂停遮罩点「先休息一会儿」开的暂停卡，原先一秒内就被悬浮窗的自动收尾关掉、根本没法选；现在卡会稳稳停住，直到你选完或取消",
                  "The pause card no longer flickers: the card opened from the pause mask ('take a timed break') used to be closed within a second by the floating window's automatic cleanup, making it impossible to use. It now stays put until you finish or cancel")));
        e1970.why = s("问询页是普通页面时，返回一下就能划走，等于在冷却里白放行一次、还能反复来——守卫最该拦的那一下恰恰拦不住。搬进大窗后它和其它全屏页一样划不走。暂停卡闪烁是录屏查实的：卡每次只活不到一秒。本版未经模拟器/真机验证（本机模拟器跑不起来），有问题回滚 v1.96.0",
                "As a plain page, the inquiry could be swiped away with one back gesture — a free pass inside the cooldown, repeatable forever; the one moment the guard most needed to hold was the one it could not. In the overlay it stays, like every other full-screen page. The pause-card flicker was confirmed on a screen recording: the card lived less than a second each time. Not verified on an emulator or a real device (the VM emulator cannot boot); if anything is wrong, roll back to v1.96.0");
        e1970.tryIt = s("计时中打开一个会被守卫拦的应用，等问询弹出后按返回、按 Home——页面应纹丝不动；选「再看 1 分钟」应先过呼吸页再放行。再试暂停：等暂停遮罩出现，点「先休息一会儿」，暂停卡应稳稳停住，能选完目的和时长",
                "While timing, open an app the guard blocks; when the inquiry appears, press Back and Home — it should not move. Choosing '1 more minute' should pass through the breathing page first. Then try a pause: when the pause mask appears, tap 'take a timed break' — the pause card should stay put so you can pick a purpose and a duration");
        out.add(e1970);

        Entry e1960 = new Entry("v1.96.0", "2026-11-26");
        e1960.add(new Group(s("新功能", "New"),
                s("暂停时守卫照看：暂停去做别的事，守卫不再下班——按你写下的暂停目的判：做这件事放行，滑去刷短视频照样弹问询",
                  "The guard stays on during a pause: it judges by the pause purpose you wrote — doing that thing is fine, drifting off to short videos still raises an inquiry"),
                s("暂停目的必填、要写清怎么做：不选目的（或选了自定义却没写字）不能开始暂停；选预设后可以接着补一句具体做法，写得越具体判得越准",
                  "The pause purpose is now required, and should say how: no purpose (or Custom with nothing written) means no pause. Picking a preset lets you continue writing the specifics — the more concrete, the better the judging"),
                s("暂停期被抓不算分神：只留一条守卫记录，不写分神记录、不扣知行指数；问询页对着暂停目的，主按钮是「回到要做的事」",
                  "Getting caught during a pause is not counted as a distraction: it only leaves a guard record — no distraction entry, no score deduction. The inquiry page refers to your pause purpose and its main button is 'Back to what you were doing'")));
        e1960.why = s("暂停去洗手间、回消息时，守卫原来整个下班，暂停多久都没人管。现在你把要做的事说清，它就照这句话看着你。本版未经模拟器/真机验证，有问题回滚 v1.95.1",
                "Pausing for the restroom or a reply used to switch the guard off entirely — nobody watched for as long as the pause lasted. Now you state what you are doing and it watches against exactly that. Not verified on an emulator or a real device; if anything is wrong, roll back to v1.95.1");
        e1960.tryIt = s("开始一个任务，点暂停，目的选「回电话」再补一句具体做法（如「用微信回王老师床单的事，回完就回来」），开始暂停后打开微信回消息——应不弹问询；再去刷一会儿短视频——应弹问询、上面写的是暂停目的；被抓后看知行指数，分神数不变",
                "Start a task, tap pause, pick a purpose and add how you will do it, then reply to a message in WeChat — no inquiry should appear. Then watch short videos for a while — an inquiry should appear, referring to the pause purpose. Afterwards check the score: the distraction count must not have moved");
        out.add(e1960);

        Entry e1951 = new Entry("v1.95.1", "2026-11-26");
        e1951.add(new Group(s("修复", "Fixed"),
                s("加时点一次到位：结束检查页和过半页点一个加时时长，第一次点先过「动机至善，私心了无」自问——原先答完还要在同一个时长上再点一次才生效；现在答完直接按你点的那个时长加时，不用点第二次（自问本身不变，同一页里仍只问一次）",
                  "One tap to extend: on the end-check and half-way pages, the first tap on an extension duration still passes the 'pure motive' self-check — but previously you had to tap the same duration a second time after answering. Now the tapped duration is applied as soon as you answer (the self-check itself is unchanged and is still asked only once per page)")));
        e1951.why = s("你反馈每次加时都要在同一个分钟数上点两遍，太绕。门保留，只去掉多余的那一次点。本版未经模拟器/真机验证，有问题回滚 v1.95.0",
                "You reported that every extension took two taps on the same number of minutes. The gate stays; only the redundant second tap is gone. Not verified on an emulator or a real device; if anything is wrong, roll back to v1.95.0");
        e1951.tryIt = s("等一个任务时间到，在结束页点「+10 分钟」，答完自问应直接加时并关页；或在过半页点一个加时按钮，答完自问累计立刻更新",
                "Let a task run out, tap '+10 min' on the end page and answer the self-check — the extension should apply and the page close. Or tap an extension button on the half-way page and watch the added total update right after you answer");
        out.add(e1951);

        Entry e1950 = new Entry("v1.95.0", "2026-11-26");
        e1950.add(new Group(s("修复", "Fixed"),
                s("守卫云端判定加保险：云端语义判定说「与任务不相关」但置信低于 0.70 时，不再直接当成分神终判，改按放行处理；只有把握够大的判定才会弹问询",
                  "A safety net for cloud verdicts: when the cloud semantic judge says 'unrelated' with confidence below 0.70, the frame is released instead of treated as a final distraction verdict — only verdicts the judge is sure about can raise an inquiry"),
                s("同一份云端判定在 5 分钟缓存里被重复采样到时，不再算作第二次独立命中；问询仍需要两次相互独立的命中才会弹",
                  "The same cloud verdict reused from the 5-minute cache no longer counts as the second independent hit; an inquiry still needs two independent hits")));
        e1950.why = s("出现过自相矛盾的误判——在弦歌里读经典，云端却判「与任务中的经典无关」。先给云端判定加一道保险，宁可慢一点确认，也不冤枉正在做的事。本版未经模拟器/真机验证，有问题回滚 v1.94.0",
                "The cloud judge once contradicted itself: reading the classics in the classics app was judged 'unrelated to the classics in the task'. Cloud verdicts get a safety net first — slower to confirm, but no more false convictions. Not verified on an emulator or a real device; if anything is wrong, roll back to v1.94.0");
        e1950.tryIt = s("正常开始任务计时使用即可；真正分神且云端高置信的新判定，仍会照常弹问询页",
                "Just start timing tasks as usual; a genuine distraction with a fresh, high-confidence cloud verdict still raises the inquiry page as before");
        out.add(e1950);

        Entry e1940 = new Entry("v1.94.0", "2026-11-23");
        e1940.add(new Group(s("移除", "Removed"),
                s("去掉全部黑名单：通用兜底黑名单、各任务名单里的黑档、按软件类别（购物/短视频）直接判定、按购物/短视频关键词直接判定，一并取消；原来判黑的软件现在按灰档处理，不再一打开就弹问询",
                  "All blacklists are gone: the built-in generic blacklist, the black tier in every per-task list, conviction by app category (shopping / short video), and conviction by shopping / short-video keywords are all removed. Apps that used to be black are treated as grey now and no longer raise an inquiry the moment they open"),
                s("名单只剩白、灰两档：「软件名单」页也只剩这两组；手机里已存的旧名单不用等重新生成，装上这一版就按新口径生效",
                  "Lists keep only the white and grey tiers, and the App list page shows just those two groups. Lists already stored on the phone follow the new rule as soon as this version is installed — no need to wait for a regenerated list"),
                s("守卫改看内容：是不是分神，改由屏幕内容（黄图检测、与任务的相关性）和语义判定来定，不再凭名单、类别、关键词一刀切",
                  "The guard judges content instead: whether something is a distraction is decided by the screen content (the adult-content check, relevance to the task) and the semantic judge — no longer by lists, categories or keywords")));
        e1940.why = s("要买东西时，购物软件全在黑名单里，计时中一打开就被拦，根本没法用。判定改走内容，名单不再一刀切。本版未经模拟器/真机验证，有问题回滚 v1.93.0",
                "When you needed to buy something, every shopping app sat on a blacklist and was blocked the moment it opened during a timed task — the phone was unusable for buying. Verdicts move to content instead of one-cut lists. Not verified on an emulator or a real device; if anything is wrong, roll back to v1.93.0");
        e1940.tryIt = s("开始任意任务计时，打开京东或淘宝买东西，应不再一打开就弹问询；再打开任务的「软件名单」页，看是不是只剩白、灰两组",
                "Start timing any task, then open JD or Taobao to buy something — no inquiry should pop the moment the app opens. Then open the task's App list page and check it shows only the white and grey groups");
        out.add(e1940);

        Entry e1930 = new Entry("v1.93.0", "2026-11-21");
        e1930.add(new Group(s("新增", "New"),
                s("排超提醒：今天未完成任务还剩的时间超过今天还剩的时间时，在你切换任务、给任务加时、确认分神宽限这三个时刻，会自动打开「安排今日任务」页请你重新安排",
                  "Over-plan reminder: when the time left on today's unfinished tasks exceeds the time left today, the Plan Today page opens by itself at three moments — when you switch tasks, when you add time to a task, and when you confirm a distraction grace — so you can re-plan on the spot"),
                s("宽限的时间从你离开安排页才开始算，不会被安排页吃掉；弹过后 30 分钟内不重复弹（超额又多出 15 分钟以上除外）；今天还剩不足 15 分钟时不弹",
                  "Grace time only starts counting once you leave the Plan Today page, so the page cannot eat into it; after a pop, it stays quiet for 30 minutes (unless the overage grows by another 15 minutes or more), and it never pops when less than 15 minutes are left today")));
        e1930.why = s("排超往往到晚上才发现，这三个时刻是还来得及当场调整的关口。本版未经模拟器/真机验证，有问题回滚 v1.92.0",
                "Being over-planned usually only surfaces in the evening; these three moments are the points where there is still time to adjust on the spot. Not verified on an emulator or a real device; if anything is wrong, roll back to v1.92.0");
        e1930.tryIt = s("把今天的任务加到排超，再切换到另一个任务，看安排页是否自动打开；或在守卫问询页点一次「再看 3 分钟」",
                "Add tasks until today is over-planned, then switch to another task and see whether the Plan Today page opens by itself; or tap '3 more minutes' once on the guard inquiry page");
        out.add(e1930);

        Entry e1920 = new Entry("v1.92.0", "2026-11-21");
        e1920.add(new Group(s("改进", "Improved"),
                s("今天安排页顶部两个数换了口径：左边「未完成还剩」是今天未完成任务还剩的时长（按原时长算，与下面卡片的「还剩」加总一致），右边「今天还剩」是从现在到今天结束还剩的时间",
                  "The two numbers at the top of the Plan Today page mean something new: on the left, 'Unfinished' is the total time left on today's unfinished tasks (raw durations, matching the sum of the remaining minutes on the cards below); on the right, 'Left today' is the time left from now until the end of today"),
                s("行页顶部「必做」也改成未完成必做任务所剩的原时长（扣掉今天已经用掉的分钟，不再乘 1.5 缓冲）",
                  "The 'Must-do' figure at the top of the Tasks page is now also the raw time remaining on unfinished must-do tasks (minutes already used today deducted, no 1.5x buffer)")));
        e1920.why = s("原来顶部算的是日程块时长（含已完成任务留下的块、还乘 1.5 缓冲），与卡片对不上、容易误判今天到底还剩多少活。本版未经模拟器/真机验证，有问题回滚 v1.91.0",
                "The old top figures summed schedule-block lengths: blocks left behind by finished tasks still counted, and block lengths carried the 1.5x buffer, so the totals never matched the cards below and made it easy to misjudge how much work is left today. Not verified on an emulator or a real device; if anything is wrong, roll back to v1.91.0");
        e1920.tryIt = s("打开「安排今日任务」，看左边的数是不是下面卡片「还剩」分钟的加总；再回行页看顶部「必做」",
                "Open Plan Today and check that the left number equals the sum of the remaining minutes on the cards below; then go back to the Tasks page and look at 'Must-do' at the top");
        out.add(e1920);

        Entry e1910 = new Entry("v1.91.0", "2026-11-20");
        e1910.add(new Group(s("改进", "Improved"),
                s("五个提醒页也换成 99% 超大悬浮窗：打卡问询（过半/结束确认）、任务闹钟、暂停叫回、开始提醒、感恩页——划不走、按返回也关不掉，选了下一步才收回。加上上一版的盖屏和空档催促，十个全屏提醒页已换完七个，剩找下一件、晨间、走神问询三页随后换",
                  "Five more reminder pages are now 99% overlays: the check-in prompt (half-time and end-of-task confirmation), the task alarm, the resume reminder, the start reminder and the gratitude page - they cannot be swiped away or closed with Back, and only go away once you pick a next step. Together with the block cover and the idle nudge from the last release, seven of the ten full-screen reminder pages have now moved; the next-task picker, the morning page and the distraction inquiry follow next"),
                s("锁屏时、或没有悬浮窗权限时，仍走原来的全屏页面，不受影响",
                  "On the lock screen, or without the overlay permission, the original full-screen pages still appear, unchanged"),
                s("小适配：叫回页的「再歇一会」在大窗里直接整页列出选项，不再弹窗；打卡问询页的物理键盘快捷键在大窗里用不了（按钮都在，不影响使用）",
                  "Small adaptations: on the resume overlay, 'Rest a little longer' now lists its options right on the page instead of opening a pop-up; the check-in page's physical keyboard shortcuts do not work inside the overlay (every button is still there, so nothing is lost)")));
        e1910.why = s("全屏提醒页能被划走、退到后台，提醒就白弹了；99% 超大悬浮窗划不走、关不掉，必须选了下一步才收回。上一版已迁盖屏和空档催促，这一版再迁五个最常用的提醒页，十个全屏提醒页换完七个，剩下三页随后跟上。本版未经模拟器/真机验证（按指示直接发），有问题回滚 v1.90.0",
                "A full-screen reminder can be swiped away or sent to the background, and then it has fired for nothing; a 99% overlay cannot be swiped away or closed - it only goes away once you pick a next step. The last release moved the block cover and the idle nudge; this one moves the five most-used reminder pages, bringing the total to seven of ten, with the remaining three to follow. Not verified on an emulator or a real device (shipped directly as instructed); if anything is wrong, roll back to v1.90.0");
        e1910.tryIt = s("让一个任务计时到点结束，看问询大窗；或暂停一个任务等叫回到点，看叫回大窗",
                "Let a timed task reach its end and watch the check-in overlay; or pause a task and wait for the resume reminder overlay");
        out.add(e1910);

        Entry e1900 = new Entry("v1.90.0", "2026-11-20");
        e1900.add(new Group(s("改进", "Improved"),
                s("盖屏和空档催促改成 99% 超大悬浮窗——分神软件被封时的盖屏、空档太久的催促，现在以占满整个屏幕的悬浮窗出现，划不走、按返回也关不掉，必须选了下一步才会收回（暂停 30 秒的遮罩本来就是这样，这次把这套机制抽成了通用壳，后面所有全屏提醒都会陆续换成这种）",
                  "Block cover and idle nudge are now 99% overlays — the cover shown when a distracting app is blocked, and the nudge after a long idle gap, now appear as a floating window filling the whole screen: it cannot be swiped away or closed with Back, and only goes away once you pick a next step (the 30-second pause lock already worked this way; this release extracts that mechanism into a generic shell, and every full-screen reminder will move onto it in turn)"),
                s("锁屏时、或没有悬浮窗权限时，仍走原来的全屏页面，不受影响",
                  "On the lock screen, or without the overlay permission, the original full-screen pages still appear, unchanged"),
                s("小适配——盖屏上的「这是误判」在大窗里点按后，会转到原来的盖屏页完成申诉（写解释的输入框需要页面承载）",
                  "Small adaptation — tapping 'This is a mistake' on the overlay cover hands over to the original block page to finish the appeal (the explanation input needs a page to live on)")));
        e1900.why = s("全屏提醒页能被划走、退到后台，提醒就白弹了；99% 超大悬浮窗划不走、关不掉，必须选了下一步才收回。这一版先把暂停遮罩的大窗机制抽成通用壳，迁了盖屏和空档催促两页，其余全屏提醒后面陆续跟上。本版未经模拟器/真机验证（按指示直接发），有问题回滚 v1.89.0",
                "A full-screen reminder can be swiped away or sent to the background, and then it has fired for nothing; a 99% overlay cannot be swiped away or closed — it only goes away once you pick a next step. This release extracts the pause lock's big-window mechanism into a generic shell and moves the first two pages (the block cover and the idle nudge) onto it; the remaining full-screen reminders follow in later releases. Not verified on an emulator or a real device (shipped directly as instructed); if anything is wrong, roll back to v1.89.0");
        e1900.tryIt = s("触发一次盖屏（把被封软件打开），或让任务空档到催促出现",
                "Trigger a block cover (open a blocked app), or let a task sit idle until the nudge appears");
        out.add(e1900);

        Entry e1890 = new Entry("v1.89.0", "2026-11-20");
        e1890.add(new Group(s("新增", "New"),
                s("每周重复——任务可以设成每周重复并勾选星期几（比如周一、三、五），编辑任务时可选；知行指数和每日滚入都按你选中的日子算，没选中的日子不算漏做",
                  "Weekly repeat — a task can repeat every week on the weekdays you tick (say Mon/Wed/Fri), chosen when editing the task; the unity index and the daily rollover count only the days you picked, and days you did not pick never count as missed"),
                s("任务说明——编辑任务时可填一句「任务说明」，守卫判定会把说明纳入参考，减少误判",
                  "Task description — when editing a task you can add a one-line description; the guard's judgement takes it into account, so fewer verdicts are mistakes"),
                s("误判随时可申诉——守卫问询页的「这是误判」任何时候都可点，盖屏时也能申诉；中、难档写一句解释后交 AI 复核（会带上任务说明）；AI 通道不可用时等 5 秒可跳过复核",
                  "Appeal any time — 'This is a mistake' on the guard check page can be tapped whenever it appears, and you can appeal from the block screen too; on Medium and Hard, write a short explanation and an AI re-checks it (the task description goes along); if the AI channel is unavailable, wait 5 seconds and you can skip the re-check")));
        e1890.add(new Group(s("改进", "Improved"),
                s("悬浮窗上可以直接改任务名（点标题编辑）；叫回页点「换下一个任务」直达行页选任务",
                  "Rename a task right on the floating window (tap the title to edit); on the call-back page, tapping 'next task' now jumps straight to the Act page to pick one")));
        e1890.why = s("重复此前只有「每天」一种，按星期做的事建不了；守卫判定不了解任务的特殊情况，误判了申诉入口又受限。每周的星期选择和任务说明目前先存本机，云端同步要等 11 月 24 日数据库解封、补上两列后自动跟上，本机数据不会丢。本版未经模拟器/真机验证（功能合并版，按指示直接发），有问题回滚 v1.88.0",
                "Repeat used to be daily-only, so weekday-based tasks could not exist; and the guard judged without knowing a task's circumstances, while the appeal entry was restricted. Weekday picks and task descriptions live on the phone for now; cloud sync catches up automatically once the database is unblocked on Nov 24 and the two columns are added, and nothing on the phone is lost. This version has not been verified on an emulator or a real device (a feature-merge release, shipped directly as instructed); if anything is wrong, roll back to v1.88.0");
        e1890.tryIt = s("编辑任意任务→重复选「每周」→勾几天保存，看列表与日历；给常用任务填说明，再触发一次问询看判定",
                "Edit any task, set repeat to Weekly, tick a few days and save, then check the list and the calendar; add a description to a task you use often, then trigger a guard check and watch the verdict");
        out.add(e1890);

        Entry e1880 = new Entry("v1.88.0", "2026-11-16");
        e1880.add(new Group(s("新增", "New"),
                s("暂停 30 秒盖屏提醒——任务暂停后 30 秒还没选下一步，悬浮窗会放大盖满屏幕，把你拉回来选下一步",
                  "A full-screen pause reminder — if a task has been paused for 30 seconds with no next step chosen, the floating window expands to fill the screen and pulls you back to pick one")));
        e1880.add(new Group(s("改进", "Improved"),
                s("走神问询页的「这是误判」现在每次都显示——不再只在当天第一次问询时出现，真误判时随时能申诉",
                  "The 'This is a mistake' button on the drift check page now shows every time — no longer only on the first check of the day, so a real mistake can be appealed whenever it happens")));
        e1880.add(new Group(s("修复", "Fixed"),
                s("堵上两个暂停后没人叫回的漏洞——暂停不再可能无声无息地一直挂着",
                  "Closed two holes where a pause could hang forever with nothing calling you back")));
        e1880.why = s("误判入口藏起来，真误判时没法申诉；暂停后人容易就此散掉，盖屏是把你拉回来的最后一道。本版未经模拟器/真机验证",
                "A hidden appeal button means a real mistake cannot be appealed, and after a pause it is easy to drift away for good — the full-screen cover is the last resort that pulls you back. This version has not been verified on an emulator or a real device");
        e1880.tryIt = s("触发一次走神问询，看「这是误判」在不在；同一天再触发第二次，它也应该在。然后开始一个任务、暂停、放着别动 30 秒，看悬浮窗是否放大盖满屏幕",
                "Trigger a drift check and look for 'This is a mistake'; trigger a second one the same day — it should still be there. Then start a task, pause it, and leave it alone for 30 seconds to see the floating window expand full-screen");
        out.add(e1880);

        Entry e1870 = new Entry("v1.87.0", "2026-11-15");
        e1870.add(new Group(s("新增", "New"),
                s("「找下一个任务」3 分钟倒计时——结束检查页点「做完了」，悬浮窗立刻开始 3 分钟倒计时找下一件；到点还没开始，自动弹出「下一个任务」页；期间衔接守卫不重复打扰，一开始新任务倒计时立刻取消",
                  "A 3-minute find-the-next-task countdown — tap Done on the end check page and the floating window immediately starts counting down 3 minutes to pick what's next; if nothing has started when it runs out, the Next Task page opens on its own; the between-task guard stays quiet meanwhile, and starting any task cancels the countdown at once")));
        e1870.add(new Group(s("修复", "Fixed"),
                s("悬浮窗到点不再消失——计时结束等确认时悬浮窗一直都在；被系统收走也会自动重建回来",
                  "The floating window no longer vanishes at time-up — it stays on screen while the end-of-task confirmation is pending, and if the system tears it down it rebuilds itself"),
                s("点「做完了」后不再闪现下一个任务约一秒——悬浮窗立刻换成倒计时",
                  "No more one-second flash of the next task after tapping Done — the floating window switches to the countdown immediately"),
                s("计时结束点通知直达响铃页或结束检查页，不再误开主界面把确认页弄丢；响铃页被系统回收时也会补拉检查页",
                  "Tapping the timer notification at time-up now lands on the ring page or the end check page instead of the home screen, and if the system reclaims the ring page the check page is still brought up"),
                s("「下一个任务」页的候选不再列 AI 任务（AI 任务不可计时）",
                  "The Next Task page no longer lists AI tasks as candidates (they cannot be timed)")));
        e1870.why = s("悬浮窗偏偏在到点这个最要紧的时刻消失、还不回来；两件任务之间的空档也缺一点紧迫感",
                "The floating window disappeared at the very moment it mattered most and never came back, and the gap between two tasks had no gentle push");
        e1870.tryIt = s("开始一个 1 分钟的任务，等它结束（或在检查页点「做完了」），看悬浮窗的 3 分钟倒计时；什么都别开始，等倒计时走完，看选任务页自己弹出来",
                "Start a 1-minute task and let it end (or tap Done on the check page) — watch the 3-minute countdown in the floating window; start nothing, and when it runs out the task picker opens on its own");
        out.add(e1870);

        Entry e1860 = new Entry("v1.86.0", "2026-11-15");
        e1860.add(new Group(s("改进", "Improved"),
                s("行页页头变简洁——只剩「行」和必做·空两个数，右上角两个图标：第一个进今天安排、第二个开日历",
                  "A simpler Act header — just Act plus Must-do · Free, with two icons at the top right: the first opens Plan, the second the calendar"),
                s("菜单按钮补齐——今天、知、合一三页左上角都有了三横线，任意一页都能打开抽屉",
                  "The menu button is on every page — Today, Know and Oneness now have the ☰ at their top left too, so the drawer opens from anywhere")));
        e1860.why = s("页头信息太多占地方，菜单入口又只有行页才有",
                "The header carried too much and took up space, and the menu lived only on the Act page");
        e1860.tryIt = s("切到今天或知页，点左上角三横线开抽屉；回行页试右上角两个图标",
                "Go to Today or Know and tap the ☰ at the top left; back on Act, try the two icons at the top right");
        out.add(e1860);

        Entry e1850 = new Entry("v1.85.0", "2026-11-14");
        e1850.add(new Group(s("新增", "New"),
                s("「今天」页——底部多了第一签「今天」，打开知行先落这一页",
                  "A Today tab — the bottom bar gains a first tab, Today, and KnowDo now opens on it"),
                s("晨间打卡——今天页第一张卡就是打卡入口（并页时挪丢了，现在回到每天的第一屏）",
                  "Morning check-in — the first card on Today is the check-in entry (lost when pages merged; now back on the first screen of every day)"),
                s("AI 建议——白天每小时刷新一条，主推一件任务（小卡点一下就开始），还会点名要赶早的事与没回的重要邮件；卡旁「给 AI 回复」，在卡下写完发送，自动跳到 Muse 接着这条建议聊",
                  "AI advice — refreshed hourly through the day, leading with one task to start (tap the mini card's button to begin), and naming what should not wait and which important mail is unanswered; Reply to AI beside the card lets you answer right there and lands in Muse with the advice and your reply filled in"),
                s("今日同页——今天的日记展开着，今早推荐的原则也在这一页",
                  "All on one page — today's diary in full, and this morning's recommended principle, are right here too")));
        e1850.why = s("一天的要紧事收在一屏，打开就知道先做什么",
                "The day's essentials on one screen: open the app and you know what to do first");
        e1850.tryIt = s("打开知行 → 今天页，看 AI 建议卡，点任务小卡的开始钮",
                "Open KnowDo → Today, read the AI advice card, and tap the start button on its task card");
        out.add(e1850);

        Entry e1840 = new Entry("v1.84.0", "2026-11-14");
        e1840.add(new Group(s("改进", "Improved"),
                s("任务软件名单改为只存在手机本地，不再同步到云端；新名单仍由云端生成，经一次性传递送到手机，取走后云端不保留",
                  "Per-task app lists now live only on this phone and no longer sync to the cloud; new lists are still generated in the cloud and passed over once — once the phone picks one up, the cloud keeps nothing")));
        e1840.why = s("名单存在云端让每次同步都搬运大量重复数据、耗流量；改成本地后同步更轻、流量大降，不同设备之间也不再互相影响名单",
                "Keeping lists in the cloud made every sync carry a large pile of repeated data and burn bandwidth; local-only lists make sync lighter, cut the traffic sharply, and stop devices from affecting each other's lists");
        e1840.tryIt = s("开始一个以前没做过的新任务，等几分钟，名单会像以前一样自动出现；已有任务的名单不受影响",
                "Start a task you have never done before and wait a few minutes — its list appears automatically, just as before; lists for existing tasks are unaffected");
        out.add(e1840);

        Entry e1830 = new Entry("v1.83.0", "2026-11-12");
        e1830.add(new Group(s("新增", "New"),
                s("守卫难度——「设置 → 守卫」可选简单／中等／困难，默认中等",
                  "Guard difficulty — Settings → Guard offers Easy / Medium / Hard, Medium by default"),
                s("深呼吸——中等以上选「再看几分钟」先做一段深呼吸，次数越多越久（15 秒起翻倍、最长 120 秒），呼吸完宽限才开始",
                  "A breath first — on Medium and up, a few more minutes starts with a deep-breathing pause that grows with use (15 seconds, doubling, up to 120); the grace begins only after it"),
                s("切换任务——分神提醒页多了「切换任务」，可直接去选下一个任务",
                  "Switch task — the drift page gains a Switch task button that takes you straight to picking the next task"),
                s("困难难度——「这是误判」需写一句解释由 AI 判定；可设每天最多宽限几次",
                  "Hard level — a false-alarm claim takes one line of explanation for the AI to judge, and you can cap how many graces a day allows")));
        e1830.add(new Group(s("改进", "Improved"),
                s("设置页——首页只留分类，具体设置收进二级菜单，一个没少",
                  "Settings — the first page now holds only categories; every setting lives one level down, and none is gone"),
                s("改名与顺序——「盖住 3 分钟」改名「暂停软件 3 分钟」（另两档「关掉软件」「放到后台」）；提醒页先选再看多久、再选到点处置",
                  "Renamed and reordered — Block for 3 minutes is now Pause this app for 3 minutes (the other two: Close this app, To background); the drift page asks how long first, then what happens at the end")));
        e1830.why = s("让宽限先付一段呼吸的成本，冲动自己会退；误判仍留出口，但难度越高出口越正式",
                "A grace now costs a breath first, and the impulse fades on its own; the false-alarm door stays open at every level — the higher the level, the more formal it gets");
        e1830.tryIt = s("设置 → 守卫选「中等」，开始一个任务后打开黑名单软件，选「再看 3 分钟」，先深呼吸 15 秒",
                "Settings → Guard, pick Medium; start a task, open a blacklisted app, choose 3 more minutes — and breathe for 15 seconds first");
        out.add(e1830);

        Entry e1820 = new Entry("v1.82.0", "2026-11-11");
        e1820.add(new Group(s("新增", "New"),
                s("「知」页改版为「致良知」——志、明、戒、察、问、人六组，习惯并入戒组",
                  "The Know page is now Liangzhi, in six groups — Aspiration, Mind, Precepts, Reflect, Questions, People — with habits folded into Precepts"),
                s("志与价值观成为聊聊的底色——AI 回答时会以你的志和价值观为准",
                  "Your aspiration and values are now the AI's backdrop in Chat — its answers are held to them"),
                s("六组页顶各有一句格言",
                  "Each of the six groups opens with a line of maxim")));
        e1820.add(new Group(s("改进", "Improved"),
                s("底部签去掉「习惯」，习惯到「知」页戒组里找；每日自读与每周目标反思移到志组",
                  "The Habits tab is gone — find habits under Precepts on the Know page; Daily Self-Reading and the Weekly Goal Review moved to Aspiration")));
        e1820.why = s("「知」原来只是个收藏夹，习惯又单住一页；并到一处、按致良知的六个面摆开，知道什么、守什么、做了没做到，才能在一页里对上账",
                "Know used to be a mere collection and habits lived on their own page; brought together in the six faces of Liangzhi, what you know, what you hold to, and what you actually did can finally be checked against each other on one page");
        e1820.tryIt = s("打开底部「知」页签：①顶部看志与价值观，点块里改志、点价值观那一行进去写你的价值观 ②点「戒」，守与行两段里习惯卡都在，打卡、加减跟以前一样 ③点「志」，每日自读与每周目标反思的卡在这里 ④点「察」，日记上方有写日记状态卡，下面还有动机与「过」 ⑤去「聊聊」问一句，回答会带着你的志与价值观的底色",
                "Open the Know tab: 1) at the top are your aspiration and values — tap the block to edit the aspiration, tap the values row to write your values 2) tap Precepts: habit cards sit in Hold back and Act, checking in and counting work as before 3) tap Aspiration: the Daily Self-Reading and Weekly Goal Review cards live there 4) tap Reflect: the diary status card sits above the diary, with Motive and Faults below 5) ask something in Chat — the reply carries your aspiration and values as its backdrop");
        out.add(e1820);

        Entry e1810 = new Entry("v1.81.0", "2026-11-11");
        e1810.add(new Group(s("改进", "Improved"),
                s("行页排序认跳过——跳过今天的重复任务按效期排到下一次，今天真正到期的排最前",
                  "The task list sorts by effective date — a repeating task skipped today moves to its next occurrence, so what is truly due today comes first"),
                s("行页里被跳过的任务在截止日旁标「（跳过）」",
                  "A skipped task is marked (skipped) next to its due date in the task list")));
        e1810.why = s("跳过之后它如果还占着今天的位置，列表看起来就像今天还要做它；按效期排位，打开行页先看到的就是今天真正要做的事",
                "If a skipped task still sat in today's place, the list would look as if it were still on for today; sorting by effective date means the list opens with what today really asks of you");
        e1810.tryIt = s("在今天安排页对一件每日任务点「跳过今天」，再回行页看：它的截止日旁多了「（跳过）」，位置也排到了今天真正到期的任务后面",
                "Skip a daily task for today on the Plan today page, then look at the task list: it is marked (skipped) by its due date, and it now sits behind the tasks truly due today");
        out.add(e1810);

        Entry e1800 = new Entry("v1.80.0", "2026-11-11");
        e1800.add(new Group(s("新增", "New"),
                s("分神处置「盖住 3 分钟」——问询页选完宽限，时间一到那个软件被盖住 3 分钟",
                  "A new drift response, Block for 3 minutes — pick a grace length on the inquiry page, and when it runs out that app is covered for 3 minutes"),
                s("设置页「提前解封」——每天一次，只能在设置页解",
                  "Unblock early in Settings — once a day, and only from Settings")));
        e1800.add(new Group(s("改进", "Improved"),
                s("问询页改版——不再问做到了/没有，选「最后再看多久」即可；宽限时长 1/3/5 分钟",
                  "The inquiry page is redone — it no longer asks whether you did right; just pick how long a last look you want: 1, 3 or 5 minutes")));
        e1800.why = s("选宽限就说明心里清楚是在分神，与其再问一遍对错，不如把处置做实：宽限一到就盖住，躲不开、也不必硬碰硬退掉",
                "Choosing a grace already says you know you are drifting — instead of asking right or wrong again, make the response real: when the grace runs out the app is covered, no dodging it and no need to force-quit it either");
        e1800.tryIt = s("更新后在任务中打开一个会触发问询的软件：①看问询页是不是只剩「最后再看多久」四个钮 ②点「再看 1 分钟」，等 1 分钟到点，看那个软件被盖住、盖屏上有倒计时 ③把那个软件切到后台再切回来，看盖屏还在；切去别的软件不受影响 ④去设置页看「提前解封」，点一次解封，再看它变成「今天已解封过」",
                "After updating, open an app that triggers the inquiry during a task: 1) check the inquiry page now only has the four last-look buttons 2) tap 1 more minute, wait for the minute to run out, and see that app covered with a countdown on the cover 3) switch that app away and back — the cover is still there; other apps are unaffected 4) open Settings, find Unblock early, unblock once, then see it turn into Already used today");
        out.add(e1800);

        Entry e1790 = new Entry("v1.79.0", "2026-11-11");
        e1790.add(new Group(s("新增", "New"),
                s("重复任务可以「跳过今天」——今天安排页的卡片上点「跳过」，今天就不做、也不算没完成，明天照常出现；点错了在「其他重要任务」里点「恢复」捞回来",
                  "Repeating tasks can skip today — tap Skip on a card in Plan today and it rests for today without counting as missed, back as usual tomorrow; tapped by mistake? Bring it back with Restore in Other important tasks")));
        e1790.add(new Group(s("改进", "Improved"),
                s("添加任务／跟 AI 一起添加任务／排进今天的日程／开始今天 四个按钮并成一排，固定在页面最下方，页面滚到哪都在；键盘弹起时它会贴在键盘上方",
                  "Add task / Add with AI / Plan into today / Start today now sit in one row pinned to the bottom of the page, there wherever you scroll; when the keyboard opens, the bar rests right above it")));
        e1790.add(new Group(s("修复", "Fixed"),
                s("「跟 AI 一起添加任务」面板打开后只剩标题、聊天区和输入框不显示的问题",
                  "The Add tasks with AI panel opening to just its title, with the chat area and input box missing")));
        e1790.add(new Group(s("移除", "Removed"),
                s("页面顶部的两行诊断小字",
                  "The two small diagnostic lines at the top of the page")));
        e1790.why = s("跳过是给每天重复的事留一个「今天先放一放」的出口，不必删除也不必硬撑；按钮吸底是省得每次都要滑到页面顶上找",
                "Skip gives daily repeating things a way to rest for a day — no deleting it, no forcing through; the pinned bar saves scrolling back to the top to find the buttons every time");
        e1790.tryIt = s("更新后打开「今天安排」：①给太极或读经典点一次「跳过」，看它今天消失、分数不变，明天还来 ②滑到页面底部，看四个按钮还钉在屏幕最下方 ③点「跟 AI 一起添加任务」，看聊天框和输入框都在，能打字",
                "After updating, open Plan today: 1) tap Skip once on Taiji or Read the classics — it vanishes for today, your score unchanged, and it is back tomorrow 2) scroll to the bottom and see the four buttons still pinned to the bottom of the screen 3) tap Add tasks with AI and check the chat box and input box are both there and you can type");
        out.add(e1790);

        Entry e1780 = new Entry("v1.78.0", "2026-11-11");
        e1780.add(new Group(s("修复", "Fixed"),
                s("「今天安排」页打开后中间一片空白、任务卡不显示的问题修好了——整页改成从上往下排的一个滚动页，内容自己撑开，不再被压没",
                  "The Plan today page opening to a blank middle with no task cards is fixed — the whole page is now one scrolling column that sizes itself, so nothing gets squeezed away")));
        e1780.add(new Group(s("改进", "Improved"),
                s("「排进今天的日程」「开始今天」挪到页面上方并排一行，进页面就能点，时间账跟着页面一起滚",
                  "Plan into today and Start today moved to the top side by side, reachable the moment the page opens; the time ledger scrolls along with the page"),
                s("任务数据多一层保险：某一条任务数据损坏时只跳过那一条；整份数据读不出来时先把原文件备份一份再继续",
                  "Task data gains a safety net: one corrupt task is skipped on its own, and if the whole file cannot be read it is backed up first before anything else happens")));
        e1780.why = s("1.77 的诊断数字显示原分栏结构把中间区域压没了，这版换成整页滚动",
                "The 1.77 diagnostics showed the old split layout was crushing the middle area flat, so this version switches to a single scrolling page");
        e1780.tryIt = s("更新后打开「今天安排」，从上往下滑，看时段条和任务卡片是否都显示出来、能不能滑到底",
                "After updating, open Plan today and scroll down — check the time strip and task cards all show, and that you can scroll to the bottom");
        out.add(e1780);

        Entry e1770 = new Entry("v1.77.0", "2026-11-10");
        e1770.add(new Group(s("改进", "Improved"),
                s("这一版是定位用的：今天安排页页头多了一行小字，报这一页各区域的实际高度",
                  "This release is for pinpointing a fault: the Plan today header gains a small line reporting the actual heights of this page's regions")));
        e1770.why = s("这一页的空白修过一次没打中，这次先把证据拿全，再动手修",
                "This page's blankness was fixed once and missed — this time we gather the evidence first, then fix");
        e1770.tryIt = s("打开今天安排页，把整页截一张图发给我——图里那行小字会告诉我们空白出在哪一层",
                "Open Plan today and send a screenshot of the whole page — the small line in it will tell us which layer the blankness sits in");
        out.add(e1770);

        Entry e1760 = new Entry("v1.76.0", "2026-11-10");
        e1760.add(new Group(s("新增", "New"),
                s("合一页的分数能点了：进去看走势曲线，一个月按天看、一年按周看",
                  "The score on the Oneness page is tappable now: a trend curve inside — by day for a month, by week for a year"),
                s("曲线可以切换：知行指数、原则践行、动机至善，三条轮着看",
                  "Three curves to switch between: the unity index, principle practice, and purity of motive")));
        e1760.add(new Group(s("改进", "Improved"),
                s("每天的分数会定格存成一张「成绩单」，曲线只读成绩单，攒再久也不卡",
                  "Each day's score is frozen into a daily report card; the curve reads only those, so it never slows down however much piles up")));
        e1760.why = s("分数不只看今天，也要看见自己这一路是怎么走过来的",
                "A score is not only about today — it should show the road you have walked to get here");
        e1760.tryIt = s("点合一页圆圈里的分数，手指在曲线上滑，看每一周的构成",
                "Tap the score in the ring on the Oneness page and slide along the curve to see what each week is made of");
        out.add(e1760);

        Entry e1750 = new Entry("v1.75.0", "2026-11-10");
        e1750.add(new Group(s("新增", "New"),
                s("任务完成时会问一句：这件事上，你做到关联的原则了吗——做到了、没做到、没考虑，各记各的",
                  "When a task finishes, you are asked whether you lived up to its linked principle — did it, didn't, or never thought of it; each answer is kept its own way"),
                s("「知」的原则列表每条旁边能看到知行合一比例，点进去能看历次践行记录",
                  "Each principle in Know now shows its unity-of-knowing-and-doing ratio right in the list, and tapping in shows its practice history")));
        e1750.add(new Group(s("改进", "Improved"),
                s("加时前的动机自问多了「没考虑」一档，合一页的比例按三档显示",
                  "The motive self-question before extending gains a third choice — never thought of it — and the Oneness page now breaks the ratio into three"),
                s("答「没考虑」会撤掉不贴切的原则关联，AI 以后不再这么配",
                  "Answering that you never thought of it removes an ill-fitting principle link, so the AI will not pair them that way again")));
        e1750.why = s("原则不是挂在墙上的，是要在每件事上照见自己做没做到",
                "A principle is not meant to hang on the wall — it is there to mirror, in each task, whether you actually lived it");
        e1750.tryIt = s("做完一个有关联原则的任务，在完成页答一次，再去原则页看比例变化",
                "Finish a task that has a linked principle, answer once on the finish page, then open the Principles list to see the ratio move");
        out.add(e1750);

        Entry e1740 = new Entry("v1.74.0", "2026-11-10");
        e1740.add(new Group(s("新增", "New"),
                s("建任务时可以选「给 AI 做」，提交后作者的 AI 助手会在幕后接单开工",
                  "A new task can be marked \"For the AI\": once saved, the author's AI assistant picks it up and works on it in the background"),
                s("行页顶部多了「做任务的人」筛选：全部／我本人／我的 AI",
                  "The Do tab gains a who-does-it filter at the top: All / Mine / My AI")));
        e1740.add(new Group(s("改进", "Improved"),
                s("AI 任务带朱砂标记和状态，不排进日程、不占时间账",
                  "AI tasks carry a vermilion marker and a status; they never enter your schedule or your time budget")));
        e1740.why = s("有些事不必亲手做，交出去，你只看结果、拍板最后一步",
                "Some things need not be done by hand — hand them over, review the result, and decide only the final step");
        e1740.tryIt = s("新建一个任务选「给 AI 做」，过几分钟回来看它变成「进行中」",
                "Create a task, choose \"AI does it\", and come back in a few minutes to see it turn \"In progress\"");
        out.add(e1740);

        Entry e1730 = new Entry("v1.73.0", "2026-11-10");
        e1730.add(new Group(s("新增", "New"),
                s("自读类习惯在习惯页有了正经的卡片，能直接看到累计读了多少遍",
                  "Reading habits get a proper card on the Habits tab, with the total number of readings right on it"),
                s("阅读页点「读完一遍」就累计一遍，同一天读几遍记几遍",
                  "On the reading page, each tap of \"Finished one reading\" counts one — read it several times in a day and it counts that many")));
        e1730.add(new Group(s("改进", "Improved"),
                s("自读全文可以在阅读页直接编辑",
                  "The reading text can now be edited right on the reading page"),
                s("云端协助整理的自读全文会自动同步到手机",
                  "A reading text tidied up in the cloud now syncs to the phone on its own")));
        e1730.why = s("「每日自读」是个特殊习惯，要找得到、能编辑、记得住一共读了多少遍",
                "The daily self-reading is a special habit: it must be findable, editable, and remember how many times it has been read in all");
        e1730.tryIt = s("打开习惯页点「每日自读」，读完点「读完一遍」，看累计遍数加一；晨间页的自读块上也能看到累计遍数",
                "Open the Habits tab and tap your daily reading; when you finish, tap \"Finished one reading\" and watch the total go up by one — the morning page's reading block shows the total too");
        out.add(e1730);

        Entry e1720 = new Entry("v1.72.0", "2026-11-09");
        e1720.add(new Group(s("新增", "New"),
                s("加时之前，先问一句动机",
                  "Before extending, one question about motive"),
                s("每次加时之前，会先出现一句自问「动机至善，私心了无」，点「有」或「没有」都能继续加时",
                  "Before every extension a self-question appears — pure motive, no selfishness — and tapping Yes or No both let you go on to extend"),
                s("每次的回答都会记下来，在「合一」页能看到「有」的比例（今日与累计）",
                  "Every answer is kept, and the Oneness page shows the share of Yes, today and all time"),
                s("「知」里的原则现在可以和习惯关联",
                  "Principles in Know can now be linked to habits")));
        e1720.why = s("加时是最容易掺私心的地方，先问一句动机再加时；回答攒成比例，就能看见自己有多少次是真心在做",
                "Extending is where selfishness slips in most easily, so ask about motive first; gathered into a ratio, the answers show how often the work is truly wholehearted");
        e1720.tryIt = s("随便开始一个任务，计时结束或在检查页点加时，先回答自问再选加时时长；然后打开底部「合一」页看比例；在「知」的原则页打开「动机至善，私心了无」可以给它关联一个习惯",
                "Start any task; when it ends, or when you extend from a check page, answer the question first, then pick how long; then open the Oneness tab at the bottom to see the ratio; on the Know tab, open the principle Pure motive, no selfishness to link it to a habit");
        out.add(e1720);

        Entry e1710 = new Entry("v1.71.0", "2026-11-06");
        e1710.add(new Group(s("新增", "New"),
                s("在任务的编辑页最下面多了「关联」：能把这个任务连到某个人、某条原则，可连多个",
                  "Task edit pages gain a Links section at the bottom: link a task to a person or a principle - as many as you like"),
                s("反过来，在人名和原则的页面里也能看到它挂着哪些任务，点一下就打开",
                  "The other way round too: a person's or a principle's page lists its tasks, and tapping one opens it"),
                s("任务卡上会带一行小字，写着它关联了谁、哪条原则",
                  "Task cards carry a small line naming the people and principles they are linked to")));
        e1710.why = s("任务不再是孤立的一条条：它连着的人和原则，就是你做这件事的来由——把它们连起来，知和行才对得上账",
                "A task never stands alone: the people and principles behind it are why you do it - linking them is how knowing and doing line up");
        e1710.tryIt = s("打开《轴心时代》的编辑页，在关联区搜「予然」连上；再去知页打开杨予然，看任务在不在他名下",
                "Open the Axial Age task's edit page, search for the person in the Links section and link him; then open that person on the Know tab and check the task is listed under him");
        out.add(e1710);

        Entry e1700 = new Entry("v1.70.0", "2026-11-06");
        e1700.add(new Group(s("修复", "Fixed"),
                s("这一页的毛病修了：以前会只剩页头、任务卡画不出来，现在整页按硬尺寸重画",
                  "This page is fixed: it could end up showing only the header with the task cards missing - the whole page is now drawn with hard layout sizes"),
                s("页头下面多了一行小字：载入了多少任务、多少段日程、画了多少张卡，一眼能看出数据到没到",
                  "A small line under the header now shows how many tasks loaded, how many blocks today has, and how many cards were drawn - you can tell at a glance whether the data arrived"),
                s("万一哪一区画不出来，会在原地写明并能点一下重试，不会再整页静默空白",
                  "If a section ever fails to draw, it now says so in place and retries on tap instead of leaving the whole page silently blank")));
        e1700.why = s("你打开今天安排只剩页头、下面全空白——查清了数据都在、坏在画法，这版把整页重画，还让它自己会报信",
                "You opened Plan today to a header over a blank page - the data was all there, the drawing was at fault; this release redraws the whole page and makes it report its own state");
        e1700.tryIt = s("打开今天安排页，看页头下那行小字三个数对不对（任务数应是你的任务总数、日程段数应是今天排的段数）；任务卡应全部出现",
                "Open Plan today and check the three numbers in the small line under the header (tasks should be your total task count, blocks the number of blocks planned for today); all the task cards should show");
        out.add(e1700);

        Entry e1690 = new Entry("v1.69.0", "2026-11-05");
        e1690.add(new Group(s("改进", "Improved"),
                s("检查变密了：随机 10–20 秒查一次（原来 15–45 秒）",
                  "Checks are denser now: one every 10–20 seconds at random (was 15–45)"),
                s("有网时，屏幕内容跟任务合不合拍一律由云端 AI 终判；本地小模型只在没网时兜底",
                  "While you're online, whether the screen fits your task is always settled by the cloud AI; the on-device model only steps in offline"),
                s("本地小模型下载的毛病修了：哪一片坏了会写明数字并单独重下，下好还要自检能用才算数",
                  "The on-device model download is fixed: a bad shard now says exactly which one and by how much, retries on its own, and the model must pass a self-check before it counts as ready"),
                s("每次判定都留了痕：是本地判的、云端判的、还是断网时兜底判的，日志里分得清清楚楚",
                  "Every verdict now leaves a trace: judged on-device, by the cloud, or by the offline fallback — the log tells them apart")));
        e1690.why = s("你说分神时守卫常常察觉不到——这版把检查变密、终判换成云端优先，并让每次判定都留痕，漏判能查账",
                "You said the guard often misses your distractions — this release densifies the checks, makes the cloud the first judge, and leaves a trace for every verdict so misses can be audited");
        e1690.tryIt = s("开个任务去刷购物软件，看守卫多快有反应；再开飞行模式刷一会儿，关掉飞行模式后到守卫日志里能看到标着离线裁决的记录",
                "Start a task and browse a shopping app to see how fast the guard reacts; then browse a while in airplane mode, turn it off, and look for the offline-verdict records in the guard log");
        out.add(e1690);

        Entry e1680 = new Entry("v1.68.0", "2026-11-05");
        e1680.add(new Group(s("新增", "New"),
                s("晨间页的日记框下面多了一块「本周目标反思」：本周目标还没定、哪周的反思还没写，都会直接摆在那里，就地写、写完就存，跟写日记一样",
                  "The morning page gains a Weekly goal & reflection section right under the diary box: a goal for this week that isn't set yet and a weekly reflection that isn't written yet are simply there — write in place, save in place, just like the diary")));
        e1680.add(new Group(s("改进", "Improved"),
                s("不用再绕去习惯页补了；习惯页的详情页照旧能看全部历史",
                  "No more detour to the habits page to fill these in; the habit's detail page still keeps the full history")));
        e1680.why = s("你说每周目标反思跟日记是同一个概念——就该在晨间页日记旁边就地写，不该再绕去习惯页",
                "You said the weekly goal & reflection is the same kind of thing as the diary — it belongs right beside the diary on the morning page, not on a separate trip to the habits page");
        e1680.tryIt = s("明早打开晨间页，滑到日记框下面，写两句本周目标存一下，退出重进还在，就是对了",
                "Tomorrow morning, open the morning page, scroll below the diary box, write a couple of lines of this week's goal and save; leave and come back — still there, that's it");
        out.add(e1680);

        Entry e1670 = new Entry("v1.67.0", "2026-11-05");
        e1670.add(new Group(s("改进", "Improved"),
                s("「知」里编辑人名、问题、原则改成先存手机：网络不好也先存下来，恢复后自动补传，不会再出现改了半天没存上",
                  "Editing people, questions and principles in Know now saves to the phone first: a bad connection no longer loses your edit — it syncs up automatically once you're back online"),
                s("「知」页会自动跟上最新数据；万一拉取失败，页面上会写明并能点着重试，不再悄悄显示旧的",
                  "The Know page now keeps itself up to date on its own; if a load fails it says so on the page with a tap-to-retry, instead of quietly showing stale data"),
                s("「今天安排」打开时会先自检：日程不是今天的，就拿手机里的任务当场补排，不再出现一页空白",
                  "Plan today now checks itself when opened: if the schedule isn't today's, it fills the day in from the tasks on the phone right away — no more blank page"),
                s("底部第四个签改名为「合一」",
                  "The fourth tab at the bottom is renamed to Oneness")));
        e1670.add(new Group(s("新增", "New"),
                s("人名、问题、原则、日记都能标重要性了：编辑时选无星、一星、二星；列表里带星的排在前面、显示朱砂红的星；筛选行最前面钉着 ★★ 和 ★，点一下就只看这一档",
                  "People, questions, principles and diary entries can now carry importance: pick no star, one star or two when editing; starred entries sort first and show vermilion stars; ★★ and ★ are pinned at the front of the filter row — tap one to see only that tier")));
        e1670.why = s("昨晚到今早连着出事：知页只显示旧的一半、编辑存不上、今天安排一片空白——根子都是拉取一失败就装作没事、拿旧数据糊弄。这一版让写入先落手机、失败必须出声",
                "Last night and this morning kept going wrong: Know showed only half the people, an edit wouldn't save, Plan today was blank — all because failed loads silently pretended nothing was wrong. This release saves to the phone first and makes failures speak up");
        e1670.tryIt = s("给任意一个人标二星，回列表看它排到最前、筛选行点 ★★ 能单独筛出来；再打开「今天安排」，应直接看到今天的安排",
                "Give any person two stars, then check the list: they sort to the front, and tapping ★★ in the filter row shows only that tier; then open Plan today — today's plan should just be there");
        out.add(e1670);

        Entry e1660 = new Entry("v1.66.0", "2026-11-04");
        e1660.add(new Group(s("修复", "Fixed"),
                s("晨间页「戒晚睡」的按钮问反了，已翻正；过去记反的记录一并对调",
                  "The morning page's Late-sleep question was backwards and is now flipped; the records it got wrong have been swapped to match")));
        e1660.add(new Group(s("改进", "Improved"),
                s("晨间页自读直接显示全文，读完点按钮就勾上；晨间卡不再拦着日记框；写日记不再在上头重复一行",
                  "On the morning page, readings now show the full text with a done button right there; the morning card no longer blocks the diary box; writing a diary no longer repeats as a row above")));
        e1660.why = s("你说按钮一直反着答、数据全记反了；晨间页也要少绕一步",
                "You said the button had been answered backwards all along and the data was all wrong; and the morning page should take one less detour");
        e1660.tryIt = s("明早晨间页：自读全文就在页上，戒晚睡按「做到了/没做到」答",
                "Tomorrow morning: the reading is right on the page, and answer Late-sleep with Done / Not done");
        out.add(e1660);

        Entry e1650 = new Entry("v1.65.0", "2026-11-04");
        e1650.add(new Group(s("修复", "Fixed"),
                s("每日重复的任务，「已用」改为只算今天，到了新的一天自动清零",
                  "For daily repeating tasks, Used now counts today only and resets to zero on a new day")));
        e1650.why = s("你说每日任务跨天还挂着以前的累计，跟旁边的「剩余」对不上",
                "You said a daily task still showed the accumulated total from earlier days, which didn't match the Left column next to it");
        e1650.tryIt = s("看太极这类每日任务：已用只剩今天做的分钟数，明天打开是 0",
                "Check a daily task like Taiji: Used shows only the minutes you did today, and tomorrow it starts at 0");
        out.add(e1650);

        Entry e1640 = new Entry("v1.64.0", "2026-11-04");
        e1640.add(new Group(s("改进", "Improved"),
                s("底部图标线条加粗；未选中时图标里的红色也保留红色，不再全灰",
                  "Bottom tab icons get thicker strokes; unselected icons keep their red parts red instead of going all grey")));
        e1640.why = s("你说线条太细看不出意思，没选中时纯灰也把意思盖住了",
                "You said the strokes were too thin to read, and the all-grey unselected state hid what the icons mean");
        e1640.tryIt = s("看底部签栏，没点中的签也能认出图标里的红点和灯焰",
                "Look at the bottom tab bar — the tabs you haven't tapped still show the red dot and the flame");
        out.add(e1640);

        Entry e1630 = new Entry("v1.63.0", "2026-11-04");
        e1630.add(new Group(s("新增", "New"),
                s("底部五签换上正式图标：行是路上的脚印、知是书上心灯、习惯是循环、知行是半圆、聊聊是话泡",
                  "The bottom five tabs get their finished icons: Act is footprints along a path, Know is a heart-lamp over an open book, Habits is a cycle, Unity is a half circle, Chat is a speech bubble")));
        e1630.why = s("图标定稿入库，更新不会再丢；知的图标里，书是明理、上头一点灯焰是本心",
                "The finished icons now ship inside the app, so updates can't lose them; in Know's icon, the book is understanding and the small flame above it is the original heart");
        e1630.tryIt = s("看底部签栏，点每个签切换，选中和未选中的图标深浅不同",
                "Look at the bottom tab bar and tap through the tabs — selected and unselected icons differ in depth");
        out.add(e1630);

        Entry e1620 = new Entry("v1.62.0", "2026-11-04");
        e1620.add(new Group(s("新增", "New"),
                s("快捷编辑栏：编辑框下方常驻，｛｛ 与 ｝｝ 是同一个键，开启引用后自动变合上；另带全选、复制、粘贴／引用合上自动新建：选好类型后把想法直接写完，打 ｝｝ 合上就自动存成新的人名、原则或问题，文中提到的人会自动关联上",
                  "Quick edit bar: it now sits under every editor — ｛｛ and ｝｝ are the same key, which flips to close once a citation is open; select-all, copy and paste sit beside it / Close to create: pick a type, write your thought out in full, then close with ｝｝ and it is saved as a new person, principle or question — people mentioned in the text are linked automatically")));
        e1620.add(new Group(s("改进", "Improved"),
                s("引用选择窗改版：打出 ｛｛ 后先在光标上方的小窗里选类型，接着在正文里打字就是搜索，选中现成的点一下就好；小窗半透明、不抢光标，不理它可以接着写",
                  "Citation picker rebuilt: after ｛｛, pick the type in the small popup above your cursor, then keep typing in the text itself to search; tap a match to insert it. The popup is translucent and never steals your cursor — ignore it and keep writing")));
        e1620.why = s("写作时光标不该离开正文，找词条和新建都不该把人拽进大弹窗",
                "Your cursor should never leave the text while writing; finding and creating entries should not drag you into a big popup");
        e1620.tryIt = s("在写日记或任务笔记时打 ｛｛，在小窗点一类，接着打字找现成的；找不到就把想法写完，点快捷栏右边的 ｝｝ 合上，它会自动存进「知」",
                "While writing a diary entry or a task note, type ｛｛, tap a type in the popup, then type to find an existing entry; if there is none, finish the thought and tap the ｝｝ key on the quick bar to close — it files itself into Know");
        out.add(e1620);

        Entry e1610 = new Entry("v1.61.0", "2026-11-04");
        e1610.add(new Group(s("新增", "New"),
                s("引用：在日记、任务描述、原则、问题、备忘里输入｛｛，就能把人名、原则、问题、别的日记选进来，正文里变成一个红色的链接／点链接改词条：点正文里的链接，会升起一个小窗，直接改那个词条，改完正文里的名字自动跟着变／搜不到就新建：选择窗底下有创建按钮，建好自动插回正文／日记标题：每篇日记有了标题，6 位日期加一句主题，在「知 · 日记」里一眼看清哪篇是哪篇（标题由 AI 生成，也能自己改）／问题短题：每个问题多了一个 10 字以内的短题，引用问题时显示短题，不占地方",
                  "Citations: type {{ in a diary entry, a task note, a principle, a question or a memo to pick a person, principle, question or another day's diary — it lands in the text as a red link / Tap a link to edit its entry: a small sheet rises and you edit that entry right there; rename it and the name in your text follows / Create when search comes up empty: the picker has a create button at the bottom, and the new entry is inserted back into your text / Diary titles: every diary day now has a title — the 6-digit date plus a one-line theme — so in Know · Diary you can tell at a glance which day is which (titles are AI-generated and editable) / Question short titles: every question gains a short title of up to 10 characters, shown when the question is cited so it takes no room")));
        e1610.why = s("让「知」里的东西在写作时互相连起来，写着写着就把人和事、原则和问题织成一张网",
                "So the things in Know connect while you write — people and events, principles and questions woven into one web as you go");
        e1610.tryIt = s("写今天的日记时，输入｛｛，选一个认识的人插进去，再点一下那个红名字",
                "While writing today's diary, type {{, pick someone you know, then tap the red name");
        out.add(e1610);

        Entry e1600 = new Entry("v1.60.0", "2026-11-03");
        e1600.add(new Group(s("新增", "New"),
                s("「知」里加了日记页签／日记可以和原则、人名互相挂上关联／在原则下面能看到它是从哪几天的日记里来的",
                  "The Know tab gains a Diary page / a day's diary can be linked to principles and people, both ways / under a principle you can see which days' diaries it grew out of")));
        e1600.why = s("原则大多是从某一天的日记里长出来的，把出处连起来，日后回看才知道当时为什么这么想",
                "Most principles grow out of one particular day's diary. Link the source back in, and when you look again later you will know why you thought it then");
        e1600.tryIt = s("打开「知」点「日记」，点开任意一天往下看，给它挂一条原则／再打开那条原则，日记已经在它下面了",
                "Open Know, tap Diary, open any day and scroll down to link a principle to it / then open that principle — the diary is already listed under it");
        out.add(e1600);

        Entry e1590 = new Entry("v1.59.0", "2026-11-03");
        e1590.add(new Group(s("新增", "New"),
                s("「知」改版：原则、问题、人名三页，互相打通／每条原则分思维与行为／问题可标待问、已问／人名页可按拼音首字母找人／三页都有搜索、标签筛选、复制整表、卡片与列表两种看法",
                  "The Know tab is rebuilt: Principles, Questions and People on three pages, all linked together / every principle is marked thinking or action / questions carry a to-ask or asked state / People can be found by the pinyin initial of a name / all three pages have search, tag filters, copy-the-whole-table, and card or list views")));
        e1590.why = s("知要沉淀成能互相牵引的网，不是一堆散条目／找人、找问题、找原则都该一步到位",
                "What you know should settle into a web that pulls itself together, not a pile of loose entries / finding a person, a question or a principle should take one step");
        e1590.tryIt = s("点开「知」，在人名里点开一个人看他的问题／在问题里打几个字试试搜索／长按或点开一条给它加一条关联",
                "Open Know and tap a person under People to see their questions / type a few characters under Questions to try search / open any entry and add a link to it");
        out.add(e1590);

        Entry e1580 = new Entry("v1.58.0", "2026-11-03");
        e1580.add(new Group(s("改进", "Improved"),
                s("行页换上新样子：「行」页按新的全软件设计换了外观：米白纸面、宋体标题、任务是一张张细线卡片；优先级标记全软件统一（必做朱砂实心点、重要墨色空心点、次要灰点）；开始按钮改成圆形描边",
                  "The Act tab has a new face: it now follows the new app-wide design - rice-paper background, serif titles, and tasks as thin-bordered cards; priority marks are unified app-wide (a solid vermilion dot for must-do, a hollow ink dot for important, a small grey dot for the rest); the start button is a circular outline")));
        e1580.why = s("全软件的 UI 要统一成一套，这是第一页，后面几页会陆续跟上",
                "The whole app is moving to one design system; this is the first page, the others will follow");
        e1580.tryIt = s("打开「行」页看一眼就知道，功能和用法跟原来完全一样，只是长相变了",
                "Just open the Act tab: everything works exactly as before, it only looks different");
        out.add(e1580);

        Entry e1570 = new Entry("v1.57.0", "2026-11-03");
        e1570.add(new Group(s("改进", "Improved"),
                s("行页按日子排，未排期的标出来：「行」页的任务改成以日期为主轴排序：逾期的在最前，然后今天、明天，一天一天往后，跟日历的看法一致；截止是今天、却还没被排进今日日程的任务，行里会挂一个「未排期」小标",
                  "The Act list now runs by day, and unscheduled tasks are marked: tasks on the Act tab are sorted by date first - overdue at the very top, then today, tomorrow and onwards, the way the calendar sees them; a task due today that has no block in today's schedule yet carries a small Unscheduled tag in its row")));
        e1570.why = s("列表和日历看法一致，排今天时一眼就知道哪些任务还没落位",
                "The list and the calendar should see the day the same way, so when you plan today you can spot at a glance which tasks have not been given a place yet");
        e1570.tryIt = s("打开「行」页从上往下看，任务应该按日子排下来；今天要做又还没排时间的任务，旁边有「未排期」",
                "Open the Act tab and read down: tasks should be ordered by day; a task due today with no time planned yet shows Unscheduled next to it");
        out.add(e1570);

        Entry e1560 = new Entry("v1.56.0", "2026-11-03");
        e1560.add(new Group(s("新增", "New"),
                s("其他重要任务也看得见了：今天安排页底部多了一个可以展开的区域，装着必做和重要、但截止日不是今天的任务，按截止日从近到远排；看中哪件，点它旁边的「改到今天」就拉进今天",
                  "Other important tasks are visible now: a collapsible section at the bottom of Plan today holds must-do and important tasks whose deadline is not today, nearest first; tap Move to today next to one and it joins today's list")));
        e1560.why = s("排今天的时候，也该顺手看看后面几天压着的大事，别等到了跟前才发现",
                "While planning today you should also see the big things waiting in the next few days, instead of meeting them only when they are already due");
        e1560.tryIt = s("展开「其他重要任务」，挑一件点「改到今天」，它就进今天的清单了",
                "Expand Other important tasks, pick one and tap Move to today - it lands on today's list");
        out.add(e1560);

        Entry e1550 = new Entry("v1.55.0", "2026-11-03");
        e1550.add(new Group(s("新增", "New"),
                s("今天安排里直接加任务：页面底部多了「添加任务」和「跟 AI 一起添加任务」。前者点开就能新建今天的任务；后者展开一个聊天框，你把今天想做的几件事说给 AI，它整理成一张清单，你确认了才添加",
                  "Add tasks right from Plan today: two new buttons at the bottom - Add task opens the usual new-task sheet with today prefilled; Add with AI opens a chat panel where you tell the AI several things you want to do today, it shapes them into a list, and nothing is added until you confirm")));
        e1550.why = s("早上排今天时，想到什么就该当场记下、排进去，不用再切去别的页面",
                "When you are planning the day, whatever comes to mind should be captured and planned on the spot - no switching to another page");
        e1550.tryIt = s("点「跟 AI 一起添加任务」，一口气说三四件今天要做的事，等它给出清单，核对时长和优先级，点「就这样添加」，任务就进今天的清单了",
                "Tap Add with AI, say three or four of today's tasks in one go, wait for its list, check the lengths and priorities, tap Add them, and the tasks land on today's list");
        out.add(e1550);

        Entry e1540 = new Entry("v1.54.0", "2026-11-03");
        e1540.add(new Group(s("改进", "Improved"),
                s("任务卡的截止钮多了「明天」「周六」「下周一」「挑选日期」；推迟的任务不再消失，只是变灰留在原地，点「改到今天」随时拉回来；在这页改日期、改重要性都不会把列表顺序打乱，想重排点右上角「重新排序」；底部红字只点名今天排不下的任务",
                  "Task cards gain Tomorrow, Saturday, Next Monday and Pick-a-date deadline buttons. A postponed task no longer vanishes - it just turns grey where it sits, and Move to today brings it back any time. Changing dates or priorities on this page never reshuffles the list; tap Re-sort at the top right when you do want a new order. The red no-room line at the bottom now names only today's tasks")));
        e1540.why = s("早上排今天时，要的是稳住一盘棋慢慢挑，而不是每改一个、名单就跳一次",
                "Morning planning is about holding the whole board steady while you pick - not watching the list jump every time you change one thing");
        e1540.tryIt = s("展开一张卡点「明天」，卡变灰但还在原位；再点「改到今天」就恢复。随便改几个任务的重要性，顺序纹丝不动；点右上角「重新排序」才会重排",
                "Expand a card and tap Tomorrow: the card turns grey but stays put; tap Move to today and it is back. Change a few priorities and watch the order hold; then tap Re-sort at the top right to reorder");
        out.add(e1540);

        Entry e1530 = new Entry("v1.53.0", "2026-11-03");
        e1530.add(new Group(s("修复", "Fixed"),
                s("更新下载修好了：以前下新版时一切到别的软件，下载就会断、还报一句英文错。现在下载会在后台接着下，切走、锁屏都不怕；断了也能从断点接着下，不用从头来",
                  "Update downloads are fixed: starting a download and switching to another app used to kill it and leave a raw English error behind. Downloads now keep going in the background - switch away, lock the screen, it does not matter - and a broken download resumes from where it stopped instead of starting over")));
        e1530.why = s("新版是所有新功能的入口，这条路必须稳——你不该坐着等它下载",
                "A new version is the doorway to every new feature, so this road has to be solid - you should not have to sit and watch it download");
        e1530.tryIt = s("有新版时点下载，然后切去用别的软件；下好后会有一条通知告诉你，点通知就能安装；回到软件里也会弹安装提示",
                "When a new version shows up, tap download, then go use other apps. A notification tells you when it is ready - tap it to install. Coming back to KnowDo also pops the install prompt");
        out.add(e1530);

        Entry e1520 = new Entry("v1.52.0", "2026-11-03");
        e1520.add(new Group(s("修复", "Fixed"),
                s("修了一个同步口径的问题——在云端改过的习惯类型和日记续写，会被手机本地的旧数据覆盖。这版加了一条「云端补丁」通道，改动能在手机上真正落地",
                  "Fixed a sync-semantics problem: habit types and diary continuations edited from the cloud side were being overwritten by the phone's older local data. This release adds a cloud-patch channel, so such edits actually land on the phone")));
        e1520.why = s("知行的数据以手机为准是定案口径，但云端协助整理也得有路可走——补丁就是那条路",
                "KnowDo's data answers to the phone first - that ruling stands. But help from the cloud side needs a road in, too; the patch is that road");
        e1520.tryIt = s("更新后打开一次 App、等它同步完；被覆盖回的习惯类型会自己改回来，日记续写也会接回去",
                "After updating, open the app once and let it finish syncing: the habit types that were rolled back will set themselves right, and the diary continuation will be joined back on");
        out.add(e1520);

        Entry e1510 = new Entry("v1.51.0", "2026-11-03");
        e1510.add(new Group(s("新增", "New"),
                s("每天凌晨，作者的 AI 助手会看你昨天的任务和日记，写一小段状态总结，再挑几条对得上的原则和问题，做成晨间卡，放在晨间页写日记的上方",
                  "Every night, the author's AI assistant reads yesterday's tasks and diary, writes a short note on where you stand, and picks a few matching principles and questions - a morning card, set above the diary on the morning page")));
        e1510.why = s("写日记之前，先看一眼昨天的自己站在哪里——知与行，在清晨对一次账",
                "Before the diary, one look at where yesterday's self stood - knowing and doing, reconciled at dawn");
        e1510.tryIt = s("早上打开晨间页，有卡时先读卡、点「读过了」，日记框才会展开；没有卡的日子，日记照常写，不拦",
                "Open the morning page in the morning: when a card is there, read it and tap Read - only then does the diary box open. On days without a card, the diary works exactly as before");
        out.add(e1510);

        Entry e1500 = new Entry("v1.50.0", "2026-11-03");
        e1500.add(new Group(s("新增", "New"),
                s("底部第一个 tab 改名「行」，新增第二个 tab「知」。知页里安放三类东西：思维原则、行为原则、待问的问题",
                  "The first bottom tab is renamed Act, and a new second tab, Know, is added. The Know page keeps three kinds of entries: thinking principles, principles for action, and questions still to ask")));
        e1500.why = s("知行要合一，先把「知」立起来。任务是行，原则与问题是知——两本账，从此都在手边",
                "Knowing and doing belong together, so Know gets its own ledger first. Tasks are the doing; principles and questions are the knowing — both books, now at hand");
        e1500.tryIt = s("点底部「知」，每一类底下点「加一条」就能写；点已有条目可以改、可以删；问题还能记下是问谁的",
                "Tap Know at the bottom: under each kind, tap Add one to write; tap an existing entry to edit or delete it; a question can also record who it is for");
        out.add(e1500);

        Entry e1490 = new Entry("v1.49.0", "2026-11-03");
        e1490.add(new Group(s("新增", "New"),
                s("习惯多了一个新类型「自读」——点开就是要读的全文，读完点「读过了」就记完成；习惯页那一行不显示做了没做，干干净净",
                  "Habits gain a new type, Reading: tap it and the passage opens in full; finish reading and tap Read to log the day. Its row on the Habits page shows no done-or-not state at all — just the name")));
        e1490.why = s("自警文这类东西，要的是每天打开读一遍，不是打卡。把打卡的样子拿掉，只留下读本身",
                "A morning admonition is meant to be opened and read every day, not checked off. The check-in shape is removed; only the reading remains");
        e1490.tryIt = s("习惯页点「每日自读」那一行，全文打开，读完点底部「读过了」。全文可以在编辑习惯里改",
                "On the Habits page tap the Daily Reading row; the passage opens in full — read it, then tap Read at the bottom. The text can be changed in Edit habit");
        out.add(e1490);

        Entry e1480 = new Entry("v1.48.0", "2026-11-03");
        e1480.add(new Group(s("新增", "New"),
                s("「写日记」升级成文字型习惯——在习惯页点它，直接进日记页：写今天的日记、翻看和补改过去的日记，都在一个地方",
                  "Journaling becomes a text habit: tap it on the Habits page and you land on the diary page — write today's entry, read back and amend past ones, all in one place")));
        e1480.why = s("以前打卡和写字是分开的两件事，历史日记也没地方好好看。现在写日记、看日记、补日记是一件事",
                "Checking in and writing used to be two separate things, and past entries had no good place to be read. Now writing, reading and amending the diary are one thing");
        e1480.tryIt = s("习惯页点「写日记」那一行；写了字当天就算完成，没有字数要求。晨间页的日记框照旧保留，两边写的是同一份日记",
                "Tap the Journaling row on the Habits page; any entry written counts the day as done, with no length requirement. The morning page's diary box stays as it was — both places write into the same diary");
        out.add(e1480);

        Entry e1470 = new Entry("v1.47.0", "2026-11-03");
        e1470.add(new Group(s("新增", "New"),
                s("习惯多了一个新类型「每周目标反思」。它有一个每周目标，每天写一句反省；到周日晚上 8 点，如果下周目标还没填，App 会先请你填好才放行",
                  "Habits gain a new kind: Weekly Goal & Reflection. It carries one goal per week and a short reflection each day; come Sunday 8 pm, if next week's goal is still empty, the app asks you to fill it in before letting you through")));
        e1470.why = s("目标如果只躺在清单里，很快就忘了。把每周目标和每天反省绑在一起，每周日晚还有一道门提醒你先想清楚下周往哪走",
                "A goal that only sits in a list is soon forgotten. Tying the weekly goal to a daily reflection — with a Sunday-evening gate that makes you think through where next week is heading — keeps it in front of you");
        e1470.tryIt = s("习惯页添加习惯时选「每周目标反思」，或点开这类习惯进详情页——改本周目标、提前填下周目标、写今天反省、翻看过去各周都在那里",
                "When adding a habit on the Habits page choose Weekly Goal & Reflection, or tap one to open its page — change this week's goal, set next week's early, write today's reflection and browse past weeks, all in one place");
        out.add(e1470);

        Entry e1460 = new Entry("v1.46.0", "2026-11-01");
        e1460.add(new Group(s("改进", "Improved"),
                s("今天安排页的时间账改成从现在算起：已安排只算现在还没到的日程（正进行中的只算剩下的那截），还剩可用按从现在到今天结束的可用时间算；顶部时段条上现在之前的时间变灰，现在的位置有一条朱砂红线",
                  "The Today Plan page now reckons from this moment: Arranged counts only the schedule still ahead (a block in progress counts only its remaining part), and Time left is reckoned against the usable time from now to the end of today. On the period bar at the top, everything before now is greyed and a vermilion line marks the present moment")));
        e1460.why = s("之前按一整天算，半天过去了还显示一整天的账，数字和实际剩下的时间对不上",
                "It used to reckon by the whole day, so with half the day gone the page still showed a full day's accounts, and the numbers did not match the time actually left");
        e1460.tryIt = s("下午打开「安排今日任务」，看已安排是不是只算后面的日程、还剩可用是不是变小了；时段条上现在之前是灰的，红线对着当前时间",
                "Open Plan Today's Tasks in the afternoon and check: Arranged should count only the schedule still ahead and Time left should be smaller; on the period bar, everything before now is grey and the red line sits at the current time");
        out.add(e1460);

        Entry e1450 = new Entry("v1.45.0", "2026-11-01");
        e1450.add(new Group(s("新增", "New"),
                s("新版一发布，知行会立刻自己发现、自己下载，下好后弹窗提醒你安装；打开知行、切回知行时也会顺手查一次更新，不再只靠手动检查",
                  "The moment a new version is published, KnowDo now notices on its own, downloads it by itself, and pops up a prompt asking you to install; opening KnowDo or coming back to it also checks for updates in passing, instead of relying on a manual check")));
        e1450.why = s("你希望我一发新版你手机马上就能更新；之前自动检查最长要等大半天，或者得手动去点检查，还可能被旧包卡住",
                "You want your phone to update the moment I publish a new version. Before, the automatic check could take the better part of a day to notice, or you had to check manually — and a stale package could block even that");
        e1450.tryIt = s("这版装上后不用专门试；等下一版发布时留意，知行开着的情况下应该很快自己下好并弹窗喊你安装",
                "Nothing to try once this version is on; watch for the next release — with KnowDo open it should download itself within moments and pop up asking you to install");
        out.add(e1450);

        Entry e1440 = new Entry("v1.44.0", "2026-11-01");
        e1440.add(new Group(s("修复", "Fixed"),
                s("修复软件更新被旧待安装包卡住的问题：如果手机里存着一个不比当前版本新的待安装包（比如还在旧版时下好的、后来又从别处装上了同版），它现在会自动作废——设置页不再拿它冒充新版让你反复安装，点「检查更新」会重新联网查真正的最新版。比当前版本新的待安装包不受影响，下好照样一点就装",
                  "Fixed the updater getting stuck behind a stale downloaded package: if the phone holds a pending install that is no newer than the version already running (downloaded while on an older release, say, then overtaken by installing the same version from elsewhere), it now voids itself — Settings stops presenting it as a new version to install over and over, and tapping Check for updates goes back to the server for the real latest. A pending package that is genuinely newer is unaffected: once downloaded it still installs in one tap")));
        e1440.why = s("你在 1.38.0 上点检查更新时，它只让你反复安装同一个 1.38.0——旧待安装记录一直没被清掉，又正好挡在真正的检查入口前面",
                "On 1.38.0, tapping Check for updates only offered to install 1.38.0 itself, over and over: the stale pending record was never cleared, and it sat exactly where the real check needed to go");
        e1440.tryIt = s("已经装到 1.43.0 的不用专门试；还停在旧版的，升到这一版以后去设置 → 软件更新点「检查更新」，应该能正常查到并下载后面的新版，不再被旧包拦住",
                "If you are already on 1.43.0 there is nothing special to try; if you are still on an older version, after updating to this one go to Settings, Software update, and tap Check for updates — it should find and download later versions normally, no longer blocked by the old package");
        out.add(e1440);

        Entry e1430 = new Entry("v1.43.0", "2026-11-01");
        e1430.add(new Group(s("新增", "New"),
                s("任务编辑页的固定底栏里多了「删除任务」：编辑一个已有任务时，三钮下方有一行朱砂红小字，点它先弹确认，确认后就删——和在任务列表里长按删除是同一个确认弹窗、同一种删除方式。删的正是正在计时或暂停中的那个任务时，会先把表停好再删。新建任务时没有这一行",
                  "The task editor's fixed footer gains a Delete task row: when editing an existing task, a quiet vermilion line under the three buttons asks for the same confirmation as the task list's long-press delete, then deletes the same way. If the task being deleted is the one currently timing or paused, the timer is stopped properly first. The row never appears when creating a task")));
        e1430.why = s("你之前删任务得退回任务列表去长按，编辑到一半想删很绕——在编辑页里就该能当场删掉",
                "Deleting used to mean backing out to the task list and long-pressing; midway through editing a task you no longer want, that detour made no sense — the editor itself should offer the delete");
        e1430.tryIt = s("打开任意一个已有任务的编辑页，点底部的「删除任务」，看是不是先弹确认；再新建一个任务，看底部没有这一行",
                "Open any existing task's editor and tap Delete task at the bottom — a confirmation should appear first; then create a new task and check the row is not there");
        out.add(e1430);

        Entry e1420 = new Entry("v1.42.0", "2026-11-01");
        e1420.add(new Group(s("新增", "New"),
                s("今天安排页的任务卡上多了「完成」和「删除」两个操作，口径和任务列表里一模一样；卡里还能直接看到这个任务的子任务——名字和分钟数，最多列三个，其余用省略号收尾",
                  "Task cards on the today-plan page gain Done and Delete actions, working exactly as they do in the task list, and a card now shows the task's subtasks inline — name and minutes, up to three, the rest tailed off with an ellipsis")));
        e1420.why = s("你在安排今天的时候，经常顺手就想把某个任务办掉或删掉，之前还得退回任务列表里翻找——在安排页里就该能当场处理",
                "While planning today you often want to finish or drop a task on the spot, and having to go back and hunt it down in the task list broke the flow — the planning page should handle it right there");
        e1420.tryIt = s("进今天安排页，在任意一张任务卡上点「完成」或「删除」；再找一张带子任务的卡，看看它卡里列出的子任务",
                "Open the today-plan page and tap Done or Delete on any task card; then find a card with subtasks and see them listed inside it");
        out.add(e1420);

        Entry e1410 = new Entry("v1.41.0", "2026-11-01");
        e1410.add(new Group(s("新增", "New"),
                s("今天安排页底部多了「开始今天」按钮：排没排满都由你说了算，点它就结束安排、直接进入今天，不会被「还没排完」拦住",
                  "The today-plan page gains a Start today button at the bottom: whether the plan is full or not is entirely your call — tapping it ends planning and takes you straight into today, with nothing blocking the way out")));
        e1410.why = s("你说安排页缺一个明确的收尾出口：排满没排满该由你决定，之前只能靠返回键离开",
                "The planning page had no clear way to be done: whether the plan was full was for you to decide, yet the only way out was the back key");
        e1410.tryIt = s("进今天安排页，什么都不排，直接点底部「开始今天」，应当立刻回到今天的日程页",
                "Open the today-plan page, plan nothing at all, and tap Start today at the bottom: you should land right back on today's schedule page");
        out.add(e1410);

        Entry e1400 = new Entry("v1.40.0", "2026-11-01");
        e1400.add(new Group(s("改进", "Improved"),
                s("所有要打字的页面都改了：键盘一弹出来，页面会自动变矮，保存、开始、取消这些按钮停在键盘上方、钉在页面最底部，页面再长也不会被滚走——任务编辑、晨间页、过半与结束检查页、下一个任务页、聊聊都包括",
                  "Every page with typing is reworked: when the keyboard opens, the page shrinks to fit, and Save / Start / Cancel hold right above the keyboard, pinned to the bottom of the page — task editing, the morning page, the halfway and end check pages, the next-task page and chat are all covered. Long content scrolls above the buttons; the buttons never scroll away")));
        e1400.why = s("以前编辑任务时，按钮埋在内容最底下，键盘一弹出来就盖住，内容一长还得先收起键盘、滚到底才能保存",
                "Editing a task used to bury the buttons at the very bottom of the content: the keyboard covered them, and with long content you had to dismiss the keyboard and scroll all the way down before you could save");
        e1400.tryIt = s("打开任意一个任务的编辑页，点任务名打几个字，看底部三个按钮稳稳停在键盘上方；再把内容拉到最长，确认按钮不随内容滚动",
                "Open any task's edit page and tap the task name to type: the three buttons at the bottom should hold steady above the keyboard. Then make the content as long as it gets and check the buttons do not scroll with it");
        out.add(e1400);

        Entry e1390 = new Entry("v1.39.0", "2026-11-01");
        e1390.add(new Group(s("新增", "New"),
                s("过半检查点了「做不完」后的写办法页，多了一排加时间：+1、+3、+5、+10 分钟、+50% 和自定义，点一下当场加进当前计时，可以连着点、越加越多，加了多少页面上有一行累计显示；不加也能照常写完办法继续",
                  "The method page after \u201cNot enough time\u201d at the halfway check gains an add-time row: +1, +3, +5, +10 minutes, +50% and a custom amount. Each tap adds straight into the running timer and taps accumulate; a line on the page keeps the running total of what you added. Adding nothing and just writing your method works exactly as before")));
        e1390.why = s("你发现写办法时其实还差一点时间，光写办法、不加时间不够用；以前在这一页没法加时，只能等任务到点后的结束页才能加",
                "Writing the method is only half of it — you were still short on time, and this page offered no way to add any. Extending used to have to wait for the end page");
        e1390.tryIt = s("任意任务计时到过半页，点「做不完」，在写办法页点 +5 分钟：计时应当当场多出 5 分钟、页面出现「已加 5 分钟」；再试试 +50% 与自定义输入",
                "Let any task reach its halfway page and tap \u201cNot enough time\u201d. On the method page tap +5 min: the timer should gain 5 minutes on the spot and the page should show the added total. Then try +50% and a custom amount");
        out.add(e1390);

        Entry e1382 = new Entry("v1.38.2", "2026-11-01");
        e1382.add(new Group(s("修复", "Fixed"),
                s("今天安排页填「今天可支配」时多了个上限：填得比今天墙上剩下的时间（从现在到今天结束、再扣掉锁时段）还多，会自动按墙上剩下的时间算，并弹一句提示；填在上限以内和以前完全一样、不弹提示，被卡住的值回显也只留两位小数",
                  "The Today Plan page's free-time field gains a ceiling: enter more than the wall-clock time actually left today (from now until the day ends, minus locked segments) and it is automatically counted as the time left, with a short hint saying so. Anything within the limit behaves exactly as before with no hint, and a capped value echoes back with at most two decimals")));
        e1382.why = s("你发现填 13 小时、墙上其实只剩 12 小时 23 分时，页面一边显示「还剩 37 分钟」、一边又说有任务排不下，自相矛盾；可支配本来就不该比墙上有的时间多，所以从填进去的那一刻就把上限卡住",
                "You spotted the contradiction: free time set to 13 hours while only 12 hours 23 minutes remained on the wall made the page claim 37 minutes left while also saying tasks could not fit. Free time can never exceed the time the wall actually holds, so the limit is enforced at the moment the number is entered");
        e1382.tryIt = s("打开今天安排页，把「今天可支配」改成一个明显偏大的数（比如 20）：它应该自动变小（按今天剩下的时间算），并弹出「可支配时间不可以多于时间墙上可用的时间」；再填一个小数字（比如 2），应该没有任何提示",
                "Open the Today Plan page and set free time to something plainly too big (20, say): it should shrink on its own to the time left today and show the hint that free time cannot exceed the time left on today's wall. Then enter a small number (2, say) - no hint should appear");
        out.add(e1382);

        Entry e1381 = new Entry("v1.38.1", "2026-11-01");
        e1381.add(new Group(s("修复", "Fixed"),
                s("修好晨间页「暂停一会儿」点了没反应的问题：现在点它，选分钟的面板会直接在按钮下面展开，并自动滚到你眼前，按钮也会变色、箭头翻上来示意已经展开；不管这一页填没填、填了多少，这个按钮都随时能用",
                  "Fixed the morning page's \"Pause for a bit\" button appearing dead: tapping it now opens the minutes panel directly beneath the button and scrolls it into view, and the button changes colour with its arrow flipped up to show it is open. Whatever you have or haven't filled in on this page, the button always works")));
        e1381.why = s("之前选分钟的面板展开在说明文字的下面、屏幕之外，点了画面一点变化都没有，看着就像按钮坏了；你说这个按钮无论填没填东西都必须能用，就按这个标准修",
                "The minutes panel used to open below the note text, off the bottom of the screen, so tapping changed nothing on screen and the button looked broken. You said this button must work no matter what has been filled in, so that is the standard it was fixed to");
        e1381.tryIt = s("早上晨间页弹出时，什么都不填先点「暂停一会儿」，看面板是不是在按钮下面展开、选 5 分钟后页面是不是退下并到点自己回来；再试填一半日记、键盘还开着时点它，应该同样能展开，键盘会先收起",
                "When the morning page pops up, tap \"Pause for a bit\" before filling in anything: the panel should open right under the button, and choosing 5 minutes should step the page aside and bring it back on time. Then try it with a half-written diary and the keyboard still open - it should open just the same, with the keyboard folding away first");
        out.add(e1381);

        Entry e1380 = new Entry("v1.38.0", "2026-10-29");
        e1380.add(new Group(s("新增", "New"),
                s("日程页任务列表上方多了一个「安排今日任务」按钮，点它随时进「今天安排」页，不用再等晨间门；在里面排好今天之后返回，过一会儿想改，再点一次还能进去",
                  "The schedule page gains a permanent \"Plan today's tasks\" button above the task table: tap it any time to open the Plan Today page, no need to wait for the morning gate. Plan your day, go back, and tap it again later to adjust - it can be opened as often as you like")));
        e1380.why = s("这页原来只有晨间门填完那一个入口，错过就一整天进不去；你说记得任务列表里该有个这样的按钮，那就把它补在这里",
                "That page used to have exactly one entrance - finishing the morning gate - and missing it meant no way back in for the whole day. You remembered there should be a button like this in the task list, so now there is");
        e1380.tryIt = s("打开知行，在日程页点任务列表上方的「安排今日任务」，看是不是直接进了今天安排页；在里面排好后返回，再点一次还能再进",
                "Open KnowDo, and on the schedule page tap \"Plan today's tasks\" above the task table - it should take you straight to the Plan Today page. Go back after planning, then tap it once more to re-enter");
        out.add(e1380);

        Entry e1370 = new Entry("v1.37.0", "2026-10-29");
        e1370.add(new Group(s("改进", "Improved"),
                s("开机后的头 3 分钟，知行先不启动屏幕守卫的采样，几个本地 AI 模型（算屏幕内容与任务搭不搭的向量模型、看图的黄图模型、认字的 OCR）也就不会在这段时间里第一次加载；计时、提醒、悬浮窗、晨间门全都照常。开机时自动拉起的云端同步改到开机 2 分钟后再启动；你自己打开知行时，同步照常立刻走",
                  "For the first 3 minutes after the phone boots, KnowDo no longer starts screen-guard sampling, so the local AI models (the embedding model that matches screen content to your task, the image model, and OCR) are not first-loaded in that window either; timers, reminders, the floating window and the morning gate all work as usual. The cloud sync that used to start by itself at boot now starts 2 minutes after boot; opening KnowDo yourself still syncs right away")));
        e1370.why = s("刚开机的几分钟手机本来就忙，你又正好在这个时点打开知行输入今天的任务，而守卫模型偏偏在开始第一个任务时才第一次加载，几件事撞在一起，手机和键盘就一起卡住。把 AI 的重活往后挪几分钟，先让你顺畅把任务输完；代价是开机后 3 分钟内开始的任务，这一段时间没有屏幕守卫采样，3 分钟一到守卫自己开始",
                "In the first minutes after boot the phone is busy anyway, and that is exactly when you open KnowDo to type in today's tasks - while the guard models happened to first-load the moment the first task started. Everything collided, and the phone and keyboard stalled together. Moving the AI heavy lifting a few minutes later lets you finish entering tasks smoothly first; the cost is that a task started within 3 minutes of boot has no screen-guard sampling for that stretch - the guard starts by itself once the 3 minutes are up");
        e1370.tryIt = s("重启手机，开机后立刻打开知行，新建一个任务并开始计时，输入应该顺畅不卡；运行日志里先会有一行「刚开机，先等一会儿再开始采样」，3 分钟后守卫开始采样，日志里出现「开始随机采样」一行。再重启一次、开机后先别打开知行：等两三分钟，同步的常驻通知会自己出现",
                "Restart the phone and, right after boot, open KnowDo, create a task and start the timer - typing should stay smooth. The run log first shows a line saying the guard waits because the phone just booted; after 3 minutes sampling starts and the usual sampling line appears. On another restart, do not open KnowDo at all: after two to three minutes the sync notification shows up by itself");
        out.add(e1370);

        Entry e1360 = new Entry("v1.36.0", "2026-10-29");
        e1360.add(new Group(s("新增", "New"),
                s("新增「今天安排」页：晨间门里把日记和习惯都填完、点「开启今天」之后，会先进这一页。页顶吸着一条时间账：还剩多少＝你填的可支配时间减去已经安排掉的，安排超了「还剩」会变红。每张任务小卡写着名字、已用时间、还剩时间（点一下能改）、截止的两个快捷钮「改到今天」「取消截止日期」、重要性四档当场选，展开能改全部字段。上面有一条从今早起床到明早起床的时段横条：睡眠段长期保存；白天被占住的时段可以拖出来命名为「锁时」，也能展开成数字时间条精细改；不想逐段设就直接填「今天可支配 X 小时」。自动排、快速重排、AI 重排和聊天排程都会躲开睡眠和锁时，日历页上也会把这两段画出来",
                  "A new Today Plan page: after you finish the diary and habits in the morning gate and tap Start today, you land here first. A time account sticks to the top: what is left equals the disposable time you entered minus what is already planned, and it turns red when you over-plan. Each compact task card shows the name, time used, and time left (tap to edit), two deadline shortcuts - Move to today and Clear deadline - and the four importance levels to pick on the spot; expand a card to edit every field. Above is a strip running from this morning's wake-up to tomorrow morning's: the sleep segment is saved long-term; daytime segments that are taken can be dragged out and named as locked time, or expanded into a numeric strip for fine editing; or skip the segments and just enter today's disposable hours directly. Local auto-scheduling, quick reschedule, AI reschedule and chat schedule cards all avoid sleep and locked segments, and the calendar page draws both segments too")));
        e1360.why = s("一天真正能安排的时间就那么多，早上花几分钟先排定、总量不超过可支配时间，比排满了再一路欠债强；睡眠和锁时先划出去，剩下的安排才是真的能做到的",
                "There is only so much time in a day that can really be planned. Spending a few minutes in the morning fixing the plan - with the total kept inside your disposable time - beats overfilling the day and carrying the debt forward. Sleep and locked time are fenced off first, so what remains planned is what can actually be done");
        e1360.tryIt = s("明早走完晨间门，看它是不是进了「今天安排」页；拖出一段锁时，给它起个名，再随便排一下，看任务是不是自动躲开那一段",
                "Tomorrow morning, finish the morning gate and check you land on the Today Plan page; drag out a locked segment, give it a name, then plan a little and see whether tasks automatically avoid that segment");
        out.add(e1360);

        Entry e1350 = new Entry("v1.35.0", "2026-10-29");
        e1350.add(new Group(s("新增", "New"),
                s("新建/编辑任务页底部变成三个按钮——取消（左）／立刻开始（中）／保存（右）。「立刻开始」＝先按和保存完全一样的规则存好（名字为空照样拦），然后当场开始给这个任务计时：在主页新建、主页编辑、日历里新建、日历里改任务，四个入口都一样；如果这个任务正在计时，不会重启它；正暂停着，就接着剩下的时间继续；是别的任务在计时，就直接切换过来",
                  "The bottom of the create/edit task sheet is now three buttons: Cancel (left) / Start now (centre) / Save (right). Start now first saves under exactly the same rules as Save (an empty name is still blocked), then immediately starts timing that task. It works the same from all four entry points: create or edit on the home page, create or edit in the calendar. If that task is already timing, it is not restarted; if it is paused, it resumes with its remaining time; if another task is timing, it switches straight over")));
        e1350.why = s("想做一件事的时候就该立刻开始——先保存、再回列表找任务、再点开始，中间这几步最容易拖掉、岔掉",
                "When you want to do something, you should start it right away: save, go back to the list, find the task, tap start - those steps in between are exactly where things get delayed and dropped");
        e1350.tryIt = s("打开任意一个任务的编辑页，点「立刻开始」，看它是不是保存好并马上进入计时",
                "Open any task edit sheet, tap Start now, and check it saves and goes straight into timing");
        out.add(e1350);

        Entry e1340 = new Entry("v1.34.0", "2026-10-29");
        e1340.add(new Group(s("新增", "New"),
                s("设置 → 守卫新增「黄图问责」块（测试版），开关默认关。打开后，守卫确认截到黄图时，会把图只在内存里打码模糊（原图从不保存、不上传），经邮件发给预先填好的问责朋友邮箱（可多个；只有作者账号会预填母亲的两个有效地址，别人不预填），标题和正文模板都能改。防滥发：同类事件 10 分钟内合并成一封，每天上限 5 封。设置里有醒目说明：「现在是测试版，这些邮件借用作者郭天宇的邮箱通道发送，发送内容作者可以看得见」。发信还差作者补最后一把 Resend Key（用户决定后补），补好并验通投递之前，邮件不会真正发出——本版先把 App 侧全部环节备好",
                  "Settings \u2192 Guards gains an NSFW accountability block (beta), off by default. When it is on and the guard confirms an explicit image, the frame is blurred in memory only (the original is never saved or uploaded) and emailed to the accountability contacts filled in beforehand (several allowed; only the author's own account is prefilled, with his mother's two valid addresses). The subject and body templates are editable. Anti-abuse: events of the same kind within 10 minutes merge into one mail, capped at 5 a day. A prominent note in Settings says: this is a beta, these mails are sent through author Guo Tianyu's own mail channel, and the author can see what is sent. One piece is still missing: the author has yet to add the final Resend key (his call, coming later) \u2014 until it is added and delivery is verified, no mail will actually be sent; this release readies everything on the app side first")));
        e1340.why = s("有些底线光靠自己提醒自己不够，需要一位真实的人知情在场——问责是为了让分神有真实代价，帮自己守住自己定的规矩",
                "Some lines cannot be held by reminding yourself alone; a real person needs to know and be present. Accountability gives distraction a real cost, and helps you keep the rule you set for yourself");
        e1340.tryIt = s("打开设置 → 守卫，找到「黄图问责」块，看一遍说明、核对收件人邮箱对不对（开关先不开也可以）。真正的测试邮件要等发信配置补完后才发，而且第一次只发作者本人邮箱",
                "Open Settings \u2192 Guards and find the NSFW accountability block: read the note and check the recipient addresses (leaving the switch off for now is fine). A real test mail goes out only once the sending setup is completed, and the first test goes to the author's own mailbox only");
        out.add(e1340);

        Entry e1330 = new Entry("v1.33.0", "2026-10-28");
        e1330.add(new Group(s("改进", "Improved"),
                s("守卫问询页变简洁了：去掉了「现在的状态」六个选项和「分析错误」按钮，问询只剩一个问题——「刚才在做该做的事吗」；给任务加时也不再先问状态，点加时直接选时长就生效。和「分析错误」连着的那套申诉机制（页内的规则收集、设置里的「守卫规则」页）也一并撤了；以前申诉过的记录还留着，分神计数照旧认它，已经记下的状态自检历史也不删",
                  "The guard inquiry page is leaner: the six \u201ccurrent state\u201d chips and the \u201cAnalysis error\u201d button are gone, and the inquiry is back to its one question \u2014 \u201cWere you doing what you should?\u201d Extending a task no longer asks your state first either: tap extend, pick a duration, done. The appeal machinery that hung off the removed button (the in-page rule box, the Guard rules page in Settings) is withdrawn with it; appeals already recorded stay on record and still count in the drift tally, and the self-check history is kept")));
        e1330.why = s("问询越短越愿意认真答，加时是常用动作不该多绕一步",
                "The shorter the inquiry, the more seriously it gets answered \u2014 and extending a task is an everyday action that should not take a detour");
        e1330.tryIt = s("下次守卫问询弹出时，看它是不是只剩一个问题；任务结束页点一次加时，看是不是直接选时长就加上了",
                "Next time the guard inquiry pops up, check it asks just the one question; on a task's end page, tap extend once and see the duration picker come straight up");
        out.add(e1330);

        Entry e1320 = new Entry("v1.32.0", "2026-10-28");
        e1320.add(new Group(s("新增", "New"),
                s("知行页的指数圆环可以点了：点开是指数详情页，能看一周、一月、一年的指数和三项构成（习惯、任务、分神）的变化——大数字、构成表和趋势都在一页。详情页的数字全部由习惯记录、任务记录和守卫事件这些原始记录当场回算；某个时段没有记录就写「数据不足」，不拿别的值填",
                  "The index ring on the KnowDo tab is tappable now: it opens an index detail page showing the index and its three components (habits, tasks, distraction) over the past week, month and year \u2014 the big number, the breakdown table and the trend on one page. Every figure is recomputed on the spot from the raw records (habit logs, task records, guard events); a stretch with no records reads \u201cnot enough data\u201d instead of being filled in")));
        e1320.why = s("只看今天的指数看不出自己是在变好还是变差，拉长到一周、一月、一年才看得清",
                "Today's index alone cannot tell you whether you are getting better or worse. Stretch the window to a week, a month, a year, and the direction becomes visible");
        e1320.tryIt = s("打开知行页，点指数圆环进详情页，切换一周／一月／一年，看表格和趋势怎么变",
                "Open the KnowDo tab, tap the index ring to enter the detail page, and switch between week, month and year to watch the table and the trend change");
        out.add(e1320);

        Entry e1310 = new Entry("v1.31.0", "2026-10-28");
        e1310.add(new Group(s("新增", "New"),
                s("新习惯类型「每日提醒」：新建习惯时选它，写一段提醒自己的话，长短不限。每天早上，晨间门里会完整显示这段话，读完点「读过了」就算当天完成；在晨间门的昨日必答里，昨天的这段话也会连全文一起问你读过没有。习惯页的卡片显示全文，精简模式只露一行。它和其它习惯一样计入习惯达成率",
                  "A new habit type, \u201cDaily Reminder\u201d: pick it when creating a habit and write a passage to yourself, any length. Every morning the morning gate shows the passage in full; read it and tap \u201cRead\u201d and today counts as done. In the gate's must-answer section for yesterday, yesterday's passage appears in full too, asking whether you read it. Habit cards show the full text (one truncated line in Compact mode), and the type counts toward the habit rate like the others")));
        e1310.why = s("有些话需要每天看一遍提醒自己，光记次数记不住话本身——让这段话每天早上自己出现在你面前",
                "Some words need to be read again every day, not counted. A reminder is only kept if the passage itself shows up in front of you each morning; counting alone cannot carry the words");
        e1310.tryIt = s("新建一个习惯，类型选「每日提醒」，填一句话保存；明早打开晨间门，昨日必答之后会有这段话的全文，读完点「读过了」",
                "Create a habit, choose the \u201cDaily Reminder\u201d type, write one sentence and save. Tomorrow morning the morning gate will show the passage in full — read it and tap \u201cRead\u201d");
        out.add(e1310);

        Entry e1300 = new Entry("v1.30.0", "2026-10-28");
        e1300.add(new Group(s("新增", "New"),
                s("习惯页顶部多了「展开｜精简」切换：精简模式下每个习惯只占一行——名字、本周七个小圆点（点哪天就补记哪天）、右边直接写本周还差多少（达标写「已达标」；至多型超了写「超了 N 次」，不会出现负数）。点一行进编辑；习惯多了，一页就能看完，第一眼就知道哪个还没达标",
                  "The Habits tab gains a Full | Compact switch at the top. In Compact mode each habit takes one line: its name, this week's seven dots (tap a dot to back-fill that day), and on the right how far it still is from this week's goal (\u201cDone\u201d when reached; an at-most habit over its limit says \u201cN over\u201d, never a negative \u201cleft\u201d). Tap a row to edit it. With many habits, one page shows them all, and the one falling behind is obvious at a glance")));
        e1300.why = s("习惯攒多了，展开模式一页看不完、还得往下翻；精简模式一眼扫过去，哪个没达标清清楚楚",
                "As habits pile up, the full cards no longer fit on one page. Compact mode lets one glance show which habit is falling behind");
        e1300.tryIt = s("打开习惯页，点顶部的「精简」：看每个习惯是不是变成一行、右边写着本周还差多少；点某个小圆点能补记那一天",
                "Open the Habits tab and tap \u201cCompact\u201d at the top: each habit should become one line with this week's remaining distance on the right, and tapping a dot back-fills that day");
        out.add(e1300);

        Entry e1290 = new Entry("v1.29.0", "2026-10-28");
        e1290.add(new Group(s("新增", "New"),
                s("设置里多了「习惯显示口径」：一个设置管全部习惯卡的主行数字——按今天、本周、上周或本月显示，不用再一个个习惯去切。默认本周，和你现在看到的一样；累积型习惯的累计总数不受这个设置影响，知行指数的算法也没有动",
                  "Settings gains a \u201cHabit display window\u201d: one setting governs the main count on every habit card — reckoned by today, this week, last week or this month — instead of switching each habit one by one. The default is this week, just what you see now. Cumulative totals are not affected by it, and the Zhixing index math is untouched")));
        e1290.why = s("你定的：显示口径要一个总设置管全部，省得每个习惯单独设、还容易设得各不一样",
                "Your call: one global setting for the display window, instead of a per-habit switch that is fiddly and easy to leave inconsistent");
        e1290.tryIt = s("打开设置 → 习惯显示口径，切到「本月」，回习惯页看卡片主行的数字是不是按本月算了；再切回「本周」",
                "Open Settings \u2192 Habit display window, switch to \u201cThis month\u201d, go back to the Habits tab and see the cards' main counts reckoned by the month; then switch back to \u201cThis week\u201d");
        out.add(e1290);

        Entry e1280 = new Entry("v1.28.0", "2026-10-28");
        e1280.add(new Group(s("新增", "New"),
                s("累积型习惯可以填「起始数字」了：编辑一个累积型习惯（比如「做善事」），填上起始数字，卡片上的累计总数、总量目标的进度和「还差多少」，都从这个数开始往上加；新建累积型习惯时也能直接填。不填就是 0，和以前一样",
                  "Cumulative habits can take a starting number now: edit a cumulative habit (good deeds, say), enter a starting number, and the card's running total, its progress toward the total goal and its \u201chow far left\u201d all count upward from that number. You can set it when creating the habit too; leave it empty and it is 0, exactly as before")));
        e1280.why = s("像做善事这种、你用知行之前就已经在做的事，累计不该从零开始数——从你真正已经做到的那个数接着数，才对得起已经做过的那些",
                "Some things — good deeds above all — were already being done before KnowDo existed, and their count must not restart at zero. It continues from the number you had actually reached, so what you already did still counts");
        e1280.tryIt = s("打开习惯页，编辑你的累积型习惯（比如做善事），把起始数字填成之前已经累计的件数，保存后看卡片上的总数是不是从这个数起算",
                "Open the Habits tab, edit a cumulative habit (good deeds, say), set its starting number to what you had already accumulated, save, and check the card's total now counts from that number");
        out.add(e1280);

        Entry e1271 = new Entry("v1.27.1", "2026-10-27");
        e1271.add(new Group(s("修复", "Fixed"),
                s("快速重排不再把没做完的事留在过去：以前只要一块计划的时间已经过了，重排就把它锁死不动——任务明明没做完，日程却卡在过去，没法用。现在改成：没做完的任务，计划时间过了就把那块收走，从现在这一刻起重新往后排；真正不动的只剩做完的、正在计时的、你亲手拖定的，还有已经实际做过的部分（它在实际栏里，不受影响）",
                  "Quick Re-plan no longer strands unfinished work in the past: before, once a planned block's time had passed, re-planning locked it in place — the task was unfinished, yet the schedule stayed stuck in the past and unusable. Now an unfinished task whose planned time has passed gets its block taken away and is re-planned from this moment on. The only things that stay put are finished tasks, the one currently timing, blocks you dragged into place yourself, and work actually done (that lives in the actual column and is untouched)")));
        e1271.why = s("你说得很明确：没做完的事不能留在过去，重排就是从现在重新安排。快速重排是你每天顺手用的，没有它你今天的任务都不方便用，所以这一版只修这一件",
                "You put it plainly: unfinished work must not be left in the past — a re-plan means arranging from now. Quick Re-plan is something you reach for every day, so this release fixes only this");
        e1271.tryIt = s("找一件没做完、计划时间已经过了的任务，打开日历页点「快速重排」：它应该被挪到现在之后重新排好，过去不再留它的块；排完仍可点右上角「撤销重排」回到重排前",
                "Find an unfinished task whose planned time has already passed and tap \u201cQuick Re-plan\u201d on the calendar page: it should land after the current moment, with no block of it left in the past. \u201cUndo re-plan\u201d at the top right still restores the previous layout");
        out.add(e1271);

        Entry e1270 = new Entry("v1.27.0", "2026-10-27");
        e1270.add(new Group(s("新增", "New"),
                s("日历页多了「快速重排」：在「AI 重排」旁边，点一下就按固定排序立刻把今天剩下的日程重排好，不用等 AI、不用确认。顺序是——先排「15 分钟以内、重要以上、今天到期」的小事（短的先），然后其余必做、今天到期的重要、今天到期的次要、未到期的重要、未到期的次要；休息类永不自动排。正在计时的、已经过去的、做完的、你亲手拖定的块都不动，从现在起按每件 ×1.5 占时填到 22:30，排不下的会当场点名。排完日历右上角有「撤销重排」，点一下回到重排前（只留最近一次）",
                  "The calendar page gains \u201cQuick Re-plan\u201d next to \u201cAI Re-plan\u201d: one tap re-plans the rest of today instantly with a fixed order — no AI, no confirmation. Order: first the short ones (15 minutes or less, Important or above, due today; shortest first), then the remaining Must-dos, Important due today, Secondary due today, not-yet-due Important, not-yet-due Secondary; Leisure is never auto-scheduled. The running task, past blocks, done blocks and blocks you dragged into place stay untouched; everything else packs from now at \u00d71.5 per task until 22:30, and anything that doesn't fit is named on the spot. An \u201cUndo re-plan\u201d link appears at the top right of the calendar afterwards (keeps the latest one)"),
                s("知行能自己更新了：以后有新版，它会自己查、自己下载（每天至多自动查一次），下好后弹一个普通对话框，你点「安装」就装上，不用再去网盘手动找安装包。设置里新增「软件更新」一组：自动检查开关、下载网络（仅 Wi-Fi／Wi-Fi 与流量，你的账号已设为流量也可下）、当前版本、检查更新按钮；下载进度只在设置页那一行小字里显示，不打扰",
                  "KnowDo can update itself now: when a new version is out it checks and downloads it on its own (auto-check at most once a day), then shows a plain dialog — you tap Install and it's on. No more hunting for the installer in a cloud drive. Settings gains an \u201cApp Updates\u201d group: an auto-check switch, the download network (Wi-Fi only / Wi-Fi & mobile data — your account is set to allow mobile data), the current version and a Check for updates button. Download progress shows only as small print on that settings row"),
                s("底部「聊聊」页签有了未读角标：有你没看的 AI 消息（尤其是分神时它主动发来陪你的那条）时，页签右上角挂一个朱砂红小角标写着条数；点进聊聊页签看过就清零",
                  "The Chat tab at the bottom gains an unread badge: when there are AI messages you haven't seen — above all the proactive one it sends when you get distracted — a small vermilion badge with the count sits on the tab. Opening the Chat tab clears it")));
        e1270.add(new Group(s("改进", "Improved"),
                s("「AI 重排」看得更全了：它现在会拿到和快速重排同一套排序规则当基准，还能看到你今天 Google 日历上的约会（标题和时间，只作参考、排任务不用绕开）和你今天已经做过的事（做完的任务、实际几点到几点做了什么），排出来的提案更贴合你今天真实的样子。老规矩不变：它只是提案，点「应用」才生效；任何任务的优先级它都不许改",
                  "\u201cAI Re-plan\u201d sees more now: it receives the same ordering rules Quick Re-plan uses as its baseline, plus today's Google Calendar events (titles and times, reference only — scheduling doesn't have to avoid them) and what you have already done today (finished tasks and the actual times you worked). Its proposals fit your real day better. The old rules stand: it's only a proposal until you tap Apply, and it may never change any task's priority")));
        e1270.why = s("两件事你都催过：一是等 AI 慢慢排太慢，想要一个点一下就排好的纯算法版（但 AI 版别删，两个都要）；二是每次更新都要去网盘手动下安装包太折腾。快速重排和自动排程、AI 重排共用同一套排序规则，一个口径排到底；更新改走发布分片通道，软件自己下、逐片校验、拼好再验整件，下错了装不上。聊聊红点是顺手补的：分神陪聊的消息发出来你经常没看见，等想起来已经凉了",
                "Two things you asked for: AI re-planning is slow, so you wanted a one-tap algorithmic version (and to keep the AI one — both); and fetching every update from a cloud drive by hand is a chore. Quick Re-plan, auto-scheduling and AI Re-plan now share one set of ordering rules — a single standard end to end. Updates travel as verified shards the app downloads itself, checks piece by piece and again as a whole, so a bad download can't install. The chat badge is a small extra: the proactive distraction messages were easy to miss until they went stale");
        e1270.tryIt = s("四处可以试：1）日历页点「快速重排」——日程应该立刻重排，右上角出现「撤销重排」，点它能回到重排前。2）设置 → 软件更新：看当前版本行，点「检查更新」试一次；下载网络可以改成「仅 Wi-Fi」。3）下次有新版时留意：它会自己下好并弹「新版已下载好」，点安装即可（第一次会引导你给一次「安装未知应用」授权）。4）等一条你没看的 AI 消息（比如分神陪聊），看底部「聊聊」页签有没有红色角标，点进去应该清零",
                "Try four things: 1) Tap \u201cQuick Re-plan\u201d on the calendar page — the day re-plans instantly and \u201cUndo re-plan\u201d appears at the top right; tapping it restores the previous layout. 2) Settings \u2192 App Updates: check the version line and tap \u201cCheck for updates\u201d once; the download network can be switched to Wi-Fi only. 3) Next time a new version ships, watch for it downloading itself and showing \u201cNew version downloaded\u201d — tap Install (the first time it walks you through a one-time \u201cinstall unknown apps\u201d permission). 4) Wait for an AI message you haven't seen (e.g. a distraction companion message) and check the Chat tab for the red badge; opening the tab clears it");
        out.add(e1270);

        Entry e1263 = new Entry("v1.26.3", "2026-10-27");
        e1263.add(new Group(s("新增", "New"),
                s("设置里多了一项「提示页重弹间隔」：全屏提示页被你划走、还没处理完时，隔多久再弹回来——15 秒、30 秒、1 分钟、5 分钟四档可选，你的账号已经设为 15 秒。晨间页、守卫问询、选下一个任务的页面、静音暂停的叫回，四处统一按这个间隔回来，不再各弹各的",
                  "Settings gains a \u201cPrompt re-pop interval\u201d: when you swipe a full-screen prompt away without finishing it, how long before it pops back — 15 seconds, 30 seconds, 1 minute or 5 minutes. Your account is already set to 15 seconds. The morning check-in, guard inquiries, the next-task page and the silent pause call-back now all come back on this one interval instead of each having its own")));
        e1263.add(new Group(s("修复", "Fixed"),
                s("日历页的计划块（蓝色那些）排版跟上了：以前只有实际块改成了「任务名在前」，计划块还是时间在第一行、名字跟在后面，还没有优先级标记。现在计划块也是任务名第一（粗体、最多两行）、下面是无字优先级标记、最后才是小字时间，矮块同样先保名字",
                  "Plan blocks on the calendar page (the blue ones) caught up: only the actual blocks had been reordered to lead with the task name, while plan blocks still led with the time, put the name after it, and had no priority marker. Plan blocks now also lead with the task name (bold, up to two lines), then the textless priority marker, then the time in small print — and short blocks still protect the name first"),
                s("更新日志弹框经常不弹，修好了：以前它排在建议设置后面、每次升级都被抢先，还没等补上就被下一次升级盖过去；而且记录是「还没显示就先记成弹过」，被别的全屏页盖住一次就永远不再弹。现在改成回到主界面时补弹，且真正显示出来之后才记账，被盖住不算数",
                  "The What's New popup often never appeared — fixed. It used to queue behind the suggested-settings page on every upgrade and get skipped, then be superseded by the next upgrade before it ever showed; and it recorded itself as shown before it was actually displayed, so one interruption by another full-screen page consumed it forever. It now pops when you are back on the main screen, and only counts as shown once it has really been displayed")));
        e1263.why = s("你说提示页划走后等 5 分钟太久、应该 15 秒就回来，顺手报了计划块和更新日志弹框两个毛病。重弹间隔做成一个你能自己改的设置（存云端、手机电脑共用一份），四处提示统一听它的，免得以后各改各的又乱掉",
                "You said five minutes is far too long for a swiped-away prompt to come back — it should be 15 seconds — and reported the plan-block layout and the missing What's New popup along the way. The re-pop interval is now one setting you control (synced via the cloud, shared by phone and computer), and all four prompt kinds obey it, so they can't drift apart again");
        e1263.tryIt = s("三处可以试：1）早上晨间页出来时按返回划走它，数 15 秒——应该自己全屏回来（在「设置 → 守卫 → 提示页重弹间隔」里能改这个数字）。2）打开日历页看蓝色计划块：先读任务名、再认标记、最后才是小字时间。3）这一版的更新日志弹框本身就是验收：升级后回到主界面，它应该稳稳地弹出来",
                "Try three things: 1) When the morning page appears, swipe it away with Back and count 15 seconds — it should come back full-screen on its own (the number lives in Settings \u2192 Guards \u2192 Prompt re-pop interval). 2) Open the calendar and read a blue plan block: task name first, then the marker, then the time in small print. 3) This very popup is the third check — after upgrading and returning to the main screen, it should reliably appear");
        out.add(e1263);

        Entry e1262 = new Entry("v1.26.2", "2026-10-27");
        e1262.add(new Group(s("改进", "Improved"),
                s("任务的优先级层级从此永不自动变：以前没做完的次要任务滚到第二天会被自动升成必做，现在滚入只把截止日挪到今天、挂个「昨」字，层级一格不动——重要、次要都一样，升不升必做只能你自己改",
                  "A task's priority level never changes on its own anymore: an unfinished Secondary task used to be promoted to Must when it rolled into the next day; rolling now only moves the deadline to today and adds the \u201cyesterday\u201d mark, for Important and Secondary alike. Only you can raise or lower a level"),
                s("自动排日程的顺序变了：必做无条件先排，然后是今天到期的重要、今天到期的次要，最后才轮到还没到期的重要和次要——到期日就是该今天做的信号，排在没到期的前面",
                  "Auto-scheduling order changed: Must first, unconditionally; then Important tasks due today, Secondary tasks due today, and only then not-yet-due Important and Secondary — a deadline falling today is the signal it belongs to today, ahead of anything not yet due"),
                s("顶部时间账下面多了一行小字：今天到期（非必做）共几件、大约要占多少时间（按 ×1.5 算）。主账还是只算必做的；到期的排不进今天，也会在点名行里被点出来",
                  "The time account at the top gains a small line under it: how many non-must tasks are due today and roughly how much time they take (at \u00d71.5). The main account still counts Must only, and due tasks that don't fit are now named in the overflow line too"),
                s("日历块上的优先级标签去掉了文字，只剩下颜色和形状：朱砂红实心小块是必做，描边空心是重要，浅灰实心小点是次要，虚线空心是休息。颜色和形状本身就说明了轻重，不用再读字",
                  "Priority tags on calendar blocks lost their text — only colour and shape remain: a solid vermilion chip is Must, a hollow outline is Important, a small solid grey chip is Secondary, and a dashed hollow outline is Leisure. Colour and shape say the level on their own, no reading needed")));
        e1262.why = s("你定的原则是层级只能人来改；我去查了 Todoist、Motion、Sunsama 这些主流任务软件，它们全都是优先级和截止日各管各的一条轴、谁也不自动改谁，逾期只动日期。我们就照这个行业共识靠拢，顺手把「截止日就是今天、但不是必做」的任务待遇一次定清：进今天的日程（排在必做后面）、进时间账的小字、排不下被点名、做不完只滚日期",
                "Your principle was that only you may change a level. I checked the mainstream task apps — Todoist, Motion, Sunsama — and all of them keep priority and due date as two independent axes that never rewrite each other; being overdue only moves the date. We aligned with that consensus and settled how a \u201cdue today but not must-do\u201d task is treated: it joins today's schedule after the must-dos, shows in the account's small print, gets named when it doesn't fit, and only its date rolls when unfinished");
        e1262.tryIt = s("找一件昨天没做完的次要任务：看它今天还在不在、层级是不是还是次要（名字旁有「昨」字）；打开日历页认一认新标记——红实心必做、描边重要、灰点次要、虚线休息；再看任务页最上方时间账主数字下面那行到期小字对不对得上",
                "Find a Secondary task you didn't finish yesterday: check it is still here today and still Secondary (with the \u201cyesterday\u201d mark by its name). On the calendar page, read the new markers — solid red Must, outline Important, grey chip Secondary, dashed Leisure. Then check the small due-today line under the time account at the top of the task page");
        out.add(e1262);

        Entry e1261 = new Entry("v1.26.1", "2026-10-27");
        e1261.add(new Group(s("改进", "Improved"),
                s("日历块的排版顺序换了：第一行就是任务名（字大、最多显示 2 行，尽量让你先读到是哪件任务），名字下面是必做/重要/次要/休息的小标签，起止时间挪到最后一行、只作小灰字。块太矮时按这个顺序让位——先保任务名，再保标签，时间缩成只写开始时刻、或者干脆不显示，不会再出现只看得见时间、看不见任务名的块",
                  "Calendar blocks are reordered: the task name comes first (larger, up to two lines, so you read which task it is before anything else), the Must / Important / Secondary / Leisure tag sits under the name, and the start–end time moves to the last line as small grey text. Short blocks yield in that same order — name first, tag second, the time shrinks to just the start or drops out — so a block that shows only a time and no name can no longer happen")));
        e1261.why = s("之前日历块把时间排在第一行、还跟任务名挤在一个框里共两行，名字经常被截得看不见——你说这个页面太难读，首先得显示任务的名字，其次是重要性级别，时间小字标明就够了",
                "Calendar blocks used to lead with the time range and squeeze it together with the task name into two shared lines, so names were often cut off — you said the page was hard to read: the task name has to come first, then its priority level, and the time only needs to be there in small print");
        e1261.tryIt = s("打开日历页：每个块第一眼先读任务名，第二眼看名字下面的小标签认轻重，最底下一行小灰字是起止时间；再找一个时长很短的小块，看它是不是也先显示名字（时间可能只剩开始时刻或不显示，这是故意的）",
                "Open the calendar page: each block now reads task name first, then the small priority tag under it, with the start–end time as small grey text on the last line. Find a very short block and check it also leads with its name (its time may shrink to just the start, or drop out — that is deliberate)");
        out.add(e1261);

        Entry e1260 = new Entry("v1.26.0", "2026-10-27");
        e1260.add(new Group(s("新功能", "New"),
                s("任务软件名单：开始一个任务时，AI 会按这个任务把你的常用软件分成三档——白：放心用；灰：可能有用，先不打扰你；黑：跟任务明显无关，一打开就弹出来问你是不是分神。名单没生成好之前，先用一份通用黑名单（抖音、快手、小红书这类）兜底",
                  "Per-task app lists: when you start a task, the AI sorts your frequently used apps for that task into three tiers — white: safe to use; grey: might be useful, no interruptions for now; black: clearly unrelated to the task, and opening one pops up the inquiry asking whether you're drifting. Until a task's list is ready, a built-in generic blacklist (Douyin, Kuaishou, Xiaohongshu and the like) stands in"),
                s("「AI 重排」改走软件内置的 AI：点日历页的「AI 重排」，内置 AI 当场按老规矩（每件 ×1.5、不排过 22:30、已过和已完成的块不动）给一版新排程提案，摆给你看，点「应用」才落盘、点「不用」整版作废",
                  "\"AI Re-plan\" now runs on the app's built-in AI: tap it on the calendar page and the built-in AI drafts a new plan on the spot under the standing rules (each task ×1.5, nothing past 22:30, past and finished blocks untouched), shows it to you, and it only lands when you tap Apply — No, thanks discards the whole draft"),
                s("优先级多了两档——重要和休息：现在是必做、重要、次要、休息四档。必做今天必须排上日历，重要有空就排，次要最后填；休息是娱乐类的事，只在你休息的时候才做，永远不会被自动排进日程。日历上每个任务下面多了一个小标签：必做是朱砂红实心，重要是细描边，次要是浅灰小字，休息是灰色虚线边，一眼看出轻重",
                  "Priorities gain two levels — Important and Leisure. There are now four: Must (goes on today's calendar), Important (scheduled when there is room), Secondary (fills what is left) and Leisure (fun stuff for rest time only, never auto-scheduled). Each calendar block now carries a small tag under the task name: solid vermilion for Must, a thin outline for Important, plain grey for Secondary and a dashed grey outline for Leisure")));
        e1260.add(new Group(s("修复", "Fixed"),
                s("修好晨间提醒：早上 check-in 没做完、又没说推迟多久的，每 5 分钟全屏弹回，直到你做完或选了推迟时长",
                  "Fixes the morning reminder: if the morning check-in isn't finished and you haven't picked a pause length, the page comes back full-screen every 5 minutes until you finish it or choose how long to pause"),
                s("守卫不再向你要屏幕录制授权：录屏通道整套拿掉，截图只走无障碍一条路；无障碍没开时守卫就静默不采样，不会再弹出「录哪个软件还是整个屏幕」的系统框",
                  "The guard never asks for screen-recording permission again: the recording channel is removed entirely and screenshots come only from the accessibility channel; with accessibility off, the guard silently skips sampling instead of popping the system's \"record one app or the whole screen\" dialog")));
        e1260.add(new Group(s("改进", "Improved"),
                s("旧的同步桥彻底移除：同步只剩云端一条路，设置和各个页面里再没有旧桥的入口和字样；断网重连后同步照常走云端",
                  "The old sync bridge is gone for good: sync is cloud-only now, and no page or setting mentions the old bridge anymore; reconnecting after being offline still syncs through the cloud as usual"),
                s("软件里不再提外部助手：排程由本地自动排程和内置 AI 完成，帮助里新增了「AI 功能的边界」一节，把哪些 AI 是软件自带的、哪些是作者个人的设置、数据谁能看，都写明白了",
                  "The app no longer mentions any outside assistant: planning is done by local auto-planning and the built-in AI, and Help has a new section, \"What the AI can and cannot do\", spelling out which AI ships with the app, which parts are the author's personal setup, and who can see your data")));
        e1260.why = s("以前守卫只能看屏幕内容猜你是不是分神；先按任务把软件分好档，黑名单就不用猜、反应也快，白名单也不会再误拦。这一版也把两件历史包袱清干净（旧同步桥、录屏授权），并把 AI 的边界一次说清",
                "The guard used to have to guess from screen content whether you were drifting; with apps sorted per task up front, the blacklist needs no guessing and reacts fast, and the whitelist stops false blocks. This release also clears out two pieces of legacy (the old sync bridge and the recording permission) and states the AI's boundaries once and for all");
        e1260.tryIt = s("1）开始一个任务（比如读经典），等几分钟名单生成；2）任务详情里点「软件名单」看三档分得对不对，点某个软件能改档，你改过的不会再被覆盖；3）计时中打开抖音，应该立刻弹问询；打开 AI 聊天软件则不会因为名单被拦；4）明早晨间 check-in 先别提交、也别点推迟，把页面切走，看 5 分钟内是否弹回；5）打开日历页点「AI 重排」，看它当场给出的提案，点「不用」不会动日程；6）翻设置与各页面，确认再没有旧桥字样；守卫开着用一天，确认不再出现任何录屏授权弹窗；7）设置→帮助，翻到「新用户必读：AI 功能的边界」那一节；8）把一个任务改成『重要』：主列表点优先级那格选重要，或在编辑页点『重要』，看自动排程是不是排在必做后面、日历块下面有没有『重要』标签；再把一个娱乐任务设成『休息』，确认它不会被自动排进日程，在衔接页选『休息一会』时它会出现在『休息时做』一组里",
                "1) Start a task (say, reading the classics) and wait a few minutes for its list to be generated. 2) In the task's details, tap \"App list\" to check the three tiers; tap any app to re-tier it — your changes are never overwritten. 3) While timing, open Douyin: the inquiry should pop up at once; opening an AI chat app should not be blocked by the list. 4) Tomorrow morning, don't submit the check-in and don't pick a pause; switch away and see whether the page comes back within 5 minutes. 5) Open the calendar and tap \"AI Re-plan\" to see the on-the-spot draft; \"No, thanks\" leaves your schedule untouched. 6) Look through Settings and the pages and confirm the old bridge is nowhere to be seen; run the guard for a day and confirm no recording-permission dialog ever appears. 7) Settings → Help, scroll to \"For new users: what the AI can and cannot do\"");
        out.add(e1260);

        Entry e1250 = new Entry("v1.25.0", "2026-10-27");
        e1250.add(new Group(s("修复", "Fixed"),
                s("修好问询页有时看不到「分析错误」：页面太长时底部按钮被挤出屏幕、又不能滚动——现在整页可滑，「分析错误」和「误判放行」挨在一起，就在宽限按钮后面；点开「分析错误」后页面会自动滑到纪律输入框，保存和跳过都点得到",
                  "Fixes the inquiry page sometimes not showing \"Analysis error\": when the page ran long, the bottom buttons were pushed off screen and there was no way to scroll — the whole page now scrolls, \"Analysis error\" sits right next to \"False alarm, let it pass\", just after the grace buttons; and after tapping it, the page scrolls itself to the rule input so Save and Skip are always reachable"),
                s("「我的纪律」页同样的毛病一并修了：纪律攒多了之后，靠后的条目此前滑不到、删不掉，现在整页可滑",
                  "The same flaw on the \"My guard rules\" page is fixed too: once you had saved many rules, the later ones could not be scrolled to or deleted — the page now scrolls end to end")));
        e1250.why = s("判错了却没地方喊冤，这个按钮必须永远够得着",
                "Being judged wrong with nowhere to appeal is the one thing this button exists for — it has to be reachable every single time");
        e1250.tryIt = s("1）触发一次分神问询，上下滑页面，确认「分析错误」和「和 AI 聊聊」都能点到；2）把系统字体调到最大再触发一次，同样能滑到底",
                "1) Trigger a distraction inquiry, scroll the page up and down, and check that both \"Analysis error\" and \"Chat with AI\" can be tapped. 2) Set the system font to the largest size, trigger it again, and check you can still scroll all the way to the bottom");
        out.add(e1250);

        Entry e1245 = new Entry("v1.24.5", "2026-10-25");
        e1245.add(new Group(s("改进", "Improved"),
                s("换新颜：桌面图标换成定稿的「未闭合的圆」——墨青黑的圆环右上留缺口，一颗朱砂红点落在圆上；App 配色统一成三基色：米白打底、墨青黑为主、朱砂红点缀",
                  "A new face: the launcher icon is now the finalized \"unclosed circle\" — an ink teal-black ring left open at the upper right, with a single vermillion dot resting on the ring; the app's palette is unified into the three brand colors: rice white as the base, ink teal-black as the primary, vermillion as the accent")));
        e1245.why = s("图标和配色是知行的脸面，定下来就不飘了；三基色也正合「低饱和、只许一个点缀色」的规矩",
                "The icon and the palette are KnowDo's face — once settled, they stop drifting; the three colors also fit the house rule of low saturation with a single accent");
        e1245.tryIt = s("1）装完看桌面图标是不是新圆环；2）打开 App，看底色是不是米白、点缀是不是朱砂红；3）留意悬浮窗等深色场景，看有没有旧颜色残留不协调",
                "1) After installing, check the home-screen icon is the new ring. 2) Open the app and check the base is rice white and the accent is vermillion. 3) Keep an eye on dark scenes like the floating window for any leftover old colors that clash");
        out.add(e1245);

        Entry e1244 = new Entry("v1.24.4", "2026-10-25");
        e1244.add(new Group(s("修复", "Fixed"),
                s("语义小模型下载总是卡在「分片大小不对」。原因是模型托管方的接口在传这类二进制文件时会把内容截断，改成文本编码中转下发后就能完整到达；同时每个分片下坏了会自动重试几次，不用你反复点",
                  "Fixes the semantic mini-model download always stalling on \"part size mismatch\". The model host's interface truncates this kind of binary content in transit, so the parts are now delivered via a text encoding that arrives intact; and if a part does come down damaged, it retries a few times on its own — no need to keep tapping")));
        e1244.why = s("这个模型是守卫语义判定的本地主力，下不下来，判定就只能靠更粗的规则顶着",
                "This model is the local workhorse of the guard's semantic verdicts — while it can't be downloaded, verdicts have to make do with the cruder rules");
        e1244.tryIt = s("去设置 → 模型下载，重新下载语义小模型，看它这次能不能装完、状态变成「已就绪」",
                "Go to Settings → Model downloads, download the semantic mini-model again, and see whether it finishes installing this time and its status turns to Ready");
        out.add(e1244);

        Entry e1243 = new Entry("v1.24.3", "2026-10-25");
        e1243.add(new Group(s("新功能", "New"),
                s("守卫判错时，问询页多了「分析错误」按钮——点它，这次分神不算数，还能顺手留一条 20 字以内的纪律，比如「查资料用浏览器算正事」；往后联网判定会带着你的纪律一起判，同类误报会变少；纪律在设置里随时能看、能删",
                  "When the guard gets a verdict wrong, the inquiry page now has an \"Analysis error\" button — tap it and that drift doesn't count; you can also leave a rule of up to 20 characters, e.g. \"looking things up in the browser counts as work\". From then on, online verdicts judge with your rules included, so the same kind of false alarm happens less; your rules can be viewed and deleted any time in Settings")));
        e1243.why = s("守卫再准也有判错的时候，让你一键纠正、顺手教它一条规矩，它越用越懂你",
                "However accurate the guard gets, it will still be wrong sometimes. One tap corrects it, and leaving a rule teaches it a standard of yours — the more you use it, the better it knows you");
        e1243.tryIt = s("1）下次被判分神时，在问询页点「分析错误」；2）写一条纪律保存，不写也行，只标误报；3）去设置 → 屏幕守卫 → 我的纪律，看纪律在不在、能不能删",
                "1) Next time you're judged as drifting, tap \"Analysis error\" on the inquiry page. 2) Write a rule and save it — or skip it and just mark the false alarm. 3) Go to Settings → Guards → My guard rules, and check the rule is there and can be deleted");
        out.add(e1243);

        Entry e1242 = new Entry("v1.24.2", "2026-10-25");
        e1242.add(new Group(s("修复", "Fixed"),
                s("修复在设置里点「守卫测试模式」时整个屏幕变白、测试窗不出来的问题。现在点它会正常先出选尺子页、再出测试窗，判定读数照常刷新；万一哪一步出问题，也会直接把错误亮出来，不再白屏把你晾在那",
                  "Fixes the whole screen turning white — with no test window appearing — when you tap Guard test mode in Settings. Now it properly shows the ruler picker first, then the test window, and the verdict readings refresh as usual; and if any step does go wrong, the error is shown to you directly instead of a white screen leaving you stranded")));
        e1242.why = s("守卫测试模式是你当场验收守卫判定最直接的工具，它一坏，守卫到底判得对不对就没法亲眼验",
                "Guard test mode is the most direct tool you have for verifying the guard's verdicts on the spot — while it is broken, there is no way to see with your own eyes whether the guard judges rightly");
        e1242.tryIt = s("1）设置里点「守卫测试模式」，看选尺子页是否正常出现；2）选一个任务当尺子，看测试窗是否出来、判定读数有没有在刷新；3）退出测试模式，看界面是否完好恢复、没有白色残留",
                "1) Tap Guard test mode in Settings and check that the ruler picker appears. 2) Pick a task as the ruler, and check that the test window comes up and its verdict readings keep refreshing. 3) Leave test mode and check the interface is fully restored, with no white residue");
        out.add(e1242);

        Entry e1241 = new Entry("v1.24.1", "2026-10-25");
        e1241.add(new Group(s("新功能", "New"),
                s("设置里的「测试模式」正式改名叫「测试者模式」，还是原来那个开关。打开它之后，软件内部任何报错都会额外用一个悬浮窗显示五秒：哪个功能出的错、服务器回了几零几、错误是什么，一眼就能看见。尤其是聊天，代理或者模型那边回了 401、429、500 哪一种，都会原样亮出来，不再只有一句「过一会儿再聊」",
                  "The Settings switch formerly called \"Test mode\" is now officially \"Tester mode\" — the same switch as before. With it on, any internal error in the app also pops up in a small overlay for five seconds: which feature failed, the exact status code the server sent back, and what the error was, all visible at a glance. Chat above all: whether the proxy or the model side answered 401, 429 or 500, the code shows as-is — no longer just a \"try again later\"")));
        e1241.why = s("出了问题看不见原因就只能瞎猜；把错误码亮出来，你自己能定位，我也能凭你报的码直接对症修",
                "When something breaks and the cause stays invisible, all anyone can do is guess. Show the error code and you can pinpoint it yourself — and I can fix the actual problem straight from the code you report");
        e1241.tryIt = s("1）设置里打开「测试者模式」；2）去「聊聊」发一条消息，等它失败，看悬浮窗有没有跳出来、上面写的是几零几；3）把那个码告诉我，我来对症处理",
                "1) Turn on Tester mode in Settings. 2) Send a message in Chat, wait for it to fail, and watch whether the overlay pops up and which code it shows. 3) Tell me the code, and I'll fix the actual cause");
        out.add(e1241);

        Entry e1240 = new Entry("v1.24.0", "2026-10-25");
        e1240.add(new Group(s("新功能", "New"),
                s("聊天机器人正式成为底部的一个页签，叫「聊聊」。一，进页签就能跟 AI 聊天：它能帮你新建、修改、删除任务（老规矩，先出提案卡，你点应用才生效，删除也不例外），能教你这个软件怎么用，也能帮你改设置。二，你明显分神时，它会主动发来一条消息：「你已经很分神了啊，让我来帮帮你」，陪你聊这个任务怎么改才做得下去。三，任务超时到了结束页，页面里直接有聊天区，AI 先开口问你做得怎么样，你当场聊完再决定下一步。四，所有对话，包括它主动发的，都存在「聊聊」页签里，随时能翻",
                  "The chat companion is now a bottom tab of its own, called Chat. One: open the tab and talk — it can suggest creating, changing or deleting tasks (same rule as always: a suggestion card first, nothing happens until you tap Apply, deletions included), it can teach you how to use this app, and it can change settings for you. Two: when you are clearly distracted, it speaks first — \"you've been pretty distracted, let me help you with that\" — and talks through how this task could be reshaped so you can actually do it. Three: when a task runs out of time, the end page now has a chat area right inside it; the AI opens by asking how it went, you talk it through on the spot, then decide what comes next. Four: every conversation, including the ones it starts, lives in the Chat tab, ready to scroll back through")));
        e1240.why = s("聊天不该是藏在角落里的功能，它应该是你随时能说话的伙伴；分神和超时正是最需要有人拉一把的时刻，它在那时出现，比事后的统计有用",
                "Chat shouldn't be a feature tucked in a corner — it should be the companion you can talk to any time. Distraction and time-up are exactly the moments a hand helps most; showing up then beats any after-the-fact statistic");
        e1240.tryIt = s("1）点底部「聊聊」，说「帮我建个明天读书的任务」，看提案卡再点应用；2）问它「屏幕守卫在哪关」，看答得对不对；3）让一个任务超时，在结束页的聊天区跟它说话，回页签看对话在不在；4）开守卫故意分神一次，看聊天里有没有它主动发的消息（真正开口聊天要等聊天代理部署好，没部署时它会如实提示）",
                "1) Open the Chat tab at the bottom, say \"create a reading task for tomorrow\", check the suggestion card, then tap Apply. 2) Ask it \"where do I turn off the screen guard\" and see whether the answer is right. 3) Let a task run out of time and talk to it in the chat area on the end page, then open the Chat tab and check the conversation is there. 4) Turn the guard on and get distracted once — see whether its message shows up in the chat (real replies need the chat proxy deployed; until then it will honestly say so)");
        out.add(e1240);

        Entry e1230 = new Entry("v1.23.0", "2026-10-25");
        e1230.add(new Group(s("新功能", "New"),
                s("三件。一，任务页最上方多了「今日时间账」：今天还剩多少小时、必干的活占多少小时、还空余多少小时，一眼看清今天装不装得下，数字随你完成任务实时变。二，昨天没干完的任务会自动滚到今天变成必干：昨天到期或排进昨天日程、没做完的，今天打开就升为必干、排进今天，名字旁有个小小的「昨」字（每天重复的任务除外，它自己会再生）。三，聊天能排程了：跟 AI 说「帮我把今天重新排一下」，它按你的规矩（每件按时长乘一点五留缓冲、不排过晚上十点半、排不下会明说）给出新日程，出一张排程卡，你点「应用」才生效；新加的和滚进来的必干任务，App 会自己填进今天的空档，不用你开口",
                  "Three things. One, the task page now opens with a time account for today: how many hours are left today, how many the must-do work takes, and how much is still free — you see at a glance whether today can hold it all, and the numbers move as you finish tasks. Two, yesterday's unfinished tasks roll into today as must-dos: anything that was due yesterday or sat in yesterday's schedule and didn't get done opens today already promoted to must-do and placed into today's plan, with a small marker next to its name (daily repeating tasks are the exception — they regenerate on their own). Three, chat can schedule now: tell the AI \"replan my day\", and it lays out a new schedule by your rules (every task counts at one-and-a-half times its length for buffer, nothing past 22:30, and anything that doesn't fit is said out loud), presented as a plan card that only takes effect when you tap Apply; newly added and rolled-in must-dos are slotted into today's gaps by the app itself, no asking needed")));
        e1230.why = s("先看见今天装不装得下，再决定接不接新活，心里有数就不慌；拖延最怕任务掉进黑洞没人管，滚到今天变必干，它就跑不掉；排程这种事说一句比拖十下快，但最终拍板还是你",
                "See whether today can hold it before you take on anything new, and there is nothing to be anxious about; procrastination's worst trick is a task falling into a black hole where nobody watches it — rolled into today as a must-do, it can't get away; and saying one sentence is faster than dragging ten blocks around, while the final call stays yours");
        e1230.tryIt = s("1）打开任务页看最上面的时间账，对一下和你心里的数合不合，再完成一个必干任务，看数字有没有跟着变；2）找一个昨天到期没做完的任务，看它今天是不是变成必干、名字旁有「昨」字、并且排进了今天的日历；3）新建一个今天要做的必干任务，什么都别点，去日历页看它是不是自己出现在空档里；4）等聊天代理部署后，在对话里说「帮我把今天重新排一下」，检查排程卡，再点「应用」确认日历真的变了",
                "1) Open the task page and check the time account at the very top against the numbers in your head, then finish one must-do task and watch the numbers move. 2) Find a task that was due yesterday and never got done: today it should be a must-do, carry the small marker next to its name, and sit inside today's calendar. 3) Create a new must-do task for today and touch nothing else — open the calendar and see whether it placed itself into a gap. 4) Once the chat proxy is deployed, say \"replan my day\" in a chat, check the plan card, then tap Apply and confirm the calendar really changed");
        out.add(e1230);

        Entry e1220 = new Entry("v1.22.0", "2026-10-25");
        e1220.add(new Group(s("新功能", "New"),
                s("新增「和 AI 聊聊这个任务」。任务编辑里点进去就能跟 AI 聊这个任务——它知道这个任务的标题、备注、计划时长和今天已经做了多久。你觉得任务哪里别扭，跟它说，它会提出具体改法（改标题、改时长、拆成子任务、挪时间），变成一张提案卡摆在对话里，你点「应用」才真正改，点「不用」就当没提过。任务页也有一个不带任务的聊天入口，想到什么都能聊",
                  "New: \"Chat with AI about this task\". Open it from a task's edit sheet and talk the task through with an AI that knows its title, note, planned length and how much you have already done on it today. Say what feels off about the task and it proposes a concrete fix — rename it, change its length, split it into subtasks, move its time — as a suggestion card inside the chat. Nothing changes until you tap Apply; tap \"No, thanks\" and it is as if it never suggested it. The task page also has a chat entry with no task attached, for anything on your mind")));
        e1220.add(new Group(s("改进", "Improved"),
                s("任务名列可以拉宽了：列表里拖动就能把任务名那一列拓宽，宽度会记住；名字太长时在行里最多换成两行显示；点开任务时名字完整显示、不再被截断",
                  "The task-name column can be widened: drag in the list to make the name column broader and the width is remembered; a long name now wraps to at most two lines inside its row; and when you open a task, its name shows in full, never cut off")));
        e1220.why = s("任务没做好，很多时候不是不想做，是任务本身没想清楚——太大、太糊、或者时机不对。先花两分钟聊清楚再动手，比硬撑、拖着、自责都管用。另外，任务名是认任务的第一眼，列太窄、名字被截断时找任务要多点好几下",
                "A task undone is often not about willpower — the task itself was never thought through: too big, too vague, or at the wrong time. Two minutes of talking it clear first beats gritting your teeth, dragging it along, or blaming yourself. Also, the task name is the first thing you recognise a task by — when the column is too narrow and names are cut off, finding the right task takes several extra taps.");
        e1220.tryIt = s("1）随便打开一个任务的编辑页，点「和 AI 聊聊这个任务」，说一句「这个任务我一直拖着，不知道从哪下手」，看它怎么接话；2）等它给出提案卡，点一次「应用」，回任务列表确认改动真的生效；再聊一次、点「不用」，确认任务没被动过；3）看对话页顶部小字，那是现在实际在用的模型，系统会自动挑当时最强的免费模型，它失败了会自动换下一个",
                "1) Open any task's edit sheet, tap \"Chat with AI about this task\", and say \"I keep putting this off and don't know where to start\" — see how it picks the conversation up. 2) When it offers a suggestion card, tap Apply once and check the task list to confirm the change really landed; chat once more, tap \"No, thanks\" this time, and confirm the task is untouched. 3) Look at the small line at the top of the chat page: that is the model actually answering right now — the system picks the strongest free model of the moment automatically, and if it fails, moves on to the next one by itself.");
        out.add(e1220);

        Entry e1214 = new Entry("v1.21.4", "2026-10-25");
        e1214.add(new Group(s("新功能", "New"),
                s("模型改为按需下载：黄色识别模型和语义小模型不再装进安装包，安装包瘦了约 10 MB；谁开哪个功能，就在设置「模型下载」里把对应模型下到手机上，下完自动校验、坏了会自己报错让你重下",
                  "Models are downloaded on demand now: the image model and the semantic mini-model no longer ride inside the install package, which is about 10 MB slimmer. Whatever feature you turn on, download its model in Settings → Model downloads; each one is verified after downloading, and a bad file reports itself and asks to be downloaded again"),
                s("守卫能判「内容和任务合不合」了：以前守卫只认应用类别和关键词——任务是看张雪机车的视频、你却在看美食视频，它多半看不出来。现在粗判拿不准的画面会多问一层：先用手机本地的小模型比一比内容和任务像不像，还拿不准才把文字（敏感信息已自动打码，绝不发图）发给云端大模型终判。云端连不上时自动改用本地模型接着判，不耽误守卫工作",
                  "The guard can now judge whether content matches the task: before, it only knew app categories and keywords — if the task was watching Zhangxue motorcycle videos and you were watching food videos instead, it mostly couldn't tell. Now, a frame the quick checks can't decide gets one more layer: an on-device mini-model first compares how alike the content and the task are, and only if that is still unsure does it send the text (sensitive bits auto-masked, never an image) to a cloud model for the final call. If the cloud is unreachable it quietly keeps judging with the local model, so the guard never stops working"),
                s("设置里多了两个开关：「语义判定」关掉后只用本地判定、任何数据不出手机；「测试者模式」（当时暂名「测试模式」，v1.24.1 正式改名）是给愿意帮忙查错的用户准备的，打开后判定结果会显示来源等诊断信息",
                  "Two new switches in Settings: turn \"Semantic verdicts\" off and judging stays fully on-device — nothing leaves the phone. \"Tester mode\" (introduced as \"Test mode\", formally renamed in v1.24.1) is for people willing to help debug: with it on, verdicts show where each call came from and other diagnostic info")));
        e1214.why = s("三件其实是一件——让守卫从「认应用」进到「认内容」，又不把安装包撑大、不把你的屏幕文字随便送出去。模型按需下载是这个平衡的支点：包里只留引擎，模型谁用谁下；语义判定只传打码后的文字、还留了彻底关掉的开关，判得准和护得住隐私不该二选一",
                "The three are really one: move the guard from recognising apps to recognising content, without bloating the install package or sending your screen text around carelessly. On-demand models are the pivot of that balance — the package keeps only the engine, and whoever uses a feature downloads its model. Semantic judging sends only masked text and keeps a switch that turns it off completely: judging well and guarding privacy should never be a trade-off.");
        e1214.tryIt = s("1）装好后先去设置「模型下载」，把两个模型都下下来（黄色识别约 12 MB、语义小模型约 24 MB），留意下载完都有校验通过的提示；删掉包里旧模型后安装包应明显变小。2）开计时做一个任务（比如「看张雪机车视频」），去微信视频号看一个美食视频：以前这种多半放行，现在语义层应能判出不相关并走问询；再切回机车视频，应判相关放行。3）把设置里「语义判定」关掉，重复一次：判定只剩本地分数，测试窗里会标明来源是本地。4）断网或开飞行模式再触发一次拿不准的画面：守卫应照常给出判定（本地降级），界面上不出现任何报错字样；若你打开了设置里的「测试者模式」，判定底部才会多一行「大模型无法连接，用本地小模型」",
                "1) After installing, go to Settings → Model downloads and download both models (image model about 12 MB, semantic mini-model about 24 MB) — each should report verified when done; the install package itself should be visibly smaller now. 2) Start a timer on a task (say \"watch Zhangxue motorcycle videos\"), then watch a food video in WeChat Channels: this used to slip through, now the semantic layer should call it unrelated and start an inquiry; switch back to a motorcycle video and it should pass as relevant. 3) Turn \"Semantic verdicts\" off in Settings and repeat: judging uses only the local score, and the test window labels the source as local. 4) Go offline or into airplane mode and trigger another unsure frame: the guard should still reach a verdict (local fallback) with no error text anywhere; only if you also turned on \"Tester mode\" in Settings does a line appear at the bottom of the verdict: the cloud model is unreachable, judging with the local mini-model.");
        out.add(e1214);

        Entry e1213 = new Entry("v1.21.3", "2026-10-25");
        e1213.add(new Group(s("新功能", "New"),
                s("守卫测试模式开之前，先选一个任务当「尺子」：点开测试模式会先弹一个选择页——选你现有的任务（今天的排在前面）、临时建一个（只填标题、备注可选，只在这次测试里用，永远不会进你的任务列表）、或者不选。判定本来就是拿屏幕内容跟任务比对：以前没计时就没任务可比，只能按内容类别粗判、几乎总显「不分神」，你没法验收它判得对不对。现在选好尺子再开测，悬浮窗里还会写明当前尺子是哪条任务；关掉测试模式，选的尺子就清掉，下次重选。无障碍服务自动续开测试时沿用你上次选的尺子，不会半路弹页打断你。",
                  "Guard test mode now asks for a ruler task first: turning test mode on opens a picker — choose one of your existing tasks (today's first), create a temporary one (title only, note optional; it lives only for this test session and never enters your task list), or pick none. A verdict is fundamentally \\\"does what's on screen match the task\\\": with no timer running there used to be no task to compare against, so it could only judge by content category and almost always said \\\"not distracted\\\" — impossible to verify. Now you pick the ruler before testing, the floating window names the ruler in use, closing test mode clears the pick, and when the accessibility service resumes test mode on its own it reuses your last pick instead of popping the picker at you."),
                s("宽限可以选到点怎么办了，而且到点真的会办：屏幕内容守卫的问询页上，宽限按钮上方多了一行单选——「退掉这个软件」（默认）或「只放到后台」，选一次下次默认沿用。以前宽限到点只是不再拦你、等下一次采样再抓到才跳回；现在你点宽限的那一刻就排好闹钟，到点它先复查你是不是还停在当时那个分神软件里：还在，就按你选的方式处理（退掉＝把那个软件切到后台并跳回你该用的软件；只放后台＝只切后台、不往回拉）；已经离开了，就什么都不做。处理发生时会在守卫记录和任务日志里留一条，写明用了哪种方式。先说清安卓的边界：一个应用杀不掉另一个应用，所谓「退掉」就是按 HOME 把它切到后台——不是卸载、不是强行停止。",
                  "Grace now has a chosen consequence, and it actually fires on time: on the screen-content guard's inquiry page, above the grace buttons there is a new two-way choice — \\\"Quit that app\\\" (default) or \\\"Background only\\\" — remembered for next time. Before, an expired grace merely stopped shielding you and jumped back only if a later sample caught the same category again; now, the moment you take grace, an alarm is set for its expiry. When it fires, the guard first checks whether you are still in the app that triggered the inquiry: if you are, it does what you chose (quit = send that app to the background via HOME and jump back to the app you should be using; background only = HOME and nothing more); if you have already left, it does nothing. Each enforcement is written into the guard events and the task log, naming the mode used. One Android limit, stated plainly: one app cannot kill another, so \\\"quit\\\" means pressing HOME to background it — not an uninstall, not a force-stop.")));
        e1213.add(new Group(s("改进", "Improved"),
                s("测试模式恢复「画面未变，跳过」：这是你上一版之后改定的——该跳就跳，跟正式守卫一致，省电也真实。但跳过时不再只剩一行状态：上一帧的判定正文会原样保留在窗口里（标着「上一帧判定」），你停在一个画面上，依然能看着它上次判了什么。正式守卫的采样和跳帧这版没动。",
                  "Test mode skips unchanged frames again — your call after the last release: skip what should be skipped, same as the real guard, saving battery honestly. But a skipped frame no longer leaves a lone status line: the previous frame's full verdict stays on the window (marked \\\"previous frame's verdict\\\"), so while you sit on one screen you can still see what it concluded last. The real guard's sampling and skipping are untouched in this release.")));
        e1213.why = s("两件都是你说完我记下、这版落地的。一件是验收的前提：测试模式总显「不分神」，不是判定太宽，而是它根本没有任务可比——你举的例子最能说明问题：任务是「回肖诗婷的微信消息」，你在回别人的消息，这该不该判分神，全看它拿哪条任务当尺子。没尺子的判定，测了也白测。另一件是你批准的守卫闭环：问询时你亲口给的宽限时长，以前到点全靠「下一次采样再抓到」才算数，那不是守信，是碰运气；到点主动复查、按你选的方式处理、处理完留记录，这个环才闭上。",
                "Both items are things you said and this release lands. One is the precondition for verifying anything: test mode always said \\\"not distracted\\\", not because the judging was lax but because it had no task to compare against — your own example proves it: if the task is \\\"reply to Xiaoshiting on WeChat\\\" and you are replying to someone else, whether that counts as drift depends entirely on which task is the ruler. A verdict without a ruler is untestable. The other closes the guard loop you approved: the grace length you grant in person used to count only if a later sample happened to catch you again — that is luck, not keeping a promise. Checking proactively at expiry, acting the way you chose, and leaving a record is what closes the loop.");
        e1213.tryIt = s("两处都可以试：1）去权限体检页打开守卫测试模式——会先弹选尺子页：随便选一个你现有的任务（或者临时建一个，比如标题写「看张雪机车视频」），再去微信视频号里看别的视频，测试窗应能判出分神嫌疑并写明尺子是哪条；停在一个画面别动，下一帧会显示「画面未变，跳过」但上一帧的判定还留在窗里。关掉测试模式再开，尺子要重新选。2）正式守卫里试宽限：开着守卫计时、故意触发一次问询，在问询页把到点处理切到「只放到后台」，点「给我 30 秒收尾」，到点后若你还停在那个软件里，它会被切到后台、但不会把你拉回任务软件；再触发一次、改回「退掉这个软件」，到点应被切后台并直接跳回任务。两次处理在任务日志里都能查到记录。",
                "Two things to try: 1) On the Permissions page turn on guard test mode — the ruler picker appears first: pick any existing task (or make a temporary one, say titled \\\"watch Zhangxue motorcycle videos\\\"), then go watch something else in WeChat Channels; the test window should flag a distraction suspicion and name its ruler. Stay on one screen and the next frame shows \\\"frame unchanged, skipped\\\" with the previous verdict still on the window. Turn test mode off and on again — the ruler must be picked afresh. 2) Try grace in the real guard: with the guard on and a timer running, trigger an inquiry on purpose, switch the consequence to \\\"Background only\\\", tap \\\"30 more seconds\\\" — at expiry, if you are still in that app it is sent to the background without pulling you back. Trigger once more, switch back to \\\"Quit that app\\\": at expiry it should be backgrounded and you should land back on your task. Both enforcements are recorded in the task log.");
        out.add(e1213);

        Entry e1212 = new Entry("v1.21.2", "2026-10-25");
        e1212.add(new Group(s("改进", "Improved"),
                s("「建议设置」页多了一项「无障碍截图通道」：新装或升级后第一次打开时会呈现的那一页，现在把无障碍也列在里面（排在悬浮窗后面），点它就直接跳到系统的无障碍设置去开——以前这一项只藏在权限体检页里。这一项的说明也写明白了：它是给屏幕内容守卫用的，守卫开着计时时靠它定期截一眼屏幕、看你做的是不是任务相关的事；不用屏幕守卫就不用开它，不开只是守卫没法看屏幕、守卫测试模式也用不了。页面开头也改直白了：这些都是可选的，每一项说明下面都写清了是用来干什么的，按你用不用对应功能决定，不开不影响其他功能使用。",
                  "The Suggested settings page gains an \"Accessibility screenshot channel\" item: the page shown once after install or upgrade now lists accessibility too (right after the overlay item), and tapping it jumps straight to the system accessibility settings — before, this switch only lived on the Permissions page. The item says plainly what it is for: it powers the screen-content guard — while a timer runs with the guard on, it screenshots the screen now and then to check you are on task. If you don't use the screen-content guard, don't turn it on; without it the guard simply can't see the screen, and guard test mode is unavailable too. The page intro now says it outright as well: all of these are optional, each item explains what it is for, you decide by whether you use that feature, and skipping one never affects the others.")));
        e1212.add(new Group(s("修复", "Fixed"),
                s("守卫测试模式现在能逐帧验收了：以前它沿用正式守卫的「画面没变就跳过」，你停在一个页面不动，第二帧起就只剩一行「画面未变」，再也看不到识别和判定——没法验收的正是这个。现在测试模式每一帧都跑完整分析、刷出新的读数（同一画面重复显示相同判定是正常的）；截图前会先把测试悬浮窗自己藏起来、帧到手再恢复，免得窗里的文字被拍进画面、污染「读到」的内容；窗口一打开先显示「测试模式已开，正在截第一帧…」，让你立刻知道它在工作。正式守卫的采样和跳过逻辑一点没动。",
                  "Guard test mode can now be verified frame by frame: it used to inherit the real guard's \"skip if the frame didn't change\", so if you stayed on one screen, from the second frame on you got a single \"frame unchanged\" line and never saw recognition or verdicts again — the very thing you wanted to check. Test mode now runs the full analysis on every frame and refreshes the readings (seeing the same verdict again on an unchanged screen is expected); it hides its own floating window before each capture and restores it once the frame arrives, so the window's own text no longer lands in the frame and pollutes what it \"reads\"; and the moment the window opens it shows \"Test mode is on, capturing the first frame…\" so you know it's alive. The real guard's sampling and skipping are untouched."),
                s("计时中点「预览悬浮窗」不再闪一下消失：以前计时中点预览，样例内容（预览任务／24:59）会被正在跑的悬浮窗不到一秒覆盖回真实任务，看着就像预览坏了。现在计时中点预览会直接弹一句说明：正在计时，悬浮窗显示的就是当前任务，预览只在没计时时看；没计时时的 10 秒样例预览不变。",
                  "Tapping \"Preview floating window\" while a timer runs no longer flashes and vanishes: before, the sample content (\"preview task / 24:59\") was overwritten by the live floating window in under a second, which looked like the preview was broken. Now it shows a plain message instead — a timer is running, the floating window is already showing the current task, and preview is for when nothing is timing. The 10-second sample preview when idle is unchanged.")));
        e1212.why = s("无障碍是屏幕守卫和守卫测试模式的前提，却没出现在安装后第一页的清单里：新用户照着清单一页开完，守卫还是截不了图，因为最关键的那一项根本没在清单上。这版把它补进首启页，并把「可选、用不上就别开」说清楚，装完一次就能把自己要用的功能配齐。另外两处修的是验收工具自己的毛病：测试模式沿用了正式守卫的省电跳帧，停在一个画面上验收时反而什么都看不到；计时中点预览又被实时悬浮窗瞬间覆盖，看着像坏了——拿来验收的工具先得自己可信，才谈得上验收判定。",
                "Accessibility is a prerequisite for the screen-content guard and its test mode, yet it was missing from the first-run checklist: a new user could work through the whole list and the guard still couldn't screenshot, because the one switch it needs was never on the page. This release adds it to the first-run page and states plainly that it is optional — skip it if you don't use the feature — so a fresh install can be set up in one pass. The other two fixes are the verification tool's own faults: test mode had inherited the real guard's power-saving frame skip, so staying on one screen to check it showed nothing at all; and preview during a running timer was instantly overwritten by the live window, which looked broken. A tool you verify with has to be trustworthy itself first.");
        e1212.tryIt = s("从设置页进「建议设置」：第六项「无障碍截图通道」排在悬浮窗后面。没开时点它，直接跳到系统无障碍设置，找到知行的服务开启，返回本页状态会自动变成「已开启」。全新安装或升级后第一次打开，呈现的也是这同一页，点「以后再说」就能关掉，不拦你用其他功能。再试两处：1）打开守卫测试模式，停在任意一个页面别动——每 10 秒都应刷出一整帧新的读数（时间、读到的文字、判定），不再只剩「画面未变」一行，且「读到」里不该出现测试窗自己的文字；2）随便开始一个任务计时，再去权限体检页点「预览悬浮窗」——应弹出一句文字说明，而不是样例闪一下消失。",
                "Open Settings → Suggested settings: the sixth item, \"Accessibility screenshot channel\", sits right after the overlay item. While it is off, tap it to jump to the system accessibility settings, enable KnowDo's service, and come back — the status refreshes to \"On\" by itself. A fresh install or the first open after an upgrade shows this same page, and \"Later\" dismisses it — nothing blocks the rest of the app. Two more checks: 1) Turn on guard test mode and stay on any screen without touching it — every 10 seconds a full new reading should appear (time, text read, verdict), not a lone \"frame unchanged\" line, and the text it \"reads\" should not contain the test window's own words. 2) Start any task timer, then go to the Permissions page and tap \"Preview floating window\" — you should get a short text message, not a sample that flashes and disappears.");
        out.add(e1212);

        Entry e1211 = new Entry("v1.21.1", "2026-10-25");
        e1211.add(new Group(s("修复", "Fixed"),
                s("结束页没人理时不再永远安静：任务到点、「时间到了」页面弹出后，如果你把手机放一边既不确认完成也不加时，60 秒后它会自己开始催——先震动，无反应再响渐强铃，之后每隔几分钟一轮，直到你回来点任意按钮处置为止（点完成或加时立刻停）。节奏和轮数跟随你的催促档位：严格档无限催、标准档催满轮数就停、温和档不催；每个任务自己的 alarm 模式照样说了算——设了静默就只震不响，设了关闭就完全不催。",
                  "The end page no longer stays silent forever when ignored: after a timer ends and the \"time's up\" page appears, if the phone sits untouched — neither confirmed done nor extended — after 60 seconds it starts nagging on its own: vibrate first, then the fade-in ring if there's still no response, repeating every few minutes until you come back and tap anything (done or extend stops it at once). Pace and rounds follow your nagging profile — strict nags forever, standard stops at its round cap, gentle never nags — and each task's own alarm mode still rules: silent means vibrate-only, off means never."),
                s("切走再回来的任务不再从头倒数：以前暂停一个任务、去做别的、再回来点它的开始，它会从完整时长重新倒计时，之前做过的时间全作废。现在所有开始入口都按今天已经计过的时间抵扣——回来时从剩余时间接着倒数，并提示你还剩多久。已经做满总时长的、标记完成后再开始的、以及你明确「重置」过的，都仍然从完整时长开始；带子任务的任务暂不抵扣（它的进度不只看总时长）。",
                  "A task you return to no longer restarts from zero: before, if you paused a task, went off to do something else, then came back and tapped its start, it counted down from the full length again and the time already spent was thrown away. Now every start entry deducts what you have already timed today — you pick up from the remaining time, with a hint of how much is left. A task already done in full, one started again after being marked done, or one you explicitly reset still starts from the full length; tasks with subtasks are not deducted for now (their progress is more than a total).")));
        e1211.add(new Group(s("改进", "Improved"),
                s("注册时把「确认邮件可能进垃圾箱」说在前面了：注册页上单独一段加粗提醒——知行处于初期测试阶段，确认邮件很有可能被邮箱放进垃圾箱，收件箱里找不到就先去垃圾箱里找；注册提交后的提示里也再带一句短提醒。",
                  "Sign-up now warns up front that the confirmation email may land in spam: a separate bold note on the sign-up form explains that KnowDo is in early testing and the confirmation email is quite likely to be filtered into the spam folder — if it is not in the inbox, look there first. The message shown after submitting sign-up carries a short reminder too.")));
        e1211.why = s("到点后的结束页是个没人管的状态：计时在系统眼里还没结束，空档催促看不见它，页面自己又不会升级提醒——所以你把手机放一边，它就三五分钟、乃至永远安安静静。这一版给结束页补上和空档催促同节奏的升级链，把这个盲区堵上。",
                "The post-deadline end page was a state nobody owned: the timer still counts as running, so the idle nagging can't see it, and the page itself had no escalation — put the phone down and it stayed quiet for three minutes, five minutes, forever. This release gives the end page the same escalation rhythm as the idle nagging and closes that blind spot.");
        e1211.tryIt = s("三处都可以试：1）随便建一个 1 分钟任务开始计时，到点后把手机放一边、不碰它：约 60 秒后应先震动，接着铃声渐强，之后循环催；回到页面点「做完了」或任意加时，催促立刻停。2）开始一个长任务，做几分钟后暂停，去开始另一个任务，再回来开始前一个——应弹出「继续计时（剩余约 …）」，从剩余时间接着倒数。3）退出登录打开注册页，能看到加粗的垃圾箱提醒；注册一个新账号，提交后的提示里也有「还没收到？多半在垃圾箱里」。",
                "Three things to try: 1) Create any 1-minute task and start it; when it ends, put the phone down and don't touch it: after about 60 seconds it should vibrate, then the ring should fade in, and the rounds should keep coming; back on the page, tap \"Done\" or any extension and the nagging stops at once. 2) Start a long task, pause it after a few minutes, start another task, then come back and start the first one — you should see a \"resuming (about … left)\" hint and it counts down from the remaining time. 3) Log out and open the sign-up form to see the bold spam-folder note; sign up a new account and the post-submit message reminds you to check spam too.");
        out.add(e1211);

        Entry e121 = new Entry("v1.21.0", "2026-10-25");
        e121.add(new Group(s("新功能", "New"),
                s("守卫测试模式：打开后每 10 秒截一帧跑一遍完整判定，把读到的文字、判定结论和连续命中张数都写在一个小悬浮窗里——你自己操控屏幕，就能亲眼看它判得对不对。测试模式只显示，永远不会真的弹窗或跳回。",
                  "Guard test mode: when on, it captures a frame every 10 seconds, runs the full verdict pipeline, and shows what it read, what it concluded, and the running hit streak in a small floating window — drive the screen yourself and watch whether it judges right. Test mode only displays; it never pops the inquiry page or jumps you back."),
                s("无障碍截图通道：守卫改用无障碍服务一次性截图，不用再每次计时点一次录屏授权；服务被系统杀掉后会自己回来续上。没开无障碍时自动回退原来的录屏通道。",
                  "An accessibility capture channel: the guard now screenshots through the accessibility service, so there is no per-timer screen-capture grant to tap; if the system kills the service it comes back and resumes on its own. With accessibility off, it falls back to the old capture channel automatically.")));
        e121.add(new Group(s("改进", "Improved"),
                s("采样变密了：从平均一百多秒一张改成随机 15–45 秒、平均 30 秒一张，短暂刷一下也会被逮住；画面没变的那一帧直接跳过不分析，省电。分析顺序改成先便宜后贵——先看是哪个应用、屏幕上现成的文字，判不了才跑看图模型和 OCR。",
                  "Sampling is denser: from one frame every hundred-odd seconds to a random 15–45 seconds, about 30 on average, so a brief drift gets caught; a frame identical to the last is skipped outright to save battery. Analysis is ordered cheap-first — which app it is and the text already on screen first; the image model and OCR only run when those can't decide."),
                s("注册页的验证邮件说明改了：现在会明确告诉你，确认邮件是从 tiguo.net 邮箱发来的（发件人 noreply@tiguo.net）。",
                  "The sign-up note about the verification email now says plainly that it arrives from a tiguo.net address (sender noreply@tiguo.net).")));
        e121.why = s("你问采样能不能像 Truple 那样密，又担心耗电；更要紧的是判定质量一直没法亲眼核——提示从没出现过，到底是没分神还是没逮住，你无从知道。所以先把「看得见」做出来：测试模式就是给你验收判定用的。",
                "You asked whether sampling could be as dense as Truple's, and worried about battery; more importantly, verdict quality could never be checked with your own eyes — when no prompt ever appeared, there was no way to tell \"no drift\" from \"never caught\". So visibility comes first: test mode exists so you can verify the judging yourself.");
        e121.tryIt = s("设置 → 权限体检 → 屏幕内容守卫 → 先点「去开启」把无障碍截图通道打开（在系统无障碍设置里找到「知行屏幕守卫」开启），回来打开「守卫测试模式」；然后随便切换几个应用、刷一会儿手机，看悬浮窗每 10 秒的读数：应用名对不对、读到的文字对不对、判定合不合理。看完点悬浮窗右上角 ✕ 关闭。",
                "Settings → Permissions → Screen-content guard → tap \"Enable\" to turn on the accessibility capture channel (find \"KnowDo screen guard\" in the system accessibility settings), come back and switch on \"Guard test mode\"; then switch between a few apps and browse for a while, watching the floating window update every 10 seconds — is the app name right, is the text it read right, does the verdict make sense? Tap the ✕ at the window's top-right corner to stop.");
        out.add(e121);

        Entry e120 = new Entry("v1.20.0", "2026-10-25");
        e120.add(new Group(s("改进", "Improved"),
                s("日历变简单了：顶部的今日汇总和下面的未排程任务列表都去掉了，日历只剩时间轴本身；「问 AI 重排」保留，改走数据库直接同步，不再绕 Drive。",
                  "The calendar is simple now: the today summary at the top and the unscheduled-task list below are gone — the calendar is just the timeline itself. \"Ask AI to re-plan\" stays, now syncing straight through the database instead of via Drive."),
                s("新建和编辑任务统一成一个弹层：在哪儿建都长一样，时间、重要性、重复和这个任务自己的 alarm 模式（有声、静默、关闭，或跟随全局）一次设好。",
                  "Creating and editing a task now share one sheet that looks the same everywhere: date and start time, importance, repeat, and this task's own alarm mode (sound, silent, off, or follow the global setting) all in one place.")));
        e120.add(new Group(s("新功能", "New"),
                s("点日历空白处就能加任务：开始时间自动填你点的那个点，建好顺手排进日程。",
                  "Tap an empty spot on the calendar to add a task: the start time is filled in with the point you tapped, and the task is planned into the day right away."),
                s("把计划块拖到现在线上面，任务自动变完成；再拖回来，又变回未完成。",
                  "Drag a plan block above the now-line and the task completes itself; drag it back below and it is unfinished again.")));
        e120.add(new Group(s("改进", "Improved"),
                s("新用户默认变温和：不再默认每几分钟催一轮，任务结束也不默认出声；想要严格的，去设置里自己开。已在用的设置原样保留，不受影响。",
                  "New users get gentler defaults: no nagging round every few minutes and no sound when a timer ends, unless you turn them on in Settings. Existing setups are kept exactly as they are."),
                s("注册时要输两遍密码防输错；注册页也会提醒，验证邮件是从 Supabase 发来的，记得去垃圾邮件里找。",
                  "Sign-up now asks for the password twice so a typo can't lock you out, and the sign-up page explains that the verification email comes from Supabase — check your spam folder for it.")));
        e120.why = s("你对着日历截图把三块地方圈了出来，说它们让日历显得乱；点空白建任务是学 Google 日历，少绕一步；"
                        + "默认太猛会吓到第一次用的人，所以狠的只留给自己在设置里开。",
                "You circled three areas on a calendar screenshot and said they make it feel cluttered. Tapping an empty spot "
                        + "to create is borrowed from Google Calendar — one step less. Defaults that hit hard scare first-time users, "
                        + "so the strict behaviour is now something you switch on yourself in Settings.");
        e120.tryIt = s("①打开日程页展开日历，看它是不是只剩时间轴（右上角留了个小小的「问 AI 重排」，点它就走数据库请 AI 重排）；②在日历下午的空白处点一下建个任务；"
                        + "③把一个计划块拖到上午去，再拖回来；④分别从日历和任务列表各建一个任务，对比弹层是不是长一样。",
                "1) Open the day page and expand the calendar — is it just the timeline now? "
                        + "2) Tap an empty afternoon spot on the calendar to create a task. "
                        + "3) Drag a plan block into the morning, then drag it back. "
                        + "4) Create a task from the calendar and one from the task list, and compare the sheets.");
        out.add(e120);

        Entry e119 = new Entry("v1.19.0", "2026-10-25");
        e119.add(new Group(s("修复", "Fixed"),
                s("暂停结束后不再没人管：以前暂停时间一到、叫回一次之后就再也不催了——内部有个状态判错，"
                        + "把到期的暂停一直当成「还在暂停中」。现在暂停到期就算空档，照常进入催促。",
                  "A finished pause is no longer a dead end: before, once a pause ran out and called you back once, "
                        + "it never nagged again — an internal state was misjudged and the expired pause counted as "
                        + "\"still pausing\" forever. Now an expired pause counts as idle time and the nagging applies as usual.")));
        e119.add(new Group(s("新功能", "New"),
                s("空档催促变三段：先震动三十秒不出声，没反应再让声音在一分钟里由小变大，到顶停下，过五分钟再来一轮，直到你开始任务。",
                  "Idle nagging now comes in three stages: vibrate for thirty seconds with no sound first; if nothing happens, "
                        + "the sound fades in over a minute and stops at the top; five quiet minutes, then the next round — until you start a task."),
                s("alarm 页底部多了个大按钮，路人点一下就静音：手机响个不停时，旁边的人能帮你关掉，又碰不到你的任务；"
                        + "你下次亮屏会先看到谢谢页，可以直接继续刚才的任务。",
                  "The alarm page has a big button at the bottom that anyone can tap to mute it: if your phone keeps ringing, "
                        + "someone nearby can silence it without ever touching your tasks — and on your next unlock you get a "
                        + "thank-you page first, where you can jump straight back into the task you were on."),
                s("拿起手机时没有任务在进行，会直接全屏问你接下来做点什么，点一下就开始。",
                  "Pick up your phone with nothing running and it asks you, full-screen, what to do next — one tap starts it."),
                s("建议设置清单：电池优化、悬浮窗、全屏通知、精确闹钟、通知权限，逐项能查能开。",
                  "A Suggested settings list — battery optimization, display over other apps, full-screen notifications, "
                        + "exact alarms, and notifications — each one checkable and openable right from the list.")));
        e119.why = s("你反馈暂停完把手机晾着永远没动静，根子在那个判错的状态；先留个不出声的台阶，真没听见才出声，也不一上来就吵；"
                        + "不给空档留缝，拿起手机就得先定下一个任务；那五项设置不开，系统可能把知行在后台停掉，晨间和提醒就不准时——不开也能用，所以叫建议。",
                "You reported that after a pause the phone just sat there in silence forever — the root was that misjudged state. "
                        + "A silent first step before any sound; no gap left unasked — pick up the phone and you name the next task first. "
                        + "And without those five settings the system may stop KnowDo in the background, so the morning page and reminders "
                        + "run late — but everything still works without them, which is why they're suggestions.");
        e119.tryIt = s("①开始一个任务，暂停一分钟，全程别碰手机，到期后看它会不会接着催；"
                        + "②让它响起来，点底部大按钮，再灭屏、亮屏；"
                        + "③停掉所有任务，灭屏再解锁；④设置里点「建议设置」。",
                "1) Start a task, pause it for one minute, and don't touch the phone — after it expires, watch whether it keeps nagging. "
                        + "2) Let it ring, tap the big button at the bottom, then turn the screen off and on again. "
                        + "3) Stop everything, lock and unlock. 4) In Settings, open \"Suggested settings\".");
        out.add(e119);

        Entry e118 = new Entry("v1.18.0", "2026-10-25");
        e118.add(new Group(s("改进", "Improved"),
                s("日历改版：展开时不再盖住底部三个页签，随时可以切换；左边就是任务列表，右边是日历。",
                  "Calendar reworked: opening it no longer covers the three bottom tabs — switch any time. The task list is on the left, the calendar on the right."),
                s("排计划的方式变了：直接按住任务列表里的任务，拖进右侧日历松手就生成计划块，落点有预览并标起止时间；日历里原来单独的小列表去掉了。",
                  "Planning works differently now: hold a task in the list and drag it into the calendar on the right — a preview with start–end times follows, and letting go creates the plan block. The calendar's separate little list is gone.")));
        e118.add(new Group(s("新功能", "New"),
                s("日历分屏里，列表中每个任务都带开始按钮，点一下就开始计时，不用展开、不用回主页。",
                  "In the calendar split view, every task in the list has its own start button — one tap starts timing, no expanding and no going back to the home page.")));
        e118.why = s("上一版把能拖的任务放在日历旁边的附属列表里，多了一层中转。你要的是：任务在哪、日历在哪，手一拖就过去。",
                "The last version put the draggable tasks in a side list next to the calendar — one extra hop. What you asked for: the tasks where they are, the calendar where it is, one drag across.");
        e118.tryIt = s("主页点开日历 → 按住一个没排的任务拖到右边某个时刻松手；再点列表里任务的开始按钮试一下。",
                "Open the calendar on the home page → hold an unscheduled task, drag it to a time on the right and let go; then tap the start button on a task in the list.");
        out.add(e118);

        Entry e117 = new Entry("v1.17.0", "2026-10-25");
        e117.add(new Group(s("改进", "Improved"),
                s("晨间页现在会在你早上第一次用手机时就全屏出现，不用先打开知行。",
                  "The morning page now comes up full-screen the first time you use your phone in the morning — no need to open KnowDo first.")));
        e117.add(new Group(s("新功能", "New"),
                s("晨间页可以「暂停一会儿」：有急事先去处理，选个分钟数，它到点会自己回来。",
                  "The morning page can \"pause for a bit\": handle the urgent thing first, pick how many minutes, and it comes back on its own when the time is up."),
                s("设置「晨间」组里加了「测试晨间页」按钮，白天也能随时试一遍完整流程。",
                  "A \"Test the morning page\" button in Settings → Morning lets you run the full flow any time of day."),
                s("习惯页加了「晨间记录补记/修改」入口，可以切换日期，补改今天、昨天、前天的记录。",
                  "The Habits page has a \"Morning records: backfill / edit\" entry — switch the date and fix up today's, yesterday's, or the day before's records.")));
        e117.why = s("晨间首填的意义就是一天的第一件事——只有打开知行才出现，约束力不够；"
                        + "但真有急事时也不能被一页纸堵住，所以给它一个能推后、能补记的完整闭环。",
                "Morning check-in is meant to be the day's very first thing — appearing only when you opened "
                        + "KnowDo wasn't binding enough; but a real emergency shouldn't be blocked by one page "
                        + "either, so it now has the full loop: defer it, and backfill it later.");
        e117.tryIt = s("设置 → 晨间 → 点「测试晨间页」；在页面上点「暂停一会儿」选 5 分钟，看它到点是不是自己回来；"
                        + "再去习惯页点「晨间记录补记/修改」，切换到前天改一笔保存。",
                "Settings → Morning → tap \"Test the morning page\"; on the page, tap \"Pause for a bit\" "
                        + "and pick 5 minutes to watch it come back on its own; then go to Habits → "
                        + "\"Morning records: backfill / edit\", switch to the day before yesterday, change "
                        + "something and save.");
        out.add(e117);

        Entry e1161 = new Entry("v1.16.1", "2026-10-24");
        e1161.add(new Group(s("修复", "Fixed"),
                s("切换任务时不再被要求先填暂停卡：一个任务在计时中，直接点另一个任务的开始就会切换过去，"
                        + "原任务进度保留。暂停卡只在你对正在计时的任务点「暂停」时出现——"
                        + "那才是去喝水、上厕所这种中间休息。",
                  "Switching tasks no longer forces you through the pause card first: while a task is timing, "
                        + "just tap another task's Start to switch to it — the old task keeps its progress. "
                        + "The pause card only appears when you tap Pause on the task that is timing — "
                        + "that's the mid-task break, for water or the restroom.")));
        e1161.why = s("切换和暂停是两件事：此前实现把切换错误地路由进了暂停流程，"
                        + "换个任务干还要先给上一个任务填暂停的目的和时长。",
                "Switching and pausing are two different things: the switch had been wrongly routed through "
                        + "the pause flow, so moving on to another task first demanded a purpose and a length "
                        + "for pausing the previous one.");
        e1161.tryIt = s("开始一个任务，再到列表里点另一个任务的开始——应该一下子就切过去，不再弹任何卡。",
                "Start a task, then tap Start on another task in the list — it should switch instantly, "
                        + "with no card in between.");
        out.add(e1161);

        Entry e116 = new Entry("v1.16.0", "2026-10-24");
        e116.add(new Group(s("新功能", "New"),
                s("底部多了两个页签：「习惯」和「知行」。",
                  "Two new bottom tabs: \"Habits\" and \"Zhixing\"."),
                s("习惯有四种记法——至少型（每周至少几天，达标就是满分）、至多型（越少越好，超标扣分）、"
                        + "数值型（每天填个数，如步数）、累积型（一件件攒总数，如善事）；"
                        + "可以从默认习惯库里选，也可以自定义，每个习惯能设自己的提醒时间。",
                  "Habits come in four kinds — At-least (so many days a week; hitting the target is full marks), "
                        + "At-most (fewer is better; going over costs points), Number (one value a day, like steps), "
                        + "and Accumulating (a growing total, like good deeds). Pick from the built-in library or "
                        + "create your own; each habit gets its own reminder time."),
                s("知行页：知行合一指数（习惯达成＋任务完成比例＋分神控制三项合成）、本周和上周逐项对照、落差清单、下周目标。",
                  "The Zhixing page: a Unity of Knowledge and Action index (habits + task completion + drift control "
                        + "combined), this week vs last week item by item, a gap list, and next week's goals."),
                s("晨间首填（在设置里开启）：每天先填昨日习惯、看昨日小报、写晨间日记，再开启今天。",
                  "Morning check-in (turn it on in Settings): each day starts by filling in yesterday's habits, "
                        + "reading yesterday's mini report, and writing a morning diary line.")));
        e116.why = s("单个任务做没做只是一天的事；你想看的是这一周「知」与「行」对没对上。"
                        + "把习惯和任务完成汇成一个分数，每天早上先对昨天的账，一天从对齐开始。",
                "Whether a single task got done is one day's business; what you want to see is whether a whole "
                        + "week's knowing matched its doing. Habits and task completion now add up to one score, "
                        + "and every morning starts by settling yesterday's account — the day begins aligned.");
        e116.tryIt = s("点底部「习惯」→「＋添加习惯」从库里选一个（比如步数）→ 去「知行」看指数的构成；"
                        + "再到设置里打开「晨间首填」，明早打开知行会先进晨间页。",
                "Tap Habits at the bottom → \"+ Add a habit\" and pick one from the library (Steps, say) → "
                        + "open Zhixing to see how the index is made; then turn on \"Morning check-in\" in "
                        + "Settings — tomorrow morning, KnowDo opens on the morning page first.");
        out.add(e116);

        Entry e115 = new Entry("v1.15.0", "2026-10-24");
        e115.add(new Group(s("新功能", "New"),
                s("日历里能把任务拖进去了——打开日历的「任务列表」，左边出任务、右边是日历，"
                        + "把任务拖到想排的时刻就生成计划块（块长按计划时长 ×1.5，与排日程的老规矩一致）。",
                  "You can now drag tasks into the calendar — open the calendar's Task list: tasks on the "
                        + "left, calendar on the right. Drag a task to the moment you want and a plan block "
                        + "is created (its length is the task's planned length ×1.5, the usual scheduling rule)."),
                s("在日历里点任何一个任务块，左边会展开那个任务，笔记、子任务、开始/完成都能直接操作，"
                        + "和主页展开任务行是同一套。",
                  "Tap any task block in the calendar and that task expands on the left — note, subtasks, "
                        + "start/finish, all right there, the same expansion as on the home page.")));
        e115.why = s("排一天计划时不用在任务列表和日历之间来回跳；看到日历上的一块就能就地打开它。",
                "So planning a day doesn't mean jumping back and forth between the task list and the "
                        + "calendar — see a block on the calendar, open it right there.");
        e115.tryIt = s("主页点日历图标打开日历 → 点「任务列表」→ 把一个任务拖到右边某个时刻；"
                        + "再点日历上任意一个任务块，看左边是不是展开了它。",
                "Open the calendar from the home page → tap Task list → drag a task onto a time on the "
                        + "right; then tap any task block in the calendar and watch it expand on the left.");
        out.add(e115);



        return out;
    }
}
