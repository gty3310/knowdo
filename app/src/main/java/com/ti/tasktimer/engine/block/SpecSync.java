package com.ti.tasktimer.engine.block;

/**
 * 心法云端同步怎么合（4g，XINFA-BLOCKS 11.17）。纯 Java，方便单测；网络和存库在 XinfaCloudSync。
 *
 * 两个时刻分开管：edited_at 是用户在手机上按保存的那一刻，管两边都改了谁赢；updated_at 是服务器每次
 * 写入时的 now()，管增量拉取、写之前查有没有被别人改过。
 */
public final class SpecSync {

    private SpecSync() {}

    /** 本机这一条。 */
    public static final class Local {
        public String json = "";
        public int rev;
        /** 用户按保存的时刻（毫秒）；软件自己种的为 0。 */
        public long editedAt;
        public boolean deleted;
        /** 本机这一版已经和云端对上了（没再改过）。 */
        public boolean synced;
        /** 软件自己种的内置心法，用户还没改过：不推，云端有就听云端的。 */
        public boolean seeded;
    }

    /** 云端这一条。 */
    public static final class Remote {
        public String json = "";
        public int rev;
        public long editedAt;
        /** 有墓碑：云端删了，这是删的时刻（edited_at 口径）。0＝没删。 */
        public long deletedAt;
    }

    public enum Action {
        /** 什么都不用做。 */
        NONE,
        /** 本机换成云端这版（本机没改过，或者冲突里云端赢了）。 */
        TAKE,
        /** 本机删掉（云端有更新的墓碑）。 */
        DELETE_LOCAL,
        /** 本机这版留着、推上去（冲突里本机赢了，或者本机在墓碑之后又恢复过）。 */
        PUSH_LOCAL,
        /** 这条正锁着：云端来的先存着，解开后再换上（不然在另一台设备上改松就绕过去了）。 */
        DEFER,
        /** 云端这版校验不过（不认识的积木、要更新软件等）：不换上、不跑、也不回写。 */
        SKIP
    }

    /** 合的结果；conflict＝两边都改过（输的那版进历史，卡片上说「另一台设备也改过，可以退回」）。 */
    public static final class Decision {
        public final Action action;
        public final boolean conflict;

        Decision(Action action, boolean conflict) {
            this.action = action;
            this.conflict = conflict;
        }

        @Override public String toString() {
            return action + (conflict ? "+conflict" : "");
        }
    }

    private static Decision d(Action a) {
        return new Decision(a, false);
    }

    /**
     * 云端拉来一条，跟本机比。local＝null 表示本机没有这条。
     * remoteValid＝云端这版过得了本机的校验；lockedNow＝本机这条现在锁着。
     */
    public static Decision decide(Local local, Remote remote, boolean remoteValid, boolean lockedNow) {
        boolean tomb = remote.deletedAt > 0;
        // 本机这条有没有自己的改动（种子不算改动：软件种的默认版不该盖掉云端改好的）
        boolean localChanged = local != null && !local.synced && !local.seeded;
        if (tomb) {
            if (local == null || local.deleted) return d(Action.NONE);
            if (!localChanged) return lockedNow ? d(Action.DEFER) : d(Action.DELETE_LOCAL);
            // 本机也改过：墓碑更新就删；本机是墓碑之后又恢复、改过的，按新的来、推上去
            if (remote.deletedAt > local.editedAt) {
                return lockedNow ? new Decision(Action.DEFER, true) : new Decision(Action.DELETE_LOCAL, true);
            }
            return new Decision(Action.PUSH_LOCAL, true);
        }
        if (!remoteValid) return d(Action.SKIP);
        if (local == null) return d(Action.TAKE);
        if (sameContent(local, remote)) return d(Action.NONE);
        if (!localChanged) {
            if (local.deleted && local.synced) {
                // 本机删了、删也推上去了，云端又来了一版：只有云端比删的时刻新才活回来
                return remote.editedAt > local.editedAt ? d(Action.TAKE) : d(Action.NONE);
            }
            return lockedNow ? d(Action.DEFER) : d(Action.TAKE);
        }
        // 两边都改过：新的胜出；一样新比 rev；再一样比 JSON 文本（两台设备算出来的结果相同）
        boolean remoteWins = remoteWins(local, remote);
        if (remoteWins) return lockedNow ? new Decision(Action.DEFER, true) : new Decision(Action.TAKE, true);
        return new Decision(Action.PUSH_LOCAL, true);
    }

    /** 两边都改过时云端赢不赢。 */
    public static boolean remoteWins(Local local, Remote remote) {
        if (remote.editedAt != local.editedAt) return remote.editedAt > local.editedAt;
        if (remote.rev != local.rev) return remote.rev > local.rev;
        return remote.json.compareTo(local.json) > 0;
    }

    private static boolean sameContent(Local l, Remote r) {
        return !l.deleted && l.json.equals(r.json);
    }

    /**
     * 本机这条要不要推。没改过的、软件自己种的不推；隐藏的影子心法（分神提醒并排对比）、
     * 要更新软件才认得的不推（11.17）。
     */
    public static boolean shouldPush(Local local, boolean hidden, boolean needsUpdate) {
        if (local == null || local.synced || local.seeded) return false;
        return !hidden && !needsUpdate;
    }

    /** 增量拉取往回多取这么久：手机和服务器的钟对不齐时不漏，重复拉到的自然合并掉。 */
    public static final long PULL_OVERLAP_MS = 5 * 60_000L;
    /** 有条件的写落空（别人先改了）：拉下来合并再推，最多这么多次。 */
    public static final int MAX_PUSH_TRIES = 3;
    /** 云端 json 一条最大多少字节（表上也有同样的限制）。 */
    public static final int MAX_JSON_BYTES = 64 * 1024;

    /** 这一轮从哪个时刻开始拉（毫秒）：上次见过的最大 updated_at 往回 5 分钟；没有就从头。 */
    public static long pullFrom(long cursorMs) {
        return cursorMs <= 0 ? 0 : Math.max(0, cursorMs - PULL_OVERLAP_MS);
    }
}
