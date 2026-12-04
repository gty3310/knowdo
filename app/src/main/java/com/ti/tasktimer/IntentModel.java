package com.ti.tasktimer;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.io.File;

/**
 * 离线意图小模型的分发口径（v2.21.0）：模型不进安装包，走既有
 * ModelManager 资源通道（Gitee knowdo-resources 清单＋分片＋整文件
 * md5 校验，与黄色识别/语义模型同一条路），id＝intent-llm。
 * 本类在其上加三件：仅 Wi-Fi 才许下载（1.1GB 级别，移动网络直接拒）、
 * 就绪判断与主文件定位、删除走 ModelManager.delete（可删可重下，
 * 模型管理页 ModelActivity 按清单通用列出，本条目自动在列）。
 *
 * 校验口径说明：资源通道既有口径是整文件 md5（清单登记），本模型
 * 同样登记 md5；GGUF 的 SHA-256 指纹另记在发版报告里供人工核对。
 */
public final class IntentModel {
    public static final long EXPECTED_SIZE = 1117320736L;

    private IntentModel() { }

    public static boolean isReady(Context c) {
        return ModelManager.isReady(c, ModelManager.ID_INTENT);
    }

    /** 模型主文件；未就绪返回 null。 */
    public static File modelFile(Context c) {
        ModelManager.Model m = ModelManager.find(c, ModelManager.ID_INTENT);
        if (m == null || !ModelManager.isReady(c, m)) return null;
        return ModelManager.mainFile(c, m);
    }

    public static boolean isWifi(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities cap = cm.getNetworkCapabilities(n);
            return cap != null && cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isOnline(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities cap = cm.getNetworkCapabilities(n);
            return cap != null && cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 下载意图模型（后台线程调）：非 Wi-Fi 直接拒绝；其余走
     * ModelManager.download（清单强刷、分片、整件校验、就绪标记）。
     */
    public static boolean download(Context c, ModelManager.Progress progress, String[] err) {
        if (!isWifi(c)) {
            if (err != null) err[0] = Strings.en()
                    ? "Wi-Fi only for this 1.1 GB model"
                    : "这个模型有 1.1GB，只在 Wi-Fi 下下载";
            return false;
        }
        ModelManager.Model m = ModelManager.find(c, ModelManager.ID_INTENT);
        if (m == null) {
            // 清单里还没有这条（服务端未上架）：现拉一次清单再找
            ModelManager.manifest(c, true);
            m = ModelManager.find(c, ModelManager.ID_INTENT);
        }
        if (m == null) {
            if (err != null) err[0] = Strings.en()
                    ? "The intent model is not on the download list yet"
                    : "下载清单里还没有这个模型";
            return false;
        }
        return ModelManager.download(c, m, progress, err);
    }

    public static void delete(Context c) {
        ModelManager.delete(c, ModelManager.ID_INTENT);
    }
}
