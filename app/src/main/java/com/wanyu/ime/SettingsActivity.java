package com.wanyu.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;

/** 设置界面：仿 Gboard 设置页（大标题 + 图标行 + 分组卡片 + 二级页）。 */
public class SettingsActivity extends Activity {

    private static final int REQ_DICT = 100;
    private static final int REQ_FONT = 101;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private ScrollView scroll;
    private TextView barTitle;

    // 页内导航：空串是首页，其余是二级页；stack 记录来路，返回键逐层退
    private static final String P_LANG = "lang", P_THEME = "theme", P_PREFS = "prefs",
            P_CORRECT = "correct", P_FONT = "font", P_FONTDOWN = "fontdown", P_DICT = "dict",
            P_USERWORDS = "userwords", P_CLIP = "clip", P_EMOJI = "emoji", P_ADV = "advanced",
            P_DIAG = "diag", P_UPDATE = "update", P_ABOUT = "about", P_DL = "dl",
            P_DICTGROUP = "dictgroup", P_MYPACKS = "mypacks", P_PACK = "pack",
            P_METHOD = "method";
    private String page = "";
    private final ArrayList<String> stack = new ArrayList<String>();
    private String dlTitle = "";
    private ArrayList<DlItem> dlItems;
    private DownloadAction dlAction;
    private String catTitle = "";
    private java.util.LinkedHashMap<String, ArrayList<DlItem>> cats;
    private String diagText;
    private boolean diagRunning;
    private UpdateChecker.Info updInfo;
    private String updErr;
    private boolean updLoading;
    private android.graphics.Typeface pendingFont;
    /** 词库详情页当前看的是哪个包。 */
    private String packFile = "";
    private boolean packExt;
    /** 「检查更新」拿到的各包最新版本号：key → ver。 */
    private java.util.HashMap<String, Integer> packLatest;

    private final class DlItem {
        String name;
        String display;
        String file;
        String key;
        int ver;
        long size;
        String sha;
        String url;
        String url2;
        String group;
    }

    private interface IndexCb {
        void onList(ArrayList<DlItem> items);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF101317);
        buildShell();
        String focus = getIntent() == null ? null : getIntent().getStringExtra("focus");
        if ("lang".equals(focus)) ui.postDelayed(new Runnable() {
            public void run() {
                openPage(P_LANG);
            }
        }, 300);
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 固定头部（返回 + 标题）+ 可滚动内容，仿 Gboard：先小标题栏，再大标题，再圆角分组列表。 */
    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF101317);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6), dp(2), dp(8), dp(2));
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

        IconView back = new IconView(this, IconView.BACK);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(30), dp(30));
        back.setLayoutParams(blp);
        back.setClickable(true);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                backPage();
            }
        });
        bar.addView(back);

        barTitle = new TextView(this);
        barTitle.setText("设置");
        barTitle.setTextColor(0xFFE8EDF5);
        barTitle.setTextSize(14);
        barTitle.setPadding(dp(4), 0, 0, 0);
        bar.addView(barTitle);

        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        bar.addView(gap);

        TextView ver = new TextView(this);
        ver.setText("v" + versionLabel());
        ver.setTextColor(0xFF6E7686);
        ver.setTextSize(8);
        bar.addView(ver);

        root.addView(bar);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(8);
        list.setPadding(pad, 0, pad, dp(20));
        scroll.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        rebuildRows();
    }

    private String titleOf(String p) {
        if (P_LANG.equals(p)) return "语言与输入方式";
        if (P_THEME.equals(p)) return "主题";
        if (P_PREFS.equals(p)) return "偏好设置";
        if (P_CORRECT.equals(p)) return "文字纠正";
        if (P_FONT.equals(p)) return "字体";
        if (P_FONTDOWN.equals(p)) return "下载字体";
        if (P_DICT.equals(p)) return "词典";
        if (P_USERWORDS.equals(p)) return "用户词";
        if (P_CLIP.equals(p)) return "剪贴板";
        if (P_EMOJI.equals(p)) return "表情符号";
        if (P_ADV.equals(p)) return "高级";
        if (P_DIAG.equals(p)) return "下载线路";
        if (P_UPDATE.equals(p)) return "软件更新";
        if (P_ABOUT.equals(p)) return "关于";
        if (P_DL.equals(p)) return dlTitle;
        if (P_DICTGROUP.equals(p)) return catTitle;
        if (P_METHOD.equals(p)) return "输入方式";
        if (P_MYPACKS.equals(p)) return "已下载词库";
        if (P_PACK.equals(p)) return "词库详情";
        return "设置";
    }

    private void openPage(String p) {
        stack.add(page);
        page = p;
        rebuildRows();
        scroll.scrollTo(0, 0);
    }

    private void backPage() {
        if (stack.isEmpty()) {
            finish();
            return;
        }
        page = stack.remove(stack.size() - 1);
        rebuildRows();
        scroll.scrollTo(0, 0);
    }

    @Override
    public void onBackPressed() {
        backPage();
    }

    /** 只重建列表内容，保留滚动位置与头部。 */
    private void refreshRows() {
        final int keep = scroll.getScrollY();
        rebuildRows();
        scroll.post(new Runnable() {
            public void run() {
                scroll.scrollTo(0, keep);
            }
        });
    }

    private void rebuildRows() {
        list.removeAllViews();
        String title = page.length() == 0 ? "腕语输入法" : titleOf(page);
        if (barTitle != null) barTitle.setText(page.length() == 0 ? "设置" : titleOf(page));

        TextView big = new TextView(this);
        big.setText(title);
        big.setTextColor(0xFFF3F6FA);
        big.setTextSize(21);
        big.setPadding(dp(6), dp(6), 0, dp(4));
        list.addView(big);

        if (page.length() == 0) buildHome();
        else buildPage();
    }

    private void buildHome() {
        LinearLayout g1 = group();
        row(g1, IconView.LANG, "语言与输入方式", currentLangLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                openPage(P_LANG);
            }
        });
        row(g1, IconView.THEME, "主题", Prefs.theme(SettingsActivity.this),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openPage(P_THEME);
                    }
                });
        row(g1, IconView.TUNE, "偏好设置",
                "大小 " + Math.round(Prefs.scale(SettingsActivity.this) * 100) + "%，高度 "
                        + Math.round(Prefs.heightScale(SettingsActivity.this) * 100) + "%，振动 "
                        + (Prefs.vib(SettingsActivity.this) ? "开" : "关"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openPage(P_PREFS);
                    }
                });
        row(g1, IconView.CHECK, "文字纠正",
                "繁体 " + (Prefs.trad(SettingsActivity.this) ? "开" : "关")
                        + "，生僻字 " + (Prefs.rare(SettingsActivity.this) ? "开" : "关")
                        + "，联想 " + (Prefs.assoc(SettingsActivity.this) ? "开" : "关"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openPage(P_CORRECT);
                    }
                });
        row(g1, IconView.FONT, "字体", fontLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                openPage(P_FONT);
            }
        });
        list.addView(g1);

        LinearLayout g2 = group();
        row(g2, IconView.BOOK, "词典",
                "用户词 " + Dict.get(this).userWords().size() + " 条 · 已装 "
                        + (dlDicts().size() + extPacks().size()) + " 个包",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openPage(P_DICT);
                    }
                });
        row(g2, IconView.ADV, "输入方式", methodLabel(),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openPage(P_METHOD);
                    }
                });
        row(g2, IconView.CLIP, "剪贴板",
                "最多 " + Prefs.clipMax(this) + " 条，自动保存"
                        + (Prefs.autoClip(this) ? " 开" : " 关"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openPage(P_CLIP);
                    }
                });
        row(g2, IconView.EMOJI, "表情符号", EmojiStore.GROUPS.length + " 组，可搜索",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openPage(P_EMOJI);
                    }
                });
        list.addView(g2);

        LinearLayout g3 = group();
        row(g3, IconView.ADV, "高级", "诊断、更新、启用", new View.OnClickListener() {
            public void onClick(View v) {
                openPage(P_ADV);
            }
        });
        row(g3, IconView.INFO, "关于", "v" + versionLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                openPage(P_ABOUT);
            }
        });
        list.addView(g3);
    }

    private void buildPage() {
        if (P_LANG.equals(page)) pageLang();
        else if (P_THEME.equals(page)) pageTheme();
        else if (P_PREFS.equals(page)) pagePrefs();
        else if (P_CORRECT.equals(page)) pageCorrect();
        else if (P_FONT.equals(page)) pageFont();
        else if (P_FONTDOWN.equals(page)) pageFontDownload();
        else if (P_DICT.equals(page)) pageDict();
        else if (P_USERWORDS.equals(page)) pageUserWords();
        else if (P_CLIP.equals(page)) pageClip();
        else if (P_EMOJI.equals(page)) pageEmoji();
        else if (P_ADV.equals(page)) pageAdvanced();
        else if (P_DIAG.equals(page)) pageDiag();
        else if (P_UPDATE.equals(page)) pageUpdate();
        else if (P_ABOUT.equals(page)) pageAbout();
        else if (P_DL.equals(page)) pageChooser();
        else if (P_DICTGROUP.equals(page)) pageDictGroup();
        else if (P_MYPACKS.equals(page)) pageMyPacks();
        else if (P_PACK.equals(page)) pagePack();
        else if (P_METHOD.equals(page)) pageMethod();
    }

    private void sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFF7C8798);
        t.setTextSize(9);
        t.setPadding(dp(8), dp(10), 0, dp(2));
        list.addView(t);
    }

    /** 说明用的一段文字，放在分组卡片里。 */
    private void note(String text) {
        LinearLayout g = group();
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFF9AA4B4);
        t.setTextSize(9);
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(dp(10), dp(9), dp(10), dp(9));
        g.addView(t);
        list.addView(g);
    }

    // ---------------- 二级页内容 ----------------


    private String methodLabel() {
        String m = Prefs.method(this);
        String n = "全键盘拼音";
        if ("t9".equals(m)) n = "九键拼音";
        else if ("wubi".equals(m)) n = "五笔";
        else if ("cangjie".equals(m)) n = "仓颉";
        else if ("hand".equals(m)) n = "手写";
        return n + " · 语音 " + Prefs.voiceLang(this);
    }

    private static final String[] VOICE_LANGS = {"zh-CN", "zh-TW", "yue-Hant-HK", "en-US", "en-GB",
            "ja-JP", "ko-KR", "fr-FR", "de-DE", "es-ES", "ru-RU"};

    private void pageMethod() {
        final String cur = Prefs.method(this);
        sectionLabel("中文输入方式");
        LinearLayout g = group();
        String[] ids = {"py26", "t9", "wubi", "cangjie", "hand"};
        String[] names = {"全键盘拼音", "九键拼音", "五笔", "仓颉", "手写"};
        String[] subs = {"26 键，支持整句连打、混拼", "数字键带字母，适合小屏",
                "需要下载五笔86 码表", "需要下载仓颉五代码表", "需要下载手写模板"};
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            boolean installed = "py26".equals(id) || "t9".equals(id)
                    || ("wubi".equals(id) && CodeTable.installed(this, "wubi86"))
                    || ("cangjie".equals(id) && CodeTable.installed(this, "cangjie5"))
                    || ("hand".equals(id) && Hand.installed(this));
            String sub = installed ? subs[i] : subs[i] + "（未下载）";
            rowMarked(g, IconView.LANG, names[i], sub, id.equals(cur), new View.OnClickListener() {
                public void onClick(View v) {
                    if ("wubi".equals(id) && !CodeTable.installed(SettingsActivity.this, "wubi86")) {
                        Toast.makeText(SettingsActivity.this, "先在下面下载五笔码表", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if ("cangjie".equals(id) && !CodeTable.installed(SettingsActivity.this, "cangjie5")) {
                        Toast.makeText(SettingsActivity.this, "先在下面下载仓颉码表", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if ("hand".equals(id) && !Hand.installed(SettingsActivity.this)) {
                        Toast.makeText(SettingsActivity.this, "先在下面下载手写模板", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Prefs.setMethod(SettingsActivity.this, id);
                    refreshRows();
                }
            });
        }
        list.addView(g);

        sectionLabel("语音");
        LinearLayout g2 = group();
        row(g2, IconView.EMOJI, "语音语言", Prefs.voiceLang(this), new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("语音识别语言")
                        .setItems(VOICE_LANGS, new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                Prefs.setVoiceLang(SettingsActivity.this, VOICE_LANGS[which]);
                                refreshRows();
                            }
                        }).show();
            }
        });
        boolean perm = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        row(g2, IconView.CHECK, "录音权限", perm ? "已授予" : "未授予，语音输入用不了",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 200);
                    }
                });
        row(g2, IconView.ADV, "语音服务", Voice.available(this) ? "系统识别服务可用" : "系统里没有识别服务",
                null);
        list.addView(g2);

        sectionLabel("下载");
        LinearLayout g3 = group();
        row(g3, IconView.DOWN, "五笔86 码表", packState("codes/wubi86.pack.gz", "约 554KB"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        downloadCodes();
                    }
                });
        row(g3, IconView.DOWN, "仓颉五代码表", packState("codes/cangjie5.pack.gz", "约 162KB"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        downloadCodes();
                    }
                });
        row(g3, IconView.DOWN, "手写模板", packState("codes/hand.pack.gz", "约 867KB，9574 字"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        downloadCodes();
                    }
                });
        list.addView(g3);
    }

    private String packState(String key, String size) {
        int ver = Prefs.packVer(this, key);
        File f = new File(getFilesDir(), key);
        if (f.exists()) return "已安装" + (ver > 0 ? " v" + ver : "") + " · " + size;
        return size;
    }

    private void downloadCodes() {
        downloadList("codes/", "输入方式包", new IndexCb() {
            public void onList(ArrayList<DlItem> items) {
                showDownloadChooser("下载输入方式", items, new DownloadAction() {
                    public void onPick(final DlItem it) {
                        final File dst = new File(CodeTable.dir(SettingsActivity.this), it.file);
                        downloadWithProgress(it, dst, new Runnable() {
                            public void run() {
                                CodeTable.drop(it.file.replace(".pack.gz", ""));
                                Hand.drop();
                                Toast.makeText(SettingsActivity.this, "已安装 " + it.name, Toast.LENGTH_SHORT).show();
                                refreshRows();
                            }
                        });
                    }
                });
            }
        });
    }

    private void pageLang() {
        ArrayList<LangPack> packs = LangPack.installed(this);
        sectionLabel("已安装");
        LinearLayout g = group();
        for (int i = 0; i < packs.size(); i++) {
            final LangPack pk = packs.get(i);
            final boolean cur = pk.id.equals(Prefs.lang(this));
            rowMarked(g, IconView.LANG, pk.name, cur ? "当前使用" : "点按切换为当前", cur,
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            Prefs.setLang(SettingsActivity.this, pk.id);
                            refreshRows();
                        }
                    });
        }
        list.addView(g);
        LinearLayout g2 = group();
        row(g2, IconView.DOWN, "下载更多语言/输入方式", "从 GitHub 取语言包",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        downloadLangs();
                    }
                });
        list.addView(g2);
    }

    private void pageTheme() {
        ArrayList<String> themes = ThemeStore.installed(this);
        sectionLabel("已安装");
        LinearLayout g = group();
        for (int i = 0; i < themes.size(); i++) {
            final String name = themes.get(i);
            final boolean cur = name.equals(Prefs.theme(this));
            rowMarked(g, IconView.THEME, name, cur ? "当前使用" : "点按切换为当前", cur,
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            Prefs.setTheme(SettingsActivity.this, name);
                            refreshRows();
                        }
                    });
        }
        list.addView(g);
        LinearLayout g2 = group();
        row(g2, IconView.DOWN, "下载更多主题", "从 GitHub 取主题包", new View.OnClickListener() {
            public void onClick(View v) {
                downloadThemes();
            }
        });
        list.addView(g2);
    }

    private void pagePrefs() {
        sectionLabel("键盘尺寸");
        LinearLayout g = group();
        sliderRow(g, IconView.TUNE, "键盘大小", 60, 145, Math.round(Prefs.scale(this) * 100), "%",
                new NumSink() {
                    public void set(int v) {
                        Prefs.setScale(SettingsActivity.this, v / 100f);
                    }
                });
        sliderRow(g, IconView.TUNE, "背景不透明", 40, 100, Prefs.bgAlpha(this), "%",
                new NumSink() {
                    public void set(int v) {
                        Prefs.setBgAlpha(SettingsActivity.this, v);
                    }
                });
        sliderRow(g, IconView.TUNE, "键盘高度", 70, 130, Math.round(Prefs.heightScale(this) * 100), "%",
                new NumSink() {
                    public void set(int v) {
                        Prefs.setHeightScale(SettingsActivity.this, v / 100f);
                    }
                });
        list.addView(g);

        LinearLayout g3 = group();
        rowToggle(g3, IconView.TUNE, "悬浮键盘", Prefs.floatOn(this) ? "键盘板可上下拖动" : "已关闭",
                Prefs.floatOn(this), new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setFloatOn(SettingsActivity.this, !Prefs.floatOn(SettingsActivity.this));
                        refreshRows();
                    }
                });
        if (Prefs.floatOn(this)) {
            sliderRow(g3, IconView.TUNE, "悬浮位置", 0, 100, Math.round(Prefs.floatY(this) * 100), "%",
                    new NumSink() {
                        public void set(int v) {
                            Prefs.setFloatY(SettingsActivity.this, v / 100f);
                        }
                    });
        }
        list.addView(g3);
        note("悬浮开启后，键盘板离开屏幕底边，按住顶栏左边的三横手柄上下拖；点板外空白收起键盘。");

        sectionLabel("反馈");
        LinearLayout g2 = group();
        rowToggle(g2, IconView.TUNE, "按键振动", Prefs.vib(this) ? "已开启" : "已关闭", Prefs.vib(this),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setVib(SettingsActivity.this, !Prefs.vib(SettingsActivity.this));
                        refreshRows();
                    }
                });
        list.addView(g2);
    }

    private void pageCorrect() {
        sectionLabel("输出");
        LinearLayout g = group();
        rowToggle(g, IconView.CHECK, "繁体输出", Prefs.trad(this) ? "输入简体，候选里给繁体" : "已关闭",
                Prefs.trad(this), new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setTrad(SettingsActivity.this, !Prefs.trad(SettingsActivity.this));
                        refreshRows();
                    }
                });
        rowToggle(g, IconView.CHECK, "生僻字候选", Prefs.rare(this) ? "同音生僻字也进候选" : "已关闭",
                Prefs.rare(this), new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setRare(SettingsActivity.this, !Prefs.rare(SettingsActivity.this));
                        refreshRows();
                    }
                });
        rowToggle(g, IconView.CHECK, "连续联想", Prefs.assoc(this) ? "上屏后继续给下一个词" : "已关闭",
                Prefs.assoc(this), new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setAssoc(SettingsActivity.this, !Prefs.assoc(SettingsActivity.this));
                        refreshRows();
                    }
                });
        list.addView(g);
    }

    private void pageFont() {
        final ArrayList<String> installed = FontStore.installed(this);
        sectionLabel("已安装");
        LinearLayout g = group();
        rowMarked(g, IconView.FONT, "系统默认", "跟着手表走",
                Prefs.font(this) == null || Prefs.font(this).length() == 0,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setFont(SettingsActivity.this, "");
                        refreshRows();
                    }
                });
        for (int i = 0; i < installed.size(); i++) {
            final String file = installed.get(i);
            FontStore.Item it = FontStore.find(file);
            final boolean cur = file.equals(Prefs.font(this));
            rowMarked(g, IconView.FONT, it == null ? file : it.name, cur ? "当前使用" : "已安装", cur,
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            Prefs.setFont(SettingsActivity.this, file);
                            refreshRows();
                        }
                    });
        }
        list.addView(g);
        LinearLayout g2 = group();
        row(g2, IconView.DOWN, "下载字体", "从 GitHub 取字体文件", new View.OnClickListener() {
            public void onClick(View v) {
                openPage(P_FONTDOWN);
            }
        });
        row(g2, IconView.FONT, "导入本地字体", "选择 ttf / otf 文件", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, REQ_FONT);
            }
        });
        list.addView(g2);
    }

    private void pageFontDownload() {
        ArrayList<FontStore.Item> rest = new ArrayList<FontStore.Item>();
        for (int i = 0; i < FontStore.ITEMS.length; i++) {
            if (FontStore.fileOf(this, FontStore.ITEMS[i].file).exists()) continue;
            rest.add(FontStore.ITEMS[i]);
        }
        if (rest.isEmpty()) {
            note("全部字体都已安装。");
            return;
        }
        sectionLabel("可下载 " + rest.size() + " 款");
        LinearLayout g = group();
        for (int i = 0; i < rest.size(); i++) {
            final FontStore.Item it = rest.get(i);
            row(g, IconView.FONT, it.name, it.label(), new View.OnClickListener() {
                public void onClick(View v) {
                    downloadFontItem(it);
                }
            });
        }
        list.addView(g);
    }

    private void pageDict() {
        sectionLabel("用户词");
        LinearLayout g = group();
        row(g, IconView.BOOK, "用户词", Dict.get(this).userWords().size() + " 条，可逐条删除",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openPage(P_USERWORDS);
                    }
                });
        row(g, IconView.BOOK, "添加用户词", "手动加词，可自带拼音", new View.OnClickListener() {
            public void onClick(View v) {
                addUserWordDialog();
            }
        });
        list.addView(g);

        sectionLabel("词库包");
        LinearLayout g2 = group();
        row(g2, IconView.DOWN, "下载词库", "古诗、时政、物理、游戏等 40 个包", new View.OnClickListener() {
            public void onClick(View v) {
                downloadDicts();
            }
        });
        row(g2, IconView.DOWN, "扩展词库", "并入拼音索引，补低频词", new View.OnClickListener() {
            public void onClick(View v) {
                packsDialog();
            }
        });
        row(g2, IconView.BOOK, "导入词库文件", "从本地选 txt", new View.OnClickListener() {
            public void onClick(View v) {
                pickDictFile();
            }
        });
        list.addView(g2);

        sectionLabel("清理");
        LinearLayout g3 = group();
        row(g3, IconView.ADV, "清空用户词", "只删用户加的，不动内置词库", new View.OnClickListener() {
            public void onClick(View v) {
                final Dict dict = Dict.get(SettingsActivity.this);
                new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle("清空用户词")
                        .setMessage("将删除全部 " + dict.userWords().size() + " 条用户词，确定？")
                        .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d2, int w) {
                                ArrayList<Dict.UserWord> l = new ArrayList<Dict.UserWord>(dict.userWords());
                                for (int i = 0; i < l.size(); i++) dict.removeUserWord(l.get(i).text);
                                refreshRows();
                            }
                        })
                        .setNegativeButton("取消", null).show();
            }
        });
        list.addView(g3);
    }

    private void pageUserWords() {
        ArrayList<Dict.UserWord> words = new ArrayList<Dict.UserWord>(Dict.get(this).userWords());
        if (words.isEmpty()) {
            note("还没有用户词。在上一页点「添加用户词」，或者下载词库包。");
            return;
        }
        sectionLabel("共 " + words.size() + " 条，点按删除");
        LinearLayout g = group();
        int n = Math.min(words.size(), 200);
        for (int i = 0; i < n; i++) {
            final String w = words.get(i).text;
            String py = words.get(i).py;
            row(g, IconView.BOOK, w, py, new View.OnClickListener() {
                public void onClick(View v) {
                    new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle("删除「" + w + "」？")
                            .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d2, int x) {
                                    Dict.get(SettingsActivity.this).removeUserWord(w);
                                    refreshRows();
                                }
                            })
                            .setNegativeButton("取消", null).show();
                }
            });
        }
        list.addView(g);
        if (words.size() > n) note("只列出前 " + n + " 条，其余仍在词库里。");
    }

    private void pageClip() {
        sectionLabel("容量");
        LinearLayout g = group();
        sliderRow(g, IconView.CLIP, "条数上限", 5, 200, Prefs.clipMax(this), " 条", new NumSink() {
            public void set(int v) {
                Prefs.setClipMax(SettingsActivity.this, v);
            }
        });
        list.addView(g);
        note("超出上限时，最早的暂存条目先被顶掉；永久保存的条目不计入上限。");

        sectionLabel("行为");
        LinearLayout g2 = group();
        rowToggle(g2, IconView.CLIP, "自动保存复制内容", Prefs.autoClip(this) ? "复制后自动进暂存" : "已关闭",
                Prefs.autoClip(this), new View.OnClickListener() {
                    public void onClick(View v) {
                        Prefs.setAutoClip(SettingsActivity.this, !Prefs.autoClip(SettingsActivity.this));
                        refreshRows();
                    }
                });
        row(g2, IconView.ADV, "清空暂存", "永久保存的条目留下", new View.OnClickListener() {
            public void onClick(View v) {
                ArrayList<ClipStore.Item> l = ClipStore.load(SettingsActivity.this);
                ClipStore.clearTemp(SettingsActivity.this, l);
                Toast.makeText(SettingsActivity.this, "已清空暂存", Toast.LENGTH_SHORT).show();
            }
        });
        list.addView(g2);
    }

    private void pageEmoji() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < EmojiStore.GROUPS.length; i++) {
            if (i > 0) sb.append("、");
            sb.append(EmojiStore.GROUPS[i]);
        }
        sectionLabel("内容");
        LinearLayout g = group();
        rowStatic(g, IconView.EMOJI, EmojiStore.get(this).size() + " 个",
                EmojiStore.GROUPS.length + " 组：" + sb);
        rowStatic(g, IconView.EMOJI, "搜索", "表情页底部「搜索」，输关键词或 emoji 名");
        rowStatic(g, IconView.EMOJI, "呼出方式", "输入时点顶栏表情键");
        list.addView(g);
    }

    private void pageAdvanced() {
        sectionLabel("排查");
        LinearLayout g = group();
        row(g, IconView.ADV, "下载线路", "逐个测豆包 CDN、jsDelivr、raw、API", new View.OnClickListener() {
            public void onClick(View v) {
                diagText = null;
                diagRunning = false;
                openPage(P_DIAG);
            }
        });
        row(g, IconView.ADV, "软件更新", "当前 v" + versionLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                updInfo = null;
                updErr = null;
                updLoading = false;
                openPage(P_UPDATE);
            }
        });
        list.addView(g);

        sectionLabel("启用");
        LinearLayout g2 = group();
        row(g2, IconView.CHECK, "启用输入法", "去系统设置里勾选并设为当前", new View.OnClickListener() {
            public void onClick(View v) {
                showEnableGuide();
            }
        });
        list.addView(g2);
    }

    private void pageDiag() {
        if (diagText == null) {
            note(diagRunning ? "正在测速…" : "准备测试…");
            if (!diagRunning) {
                diagRunning = true;
                startDiag();
            }
            return;
        }
        String[] lines = diagText.split("\n");
        sectionLabel("结果");
        LinearLayout g = group();
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].length() == 0) continue;
            rowStatic(g, IconView.ADV, lines[i], null);
        }
        list.addView(g);
    }

    private void pageUpdate() {
        if (updInfo == null && updErr == null) {
            note(updLoading ? "正在检查…" : "准备检查…");
            if (!updLoading) {
                updLoading = true;
                startUpdateCheck();
            }
            return;
        }
        if (updErr != null) {
            sectionLabel("检查失败");
            LinearLayout g = group();
            rowStatic(g, IconView.INFO, updErr, null);
            list.addView(g);
            return;
        }
        final UpdateChecker.Info info = updInfo;
        int cur = App.VERSION_CODE;
        try {
            cur = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception ignored) {
        }
        sectionLabel("版本");
        LinearLayout g = group();
        rowStatic(g, IconView.INFO, "当前 " + App.VERSION_NAME, null);
        rowStatic(g, IconView.INFO, "最新 " + info.versionName,
                info.size > 0 ? "包体 " + FontStore.sizeLabel(info.size) : null);
        if (info.notes != null && info.notes.length() > 0) {
            rowStatic(g, IconView.INFO, "更新说明", info.notes);
        }
        list.addView(g);
        if (info.versionCode > cur) {
            LinearLayout g2 = group();
            row(g2, IconView.DOWN, "下载并安装 " + info.versionName, "下载完直接拉起安装",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            downloadUpdate(info);
                        }
                    });
            list.addView(g2);
        } else {
            note("已是最新版本。");
        }
    }

    private void pageAbout() {
        sectionLabel("版本");
        LinearLayout g = group();
        rowStatic(g, IconView.INFO, "腕语输入法 v" + versionLabel(), "包名 com.wanyu.ime");
        rowStatic(g, IconView.INFO, "拼音词库 8 万词条", "表情 " + EmojiStore.get(this).size() + " 个");
        list.addView(g);
        sectionLabel("资源来源");
        LinearLayout g2 = group();
        rowStatic(g2, IconView.INFO, "GitHub", "词库、字体、主题、语言包、软件更新都从这里取");
        list.addView(g2);
    }

    // ---------------- 已下载词库 ----------------

    private static final String KEY_DLDICTS = "dl_dicts";

    /** 学科词库清单（JSON 数组）。老版本导入过、清单里没有的包按目录里的 txt 补登记。 */
    private ArrayList<JSONObject> dlDicts() {
        ArrayList<JSONObject> out = new ArrayList<JSONObject>();
        try {
            JSONArray a = new JSONArray(Prefs.str(this, KEY_DLDICTS, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i));
        } catch (Exception ignored) {
        }
        File dir = new File(getFilesDir(), "dicts");
        File[] fs = dir.listFiles();
        if (fs == null) return out;
        for (int i = 0; i < fs.length; i++) {
            String n = fs[i].getName();
            if (!n.endsWith(".txt")) continue;
            boolean have = false;
            for (int k = 0; k < out.size(); k++) {
                if (n.equals(out.get(k).optString("file"))) have = true;
            }
            if (have) continue;
            try {
                JSONObject o = new JSONObject();
                o.put("file", n);
                o.put("name", n.replace(".txt", ""));
                o.put("ver", 0);
                o.put("count", wordsFile(n).exists() ? countLines(wordsFile(n)) : -1);
                o.put("size", fs[i].length());
                out.add(o);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private void saveDlDicts(ArrayList<JSONObject> l) {
        JSONArray a = new JSONArray();
        for (int i = 0; i < l.size(); i++) a.put(l.get(i));
        Prefs.setStr(this, KEY_DLDICTS, a.toString());
    }

    private File wordsFile(String dictFile) {
        return new File(new File(getFilesDir(), "dicts"), dictFile + ".words");
    }

    private int countLines(File f) {
        int n = 0;
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            while (br.readLine() != null) n++;
            br.close();
        } catch (Exception ignored) {
        }
        return n;
    }

    /** 扩展词库：files/packs/*.idx.gz。 */
    private ArrayList<File> extPacks() {
        ArrayList<File> out = new ArrayList<File>();
        File[] fs = new File(getFilesDir(), "packs").listFiles();
        if (fs == null) return out;
        for (int i = 0; i < fs.length; i++) {
            if (fs[i].getName().endsWith(".idx.gz")) out.add(fs[i]);
        }
        return out;
    }

    private void pageMyPacks() {
        ArrayList<JSONObject> subs = dlDicts();
        sectionLabel("学科词库 " + subs.size() + " 个");
        if (subs.isEmpty()) {
            note("还没有下载过学科词库。回到词典页点「下载词库」。");
        } else {
            LinearLayout g = group();
            for (int i = 0; i < subs.size(); i++) {
                final String file = subs.get(i).optString("file");
                JSONObject o = subs.get(i);
                int ver = o.optInt("ver", 0);
                int cnt = o.optInt("count", -1);
                long size = o.optLong("size", 0);
                String sub = (cnt >= 0 ? cnt + " 词" : "内容未知")
                        + (ver > 0 ? " · v" + ver : "")
                        + (size > 0 ? " · " + FontStore.sizeLabel(size) : "");
                Integer late = packLatest == null ? null : packLatest.get("dicts/" + file);
                if (late != null && late.intValue() > ver) sub += " · 可更新 v" + late;
                row(g, IconView.BOOK, o.optString("name", file), sub, new View.OnClickListener() {
                    public void onClick(View v) {
                        packFile = file;
                        packExt = false;
                        openPage(P_PACK);
                    }
                });
            }
            list.addView(g);
        }

        ArrayList<File> exts = extPacks();
        sectionLabel("扩展词库 " + exts.size() + " 个");
        if (exts.isEmpty()) {
            note("扩展词库是并入拼音索引的低频词包，装不装都不影响主词库。");
        } else {
            LinearLayout g2 = group();
            for (int i = 0; i < exts.size(); i++) {
                final File f = exts.get(i);
                String name = f.getName().replace(".idx.gz", "");
                int ver = Prefs.packVer(this, "packs/" + f.getName());
                Integer late2 = packLatest == null ? null : packLatest.get("packs/" + f.getName());
                String sub2 = "已并入索引" + (ver > 0 ? " · v" + ver : "")
                        + " · " + FontStore.sizeLabel(f.length());
                if (late2 != null && late2.intValue() > ver) sub2 += " · 可更新 v" + late2;
                row(g2, IconView.BOOK, name, sub2, new View.OnClickListener() {
                    public void onClick(View v) {
                        packFile = f.getName();
                        packExt = true;
                        openPage(P_PACK);
                    }
                });
            }
            list.addView(g2);
        }

        LinearLayout g3 = group();
        row(g3, IconView.DOWN, "检查更新", packLatest == null ? "联网比对线上版本" : "已比对，点按重新检查",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        checkPackUpdates();
                    }
                });
        list.addView(g3);
    }

    private void pagePack() {
        if (packExt) {
            File f = new File(new File(getFilesDir(), "packs"), packFile);
            int ver = Prefs.packVer(this, "packs/" + packFile);
            sectionLabel("扩展词库");
            LinearLayout g = group();
            rowStatic(g, IconView.BOOK, packFile.replace(".idx.gz", ""), "并入拼音索引，随主词库一起加载");
            rowStatic(g, IconView.INFO, "版本", ver > 0 ? "v" + ver : "未登记");
            rowStatic(g, IconView.INFO, "大小", FontStore.sizeLabel(f.length()));
            list.addView(g);
            Integer latex = packLatest == null ? null : packLatest.get("packs/" + packFile);
            if (latex != null && latex.intValue() > ver) {
                LinearLayout gu = group();
                row(gu, IconView.DOWN, "更新到 v" + latex, "重新下载并重建索引", new View.OnClickListener() {
                    public void onClick(View v) {
                        updateExt(packFile);
                    }
                });
                list.addView(gu);
            }
            LinearLayout g2 = group();
            row(g2, IconView.ADV, "删除扩展词库", "删完重建索引，大约几秒", new View.OnClickListener() {
                public void onClick(View v) {
                    new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle("删除 " + packFile.replace(".idx.gz", "") + "？")
                            .setMessage("删掉后这部分低频词就查不到了，主词库不受影响。")
                            .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    new File(new File(getFilesDir(), "packs"), packFile).delete();
                                    Prefs.setPackVer(SettingsActivity.this, "packs/" + packFile, 0);
                                    Dict.get(SettingsActivity.this).reload();
                                    Toast.makeText(SettingsActivity.this, "已删除，正在重建索引", Toast.LENGTH_SHORT).show();
                                    backPage();
                                }
                            })
                            .setNegativeButton("取消", null).show();
                }
            });
            list.addView(g2);
            return;
        }

        JSONObject o = null;
        ArrayList<JSONObject> l = dlDicts();
        for (int i = 0; i < l.size(); i++) {
            if (packFile.equals(l.get(i).optString("file"))) o = l.get(i);
        }
        if (o == null) {
            note("这个包已经不在本地了。");
            return;
        }
        final String name = o.optString("name", packFile);
        int ver = o.optInt("ver", 0);
        int cnt = o.optInt("count", -1);
        long size = o.optLong("size", 0);
        Integer late = packLatest == null ? null : packLatest.get("dicts/" + packFile);
        boolean canUp = late != null && late.intValue() > ver;

        sectionLabel("内容");
        LinearLayout g = group();
        rowStatic(g, IconView.BOOK, name, "学科词库");
        rowStatic(g, IconView.INFO, "收词", cnt >= 0 ? cnt + " 条" : "内容未知");
        rowStatic(g, IconView.INFO, "版本", (ver > 0 ? "v" + ver : "未登记")
                + (canUp ? "，线上 v" + late : ""));
        rowStatic(g, IconView.INFO, "大小", size > 0 ? FontStore.sizeLabel(size) : "—");
        list.addView(g);

        if (canUp) {
            LinearLayout g2 = group();
            row(g2, IconView.DOWN, "更新到 v" + late, "重新下载并导入", new View.OnClickListener() {
                public void onClick(View v) {
                    updatePack(packFile);
                }
            });
            list.addView(g2);
        }

        sectionLabel("卸载");
        LinearLayout g3 = group();
        row(g3, IconView.ADV, "删除词库", "只删这个包导入的词", new View.OnClickListener() {
            public void onClick(View v) {
                confirmDeletePack(packFile, name);
            }
        });
        list.addView(g3);
    }

    private void confirmDeletePack(final String file, String name) {
        final ArrayList<String> words = packWords(file);
        String msg = words.isEmpty()
                ? "删除后无法撤销。"
                : "将删除这个包导入的 " + words.size() + " 条词，你自己加的词不受影响。";
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("删除「" + name + "」？")
                .setMessage(msg)
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (!words.isEmpty()) Dict.get(SettingsActivity.this).removeUserWords(words);
                        File dir = new File(getFilesDir(), "dicts");
                        new File(dir, file).delete();
                        wordsFile(file).delete();
                        ArrayList<JSONObject> l = dlDicts();
                        for (int i = l.size() - 1; i >= 0; i--) {
                            if (file.equals(l.get(i).optString("file"))) l.remove(i);
                        }
                        saveDlDicts(l);
                        Toast.makeText(SettingsActivity.this, "已删除", Toast.LENGTH_SHORT).show();
                        backPage();
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    /** 这个包导入了哪些词：优先看清单，老包退回按词库文件推算。 */
    private ArrayList<String> packWords(String file) {
        ArrayList<String> out = new ArrayList<String>();
        File wf = wordsFile(file);
        if (wf.exists()) {
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(wf), "UTF-8"));
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.length() > 0) out.add(line);
                }
                br.close();
                return out;
            } catch (Exception ignored) {
            }
        }
        try {
            File src = new File(new File(getFilesDir(), "dicts"), file);
            String text = ThemeStore.read(src);
            String[] lines = text.split("\n");
            for (int i = 0; i < lines.length; i++) {
                String l = lines[i].trim();
                if (l.length() == 0 || l.startsWith("#")) continue;
                String[] p = l.split("[\t, ]+");
                if (p.length >= 2 && p[0].matches("[a-z]{1,30}")) out.add(p[1]);
                else out.add(p[0]);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void checkPackUpdates() {
        downloadList("dicts/", "", new IndexCb() {
            public void onList(ArrayList<DlItem> items) {
                final java.util.HashMap<String, Integer> m = new java.util.HashMap<String, Integer>();
                for (int i = 0; i < items.size(); i++) {
                    DlItem d = items.get(i);
                    m.put("dicts/" + d.file, Integer.valueOf(d.ver));
                }
                final int n1 = items.size();
                downloadList("packs/", "", new IndexCb() {
                    public void onList(ArrayList<DlItem> items2) {
                        for (int i = 0; i < items2.size(); i++) {
                            DlItem d = items2.get(i);
                            m.put("packs/" + d.file, Integer.valueOf(d.ver));
                        }
                        packLatest = m;
                        Toast.makeText(SettingsActivity.this, "已比对 " + (n1 + items2.size()) + " 个包",
                                Toast.LENGTH_SHORT).show();
                        if (P_MYPACKS.equals(page) || P_PACK.equals(page)) rebuildRows();
                    }
                });
            }
        });
    }

    /** 扩展词库安装：文件进 packs/，登记版本号，重建索引。 */
    private void installExt(final DlItem it) {
        File dir = new File(getFilesDir(), "packs");
        dir.mkdirs();
        downloadWithProgress(it, new File(dir, it.file), new Runnable() {
            public void run() {
                Prefs.setPackVer(SettingsActivity.this, "packs/" + it.file, it.ver);
                Dict.get(SettingsActivity.this).reload();
                Toast.makeText(SettingsActivity.this, "扩展词库已安装，正在重建索引", Toast.LENGTH_LONG).show();
                refreshRows();
            }
        });
    }

    private void updateExt(final String file) {
        downloadList("packs/", "", new IndexCb() {
            public void onList(ArrayList<DlItem> items) {
                for (int i = 0; i < items.size(); i++) {
                    if (file.equals(items.get(i).file)) {
                        installExt(items.get(i));
                        return;
                    }
                }
                Toast.makeText(SettingsActivity.this, "线上找不到这个包了", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updatePack(final String file) {
        downloadList("dicts/", "", new IndexCb() {
            public void onList(ArrayList<DlItem> items) {
                for (int i = 0; i < items.size(); i++) {
                    if (file.equals(items.get(i).file)) {
                        pickDict(items.get(i));
                        return;
                    }
                }
                Toast.makeText(SettingsActivity.this, "线上找不到这个包了", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void pageChooser() {
        if (dlItems == null || dlItems.isEmpty()) {
            note("列表为空。");
            return;
        }
        sectionLabel("共 " + dlItems.size() + " 项，点按下载");
        LinearLayout g = group();
        for (int i = 0; i < dlItems.size(); i++) {
            final DlItem it = dlItems.get(i);
            row(g, IconView.DOWN, it.display == null || it.display.length() == 0 ? it.name : it.display,
                    it.size > 0 ? FontStore.sizeLabel(it.size) : null, new View.OnClickListener() {
                        public void onClick(View v) {
                            if (dlAction != null) dlAction.onPick(it);
                        }
                    });
        }
        list.addView(g);
    }

    private void pageDictGroup() {
        if (cats == null || cats.isEmpty()) {
            note("没有分类。");
            return;
        }
        sectionLabel("选分类");
        LinearLayout g = group();
        final String[] names = cats.keySet().toArray(new String[0]);
        for (int i = 0; i < names.length; i++) {
            final String gn = names[i];
            row(g, IconView.BOOK, gn, cats.get(gn).size() + " 个包", new View.OnClickListener() {
                public void onClick(View v) {
                    showDownloadChooser(gn, cats.get(gn), new DownloadAction() {
                        public void onPick(final DlItem it) {
                            pickDict(it);
                        }
                    });
                }
            });
        }
        list.addView(g);
    }

    private LinearLayout group() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF1A1E25);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), 0x12FFFFFF);
        box.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        box.setLayoutParams(lp);
        return box;
    }

    private void divider(LinearLayout parent) {
        if (parent.getChildCount() > 0) {
            View div = new View(this);
            div.setBackgroundColor(0x10FFFFFF);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f)));
            dlp.leftMargin = dp(38);
            parent.addView(div, dlp);
        }
    }

    /** 一行：图标 + 标题/副标题 + 右侧（箭头或状态字）。 */
    private void addRow(LinearLayout parent, int icon, String title, String sub,
                        View right, boolean clickable, View.OnClickListener l) {
        divider(parent);
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(8), dp(7), dp(6), dp(7));
        if (clickable) {
            line.setClickable(true);
            line.setBackground(ripple());
            line.setOnClickListener(l);
        }

        FrameLayout badge = new FrameLayout(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(22), dp(22));
        plp.rightMargin = dp(8);
        badge.addView(new IconView(this, icon), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        line.addView(badge, plp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(clickable ? 0xFFE9EEF6 : 0xFFC9D3E0);
        t.setTextSize(11.5f);
        texts.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView s = new TextView(this);
            s.setText(sub);
            s.setTextColor(0xFF79818F);
            s.setTextSize(8);
            s.setPadding(0, dp(1), 0, 0);
            s.setMaxLines(3);
            texts.addView(s);
        }
        line.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (right != null) line.addView(right);

        parent.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private View chevron() {
        IconView arrow = new IconView(this, IconView.CHEVRON);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(14), dp(14));
        alp.leftMargin = dp(2);
        arrow.setLayoutParams(alp);
        return arrow;
    }

    private View mark(boolean on) {
        if (on) {
            IconView ck = new IconView(this, IconView.CHECK);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(16), dp(16));
            ck.setLayoutParams(lp);
            return ck;
        }
        return chevron();
    }

    private View state(String text, boolean on) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(9);
        t.setTextColor(on ? 0xFF8FBBFF : 0xFF6E7686);
        t.setPadding(dp(4), 0, dp(2), 0);
        return t;
    }

    /** 可点进去的普通行。 */
    private void row(LinearLayout parent, int icon, String title, String sub, View.OnClickListener l) {
        addRow(parent, icon, title, sub, chevron(), true, l);
    }

    /** 单选行：当前项打勾。 */
    private void rowMarked(LinearLayout parent, int icon, String title, String sub, boolean on,
                           View.OnClickListener l) {
        addRow(parent, icon, title, sub, mark(on), true, l);
    }

    /** 开关行：右侧显示开/关。 */
    private void rowToggle(LinearLayout parent, int icon, String title, String sub, boolean on,
                           View.OnClickListener l) {
        addRow(parent, icon, title, sub, state(on ? "开" : "关", on), true, l);
    }

    /** 只读行，不响应点击。 */
    private void rowStatic(LinearLayout parent, int icon, String title, String sub) {
        addRow(parent, icon, title, sub, null, false, null);
    }

    /** 数值行：标题 + 当前值 + 滑块 + 两侧微调键，页内直接调，不弹窗。 */
    private void sliderRow(LinearLayout parent, int icon, final String title, final int min, final int max,
                           int cur, final String suffix, final NumSink sink) {
        divider(parent);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(8), dp(6), dp(8), dp(4));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout badge = new FrameLayout(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(22), dp(22));
        plp.rightMargin = dp(8);
        badge.addView(new IconView(this, icon), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        top.addView(badge, plp);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(0xFFE9EEF6);
        t.setTextSize(11.5f);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final int[] val = {Math.max(min, Math.min(max, cur))};
        final TextView value = new TextView(this);
        value.setText(val[0] + suffix);
        value.setTextColor(0xFF8FBBFF);
        value.setTextSize(11f);
        top.addView(value);
        box.addView(top);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(30), dp(2), 0, 0);
        final SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(val[0] - min);
        bar.addView(stepButton("－", sb, -1));
        bar.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(stepButton("＋", sb, 1));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                val[0] = min + p;
                value.setText(val[0] + suffix);
                sink.set(val[0]);
            }

            public void onStartTrackingTouch(SeekBar s) {}

            public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(box);
    }

    private GradientDrawable ripple() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x00000000);
        return g;
    }

    private String currentLangLabel() {
        LangPack p = LangPack.get(this, Prefs.lang(this));
        return p.name;
    }

    private String fontLabel() {
        String f = Prefs.font(this);
        if (f == null || f.length() == 0) return "系统默认";
        FontStore.Item it = FontStore.find(f);
        return it == null ? f : it.name;
    }

    // ---------------- 二级设置页（仿 Gboard 的 Preferences / Text correction / Advanced） ----------------

    private void prefsDialog() {
        final String[] items = {
                "键盘大小 · " + Math.round(Prefs.scale(this) * 100) + "%",
                "键盘高度 · " + Math.round(Prefs.heightScale(this) * 100) + "%",
                "按键振动 · " + (Prefs.vib(this) ? "已开启" : "已关闭")
        };
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("偏好设置")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) scaleDialog();
                        else if (w == 1) heightDialog();
                        else {
                            Prefs.setVib(SettingsActivity.this, !Prefs.vib(SettingsActivity.this));
                            refreshRows();
                            prefsDialog();
                        }
                    }
                })
                .setNegativeButton("返回", null).show();
    }

    private void correctDialog() {
        final String[] items = {
                "繁体输出 · " + (Prefs.trad(this) ? "已开启" : "已关闭"),
                "生僻字候选 · " + (Prefs.rare(this) ? "已开启" : "已关闭"),
                "连续联想 · " + (Prefs.assoc(this) ? "已开启" : "已关闭")
        };
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("文字纠正")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) Prefs.setTrad(SettingsActivity.this, !Prefs.trad(SettingsActivity.this));
                        else if (w == 1) Prefs.setRare(SettingsActivity.this, !Prefs.rare(SettingsActivity.this));
                        else Prefs.setAssoc(SettingsActivity.this, !Prefs.assoc(SettingsActivity.this));
                        refreshRows();
                        correctDialog();
                    }
                })
                .setNegativeButton("返回", null).show();
    }

    private void advancedDialog() {
        final String[] items = {"下载诊断", "检查更新 · 当前 v" + versionLabel(), "启用输入法", "返回输入"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("高级")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        if (w == 0) diagnose();
                        else if (w == 1) checkUpdate();
                        else if (w == 2) showEnableGuide();
                        else finish();
                    }
                })
                .setNegativeButton("返回", null).show();
    }

    private void showEnableGuide() {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("启用腕语输入法")
                .setMessage("手表设置 → 语言和输入法 → 勾选并选为当前输入法。\n收起键盘：顶栏最左「▾」。")
                .setPositiveButton("知道了", null).show();
    }

    // ---------------- 图标：纯 Canvas 矢量绘制，避免手表缺字变方框 ----------------

    static final class IconView extends View {
        static final int LANG = 0, THEME = 1, TUNE = 2, CHECK = 3, FONT = 4, BOOK = 5,
                CLIP = 6, EMOJI = 7, ADV = 8, INFO = 9, BACK = 10, CHEVRON = 11, DOWN = 12;

        private final int kind;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        IconView(Context c, int kind) {
            super(c);
            this.kind = kind;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h);
            float cx = w / 2f, cy = h / 2f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.2f, s * 0.075f));
            p.setColor(kind == CHEVRON || kind == BACK ? 0xFF6B7280 : 0xFF9AA4B4);
            switch (kind) {
                case LANG: {
                    cv.drawCircle(cx, cy, s * 0.34f, p);
                    cv.drawOval(new RectF(cx - s * 0.16f, cy - s * 0.34f, cx + s * 0.16f, cy + s * 0.34f), p);
                    cv.drawLine(cx - s * 0.34f, cy, cx + s * 0.34f, cy, p);
                    break;
                }
                case THEME: {
                    cv.drawCircle(cx, cy, s * 0.3f, p);
                    p.setStyle(Paint.Style.FILL);
                    for (int i = 0; i < 5; i++) {
                        double a = Math.PI * 2 * i / 5 - Math.PI / 2;
                        cv.drawCircle(cx + (float) Math.cos(a) * s * 0.15f,
                                cy + (float) Math.sin(a) * s * 0.15f, s * 0.045f, p);
                    }
                    break;
                }
                case TUNE: {
                    cv.drawCircle(cx, cy, s * 0.2f, p);
                    for (int i = 0; i < 8; i++) {
                        double a = Math.PI * 2 * i / 8;
                        float x1 = cx + (float) Math.cos(a) * s * 0.27f;
                        float y1 = cy + (float) Math.sin(a) * s * 0.27f;
                        float x2 = cx + (float) Math.cos(a) * s * 0.37f;
                        float y2 = cy + (float) Math.sin(a) * s * 0.37f;
                        cv.drawLine(x1, y1, x2, y2, p);
                    }
                    break;
                }
                case CHECK: {
                    cv.drawLine(cx - s * 0.3f, cy + s * 0.02f, cx - s * 0.05f, cy + s * 0.26f, p);
                    cv.drawLine(cx - s * 0.05f, cy + s * 0.26f, cx + s * 0.32f, cy - s * 0.24f, p);
                    cv.drawLine(cx - s * 0.22f, cy + s * 0.36f, cx + s * 0.22f, cy + s * 0.36f, p);
                    break;
                }
                case FONT: {
                    p.setStyle(Paint.Style.FILL);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(s * 0.62f);
                    p.setColor(0xFF9AA4B4);
                    cv.drawText("A", cx, cy + s * 0.22f, p);
                    break;
                }
                case BOOK: {
                    path.reset();
                    path.moveTo(cx - s * 0.3f, cy - s * 0.26f);
                    path.lineTo(cx - s * 0.3f, cy + s * 0.28f);
                    path.lineTo(cx, cy + s * 0.18f);
                    path.lineTo(cx + s * 0.3f, cy + s * 0.28f);
                    path.lineTo(cx + s * 0.3f, cy - s * 0.26f);
                    path.lineTo(cx, cy - s * 0.16f);
                    path.close();
                    cv.drawPath(path, p);
                    cv.drawLine(cx, cy - s * 0.16f, cx, cy + s * 0.18f, p);
                    break;
                }
                case CLIP: {
                    cv.drawRoundRect(new RectF(cx - s * 0.24f, cy - s * 0.28f,
                            cx + s * 0.24f, cy + s * 0.32f), s * 0.08f, s * 0.08f, p);
                    cv.drawRoundRect(new RectF(cx - s * 0.1f, cy - s * 0.36f,
                            cx + s * 0.1f, cy - s * 0.2f), s * 0.04f, s * 0.04f, p);
                    break;
                }
                case EMOJI: {
                    cv.drawCircle(cx, cy, s * 0.32f, p);
                    p.setStyle(Paint.Style.FILL);
                    cv.drawCircle(cx - s * 0.12f, cy - s * 0.08f, s * 0.04f, p);
                    cv.drawCircle(cx + s * 0.12f, cy - s * 0.08f, s * 0.04f, p);
                    p.setStyle(Paint.Style.STROKE);
                    RectF m = new RectF(cx - s * 0.15f, cy - s * 0.02f, cx + s * 0.15f, cy + s * 0.18f);
                    cv.drawArc(m, 20, 140, false, p);
                    break;
                }
                case ADV: {
                    float[] ys = {cy - s * 0.22f, cy, cy + s * 0.22f};
                    float[] xs = {cx - s * 0.1f, cx + s * 0.12f, cx - s * 0.04f};
                    for (int i = 0; i < 3; i++) {
                        cv.drawLine(cx - s * 0.32f, ys[i], cx + s * 0.32f, ys[i], p);
                        p.setStyle(Paint.Style.FILL);
                        cv.drawCircle(xs[i], ys[i], s * 0.06f, p);
                        p.setStyle(Paint.Style.STROKE);
                    }
                    break;
                }
                case INFO: {
                    cv.drawCircle(cx, cy, s * 0.32f, p);
                    p.setStyle(Paint.Style.FILL);
                    cv.drawCircle(cx, cy - s * 0.13f, s * 0.045f, p);
                    cv.drawRoundRect(new RectF(cx - s * 0.035f, cy - s * 0.02f,
                            cx + s * 0.035f, cy + s * 0.2f), s * 0.03f, s * 0.03f, p);
                    break;
                }
                case BACK: {
                    cv.drawLine(cx - s * 0.18f, cy, cx + s * 0.22f, cy, p);
                    cv.drawLine(cx - s * 0.18f, cy, cx + s * 0.02f, cy - s * 0.2f, p);
                    cv.drawLine(cx - s * 0.18f, cy, cx + s * 0.02f, cy + s * 0.2f, p);
                    break;
                }
                case DOWN: {
                    cv.drawLine(cx, cy - s * 0.3f, cx, cy + s * 0.14f, p);
                    cv.drawLine(cx - s * 0.17f, cy - s * 0.02f, cx, cy + s * 0.16f, p);
                    cv.drawLine(cx + s * 0.17f, cy - s * 0.02f, cx, cy + s * 0.16f, p);
                    cv.drawLine(cx - s * 0.26f, cy + s * 0.3f, cx + s * 0.26f, cy + s * 0.3f, p);
                    break;
                }
                case CHEVRON:
                default: {
                    cv.drawLine(cx - s * 0.1f, cy - s * 0.22f, cx + s * 0.14f, cy, p);
                    cv.drawLine(cx + s * 0.14f, cy, cx - s * 0.1f, cy + s * 0.22f, p);
                    break;
                }
            }
        }
    }

    /** 数值设置统一走滑块，1% 或 1 条就是最小一格。 */
    private interface NumSink {
        void set(int v);
    }

    private void numDialog(String title, final int min, final int max, int cur,
                           final String suffix, final NumSink sink) {
        final int[] val = {Math.max(min, Math.min(max, cur))};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(8), dp(10), dp(8), 0);

        final TextView tv = new TextView(this);
        tv.setTextSize(18);
        tv.setTextColor(0xFFF3F6FA);
        tv.setGravity(Gravity.CENTER);
        tv.setText(val[0] + suffix + "   " + min + "–" + max);
        box.addView(tv);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        final SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(val[0] - min);
        bar.addView(stepButton("－", sb, -1));
        bar.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(stepButton("＋", sb, 1));
        box.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                val[0] = min + p;
                tv.setText(val[0] + suffix + "   " + min + "–" + max);
                sink.set(val[0]);
            }

            public void onStartTrackingTouch(SeekBar s) {}

            public void onStopTrackingTouch(SeekBar s) {}
        });

        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("完成", null)
                .create();
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface di) {
                refreshRows();
            }
        });
        d.show();
    }

    /** 两侧的微调键：点一下走一格，按住连续走。 */
    private View stepButton(String text, final SeekBar sb, final int delta) {
        final TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(20);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(0xFFF3F6FA);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF2C3444);
        g.setCornerRadius(dp(8));
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lp.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(lp);
        b.setClickable(true);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                move(sb, delta);
            }
        });
        b.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(final View v) {
                final Runnable[] r = new Runnable[1];
                r[0] = new Runnable() {
                    public void run() {
                        if (!v.isPressed()) return;
                        move(sb, delta);
                        ui.postDelayed(this, 70);
                    }
                };
                ui.postDelayed(r[0], 200);
                return true;
            }
        });
        return b;
    }

    private void move(SeekBar sb, int delta) {
        int p = sb.getProgress() + delta;
        if (p < 0) p = 0;
        if (p > sb.getMax()) p = sb.getMax();
        sb.setProgress(p);
    }

    private void scaleDialog() {
        numDialog("键盘大小", 60, 145, Math.round(Prefs.scale(this) * 100), "%", new NumSink() {
            public void set(int v) {
                Prefs.setScale(SettingsActivity.this, v / 100f);
            }
        });
    }

    private void heightDialog() {
        numDialog("键盘高度", 70, 130, Math.round(Prefs.heightScale(this) * 100), "%", new NumSink() {
            public void set(int v) {
                Prefs.setHeightScale(SettingsActivity.this, v / 100f);
            }
        });
    }

    private void clipMaxDialog() {
        numDialog("剪贴板条数", 5, 200, Prefs.clipMax(this), " 条", new NumSink() {
            public void set(int v) {
                Prefs.setClipMax(SettingsActivity.this, v);
            }
        });
    }

    private void downloadLangs() {
        downloadList("langs/", "下载语言包", new IndexCb() {
            public void onList(ArrayList<DlItem> items) {
                showDownloadChooser("选择语言包", items, new DownloadAction() {
                    public void onPick(final DlItem it) {
                        final File dst = new File(LangPack.dir(SettingsActivity.this), it.file);
                        downloadWithProgress(it, dst, new Runnable() {
                            public void run() {
                                Prefs.setLang(SettingsActivity.this, it.file.replace(".json", ""));
                                Toast.makeText(SettingsActivity.this, "语言包已安装", Toast.LENGTH_SHORT).show();
                                backPage();
                            }
                        });
                    }
                });
            }
        });
    }

    private void downloadThemes() {
        downloadList("themes/", "下载主题", new IndexCb() {
            public void onList(ArrayList<DlItem> items) {
                showDownloadChooser("选择主题", items, new DownloadAction() {
                    public void onPick(final DlItem it) {
                        File dst = new File(new File(getFilesDir(), "themes"), it.name + ".json");
                        downloadWithProgress(it, dst, new Runnable() {
                            public void run() {
                                Prefs.setTheme(SettingsActivity.this, it.name);
                                Toast.makeText(SettingsActivity.this, "主题已应用", Toast.LENGTH_SHORT).show();
                                backPage();
                            }
                        });
                    }
                });
            }
        });
    }

    /** 下载一款字体并直接应用。 */
    private void downloadFontItem(final FontStore.Item it) {
        final ProgressDialog pd = progress("下载 " + it.name);
        new Thread(new Runnable() {
            public void run() {
                boolean ok = false;
                String err = "";
                try {
                    File dst = FontStore.fileOf(SettingsActivity.this, it.file);
                    ok = downloadFont(it, dst, pd);
                    if (ok) Prefs.setFont(SettingsActivity.this, it.file);
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final boolean fok = ok;
                final String fe = err;
                ui.post(new Runnable() {
                    public void run() {
                        pd.dismiss();
                        if (fok) {
                            Toast.makeText(SettingsActivity.this, "字体已应用", Toast.LENGTH_SHORT).show();
                            backPage();
                        } else {
                            Toast.makeText(SettingsActivity.this, "下载失败 " + fe, Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }).start();
    }

    private void themeDialog() {
        final ArrayList<String> themes = ThemeStore.installed(this);
        String[] names = new String[themes.size() + 1];
        for (int i = 0; i < themes.size(); i++) names[i] = themes.get(i);
        names[themes.size()] = "下载更多主题…";
        int sel = themes.indexOf(Prefs.theme(this));
        if (sel < 0) sel = 0;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("主题")
                .setSingleChoiceItems(names, sel, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        if (which < themes.size()) {
                            Prefs.setTheme(SettingsActivity.this, themes.get(which));
                            refreshRows();
                        } else {
                            downloadList("themes/", "下载主题", new IndexCb() {
                                public void onList(ArrayList<DlItem> items) {
                                    showDownloadChooser("选择主题", items, new DownloadAction() {
                                        public void onPick(final DlItem it) {
                                            File dst = new File(new File(getFilesDir(), "themes"), it.name + ".json");
                                            downloadWithProgress(it, dst, new Runnable() {
                                                public void run() {
                                                    Prefs.setTheme(SettingsActivity.this, it.name);
                                                    Toast.makeText(SettingsActivity.this, "主题已应用", Toast.LENGTH_SHORT).show();
                                                    refreshRows();
                                                }
                                            });
                                        }
                                    });
                                }
                            });
                        }
                    }
                }).show();
    }

    private void fontDialog() {
        final ArrayList<String> installed = FontStore.installed(this);
        ArrayList<String> names = new ArrayList<String>();
        names.add("系统默认");
        for (int i = 0; i < installed.size(); i++) {
            FontStore.Item it = FontStore.find(installed.get(i));
            names.add(it == null ? installed.get(i) : it.name + "（已安装）");
        }
        names.add("下载字体…");
        names.add("导入本地字体…");
        String[] arr = names.toArray(new String[0]);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("字体")
                .setItems(arr, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            Prefs.setFont(SettingsActivity.this, "");
                            refreshRows();
                        } else if (which <= installed.size()) {
                            Prefs.setFont(SettingsActivity.this, installed.get(which - 1));
                            refreshRows();
                        } else if (which == installed.size() + 1) {
                            fontDownloadDialog();
                        } else {
                            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                            i.addCategory(Intent.CATEGORY_OPENABLE);
                            i.setType("*/*");
                            startActivityForResult(i, REQ_FONT);
                        }
                    }
                }).show();
    }

    private void fontDownloadDialog() {
        ArrayList<FontStore.Item> list = new ArrayList<FontStore.Item>();
        for (int i = 0; i < FontStore.ITEMS.length; i++) {
            if (FontStore.fileOf(this, FontStore.ITEMS[i].file).exists()) continue;
            list.add(FontStore.ITEMS[i]);
        }
        if (list.isEmpty()) {
            Toast.makeText(this, "全部字体已安装", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[list.size()];
        for (int i = 0; i < list.size(); i++) names[i] = list.get(i).label();
        final ArrayList<FontStore.Item> fl = list;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("下载字体")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        final FontStore.Item it = fl.get(which);
                        final ProgressDialog pd = progress("下载 " + it.name);
                        new Thread(new Runnable() {
                            public void run() {
                                boolean ok = false;
                                String err = "";
                                try {
                                    File dst = FontStore.fileOf(SettingsActivity.this, it.file);
                                    ok = downloadFont(it, dst, pd);
                                    if (ok) Prefs.setFont(SettingsActivity.this, it.file);
                                } catch (Exception e) {
                                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                                }
                                final boolean fok = ok;
                                final String fe = err;
                                ui.post(new Runnable() {
                                    public void run() {
                                        pd.dismiss();
                                        if (fok) {
                                            Toast.makeText(SettingsActivity.this, "字体已应用", Toast.LENGTH_SHORT).show();
                                            refreshRows();
                                        } else {
                                            Toast.makeText(SettingsActivity.this, "下载失败 " + fe, Toast.LENGTH_LONG).show();
                                        }
                                    }
                                });
                            }
                        }).start();
                    }
                }).show();
    }

    private boolean downloadFont(FontStore.Item it, File dst, final ProgressDialog pd) {
        try {
            Net.download(it.url1, dst, it.sha, new Net.Progress() {
                public void onProgress(long done, long total) {
                    updateProgress(pd, done, total);
                }
            });
            return true;
        } catch (Exception e) {
            try {
                Net.download(it.url2, dst, it.sha, new Net.Progress() {
                    public void onProgress(long done, long total) {
                        updateProgress(pd, done, total);
                    }
                });
                return true;
            } catch (Exception e2) {
                try {
                    String jsd = "https://cdn.jsdelivr.net/gh/honkainexusanima/MiyousheWatch-update@main/fonts/compressed/"
                            + it.file;
                    Net.download(jsd, dst, it.sha, new Net.Progress() {
                        public void onProgress(long done, long total) {
                            updateProgress(pd, done, total);
                        }
                    });
                    return true;
                } catch (Exception e3) {
                    return false;
                }
            }
        }
    }

    private void updateProgress(final ProgressDialog pd, final long done, final long total) {
        ui.post(new Runnable() {
            public void run() {
                if (total > 0) {
                    pd.setMax(100);
                    pd.setProgress((int) (done * 100 / total));
                }
            }
        });
    }

    private ProgressDialog progress(String title) {
        ProgressDialog pd = new ProgressDialog(this);
        pd.setMessage(title);
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setCancelable(false);
        pd.show();
        return pd;
    }

    // ---------------- 词库 ----------------

    private void dictDialog() {
        String[] items = {"查看/删除用户词", "添加用户词", "下载词库", "扩展词库（可选）", "导入词库文件", "清空用户词"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("词库")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) showUserWords();
                        else if (which == 1) addUserWordDialog();
                        else if (which == 2) downloadDicts();
                        else if (which == 3) packsDialog();
                        else if (which == 4) pickDictFile();
                        else {
                            final Dict dict = Dict.get(SettingsActivity.this);
                            new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle("清空用户词")
                                    .setMessage("将删除全部 " + dict.userWords().size() + " 条用户词，确定？")
                                    .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface d2, int w) {
                                            while (dict.userWords().size() > 0)
                                                dict.removeUserWord(dict.userWords().get(0).text);
                                            refreshRows();
                                        }
                                    })
                                    .setNegativeButton("取消", null).show();
                        }
                    }
                }).show();
    }

    private void showUserWords() {
        final Dict dict = Dict.get(this);
        final ArrayList<Dict.UserWord> words = new ArrayList<Dict.UserWord>(dict.userWords());
        if (words.isEmpty()) {
            Toast.makeText(this, "还没有用户词", Toast.LENGTH_SHORT).show();
            return;
        }
        int n = Math.min(words.size(), 60);
        String[] names = new String[n];
        for (int i = 0; i < n; i++) names[i] = words.get(i).text + "  (" + words.get(i).py + ")";
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("用户词（点按删除）")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        final String w = words.get(which).text;
                        new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                                .setTitle("删除「" + w + "」？")
                                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d2, int x) {
                                        dict.removeUserWord(w);
                                        refreshRows();
                                    }
                                }).setNegativeButton("取消", null).show();
                    }
                }).show();
    }

    private void addUserWordDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(6), dp(12), 0);
        final EditText w = new EditText(this);
        w.setHint("词语，如：腕语输入法");
        w.setTextColor(Color.WHITE);
        w.setHintTextColor(0xFF7A8493);
        final EditText py = new EditText(this);
        py.setHint("拼音（可留空自动生成）");
        py.setTextColor(Color.WHITE);
        py.setHintTextColor(0xFF7A8493);
        py.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(w);
        box.addView(py);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("添加用户词")
                .setView(box)
                .setPositiveButton("添加", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String word = w.getText().toString().trim();
                        String p = py.getText().toString().trim();
                        if (word.length() == 0) return;
                        Dict.get(SettingsActivity.this).addUserWord(word, p);
                        Toast.makeText(SettingsActivity.this, "已添加", Toast.LENGTH_SHORT).show();
                        refreshRows();
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    private void downloadDicts() {
        downloadList("dicts/", "下载词库", new IndexCb() {
            public void onList(ArrayList<DlItem> items) {
                // 词库数量多，先按分类（古诗/历史/物理…）选一层，再选具体词库包
                java.util.LinkedHashMap<String, ArrayList<DlItem>> gs =
                        new java.util.LinkedHashMap<String, ArrayList<DlItem>>();
                for (int i = 0; i < items.size(); i++) {
                    DlItem d = items.get(i);
                    String g = d.group == null || d.group.length() == 0 ? "其他" : d.group;
                    ArrayList<DlItem> bucket = gs.get(g);
                    if (bucket == null) {
                        bucket = new ArrayList<DlItem>();
                        gs.put(g, bucket);
                    }
                    bucket.add(d);
                }
                if (gs.size() > 1) {
                    cats = gs;
                    catTitle = "词库分类";
                    openPage(P_DICTGROUP);
                    return;
                }
                showDownloadChooser("选择词库", items, new DownloadAction() {
                    public void onPick(final DlItem it) {
                        File dst = new File(new File(getFilesDir(), "dicts"), it.file);
                        downloadWithProgress(it, dst, new Runnable() {
                            public void run() {
                                importDictFile(it.file);
                            }
                        });
                    }
                });
            }
        });
    }

    /** 下载并导入单个词库包（分类入口与平铺入口共用）。 */
    private void pickDict(final DlItem it) {
        File dst = new File(new File(getFilesDir(), "dicts"), it.file);
        downloadWithProgress(it, dst, new Runnable() {
            public void run() {
                importDictFile(it.file, it.name, it.ver);
            }
        });
    }

    private void importDictFile(String file) {
        importDictFile(file, null, 0);
    }

    /** 导入词库包，并把「这个包加了哪些词」记到旁边，卸载时按它删。 */
    private void importDictFile(String file, String name, int ver) {
        try {
            File dir = new File(getFilesDir(), "dicts");
            dir.mkdirs();
            File src = new File(dir, file);
            String text = ThemeStore.read(src);
            ArrayList<String> added = Dict.get(SettingsActivity.this).importWordsList(text);

            File wf = new File(dir, file + ".words");
            if (added.size() > 0 || !wf.exists()) {
                OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(wf), "UTF-8");
                for (int i = 0; i < added.size(); i++) w.write(added.get(i) + "\n");
                w.close();
            }

            ArrayList<JSONObject> l = dlDicts();
            boolean found = false;
            for (int i = 0; i < l.size(); i++) {
                JSONObject o = l.get(i);
                if (!file.equals(o.optString("file"))) continue;
                o.put("name", name == null ? file.replace(".txt", "") : name);
                o.put("ver", ver);
                o.put("count", added.size() > 0 ? added.size() : countLines(wf));
                o.put("size", src.length());
                found = true;
            }
            if (!found) {
                JSONObject o = new JSONObject();
                o.put("file", file);
                o.put("name", name == null ? file.replace(".txt", "") : name);
                o.put("ver", ver);
                o.put("count", added.size() > 0 ? added.size() : countLines(wf));
                o.put("size", src.length());
                l.add(o);
            }
            saveDlDicts(l);

            Toast.makeText(SettingsActivity.this, "已导入 " + added.size() + " 条", Toast.LENGTH_LONG).show();
            if (P_DL.equals(page)) backPage();
            else refreshRows();
        } catch (Exception e) {
            Toast.makeText(SettingsActivity.this, "导入失败", Toast.LENGTH_SHORT).show();
        }
    }

    /** 扩展词库：下载后并入拼音索引（不是用户词），补齐低频词汇。 */
    private void packsDialog() {
        downloadList("packs/", "扩展词库", new IndexCb() {
            public void onList(ArrayList<DlItem> items) {
                showDownloadChooser("扩展词库", items, new DownloadAction() {
                    public void onPick(final DlItem it) {
                        installExt(it);
                    }
                });
            }
        });
    }

    private void pickDictFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_DICT);
    }

    // ---------------- 剪贴板 ----------------

    private void clipDialog() {
        String[] items = {"条数上限（当前 " + Prefs.clipMax(this) + "）", "自动保存复制内容（"
                + (Prefs.autoClip(this) ? "开" : "关") + "）", "清空暂存（保留永久）"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("剪贴板")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            clipMaxDialog();
                            d.dismiss();
                        } else if (which == 1) {
                            Prefs.setAutoClip(SettingsActivity.this, !Prefs.autoClip(SettingsActivity.this));
                            refreshRows();
                        } else {
                            ArrayList<ClipStore.Item> l = ClipStore.load(SettingsActivity.this);
                            ClipStore.clearTemp(SettingsActivity.this, l);
                            Toast.makeText(SettingsActivity.this, "已清空暂存", Toast.LENGTH_SHORT).show();
                        }
                    }
                }).show();
    }

    // ---------------- 诊断 ----------------

    private void diagnose() {
        final ProgressDialog pd = progress("测试下载线路");
        new Thread(new Runnable() {
            public void run() {
                final StringBuilder sb = new StringBuilder();
                String[] names = {"豆包 CDN", "jsDelivr", "GitHub raw", "GitHub API"};
                for (int i = 0; i < App.SOURCES.length; i++) {
                    long t0 = System.currentTimeMillis();
                    String r;
                    try {
                        String body = Net.getText(App.SOURCES[i], 9000);
                        r = "正常 (" + body.length() + " 字节)";
                    } catch (Exception e) {
                        String m = e.getMessage() == null ? e.toString() : e.getMessage();
                        if (m.length() > 60) m = m.substring(0, 60) + "…";
                        r = "失败: " + m;
                    }
                    sb.append(names[i]).append(" · ").append(System.currentTimeMillis() - t0).append("ms · ")
                            .append(r).append('\n');
                }
                ui.post(new Runnable() {
                    public void run() {
                        pd.dismiss();
                        new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                                .setTitle("下载线路")
                                .setMessage(sb.toString())
                                .setPositiveButton("知道了", null).show();
                    }
                });
            }
        }).start();
    }

    /** 逐条测源，结果写进 diagText，页面自己重绘。 */
    private void startDiag() {
        new Thread(new Runnable() {
            public void run() {
                final StringBuilder sb = new StringBuilder();
                String[] names = {"豆包 CDN", "jsDelivr", "GitHub raw", "GitHub API"};
                for (int i = 0; i < App.SOURCES.length; i++) {
                    long t0 = System.currentTimeMillis();
                    String r;
                    try {
                        String body = Net.getText(App.SOURCES[i], 9000);
                        r = "正常 " + body.length() + " 字节";
                    } catch (Exception e) {
                        String m = e.getMessage() == null ? e.toString() : e.getMessage();
                        if (m.length() > 40) m = m.substring(0, 40) + "…";
                        r = "失败 " + m;
                    }
                    sb.append(names[i]).append("  ").append(System.currentTimeMillis() - t0)
                            .append("ms  ").append(r).append('\n');
                }
                ui.post(new Runnable() {
                    public void run() {
                        diagText = sb.toString().trim();
                        diagRunning = false;
                        if (P_DIAG.equals(page)) rebuildRows();
                    }
                });
            }
        }).start();
    }

    private void startUpdateCheck() {
        UpdateChecker.check(new UpdateChecker.Callback() {
            public void onResult(final UpdateChecker.Info info, final String error) {
                ui.post(new Runnable() {
                    public void run() {
                        updLoading = false;
                        if (error != null || info == null) {
                            updErr = error == null ? "网络异常" : error;
                        } else {
                            updInfo = info;
                        }
                        if (P_UPDATE.equals(page)) rebuildRows();
                    }
                });
            }
        });
    }

    // ---------------- 更新 ----------------

    private void checkUpdate() {
        final ProgressDialog pd = progress("检查更新");
        UpdateChecker.check(new UpdateChecker.Callback() {
            public void onResult(final UpdateChecker.Info info, final String error) {
                ui.post(new Runnable() {
                    public void run() {
                        pd.dismiss();
                        if (error != null || info == null) {
                            new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle("检查失败")
                                    .setMessage(error == null ? "网络异常" : error)
                                    .setPositiveButton("确定", null).show();
                            return;
                        }
                        int cur = App.VERSION_CODE;
                        try {
                            cur = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
                        } catch (Exception ignored) {
                        }
                        if (info.versionCode <= cur) {
                            new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle("已是最新版本")
                                    .setMessage("当前 " + App.VERSION_NAME + "\n最新 " + info.versionName)
                                    .setPositiveButton("确定", null).show();
                            return;
                        }
                        new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                                .setTitle("发现新版本 " + info.versionName)
                                .setMessage(info.notes + (info.size > 0 ? "\n\n大小 " + FontStore.sizeLabel(info.size) : ""))
                                .setPositiveButton("下载并安装", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        downloadUpdate(info);
                                    }
                                })
                                .setNegativeButton("稍后", null).show();
                    }
                });
            }
        });
    }

    private void downloadUpdate(final UpdateChecker.Info info) {
        final ProgressDialog pd = progress("下载更新");
        new Thread(new Runnable() {
            public void run() {
                final File dst = new File(new File(getFilesDir(), "update"), "WatchIME-" + info.versionName + ".apk");
                boolean ok = false;
                String err = "";
                try {
                    Net.download(info.apkUrlDoubao, dst, info.sha256, new Net.Progress() {
                        public void onProgress(long done, long total) {
                            updateProgress(pd, done, total);
                        }
                    });
                    ok = true;
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                    try {
                        Net.download(info.apkUrlGithub, dst, info.sha256, new Net.Progress() {
                            public void onProgress(long done, long total) {
                                updateProgress(pd, done, total);
                            }
                        });
                        ok = true;
                    } catch (Exception e2) {
                        err = e2.getMessage() == null ? e2.toString() : e2.getMessage();
                    }
                }
                final boolean fok = ok;
                final String fe = err;
                ui.post(new Runnable() {
                    public void run() {
                        pd.dismiss();
                        if (fok) installApk(dst);
                        else Toast.makeText(SettingsActivity.this, "下载失败 " + fe, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void installApk(File f) {
        // Android 8+ 需要「安装未知应用」授权，否则点安装没有任何反应
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                if (!getPackageManager().canRequestPackageInstalls()) {
                    Toast.makeText(this, "请先允许腕语输入法安装应用", Toast.LENGTH_LONG).show();
                    Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName()));
                    s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(s);
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            Uri uri = ApkProvider.uriFor(this, f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "没有可用的安装器，安装包已存到：\n" + f.getAbsolutePath(),
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------------- 下载索引 ----------------

    private interface DownloadAction {
        void onPick(DlItem it);
    }

    private String indexMirror(String path) {
        if ("dicts/".equals(path)) return App.CDN_DICTS;
        if ("packs/".equals(path)) return App.CDN_PACKS;
        if ("themes/".equals(path)) return App.CDN_THEMES;
        if ("langs/".equals(path)) return App.CDN_LANGS;
        if ("codes/".equals(path)) return App.CDN_CODES;
        return null;
    }

    private String versionLabel() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return App.VERSION_NAME;
        }
    }

    private void downloadList(final String path, final String title, final IndexCb cb) {
        final ProgressDialog pd = progress("获取列表");
        new Thread(new Runnable() {
            public void run() {
                ArrayList<DlItem> items = new ArrayList<DlItem>();
                String err = null;
                try {
                    // 先取最新索引（GitHub / jsDelivr 会随仓库更新），都不通时退回豆包 CDN 快照
                    String cdn = indexMirror(path);
                    ArrayList<String> urls = new ArrayList<String>();
                    urls.add(App.RAW + path + "index.json?t=" + System.currentTimeMillis());
                    urls.add(App.JSD + path + "index.json");
                    if (cdn != null) urls.add(cdn);
                    String body = Net.getTextFrom(urls.toArray(new String[0]), 9000);
                    JSONObject o = new JSONObject(body);
                    JSONArray arr = o.optJSONArray("items");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject it = arr.getJSONObject(i);
                            DlItem d = new DlItem();
                            d.name = it.optString("name", it.optString("file"));
                            d.file = it.optString("file");
                            d.size = it.optLong("size", 0);
                            d.sha = it.optString("sha256", "");
                            d.ver = it.optInt("ver", 1);
                            d.url = it.optString("url", App.RAW + path + d.file);
                            d.url2 = App.RAW + path + d.file;
                            d.group = it.optString("group", "");
                            d.key = path + d.file;
                            if (d.file.length() > 0) items.add(d);
                        }
                    }
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                for (int i = 0; i < items.size(); i++) {
                    DlItem d = items.get(i);
                    int ins = Prefs.packVer(SettingsActivity.this, d.key);
                    boolean has = installedFile(path, d).exists();
                    if (ins <= 0 && has) ins = d.ver;
                    if (ins > 0 && d.ver > ins) {
                        d.display = d.name + " · 可更新 v" + d.ver;
                    } else if (ins > 0) {
                        d.display = d.name + " · 已装 v" + ins;
                    } else {
                        d.display = d.name + " · 未安装";
                    }
                }
                final ArrayList<DlItem> fl = items;
                final String fe = err;
                ui.post(new Runnable() {
                    public void run() {
                        pd.dismiss();
                        if (fl.isEmpty()) {
                            Toast.makeText(SettingsActivity.this, "列表获取失败 " + (fe == null ? "" : fe), Toast.LENGTH_LONG).show();
                        } else {
                            cb.onList(fl);
                        }
                    }
                });
            }
        }).start();
    }

    private File installedFile(String path, DlItem d) {
        if ("langs/".equals(path)) return new File(LangPack.dir(this), d.file);
        if ("themes/".equals(path)) return new File(new File(getFilesDir(), "themes"), d.name + ".json");
        return new File(new File(getFilesDir(), path), d.file);
    }

    private void showDownloadChooser(String title, ArrayList<DlItem> items, DownloadAction action) {
        dlTitle = title;
        dlItems = items;
        dlAction = action;
        openPage(P_DL);
    }

    private void downloadWithProgress(final DlItem it, final File dst, final Runnable done) {
        final ProgressDialog pd = progress("下载 " + it.name);
        new Thread(new Runnable() {
            public void run() {
                boolean ok = false;
                String err = "";
                try {
                    Net.downloadFrom(new String[]{it.url, it.url2}, dst, it.sha, new Net.Progress() {
                        public void onProgress(long d, long t) {
                            updateProgress(pd, d, t);
                        }
                    });
                    ok = true;
                } catch (Exception e) {
                    err = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final boolean fok = ok;
                final String fe = err;
                if (fok) Prefs.setPackVer(SettingsActivity.this, it.key, it.ver);
                ui.post(new Runnable() {
                    public void run() {
                        pd.dismiss();
                        if (fok) done.run();
                        else Toast.makeText(SettingsActivity.this, "下载失败 " + fe, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    // ---------------- 文件选择 ----------------

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (req == REQ_FONT) {
                InputStream in = getContentResolver().openInputStream(uri);
                String name = "imported-" + System.currentTimeMillis() + ".ttf";
                File dst = new File(FontStore.fontDir(this), name);
                FileOutputStream out = new FileOutputStream(dst);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.close();
                in.close();
                Prefs.setFont(this, name);
                Toast.makeText(this, "字体已导入并应用", Toast.LENGTH_SHORT).show();
                refreshRows();
            } else if (req == REQ_DICT) {
                InputStream in = getContentResolver().openInputStream(uri);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
                String text = new String(out.toByteArray(), "UTF-8");
                String seg = uri.getLastPathSegment();
                if (seg == null || seg.length() == 0) seg = "本地词库";
                File dir = new File(getFilesDir(), "dicts");
                dir.mkdirs();
                String file = "local-" + System.currentTimeMillis() + ".txt";
                OutputStreamWriter w = new OutputStreamWriter(new FileOutputStream(new File(dir, file)), "UTF-8");
                w.write(text);
                w.close();
                importDictFile(file, seg, 0);
            }
        } catch (Exception e) {
            Toast.makeText(this, "导入失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
