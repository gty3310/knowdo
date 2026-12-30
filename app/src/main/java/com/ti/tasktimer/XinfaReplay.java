package com.ti.tasktimer;

import android.content.Context;

import com.ti.tasktimer.engine.Engine;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Replay;
import com.ti.tasktimer.engine.block.XinfaSpec;

import java.util.List;
import java.util.TimeZone;

/**
 * 试运行与确认（第 5 步，XINFA-BLOCKS 第 8 节）：打开一条心法之前，拿最近 7 天的账本重放一遍，
 * 用一两句大白话说会出手几次、哪几步猜不出来。不在主线程上调（要读库）。
 */
final class XinfaReplay {

    static final long DAYS_MS = 7L * 24 * 60 * 60_000L;
    private static final int MAX_EVENTS = 50_000;

    private XinfaReplay() {}

    /** 给打开时的确认框用的那段话；没有可放的就说没有。 */
    static String summary(Context c, XinfaSpec s) {
        try {
            long to = System.currentTimeMillis();
            long from = to - DAYS_MS;
            List<Replay.Event> evs = Engine.get(c).ledger().senseEvents(from, to, MAX_EVENTS);
            BlockRegistry reg = BlockRegistry.standard();
            final Context app = c.getApplicationContext();
            Replay.World w = pkg -> AppClass.of(app, pkg);
            Replay.Report none = Replay.run(reg, s, evs, from, to, TimeZone.getDefault(), w, false);
            Replay.Report pass = Replay.run(reg, s, evs, from, to, TimeZone.getDefault(), w, true);
            int days = evs.isEmpty() ? 0 : (int) Math.max(1, (to - Math.max(from, none.firstEventAt) + 86_399_999L) / 86_400_000L);
            StringBuilder guessed = new StringBuilder();
            for (String id : pass.guessed) {
                if (guessed.length() > 0) guessed.append(Strings.en() ? ", " : "、");
                guessed.append(reg.get(id) == null ? id : reg.get(id).name(Strings.en()));
            }
            return Strings.xinfaReplaySummary(days, none.fired, pass.fired, pass.acts.size(), guessed.toString());
        } catch (Exception e) {
            android.util.Log.w("XinfaReplay", "replay failed", e);
            return Strings.xinfaReplayFailed();
        }
    }
}
