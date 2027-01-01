package com.ti.tasktimer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Random;

/**
 * 强制模式怎么解锁（用户 2027-01-01 定）：四选一——走或跑够步数（默认 250 步）、打够随机字符、
 * 等几分钟、不能解锁；几个数字都能改（长按那一项）。前三种过关后说用几分钟，到点自动锁回，
 * 直到任务时间走完；不能解锁只有时间到了才开（最长 12 小时，开锁前确认一次）。选法跟账号走，
 * 上锁那一刻记进那把锁里，锁着时改不动。电话、短信、闹钟、紧急呼叫一直能用，不用走这里。
 */
final class ForceExit {
    static final String WALK = "walk";
    static final String TYPE = "type";
    static final String WAIT = "wait";
    static final String NONE = "none";

    /** 等够了以后这么久内要说几分钟，过期重新等（免得早早排好队随时走）。 */
    static final long WAIT_VALID_MS = 5 * 60_000L;

    private static final String PREF = "screenguard";
    private static final String KEY_METHOD = "force_exit";
    private static final String KEY_STEPS = "force_steps";
    private static final String KEY_CHARS = "force_chars";
    private static final String KEY_WAIT = "force_wait_min";
    /** 不容易看错的字符（去掉 0 o 1 l i）。 */
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

    private ForceExit() {}

    // ---------------- 纯函数（可单测） ----------------

    static String norm(String method) {
        return TYPE.equals(method) || WAIT.equals(method) || NONE.equals(method) ? method : WALK;
    }

    /** 各退法的数落到合理范围；没填过（≤0）给默认。不能解锁没有数。 */
    static int clamp(String method, int n) {
        if (TYPE.equals(method)) return n <= 0 ? 30 : Math.max(5, Math.min(500, n));
        if (WAIT.equals(method)) return n <= 0 ? 5 : Math.max(1, Math.min(120, n));
        if (WALK.equals(method)) return n <= 0 ? 250 : Math.max(20, Math.min(20000, n));
        return 0;
    }

    static String random(int n, Random r) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(ALPHABET.charAt(r.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    /** 空格换行和大小写不计。 */
    static boolean matches(String typed, String target) {
        return typed != null && typed.replaceAll("\\s", "").equalsIgnoreCase(target.replaceAll("\\s", ""));
    }

    /**
     * 数步子只认走或跑的节奏：两步相隔 0.25–1.5 秒，连着够 10 步才开始算（前面那 10 步一起补上）。
     * 拿在手里乱晃多半凑不出这样的一串。
     */
    static final class Walk {
        private static final long MIN_GAP = 250, MAX_GAP = 1500;
        private static final int STREAK = 10;
        private long last = -1;
        private int streak;
        int counted;

        Walk(int already) {
            counted = already;
        }

        void step(long atMs) {
            long gap = last < 0 ? -1 : atMs - last;
            last = atMs;
            streak = gap >= MIN_GAP && gap <= MAX_GAP ? streak + 1 : 1;
            if (streak == STREAK) counted += STREAK;
            else if (streak > STREAK) counted++;
        }
    }

    // ---------------- 读写 ----------------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static String method(Context c) {
        return norm(prefs(c).getString(KEY_METHOD, WALK));
    }

    private static String key(String method) {
        return TYPE.equals(method) ? KEY_CHARS : WAIT.equals(method) ? KEY_WAIT
                : WALK.equals(method) ? KEY_STEPS : null;
    }

    /** 这个退法带的数：走路＝步数，打字＝几个字符，等待＝几分钟。 */
    static int param(Context c, String method) {
        String k = key(method);
        return k == null ? 0 : clamp(method, prefs(c).getInt(k, 0));
    }

    /** 改选法（param≤0＝数不动）；锁定中不改，回 false。 */
    static boolean set(Context c, String method, int param) {
        if (GuardWhitelist.locked(c)) return false;
        SharedPreferences.Editor e = prefs(c).edit().putString(KEY_METHOD, norm(method));
        if (key(method) != null && param > 0) e.putInt(key(method), clamp(method, param));
        e.apply();
        return true;
    }

    static String label(Context c) {
        String m = method(c);
        return Strings.forceExitName(m, param(c, m));
    }
}
