package com.ti.tasktimer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppSearchTest {
    @Test
    public void emptyQueryShowsEverything() {
        assertTrue(AppSearch.matches("微信", "com.tencent.mm", ""));
        assertTrue(AppSearch.matches("微信", "com.tencent.mm", "   "));
        assertTrue(AppSearch.matches("微信", "com.tencent.mm", null));
    }

    @Test
    public void matchesNameOrPackageIgnoringCase() {
        assertTrue(AppSearch.matches("Claude", "com.anthropic.claude", "cla"));
        assertTrue(AppSearch.matches("豆包输入法", "com.bytedance.android.doubaoime", "输入法"));
        assertTrue(AppSearch.matches("ChatGPT", "com.openai.chatgpt", "OpenAI"));
        assertTrue(AppSearch.matches("Gboard", "com.google.android.inputmethod.latin", " InputMethod "));
        assertFalse(AppSearch.matches("微信", "com.tencent.mm", "抖音"));
    }
}
