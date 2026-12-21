package com.wanyu.ime;

import android.content.Context;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.zip.GZIPInputStream;

/** 轻量网络工具：文本读取、文件下载、sha256。 */
public final class Net {

    public interface Progress {
        void onProgress(long done, long total);
    }

    public static String getText(String url, int timeout) throws IOException {
        byte[] b = getBytes(url, timeout);
        return new String(b, "UTF-8");
    }

    public static byte[] getBytes(String url, int timeout) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(timeout);
            conn.setReadTimeout(timeout);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "WanYuIME");
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return out.toByteArray();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** 多源取文本：按顺序尝试，返回首个成功结果；全失败抛出最后一个错误。 */
    public static String getTextFrom(String[] urls, int timeout) throws IOException {
        IOException last = null;
        for (int i = 0; i < urls.length; i++) {
            if (urls[i] == null || urls[i].length() == 0) continue;
            try {
                String t = getText(urls[i], timeout);
                if (t != null && t.length() > 0) return t;
                last = new IOException("空响应 " + host(urls[i]));
            } catch (IOException e) {
                last = new IOException(e.getMessage() + " @ " + host(urls[i]));
            }
        }
        throw last == null ? new IOException("没有可用下载源") : last;
    }

    /** 多源下载：任一源成功且校验通过即返回。 */
    public static boolean downloadFrom(String[] urls, File dst, String sha256, Progress cb) throws IOException {
        IOException last = null;
        for (int i = 0; i < urls.length; i++) {
            if (urls[i] == null || urls[i].length() == 0) continue;
            try {
                return download(urls[i], dst, sha256, cb);
            } catch (IOException e) {
                last = new IOException(e.getMessage() + " @ " + host(urls[i]));
            }
        }
        throw last == null ? new IOException("没有可用下载源") : last;
    }

    private static String host(String url) {
        try {
            return new URL(url).getHost();
        } catch (Exception e) {
            return url;
        }
    }

    /** 下载到本地，成功返回 true；会校验 sha256（若提供）。 */
    public static boolean download(String url, File dst, String sha256, Progress cb) throws IOException {
        File tmp = new File(dst.getAbsolutePath() + ".part");
        File dir = dst.getParentFile();
        if (dir != null && !dir.exists()) dir.mkdirs();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("User-Agent", "WanYuIME");
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            long total = conn.getContentLength();
            InputStream in = conn.getInputStream();
            OutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[16384];
            long done = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (cb != null) cb.onProgress(done, total);
            }
            out.flush();
            out.close();
            in.close();
            if (sha256 != null && sha256.length() > 0) {
                String got = sha256(tmp);
                if (!got.equalsIgnoreCase(sha256)) {
                    tmp.delete();
                    throw new IOException("校验失败");
                }
            }
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("保存失败");
            return true;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static String sha256(File f) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            InputStream in = new FileInputStream(f);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            in.close();
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** 判断 URL 是否可用（用于下载源回退）。 */
    public static boolean reachable(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "WanYuIME");
            conn.setRequestProperty("Range", "bytes=0-1");
            int code = conn.getResponseCode();
            return code == 200 || code == 206;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** 读取 gzip 文本资源（assets）。 */
    public static BufferedReader gzipReader(Context c, String asset) throws IOException {
        InputStream in = c.getAssets().open(asset);
        return new BufferedReader(new InputStreamReader(new GZIPInputStream(in), "UTF-8"), 8192);
    }

    private Net() {}
}
