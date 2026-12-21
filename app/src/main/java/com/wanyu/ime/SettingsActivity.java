package com.wanyu.ime;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;

/** 设置界面：键盘、语言、主题、字体、词库、剪贴板、更新。 */
public class SettingsActivity extends Activity {

    private static final int REQ_DICT = 100;
    private static final int REQ_FONT = 101;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout list;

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
        getWindow().setStatusBarColor(0xFF0B0E13);
        buildUi();
        String focus = getIntent() == null ? null : getIntent().getStringExtra("focus");
        if ("lang".equals(focus)) ui.postDelayed(new Runnable() {
            public void run() {
                langDialog();
            }
        }, 300);
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0B0E13);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(8);
        list.setPadding(pad, pad, pad, dp(24));
        sv.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView t = new TextView(this);
        t.setText("腕语输入法");
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(19);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, dp(2));
        list.addView(t);

        TextView sub = new TextView(this);
        sub.setText("版本 " + App.VERSION_NAME + " · 26键拼音 · 全功能手表输入法");
        sub.setTextColor(0xFF8A93A3);
        sub.setTextSize(10);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 0, 0, dp(8));
        list.addView(sub);

        addRow("键盘大小", "当前 " + Math.round(Prefs.scale(this) * 100) + "%", new View.OnClickListener() {
            public void onClick(View v) {
                scaleDialog();
            }
        });
        addRow("键盘高度", new String[]{"紧凑", "标准", "宽松"}[Prefs.rowSize(SettingsActivity.this)],
                new View.OnClickListener() {
                    public void onClick(View v) {
                        heightDialog();
                    }
                });
        addRow("输入语言与输入方式", currentLangLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                langDialog();
            }
        });
        addRow("繁体输出", Prefs.trad(this) ? "已开启（候选与上屏转繁体）" : "已关闭", new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setTrad(SettingsActivity.this, !Prefs.trad(SettingsActivity.this));
                refreshRows();
            }
        });
        addRow("生僻字候选", Prefs.rare(this) ? "已开启（Unihan 扩展字）" : "已关闭", new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setRare(SettingsActivity.this, !Prefs.rare(SettingsActivity.this));
                refreshRows();
            }
        });
        addRow("连续联想", Prefs.assoc(this) ? "已开启（学习你的用词习惯）" : "已关闭", new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setAssoc(SettingsActivity.this, !Prefs.assoc(SettingsActivity.this));
                refreshRows();
            }
        });
        addRow("主题", Prefs.theme(this) + " · 可下载更多", new View.OnClickListener() {
            public void onClick(View v) {
                themeDialog();
            }
        });
        addRow("字体", fontLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                fontDialog();
            }
        });
        addRow("词库", "用户词 " + Dict.get(this).userWords().size() + " 条 · 可下载/导入", new View.OnClickListener() {
            public void onClick(View v) {
                dictDialog();
            }
        });
        addRow("剪贴板", "最多 " + Prefs.clipMax(this) + " 条 · 自动保存"
                + (Prefs.autoClip(this) ? "开" : "关"), new View.OnClickListener() {
            public void onClick(View v) {
                clipDialog();
            }
        });
        addRow("按键振动", Prefs.vib(this) ? "已开启" : "已关闭", new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setVib(SettingsActivity.this, !Prefs.vib(SettingsActivity.this));
                refreshRows();
            }
        });
        addRow("下载诊断", "看看哪条下载线路通", new View.OnClickListener() {
            public void onClick(View v) {
                diagnose();
            }
        });
        addRow("检查更新", "当前版本 " + versionLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                checkUpdate();
            }
        });
        addRow("启用输入法", "设置 → 语言和输入法 → 当前输入法", new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle("启用腕语输入法")
                        .setMessage("1. 打开手表「设置」\n2. 进入「语言和输入法 / 输入法」\n3. 勾选「腕语输入法」\n4. 在「当前输入法」中选择「腕语输入法」\n\n点击输入框即可弹出键盘。\n\n收起键盘：键盘顶栏最左侧「▾」。")
                        .setPositiveButton("知道了", null).show();
            }
        });
        addRow("返回输入", "关闭设置，回到刚才的输入框", new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        addRow("关于", "纯本地拼音引擎 · 无广告 · 无联网词库上报", new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle("关于腕语输入法")
                        .setMessage("版本 " + versionLabel() + "\n\n拼音词库 18 万条、表情 1900+、繁简转换、剪贴板、主题与字体下载。\n\n更新与字体、主题、语言包均来自 GitHub 公开仓库，可离线使用核心输入。")
                        .setPositiveButton("关闭", null).show();
            }
        });

        setContentView(sv);
    }

    private void refreshRows() {
        list.removeAllViews();
        buildUi();
    }

    private String currentLangLabel() {
        LangPack p = LangPack.get(this, Prefs.lang(this));
        return p.name + " · 可下载更多语言包";
    }

    private String fontLabel() {
        String f = Prefs.font(this);
        if (f == null || f.length() == 0) return "系统默认 · 可下载/导入字体";
        FontStore.Item it = FontStore.find(f);
        return (it == null ? f : it.name) + " · 可更换";
    }

    private GradientDrawable card() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x16FFFFFF);
        g.setCornerRadius(dp(9));
        g.setStroke(dp(1), 0x14FFFFFF);
        return g;
    }

    private void addRow(String title, String sub, View.OnClickListener l) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(card());
        box.setPadding(dp(10), dp(7), dp(10), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(5);
        box.setLayoutParams(lp);
        box.setClickable(true);
        box.setOnClickListener(l);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(0xFFF2F5FA);
        t.setTextSize(13);
        box.addView(t);

        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(0xFF8A93A3);
        s.setTextSize(9);
        s.setPadding(0, dp(2), 0, 0);
        box.addView(s);

        list.addView(box);
    }

    private void scaleDialog() {
        final String[] items = {"很小 70%", "小 85%", "标准 100%", "大 115%", "很大 130%"};
        final float[] vals = {0.7f, 0.85f, 1f, 1.15f, 1.3f};
        int sel = 2;
        for (int i = 0; i < vals.length; i++) if (Math.abs(vals[i] - Prefs.scale(this)) < 0.01f) sel = i;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("键盘大小")
                .setSingleChoiceItems(items, sel, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Prefs.setScale(SettingsActivity.this, vals[which]);
                        d.dismiss();
                        refreshRows();
                    }
                }).show();
    }

    private void heightDialog() {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("键盘高度")
                .setSingleChoiceItems(new String[]{"紧凑", "标准", "宽松"}, Prefs.rowSize(this),
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                Prefs.setRowSize(SettingsActivity.this, which);
                                d.dismiss();
                                refreshRows();
                            }
                        }).show();
    }

    private void langDialog() {
        final ArrayList<LangPack> packs = LangPack.installed(this);
        String[] names = new String[packs.size() + 1];
        for (int i = 0; i < packs.size(); i++) names[i] = packs.get(i).name;
        names[packs.size()] = "下载更多语言/输入方式…";
        int sel = 0;
        for (int i = 0; i < packs.size(); i++) if (packs.get(i).id.equals(Prefs.lang(this))) sel = i;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("输入语言与输入方式")
                .setSingleChoiceItems(names, sel, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        if (which < packs.size()) {
                            Prefs.setLang(SettingsActivity.this, packs.get(which).id);
                            refreshRows();
                        } else {
                            downloadList("langs/", "下载语言包", new IndexCb() {
                                public void onList(ArrayList<DlItem> items) {
                                    showDownloadChooser("选择语言包", items, new DownloadAction() {
                                        public void onPick(final DlItem it) {
                                            final File dst = new File(LangPack.dir(SettingsActivity.this), it.file);
                                            downloadWithProgress(it, dst, new Runnable() {
                                                public void run() {
                                                    Prefs.setLang(SettingsActivity.this, it.file.replace(".json", ""));
                                                    Toast.makeText(SettingsActivity.this, "语言包已安装", Toast.LENGTH_SHORT).show();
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
                    final String[] gnames = gs.keySet().toArray(new String[0]);
                    String[] labels = new String[gnames.length];
                    for (int i = 0; i < gnames.length; i++) {
                        labels[i] = gnames[i] + "（" + gs.get(gnames[i]).size() + "）";
                    }
                    final java.util.LinkedHashMap<String, ArrayList<DlItem>> fgs = gs;
                    new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle("词库分类")
                            .setItems(labels, new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d0, int which) {
                                    String g = gnames[which];
                                    showDownloadChooser(g, fgs.get(g), new DownloadAction() {
                                        public void onPick(final DlItem it) {
                                            pickDict(it);
                                        }
                                    });
                                }
                            })
                            .setNegativeButton("取消", null).show();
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
                importDictFile(it.file);
            }
        });
    }

    private void importDictFile(String file) {
        try {
            String s = ThemeStore.read(new File(new File(getFilesDir(), "dicts"), file));
            int n = Dict.get(SettingsActivity.this).importWords(s);
            Toast.makeText(SettingsActivity.this, "已导入 " + n + " 条", Toast.LENGTH_LONG).show();
            refreshRows();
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
                        File dir = new File(getFilesDir(), "packs");
                        dir.mkdirs();
                        downloadWithProgress(it, new File(dir, it.file), new Runnable() {
                            public void run() {
                                Dict.get(SettingsActivity.this).reload();
                                Toast.makeText(SettingsActivity.this, "扩展词库已安装，正在重建索引", Toast.LENGTH_LONG).show();
                                refreshRows();
                            }
                        });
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
                            final String[] opts = {"10", "20", "30", "50", "100"};
                            new AlertDialog.Builder(SettingsActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                                    .setTitle("条数上限")
                                    .setItems(opts, new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface d2, int w) {
                                            Prefs.setClipMax(SettingsActivity.this, Integer.parseInt(opts[w]));
                                            refreshRows();
                                        }
                                    }).show();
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

    private void showDownloadChooser(String title, final ArrayList<DlItem> items, final DownloadAction action) {
        String[] names = new String[items.size()];
        for (int i = 0; i < items.size(); i++) names[i] = items.get(i).display;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title)
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        action.onPick(items.get(which));
                    }
                }).show();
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
                int added = Dict.get(this).importWords(new String(out.toByteArray(), "UTF-8"));
                Toast.makeText(this, "已导入 " + added + " 条", Toast.LENGTH_LONG).show();
                refreshRows();
            }
        } catch (Exception e) {
            Toast.makeText(this, "导入失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
