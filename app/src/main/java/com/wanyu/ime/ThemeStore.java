package com.wanyu.ime;

import android.content.Context;
import android.graphics.Color;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;

/** 主题：内置 5 款 + 可下载 JSON 主题。 */
public final class ThemeStore {

    public static final class Theme {
        public String name = "玻璃夜";
        public int bg1 = 0xF0131720;
        public int bg2 = 0xF00B0E14;
        public int key = 0x26FFFFFF;
        public int keyPressed = 0x66FFFFFF;
        public int text = 0xF2FFFFFF;
        public int sub = 0x99FFFFFF;
        public int accent = 0xFF6FA8FF;
        public int stroke = 0x1AFFFFFF;
        public float radius = 7f;
    }

    public static final String[] BUILT_IN = {"玻璃夜", "玻璃昼", "米游蓝", "青瓷", "樱夜"};

    public static Theme load(Context c, String name) {
        Theme t = builtIn(name);
        if (t != null) return t;
        try {
            File f = new File(new File(c.getFilesDir(), "themes"), name + ".json");
            if (!f.exists()) return builtIn("玻璃夜");
            String s = read(f);
            JSONObject o = new JSONObject(s);
            Theme th = new Theme();
            th.name = o.optString("name", name);
            th.bg1 = color(o.optString("bg1", "#F0131720"));
            th.bg2 = color(o.optString("bg2", "#F00B0E14"));
            th.key = color(o.optString("key", "#26FFFFFF"));
            th.keyPressed = color(o.optString("keyPressed", "#66FFFFFF"));
            th.text = color(o.optString("text", "#F2FFFFFF"));
            th.sub = color(o.optString("sub", "#99FFFFFF"));
            th.accent = color(o.optString("accent", "#FF6FA8FF"));
            th.stroke = color(o.optString("stroke", "#1AFFFFFF"));
            th.radius = (float) o.optDouble("radius", 7);
            return th;
        } catch (Exception e) {
            Log.w("WanYuTheme", "load " + name, e);
            return builtIn("玻璃夜");
        }
    }

    public static Theme builtIn(String name) {
        Theme t = new Theme();
        if ("玻璃昼".equals(name)) {
            t.name = name;
            t.bg1 = 0xF2F8FAFD;
            t.bg2 = 0xF2E6ECF4;
            t.key = 0xFFFFFFFF;
            t.keyPressed = 0xFFD7E3F7;
            t.text = 0xFF1A2430;
            t.sub = 0x991A2430;
            t.accent = 0xFF3478F6;
            t.stroke = 0x1F000000;
            return t;
        }
        if ("米游蓝".equals(name)) {
            t.name = name;
            t.bg1 = 0xF0122444;
            t.bg2 = 0xF0071022;
            t.key = 0x33FFFFFF;
            t.keyPressed = 0x77A9D8FF;
            t.text = 0xFFF2F8FF;
            t.sub = 0x99CFE6FF;
            t.accent = 0xFF7CE7FF;
            return t;
        }
        if ("青瓷".equals(name)) {
            t.name = name;
            t.bg1 = 0xF0192C25;
            t.bg2 = 0xF00A1410;
            t.key = 0x2EFFFFFF;
            t.keyPressed = 0x668FE3B0;
            t.text = 0xFFF0FFF6;
            t.sub = 0x99C8E8D6;
            t.accent = 0xFF8FE3B0;
            return t;
        }
        if ("樱夜".equals(name)) {
            t.name = name;
            t.bg1 = 0xF02B1521;
            t.bg2 = 0xF0150A11;
            t.key = 0x30FFFFFF;
            t.keyPressed = 0x66FF9DC0;
            t.text = 0xFFFFF2F7;
            t.sub = 0x99F2C4D6;
            t.accent = 0xFFFF9DC0;
            return t;
        }
        if ("玻璃夜".equals(name)) return t;
        return null;
    }

    private static int color(String s) {
        try {
            return Color.parseColor(s);
        } catch (Exception e) {
            return 0xFFFFFFFF;
        }
    }

    public static ArrayList<String> installed(Context c) {
        ArrayList<String> r = new ArrayList<String>();
        for (int i = 0; i < BUILT_IN.length; i++) r.add(BUILT_IN[i]);
        File dir = new File(c.getFilesDir(), "themes");
        File[] fs = dir.listFiles();
        if (fs != null) {
            for (int i = 0; i < fs.length; i++) {
                String n = fs[i].getName();
                if (n.endsWith(".json")) r.add(n.substring(0, n.length() - 5));
            }
        }
        return r;
    }

    public static String read(File f) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        return sb.toString();
    }

    private ThemeStore() {}
}
