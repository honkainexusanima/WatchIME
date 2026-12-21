package com.wanyu.ime;

/** 应用常量与更新源。 */
public final class App {
    public static final String VERSION_NAME = "1.10.0";
    public static final int VERSION_CODE = 23;
    public static final String REPO = "honkainexusanima/WatchIME-update";
    public static final String RAW = "https://raw.githubusercontent.com/honkainexusanima/WatchIME-update/main/";
    public static final String API = "https://api.github.com/repos/honkainexusanima/WatchIME-update/contents/";
    public static final String JSD = "https://cdn.jsdelivr.net/gh/honkainexusanima/WatchIME-update@main/";

    /** 豆包 CDN 镜像索引（国内可直连，索引里的文件地址同样走 CDN）。 */
    public static final String CDN_DICTS = "https://aka.doubaocdn.com/s/veAMqSeoZP";
    public static final String CDN_PACKS = "https://aka.doubaocdn.com/s/F8R2fbL0lO";
    public static final String CDN_THEMES = "https://aka.doubaocdn.com/s/J7gMZRR2V8";
    public static final String CDN_LANGS = "https://aka.doubaocdn.com/s/4cgvjHWqf9";
    public static final String CDN_CODES = "https://aka.doubaocdn.com/s/zRkzOntsm2";

    /** 下载源图标：给诊断页用。 */
    public static final String[] SOURCES = new String[]{
            "https://aka.doubaocdn.com/s/veAMqSeoZP",
            "https://cdn.jsdelivr.net/gh/honkainexusanima/WatchIME-update@main/dicts/index.json",
            "https://raw.githubusercontent.com/honkainexusanima/WatchIME-update/main/dicts/index.json",
            "https://api.github.com/repos/honkainexusanima/WatchIME-update/contents/dicts/index.json?ref=main"
    };

    private App() {}
}
