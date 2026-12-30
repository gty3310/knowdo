package com.ti.tasktimer.engine.block;

import com.ti.tasktimer.engine.block.blocks.AiBlocks;
import com.ti.tasktimer.engine.block.blocks.AppBlocks;
import com.ti.tasktimer.engine.block.blocks.CondBlocks;
import com.ti.tasktimer.engine.block.blocks.DataBlocks;
import com.ti.tasktimer.engine.block.blocks.FlowBlocks;
import com.ti.tasktimer.engine.block.blocks.NetBlocks;
import com.ti.tasktimer.engine.block.blocks.PhoneBlocks;
import com.ti.tasktimer.engine.block.blocks.TaskBlocks;
import com.ti.tasktimer.engine.block.blocks.TriggerBlocks;
import com.ti.tasktimer.engine.block.blocks.UiBlocks;
import com.ti.tasktimer.engine.block.blocks.WriteBlocks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 积木登记表（设计第 1 节）。登记时检查 id 不重复，重复直接抛错，免得两块积木抢同一个 id。
 * standard() 是软件自带的全部积木；单测可以 new 一个空表自己登记假积木。纯 Java。
 */
public final class BlockRegistry {

    /**
     * 任何锁定、盖住的最长时限（设计 6.1）：12 小时（Ti 2026-12-27 定）。
     * 管住软件类积木的时长旋钮上限都取这个值。
     */
    public static final int MAX_LOCK_MIN = 12 * 60;

    /**
     * 连续锁满 MAX_LOCK_MIN 之后，多久之内不许再锁（4f 用，11.16）。设计默认 60 分钟，Ti 还没确认（2026-12-28），
     * 要改只改这一处。
     */
    public static final int RELOCK_PAUSE_MIN = 60;

    /** 用户自建的心法最多几条（4b 用，11.14）。设计默认 30，Ti 还没确认（2026-12-28），要改只改这一处。 */
    public static final int MAX_USER_SPECS = 30;

    private static volatile BlockRegistry standard;

    private final Map<String, BlockDef> defs = new LinkedHashMap<>();

    public BlockRegistry add(BlockDef d) {
        if (defs.containsKey(d.id)) throw new IllegalStateException("duplicate block id: " + d.id);
        defs.put(d.id, d);
        return this;
    }

    public BlockDef get(String id) {
        return id == null ? null : defs.get(id);
    }

    public List<BlockDef> all() {
        return new ArrayList<>(defs.values());
    }

    public int size() {
        return defs.size();
    }

    /** 软件自带的全部积木（第 1 步只有定义，执行代码第 2 步加）。 */
    public static BlockRegistry standard() {
        BlockRegistry r = standard;
        if (r == null) {
            synchronized (BlockRegistry.class) {
                r = standard;
                if (r == null) {
                    r = new BlockRegistry();
                    TriggerBlocks.register(r);
                    CondBlocks.register(r);
                    DataBlocks.register(r);
                    FlowBlocks.register(r);
                    WriteBlocks.register(r);
                    UiBlocks.register(r);
                    PhoneBlocks.register(r);
                    AppBlocks.register(r);
                    TaskBlocks.register(r);
                    AiBlocks.register(r);
                    NetBlocks.register(r);
                    standard = r;
                }
            }
        }
        return r;
    }
}
