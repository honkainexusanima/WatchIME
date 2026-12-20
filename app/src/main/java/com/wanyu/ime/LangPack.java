package com.wanyu.ime;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;

/** 语言/输入方式包：内置中文拼音、英文，可下载更多布局。 */
public final class LangPack {

    public String id;
    public String name;
    public String[] rows = new String[0];
    public String[] shiftRows = new String[0];
    public HashMap<Character, String> accents = new HashMap<Character, String>();

    public static final String[] BUILT_IN_IDS = {"zh", "en"};

    public static LangPack builtin(String id) {
        LangPack p = new LangPack();
        p.id = id;
        if ("en".equals(id)) {
            p.name = "English";
            p.rows = new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"};
            p.shiftRows = new String[]{"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
            p.accents.put('a', "áàäâãå");
            p.accents.put('e', "éèëê");
            p.accents.put('i', "íìïî");
            p.accents.put('o', "óòöôõ");
            p.accents.put('u', "úùüû");
            p.accents.put('n', "ñ");
            p.accents.put('c', "ç");
            return p;
        }
        p.name = "中文拼音";
        p.rows = new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        p.shiftRows = new String[]{"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
        return p;
    }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "langs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static ArrayList<LangPack> installed(Context c) {
        ArrayList<LangPack> list = new ArrayList<LangPack>();
        list.add(builtin("zh"));
        list.add(builtin("en"));
        File[] fs = dir(c).listFiles();
        if (fs != null) {
            for (int i = 0; i < fs.length; i++) {
                if (!fs[i].getName().endsWith(".json")) continue;
                LangPack p = load(fs[i]);
                if (p != null && !"zh".equals(p.id) && !"en".equals(p.id)) list.add(p);
            }
        }
        return list;
    }

    public static LangPack get(Context c, String id) {
        if ("zh".equals(id) || "en".equals(id)) return builtin(id);
        File f = new File(dir(c), id + ".json");
        if (f.exists()) {
            LangPack p = load(f);
            if (p != null) return p;
        }
        return builtin("zh");
    }

    public static LangPack load(File f) {
        try {
            JSONObject o = new JSONObject(ThemeStore.read(f));
            LangPack p = new LangPack();
            p.id = o.optString("id", f.getName().replace(".json", ""));
            p.name = o.optString("name", p.id);
            JSONArray a = o.optJSONArray("rows");
            if (a != null) {
                p.rows = new String[a.length()];
                for (int i = 0; i < a.length(); i++) p.rows[i] = a.getString(i);
            }
            if (p.rows.length == 0) return null;
            JSONArray s = o.optJSONArray("shift");
            if (s != null) {
                p.shiftRows = new String[s.length()];
                for (int i = 0; i < s.length(); i++) p.shiftRows[i] = s.getString(i);
            }
            JSONObject ac = o.optJSONObject("accents");
            if (ac != null) {
                java.util.Iterator<String> it = ac.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (k.length() > 0) p.accents.put(k.charAt(0), ac.optString(k, ""));
                }
            }
            return p;
        } catch (Exception e) {
            Log.w("WanYuLang", "load " + f, e);
            return null;
        }
    }

    public String row(int i, boolean shift) {
        if (shift && shiftRows != null && i < shiftRows.length) return shiftRows[i];
        return i < rows.length ? rows[i] : "";
    }

    private LangPack() {}
}
