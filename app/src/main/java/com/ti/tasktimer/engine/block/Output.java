package com.ti.tasktimer.engine.block;

/**
 * 积木的一个产出值（设计第 2 节 outputs），供后面的「如果」和文字变量用，写法是「步骤id.名字」。
 * 纯 Java。
 */
public final class Output {

    public enum Type { BOOL, NUMBER, TEXT, TIME }

    public final String name;
    public final Type type;
    public final String zh;
    public final String en;

    public Output(String name, Type type, String zh, String en) {
        this.name = name;
        this.type = type;
        this.zh = zh;
        this.en = en;
    }

    public static Output bool(String name, String zh, String en) {
        return new Output(name, Type.BOOL, zh, en);
    }

    public static Output number(String name, String zh, String en) {
        return new Output(name, Type.NUMBER, zh, en);
    }

    public static Output text(String name, String zh, String en) {
        return new Output(name, Type.TEXT, zh, en);
    }

    public static Output time(String name, String zh, String en) {
        return new Output(name, Type.TIME, zh, en);
    }
}
