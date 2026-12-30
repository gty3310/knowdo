package com.ti.tasktimer;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 「上网」积木调云端函数 web-lookup（supabase/functions/web-lookup）。只发种类和要查的那几个字。
 * 要登录；次数上限在云端算。
 */
final class XinfaWeb {

    interface Done {
        /** text 为 null＝没查成，why 是原因。 */
        void on(String text, String why);
    }

    private XinfaWeb() {}

    static void lookup(Context c, final String kind, final String q, final Done done) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            HttpURLConnection con = null;
            try {
                String token = Supa.accessToken(app);
                if (token == null) {
                    done.on(null, "not_signed_in");
                    return;
                }
                con = (HttpURLConnection) new URL(Supa.BASE + "/functions/v1/web-lookup").openConnection();
                con.setRequestMethod("POST");
                con.setConnectTimeout(10_000);
                con.setReadTimeout(30_000);
                con.setRequestProperty("apikey", SupaSecrets.PUBLISHABLE_KEY);
                con.setRequestProperty("Authorization", "Bearer " + token);
                con.setRequestProperty("Content-Type", "application/json");
                con.setDoOutput(true);
                try (OutputStream out = con.getOutputStream()) {
                    out.write(new JSONObject().put("kind", kind).put("q", q).toString()
                            .getBytes(StandardCharsets.UTF_8));
                }
                int status = con.getResponseCode();
                InputStream in = status < 400 ? con.getInputStream() : con.getErrorStream();
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                if (in != null) {
                    byte[] b = new byte[4096];
                    for (int n; (n = in.read(b)) > 0 && buf.size() < 64 * 1024; ) buf.write(b, 0, n);
                    in.close();
                }
                JSONObject r = new JSONObject(new String(buf.toByteArray(), StandardCharsets.UTF_8));
                if (status == 200 && r.optBoolean("ok", false)) done.on(r.optString("text", ""), null);
                else done.on(null, r.optString("reason", "web_" + status));
            } catch (Exception e) {
                done.on(null, "web_offline");
            } finally {
                if (con != null) con.disconnect();
            }
        }).start();
    }
}
