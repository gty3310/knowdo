package com.ti.tasktimer.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * 仲裁层：所有心法意图的唯一出口（设计 3.4）。持有「在显的一张＋排队的若干」，
 * 每个意图的结局都交给 Recorder 记账。界面由 Surface 实现（第 2 步才接真界面）。
 *
 * 纯 Java、非线程安全：只在 Heartbeat 的单线程上调用。时间与局面由外部注入，可单测。
 */
public final class Arbiter {

    /** 真正出卡/收卡的一方。 */
    public interface Surface {
        void show(XIntent x);
        void hide(XIntent x);
        /** 把 extra 合并进在显的 showing（例如追加一条理由）。 */
        void merge(XIntent showing, XIntent extra);
    }

    /** 记账（落到共享账本）。 */
    public interface Recorder {
        void record(XIntent x, ArbiterPolicy.Decision d);
    }

    /** 外部局面：时间、是否通话中、情境（如睡觉时段）。 */
    public interface World {
        long now();
        boolean inCall();
        String situation();
    }

    private static final long HOUR_MS = 60 * 60 * 1000L;
    /** 队列里过期作废时的结局。 */
    private static final ArbiterPolicy.Decision EXPIRED_IN_QUEUE =
            new ArbiterPolicy.Decision(ArbiterPolicy.Verdict.DROP, "expired_in_queue");
    /** 在显的卡被同 id 再次提交。 */
    private static final ArbiterPolicy.Decision REFRESHED =
            new ArbiterPolicy.Decision(ArbiterPolicy.Verdict.MERGE, "same_id_refresh");

    private final Surface surface;
    private final Recorder recorder;
    private final World world;
    private final int budgetPerHour;

    private XIntent showing;
    private final List<XIntent> queue = new ArrayList<>();
    private final Deque<Long> interrupts = new ArrayDeque<>();

    public Arbiter(Surface surface, Recorder recorder, World world, int budgetPerHour) {
        this.surface = surface;
        this.recorder = recorder;
        this.world = world;
        this.budgetPerHour = budgetPerHour;
    }

    public XIntent showing() { return showing; }

    public int queued() { return queue.size(); }

    /** 提交一个意图，返回它的结局。同 id 的旧意图（排队中）被替换。 */
    public ArbiterPolicy.Decision submit(XIntent x) {
        removeQueued(x.id);
        if (showing != null && showing.id.equals(x.id)) {
            // 同一张卡再次提交＝刷新内容，不重复出卡、不记账、不计打扰
            XIntent old = showing;
            showing = x;
            surface.merge(old, x);
            return REFRESHED;
        }
        long now = world.now();
        ArbiterPolicy.Decision d = ArbiterPolicy.decide(situation(now), x);
        apply(x, d, now);
        return d;
    }

    /** 用户处理完 / 意图失效：收回在显的或摘掉排队的，随后递补。 */
    public void dismiss(String intentId) {
        if (showing != null && showing.id.equals(intentId)) {
            XIntent old = showing;
            showing = null;
            surface.hide(old);
            promote();
        } else {
            removeQueued(intentId);
        }
    }

    /** 心跳每拍调：挂断后、预算恢复后把排队的递补出来。 */
    public void tick() {
        if (showing == null) promote();
    }

    private void promote() {
        long now = world.now();
        while (showing == null && !queue.isEmpty()) {
            dropExpired(now);
            XIntent next = ArbiterPolicy.pickNext(queue, now);
            if (next == null) return;
            ArbiterPolicy.Decision d = ArbiterPolicy.decide(situation(now), next);
            if (d.verdict == ArbiterPolicy.Verdict.QUEUE) return; // 比如还在通话中：留在队里
            queue.remove(next);
            apply(next, d, now);
        }
    }

    private void apply(XIntent x, ArbiterPolicy.Decision d, long now) {
        recorder.record(x, d);
        switch (d.verdict) {
            case SHOW:
                showing = x;
                countInterrupt(x, now);
                surface.show(x);
                break;
            case PREEMPT:
                XIntent old = showing;
                surface.hide(old);
                queue.add(old);
                showing = x;
                countInterrupt(x, now);
                surface.show(x);
                break;
            case QUEUE:
                queue.add(x);
                break;
            case MERGE:
                surface.merge(showing, x);
                break;
            case SUPPRESS:
            case DROP:
            default:
                break;
        }
    }

    private ArbiterPolicy.Situation situation(long now) {
        while (!interrupts.isEmpty() && now - interrupts.peekFirst() > HOUR_MS) interrupts.pollFirst();
        return new ArbiterPolicy.Situation(showing, world.inCall(), world.situation(),
                interrupts.size(), budgetPerHour, now);
    }

    private void countInterrupt(XIntent x, long now) {
        if (!x.isHard()) interrupts.addLast(now);
    }

    private void dropExpired(long now) {
        Iterator<XIntent> it = queue.iterator();
        while (it.hasNext()) {
            XIntent q = it.next();
            if (q.expired(now)) {
                it.remove();
                recorder.record(q, EXPIRED_IN_QUEUE);
            }
        }
    }

    private void removeQueued(String id) {
        Iterator<XIntent> it = queue.iterator();
        while (it.hasNext()) if (it.next().id.equals(id)) it.remove();
    }
}
