package com.ti.tasktimer.engine;

import static org.junit.Assert.*;

import org.junit.Test;

public class ForegroundTest {
    @Test public void tracksPkgAndScreenClassIgnoringIme() {
        Foreground f = new Foreground();
        f.setIgnore(p -> p.contains("inputmethod"));
        assertTrue(f.onWindow("com.tencent.mm", "com.tencent.mm.ui.LauncherUI", 10));
        assertEquals("com.tencent.mm", f.pkg());
        assertEquals(10, f.changedAt());
        // 对话框不改「在哪一页」
        f.onWindow("com.tencent.mm", "android.app.Dialog", 20);
        assertEquals("com.tencent.mm.ui.LauncherUI", f.screenClass("com.tencent.mm"));
        assertEquals(10, f.changedAt());
        // 输入法不改前台
        assertFalse(f.onWindow("com.google.android.inputmethod.latin", "x.Activity", 30));
        assertEquals("com.tencent.mm", f.pkg());
        f.onRoot("com.android.chrome", 40);
        assertEquals("com.android.chrome", f.pkg());
        assertEquals(40, f.changedAt());
        assertNull(f.screenClass("com.android.chrome"));
        assertNull(f.screenClass(null));
    }

    @Test public void looksLikeScreen() {
        assertTrue(Foreground.looksLikeScreen("com.tencent.mm.plugin.finder.ui.FinderHomeUI"));
        assertTrue(Foreground.looksLikeScreen("x.MainActivity"));
        assertFalse(Foreground.looksLikeScreen("android.widget.FrameLayout"));
        assertFalse(Foreground.looksLikeScreen(null));
    }

    @Test public void changeListenerFiresOncePerSwitch() {
        Foreground f = new Foreground();
        f.setIgnore(p -> p.contains("inputmethod"));
        final java.util.List<String> seen = new java.util.ArrayList<>();
        f.setOnChange((from, to, now) -> seen.add(from + ">" + to + "@" + now));
        f.onWindow("com.tencent.mm", "com.tencent.mm.ui.LauncherUI", 10);
        f.onWindow("com.tencent.mm", "android.app.Dialog", 20);       // 同一软件：不记
        f.onRoot("com.tencent.mm", 25);                                 // 巡查读到同一软件：不记
        f.onWindow("com.google.android.inputmethod.latin", "x", 30);   // 输入法：不记
        f.onRoot("com.android.chrome", 40);
        f.onWindow("com.tencent.mm", "com.tencent.mm.ui.LauncherUI", 50);
        assertEquals(java.util.Arrays.asList(
                "null>com.tencent.mm@10", "com.tencent.mm>com.android.chrome@40",
                "com.android.chrome>com.tencent.mm@50"), seen);
    }
}
