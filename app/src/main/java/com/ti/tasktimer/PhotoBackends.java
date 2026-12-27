package com.ti.tasktimer;

import android.content.Context;

/**
 * 按标记取照片存储后端（issue #25）。未知标记抛明确异常——绝不静默退回某个
 * 后端把图读错地方（设计稿 3.1：PhotoBackends 的纪律）。
 */
public final class PhotoBackends {
    private PhotoBackends() { }

    public static PhotoBackend forMarker(Context c, String marker) {
        if (SupabaseStorageBackend.MARKER.equals(marker)) {
            return new SupabaseStorageBackend(c);
        }
        throw new IllegalStateException("未知照片存储后端标记：" + marker);
    }

    /** 新上传用的后端（本版恒为 sb；迁 R2 时只改这一处，见设计稿 3.8）。 */
    public static PhotoBackend forNewUploads(Context c) {
        return new SupabaseStorageBackend(c);
    }
}
