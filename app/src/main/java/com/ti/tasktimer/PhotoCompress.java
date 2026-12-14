package com.ti.tasktimer;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * 照片压缩（issue #25，设计稿 3.4.2）：解码（大图降采样）→ 按 EXIF 摆正 →
 * 缩到长边 ≤1600 → JPEG 质量阶梯压到 ≤400KB；另出长边 320 的缩略图。
 * 重编码天然不带 EXIF：GPS 等位置信息不上传（隐私口径）。
 * 纯计算部分（采样率/缩放尺寸/阶梯）拆成静态方法供 JVM 单测。
 * 压不到 400KB 的极端图（P6 裁决）：收下最后结果并由调用方记日志，不拒收。
 */
public final class PhotoCompress {
    public static final int MAX_LONG = 1600;
    public static final int FALLBACK_LONG = 1280;
    public static final int THUMB_LONG = 320;
    public static final int MAX_BYTES = 400 * 1024;
    static final int[] QUALITY_LADDER = {85, 80, 75, 70, 65, 60};

    private PhotoCompress() { }

    public static final class Out {
        public byte[] full;      // 压缩版大图 JPEG
        public byte[] thumb;     // 320px 缩略图 JPEG
        public int w, h;         // 大图摆正后的宽高
        public String hash;      // 大图字节 sha-256（去重用）
        public boolean overLimit; // 阶梯走完仍 >400KB（P6：收下＋记日志）
    }

    // ---------------- 纯计算（单测覆盖） ----------------
    /** 2 的幂采样率：解码后长边 ≥ targetLong 且尽量小；原图长边 ≤ targetLong 时返回 1。 */
    public static int sampleSize(int w, int h, int targetLong) {
        int longest = Math.max(w, h);
        int s = 1;
        while (longest / (s * 2) >= targetLong) s *= 2;
        return s;
    }

    /** 等比缩放后的尺寸：长边压到 maxLong，短图不放大。返回 {w, h}。 */
    public static int[] scaledSize(int w, int h, int maxLong) {
        int longest = Math.max(w, h);
        if (longest <= maxLong || longest <= 0) return new int[]{w, h};
        double r = (double) maxLong / longest;
        return new int[]{Math.max(1, (int) Math.round(w * r)),
                Math.max(1, (int) Math.round(h * r))};
    }

    /** 质量阶梯的下一档；已是最后一档返回 -1（阶梯走完）。 */
    public static int nextQuality(int q) {
        for (int i = 0; i < QUALITY_LADDER.length - 1; i++) {
            if (QUALITY_LADDER[i] == q) return QUALITY_LADDER[i + 1];
        }
        return -1;
    }

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------- 实际压缩（Android 位图，后台线程调用） ----------------
    /** 解码失败/损坏/非图片抛 Exception，由调用方按「读不了」处理（不静默）。 */
    public static Out compress(InputStream in) throws Exception {
        byte[] raw = Supa.readAllBytes(in);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new Exception("not an image");
        }
        int orientation = readOrientation(raw);
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_LONG);
        Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length, opt);
        if (bmp == null) throw new Exception("decode failed");
        bmp = rotate(bmp, orientation);
        Out out = new Out();
        out.full = encodeLadder(bmp, MAX_LONG);
        if (out.full.length > MAX_BYTES) {
            // 阶梯走完仍超：长边降到 1280、质量 75 重来（设计稿 3.4.2 第二档）
            byte[] smaller = encodeJpeg(bmp, FALLBACK_LONG, 75);
            if (smaller.length < out.full.length) out.full = smaller;
        }
        out.overLimit = out.full.length > MAX_BYTES;
        out.thumb = encodeJpeg(bmp, THUMB_LONG, 75);
        int[] sz = scaledSize(bmp.getWidth(), bmp.getHeight(), MAX_LONG);
        // 大图实际尺寸以编码产物为准回读（阶梯可能降到 1280）
        BitmapFactory.Options fb = new BitmapFactory.Options();
        fb.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(out.full, 0, out.full.length, fb);
        out.w = fb.outWidth > 0 ? fb.outWidth : sz[0];
        out.h = fb.outHeight > 0 ? fb.outHeight : sz[1];
        out.hash = sha256Hex(out.full);
        bmp.recycle();
        return out;
    }

    /** 从已压缩大图字节生成缩略图（下载到大图、本地缺缩略图时补生成）。 */
    public static byte[] makeThumb(byte[] fullJpeg) throws Exception {
        Bitmap bmp = BitmapFactory.decodeByteArray(fullJpeg, 0, fullJpeg.length);
        if (bmp == null) throw new Exception("decode failed");
        byte[] t = encodeJpeg(bmp, THUMB_LONG, 75);
        bmp.recycle();
        return t;
    }

    private static byte[] encodeLadder(Bitmap bmp, int maxLong) {
        byte[] best = null;
        for (int q : QUALITY_LADDER) {
            byte[] cur = encodeJpeg(bmp, maxLong, q);
            best = cur;
            if (cur.length <= MAX_BYTES) break;
        }
        return best;
    }

    private static byte[] encodeJpeg(Bitmap bmp, int maxLong, int quality) {
        int[] sz = scaledSize(bmp.getWidth(), bmp.getHeight(), maxLong);
        Bitmap use = bmp;
        if (sz[0] != bmp.getWidth() || sz[1] != bmp.getHeight()) {
            use = Bitmap.createScaledBitmap(bmp, sz[0], sz[1], true);
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        use.compress(Bitmap.CompressFormat.JPEG, quality, bos);
        if (use != bmp) use.recycle();
        return bos.toByteArray();
    }

    private static int readOrientation(byte[] raw) {
        try {
            ExifInterface ex = new ExifInterface(new ByteArrayInputStream(raw));
            return ex.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);
        } catch (Exception e) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    private static Bitmap rotate(Bitmap bmp, int orientation) {
        int deg;
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90: deg = 90; break;
            case ExifInterface.ORIENTATION_ROTATE_180: deg = 180; break;
            case ExifInterface.ORIENTATION_ROTATE_270: deg = 270; break;
            default: return bmp;
        }
        Matrix m = new Matrix();
        m.postRotate(deg);
        Bitmap out = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        if (out != bmp) bmp.recycle();
        return out;
    }
}
