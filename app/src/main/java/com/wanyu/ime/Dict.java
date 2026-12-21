package com.wanyu.ime;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.zip.GZIPInputStream;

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

    private String[] initKey = new String[0];
    private int[] initIdx = new int[0];
    private final HashMap<Character, ArrayList<String>> initChars = new HashMap<Character, ArrayList<String>>();
    private final HashMap<Integer, Integer> charFreq = new HashMap<Integer, Integer>();

    private final HashSet<String> syllables = new HashSet<String>();
    private final HashMap<Character, int[]> byFirst = new HashMap<Character, int[]>();
    private final HashMap<Integer, String> charPy = new HashMap<Integer, String>();
    /** 多音字的其它读音：字 → 拼音数组。 */
    private final HashMap<Integer, String[]> charPyAlt = new HashMap<Integer, String[]>();
    /** 多音词的正确拼音：词 → 拼音（按音节用空格隔开，加载时去掉空格）。 */
    private final HashMap<String, String> wordPy = new HashMap<String, String>(4096);
    private final HashMap<String, String[]> wordPySyl = new HashMap<String, String[]>(4096);
    private final HashMap<Integer, Integer> charRank = new HashMap<Integer, Integer>();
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
        loadAsync();
    }

    /** 安装扩展词库后重新加载索引。 */
    public void reload() {
        ready = false;
        loadAsync();
    }

    private volatile boolean loading = false;

    private void loadAsync() {
        if (loading) return;
        loading = true;
        new Thread(new Runnable() {
            public void run() {
                try {
                    load();
                    ready = true;
                } catch (Throwable e) {
                    error = e.toString();
                    Log.w(TAG, "load failed", e);
                } finally {
                    loading = false;
                }
            }
        }, "dict-load").start();
    }

    /** 一行索引：词 + 词频。拼音在加载时由 charpy 全表现算，节省包体。 */
    /** 词库里个别常用词频次明显偏低（你好 725、输入法 19），这里给一个下限，别被同音字串压下去。 */
    private static final String BUMP = "你好 120000 谢谢 90000 再见 60000 对不起 45000 没关系 35000 "
            + "请 80000 请问 30000 我们 98000 你们 60000 他们 55000 什么 90000 怎么 70000 为什么 45000 "
            + "就是 80000 不是 70000 没有 85000 可以 75000 知道 65000 觉得 40000 时候 70000 "
            + "现在 70000 今天 60000 明天 50000 昨天 40000 手机 70000 电脑 45000 输入法 35000 键盘 20000 "
            + "微信 55000 电话 50000 号码 3000 东西 45000 事情 40000 问题 70000 帮忙 25000 "
            + "学习 40000 工作 65000 学校 40000 老师 35000 学生 35000 朋友 45000 家里 35000 "
            + "吃饭 35000 睡觉 30000 上班 30000 下班 25000 回家 40000 医院 30000 多少钱 25000 "
            + "好吃 25000 好看 25000 开心 20000 高兴 25000 喜欢 35000 想要 30000 需要 45000";

    /** 词库里缺的常用搭配，补成词条，连打和简拼才有整词可用。 */
    private static final String ADD = "我想 90000 我要 80000 我是 70000 我在 60000 我不 60000 "
            + "我有 50000 我知道 50000 我觉得 45000 我想去 35000 我要去 30000 你去 30000 "
            + "你是 30000 你可以 30000 你能 25000 你来 20000 我们一起 25000 你好吗 40000 "
            + "谢谢你 30000 早上好 20000 晚安 15000 我没事 12000 好不好 20000 是不是 30000 "
            + "在哪里 20000 干什么 25000 怎么办 25000 多少钱 25000 几点 15000 可以吗 20000";

    /** 单字词频校正：按 assets/charrank.txt 的常用字排序重排单字频次，表外的生僻字压到很低。 */
    private void calibrateChars(ArrayList<Row> rows) {
        if (charRank.size() == 0) return;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.r) continue;
            if (r.w.codePointCount(0, r.w.length()) != 1) continue;
            Integer rk = charRank.get(Integer.valueOf(r.w.codePointAt(0)));
            int f2;
            if (rk != null) {
                f2 = (int) Math.max(60L, Math.round(130000.0 * Math.pow(0.998, rk.intValue())));
            } else {
                f2 = Math.min(r.f, 500);
            }
            if (f2 != r.f) rows.set(i, new Row(r.p, r.w, f2, r.r));
        }
    }

    /** 同一个拼音下同一个字可能既有词条又有补进来的多音字条目，留词频高的那条。 */
    private void dedupe(ArrayList<Row> rows) {
        HashMap<String, Integer> at = new HashMap<String, Integer>(rows.size() * 2);
        ArrayList<Row> out = new ArrayList<Row>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            String k = r.p + "\u0000" + r.w;
            Integer p = at.get(k);
            if (p == null) {
                at.put(k, Integer.valueOf(out.size()));
                out.add(r);
            } else if (out.get(p.intValue()).f < r.f) {
                out.set(p.intValue(), r);
            }
        }
        rows.clear();
        rows.addAll(out);
    }

    private void addCommon(ArrayList<Row> rows) {
        HashSet<String> have = new HashSet<String>();
        for (int i = 0; i < rows.size(); i++) have.add(rows.get(i).w);
        String[] p = ADD.split(" ");
        for (int i = 0; i + 1 < p.length; i += 2) {
            String w = p[i];
            if (have.contains(w)) continue;
            String py = pinyinOf(w);
            if (py.length() == 0) continue;
            int f;
            try {
                f = Integer.parseInt(p[i + 1]);
            } catch (Exception e) {
                continue;
            }
            rows.add(new Row(py, w, f, false));
            have.add(w);
        }
    }

    private void bumpCommon(ArrayList<Row> rows) {
        HashMap<String, Integer> m = new HashMap<String, Integer>();
        String[] p = BUMP.split(" ");
        for (int i = 0; i + 1 < p.length; i += 2) {
            try {
                m.put(p[i], Integer.valueOf(Integer.parseInt(p[i + 1])));
            } catch (Exception e) {
                // 忽略写坏的一条
            }
        }
        if (m.isEmpty()) return;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            Integer want = m.get(r.w);
            if (want == null || r.r) continue;
            if (r.f >= want.intValue()) continue;
            rows.set(i, new Row(r.p, r.w, want.intValue(), r.r));
        }
    }

    private static final class Row {
        final String p;
        final String w;
        final int f;
        final boolean r;

        Row(String p, String w, int f, boolean r) {
            this.p = p;
            this.w = w;
            this.f = f;
            this.r = r;
        }
    }

    private static final Comparator<Row> CMP = new Comparator<Row>() {
        public int compare(Row a, Row b) {
            int c = a.p.compareTo(b.p);
            if (c != 0) return c;
            if (a.r != b.r) return a.r ? 1 : -1;
            if (a.f != b.f) return a.f > b.f ? -1 : 1;
            return a.w.compareTo(b.w);
        }
    };

    private void load() throws Exception {
        long t0 = System.currentTimeMillis();
        loadCharPy();
        loadCharRank();
        ArrayList<Row> rows = new ArrayList<Row>(190000);
        byte[] idx = readGz("py.idx.gz");
        if (idx.length > 2 && idx[0] == 'W' && idx[1] == '1') {
            readIdxBin(idx, rows);
        } else {
            readIdx(new BufferedReader(new InputStreamReader(
                    new java.io.ByteArrayInputStream(idx), "UTF-8"), 16384), rows);
        }

        // 可选扩展词库：files/packs/*.idx.gz
        File[] packs = new File(ctx.getFilesDir(), "packs").listFiles();
        if (packs != null) {
            for (File f : packs) {
                if (!f.getName().endsWith(".idx.gz")) continue;
                try {
                    readIdx(new BufferedReader(new InputStreamReader(new GZIPInputStream(
                            new FileInputStream(f)), "UTF-8"), 16384), rows);
                } catch (Exception e) {
                    Log.w(TAG, "pack " + f.getName(), e);
                }
            }
        }

        // 生僻字：charpy 全表里尚未收录为单字的字，运行期补成 freq=0 的生僻条目
        HashSet<Integer> have = new HashSet<Integer>();
        for (int i = 0; i < rows.size(); i++) {
            String w = rows.get(i).w;
            if (w.codePointCount(0, w.length()) == 1) have.add(w.codePointAt(0));
        }
        for (HashMap.Entry<Integer, String> e : charPy.entrySet()) {
            int cp = e.getKey();
            if (have.contains(cp)) continue;
            // 常用字表里有的字，词频交给 calibrateChars 按排名算；表外的算生僻字
            boolean inRank = charRank.containsKey(Integer.valueOf(cp));
            rows.add(new Row(e.getValue(), new String(Character.toChars(cp)), 0, !inRank));
        }

        // 多音字：把其它读音也补成单字条目。有的字只在一个读音下收进了词条，
        // 输入另一个读音就查不到它（tiao 打不出 调）。字频交给 calibrateChars 按常用字表重算。
        for (HashMap.Entry<Integer, String[]> e : charPyAlt.entrySet()) {
            int cp = e.getKey();
            String[] alts = e.getValue();
            String ch = new String(Character.toChars(cp));
            for (int i = 0; i < alts.length; i++) {
                String a = alts[i].trim();
                if (a.length() == 0) continue;
                rows.add(new Row(a, ch, 0, false));
            }
        }

        calibrateChars(rows);
        dedupe(rows);
        addCommon(rows);
        bumpCommon(rows);
        Collections.sort(rows, CMP);
        int n = rows.size();
        py = new String[n];
        word = new String[n];
        freq = new int[n];
        rare = new boolean[n];
        for (int i = 0; i < n; i++) {
            Row r = rows.get(i);
            String pooled = pool.get(r.p);
            if (pooled == null) {
                pool.put(r.p, r.p);
                pooled = r.p;
            }
            py[i] = pooled;
            word[i] = r.w;
            freq[i] = r.f;
            rare[i] = r.r;
            if (r.w.codePointCount(0, r.w.length()) == 1) syllables.add(pooled);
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

        buildInitials();
        loadTrad();
        Log.i(TAG, "dict ready " + n + " in " + (System.currentTimeMillis() - t0) + "ms");
    }

    private static final class InitRow {
        final String k;
        final int f;
        final int i;

        InitRow(String k, int f, int i) {
            this.k = k;
            this.f = f;
            this.i = i;
        }
    }

    /** 简拼索引：每个字取拼音首字母，支持 nh → 你好、nhm → 你好吗。 */
    private void buildInitials() {
        HashMap<Character, ArrayList<Integer>> byInit = new HashMap<Character, ArrayList<Integer>>();
        ArrayList<InitRow> irows = new ArrayList<InitRow>(60000);
        for (int i = 0; i < word.length; i++) {
            String w = word[i];
            int cps = w.codePointCount(0, w.length());
            if (cps == 1) {
                charFreq.put(Integer.valueOf(w.codePointAt(0)), Integer.valueOf(freq[i]));
                char c0 = py[i].charAt(0);
                ArrayList<Integer> l = byInit.get(c0);
                if (l == null) {
                    l = new ArrayList<Integer>(32);
                    byInit.put(c0, l);
                }
                if (l.size() < 400) l.add(i);
                continue;
            }
            if (freq[i] < 80 || cps > 8) continue;
            StringBuilder sb = new StringBuilder(8);
            boolean ok = true;
            String[] syls = wordPySyl.get(w);
            if (syls != null) {
                // 多音词按真实读音取首字母：调整 → tz，不是 dz
                for (int k = 0; k < syls.length; k++) sb.append(syls[k].charAt(0));
            } else {
                for (int o = 0; o < w.length(); ) {
                    int cp = w.codePointAt(o);
                    o += Character.charCount(cp);
                    String s = charPy.get(cp);
                    if (s == null || s.length() == 0) {
                        ok = false;
                        break;
                    }
                    sb.append(s.charAt(0));
                }
            }
            if (!ok) continue;
            irows.add(new InitRow(sb.toString(), freq[i], i));
        }
        Collections.sort(irows, new Comparator<InitRow>() {
            public int compare(InitRow a, InitRow b) {
                int c = a.k.compareTo(b.k);
                if (c != 0) return c;
                if (a.f != b.f) return a.f > b.f ? -1 : 1;
                return a.i - b.i;
            }
        });
        initKey = new String[irows.size()];
        initIdx = new int[irows.size()];
        for (int i = 0; i < irows.size(); i++) {
            initKey[i] = irows.get(i).k;
            initIdx[i] = irows.get(i).i;
        }
        for (HashMap.Entry<Character, ArrayList<Integer>> e : byInit.entrySet()) {
            final ArrayList<Integer> l = e.getValue();
            Collections.sort(l, new Comparator<Integer>() {
                public int compare(Integer a, Integer b) {
                    return freq[b] - freq[a];
                }
            });
            ArrayList<String> chars = new ArrayList<String>(18);
            for (int i = 0; i < l.size() && chars.size() < 18; i++) {
                String w = word[l.get(i)];
                if (!chars.contains(w)) chars.add(w);
            }
            initChars.put(e.getKey(), chars);
        }
    }

    private int initLower(String key) {
        int lo = 0, hi = initKey.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (initKey[mid].compareTo(key) < 0) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    /** 逐字首字母组合：nhm → 你好吗。 */
    private String composeInitials(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            ArrayList<String> c = initChars.get(Character.valueOf(input.charAt(i)));
            if (c == null || c.isEmpty()) return null;
            sb.append(c.get(0));
        }
        return sb.length() > 0 ? sb.toString() : null;
    }

    /** 极简二进制读取器。 */
    private static final class Bin {
        final byte[] b;
        int p;

        Bin(byte[] b, int p) {
            this.b = b;
            this.p = p;
        }

        int u8() {
            return b[p++] & 0xff;
        }

        int var() {
            int r = 0, sh = 0;
            while (true) {
                int c = b[p++] & 0xff;
                r |= (c & 0x7f) << sh;
                if ((c & 0x80) == 0) return r;
                sh += 7;
            }
        }

        String utf8(int n) throws Exception {
            String s = new String(b, p, n, "UTF-8");
            p += n;
            return s;
        }
    }

    /** 新格式词表：字符表 + 前缀压缩的词 + 常用字表以外单字的词频。 */
    private void readIdxBin(byte[] all, ArrayList<Row> out) throws Exception {
        Bin in = new Bin(all, 2);
        String table = in.utf8(in.var());
        int nc = table.codePointCount(0, table.length());
        int[] cps = new int[nc];
        int ci = 0;
        for (int i = 0; i < table.length(); ) {
            int cp = table.codePointAt(i);
            cps[ci++] = cp;
            i += Character.charCount(cp);
        }
        int nw = in.var();
        int[] prev = new int[16];
        for (int w = 0; w < nw; w++) {
            int pre = in.u8();
            int suf = in.u8();
            int[] cur = new int[pre + suf];
            for (int i = 0; i < pre; i++) cur[i] = prev[i];
            for (int i = 0; i < suf; i++) cur[pre + i] = cps[in.var()];
            int f = in.var();
            StringBuilder sb = new StringBuilder(cur.length);
            for (int i = 0; i < cur.length; i++) sb.appendCodePoint(cur[i]);
            String w2 = sb.toString();
            String p = pinyinOf(w2);
            if (p.length() > 0) out.add(new Row(p, w2, f, false));
            prev = cur;
        }
        int ns = in.var();
        int cp = 0;
        for (int i = 0; i < ns; i++) {
            cp += in.var();
            int f = in.var();
            String py = charPy.get(Integer.valueOf(cp));
            if (py == null) continue;
            out.add(new Row(py, new String(Character.toChars(cp)), f, f <= 0));
        }
    }

    private void readIdx(BufferedReader br, ArrayList<Row> out) throws Exception {
        String line;
        while ((line = br.readLine()) != null) {
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            String w = line.substring(0, t);
            int f;
            try {
                f = Integer.parseInt(line.substring(t + 1).trim());
            } catch (Exception e) {
                continue;
            }
            String p = pinyinOf(w);
            if (p.length() == 0) continue;
            // 单字且词频为 0 即为生僻字，候选里排在同音词之后
            out.add(new Row(p, w, f, w.codePointCount(0, w.length()) == 1 && f <= 0));
        }
        br.close();
    }

    /** 常用字排序表：一行连写，越靠前越常用。 */
    private void loadCharRank() {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(
                    ctx.getAssets().open("charrank.txt"), "UTF-8"), 16384);
            StringBuilder sb = new StringBuilder(4096);
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            int rank = 0;
            for (int o = 0; o < sb.length(); ) {
                int cp = sb.codePointAt(o);
                o += Character.charCount(cp);
                if (Character.isWhitespace(cp)) continue;
                if (!charRank.containsKey(Integer.valueOf(cp))) {
                    charRank.put(Integer.valueOf(cp), Integer.valueOf(rank));
                }
                rank++;
            }
            Log.i(TAG, "charrank " + rank);
        } catch (Exception e) {
            Log.w(TAG, "charrank", e);
        }
    }

    /** 把 gzip 资源整块读出来。 */
    private byte[] readGz(String name) throws Exception {
        InputStream in = new GZIPInputStream(ctx.getAssets().open(name), 16384);
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 18);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    private void loadCharPyBin() {
        try {
            byte[] all = readGz("charpy.bin.gz");
            if (all.length < 4 || all[0] != 'C' || all[1] != '1') return;
            Bin in = new Bin(all, 2);
            int np = in.var();
            String[] py = new String[np];
            for (int i = 0; i < np; i++) py[i] = in.utf8(in.u8());
            int cp = 0;
            while (in.p < all.length) {
                cp += in.var();
                int pi = in.var();
                if (pi >= 0 && pi < np) charPy.put(Integer.valueOf(cp), py[pi]);
            }
        } catch (Exception e) {
            Log.w(TAG, "charpy.bin", e);
        }
    }

    private void loadCharPy() {
        loadCharPyBin();
        if (charPy.size() > 0) {
            loadCharPyAlt();
            loadWordPy();
            return;
        }
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(ctx.getAssets().open("charpy.txt")  /* 已改用 charpy.bin.gz，这里只作兜底 */, "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) charPy.put(Integer.valueOf(line.codePointAt(0)), line.substring(t + 1));
            }
            br.close();
        } catch (Exception e) {
            Log.w(TAG, "charpy", e);
        }
        loadCharPyAlt();
        loadWordPy();
    }

    private void loadCharPyAlt() {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(ctx.getAssets().open("charpy2.txt"), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                charPyAlt.put(Integer.valueOf(line.codePointAt(0)), line.substring(t + 1).split(" "));
            }
            br.close();
        } catch (Exception e) {
            Log.w(TAG, "charpy2", e);
        }
    }

    private void loadWordPy() {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(ctx.getAssets().open("wordpy.txt"), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                String[] sy = line.substring(t + 1).split(" ");
                wordPySyl.put(line.substring(0, t), sy);
                StringBuilder j = new StringBuilder(16);
                for (int k = 0; k < sy.length; k++) j.append(sy[k]);
                wordPy.put(line.substring(0, t), j.toString());
            }
            br.close();
        } catch (Exception e) {
            Log.w(TAG, "wordpy", e);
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
            br = new BufferedReader(new InputStreamReader(new GZIPInputStream(
                    ctx.getAssets().open("tsp.txt.gz")), "UTF-8"), 16384);
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) tsp.put(line.substring(0, t), line.substring(t + 1));
            }
            br.close();
        } catch (Exception e) {
            Log.w(TAG, "trad", e);
        }
    }


    /** 九键：数字串按 T9 字母组分桶，逐字比对拼音，按词频取前几条。 */
    public List<String> queryT9(String digits, boolean rareOn) {
        ArrayList<String> out = new ArrayList<String>(48);
        if (!ready || digits == null) return out;
        int n = digits.length();
        if (n == 0) return out;
        int[] want = new int[n];
        for (int i = 0; i < n; i++) {
            char ch = digits.charAt(i);
            if (ch < '2' || ch > '9') return out;
            want[i] = ch - '2';
        }
        int limit = 48;
        int[] idx = new int[limit];
        int cnt = 0;
        for (int i = 0; i < py.length; i++) {
            String p = py[i];
            if (p.length() < n) continue;
            if (rare[i] && !rareOn) continue;
            boolean ok = true;
            for (int k = 0; k < n; k++) {
                if (group(p.charAt(k)) != want[k]) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            if (cnt >= limit && freq[i] <= freq[idx[cnt - 1]]) continue;
            cnt = topInsert(idx, cnt, i);
        }
        for (int i = 0; i < cnt; i++) out.add(word[idx[i]]);
        return out;
    }

    private static int group(char c) {
        if (c >= 'a' && c <= 'c') return 0;
        if (c >= 'd' && c <= 'f') return 1;
        if (c >= 'g' && c <= 'i') return 2;
        if (c >= 'j' && c <= 'l') return 3;
        if (c >= 'm' && c <= 'o') return 4;
        if (c >= 'p' && c <= 's') return 5;
        if (c >= 't' && c <= 'v') return 6;
        if (c >= 'w' && c <= 'z') return 7;
        return -1;
    }

    /** 把 i 按词频降序插进定长下标数组，满了就丢掉词频更低的。 */
    private int topInsert(int[] arr, int n, int i) {
        if (n >= arr.length && freq[i] <= freq[arr[n - 1]]) return n;
        int pos = n;
        while (pos > 0 && freq[arr[pos - 1]] < freq[i]) pos--;
        if (pos >= arr.length) return n;
        int last = Math.min(n, arr.length - 1);
        for (int k = last; k > pos; k--) arr[k] = arr[k - 1];
        arr[pos] = i;
        return Math.min(n + 1, arr.length);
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

        boolean hasExact = false;

        // 同音整词优先，其次前缀词，最后生僻字；整段前缀都扫完再按词频排，不再只扫前若干条
        int lo = lowerBound(input);
        int hi = lo;
        while (hi < py.length && py[hi].startsWith(input)) hi++;
        int[] exact = new int[96];
        int[] pref = new int[160];
        int[] rareIdx = new int[24];
        int ne = 0, np = 0, nr = 0;
        for (int i = lo; i < hi; i++) {
            if (rare[i]) {
                if (rareOn) nr = topInsert(rareIdx, nr, i);
                continue;
            }
            if (freq[i] <= 0) continue;
            if (py[i].equals(input)) ne = topInsert(exact, ne, i);
            else np = topInsert(pref, np, i);
        }
        int commonCap = rareOn ? 68 : 80;
        hasExact = ne > 0;
        if (input.length() == 1) {
            // 单字母没有“整音节优先”的意义（嗯、呣 这类字本身就是单音节），一律按词频排
            int a = 0, b = 0;
            while (out.size() < commonCap && (a < ne || b < np)) {
                String w;
                if (b >= np || (a < ne && freq[exact[a]] >= freq[pref[b]])) w = word[exact[a++]];
                else w = word[pref[b++]];
                if (!out.contains(w)) out.add(w);
            }
        } else {
            for (int i = 0; i < ne && out.size() < commonCap; i++) {
                String w = word[exact[i]];
                if (!out.contains(w)) out.add(w);
            }
            for (int i = 0; i < np && out.size() < commonCap; i++) {
                String w = word[pref[i]];
                if (!out.contains(w)) out.add(w);
            }
        }
        // 简拼：nh → 你好；无候选时逐字首字母组合 nhm → 你好吗
        if (input.length() >= 2 && out.size() < 64) {
            int l2 = initLower(input);
            for (int i = l2; i < initKey.length && out.size() < 70; i++) {
                if (!initKey[i].startsWith(input)) break;
                String w = word[initIdx[i]];
                if (!out.contains(w)) out.add(w);
            }
            if (out.isEmpty()) {
                String comp = composeInitials(input);
                if (comp != null && !out.contains(comp)) out.add(comp);
            }
        }
        for (int i = 0; i < nr && i < 12 && out.size() < 80; i++) {
            String w = word[rareIdx[i]];
            if (!out.contains(w)) out.add(w);
        }

        // 多词连打：候选很少时按音节/整词切分组合
        if (!hasExact && input.length() >= 4 && out.size() < 60) {
            combine(input, out, rareOn);
        }
        // 兜底：连打也组不出句子时，至少给最长可读音节的首字，点了能上屏、剩下的拼音继续留着
        if (out.isEmpty() && input.length() >= 2) {
            for (int l = Math.min(6, input.length()); l >= 2; l--) {
                String s = input.substring(0, l);
                if (!syllables.contains(s)) continue;
                ArrayList<String> ch = singleChars(s, rareOn, 6);
                if (!ch.isEmpty()) {
                    out.addAll(ch);
                    break;
                }
            }
        }
        if (out.size() > 80) return new ArrayList<String>(out.subList(0, 80));
        return out;
    }

    private static final class Cand {
        final String t;
        final int f;
        final double pen;

        Cand(String t, int f) {
            this(t, f, 0.0);
        }

        Cand(String t, int f, double pen) {
            this.t = t;
            this.f = f;
            this.pen = pen;
        }
    }

    /** 一个段的代价：按字数缓慢递增。单字对数词频约 11、段代价 13，拆成单字才不至于压过真词。 */
    private static double segCost(String t) {
        int len = t.codePointCount(0, t.length());
        if (len <= 1) return 13.0;
        return 8.0 + 1.2 * (len - 1);
    }

    /** 一段拼音可选的候选：整词优先，其次单字，按词频排序。 */
    private ArrayList<Cand> segCands(String s, boolean rareOn, int max) {
        ArrayList<Cand> r = new ArrayList<Cand>(8);
        int lo = lowerBound(s);
        for (int i = lo; i < py.length && r.size() < max; i++) {
            if (!py[i].equals(s)) break;
            if (rare[i] || freq[i] <= 0) continue;
            r.add(new Cand(word[i], freq[i]));
        }
        if (r.size() < 2) {
            ArrayList<String> chars = singleChars(s, rareOn, max);
            int lo2 = lowerBound(s);
            for (int k = 0; k < chars.size(); k++) {
                for (int i = lo2; i < py.length; i++) {
                    if (!py[i].equals(s)) break;
                    if (!word[i].equals(chars.get(k))) continue;
                    r.add(new Cand(word[i], freq[i]));
                    break;
                }
            }
        }
        Collections.sort(r, new java.util.Comparator<Cand>() {
            public int compare(Cand a, Cand b) {
                return b.f - a.f;
            }
        });
        return r;
    }

    /** 多词连打：按音节/整词切分组合，woxihuanni → 我喜欢你。 */
    private void combine(String input, ArrayList<String> out, boolean rareOn) {
        int n = input.length();
        final double NEG = -1e18;
        double[] sc = new double[n + 1];
        int[] cut = new int[n + 1];
        for (int i = 0; i <= n; i++) sc[i] = NEG;
        sc[n] = 0;
        for (int i = n - 1; i >= 0; i--) {
            for (int l = 1; l <= 8 && i + l <= n; l++) {
                if (sc[i + l] == NEG) continue;
                String sub = input.substring(i, i + l);
                // 混拼：nhao 的 n 只给声母，后面的 hao 仍是整音节
                ArrayList<Cand> cs = l == 1 ? oneLetterCands(sub, rareOn) : segCands(sub, rareOn, 3);
                if (cs.isEmpty()) continue;
                Cand c = cs.get(0);
                double v = Math.log(c.f + 1) - segCost(c.t) - c.pen + sc[i + l];
                if (v > sc[i]) {
                    sc[i] = v;
                    cut[i] = l;
                }
            }
        }
        if (sc[0] == NEG) return;
        ArrayList<ArrayList<Cand>> groups = new ArrayList<ArrayList<Cand>>();
        int p = 0;
        while (p < n) {
            int l = cut[p];
            if (l <= 0) return;
            String sub = input.substring(p, p + l);
            ArrayList<Cand> cs = l == 1 ? oneLetterCands(sub, rareOn) : segCands(sub, rareOn, 3);
            if (cs.isEmpty()) return;
            groups.add(cs);
            p += l;
        }
        if (groups.isEmpty() || groups.size() > 24) return;
        ArrayList<String> texts = new ArrayList<String>(6);
        ArrayList<Double> scores = new ArrayList<Double>(6);
        texts.add("");
        scores.add(0.0);
        for (int g = 0; g < groups.size(); g++) {
            ArrayList<String> nt = new ArrayList<String>(18);
            ArrayList<Double> ns = new ArrayList<Double>(18);
            ArrayList<Cand> cs = groups.get(g);
            for (int i = 0; i < texts.size(); i++) {
                for (int j = 0; j < cs.size() && j < 6; j++) {
                    nt.add(texts.get(i) + cs.get(j).t);
                    ns.add(scores.get(i) + Math.log(cs.get(j).f + 1) - segCost(cs.get(j).t) - cs.get(j).pen);
                }
            }
            Integer[] order = new Integer[nt.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            final ArrayList<Double> fs = ns;
            java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
                public int compare(Integer a, Integer b) {
                    return fs.get(b).compareTo(fs.get(a));
                }
            });
            texts.clear();
            scores.clear();
            for (int i = 0; i < order.length && texts.size() < 6; i++) {
                String t = nt.get(order[i]);
                if (texts.contains(t)) continue;
                texts.add(t);
                scores.add(ns.get(order[i]));
            }
        }
        // 成词加权：组合结果本身是词库里的词，就按整词词频重新给分（你好 压过 年好）
        int m = texts.size();
        final double[] fin = new double[m];
        for (int i = 0; i < m; i++) {
            String t = texts.get(i);
            fin[i] = scores.get(i).doubleValue();
            int wf = wordFreq(t);
            if (wf > 0) {
                double ws = Math.log(wf + 1) - segCost(t) + 2.0;
                if (ws > fin[i]) fin[i] = ws;
            }
        }
        Integer[] ord = new Integer[m];
        for (int i = 0; i < m; i++) ord[i] = Integer.valueOf(i);
        java.util.Arrays.sort(ord, new java.util.Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                return Double.compare(fin[b.intValue()], fin[a.intValue()]);
            }
        });
        // 整句优先：最长的那条排第一，长拼音一眼就能看到整句
        int best = -1;
        for (int k = 0; k < m; k++) {
            String t = texts.get(ord[k]);
            if (t.length() == 0) continue;
            if (best < 0 || t.length() > texts.get(best).length()) best = ord[k];
        }
        int ins = 0;
        if (best >= 0 && !out.contains(texts.get(best))) out.add(ins++, texts.get(best));
        for (int k = 0; k < m && ins < 6; k++) {
            String t = texts.get(ord[k]);
            if (t.length() == 0 || out.contains(t)) continue;
            out.add(ins++, t);
        }
    }

    /** 单字母段：整音节命中的字（哦、嗯）和声母命中的字一起给，声母的带罚分。 */
    private ArrayList<Cand> oneLetterCands(String letter, boolean rareOn) {
        final double initPen = 1.5;
        ArrayList<Cand> r = new ArrayList<Cand>(8);
        ArrayList<Cand> exact = segCands(letter, rareOn, 3);
        for (int i = 0; i < exact.size(); i++) {
            Cand c = exact.get(i);
            boolean dup = false;
            for (int k = 0; k < r.size(); k++) {
                if (r.get(k).t.equals(c.t)) {
                    dup = true;
                    break;
                }
            }
            if (!dup) r.add(c);
        }
        ArrayList<Cand> ini = initialCands(letter, rareOn, 4);
        for (int i = 0; i < ini.size(); i++) {
            Cand c = ini.get(i);
            boolean dup = false;
            for (int k = 0; k < r.size(); k++) {
                if (r.get(k).t.equals(c.t)) {
                    dup = true;
                    break;
                }
            }
            if (!dup) r.add(new Cand(c.t, c.f, initPen));
        }
        return r;
    }

    /** 词库里这个写的词频，没有就 -1。 */
    private int wordFreq(String text) {
        String p = pinyinOf(text);
        if (p.length() == 0) return -1;
        int lo = lowerBound(p);
        for (int i = lo; i < py.length && py[i].equals(p); i++) {
            if (word[i].equals(text)) return freq[i];
        }
        return -1;
    }

    /** 单字母段：拼音以该字母开头的单字，按词频取前几个，供混拼 nhao → 你好。 */
    private ArrayList<Cand> initialCands(String letter, boolean rareOn, int max) {
        ArrayList<Cand> r = new ArrayList<Cand>(max);
        if (letter == null || letter.length() != 1) return r;
        int lo = lowerBound(letter);
        int hi = lo;
        while (hi < py.length && py[hi].startsWith(letter)) hi++;
        int[] best = new int[max];
        int nb = 0;
        for (int i = lo; i < hi; i++) {
            if (freq[i] <= 0) continue;
            if (rare[i] && !rareOn) continue;
            if (word[i].length() != 1) continue;
            nb = topInsert(best, nb, i);
        }
        for (int i = 0; i < nb; i++) {
            Cand c = new Cand(word[best[i]], freq[best[i]]);
            boolean dup = false;
            for (int k = 0; k < r.size(); k++) {
                if (r.get(k).t.equals(c.t)) {
                    dup = true;
                    break;
                }
            }
            if (!dup) r.add(c);
        }
        return r;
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
        String over = wordPy.get(text);
        if (over != null) return over;
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            String p = charPy.get(Integer.valueOf(cp));
            if (p == null) return "";
            sb.append(p);
            i += Character.charCount(cp);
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
        return importWordsList(content).size();
    }

    /** 同上，但把真正加进去的词返回，方便整个词库包卸载。 */
    public ArrayList<String> importWordsList(String content) {
        ArrayList<String> added = new ArrayList<String>();
        int n = 0;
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
            added.add(w);
            n++;
        }
        saveUser();
        return added;
    }

    /** 批量删词，只写一次 user.txt。 */
    public void removeUserWords(java.util.Collection<String> texts) {
        boolean changed = false;
        for (java.util.Iterator<String> it = texts.iterator(); it.hasNext(); ) {
            String t = it.next();
            for (int i = user.size() - 1; i >= 0; i--) {
                if (user.get(i).text.equals(t)) {
                    user.remove(i);
                    changed = true;
                }
            }
            if (userSet.remove(t)) changed = true;
        }
        if (changed) saveUser();
    }
}
