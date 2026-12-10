package com.ti.tasktimer.engine;

import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * 心跳的时间表：所有心法的定时需求排在这一张表里（设计第 5 节）。
 * 同 key 重排＝覆盖；按时间先后弹出；相同时间按排入先后。纯 Java，非线程安全（由 Heartbeat 单线程使用）。
 */
public final class Timetable {

    public static final class Entry {
        public final String key;
        public final long at;
        public final Runnable task;
        final long seq;
        Entry(String key, long at, Runnable task, long seq) {
            this.key = key; this.at = at; this.task = task; this.seq = seq;
        }
    }

    private final PriorityQueue<Entry> heap = new PriorityQueue<>((a, b) ->
            a.at != b.at ? Long.compare(a.at, b.at) : Long.compare(a.seq, b.seq));
    private final Map<String, Entry> live = new HashMap<>();
    private long seq;

    /** 排一个任务；同 key 已有则覆盖旧的。 */
    public void schedule(String key, long at, Runnable task) {
        if (key == null || task == null) throw new IllegalArgumentException("key/task");
        Entry e = new Entry(key, at, task, seq++);
        live.put(key, e);
        heap.add(e);
    }

    public void cancel(String key) {
        live.remove(key);
    }

    public boolean has(String key) {
        return live.containsKey(key);
    }

    /** 某 key 排定的时间；没有返回 -1。 */
    public long atOf(String key) {
        Entry e = live.get(key);
        return e == null ? -1 : e.at;
    }

    /** 最早一个有效任务的时间；没有返回 -1。 */
    public long nextDue() {
        Entry e = peekLive();
        return e == null ? -1 : e.at;
    }

    /** 弹出一个到点（at ≤ now）的任务；没有返回 null。 */
    public Entry pollDue(long now) {
        Entry e = peekLive();
        if (e == null || e.at > now) return null;
        heap.poll();
        live.remove(e.key);
        return e;
    }

    public int size() {
        return live.size();
    }

    /** 跳过被覆盖或取消的旧条目。 */
    private Entry peekLive() {
        while (!heap.isEmpty()) {
            Entry top = heap.peek();
            if (live.get(top.key) == top) return top;
            heap.poll();
        }
        return null;
    }
}
