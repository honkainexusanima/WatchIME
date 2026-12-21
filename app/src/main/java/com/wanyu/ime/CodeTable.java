package com.wanyu.ime;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.zip.GZIPInputStream;

/** 形码输入法码表：五笔、仓颉等，从 files/codes/*.pack.gz 读取，按编码前缀取候选。 */
public final class CodeTable {

    public final String id;
    public final String name;
    private final String[] code;
    private final String[] word;
    private final int[] freq;

    private static final HashMap<String, CodeTable> cache = new HashMap<String, CodeTable>();

    private CodeTable(String id, String name, String[] code, String[] word, int[] freq) {
        this.id = id;
        this.name = name;
        this.code = code;
        this.word = word;
        this.freq = freq;
    }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "codes");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File fileFor(Context c, String id) {
        return new File(dir(c), id + ".pack.gz");
    }

    public static boolean installed(Context c, String id) {
        return "none".equals(id) ? false : fileFor(c, id).exists();
    }

    public static void drop(String id) {
        synchronized (cache) {
            cache.remove(id);
        }
    }

    public static synchronized CodeTable get(Context c, String id) {
        if (id == null) return null;
        CodeTable t;
        synchronized (cache) {
            t = cache.get(id);
        }
        if (t != null) return t;
        File f = fileFor(c, id);
        if (!f.exists()) return null;
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(new java.io.FileInputStream(f), 16384), "UTF-8"), 32768);
            ArrayList<String> codes = new ArrayList<String>(90000);
            ArrayList<String> words = new ArrayList<String>(90000);
            ArrayList<Integer> fs = new ArrayList<Integer>(90000);
            String line;
            while ((line = br.readLine()) != null) {
                int a = line.indexOf('\t');
                if (a <= 0) continue;
                int b = line.indexOf('\t', a + 1);
                if (b <= a) continue;
                codes.add(line.substring(0, a));
                words.add(line.substring(a + 1, b));
                int v = 1;
                try {
                    v = Integer.parseInt(line.substring(b + 1));
                } catch (Exception ignored) {
                }
                fs.add(Integer.valueOf(v));
            }
            br.close();
            String[] ca = codes.toArray(new String[0]);
            String[] wa = words.toArray(new String[0]);
            int[] fa = new int[ca.length];
            for (int i = 0; i < fa.length; i++) fa[i] = fs.get(i).intValue();
            t = new CodeTable(id, nameOf(id), ca, wa, fa);
            synchronized (cache) {
                cache.put(id, t);
            }
            return t;
        } catch (Exception e) {
            Log.w("WanYuCode", "load " + id, e);
            return null;
        }
    }

    public static String nameOf(String id) {
        if ("wubi86".equals(id)) return "五笔";
        if ("cangjie5".equals(id)) return "仓颉";
        return id;
    }

    public int size() {
        return word.length;
    }

    private int lowerBound(String key) {
        int lo = 0, hi = code.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (code[mid].compareTo(key) < 0) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    /** 编码前缀候选，按词频取前 limit 条；编码完全相同的排最前。 */
    public ArrayList<String> query(String prefix, int limit) {
        ArrayList<String> out = new ArrayList<String>(limit);
        if (prefix == null || prefix.length() == 0) return out;
        int[] idx = new int[limit];
        int n = 0;
        for (int i = lowerBound(prefix); i < code.length; i++) {
            String c = code[i];
            if (!c.startsWith(prefix)) break;
            if (n >= limit && freq[i] <= freq[idx[n - 1]]) continue;
            int pos = n;
            while (pos > 0 && freq[idx[pos - 1]] < freq[i]) pos--;
            if (pos >= limit) continue;
            int last = Math.min(n, limit - 1);
            for (int k = last; k > pos; k--) idx[k] = idx[k - 1];
            idx[pos] = i;
            if (n < limit) n++;
        }
        for (int i = 0; i < n; i++) {
            String w = word[idx[i]];
            if (!out.contains(w)) out.add(w);
        }
        return out;
    }

    /** 编码是否完整（4 码全码或已有唯一候选），用来决定要不要自动上屏。 */
    public boolean isFullCode(String prefix) {
        return prefix != null && prefix.length() >= 4;
    }
}
