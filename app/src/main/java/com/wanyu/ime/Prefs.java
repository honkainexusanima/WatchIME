package com.wanyu.ime;

import android.content.Context;
import android.content.SharedPreferences;

/** 全局设置。 */
public final class Prefs {
    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("ime", Context.MODE_PRIVATE);
    }

    public static float scale(Context c) {
        return sp(c).getFloat("scale", 1f);
    }

    public static void setScale(Context c, float v) {
        sp(c).edit().putFloat("scale", v).apply();
    }

    /** 0 紧凑 1 标准 2 宽松（旧的三档设置，只用于把老设置迁移成连续值） */
    public static int rowSize(Context c) {
        return sp(c).getInt("rowsize", 1);
    }

    public static void setRowSize(Context c, int v) {
        sp(c).edit().putInt("rowsize", v).apply();
    }

    /** 行高倍率，0.70–1.30 连续可调，默认 1.0。 */
    public static float heightScale(Context c) {
        SharedPreferences s = sp(c);
        float v = s.getFloat("hscale", -1f);
        if (v < 0f) {
            int rs = s.getInt("rowsize", 1);
            v = rs == 0 ? 0.88f : (rs == 2 ? 1.10f : 1f);
        }
        return v;
    }

    public static void setHeightScale(Context c, float v) {
        sp(c).edit().putFloat("hscale", v).apply();
    }

    public static boolean trad(Context c) {
        return sp(c).getBoolean("trad", false);
    }

    public static void setTrad(Context c, boolean v) {
        sp(c).edit().putBoolean("trad", v).apply();
    }

    public static boolean rare(Context c) {
        return sp(c).getBoolean("rare", false);
    }

    public static void setRare(Context c, boolean v) {
        sp(c).edit().putBoolean("rare", v).apply();
    }

    public static boolean assoc(Context c) {
        return sp(c).getBoolean("assoc", true);
    }

    public static void setAssoc(Context c, boolean v) {
        sp(c).edit().putBoolean("assoc", v).apply();
    }

    public static boolean vib(Context c) {
        return sp(c).getBoolean("vib", true);
    }

    public static void setVib(Context c, boolean v) {
        sp(c).edit().putBoolean("vib", v).apply();
    }

    public static boolean autoClip(Context c) {
        return sp(c).getBoolean("autoclip", true);
    }

    public static void setAutoClip(Context c, boolean v) {
        sp(c).edit().putBoolean("autoclip", v).apply();
    }

    public static int clipMax(Context c) {
        return sp(c).getInt("clipmax", 30);
    }

    public static void setClipMax(Context c, int v) {
        sp(c).edit().putInt("clipmax", v).apply();
    }

    public static String theme(Context c) {
        return sp(c).getString("theme", "玻璃夜");
    }

    public static void setTheme(Context c, String v) {
        sp(c).edit().putString("theme", v).apply();
    }

    public static String font(Context c) {
        return sp(c).getString("font", "");
    }

    public static void setFont(Context c, String v) {
        sp(c).edit().putString("font", v).apply();
    }

    public static String lang(Context c) {
        return sp(c).getString("lang", "zh");
    }

    public static void setLang(Context c, String v) {
        sp(c).edit().putString("lang", v).apply();
    }

    public static boolean hintShown(Context c) {
        return sp(c).getBoolean("hint", false);
    }

    public static void setHintShown(Context c, boolean v) {
        sp(c).edit().putBoolean("hint", v).apply();
    }

    /** 已安装的下载资源版本号（键形如 dicts/chengyu.txt）。 */
    public static int packVer(Context c, String key) {
        return sp(c).getInt("pv_" + key, 0);
    }

    public static void setPackVer(Context c, String key, int v) {
        sp(c).edit().putInt("pv_" + key, v).apply();
    }

    /** 任意字符串键，用来存「已下载词库」这类 JSON 清单。 */
    public static String str(Context c, String key, String def) {
        return sp(c).getString(key, def);
    }

    public static void setStr(Context c, String key, String v) {
        sp(c).edit().putString(key, v).apply();
    }


    /** 中文输入方式：py26 全键盘拼音、t9 九键拼音、wubi 五笔、cangjie 仓颉、hand 手写。 */
    public static String method(Context c) {
        return sp(c).getString("method", "py26");
    }

    public static void setMethod(Context c, String v) {
        sp(c).edit().putString("method", v).apply();
    }

    /** 语音识别语言，BCP-47，如 zh-CN / en-US / ja-JP。 */
    public static String voiceLang(Context c) {
        return sp(c).getString("vlang", "zh-CN");
    }

    public static void setVoiceLang(Context c, String v) {
        sp(c).edit().putString("vlang", v).apply();
    }

    /** 键盘底色不透明度，40–100，默认 100（不透出后面的界面）。 */
    public static int bgAlpha(Context c) {
        int v = sp(c).getInt("bgalpha", 100);
        if (v < 40) v = 40;
        if (v > 100) v = 100;
        return v;
    }

    public static void setBgAlpha(Context c, int v) {
        sp(c).edit().putInt("bgalpha", v).apply();
    }

    /** 悬浮键盘：键盘板离开屏幕底边，可上下拖动。 */
    public static boolean floatOn(Context c) {
        return sp(c).getBoolean("flt", false);
    }

    public static void setFloatOn(Context c, boolean v) {
        sp(c).edit().putBoolean("flt", v).apply();
    }

    /** 悬浮位置，0 贴底、1 贴顶。 */
    public static float floatY(Context c) {
        float v = sp(c).getFloat("flty", 0.45f);
        if (v < 0f) v = 0f;
        if (v > 1f) v = 1f;
        return v;
    }

    public static void setFloatY(Context c, float v) {
        sp(c).edit().putFloat("flty", v).apply();
    }

    private Prefs() {}
}
