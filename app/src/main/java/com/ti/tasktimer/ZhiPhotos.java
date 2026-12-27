package com.ti.tasktimer;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;

/**
 * 「知」笔记照片门面（issue #25，设计稿 3.1/3.3/3.5）：本地索引、独立照片队列、
 * 补传、元数据拉取合并、懒加载下载、缓存清理。全部静态方法，索引/队列读写在
 * 类锁内；网络与压缩在后台线程；状态变化经 Listener 通知 UI（只重建照片区，
 * 绝不整页重画，见设计稿 3.6.4）。
 *
 * 本地先行：加图先落本地文件＋索引＋入队，立即可见；队列持久化（ops.json），
 * 进程被杀不丢。与知页文字队列 pending_ops 互不阻塞（设计稿 3.5.1）。
 * 照片本体与元数据都不进 SbSync 对账；SyncService 的 30 秒循环只调
 * flushIfPending 补传（队列空时零网络）。
 *
 * 目录（按账号隔离，登出不清——可能有未上云的图，P13 裁决）：
 * files/zhi_photos/<uid>/{index.json, ops.json, full/, thumb/, capture/}
 */
public final class ZhiPhotos {
    private ZhiPhotos() { }

    public static final int MAX_PER_OWNER = 9;
    static final long FULL_CACHE_MAX = 200L * 1024 * 1024;
    static final long THUMB_CACHE_MAX = 30L * 1024 * 1024;
    static final long FETCH_THROTTLE_MS = 10 * 60_000L;
    static final long CLOUD_PARK_MS = 60 * 60_000L;

    // 本地状态（设计稿 3.3；UPLOADING/DOWNLOADING 是内存态，不落盘）
    public static final String ST_PENDING = "LOCAL_PENDING";
    public static final String ST_PARKED = "UPLOAD_PARKED";
    public static final String ST_SYNCED = "SYNCED";
    public static final String ST_REMOTE = "REMOTE";
    public static final String ST_MISSING = "MISSING";
    public static final String ST_DELETED = "DELETED";

    // 合并裁决（mergeDecision 返回值，单测覆盖）
    public static final int M_KEEP = 0;
    public static final int M_ADD_REMOTE = 1;
    public static final int M_TOMBSTONE = 2;
    public static final int M_UPDATE_META = 3;
    public static final int M_MARK_MISSING = 4;

    private static final Object LOCK = new Object();
    private static final Object FLUSH_LOCK = new Object();
    private static boolean flushing;
    // 主线程 Handler 懒加载：类静态初始化不碰 Looper（JVM 单测可直接加载本类跑纯逻辑）
    private static volatile Handler mainHandler;
    private static Handler main() {
        Handler h = mainHandler;
        if (h == null) {
            synchronized (ZhiPhotos.class) {
                if (mainHandler == null) mainHandler = new Handler(Looper.getMainLooper());
                h = mainHandler;
            }
        }
        return h;
    }

    /** UI 监听：ownerType/ownerId 为 null 表示全局变化（补传状态等）。 */
    public interface Listener { void onPhotosChanged(String ownerType, String ownerId); }
    private static volatile Listener listener;
    public static void setListener(Listener l) { listener = l; }

    public interface FileCb {
        void onFile(String photoId, File f);
        void onFail(String photoId, String why);   // why: ST_MISSING / "NETWORK" / ST_DELETED
    }

    // ---------------- 索引（按 uid 缓存一份在内存） ----------------
    private static String loadedUid;
    private static JSONObject indexRoot;   // {photos:{id:rec}, ownerFetchedAt:{k:ms}, cloudParkedUntil:ms}
    private static JSONArray opsArr;
    private static final Set<String> fetchFailedOwners = new HashSet<>();
    /** 正在上传中的照片 id（内存态）：此时删照片必须走 ph_del 而非撤 ph_add，
     *  否则云端行已被 upsert 却无人置墓碑，会在别的设备上复活（设计稿 3.4.3）。 */
    private static final Set<String> uploading = new HashSet<>();
    private static volatile String flushNote;      // null / "login" / "cloud"
    private static volatile long flushNoteAt;

    private static String uid(Context c) { return Supa.userId(c.getApplicationContext()); }

    static File baseDir(Context c, String uid) {
        File d = new File(c.getApplicationContext().getFilesDir(), "zhi_photos/" + uid);
        return d;
    }
    static File fullDir(Context c, String uid) { return new File(baseDir(c, uid), "full"); }
    static File thumbDir(Context c, String uid) { return new File(baseDir(c, uid), "thumb"); }
    public static File captureDir(Context c) {
        File d = new File(baseDir(c, uid(c)), "capture");
        d.mkdirs();
        return d;
    }
    static File fullFile(Context c, String uid, String id) { return new File(fullDir(c, uid), id + ".jpg"); }
    static File thumbFile(Context c, String uid, String id) { return new File(thumbDir(c, uid), id + ".jpg"); }

    /** 类锁内调用：确保 indexRoot/opsArr 已按当前 uid 载入。 */
    private static void ensureLoaded(Context c) {
        String u = uid(c);
        if (indexRoot != null && u.equals(loadedUid)) return;
        loadedUid = u;
        indexRoot = readJsonFile(new File(baseDir(c, u), "index.json"));
        if (indexRoot == null) indexRoot = new JSONObject();
        if (!indexRoot.has("photos")) putQuiet(indexRoot, "photos", new JSONObject());
        if (!indexRoot.has("ownerFetchedAt")) putQuiet(indexRoot, "ownerFetchedAt", new JSONObject());
        JSONArray ops = null;
        JSONObject opsRoot = readJsonFile(new File(baseDir(c, u), "ops.json"));
        if (opsRoot != null) ops = opsRoot.optJSONArray("ops");
        opsArr = ops == null ? new JSONArray() : ops;
        fullDir(c, u).mkdirs();
        thumbDir(c, u).mkdirs();
        captureDir(c);
    }

    private static JSONObject photosObj() { return indexRoot.optJSONObject("photos"); }
    private static JSONObject recOf(String photoId) {
        JSONObject p = photosObj();
        return p == null ? null : p.optJSONObject(photoId);
    }

    private static void saveIndex(Context c) {
        writeJsonAtomic(new File(baseDir(c, loadedUid), "index.json"), indexRoot);
    }
    private static void saveOps(Context c) {
        JSONObject root = new JSONObject();
        putQuiet(root, "ops", opsArr);
        writeJsonAtomic(new File(baseDir(c, loadedUid), "ops.json"), root);
    }

    private static JSONObject readJsonFile(File f) {
        try {
            if (!f.exists()) return null;
            InputStream in = new FileInputStream(f);
            byte[] data = Supa.readAllBytes(in);
            return new JSONObject(new String(data, "UTF-8"));
        } catch (Exception e) {
            return null;
        }
    }

    /** 原子写：tmp＋rename，进程被杀不会留下半截 JSON。 */
    private static void writeJsonAtomic(File f, JSONObject root) {
        try {
            f.getParentFile().mkdirs();
            File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(root.toString().getBytes("UTF-8"));
            out.close();
            if (!tmp.renameTo(f)) {
                // rename 失败（极少数文件系统）退回直写，仍不静默
                FileOutputStream o2 = new FileOutputStream(f);
                o2.write(root.toString().getBytes("UTF-8"));
                o2.close();
                tmp.delete();
            }
        } catch (Exception e) {
            if (nullSafeCtx != null) {
                TimerState.logEvent(nullSafeCtx, "知照片：本地索引写入失败 " + e.getClass().getSimpleName());
            }
        }
    }
    // writeJsonAtomic 记日志需要一个 Context：由最近一次调用方暂存（仅用于日志）
    private static Context nullSafeCtx;

    private static void putQuiet(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (Exception ignored) { }
    }
    private static void log(Context c, String msg) {
        try { TimerState.logEvent(c, "知照片：" + msg); } catch (Exception ignored) { }
    }

    static String isoOfMs(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }
    static String isoNow() { return isoOfMs(System.currentTimeMillis()); }

    /** PostgREST 时间戳 → epoch ms（容忍微秒与 +00:00 写法）；解析不了返回 0。 */
    static long parseIsoMs(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            String t = s.trim();
            int dot = t.indexOf('.');
            if (dot > 0) {
                int end = dot + 1;
                while (end < t.length() && Character.isDigit(t.charAt(end))) end++;
                String frac = t.substring(dot + 1, end);
                while (frac.length() > 3) frac = frac.substring(0, frac.length() - 1);
                while (frac.length() < 3) frac = frac + "0";
                t = t.substring(0, dot + 1) + frac + "Z";
            } else if (t.endsWith("+00:00") || t.endsWith("+0000")) {
                t = t.substring(0, t.length() - 6) + "Z";
            } else if (!t.endsWith("Z")) {
                t = t + "Z";
            }
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(t);
            return d == null ? 0 : d.getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------------- 排序与合并（纯逻辑，单测覆盖） ----------------
    /** 显示顺序：sort 升序，平局 createdAt、id 依次比较（跨设备也稳定，设计稿 3.5.5）。 */
    public static int comparePhotos(JSONObject a, JSONObject b) {
        int sa = a.optInt("sort", 0), sb = b.optInt("sort", 0);
        if (sa != sb) return Integer.compare(sa, sb);
        long ca = a.optLong("createdAt", 0), cb = b.optLong("createdAt", 0);
        if (ca != cb) return Long.compare(ca, cb);
        return a.optString("id", "").compareTo(b.optString("id", ""));
    }

    /**
     * 元数据合并裁决（设计稿 3.5.5）：本地有待执行 op → 以本地为准；云端墓碑胜；
     * 云端有本地无 → 新增 REMOTE；本地 SYNCED 而云端查无此行 → 标 MISSING（不删图）。
     * remote 行先经 rowToRec 归一成索引记录形状；local/remote 任一可为 null。
     */
    public static int mergeDecision(JSONObject local, JSONObject remote, boolean localPending) {
        if (localPending) return M_KEEP;
        if (remote == null) {
            if (local != null && ST_SYNCED.equals(local.optString("state", ""))) return M_MARK_MISSING;
            return M_KEEP;
        }
        if (local == null) return M_ADD_REMOTE;
        if (remote.optLong("deletedAt", 0) > 0) return M_TOMBSTONE;
        if (remote.optLong("updatedAt", 0) > local.optLong("updatedAt", 0)) return M_UPDATE_META;
        return M_KEEP;
    }

    /** PostgREST 行 → 索引记录形状（字段名对齐本地记录）。 */
    static JSONObject rowToRec(JSONObject row) {
        JSONObject r = new JSONObject();
        putQuiet(r, "id", row.optString("id", ""));
        putQuiet(r, "ownerType", row.optString("owner_type", ""));
        putQuiet(r, "ownerId", row.optString("owner_id", ""));
        putQuiet(r, "path", row.optString("path", ""));
        String tp = row.optString("thumb_path", "");
        putQuiet(r, "thumbPath", tp.isEmpty() ? JSONObject.NULL : tp);
        putQuiet(r, "backend", row.optString("backend", "sb"));
        putQuiet(r, "sort", row.optInt("sort", 0));
        putQuiet(r, "w", row.optInt("width", 0));
        putQuiet(r, "h", row.optInt("height", 0));
        putQuiet(r, "bytes", row.optInt("bytes", 0));
        putQuiet(r, "hash", row.optString("hash", ""));
        putQuiet(r, "createdAt", parseIsoMs(row.optString("created_at", "")));
        putQuiet(r, "updatedAt", parseIsoMs(row.optString("updated_at", "")));
        String del = row.optString("deleted_at", "");
        putQuiet(r, "deletedAt", del.isEmpty() ? 0L : parseIsoMs(del));
        return r;
    }

    // ---------------- 查询（UI 用） ----------------
    /** 某条目的可见照片（未删），已按显示顺序排好；返回副本，UI 只读。 */
    public static List<JSONObject> listVisible(Context c, String ownerType, String ownerId) {
        List<JSONObject> out = new ArrayList<>();
        if (ownerId == null || ownerId.isEmpty()) return out;
        synchronized (LOCK) {
            nullSafeCtx = c.getApplicationContext();
            ensureLoaded(c);
            JSONObject p = photosObj();
            if (p == null) return out;
            JSONArray names = p.names();
            if (names == null) return out;
            for (int i = 0; i < names.length(); i++) {
                JSONObject r = p.optJSONObject(names.optString(i));
                if (r == null) continue;
                if (!ownerType.equals(r.optString("ownerType")) || !ownerId.equals(r.optString("ownerId"))) continue;
                if (r.optLong("deletedAt", 0) > 0) continue;
                try { out.add(new JSONObject(r.toString())); } catch (Exception ignored) { }
            }
        }
        out.sort(ZhiPhotos::comparePhotos);
        return out;
    }

    public static int countVisible(Context c, String ownerType, String ownerId) {
        return listVisible(c, ownerType, ownerId).size();
    }

    public static JSONObject getRec(Context c, String photoId) {
        synchronized (LOCK) {
            ensureLoaded(c);
            JSONObject r = recOf(photoId);
            if (r == null) return null;
            try { return new JSONObject(r.toString()); } catch (Exception e) { return null; }
        }
    }

    /** 照片区状态小字所需的一组计数/标记（设计稿 3.6.1）。 */
    public static final class Status {
        public int pending, parked;
        public boolean fetchFailed, cloudParked, loginExpired;
    }
    public static Status statusFor(Context c, String ownerType, String ownerId) {
        Status st = new Status();
        synchronized (LOCK) {
            ensureLoaded(c);
            for (JSONObject r : listVisibleLocked(ownerType, ownerId)) {
                String s = r.optString("state", "");
                if (ST_PENDING.equals(s)) st.pending++;
                else if (ST_PARKED.equals(s)) st.parked++;
            }
            st.fetchFailed = fetchFailedOwners.contains(ownerType + ":" + ownerId);
            st.cloudParked = indexRoot.optLong("cloudParkedUntil", 0) > System.currentTimeMillis();
            st.loginExpired = "login".equals(flushNote)
                    && System.currentTimeMillis() - flushNoteAt < 10 * 60_000L;
        }
        return st;
    }
    private static List<JSONObject> listVisibleLocked(String ownerType, String ownerId) {
        List<JSONObject> out = new ArrayList<>();
        JSONObject p = photosObj();
        if (p == null) return out;
        JSONArray names = p.names();
        if (names == null) return out;
        for (int i = 0; i < names.length(); i++) {
            JSONObject r = p.optJSONObject(names.optString(i));
            if (r == null) continue;
            if (!ownerType.equals(r.optString("ownerType")) || !ownerId.equals(r.optString("ownerId"))) continue;
            if (r.optLong("deletedAt", 0) > 0) continue;
            out.add(r);
        }
        return out;
    }

    private static void notifyChanged(final String ownerType, final String ownerId) {
        final Listener l = listener;
        if (l == null) return;
        main().post(() -> l.onPhotosChanged(ownerType, ownerId));
    }

    // ---------------- 加照片（本地先行） ----------------
    public static final class AddResult {
        public int added, dup, unreadable, overflow;
        public boolean noSpace;
    }
    public interface AddCallback { void onDone(AddResult r); }

    /** sources 元素是 Uri（相册）或 File（拍照临时文件）。后台线程逐张处理。 */
    public static void addSources(final Context c, final String ownerType, final String ownerId,
                                  final List<Object> sources, final AddCallback cb) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            AddResult res = new AddResult();
            for (Object src : sources) {
                if (res.noSpace) break;
                addOne(app, ownerType, ownerId, src, res);
            }
            notifyChanged(ownerType, ownerId);
            flushIfPending(app);
            if (cb != null) {
                final AddResult fr = res;
                main().post(() -> cb.onDone(fr));
            }
        }).start();
    }

    private static void addOne(Context app, String ownerType, String ownerId, Object src, AddResult res) {
        String u = uid(app);
        // 名额（P3：含本批已加的；超 9 只禁再加，不丢已有）
        synchronized (LOCK) {
            ensureLoaded(app);
            if (listVisibleLocked(ownerType, ownerId).size() >= MAX_PER_OWNER) { res.overflow++; return; }
        }
        PhotoCompress.Out out;
        InputStream in = null;
        try {
            if (src instanceof Uri) {
                in = app.getContentResolver().openInputStream((Uri) src);
            } else if (src instanceof File) {
                in = new FileInputStream((File) src);
            }
            if (in == null) throw new Exception("open source failed");
            out = PhotoCompress.compress(in);
        } catch (Exception e) {
            // 解码失败/损坏/HEIC 老系统不支持/OOM：按「读不了」计，记日志不静默
            res.unreadable++;
            String mime = src instanceof Uri ? String.valueOf(app.getContentResolver().getType((Uri) src)) : "file";
            log(app, "照片读不了 mime=" + mime + " err=" + e.getClass().getSimpleName());
            return;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }
        if (src instanceof File) ((File) src).delete();   // 拍照临时文件已读完
        if (out.overLimit) log(app, "照片压到最低档仍超 400KB，已收下 bytes=" + out.full.length);
        synchronized (LOCK) {
            ensureLoaded(app);
            // hash 去重（同条目未删照片）
            for (JSONObject r : listVisibleLocked(ownerType, ownerId)) {
                if (out.hash.equals(r.optString("hash", ""))) { res.dup++; return; }
            }
            if (listVisibleLocked(ownerType, ownerId).size() >= MAX_PER_OWNER) { res.overflow++; return; }
            String id = UUID.randomUUID().toString();
            File ff = fullFile(app, u, id), tf = thumbFile(app, u, id);
            try {
                writeBytes(ff, out.full);
                writeBytes(tf, out.thumb);
            } catch (Exception e) {
                ff.delete(); tf.delete();
                res.noSpace = true;
                log(app, "照片写本地失败（空间不足？）" + e.getClass().getSimpleName());
                return;
            }
            int maxSort = -1;
            for (JSONObject r : listVisibleLocked(ownerType, ownerId)) maxSort = Math.max(maxSort, r.optInt("sort", 0));
            long now = System.currentTimeMillis();
            JSONObject rec = new JSONObject();
            putQuiet(rec, "id", id);
            putQuiet(rec, "ownerType", ownerType);
            putQuiet(rec, "ownerId", ownerId);
            putQuiet(rec, "path", u + "/" + id + ".jpg");
            putQuiet(rec, "thumbPath", u + "/" + id + "_t.jpg");
            putQuiet(rec, "backend", PhotoBackends.forNewUploads(app).marker());
            putQuiet(rec, "sort", maxSort + 1);
            putQuiet(rec, "w", out.w);
            putQuiet(rec, "h", out.h);
            putQuiet(rec, "bytes", out.full.length);
            putQuiet(rec, "hash", out.hash);
            putQuiet(rec, "createdAt", now);
            putQuiet(rec, "updatedAt", now);
            putQuiet(rec, "deletedAt", 0L);
            putQuiet(rec, "state", ST_PENDING);
            putQuiet(rec, "tries", 0);
            putQuiet(rec, "lastAccess", now);
            try { photosObj().put(id, rec); } catch (Exception ignored) { }
            enqueueOpLocked(newOp("ph_add", id, u));
            saveIndex(app);
            saveOps(app);
            res.added++;
        }
    }

    private static void writeBytes(File f, byte[] data) throws Exception {
        f.getParentFile().mkdirs();
        File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        out.write(data);
        out.close();
        if (!tmp.renameTo(f)) {
            FileOutputStream o2 = new FileOutputStream(f);
            o2.write(data);
            o2.close();
            tmp.delete();
        }
    }

    private static JSONObject newOp(String kind, String photoId, String uid) {
        JSONObject op = new JSONObject();
        putQuiet(op, "opId", UUID.randomUUID().toString());
        putQuiet(op, "k", kind);
        putQuiet(op, "photoId", photoId);
        putQuiet(op, "uid", uid);
        putQuiet(op, "tries", 0);
        return op;
    }
    private static void enqueueOpLocked(JSONObject op) { opsArr.put(op); }

    // ---------------- 删照片 / 条目删除连带 ----------------
    /** 删一张：未上云的撤 ph_add 直接清；已上云的置墓碑＋ph_del（设计稿 3.4.3）。 */
    public static void deletePhoto(Context c, String photoId) {
        final Context app = c.getApplicationContext();
        String ownerType = null, ownerId = null;
        synchronized (LOCK) {
            ensureLoaded(app);
            JSONObject rec = recOf(photoId);
            if (rec == null) return;
            ownerType = rec.optString("ownerType", "");
            ownerId = rec.optString("ownerId", "");
            tombstoneLocked(app, rec, true);
            saveIndex(app);
            saveOps(app);
        }
        notifyChanged(ownerType, ownerId);
        flushIfPending(app);
    }

    /** 类锁内：把一张照片置墓碑。userAction=true 时才入 ph_del（补传触发器连带的不入，
     *  其对象清理由 ph_purge 补位，见 fetchOwner 合并）。 */
    private static void tombstoneLocked(Context app, JSONObject rec, boolean enqueueDel) {
        String id = rec.optString("id", "");
        String state = rec.optString("state", "");
        long now = System.currentTimeMillis();
        putQuiet(rec, "deletedAt", now);
        putQuiet(rec, "updatedAt", now);
        putQuiet(rec, "state", ST_DELETED);
        String u = loadedUid;
        fullFile(app, u, id).delete();
        thumbFile(app, u, id).delete();
        if ((ST_PENDING.equals(state) || ST_PARKED.equals(state)) && !uploading.contains(id)) {
            removeOpsForLocked(id, "ph_add");   // 从未上云：撤单，不再入任何 op
        } else if (enqueueDel) {
            JSONObject op = newOp("ph_del", id, u);
            putQuiet(op, "at", now);
            putQuiet(op, "path", rec.optString("path", ""));
            String tp = rec.optString("thumbPath", "");
            if (!tp.isEmpty()) putQuiet(op, "thumbPath", tp);
            putQuiet(op, "backend", rec.optString("backend", "sb"));
            enqueueOpLocked(op);
        }
    }

    private static void removeOpsForLocked(String photoId, String kind) {
        JSONArray rest = new JSONArray();
        for (int i = 0; i < opsArr.length(); i++) {
            JSONObject op = opsArr.optJSONObject(i);
            if (op == null) continue;
            if (photoId.equals(op.optString("photoId")) && kind.equals(op.optString("k"))) continue;
            rest.put(op);
        }
        opsArr = rest;
    }

    /** 条目删除连带（设计稿 3.4.4）：该条目全部照片逐张按删照片规则处理；
     *  失败不拦条目删除本身（同 TaskStore 关联清理纪律），记日志。 */
    public static void onOwnerDeleted(Context c, String ownerType, String ownerId) {
        final Context app = c.getApplicationContext();
        try {
            synchronized (LOCK) {
                ensureLoaded(app);
                List<JSONObject> mine = listVisibleLocked(ownerType, ownerId);
                for (JSONObject rec : mine) tombstoneLocked(app, rec, true);
                if (!mine.isEmpty()) { saveIndex(app); saveOps(app); }
            }
            flushIfPending(app);
        } catch (Exception e) {
            log(app, "条目删除连带照片失败 " + e.getClass().getSimpleName());
        }
    }

    // ---------------- 元数据拉取与合并 ----------------
    /** 进编辑页时调：10 分钟节流；失败只标 fetchFailed，不清本地（设计稿 3.5.5）。 */
    public static void fetchOwner(final Context c, final String ownerType, final String ownerId) {
        fetchOwner(c, ownerType, ownerId, false);
    }
    public static void fetchOwner(final Context c, final String ownerType, final String ownerId,
                                  final boolean force) {
        final Context app = c.getApplicationContext();
        if (!Supa.isLoggedIn(app)) return;
        final String key = ownerType + ":" + ownerId;
        synchronized (LOCK) {
            ensureLoaded(app);
            long last = indexRoot.optJSONObject("ownerFetchedAt") == null ? 0
                    : indexRoot.optJSONObject("ownerFetchedAt").optLong(key, 0);
            if (!force && System.currentTimeMillis() - last < FETCH_THROTTLE_MS) return;
        }
        new Thread(() -> {
            try {
                JSONArray rows = Supa.restGet(app, "zhi_photos?owner_type=eq." + ownerType
                        + "&owner_id=eq." + ownerId
                        + "&select=id,owner_type,owner_id,path,thumb_path,backend,sort,width,height,bytes,hash,created_at,updated_at,deleted_at"
                        + "&order=sort.asc,created_at.asc");
                synchronized (LOCK) {
                    ensureLoaded(app);
                    Set<String> remoteIds = new HashSet<>();
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject remote = rowToRec(rows.optJSONObject(i));
                        String pid = remote.optString("id", "");
                        if (pid.isEmpty()) continue;
                        remoteIds.add(pid);
                        JSONObject local = recOf(pid);
                        int d = mergeDecision(local, remote, hasPendingOpLocked(pid));
                        if (d == M_ADD_REMOTE) {
                            putQuiet(remote, "state", remote.optLong("deletedAt", 0) > 0 ? ST_DELETED : ST_REMOTE);
                            putQuiet(remote, "tries", 0);
                            putQuiet(remote, "lastAccess", 0L);
                            try { photosObj().put(pid, remote); } catch (Exception ignored) { }
                            if (remote.optLong("deletedAt", 0) > 0) enqueuePurgeIfNeededLocked(app, remote);
                        } else if (d == M_TOMBSTONE) {
                            tombstoneLocked(app, local, false);
                            enqueuePurgeIfNeededLocked(app, local);
                        } else if (d == M_UPDATE_META) {
                            copyMeta(remote, local);
                        }
                    }
                    // 本地 SYNCED 而云端查无此行 → 标 MISSING 不删图（无 delete 策略，正常不该发生）
                    for (JSONObject local : listVisibleLocked(ownerType, ownerId)) {
                        String pid = local.optString("id", "");
                        if (remoteIds.contains(pid)) continue;
                        int d = mergeDecision(local, null, hasPendingOpLocked(pid));
                        if (d == M_MARK_MISSING) {
                            putQuiet(local, "state", ST_MISSING);
                            log(app, "云端查无此行（本地保留）photo=" + pid);
                        }
                    }
                    JSONObject fa = indexRoot.optJSONObject("ownerFetchedAt");
                    if (fa != null) putQuiet(fa, key, System.currentTimeMillis());
                    fetchFailedOwners.remove(key);
                    saveIndex(app);
                    saveOps(app);
                }
            } catch (Exception e) {
                synchronized (LOCK) { fetchFailedOwners.add(key); }
                log(app, "照片元数据拉取失败 " + e.getClass().getSimpleName());
            }
            notifyChanged(ownerType, ownerId);
        }).start();
    }

    private static void copyMeta(JSONObject remote, JSONObject local) {
        String[] keys = {"path", "thumbPath", "backend", "sort", "w", "h", "bytes", "hash", "updatedAt"};
        for (String k : keys) {
            if (remote.has(k)) {
                try { local.put(k, remote.get(k)); } catch (Exception ignored) { }
            }
        }
    }

    /** 墓碑行且对象未清 → 补 ph_purge（多设备都补无害，删除幂等，设计稿 3.5.3）。 */
    private static void enqueuePurgeIfNeededLocked(Context app, JSONObject rec) {
        if (rec.optBoolean("purged", false)) return;
        String pid = rec.optString("id", "");
        for (int i = 0; i < opsArr.length(); i++) {
            JSONObject op = opsArr.optJSONObject(i);
            if (op != null && pid.equals(op.optString("photoId"))
                    && ("ph_purge".equals(op.optString("k")) || "ph_del".equals(op.optString("k")))) return;
        }
        JSONObject op = newOp("ph_purge", pid, loadedUid);
        putQuiet(op, "path", rec.optString("path", ""));
        String tp = rec.optString("thumbPath", "");
        if (!tp.isEmpty()) putQuiet(op, "thumbPath", tp);
        putQuiet(op, "backend", rec.optString("backend", "sb"));
        enqueueOpLocked(op);
    }

    private static boolean hasPendingOpLocked(String photoId) {
        for (int i = 0; i < opsArr.length(); i++) {
            JSONObject op = opsArr.optJSONObject(i);
            if (op != null && photoId.equals(op.optString("photoId"))) return true;
        }
        return false;
    }

    // ---------------- 补传队列 ----------------
    private static final class StopRound extends Exception { }

    /** 补传触发点统一入口（加/删后、进知页、SyncService 30 秒循环、重试点击）。 */
    public static void flushIfPending(final Context c) {
        if (c == null || !Supa.isLoggedIn(c)) return;
        synchronized (FLUSH_LOCK) {
            if (flushing) return;
            flushing = true;
        }
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                runFlush(app);
            } catch (Exception e) {
                log(app, "照片补传轮异常 " + e.getClass().getSimpleName());
            } finally {
                synchronized (FLUSH_LOCK) { flushing = false; }
                notifyChanged(null, null);
            }
        }).start();
    }

    /** 「重试」点击：清 UPLOAD_PARKED 的 tries 重新入队，再补传（设计稿 3.5.6）。 */
    public static void retryParked(Context c, String ownerType, String ownerId) {
        final Context app = c.getApplicationContext();
        synchronized (LOCK) {
            ensureLoaded(app);
            for (JSONObject rec : listVisibleLocked(ownerType, ownerId)) {
                if (ST_PARKED.equals(rec.optString("state", ""))) {
                    putQuiet(rec, "state", ST_PENDING);
                    putQuiet(rec, "tries", 0);
                    enqueueOpLocked(newOp("ph_add", rec.optString("id", ""), loadedUid));
                }
            }
            saveIndex(app);
            saveOps(app);
        }
        notifyChanged(ownerType, ownerId);
        flushIfPending(app);
    }

    private static void runFlush(Context app) {
        String u = uid(app);
        Set<String> attempted = new HashSet<>();
        while (true) {
            JSONObject op;
            synchronized (LOCK) {
                ensureLoaded(app);
                if (indexRoot.optLong("cloudParkedUntil", 0) > System.currentTimeMillis()) return;
                op = null;
                for (int i = 0; i < opsArr.length(); i++) {
                    JSONObject o = opsArr.optJSONObject(i);
                    if (o == null) continue;
                    if (!u.equals(o.optString("uid", ""))) continue;
                    if (attempted.contains(o.optString("opId", ""))) continue;
                    op = o;
                    break;
                }
            }
            if (op == null) return;
            attempted.add(op.optString("opId", ""));
            try {
                boolean drop = execOp(app, op);
                if (drop) {
                    synchronized (LOCK) { removeOpLocked(op.optString("opId", "")); saveOps(app); saveIndex(app); }
                } else {
                    synchronized (LOCK) { saveOps(app); saveIndex(app); }
                }
            } catch (StopRound sr) {
                return;
            }
        }
    }

    private static void removeOpLocked(String opId) {
        JSONArray rest = new JSONArray();
        for (int i = 0; i < opsArr.length(); i++) {
            JSONObject o = opsArr.optJSONObject(i);
            if (o == null) continue;
            if (opId.equals(o.optString("opId", ""))) continue;
            rest.put(o);
        }
        opsArr = rest;
    }

    /** 执行一条 op；返回 true=摘除。失败分类见设计稿 3.5.2，禁止空 catch。 */
    private static boolean execOp(Context app, JSONObject op) throws StopRound {
        String kind = op.optString("k", "");
        try {
            if ("ph_add".equals(kind)) {
                synchronized (LOCK) { uploading.add(op.optString("photoId", "")); }
                try {
                    return execAdd(app, op);
                } finally {
                    synchronized (LOCK) { uploading.remove(op.optString("photoId", "")); }
                }
            }
            if ("ph_del".equals(kind)) return execDel(app, op);
            if ("ph_purge".equals(kind)) return execPurge(app, op);
            log(app, "未知照片 op 已丢弃 k=" + kind);
            return true;
        } catch (Supa.Err e) {
            return classifyErr(app, op, e);
        } catch (StopRound sr) {
            throw sr;
        } catch (Exception e) {
            log(app, "照片 op 执行异常 k=" + kind + " " + e.getClass().getSimpleName());
            return bumpTries(app, op);
        }
    }

    private static boolean execAdd(Context app, JSONObject op) throws Exception {
        String pid = op.optString("photoId", "");
        JSONObject rec;
        synchronized (LOCK) { ensureLoaded(app); rec = recOf(pid); }
        if (rec == null || rec.optLong("deletedAt", 0) > 0) return true;   // 已删，摘 op
        String ownerType = rec.optString("ownerType", "");
        String ownerId = rec.optString("ownerId", "");
        // 步骤 1 归属检查：条目新建 upsert 还在知页队列 → 本 op 暂缓（不算失败）
        if (ZhiPage.hasPendingNewUpsert(app, ownerType, ownerId)) return false;
        String table = tableOfType(ownerType);
        JSONArray rows = Supa.restGet(app, table + "?id=eq." + ownerId + "&select=id");
        if (rows.length() == 0) {
            // 条目已在别处被删：本地照片置墓碑、删文件、摘 op
            synchronized (LOCK) {
                JSONObject r2 = recOf(pid);
                if (r2 != null) tombstoneLocked(app, r2, false);
                saveIndex(app);
            }
            log(app, "补传时发现条目已删，照片已清 photo=" + pid);
            return true;
        }
        // 步骤 2 传对象（x-upsert 幂等）
        String u = uid(app);
        File ff = fullFile(app, u, pid);
        if (!ff.exists()) {
            synchronized (LOCK) {
                JSONObject r2 = recOf(pid);
                if (r2 != null) { putQuiet(r2, "state", ST_PARKED); putQuiet(r2, "lastErr", "local file missing"); saveIndex(app); }
            }
            log(app, "待传照片本地文件丢失，已暂停 photo=" + pid);
            return true;
        }
        PhotoBackend backend = PhotoBackends.forMarker(app, rec.optString("backend", "sb"));
        backend.put(rec.optString("path", ""), Supa.readAllBytes(new FileInputStream(ff)), "image/jpeg");
        String tp = rec.optString("thumbPath", "");
        File tf = thumbFile(app, u, pid);
        if (!tp.isEmpty() && tf.exists()) {
            backend.put(tp, Supa.readAllBytes(new FileInputStream(tf)), "image/jpeg");
        }
        // 步骤 3 行最后写：别的设备永远不会看到「有行没对象」
        JSONObject row = new JSONObject();
        row.put("id", pid);
        row.put("user_id", u);
        row.put("owner_type", ownerType);
        row.put("owner_id", ownerId);
        row.put("path", rec.optString("path", ""));
        if (!tp.isEmpty()) row.put("thumb_path", tp);
        row.put("backend", rec.optString("backend", "sb"));
        row.put("sort", rec.optInt("sort", 0));
        row.put("width", rec.optInt("w", 0));
        row.put("height", rec.optInt("h", 0));
        row.put("bytes", rec.optInt("bytes", 0));
        row.put("hash", rec.optString("hash", ""));
        row.put("created_at", isoOfMs(rec.optLong("createdAt", System.currentTimeMillis())));
        row.put("updated_at", isoNow());
        Supa.restUpsertOne(app, "zhi_photos", "id", row);
        synchronized (LOCK) {
            JSONObject r2 = recOf(pid);
            if (r2 != null) {
                putQuiet(r2, "state", ST_SYNCED);
                putQuiet(r2, "tries", 0);
                saveIndex(app);
            }
        }
        return true;
    }

    private static boolean execDel(Context app, JSONObject op) throws Exception {
        String pid = op.optString("photoId", "");
        JSONObject patch = new JSONObject();
        patch.put("deleted_at", isoOfMs(op.optLong("at", System.currentTimeMillis())));
        patch.put("updated_at", isoNow());
        // 回 0 行（云端从无此行）也算成功：restPatch 不抛、返回空数组
        Supa.restPatch(app, "zhi_photos?id=eq." + pid, patch);
        // 成功后补 ph_purge 删对象（行保留为墓碑，跨设备收敛靠它）
        JSONObject purge = newOp("ph_purge", pid, op.optString("uid", ""));
        putQuiet(purge, "path", op.optString("path", ""));
        String tp = op.optString("thumbPath", "");
        if (!tp.isEmpty()) putQuiet(purge, "thumbPath", tp);
        putQuiet(purge, "backend", op.optString("backend", "sb"));
        synchronized (LOCK) { ensureLoaded(app); enqueueOpLocked(purge); saveOps(app); }
        return true;
    }

    private static boolean execPurge(Context app, JSONObject op) throws Exception {
        String pid = op.optString("photoId", "");
        PhotoBackend backend = PhotoBackends.forMarker(app, op.optString("backend", "sb"));
        String path = op.optString("path", "");
        if (!path.isEmpty()) backend.delete(path);
        String tp = op.optString("thumbPath", "");
        if (!tp.isEmpty()) backend.delete(tp);
        synchronized (LOCK) {
            ensureLoaded(app);
            JSONObject rec = recOf(pid);
            if (rec != null) { putQuiet(rec, "purged", true); saveIndex(app); }
        }
        return true;
    }

    /** 失败分类（设计稿 3.5.2）：网络停轮、401 停轮、云端未建整队停 1 小时、
     *  5xx/其它异常计数跳过、4xx 计数后 PARKED。返回 true=摘除该 op。 */
    private static boolean classifyErr(Context app, JSONObject op, Supa.Err e) throws StopRound {
        if (e.network) throw new StopRound();
        if (e.status == 401) {
            flushNote = "login";
            flushNoteAt = System.currentTimeMillis();
            throw new StopRound();
        }
        String body = e.getMessage() == null ? "" : e.getMessage();
        if (e.status == 404 && (body.contains("PGRST205") || body.contains("Bucket not found")
                || body.contains("42P01"))) {
            synchronized (LOCK) {
                ensureLoaded(app);
                if (indexRoot.optLong("cloudParkedUntil", 0) <= System.currentTimeMillis()) {
                    log(app, "云端照片表/桶尚未建好，照片暂存本机，1 小时后再试");
                }
                putQuiet(indexRoot, "cloudParkedUntil", System.currentTimeMillis() + CLOUD_PARK_MS);
                saveIndex(app);
            }
            flushNote = "cloud";
            flushNoteAt = System.currentTimeMillis();
            throw new StopRound();
        }
        if (e.status >= 500) {
            log(app, "照片补传服务端错误 status=" + e.status + " k=" + op.optString("k", ""));
            return bumpTries(app, op);
        }
        // 其它 4xx：永久性失败路径
        log(app, "照片补传被拒 status=" + e.status + " k=" + op.optString("k", "")
                + " body=" + (body.length() > 200 ? body.substring(0, 200) : body));
        return bumpTries(app, op);
    }

    private static boolean bumpTries(Context app, JSONObject op) {
        int tries = op.optInt("tries", 0) + 1;
        putQuiet(op, "tries", tries);
        if (tries < 3) return false;
        if ("ph_add".equals(op.optString("k", ""))) {
            synchronized (LOCK) {
                ensureLoaded(app);
                JSONObject rec = recOf(op.optString("photoId", ""));
                if (rec != null) {
                    putQuiet(rec, "state", ST_PARKED);
                    putQuiet(rec, "lastErr", "tries>=3");
                    saveIndex(app);
                }
            }
        }
        return true;   // ≥3 次：摘 op（ph_add 转 PARKED 等用户点重试，其余直接放弃并已记日志）
    }

    static String tableOfType(String type) {
        return "principle".equals(type) ? "zhi_principles"
                : "question".equals(type) ? "zhi_questions" : "zhi_people";
    }

    // ---------------- 下载（懒加载） ----------------
    private static final Map<String, List<FileCb>> inFlight = new HashMap<>();

    /** 缩略图：本地有直接给；缺缩略图但有大图时本地生成；都没有才下载。 */
    public static void loadThumb(final Context c, final String photoId, final FileCb cb) {
        final Context app = c.getApplicationContext();
        final String u = uid(app);
        File tf = thumbFile(app, u, photoId);
        if (tf.exists()) { touchAccess(app, photoId); cb.onFile(photoId, tf); return; }
        File ff = fullFile(app, u, photoId);
        if (ff.exists()) {
            new Thread(() -> {
                try {
                    byte[] t = PhotoCompress.makeThumb(Supa.readAllBytes(new FileInputStream(ff)));
                    writeBytes(tf, t);
                    cb.onFile(photoId, tf);
                } catch (Exception e) {
                    cb.onFile(photoId, ff);   // 生成失败退回用大图显示，不静默
                }
            }).start();
            return;
        }
        JSONObject rec = getRec(app, photoId);
        if (rec == null) { cb.onFail(photoId, ST_DELETED); return; }
        String tp = rec.optString("thumbPath", "");
        final String rel = !tp.isEmpty() ? tp : rec.optString("path", "");
        download(app, photoId, rel, tf, true, cb);
    }

    /** 大图：本地有直接给；没有才下载，落盘后顺手补缩略图。 */
    public static void loadFull(final Context c, final String photoId, final FileCb cb) {
        final Context app = c.getApplicationContext();
        final String u = uid(app);
        File ff = fullFile(app, u, photoId);
        if (ff.exists()) { touchAccess(app, photoId); cb.onFile(photoId, ff); return; }
        JSONObject rec = getRec(app, photoId);
        if (rec == null) { cb.onFail(photoId, ST_DELETED); return; }
        if (ST_MISSING.equals(rec.optString("state", ""))) { cb.onFail(photoId, ST_MISSING); return; }
        download(app, photoId, rec.optString("path", ""), ff, false, cb);
    }

    private static void download(final Context app, final String photoId, final String rel,
                                 final File target, final boolean isThumb, final FileCb cb) {
        final String key = photoId + (isThumb ? "#t" : "#f");
        synchronized (inFlight) {
            List<FileCb> list = inFlight.get(key);
            if (list != null) { list.add(cb); return; }
            list = new ArrayList<>();
            list.add(cb);
            inFlight.put(key, list);
        }
        new Thread(() -> {
            String failWhy = null;
            try {
                JSONObject rec = getRec(app, photoId);
                if (rec == null) throw new Exception("rec gone");
                PhotoBackend backend = PhotoBackends.forMarker(app, rec.optString("backend", "sb"));
                byte[] data = backend.get(rel);
                writeBytes(target, data);
                synchronized (LOCK) {
                    ensureLoaded(app);
                    JSONObject r2 = recOf(photoId);
                    if (r2 != null) {
                        putQuiet(r2, "lastAccess", System.currentTimeMillis());
                        if (!isThumb && ST_REMOTE.equals(r2.optString("state", ""))) {
                            putQuiet(r2, "state", ST_SYNCED);
                        }
                        saveIndex(app);
                    }
                }
                if (!isThumb) {
                    // 大图到了、缩略图还没有：本地生成，省一次下载
                    File tf = thumbFile(app, uid(app), photoId);
                    if (!tf.exists()) {
                        try { writeBytes(tf, PhotoCompress.makeThumb(data)); } catch (Exception ignored) { }
                    }
                }
            } catch (Supa.Err e) {
                if (e.network) {
                    failWhy = "NETWORK";
                } else if (e.status == 401) {
                    flushNote = "login";
                    flushNoteAt = System.currentTimeMillis();
                    failWhy = "NETWORK";
                } else if (e.status == 404) {
                    failWhy = onDownload404(app, photoId);
                } else {
                    failWhy = "NETWORK";
                    log(app, "照片下载失败 status=" + e.status + " photo=" + photoId);
                }
            } catch (Exception e) {
                failWhy = "NETWORK";
                log(app, "照片下载异常 " + e.getClass().getSimpleName() + " photo=" + photoId);
            }
            final List<FileCb> cbs;
            synchronized (inFlight) { cbs = inFlight.remove(key); }
            final String fw = failWhy;
            main().post(() -> {
                if (cbs == null) return;
                for (FileCb one : cbs) {
                    if (fw == null) one.onFile(photoId, target);
                    else one.onFail(photoId, fw);
                }
            });
            JSONObject rec = getRec(app, photoId);
            if (rec != null) notifyChanged(rec.optString("ownerType", ""), rec.optString("ownerId", ""));
        }).start();
    }

    /** 下载 404：先重拉该条目元数据——已墓碑→隐藏；仍未删→MISSING（设计稿 3.5.4）。 */
    private static String onDownload404(Context app, String photoId) {
        JSONObject rec = getRec(app, photoId);
        if (rec == null) return ST_DELETED;
        fetchOwner(app, rec.optString("ownerType", ""), rec.optString("ownerId", ""), true);
        // fetchOwner 是异步的：这里按当前索引先行判定，元数据到达后 notify 会再刷新 UI
        synchronized (LOCK) {
            ensureLoaded(app);
            JSONObject r2 = recOf(photoId);
            if (r2 == null || r2.optLong("deletedAt", 0) > 0) return ST_DELETED;
            putQuiet(r2, "state", ST_MISSING);
            saveIndex(app);
        }
        log(app, "照片对象 404，已标 MISSING photo=" + photoId);
        return ST_MISSING;
    }

    private static void touchAccess(Context app, String photoId) {
        synchronized (LOCK) {
            ensureLoaded(app);
            JSONObject rec = recOf(photoId);
            if (rec != null) {
                putQuiet(rec, "lastAccess", System.currentTimeMillis());
                saveIndex(app);
            }
        }
    }

    // ---------------- 缓存清理与孤儿清扫 ----------------
    /** App 启动/进知页时调：LRU 清 SYNCED 大图与缩略图（未上云的永不清理），
     *  并清扫索引里没有的孤儿文件（压缩中被杀留下的）。 */
    public static void cleanupAsync(final Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                synchronized (LOCK) {
                    ensureLoaded(app);
                    String u = loadedUid;
                    Set<String> ids = new HashSet<>();
                    JSONObject p = photosObj();
                    if (p != null) {
                        JSONArray names = p.names();
                        if (names != null) for (int i = 0; i < names.length(); i++) ids.add(names.optString(i));
                    }
                    sweepOrphans(fullDir(app, u), ids);
                    sweepOrphans(thumbDir(app, u), ids);
                    sweepCapture(captureDir(app));
                    long evicted = evictDir(app, fullDir(app, u), FULL_CACHE_MAX, true);
                    evicted += evictDir(app, thumbDir(app, u), THUMB_CACHE_MAX, false);
                    if (evicted > 0) {
                        saveIndex(app);
                        log(app, "照片缓存清理 " + evicted + " 字节");
                    }
                }
            } catch (Exception e) {
                log(app, "照片缓存清理异常 " + e.getClass().getSimpleName());
            }
        }).start();
    }

    private static void sweepOrphans(File dir, Set<String> ids) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName();
            if (name.endsWith(".tmp")) { f.delete(); continue; }
            String id = name.endsWith(".jpg") ? name.substring(0, name.length() - 4) : name;
            if (!ids.contains(id)) f.delete();
        }
    }

    private static void sweepCapture(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - 60 * 60_000L;
        for (File f : files) if (f.lastModified() < cutoff) f.delete();
    }

    /** LRU 清理一个目录到上限内；只动 SYNCED 的文件（大图）与可再生的缩略图。
     *  返回清掉的字节数。类锁内调用。 */
    private static long evictDir(Context app, File dir, long max, boolean isFull) {
        File[] files = dir.listFiles();
        if (files == null) return 0;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= max) return 0;
        List<JSONObject> recs = new ArrayList<>();
        JSONObject p = photosObj();
        if (p != null) {
            JSONArray names = p.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    JSONObject r = p.optJSONObject(names.optString(i));
                    if (r != null) recs.add(r);
                }
            }
        }
        recs.sort((a, b) -> Long.compare(a.optLong("lastAccess", 0), b.optLong("lastAccess", 0)));
        long evicted = 0;
        for (JSONObject r : recs) {
            if (total <= max) break;
            String id = r.optString("id", "");
            File f = isFull ? fullFile(app, loadedUid, id) : thumbFile(app, loadedUid, id);
            if (!f.exists()) continue;
            String state = r.optString("state", "");
            // 永不清理未上云的图（清了就是丢用户输入）
            if (ST_PENDING.equals(state) || ST_PARKED.equals(state)) continue;
            if (isFull && !ST_SYNCED.equals(state)) continue;
            long len = f.length();
            if (f.delete()) {
                total -= len;
                evicted += len;
                if (isFull && ST_SYNCED.equals(state)) putQuiet(r, "state", ST_REMOTE);
            }
        }
        return evicted;
    }
}
