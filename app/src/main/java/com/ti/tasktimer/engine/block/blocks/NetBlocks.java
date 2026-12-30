package com.ti.tasktimer.engine.block.blocks;

import com.ti.tasktimer.engine.block.BlockDef;
import com.ti.tasktimer.engine.block.BlockRegistry;
import com.ti.tasktimer.engine.block.Output;
import com.ti.tasktimer.engine.block.Param;

/**
 * 上网类积木（附录「上网」，B7）：都走云端函数 web-lookup，手机不直接访问网页。
 * 查什么是写死在旋钮里的字，不能引用日记、任务这些产出（6.4）；查回来的算外来内容（6.3）。
 */
public final class NetBlocks {

    private NetBlocks() {}

    public static void register(BlockRegistry r) {
        add(r, "net.search", "上网查资料", "Search the web", "上网查「{q}」", "Search the web for \"{q}\"",
                Param.text("q", "问什么", "What to search", "今天有什么要紧的新闻", 1, 100));
        add(r, "net.page", "读一个网页", "Read a web page", "读网页 {url}", "Read the page {url}",
                Param.text("url", "网址", "URL", "https://example.com", 8, 200));
        add(r, "net.weather", "查天气", "Check the weather", "查{city}的天气", "Check the weather in {city}",
                Param.text("city", "城市", "City", "北京", 1, 30));
    }

    private static void add(BlockRegistry r, String id, String zh, String en, String sayZh, String sayEn, Param p) {
        r.add(BlockDef.waiting(id, BlockDef.Category.NET)
                .name(zh, en)
                .say(sayZh, sayEn)
                .param(p)
                .output(Output.bool("has", "查到了", "got a result"))
                .output(Output.text("text", "查到的内容", "result"))
                .untrusted()
                .offline(BlockDef.Offline.FAIL)
                .since(186).stage("B7").build());
    }
}
