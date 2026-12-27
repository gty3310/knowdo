package com.ti.tasktimer;

import android.content.Context;

/**
 * Supabase Storage 实现（issue #25，标记 sb）：私有桶 zhi-photos，只用用户 JWT
 * ＋RLS（路径首段＝用户 id）。二进制收发走 Supa 的 Storage 底座（3.9）。
 */
public final class SupabaseStorageBackend implements PhotoBackend {
    public static final String MARKER = "sb";
    public static final String BUCKET = "zhi-photos";

    private final Context app;

    SupabaseStorageBackend(Context c) { this.app = c.getApplicationContext(); }

    @Override public String marker() { return MARKER; }

    @Override public void put(String rel, byte[] data, String mime) throws Supa.Err {
        try {
            Supa.storagePut(app, BUCKET, rel, data, mime, true);
        } catch (Supa.Err e) {
            throw e;
        } catch (Exception e) {
            throw new Supa.Err(new java.io.IOException(e));
        }
    }

    @Override public byte[] get(String rel) throws Supa.Err {
        try {
            return Supa.storageGet(app, BUCKET, rel);
        } catch (Supa.Err e) {
            throw e;
        } catch (Exception e) {
            throw new Supa.Err(new java.io.IOException(e));
        }
    }

    @Override public void delete(String rel) throws Supa.Err {
        try {
            Supa.storageDelete(app, BUCKET, rel);
        } catch (Supa.Err e) {
            throw e;
        } catch (Exception e) {
            throw new Supa.Err(new java.io.IOException(e));
        }
    }
}
