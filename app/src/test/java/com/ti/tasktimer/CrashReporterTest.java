package com.ti.tasktimer;

import static org.junit.Assert.*;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CrashReporterTest {

    private static final class FakeBackend implements CrashReporter.Backend {
        Boolean enabled;
        final List<String> logs = new ArrayList<>();
        final Map<String, String> stringKeys = new HashMap<>();
        final Map<String, Boolean> boolKeys = new HashMap<>();
        final List<Throwable> exceptions = new ArrayList<>();
        boolean throwOnCall;

        @Override public void setEnabled(boolean enabled) {
            if (throwOnCall) throw new RuntimeException("boom");
            this.enabled = enabled;
        }

        @Override public void log(String message) {
            if (throwOnCall) throw new RuntimeException("boom");
            logs.add(message);
        }

        @Override public void setCustomKey(String key, String value) {
            if (throwOnCall) throw new RuntimeException("boom");
            stringKeys.put(key, value);
        }

        @Override public void setCustomKey(String key, boolean value) {
            if (throwOnCall) throw new RuntimeException("boom");
            boolKeys.put(key, value);
        }

        @Override public void recordException(Throwable t) {
            if (throwOnCall) throw new RuntimeException("boom");
            exceptions.add(t);
        }
    }

    private FakeBackend fake;

    @Before public void setUp() {
        CrashReporter.resetForTest();
        fake = new FakeBackend();
    }

    @After public void tearDown() {
        CrashReporter.resetForTest();
    }

    @Test public void noBackendIsSafeNoOp() {
        assertFalse(CrashReporter.isReady());
        CrashReporter.crumb("app_start");
        CrashReporter.setPage("MainActivity");
        CrashReporter.setDiagMode(true);
        CrashReporter.recordReported(null, "同步", 500, "timeout");
        CrashReporter.recordException(null, "guard_frame", new IllegalStateException("x"));
    }

    @Test public void crumbSanitizesAndMinimizesPrivacyData() {
        CrashReporter.setBackendForTest(fake);
        assertTrue(CrashReporter.isReady());
        CrashReporter.crumb("user\nemail test@example.com phone 13800138000");
        assertEquals(1, fake.logs.size());
        String logged = fake.logs.get(0);
        assertFalse(logged.contains("\n"));
        assertFalse(logged.contains("test@example.com"));
        assertFalse(logged.contains("13800138000"));
        assertTrue(logged.contains("[邮箱]"));
        assertTrue(logged.contains("[手机号]"));
    }

    @Test public void crumbTruncatesLongStrings() {
        CrashReporter.setBackendForTest(fake);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 400; i++) sb.append('a');
        CrashReporter.crumb(sb.toString());
        assertEquals(1, fake.logs.size());
        assertTrue(fake.logs.get(0).length() <= CrashReporter.MAX_CRUMB_CHARS);
    }

    @Test public void recordReportedFormatsMessageAndStripsInternalFrames() {
        CrashReporter.setBackendForTest(fake);
        CrashReporter.recordReported(null, "同步", 503, "contact a@b.com failed");
        assertEquals(1, fake.exceptions.size());
        Throwable recorded = fake.exceptions.get(0);
        assertTrue(recorded instanceof CrashReporter.ReportedErrorException);
        String msg = recorded.getMessage();
        assertTrue(msg.startsWith("[同步] HTTP 503 "));
        assertFalse(msg.contains("a@b.com"));
        assertTrue(msg.contains("[邮箱]"));
        StackTraceElement[] st = recorded.getStackTrace();
        assertTrue(st.length > 0);
        assertEquals(CrashReporterTest.class.getName(), st[0].getClassName());
    }

    @Test public void recordExceptionPreservesOriginalThrowable() {
        CrashReporter.setBackendForTest(fake);
        IllegalStateException orig = new IllegalStateException("guard oops");
        CrashReporter.recordException(null, "guard_frame", orig);
        assertEquals(1, fake.logs.size());
        assertEquals("nonfatal:guard_frame", fake.logs.get(0));
        assertEquals(1, fake.exceptions.size());
        assertSame(orig, fake.exceptions.get(0));
    }

    @Test public void setPageAndDiagModeUpdateCustomKeys() {
        CrashReporter.setBackendForTest(fake);
        CrashReporter.setPage("SettingsActivity");
        CrashReporter.setDiagMode(true);
        assertEquals("SettingsActivity", fake.stringKeys.get("current_page"));
        assertEquals(Boolean.TRUE, fake.boolKeys.get("diag_mode"));
    }

    @Test public void backendFailuresNeverThrowOutward() {
        fake.throwOnCall = true;
        CrashReporter.setBackendForTest(fake);
        CrashReporter.crumb("x");
        CrashReporter.setPage("MainActivity");
        CrashReporter.setDiagMode(false);
        CrashReporter.recordReported(null, "sync", 0, "err");
        CrashReporter.recordException(null, "guard", new RuntimeException("boom"));
    }

    @Test public void triggerTestCrashLogsCrumbAndThrows() {
        CrashReporter.setBackendForTest(fake);
        try {
            CrashReporter.triggerTestCrash();
            fail("Expected RuntimeException");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage().contains("Crashlytics test crash"));
            assertEquals(1, fake.logs.size());
            assertEquals("manual_test_crash", fake.logs.get(0));
        }
    }
}
