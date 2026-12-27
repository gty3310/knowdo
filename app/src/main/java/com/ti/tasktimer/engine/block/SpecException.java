package com.ti.tasktimer.engine.block;

/** 心法 JSON 的结构坏了（不是 JSON、triggers / steps 不是数组、步骤不是对象）。 */
public final class SpecException extends Exception {
    public SpecException(String msg) {
        super(msg);
    }
}
