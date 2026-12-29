package com.ti.tasktimer;

import android.app.Activity;
import android.widget.Toast;

import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.SpecDiff;
import com.ti.tasktimer.engine.block.SpecException;
import com.ti.tasktimer.engine.block.SpecReadback;
import com.ti.tasktimer.engine.block.SpecValidator;
import com.ti.tasktimer.engine.block.XinfaSpec;

/**
 * 界面上所有「改一条积木心法」都走这里（XINFA-BLOCKS 11.14、11.15）：编辑器保存、列表开关、列表上的数字、删除。
 *
 * 点下去先判一次：锁着就说明白、不动；要过门就先写理由（XinfaGate）。真写库时 XinfaBlocks 再判一次，
 * 写理由的工夫跨过了到点也拦得住。没存成一定告诉用户为什么，不悄悄失败。
 */
final class XinfaSaver {

    /** err＝null 存好了；否则是 XinfaBlocks.ERR_* 开头的原因。过门时用户退出或没过，不回调，页面停在原处。 */
    interface Done { void on(String err); }

    private interface Commit { String run(boolean gatePassed); }

    private XinfaSaver() {}

    /** 存一条；没填好、版本对不上由调用方处理（编辑器要出对话框），其余原因这里提示。 */
    static void save(Activity a, String id, String json, String why, int baseRev, Done done) {
        go(a, id, json, gate -> XinfaBlocks.saveSpec(a, id, json, why, gate, baseRev), done);
    }

    /** 开关、转只记录。 */
    static void setMode(Activity a, String id, String mode, String why, Done done) {
        XinfaSpec s = XinfaBlocks.spec(a, id);
        String next = null;
        try {
            if (s != null) next = s.with("mode", mode);
        } catch (SpecException e) {
            next = null;
        }
        if (next == null) {
            finish(a, "not_found", done);
            return;
        }
        go(a, id, next, gate -> XinfaBlocks.setMode(a, id, mode, why, gate), done);
    }

    static void delete(Activity a, String id, Done done) {
        go(a, id, null, gate -> XinfaBlocks.deleteSpec(a, id, gate), done);
    }

    private static void go(Activity a, String id, String next, Commit commit, Done done) {
        SpecDiff.Verdict v = XinfaBlocks.verdict(a, id, next);
        if (v == SpecDiff.Verdict.GATE && (next == null || valid(next))) {
            XinfaGate.ask(a, id, Strings.xinfaGateTitle(), gateAction(a, id, next),
                    Strings.xinfaGateHint(), Strings.xinfaBedNumbersGateCancel(),
                    (reason, how) -> finish(a, commit.run(true), done));
            return;
        }
        // 没填好的先不问理由：反正存不了，写库那一步会回 ERR_INVALID
        finish(a, commit.run(false), done);
    }

    private static boolean valid(String json) {
        try {
            return XinfaBlocks.check(XinfaSpec.parse(json)).ok();
        } catch (SpecException e) {
            return false;
        }
    }

    /** 给 AI 看的「要做的事」：两版回读拼成「原来……改成……」（11.15）。 */
    private static String gateAction(Activity a, String id, String next) {
        SpecReadback rb = new SpecReadback(BlockRegistry.standard(), false);
        String from = "";
        String to = "";
        try {
            String live = com.ti.tasktimer.engine.Engine.get(a).blockStore().liveSpec(id);
            if (live != null) from = rb.text(XinfaSpec.parse(live));
            if (next != null) to = rb.text(XinfaSpec.parse(next));
        } catch (SpecException e) {
            android.util.Log.w("XinfaSaver", "readback failed", e);
        }
        return Strings.xinfaGateAction(from, to);
    }

    private static void finish(Activity a, String err, Done done) {
        if (err != null && !err.startsWith(XinfaBlocks.ERR_INVALID) && !err.equals(XinfaBlocks.ERR_CONFLICT)) {
            Toast.makeText(a, Strings.xinfaSaveError(err, BlockRegistry.MAX_USER_SPECS), Toast.LENGTH_LONG).show();
        }
        if (done != null) done.on(err);
    }

    /** 没填好的第一处，说成大白话；整条要更新软件才认识时只说这一句。 */
    static String firstIssue(XinfaSpec s) {
        SpecValidator.Result r = XinfaBlocks.check(s);
        if (r.ok()) return "";
        if (r.needsUpdate()) return Strings.xinfaNeedsUpdate();
        return issue(r.issues.get(0));
    }

    static String issue(SpecValidator.Issue i) {
        return Strings.xinfaIssue(i.code.name(), i.detail);
    }
}
