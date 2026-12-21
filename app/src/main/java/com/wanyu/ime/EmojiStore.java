package com.wanyu.ime;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;

/** 表情数据：分组、中文关键词搜索。 */
public final class EmojiStore {

    private static EmojiStore inst;

    public static synchronized EmojiStore get(Context c) {
        if (inst == null) inst = new EmojiStore(c.getApplicationContext());
        return inst;
    }

    public static final String[] GROUPS = {
            "表情", "人物", "动物", "食物", "出行", "活动", "物品", "符号", "旗帜"
    };

    private String[] em = new String[0];
    private String[] kw = new String[0];
    private String[] name = new String[0];
    private int[] grp = new int[0];

    private EmojiStore(Context c) {
        ArrayList<String> a = new ArrayList<String>();
        ArrayList<String> b = new ArrayList<String>();
        ArrayList<String> d = new ArrayList<String>();
        ArrayList<Integer> e = new ArrayList<Integer>();
        dict = Dict.get(c);
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(c.getAssets().open("emoji.txt"), "UTF-8"));
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\t", 5);
                if (p.length < 4) continue;
                int g;
                try {
                    g = Integer.parseInt(p[1]);
                } catch (Exception ex) {
                    continue;
                }
                String body;
                String en;
                if (p.length == 5) {
                    // 拼音串没存，按关键词现算：p[2] + 拼音 + p[3]
                    body = p[2] + py(head(p[2])) + p[3];
                    en = p[4];
                } else {
                    body = p[2];
                    en = p[3];
                }
                a.add(p[0]);
                e.add(g);
                b.add((body + " " + en).toLowerCase());
                d.add(en);
            }
            br.close();
        } catch (Exception ex) {
            Log.w("WanYuEmoji", "load", ex);
        }
        em = a.toArray(new String[0]);
        kw = b.toArray(new String[0]);
        name = d.toArray(new String[0]);
        grp = new int[e.size()];
        for (int i = 0; i < grp.length; i++) grp[i] = e.get(i);
    }

    private static Dict dict;

    /** 关键词里的汉字，用来现算拼音。 */
    private static String head(String s) {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (cp > 0x2e80) sb.appendCodePoint(cp);
            i += Character.charCount(cp);
        }
        return sb.toString();
    }

    private static String py(String s) {
        if (s.length() == 0) return "";
        String p = dict.pinyinOf(s);
        return p == null ? "" : p;
    }

    public int size() {
        return em.length;
    }

    public String emoji(int i) {
        return em[i];
    }

    public int group(int i) {
        return grp[i];
    }

    public ArrayList<Integer> byGroup(int g) {
        ArrayList<Integer> r = new ArrayList<Integer>();
        for (int i = 0; i < grp.length; i++) if (grp[i] == g) r.add(i);
        return r;
    }

    public ArrayList<Integer> search(String q) {
        ArrayList<Integer> r = new ArrayList<Integer>();
        if (q == null) return r;
        q = q.trim().toLowerCase();
        if (q.length() == 0) return r;
        for (int i = 0; i < kw.length; i++) {
            if (kw[i].contains(q)) {
                r.add(i);
                if (r.size() >= 120) break;
            }
        }
        return r;
    }
}
