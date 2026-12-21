package com.wanyu.ime;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** 读取 GitHub 上的 update.json（与米游社手表版相同的更新方案）。 */
public final class UpdateChecker {

    public interface Callback {
        void onResult(Info info, String error);
    }

    public static final class Info {
        public int versionCode;
        public String versionName = "";
        public String apkUrlDoubao = "";
        public String apkUrlGithub = "";
        public String notes = "";
        public long size;
        public String sha256 = "";
    }

    public static void check(final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                Info info = null;
                String err = null;
                try {
                    info = loadSync();
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final Info fi = info;
                final String fe = err;
                if (cb != null) cb.onResult(fi, fe);
            }
        }, "update").start();
    }

    public static Info loadSync() throws Exception {
        String body = null;
        Exception first = null;
        String[] urls = new String[]{
                App.API + "update.json?ref=main",
                App.JSD + "update.json",
                App.RAW + "update.json?t=" + System.currentTimeMillis()
        };
        // 几个源都可能被缓存住，取回来都解析一遍，挑 versionCode 最大的
        int bestCode = -1;
        for (int i = 0; i < urls.length; i++) {
            try {
                String t = fetch(urls[i], "application/vnd.github.raw+json");
                if (t == null || !t.trim().startsWith("{")) continue;
                int code = new JSONObject(t).optInt("versionCode", 0);
                if (code > bestCode) {
                    bestCode = code;
                    body = t;
                }
            } catch (Exception e) {
                if (first == null) first = e;
            }
        }
        if (body == null) {
            if (first != null) throw first;
            throw new IOException("update.json 获取失败");
        }
        JSONObject o = new JSONObject(body);
        Info info = new Info();
        info.versionCode = o.optInt("versionCode", 0);
        info.versionName = o.optString("versionName", "");
        info.apkUrlDoubao = o.optString("apkUrlDoubao", o.optString("apkUrl", ""));
        info.apkUrlGithub = o.optString("apkUrlGithub", o.optString("apkUrl", ""));
        info.notes = o.optString("notes", "");
        info.size = o.optLong("size", 0);
        info.sha256 = o.optString("sha256", "");
        if (info.versionCode <= 0 || info.versionName.length() == 0
                || (info.apkUrlDoubao.length() == 0 && info.apkUrlGithub.length() == 0)) {
            throw new IOException("update.json 字段不完整");
        }
        return info;
    }

    private static String fetch(String url, String accept) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", accept);
            conn.setRequestProperty("User-Agent", "WanYuIME-Update");
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("GitHub HTTP " + code);
            InputStream in = conn.getInputStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            br.close();
            return sb.toString();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private UpdateChecker() {}
}
