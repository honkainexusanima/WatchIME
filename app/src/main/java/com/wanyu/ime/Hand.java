package com.wanyu.ime;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.zip.GZIPInputStream;

/** 手写识别：把笔迹栅格化成 16×16 灰度图，和模板做余弦相似度取前几名。 */
public final class Hand {

    private static final int G = 16;
    private static final int N = G * G;

    private static Hand inst;

    private final String[] chars;
    private final byte[] bits;
    private final float[] norms;
    private final float[] means;

    private Hand(String[] chars, byte[] bits) {
        this.chars = chars;
        this.bits = bits;
        this.norms = new float[chars.length];
        this.means = new float[chars.length];
        // 去掉均值再算模长：稀疏笔画和满格大字才比得准
        for (int i = 0; i < chars.length; i++) {
            int base = i * (N / 2);
            float mean = 0;
            for (int k = 0; k < N / 2; k++) {
                int b = bits[base + k] & 0xff;
                mean += (b & 0x0f) + ((b >> 4) & 0x0f);
            }
            mean /= N;
            float sum = 0;
            for (int k = 0; k < N / 2; k++) {
                int b = bits[base + k] & 0xff;
                float lo = (b & 0x0f) - mean, hi = ((b >> 4) & 0x0f) - mean;
                sum += lo * lo + hi * hi;
            }
            means[i] = mean;
            norms[i] = (float) Math.sqrt(sum);
        }
    }

    public static File file(Context c) {
        return new File(c.getFilesDir(), "codes/hand.pack.gz");
    }

    public static boolean installed(Context c) {
        return file(c).exists();
    }

    public static synchronized Hand get(Context c) {
        if (inst == null) {
            File f = file(c);
            if (!f.exists()) return null;
            try {
                inst = load(f);
            } catch (Exception e) {
                Log.w("WanYuHand", "load", e);
                return null;
            }
        }
        return inst;
    }

    public static void drop() {
        inst = null;
    }

    private static Hand load(File f) throws Exception {
        InputStream in = new GZIPInputStream(new java.io.FileInputStream(f), 16384);
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 20);
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        byte[] all = bo.toByteArray();
        ArrayList<String> cs = new ArrayList<String>(10000);
        ArrayList<byte[]> bs = new ArrayList<byte[]>(10000);
        int p = 0;
        while (p < all.length) {
            int len = all[p] & 0xff;
            p++;
            if (p + len + N / 2 > all.length) break;
            String ch = new String(all, p, len, "UTF-8");
            p += len;
            byte[] row = new byte[N / 2];
            System.arraycopy(all, p, row, 0, N / 2);
            p += N / 2;
            cs.add(ch);
            bs.add(row);
        }
        byte[] bits = new byte[cs.size() * (N / 2)];
        for (int i = 0; i < bs.size(); i++) System.arraycopy(bs.get(i), 0, bits, i * (N / 2), N / 2);
        return new Hand(cs.toArray(new String[0]), bits);
    }

    public int size() {
        return chars.length;
    }

    /** 笔迹栅格化：和打包脚本里的算法保持一致。 */
    public static float[] grid(ArrayList<float[]> strokes) {
        float[] out = new float[N];
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < strokes.size(); i++) {
            float[] st = strokes.get(i);
            for (int k = 0; k + 1 < st.length; k += 2) {
                if (st[k] < x0) x0 = st[k];
                if (st[k] > x1) x1 = st[k];
                if (st[k + 1] < y0) y0 = st[k + 1];
                if (st[k + 1] > y1) y1 = st[k + 1];
            }
        }
        if (x0 > x1) return out;
        float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f;
        float s = Math.max(Math.max(x1 - x0, y1 - y0), 1f);
        for (int i = 0; i < strokes.size(); i++) {
            float[] st = strokes.get(i);
            int pts = st.length / 2;
            if (pts < 2) continue;
            for (int k = 0; k + 3 < st.length; k += 2) {
                float ax = (st[k] - cx) / s + 0.5f, ay = (st[k + 1] - cy) / s + 0.5f;
                float bx = (st[k + 2] - cx) / s + 0.5f, by = (st[k + 3] - cy) / s + 0.5f;
                for (int t = 0; t < 6; t++) {
                    float u = t / 5f;
                    float x = ax + (bx - ax) * u, y = ay + (by - ay) * u;
                    if (x < 0 || x >= 1 || y < 0 || y >= 1) continue;
                    int gx = (int) (y * G), gy = (int) (x * G);
                    if (gx >= 0 && gx < G && gy >= 0 && gy < G) out[gx * G + gy] += 1f;
                }
            }
        }
        // 3×3 高斯模糊
        float[] blur = new float[N];
        int[][] k3 = {{1, 2, 1}, {2, 4, 2}, {1, 2, 1}};
        for (int r = 0; r < G; r++) {
            for (int c = 0; c < G; c++) {
                float acc = 0;
                for (int dr = -1; dr <= 1; dr++) {
                    for (int dc = -1; dc <= 1; dc++) {
                        int rr = r + dr, cc = c + dc;
                        if (rr < 0 || rr >= G || cc < 0 || cc >= G) continue;
                        acc += out[rr * G + cc] * k3[dr + 1][dc + 1];
                    }
                }
                blur[r * G + c] = acc / 16f;
            }
        }
        float max = 0;
        for (int i = 0; i < N; i++) if (blur[i] > max) max = blur[i];
        if (max <= 0) return blur;
        for (int i = 0; i < N; i++) {
            float v = blur[i] / max;
            if (v < 0.10f) v = 0;
            out[i] = Math.round(v * 15f);
        }
        return out;
    }

    /** 识别：返回按相似度排序的候选字。 */
    public String[] recognize(ArrayList<float[]> strokes, int limit) {
        float[] q = grid(strokes);
        float qm = 0;
        for (int i = 0; i < N; i++) qm += q[i];
        qm /= N;
        float qn = 0;
        for (int i = 0; i < N; i++) {
            q[i] -= qm;
            qn += q[i] * q[i];
        }
        qn = (float) Math.sqrt(qn);
        if (qn <= 0) return new String[0];
        int m = Math.min(limit, 12);
        float[] best = new float[m];
        int[] bi = new int[m];
        int cnt = 0;
        for (int i = 0; i < chars.length; i++) {
            float nb = norms[i];
            if (nb <= 0) continue;
            int base = i * (N / 2);
            float m2 = means[i];
            float dot = 0;
            for (int k = 0; k < N / 2; k++) {
                int b = bits[base + k] & 0xff;
                dot += q[k * 2] * ((b & 0x0f) - m2) + q[k * 2 + 1] * (((b >> 4) & 0x0f) - m2);
            }
            float sc = dot / (qn * nb);
            if (cnt < m) {
                int pos = cnt;
                while (pos > 0 && best[pos - 1] < sc) {
                    best[pos] = best[pos - 1];
                    bi[pos] = bi[pos - 1];
                    pos--;
                }
                best[pos] = sc;
                bi[pos] = i;
                cnt++;
            } else if (sc > best[m - 1]) {
                int pos = m - 1;
                while (pos > 0 && best[pos - 1] < sc) {
                    best[pos] = best[pos - 1];
                    bi[pos] = bi[pos - 1];
                    pos--;
                }
                best[pos] = sc;
                bi[pos] = i;
            }
        }
        String[] out = new String[cnt];
        for (int i = 0; i < cnt; i++) out[i] = chars[bi[i]];
        return out;
    }
}
