package com.ti.tasktimer.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 心法想对用户做的一件事（意图）。心法层只产出意图、不碰界面；仲裁层决定它的结局。
 * 命名避开 android.content.Intent。纯 Java，可单测。
 */
public final class XIntent {

    public enum Kind { REMIND, ASK, BLOCK, REFUSE_BUTTON, NOTE, LOG }

    public enum Level { LIGHT, MID, HEAVY }

    /** 优先级档位：安全 ＞ 硬规矩 ＞ 提醒 ＞ 鼓励（设计 3.4）。数值越大越优先。 */
    public static final int PRI_SAFETY = 100;
    public static final int PRI_HARD_RULE = 80;
    public static final int PRI_REMIND = 50;
    public static final int PRI_ENCOURAGE = 20;

    public final String id;
    public final String xinfaId;
    public final Kind kind;
    public final Level level;
    public final int priority;
    public final String text;
    public final List<String> options;
    public final boolean requireReason;
    public final long createdAt;
    public final long expiresAt;   // 0 ＝ 不过期
    public final String mergeKey;  // 相同 mergeKey 的意图可合并成一张卡；null ＝ 不合并
    public final String reason;    // 心法出手的理由（记账用）

    private XIntent(Builder b) {
        this.id = b.id;
        this.xinfaId = b.xinfaId;
        this.kind = b.kind;
        this.level = b.level;
        this.priority = b.priority;
        this.text = b.text;
        this.options = Collections.unmodifiableList(new ArrayList<>(b.options));
        this.requireReason = b.requireReason;
        this.createdAt = b.createdAt;
        this.expiresAt = b.expiresAt;
        this.mergeKey = b.mergeKey;
        this.reason = b.reason;
    }

    public boolean expired(long now) {
        return expiresAt > 0 && now > expiresAt;
    }

    /** 硬规矩及以上不计入打扰预算、不被情境压制（安全底线另算）。 */
    public boolean isHard() {
        return priority >= PRI_HARD_RULE;
    }

    public static Builder builder(String id, String xinfaId, long createdAt) {
        return new Builder(id, xinfaId, createdAt);
    }

    public static final class Builder {
        private final String id;
        private final String xinfaId;
        private final long createdAt;
        private Kind kind = Kind.REMIND;
        private Level level = Level.LIGHT;
        private int priority = PRI_REMIND;
        private String text = "";
        private final List<String> options = new ArrayList<>();
        private boolean requireReason;
        private long expiresAt;
        private String mergeKey;
        private String reason = "";

        private Builder(String id, String xinfaId, long createdAt) {
            if (id == null || id.isEmpty()) throw new IllegalArgumentException("id");
            if (xinfaId == null || xinfaId.isEmpty()) throw new IllegalArgumentException("xinfaId");
            this.id = id;
            this.xinfaId = xinfaId;
            this.createdAt = createdAt;
        }

        public Builder kind(Kind k) { this.kind = k; return this; }
        public Builder level(Level l) { this.level = l; return this; }
        public Builder priority(int p) { this.priority = p; return this; }
        public Builder text(String t) { this.text = t == null ? "" : t; return this; }
        public Builder option(String o) { if (o != null) options.add(o); return this; }
        public Builder requireReason(boolean r) { this.requireReason = r; return this; }
        public Builder expiresAt(long t) { this.expiresAt = t; return this; }
        public Builder mergeKey(String k) { this.mergeKey = k; return this; }
        public Builder reason(String r) { this.reason = r == null ? "" : r; return this; }
        public XIntent build() { return new XIntent(this); }
    }
}
