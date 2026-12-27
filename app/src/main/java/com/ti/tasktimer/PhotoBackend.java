package com.ti.tasktimer;

/**
 * 照片存储后端接口（issue #25）：照片表只存「相对路径＋后端标记」，读写一律经
 * 本接口。当前实现 SupabaseStorageBackend（标记 sb）；日后迁 Cloudflare R2 时
 * 新增一个实现即可，表结构、路径、同步协议、UI 都不动（迁移路径见设计稿 3.8）。
 * 后端只认相对路径，不知道照片表、不知道条目归属。失败统一抛 Supa.Err
 * （network=true 表示没连上，status>0 是服务端返回码）。全部方法阻塞 IO，
 * 只能在后台线程调用。
 */
public interface PhotoBackend {
    /** 后端标记，写进 zhi_photos.backend（如 "sb"、日后的 "r2"）。 */
    String marker();

    /** 上传/覆盖相对路径 rel 处的对象（重跑覆盖同一对象，不产生重复）。 */
    void put(String rel, byte[] data, String mime) throws Supa.Err;

    /** 下载相对路径 rel 处的对象；不存在抛 Err(404)。 */
    byte[] get(String rel) throws Supa.Err;

    /** 删除相对路径 rel 处的对象；不存在视为已删，不抛。 */
    void delete(String rel) throws Supa.Err;
}
