package com.ti.tasktimer;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 铁律的看门测试：源码里每一个偏好存储、同步存储里写的每一个键，都必须在
 * {@link SettingsCatalog} 里说清楚——跟账号走，还是为什么只留本机。
 * 新加设置漏登记，这里会报出来。
 */
public class SettingsCatalogTest {

    private static final Pattern STORE = Pattern.compile("getSharedPreferences\\(\\s*([\\w.]+|\"[^\"]+\")");
    private static final Pattern PUT = Pattern.compile(
            "\\.put(?:Boolean|Int|Long|Float|String|StringSet)\\(\\s*([A-Z_0-9]+|\"[^\"]*\")\\s*[,+]");

    private static List<File> sources() {
        File dir = new File("src/main/java/com/ti/tasktimer");
        if (!dir.isDirectory()) dir = new File("app/src/main/java/com/ti/tasktimer");
        List<File> out = new ArrayList<>();
        collect(dir, out);
        assertTrue("找不到源码：" + dir.getAbsolutePath(), out.size() > 100);
        return out;
    }

    private static void collect(File dir, List<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) collect(f, out);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }

    /** 字面量直接取；常量名到本文件（或 类名.常量 的那个文件）里找；找不到回 null。 */
    private static String resolve(String token, String source, List<File> all) throws Exception {
        if (token.startsWith("\"")) return token.substring(1, token.length() - 1);
        String name = token;
        int dot = token.lastIndexOf('.');
        if (dot > 0) {
            name = token.substring(dot + 1);
            String cls = token.substring(0, dot) + ".java";
            for (File f : all) if (f.getName().equals(cls)) source = read(f);
        }
        Matcher m = Pattern.compile("\\b" + name + "\\s*=\\s*\"([^\"]*)\"").matcher(source);
        return m.find() ? m.group(1) : null;
    }

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static Set<String> syncedStores() {
        Set<String> out = new HashSet<>();
        for (Object[] p : SettingsCatalog.PREFS) out.add((String) p[0]);
        return out;
    }

    @Test public void everyStoreIsClassified() throws Exception {
        Set<String> classified = syncedStores();
        for (String[] s : SettingsCatalog.LOCAL_STORES) classified.add(s[0]);
        classified.addAll(Arrays.asList(SettingsCatalog.SYNCED_ELSEWHERE));
        List<String> missing = new ArrayList<>();
        List<File> all = sources();
        for (File f : all) {
            String src = read(f);
            Matcher m = STORE.matcher(src);
            while (m.find()) {
                String store = resolve(m.group(1), src, all);
                // 监听器那处拿变量遍历清单里的存储，不是新存储
                if (store == null && f.getName().equals("SettingsSync.java")) continue;
                if (store == null || !classified.contains(store)) {
                    missing.add(f.getName() + ": " + (store == null ? m.group(1) : store));
                }
            }
        }
        assertEquals("新的偏好存储要在 SettingsCatalog 里登记", new ArrayList<String>(), missing);
    }

    @Test public void everyKeyInSyncedStoresIsClassified() throws Exception {
        Set<String> synced = syncedStores();
        List<String> missing = new ArrayList<>();
        List<File> all = sources();
        for (File f : all) {
            String src = read(f);
            Set<String> stores = new HashSet<>();
            Matcher m = STORE.matcher(src);
            while (m.find()) stores.add(resolve(m.group(1), src, all));
            // 一个文件里混着纯本机存储时分不清键写进了哪个，只查全是同步存储的文件
            if (stores.isEmpty() || !synced.containsAll(stores)) continue;
            Matcher k = PUT.matcher(src);
            while (k.find()) {
                String key = resolve(k.group(1), src, all);
                if (key == null) continue;
                boolean ok = false;
                for (String s : stores) ok |= SettingsCatalog.isSynced(s, key) || SettingsCatalog.isLocalKey(s, key);
                // has_local 是各设置「本机定过」的内部标记
                if (!ok && !key.equals("has_local")) missing.add(f.getName() + ": " + stores + "/" + key);
            }
        }
        assertEquals("新的设置键要在 SettingsCatalog 里登记", new ArrayList<String>(), missing);
    }

    @Test public void knownIds() {
        assertTrue(SettingsSync.known("morning"));
        assertTrue(SettingsSync.known("ui_prefs/theme"));
        assertTrue(SettingsSync.known("app_class/m_com.example"));
        assertTrue(!SettingsSync.known("app_class/a_com.example"));
        assertTrue(!SettingsSync.known("xinfa_prefs/on_bedtime"));
    }

    @Test public void bedtimeWordingWaitsForTheLockToEnd() {
        assertTrue(SettingsSync.heldWhileSleeping("xinfa_prefs/lock_bedtime"));
        assertTrue(!SettingsSync.heldWhileSleeping("xinfa_prefs/lock_distract"));
    }
}
