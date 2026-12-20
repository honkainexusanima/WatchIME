package com.wanyu.ime;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** 拼音词库引擎：前缀检索、音节切分、繁简转换、联想与用户词。 */
public final class Dict {

    private static final String TAG = "WanYuDict";
    private static volatile Dict inst;

    public static Dict get(Context c) {
        if (inst == null) {
            synchronized (Dict.class) {
                if (inst == null) inst = new Dict(c.getApplicationContext());
            }
        }
        return inst;
    }

    private final Context ctx;
    public volatile boolean ready = false;
    public volatile String error = null;

    private String[] py = new String[0];
    private String[] word = new String[0];
    private int[] freq = new int[0];
    private boolean[] rare = new boolean[0];

    private final HashSet<String> syllables = new HashSet<String>();
    private final HashMap<Character, int[]> byFirst = new HashMap<Character, int[]>();
    private final HashMap<Character, String> charPy = new HashMap<Character, String>();
    private final HashMap<Character, Character> t2s = new HashMap<Character, Character>();
    private final HashMap<String, String> tsp = new HashMap<String, String>();
    private final HashMap<String, String> pool = new HashMap<String, String>();

    private final ArrayList<UserWord> user = new ArrayList<UserWord>();
    private final HashSet<String> userSet = new HashSet<String>();
    private final HashMap<String, Integer> bigram = new HashMap<String, Integer>();
    private final ArrayList<String> recent = new ArrayList<String>();

    public static final class UserWord {
        public String py;
        public String text;
        public int freq;

        UserWord(String p, String t, int f) {
            py = p;
            text = t;
            freq = f;
        }
    }

    private Dict(Context c) {
        ctx = c;
        loadUser();
        loadBigram();
        new Thread(new Runnable() {
            public void run() {
                try {
                    load();
                    ready = true;
                } catch (Throwable e) {
                    error = e.toString();
                    Log.w(TAG, "load failed", e);
                }
            }
        }, "dict-load").start();
    }

    private void load() throws Exception {
        long t0 = System.currentTimeMillis();
        ArrayList<String> lpy = new ArrayList<String>(200000);
        ArrayList<String> lw = new ArrayList<String>(200000);
        ArrayList<Integer> lf = new ArrayList<Integer>(200000);
        ArrayList<Boolean> lr = new ArrayList<Boolean>(200000);
        BufferedReader br = Net.gzipReader(ctx, "py.idx.gz");
        String line;
        while ((line = br.readLine()) != null) {
            int a = line.indexOf('\t');
            if (a <= 0) continue;
            int b = line.indexOf('\t', a + 1);
            int d = line.indexOf('\t', b + 1);
            if (b < 0 || d < 0) continue;
            String p = line.substring(0, a);
            String w = line.substring(a + 1, b);
            int f;
            try {
                f = Integer.parseInt(line.substring(b + 1, d));
            } catch (Exception e) {
                f = 0;
            }
            boolean r = "1".equals(line.substring(d + 1));
            String pooled = pool.get(p);
            if (pooled == null) {
                pool.put(p, p);
                pooled = p;
            }
            lpy.add(pooled);
            lw.add(w);
            lf.add(f);
            lr.add(r);
            if (w.length() == 1) syllables.add(p);
        }
        br.close();
        int n = lpy.size();
        py = new String[n];
        word = new String[n];
        freq = new int[n];
        rare = new boolean[n];
        for (int i = 0; i < n; i++) {
            py[i] = lpy.get(i);
            word[i] = lw.get(i);
            freq[i] = lf.get(i);
            rare[i] = lr.get(i);
        }

        HashMap<Character, ArrayList<Integer>> tmp = new HashMap<Character, ArrayList<Integer>>();
        for (int i = 0; i < n; i++) {
            char ch = word[i].charAt(0);
            ArrayList<Integer> l = tmp.get(ch);
            if (l == null) {
                l = new ArrayList<Integer>(8);
                tmp.put(ch, l);
            }
            if (l.size() < 120) l.add(i);
        }
        for (HashMap.Entry<Character, ArrayList<Integer>> e : tmp.entrySet()) {
            ArrayList<Integer> l = e.getValue();
            int[] arr = new int[l.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = l.get(i);
            byFirst.put(e.getKey(), arr);
        }
        tmp.clear();

        loadCharPy();
        loadTrad();
        Log.i(TAG, "dict ready " + n + " in " + (System.currentTimeMillis() - t0) + "ms");
    }

    private void loadCharPy() {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(ctx.getAssets().open("charpy.txt"), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t == 1) charPy.put(line.charAt(0), line.substring(2));
            }
            br.close();
        } catch (Exception e) {
            Log.w(TAG, "charpy", e);
        }
    }

    private void loadTrad() {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(ctx.getAssets().open("ts.txt"), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t == 1) t2s.put(line.charAt(0), line.charAt(2));
            }
            br.close();
            br = new BufferedReader(new InputStreamReader(ctx.getAssets().open("tsp.txt"), "UTF-8"));
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) tsp.put(line.substring(0, t), line.substring(t + 1));
            }
            br.close();
        } catch (Exception e) {
            Log.w(TAG, "trad", e);
        }
    }

    private int lowerBound(String key) {
        int lo = 0, hi = py.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (py[mid].compareTo(key) < 0) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    /** 前缀候选。 */
    public List<String> query(String raw, boolean rareOn) {
        ArrayList<String> out = new ArrayList<String>(48);
        if (raw == null) return out;
        String input = raw.toLowerCase().replace("'", "");
        if (input.length() == 0) return out;
        if (!ready) return out;

        // 用户词优先
        for (int i = 0; i < user.size(); i++) {
            UserWord u = user.get(i);
            if (u.py.startsWith(input) && !out.contains(u.text)) out.add(u.text);
            if (out.size() >= 8) break;
        }

        // 同音整词优先，其次前缀词，最后生僻字
        int lo = lowerBound(input);
        ArrayList<Integer> exact = new ArrayList<Integer>(64);
        ArrayList<Integer> pref = new ArrayList<Integer>(256);
        ArrayList<Integer> rareIdx = new ArrayList<Integer>(32);
        int cap = 0;
        for (int i = lo; i < py.length && cap < 1500; i++) {
            if (!py[i].startsWith(input)) break;
            cap++;
            if (rare[i]) {
                if (rareOn) rareIdx.add(i);
                continue;
            }
            if (freq[i] <= 0) continue;
            if (py[i].equals(input)) exact.add(i);
            else pref.add(i);
        }
        java.util.Comparator<Integer> byFreq = new java.util.Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                return freq[b] - freq[a];
            }
        };
        java.util.Collections.sort(exact, byFreq);
        java.util.Collections.sort(pref, byFreq);
        int commonCap = rareOn ? 68 : 80;
        for (int i = 0; i < exact.size() && out.size() < commonCap; i++) {
            String w = word[exact.get(i)];
            if (!out.contains(w)) out.add(w);
        }
        for (int i = 0; i < pref.size() && out.size() < commonCap; i++) {
            String w = word[pref.get(i)];
            if (!out.contains(w)) out.add(w);
        }
        for (int i = 0; i < rareIdx.size() && i < 12 && out.size() < 80; i++) {
            String w = word[rareIdx.get(i)];
            if (!out.contains(w)) out.add(w);
        }

        // 组合切分：仅在没有词库候选时兜底
        if (out.isEmpty()) {
            combine(input, out, rareOn);
        }
        if (out.size() > 80) return new ArrayList<String>(out.subList(0, 80));
        return out;
    }

    private void combine(String input, ArrayList<String> out, boolean rareOn) {
        int n = input.length();
        int[] best = new int[n + 1];
        int[] cut = new int[n + 1];
        for (int i = 0; i <= n; i++) {
            best[i] = 99;
            cut[i] = 0;
        }
        best[n] = 0;
        for (int i = n - 1; i >= 0; i--) {
            for (int l = 1; l <= 6 && i + l <= n; l++) {
                String s = input.substring(i, i + l);
                if (!syllables.contains(s)) continue;
                if (best[i + l] + 1 < best[i]) {
                    best[i] = best[i + l] + 1;
                    cut[i] = l;
                }
            }
        }
        if (best[0] >= 99) return;
        ArrayList<ArrayList<String>> groups = new ArrayList<ArrayList<String>>();
        int p = 0;
        while (p < n) {
            int l = cut[p];
            if (l <= 0) return;
            groups.add(singleChars(input.substring(p, p + l), rareOn, 3));
            p += l;
        }
        if (groups.isEmpty()) return;
        // 组合前若干项
        ArrayList<String> built = new ArrayList<String>();
        built.add("");
        for (int g = 0; g < groups.size() && built.size() < 24; g++) {
            ArrayList<String> next = new ArrayList<String>();
            ArrayList<String> chs = groups.get(g);
            for (int i = 0; i < built.size() && next.size() < 24; i++) {
                for (int j = 0; j < chs.size() && next.size() < 24; j++) {
                    next.add(built.get(i) + chs.get(j));
                }
            }
            built = next;
        }
        for (int i = 0; i < built.size() && out.size() < 60; i++) {
            String s = built.get(i);
            if (s.length() > 0 && !out.contains(s)) out.add(s);
        }
    }

    private ArrayList<String> singleChars(String syllable, boolean rareOn, int max) {
        ArrayList<String> r = new ArrayList<String>(max);
        int lo = lowerBound(syllable);
        for (int i = lo; i < py.length && r.size() < max; i++) {
            if (!py[i].equals(syllable)) break;
            if (word[i].length() != 1) continue;
            if (rare[i] && !rareOn) continue;
            if (freq[i] <= 0 && !rareOn) continue;
            if (!r.contains(word[i])) r.add(word[i]);
        }
        return r;
    }

    /** 联想：基于上一词的用户二元组 + 同字接龙。 */
    public List<String> assoc(String last, boolean rareOn) {
        ArrayList<String> out = new ArrayList<String>(10);
        if (!ready) return out;
        if (last != null && last.length() > 0) {
            String tail = last.length() > 4 ? last.substring(last.length() - 4) : last;
            for (HashMap.Entry<String, Integer> e : bigram.entrySet()) {
                String k = e.getKey();
                int sep = k.indexOf('\u0001');
                if (sep <= 0) continue;
                if (k.substring(0, sep).equals(tail) && e.getValue() >= 1) {
                    String nx = k.substring(sep + 1);
                    if (!out.contains(nx)) out.add(nx);
                    if (out.size() >= 5) break;
                }
            }
            char ch = last.charAt(last.length() - 1);
            int[] idx = byFirst.get(ch);
            if (idx != null) {
                for (int i = 0; i < idx.length && out.size() < 9; i++) {
                    int k = idx[i];
                    if (rare[k] && !rareOn) continue;
                    if (freq[k] < 20) continue;
                    if (word[k].length() < 2) continue;
                    if (!out.contains(word[k])) out.add(word[k]);
                }
            }
        }
        for (int i = 0; i < recent.size() && out.size() < 10; i++) {
            if (!out.contains(recent.get(i))) out.add(recent.get(i));
        }
        return out;
    }

    public void learnPair(String prev, String cur) {
        if (prev == null || cur == null || prev.length() == 0 || cur.length() == 0) return;
        String a = prev.length() > 4 ? prev.substring(prev.length() - 4) : prev;
        String b = cur.length() > 4 ? cur.substring(0, 4) : cur;
        String key = a + "\u0001" + b;
        Integer old = bigram.get(key);
        bigram.put(key, old == null ? 1 : old + 1);
        recent.remove(b);
        recent.add(0, b);
        while (recent.size() > 24) recent.remove(recent.size() - 1);
        if (bigram.size() > 4000) saveBigram();
    }

    public void saveBigram() {
        new Thread(new Runnable() {
            public void run() {
                try {
                    File f = new File(ctx.getFilesDir(), "bigram.txt");
                    OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
                    for (HashMap.Entry<String, Integer> e : bigram.entrySet()) {
                        w.write(e.getKey().replace('\u0001', '\t') + "\t" + e.getValue() + "\n");
                    }
                    w.close();
                } catch (Exception e) {
                    Log.w(TAG, "save bigram", e);
                }
            }
        }).start();
    }

    private void loadBigram() {
        try {
            File f = new File(ctx.getFilesDir(), "bigram.txt");
            if (!f.exists()) return;
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length != 3) continue;
                try {
                    bigram.put(p[0] + "\u0001" + p[1], Integer.parseInt(p[2]));
                } catch (Exception ignored) {
                }
            }
            br.close();
        } catch (Exception e) {
            Log.w(TAG, "load bigram", e);
        }
    }

    public String pinyinOf(String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String p = charPy.get(c);
            if (p == null) return "";
            sb.append(p);
        }
        return sb.toString();
    }

    public String toTrad(String s) {
        if (s == null || s.length() == 0) return s;
        StringBuilder out = new StringBuilder(s.length() + 4);
        int i = 0;
        while (i < s.length()) {
            boolean matched = false;
            for (int l = Math.min(6, s.length() - i); l >= 2; l--) {
                String sub = s.substring(i, i + l);
                String t = tsp.get(sub);
                if (t != null) {
                    out.append(t);
                    i += l;
                    matched = true;
                    break;
                }
            }
            if (matched) continue;
            char c = s.charAt(i);
            Character t = t2s.get(c);
            out.append(t == null ? c : t.charValue());
            i++;
        }
        return out.toString();
    }

    public List<UserWord> userWords() {
        return user;
    }

    public void addUserWord(String text, String pyStr) {
        if (text == null || text.length() == 0) return;
        String p = pyStr;
        if (p == null || p.length() == 0) p = pinyinOf(text);
        if (p.length() == 0) return;
        if (userSet.contains(text)) return;
        user.add(new UserWord(p, text, 999));
        userSet.add(text);
        saveUser();
    }

    public void addUserWordAuto(String text) {
        addUserWord(text, pinyinOf(text));
    }

    public void removeUserWord(String text) {
        for (int i = user.size() - 1; i >= 0; i--) {
            if (user.get(i).text.equals(text)) user.remove(i);
        }
        userSet.remove(text);
        saveUser();
    }

    public void saveUser() {
        try {
            File f = new File(ctx.getFilesDir(), "user.txt");
            OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
            for (int i = 0; i < user.size(); i++) {
                UserWord u = user.get(i);
                w.write(u.py + "\t" + u.text + "\t" + u.freq + "\n");
            }
            w.close();
        } catch (Exception e) {
            Log.w(TAG, "save user", e);
        }
    }

    private void loadUser() {
        try {
            File f = new File(ctx.getFilesDir(), "user.txt");
            if (!f.exists()) return;
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 2) continue;
                int fr = 999;
                if (p.length > 2) {
                    try {
                        fr = Integer.parseInt(p[2]);
                    } catch (Exception ignored) {
                    }
                }
                user.add(new UserWord(p[0], p[1], fr));
                userSet.add(p[1]);
            }
            br.close();
        } catch (Exception e) {
            Log.w(TAG, "load user", e);
        }
    }

    /** 导入外部词库文本：每行「拼音\t词」或「词」。 */
    public int importWords(String content) {
        int added = 0;
        String[] lines = content.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].trim();
            if (l.length() == 0 || l.startsWith("#")) continue;
            String[] p = l.split("[\t, ]+");
            String w;
            String pyStr;
            if (p.length >= 2 && p[0].matches("[a-z]{1,30}")) {
                pyStr = p[0];
                w = p[1];
            } else {
                w = p[0];
                pyStr = pinyinOf(w);
            }
            if (pyStr.length() == 0 || w.length() == 0) continue;
            if (userSet.contains(w)) continue;
            user.add(new UserWord(pyStr, w, 500));
            userSet.add(w);
            added++;
        }
        saveUser();
        return added;
    }
}
