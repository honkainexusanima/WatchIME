package com.wanyu.ime;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;

/** 剪贴板：暂存（临时）与永久保存、按条数截断、批量操作。 */
public final class ClipStore {

    public static final class Item {
        public String text;
        public boolean pinned;
        public long time;

        public Item(String t, boolean p, long tm) {
            text = t;
            pinned = p;
            time = tm;
        }
    }

    public static synchronized ArrayList<Item> load(Context c) {
        ArrayList<Item> list = new ArrayList<Item>();
        try {
            File f = new File(c.getFilesDir(), "clip.json");
            if (!f.exists()) return list;
            byte[] b = readAll(f);
            JSONArray arr = new JSONArray(new String(b, "UTF-8"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new Item(o.optString("t"), o.optBoolean("p"), o.optLong("ts")));
            }
        } catch (Exception e) {
            Log.w("WanYuClip", "load", e);
        }
        return list;
    }

    public static synchronized void save(Context c, ArrayList<Item> list) {
        try {
            JSONArray arr = new JSONArray();
            for (int i = 0; i < list.size(); i++) {
                Item it = list.get(i);
                JSONObject o = new JSONObject();
                o.put("t", it.text);
                o.put("p", it.pinned);
                o.put("ts", it.time);
                arr.put(o);
            }
            FileOutputStream out = new FileOutputStream(new File(c.getFilesDir(), "clip.json"));
            out.write(arr.toString().getBytes("UTF-8"));
            out.close();
        } catch (Exception e) {
            Log.w("WanYuClip", "save", e);
        }
    }

    /** 新增一条，去重，按设置条数裁剪（永久项不裁剪）。 */
    public static synchronized void add(Context c, String text) {
        if (text == null) return;
        text = text.trim();
        if (text.length() == 0) return;
        ArrayList<Item> list = load(c);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).text.equals(text)) {
                list.get(i).time = System.currentTimeMillis();
                save(c, list);
                return;
            }
        }
        list.add(0, new Item(text, false, System.currentTimeMillis()));
        int max = Prefs.clipMax(c);
        int count = 0;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).pinned) continue;
            count++;
            if (count > max) {
                list.remove(i);
                i--;
            }
        }
        save(c, list);
    }

    public static synchronized void remove(Context c, ArrayList<Item> list, ArrayList<Integer> idx) {
        ArrayList<Item> copy = new ArrayList<Item>(list);
        for (int i = idx.size() - 1; i >= 0; i--) {
            int k = idx.get(i);
            if (k >= 0 && k < copy.size()) copy.remove(k);
        }
        list.clear();
        list.addAll(copy);
        save(c, list);
    }

    public static synchronized void clearTemp(Context c, ArrayList<Item> list) {
        for (int i = list.size() - 1; i >= 0; i--) {
            if (!list.get(i).pinned) list.remove(i);
        }
        save(c, list);
    }

    private static byte[] readAll(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    private ClipStore() {}
}
