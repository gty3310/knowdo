package com.ti.tasktimer.engine.block;

/**
 * 积木上一处用户能改的显示文字（设计第 2 节 texts）：键、默认中英文、字数上限。
 * 心法 JSON 的 "t" 里只存用户改过的键，没改的跟随这里的默认值。纯 Java。
 */
public final class TextSlot {

    public final String key;
    public final String zh;
    public final String en;
    public final int maxLen;

    public TextSlot(String key, String zh, String en, int maxLen) {
        this.key = key;
        this.zh = zh;
        this.en = en;
        this.maxLen = maxLen;
    }

    public String def(boolean en) {
        return en ? this.en : this.zh;
    }
}
