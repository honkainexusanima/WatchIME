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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;

/** 设置界面：仿 Gboard 设置页（大标题 + 图标行 + 分组卡片 + 二级页）。 */
public class SettingsActivity extends Activity {

    private static final int REQ_DICT = 100;
    private static final int REQ_FONT = 101;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private ScrollView scroll;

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
                langDialog();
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
                finish();
            }
        });
        bar.addView(back);

        TextView title = new TextView(this);
        title.setText("设置");
        title.setTextColor(0xFFE8EDF5);
        title.setTextSize(14);
        title.setPadding(dp(4), 0, 0, 0);
        bar.addView(title);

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

        // 大标题（Gboard 的 Settings 大字）
        TextView big = new TextView(this);
        big.setText("腕语输入法");
        big.setTextColor(0xFFF3F6FA);
        big.setTextSize(21);
        big.setPadding(dp(6), dp(6), 0, dp(4));
        list.addView(big);

        // 组 1：键盘
        LinearLayout g1 = group();
        row(g1, IconView.LANG, "语言与输入方式", currentLangLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                langDialog();
            }
        });
        row(g1, IconView.THEME, "主题", Prefs.theme(SettingsActivity.this),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        themeDialog();
                    }
                });
        row(g1, IconView.TUNE, "偏好设置",
                "大小 " + Math.round(Prefs.scale(SettingsActivity.this) * 100) + "%，高度 "
                        + Math.round(Prefs.heightScale(SettingsActivity.this) * 100) + "%，振动 " + (Prefs.vib(SettingsActivity.this) ? "开" : "关"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        prefsDialog();
                    }
                });
        row(g1, IconView.CHECK, "文字纠正",
                "繁体 " + (Prefs.trad(SettingsActivity.this) ? "开" : "关")
                        + "，生僻字 " + (Prefs.rare(SettingsActivity.this) ? "开" : "关")
                        + "，联想 " + (Prefs.assoc(SettingsActivity.this) ? "开" : "关"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        correctDialog();
                    }
                });
        row(g1, IconView.FONT, "字体", fontLabel(), new View.OnClickListener() {
            public void onClick(View v) {
                fontDialog();
            }
        });
        list.addView(g1);

        // 组 2：词库、剪贴板、表情
        LinearLayout g2 = group();
        row(g2, IconView.BOOK, "词典",
                "用户词 " + Dict.get(this).userWords().size() + " 条，在线 40 个包",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        dictDialog();
                    }
                });
        row(g2, IconView.CLIP, "剪贴板",
                "最多 " + Prefs.clipMax(this) + " 条，自动保存"
                        + (Prefs.autoClip(this) ? " 开" : " 关"),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        clipDialog();
                    }
                });
        row(g2, IconView.EMOJI, "表情符号",
                EmojiStore.GROUPS.length + " 组，可搜索",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        new AlertDialog.Builder(SettingsActivity.this,
                                android.R.style.Theme_Material_Dialog_Alert)
                                .setTitle("表情符号")
                                .setMessage("共 " + EmojiStore.get(SettingsActivity.this).size() + " 个，" + EmojiStore.GROUPS.length
                                        + " 组：表情、人物、动物、食物、出行、活动、物品、符号、旗帜。\n"
                                        + "输入时点顶栏表情键呼出，底部「搜索」按关键词查找。")
                                .setPositiveButton("知道了", null).show();
                    }
                });
        list.addView(g2);

        // 组 3：高级与关于
        LinearLayout g3 = group();
        row(g3, IconView.ADV, "高级", "诊断、更新、启用",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        advancedDialog();
                    }
                });
        row(g3, IconView.INFO, "关于", "v" + versionLabel(),
                new View.OnClickListener() {
                    public void onClick(View v) {
                        new AlertDialog.Builder(SettingsActivity.this,
                                android.R.style.Theme_Material_Dialog_Alert)
                                .setTitle("关于腕语输入法")
                                .setMessage("版本 " + versionLabel() + "\n拼音词库 18 万条，表情 1923 个。\n"
                                        + "更新、字体、主题、词库来自 GitHub。")
                                .setPositiveButton("关闭", null).show();
                    }
                });
        list.addView(g3);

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

    /** 一行：图标 + 标题/副标题 + 右侧箭头，行间细分割线（左缩进对齐文字）。 */
    private void row(LinearLayout parent, int icon, String title, String sub, View.OnClickListener l) {
        if (parent.getChildCount() > 0) {
            View div = new View(this);
            div.setBackgroundColor(0x10FFFFFF);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f)));
            dlp.leftMargin = dp(38);
            parent.addView(div, dlp);
        }
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(8), dp(7), dp(6), dp(7));
        line.setClickable(true);
        line.setBackground(ripple());
        line.setOnClickListener(l);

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
        t.setTextColor(0xFFE9EEF6);
        t.setTextSize(11.5f);
        texts.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView s = new TextView(this);
            s.setText(sub);
            s.setTextColor(0xFF79818F);
            s.setTextSize(8);
            s.setPadding(0, dp(1), 0, 0);
            s.setMaxLines(2);
            texts.addView(s);
        }
        line.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        IconView arrow = new IconView(this, IconView.CHEVRON);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(14), dp(14));
        alp.leftMargin = dp(2);
        line.addView(arrow, alp);

        parent.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
                CLIP = 6, EMOJI = 7, ADV = 8, INFO = 9, BACK = 10, CHEVRON = 11;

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
