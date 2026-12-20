package com.wanyu.ime;

import android.content.Context;
import android.graphics.Typeface;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;

/** 字体：沿用米游社手表版的在线字体方案（豆包 CDN + GitHub 双源，sha256 校验）。 */
public final class FontStore {

    public static final class Item {
        public final String name;
        public final String file;
        public final long size;
        public final String sha;
        public final String url1;
        public final String url2;

        Item(String n, String f, long s, String sha, String u1, String u2) {
            name = n;
            file = f;
            size = s;
            this.sha = sha;
            url1 = u1;
            url2 = u2;
        }

        public String label() {
            return name + " · " + sizeLabel(size);
        }
    }

    private static final String GH = "https://raw.githubusercontent.com/honkainexusanima/MiyousheWatch-update/main/fonts/compressed/";

    public static final Item[] ITEMS = new Item[]{
            new Item("原神", "yuanshen.ttf", 2217628L,
                    "370c36ae8d72cc9fff2f23023b04f6a4977261902c4c277d001b667a3d17675a",
                    "https://aka.doubaocdn.com/s/oAT4T9F5b2", GH + "yuanshen.ttf"),
            new Item("崩坏因缘精灵", "honkai-anima.ttf", 3265320L,
                    "0396b47256b3adbe1517a8d09280de5fc53debb5f1de4d798792e886f7567a68",
                    "https://aka.doubaocdn.com/s/ti7glrU0oI", GH + "honkai-anima.ttf"),
            new Item("崩铁官方字幕", "hsr-subtitle.ttf", 3740536L,
                    "3d8b4615afb38e94dd879e6272096a43f78035ba2bb3ce327c55261133cda4e7",
                    "https://aka.doubaocdn.com/s/4C2nDc8tBG", GH + "hsr-subtitle.ttf"),
            new Item("崩铁港澳台", "hsr-hmt.ttf", 1230444L,
                    "625c2e8ff306347b920ea69fe336c6cbf03d9631450855fb9f5c925d14bc0491",
                    "https://aka.doubaocdn.com/s/ORCkdpQ7tx", GH + "hsr-hmt.ttf"),
            new Item("崩铁游戏内建", "hsr-ingame.ttf", 2016800L,
                    "7c4731bbb2d109f7ec2fcc6ee2536362802a8be8195a166a65c4ecf830554789",
                    "https://aka.doubaocdn.com/s/2DH1wymEmh", GH + "hsr-ingame.ttf"),
            new Item("星布谷地", "xingbugudi.ttf", 2008304L,
                    "a8721d7c4aa3e6f151c3a61e5bb21f4ec17c6302f7a4c2d31b0ef3a124b9d05e",
                    "https://aka.doubaocdn.com/s/o20U91xTUL", GH + "xingbugudi.ttf"),
            new Item("绝区零粗", "zzz-bold.ttf", 1875092L,
                    "b24427a5556091e720f7d19d68034fe7745874ed9f73e977f288d8546a43da6d",
                    "https://aka.doubaocdn.com/s/oaJOVAZcas", GH + "zzz-bold.ttf"),
            new Item("绝区零细", "zzz-light.ttf", 1625260L,
                    "7ccb9cc0ee2f1341b59fa2661e8c45ebc55e57082698ef80a7a26836ce2981e1",
                    "https://aka.doubaocdn.com/s/0MbEughNSw", GH + "zzz-light.ttf"),
            new Item("学习强国", "xuexiqiangguo.ttf", 2690888L,
                    "92768fff21480dfe4afecb5fdb12d5a310cd890e91553e996fdf18000985c164",
                    "https://aka.doubaocdn.com/s/OVANRydAmO", GH + "xuexiqiangguo.ttf")
    };

    public static File fontDir(Context c) {
        File d = new File(c.getFilesDir(), "fonts");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static ArrayList<String> installed(Context c) {
        ArrayList<String> r = new ArrayList<String>();
        File[] fs = fontDir(c).listFiles();
        if (fs != null) {
            for (int i = 0; i < fs.length; i++) {
                if (fs[i].getName().toLowerCase().endsWith(".ttf")
                        || fs[i].getName().toLowerCase().endsWith(".otf")) r.add(fs[i].getName());
            }
        }
        return r;
    }

    public static File fileOf(Context c, String name) {
        return new File(fontDir(c), name);
    }

    public static Typeface typeface(Context c) {
        String n = Prefs.font(c);
        if (n == null || n.length() == 0) return Typeface.DEFAULT;
        try {
            File f = fileOf(c, n);
            if (f.exists()) return Typeface.createFromFile(f);
        } catch (Exception e) {
            Log.w("WanYuFont", "typeface " + n, e);
        }
        return Typeface.DEFAULT;
    }

    public static Item find(String file) {
        for (int i = 0; i < ITEMS.length; i++) if (ITEMS[i].file.equals(file)) return ITEMS[i];
        return null;
    }

    public static String sizeLabel(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(java.util.Locale.CHINA, "%.1f MB", bytes / 1048576.0);
        }
        return String.format(java.util.Locale.CHINA, "%.0f KB", bytes / 1024.0);
    }

    private FontStore() {}
}
