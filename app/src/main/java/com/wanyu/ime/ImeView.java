package com.wanyu.ime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;

/** 输入法主视图：26 键拼音 / 英文 / 符号 / 表情 / 剪贴板 / 候选全屏，纯 Canvas 绘制。 */
public class ImeView extends View {

    public interface Host {
        void commit(String s);
        void del();
        void enter();
        void hide();
        void openSettings();
        void openLangMenu();
        void toast(String s);
        String clipboard();
        void cursor(int dir, boolean select);
        void cursorLine(int dir, boolean select);
        void editor(String act);
    }

    private static final int S_KEYS = 0;
    private static final int S_SYM = 1;
    private static final int S_EMOJI = 2;
    private static final int S_CLIP = 3;
    private static final int S_CAND = 4;
    private static final int S_METHOD = 5;
    private static final int S_EDIT = 6;

    private static final String[] SYM_CATS = {"常用", "标点", "数学", "符号", "单位", "数字"};

    private Host host;
    private final Context ctx;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();

    private Dict dict;
    private EmojiStore emoji;
    private ThemeStore.Theme th = new ThemeStore.Theme();
    private Typeface tf = Typeface.DEFAULT;
    private Typeface tfBold = Typeface.DEFAULT_BOLD;
    private Shader bgShader;
    private LangPack pack = LangPack.builtin("zh");

    private float dens = 1f;
    private float rawDens = 1f;
    private int W, H;
    private float topH, candH, rowH;
    private float bodyTop, bodyH;
    /** 悬浮键盘：板宽高都比窗口小，板在窗口内上下滑动。 */
    private boolean flt = false;
    private float boardX, boardY, boardTravel;
    private boolean dragBoard = false;
    private float dragBoardY0, dragShift0;

    private final ArrayList<Key> keys = new ArrayList<Key>();
    private final ArrayList<Zone> zones = new ArrayList<Zone>();
    private final ArrayList<String> cands = new ArrayList<String>();
    private final ArrayList<RectF> candRects = new ArrayList<RectF>();

    private int screen = S_KEYS;
    private final StringBuilder buf = new StringBuilder();
    private boolean assocMode = false;
    private String prevWord = "";
    private boolean shift = false;
    private boolean caps = false;
    private boolean emojiSearch = false;

    private int symCat = 0;
    private int symPage = 0;
    private int emojiCat = 0;
    private int emojiPage = 0;
    private int clipPage = 0;
    private int candPage = 0;

    private final ArrayList<ClipStore.Item> clipItems = new ArrayList<ClipStore.Item>();
    private final ArrayList<Integer> clipSel = new ArrayList<Integer>();

    private Key pressed;
    private Zone pressedZone;
    private int pressedCand = -1;
    private boolean longFired = false;
    private float downX, downY;

    private boolean popupActive = false;
    private final ArrayList<String> popupOpts = new ArrayList<String>();
    private int popupSel = 0;
    private final RectF popupRect = new RectF();
    private float popupCell;

    private boolean spaceDrag = false;
    private float dragX0;
    private float dragAccum;

    private Runnable pendingLong;
    private Runnable repeatDel;

    private String[] enWords = new String[0];

    /** 中文输入方式：py26 全键盘拼音 / t9 九键 / wubi 五笔 / cangjie 仓颉 / hand 手写。 */
    private String mode = "py26";
    private CodeTable codes;
    private Hand hand;
    private boolean handBusy = false;
    private final ArrayList<float[]> strokes = new ArrayList<float[]>();
    private final ArrayList<String> handCands = new ArrayList<String>();
    private float[] curStroke;
    private int curStrokeN = 0;
    private static final String[] METHOD_IDS = {"py26", "t9", "wubi", "cangjie", "hand"};
    private static final String[] METHOD_NAMES = {"全键盘拼音", "九键拼音", "五笔", "仓颉", "手写"};
    private static final String[] T9_LETTERS = {"", "", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};
    private boolean readyTick = false;

    public ImeView(Context c) {
        this(c, null);
    }

    public ImeView(Context c, AttributeSet attrs) {
        super(c, attrs);
        ctx = c;
        dens = c.getResources().getDisplayMetrics().density;
        if (dens <= 0) dens = 1f;
        rawDens = dens;
        dict = Dict.get(c);
        emoji = EmojiStore.get(c);
        setClickable(true);
        setFocusable(true);
        loadEn();
        reload();
    }

    public void setHost(Host h) {
        host = h;
    }

    public void reload() {
        th = ThemeStore.load(ctx, Prefs.theme(ctx));
        tf = FontStore.typeface(ctx);
        tfBold = Typeface.create(tf, Typeface.BOLD);
        bgShader = null;
        pack = LangPack.get(ctx, Prefs.lang(ctx));
        mode = Prefs.method(ctx);
        codes = null;
        if ("wubi".equals(mode)) codes = CodeTable.get(ctx, "wubi86");
        else if ("cangjie".equals(mode)) codes = CodeTable.get(ctx, "cangjie5");
        if (codes == null && ("wubi".equals(mode) || "cangjie".equals(mode))) {
            // 码表还没下载，退回拼音，避免出现按不出字的空键盘
            mode = "py26";
        }
        requestLayout();
        invalidate();
    }

    private void loadEn() {
        try {
            BufferedReader br = new BufferedReader(new InputStreamReader(ctx.getAssets().open("en.txt"), "UTF-8"));
            ArrayList<String> l = new ArrayList<String>();
            String s;
            while ((s = br.readLine()) != null) {
                s = s.trim();
                if (s.length() > 0) l.add(s);
            }
            br.close();
            enWords = l.toArray(new String[0]);
        } catch (Exception e) {
            enWords = new String[0];
        }
    }

    private float dp(float v) {
        return v * dens;
    }

    private void reloadClip() {
        clipItems.clear();
        clipItems.addAll(ClipStore.load(ctx));
        clipSel.clear();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (w > 0) {
            float fit = w / 240f;
            dens = Math.min(rawDens, fit);
            if (dens < 0.75f) dens = 0.75f;
        }
        int avail = MeasureSpec.getSize(hSpec);
        if (avail <= 0) avail = (int) dp(320);
        float scale = Prefs.scale(ctx);
        if (scale < 0.6f) scale = 0.6f;
        if (scale > 1.45f) scale = 1.45f;
        float rf = Prefs.heightScale(ctx);
        if (rf < 0.7f) rf = 0.7f;
        if (rf > 1.3f) rf = 1.3f;
        topH = dp(23);
        candH = dp(29);
        rowH = dp(30) * scale * rf;
        float extra = Prefs.floatOn(ctx) ? dp(32) : 0;
        float want = topH + candH + rowH * 4 + dp(2) + extra;
        float max = avail < 400 * dens ? avail * 0.68f : avail;
        if (want > max) {
            rowH = (max - topH - candH - dp(2) - extra) / 4f;
            if (rowH < dp(20)) rowH = dp(20);
        }
        setMeasuredDimension(w, (int) (topH + candH + rowH * 4 + dp(2) + extra));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        flt = Prefs.floatOn(ctx);
        boardTravel = flt ? dp(32) : 0;
        boardX = flt ? dp(3) : 0;
        setBoardY(flt ? Prefs.floatY(ctx) : 0);
        W = w - (flt ? (int) dp(6) : 0);
        H = h - (int) boardTravel;
        bodyTop = topH + candH;
        bodyH = H - bodyTop;
        bgShader = null;
        layoutPanel();
    }

    private void setBoardY(float shift) {
        if (shift < 0f) shift = 0f;
        if (shift > 1f) shift = 1f;
        boardY = boardTravel * (1f - shift);
    }

    private float boardShift() {
        if (boardTravel <= 0f) return 0f;
        float v = 1f - boardY / boardTravel;
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private float handleW() {
        return flt ? dp(15) : 0;
    }

    public void onStartEditor() {
        if (Prefs.floatOn(ctx) != flt) requestLayout();
        reload();
        reloadClip();
        screen = S_KEYS;
        emojiSearch = false;
        strokes.clear();
        handCands.clear();
        buf.setLength(0);
        assocMode = false;
        prevWord = "";
        shift = false;
        refreshCands();
        layoutPanel();
        invalidate();
    }

    // ---------------- 布局 ----------------

    private static final class Key {
        String label;
        String act;
        String arg;
        float x, y, w, h;
        boolean special;

        Key(String label, String act, String arg, float x, float y, float w, float h, boolean special) {
            this.label = label;
            this.act = act;
            this.arg = arg;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.special = special;
        }
    }

    private static final class Zone {
        String act;
        String arg;
        RectF r;

        Zone(String a, String b, float x, float y, float w, float h) {
            act = a;
            arg = b;
            r = new RectF(x, y, x + w, y + h);
        }
    }

    private void addZone(String act, String arg, float x, float y, float w, float h) {
        zones.add(new Zone(act, arg, x, y, w, h));
    }

    private void layoutPanel() {
        zones.clear();
        keys.clear();
        candRects.clear();
        if (W == 0 || H == 0) return;

        // 顶栏 6 个按钮，悬浮时左边多出拖动手柄
        float hw = handleW();
        if (flt) addZone("float", "drag", 0, 0, hw, topH);
        float bw = (W - hw) / 6f;
        addZone("top", "hide", hw, 0, bw, topH);
        addZone("top", "lang", hw + bw, 0, bw, topH);
        addZone("top", "sym", hw + bw * 2, 0, bw, topH);
        addZone("top", "emoji", hw + bw * 3, 0, bw, topH);
        addZone("top", "clip", hw + bw * 4, 0, bw, topH);
        addZone("top", "settings", hw + bw * 5, 0, bw, topH);
        addZone("cand", "expand", W - dp(18), topH, dp(18), candH);

        if (screen == S_KEYS) {
            if ("hand".equals(mode) && "zh".equals(pack.id) && Hand.installed(ctx)) buildHandLayout();
            else if ("t9".equals(mode) && "zh".equals(pack.id)) buildT9Layout();
            else buildKeyLayout();
        } else if (screen == S_METHOD) {
            buildMethodLayout();
        } else if (screen == S_EDIT) {
            buildEditLayout();
        } else if (screen == S_SYM) {
            buildSymLayout();
        } else if (screen == S_EMOJI) {
            buildEmojiLayout();
        } else if (screen == S_CLIP) {
            buildClipLayout();
        } else if (screen == S_CAND) {
            buildCandLayout();
        }
    }

    private void buildKeyLayout() {
        float x0 = dp(2.5f);
        float w = W - dp(5);
        float y = bodyTop + dp(2.5f);
        float gap = dp(3);

        String[] r1 = new String[]{"qwertyuiop"};
        String[] r2 = new String[]{"asdfghjkl"};
        if (!"zh".equals(pack.id) && !"en".equals(pack.id)) {
            r1 = new String[]{pack.row(0, shift)};
            r2 = new String[]{pack.row(1, shift)};
        } else {
            r1 = new String[]{pack.row(0, shift)};
            r2 = new String[]{pack.row(1, shift)};
        }

        // 第一行
        addRowKeys(r1[0], x0, y, w, rowH - gap, 0, 0, 0, 0, gap);
        y += rowH;
        // 第二行
        addRowKeys(r2[0], x0, y, w, rowH - gap, 0, 0, 0, 0, gap);
        y += rowH;
        // 第三行：shift + 字母 + 退格
        String r3 = pack.row(2, shift);
        float sw = w * 0.13f;
        keys.add(new Key("⇧", "shift", "", x0, y, sw, rowH - gap, true));
        if (caps) keys.get(keys.size() - 1).label = "⇪";
        addRowKeys(r3, x0 + sw + gap, y, w - sw * 2 - gap * 3, rowH - gap, 0, 0, 0, 0, gap);
        keys.add(new Key("⌫", "back", "", x0 + w - sw, y, sw, rowH - gap, true));
        y += rowH;

        // 第四行
        float bw1 = w * 0.16f, bw2 = w * 0.10f, bw3 = w * 0.12f;
        float space = w - bw1 - bw2 * 2 - bw3 - gap * 6;
        keys.add(new Key("?123", "panel", "sym", x0, y, bw1, rowH - gap, true));
        keys.add(new Key(",", "char", ",", x0 + bw1 + gap, y, bw2, rowH - gap, false));
        keys.add(new Key("空格", "space", "", x0 + bw1 + bw2 + gap * 2, y, space, rowH - gap, true));
        keys.add(new Key(".", "char", ".", x0 + bw1 + bw2 + space + gap * 3, y, bw2, rowH - gap, false));
        keys.add(new Key("↵", "enter", "", x0 + bw1 + bw2 * 2 + space + gap * 4, y, bw3, rowH - gap, true));
    }

    private void addRowKeys(String chars, float x, float y, float totalW, float h,
                            float padL, float padR, float padT, float padB, float gap) {
        int n = chars.length();
        if (n == 0) return;
        float cw = (totalW - gap * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            String ch = String.valueOf(chars.charAt(i));
            keys.add(new Key(ch, "char", ch, x + i * (cw + gap), y, cw, h, false));
        }
    }

    /** 九键：数字键带字母，候选仍是拼音词库。 */
    private void buildT9Layout() {
        float x0 = dp(2.5f);
        float w = W - dp(5);
        float y = bodyTop + dp(2.5f);
        float gap = dp(3);
        float cw = (w - gap * 3) / 4f;
        String[][] grid = new String[][]{
                {"1", "2", "3", "⌫"},
                {"4", "5", "6", "'"},
                {"7", "8", "9", "空格"},
                {"?123", "0", "。", "↵"}
        };
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                String lab = grid[r][c];
                String act = "t9";
                if ("⌫".equals(lab)) act = "back";
                else if ("空格".equals(lab)) act = "space";
                else if ("↵".equals(lab)) act = "enter";
                else if ("?123".equals(lab)) act = "panel";
                keys.add(new Key(lab, act, "panel".equals(act) ? "sym" : lab,
                        x0 + c * (cw + gap), y + r * rowH, cw, rowH - gap,
                        "back".equals(act) || "space".equals(act) || "enter".equals(act) || "panel".equals(act)));
            }
        }
    }

    /** 手写：上面是写字区，下面一排撤销、清空、空格、退格、回车。 */
    private void buildHandLayout() {
        float funcH = dp(26);
        float y = H - funcH;
        float fw = W / 5f;
        addZone("handact", "undo", 0, y, fw, funcH);
        addZone("handact", "clear", fw, y, fw, funcH);
        addZone("space", "", fw * 2, y, fw, funcH);
        addZone("back", "", fw * 3, y, fw, funcH);
        addZone("enter", "", fw * 4, y, fw, funcH);
    }

    /** 输入方式面板。 */
    private void buildMethodLayout() {
        float y = bodyTop + dp(2);
        float rows = 7;
        float rh = Math.min(rowH, (bodyH - dp(4)) / rows);
        String[] ids = new String[]{"py26", "t9", "wubi", "cangjie", "hand"};
        String[] names = METHOD_NAMES;
        for (int i = 0; i < ids.length; i++) {
            addZone("method", ids[i], 0, y + i * rh, W, rh);
        }
        addZone("method", "voice", 0, y + 5 * rh, W, rh);
        addZone("method", "more", 0, y + 6 * rh, W, rh);
    }

    private static final String[] EDIT_ACTS = {
            "left", "right", "sleft", "sright",
            "up", "down", "all", "paste",
            "copy", "cut", "del", "back"
    };
    private static final String[] EDIT_LABELS = {
            "←", "→", "选中←", "选中→",
            "↑", "↓", "全选", "粘贴",
            "复制", "剪切", "删除", "返回"
    };

    private void buildEditLayout() {
        float y = bodyTop + dp(2);
        float rh = (bodyH - dp(4)) / 3f;
        float cw = W / 4f;
        for (int i = 0; i < EDIT_ACTS.length; i++) {
            int r = i / 4, c = i % 4;
            addZone("edit", EDIT_ACTS[i], c * cw + dp(1.5f), y + r * rh + dp(1.5f),
                    cw - dp(3), rh - dp(3));
        }
    }

    private void drawEdit(Canvas c) {
        float y = bodyTop + dp(2);
        float rh = (bodyH - dp(4)) / 3f;
        float cw = W / 4f;
        for (int i = 0; i < EDIT_ACTS.length; i++) {
            int r = i / 4, col = i % 4;
            RectF rc = new RectF(col * cw + dp(1.5f), y + r * rh + dp(1.5f),
                    (col + 1) * cw - dp(1.5f), y + (r + 1) * rh - dp(1.5f));
            boolean mark = "paste".equals(EDIT_ACTS[i]) || "back".equals(EDIT_ACTS[i]);
            p.setStyle(Paint.Style.FILL);
            p.setColor(mark ? (th.accent & 0x22FFFFFF) : th.key);
            c.drawRoundRect(rc, dp(7), dp(7), p);
            String lab = EDIT_LABELS[i];
            float size = lab.length() == 1 ? dp(15) : dp(10);
            text(c, lab, rc.centerX(), textY(rc, size), size,
                    "back".equals(EDIT_ACTS[i]) ? th.accent : th.text, lab.length() == 1);
        }
    }

    private void buildSymLayout() {
        float tabH = dp(19);
        float funcH = dp(24);
        float y = bodyTop;
        float tw = W / (float) SYM_CATS.length;
        for (int i = 0; i < SYM_CATS.length; i++) {
            addZone("symtab", String.valueOf(i), i * tw, y, tw, tabH);
        }
        y += tabH;
        String[] set = SymbolData.SETS[symCat];
        int per = 24;
        int pages = Math.max(1, (set.length + per - 1) / per);
        if (symPage >= pages) symPage = pages - 1;
        int cols = 8, rows = 3;
        float gw = W;
        float gh = bodyH - tabH - funcH;
        float cw = gw / cols, chh = gh / rows;
        int base = symPage * per;
        for (int i = 0; i < per; i++) {
            int idx = base + i;
            if (idx >= set.length) break;
            int cx = i % cols, cy = i / cols;
            addZone("symitem", set[idx], cx * cw, y + cy * chh, cw, chh);
        }
        float fy = H - funcH;
        float fw = W / 6f;
        addZone("sympage", "-1", 0, fy, fw, funcH);
        addZone("sympage", "1", fw, fy, fw, funcH);
        addZone("back", "", fw * 2, fy, fw, funcH);
        addZone("space", "", fw * 3, fy, fw, funcH);
        addZone("enter", "", fw * 4, fy, fw, funcH);
        addZone("panel", "keys", fw * 5, fy, fw, funcH);
    }

    private void buildEmojiLayout() {
        float tabH = dp(19);
        float funcH = dp(24);
        float y = bodyTop;
        float tw = W / (float) EmojiStore.GROUPS.length;
        for (int i = 0; i < EmojiStore.GROUPS.length; i++) {
            addZone("emojitab", String.valueOf(i), i * tw, y, tw, tabH);
        }
        y += tabH;
        ArrayList<Integer> list = emoji.byGroup(emojiCat);
        int cols = 7, rows = 4, per = cols * rows;
        int pages = Math.max(1, (list.size() + per - 1) / per);
        if (emojiPage >= pages) emojiPage = pages - 1;
        float cw = W / (float) cols;
        float chh = (bodyH - tabH - funcH) / rows;
        int base = emojiPage * per;
        for (int i = 0; i < per; i++) {
            int idx = base + i;
            if (idx >= list.size()) break;
            int cx = i % cols, cy = i / cols;
            addZone("emojiitem", emoji.emoji(list.get(idx)), cx * cw, y + cy * chh, cw, chh);
        }
        float fy = H - funcH;
        float fw = W / 7f;
        addZone("emojipage", "-1", 0, fy, fw, funcH);
        addZone("emosearch", "", fw, fy, fw, funcH);
        addZone("back", "", fw * 2, fy, fw, funcH);
        addZone("space", "", fw * 3, fy, fw, funcH);
        addZone("enter", "", fw * 4, fy, fw, funcH);
        addZone("emojipage", "1", fw * 5, fy, fw, funcH);
        addZone("panel", "keys", fw * 6, fy, fw, funcH);
    }

    private void buildClipLayout() {
        float funcH = dp(25);
        float listH = bodyH - funcH;
        int rows = 3;
        float rh = listH / rows;
        int per = rows;
        int pages = Math.max(1, (clipItems.size() + per - 1) / per);
        if (clipPage >= pages) clipPage = pages - 1;
        int base = clipPage * per;
        for (int i = 0; i < per; i++) {
            int idx = base + i;
            if (idx >= clipItems.size()) break;
            float y = bodyTop + i * rh;
            addZone("clipcheck", String.valueOf(idx), 0, y, dp(22), rh);
            addZone("cliprow", String.valueOf(idx), dp(22), y, W - dp(22), rh);
        }
        float fy = H - funcH;
        float fw = W / 6f;
        addZone("clippage", "-1", 0, fy, fw, funcH);
        addZone("clippage", "1", fw, fy, fw, funcH);
        addZone("clipact", "pin", fw * 2, fy, fw, funcH);
        addZone("clipact", "del", fw * 3, fy, fw, funcH);
        addZone("clipact", "dict", fw * 4, fy, fw, funcH);
        addZone("clipact", "read", fw * 5, fy, fw, funcH);
    }

    private void buildCandLayout() {
        float funcH = dp(24);
        int cols = 2, rows = 5, per = cols * rows;
        int pages = Math.max(1, (cands.size() + per - 1) / per);
        if (candPage >= pages) candPage = pages - 1;
        float cw = W / (float) cols;
        float chh = (bodyH - funcH) / rows;
        int base = candPage * per;
        for (int i = 0; i < per; i++) {
            int idx = base + i;
            if (idx >= cands.size()) break;
            int cx = i % cols, cy = i / cols;
            addZone("canditem", String.valueOf(idx), cx * cw, bodyTop + cy * chh, cw, chh);
        }
        float fy = H - funcH;
        float fw = W / 4f;
        addZone("candpage", "-1", 0, fy, fw, funcH);
        addZone("candpage", "1", fw, fy, fw, funcH);
        addZone("panel", "keys", fw * 2, fy, fw, funcH);
        addZone("back", "", fw * 3, fy, fw, funcH);
    }

    // ---------------- 绘制 ----------------

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (flt) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x55000000);
            c.drawRoundRect(new RectF(boardX + dp(0.5f), boardY + dp(2.5f),
                    boardX + W - dp(0.5f), boardY + H + dp(4)), dp(12), dp(12), p);
            c.save();
            c.translate(boardX, boardY);
        }
        drawBackground(c);
        drawTop(c);
        drawCands(c);
        if (screen == S_KEYS) {
            if ("hand".equals(mode) && "zh".equals(pack.id) && Hand.installed(ctx)) drawHand(c);
            else drawKeys(c);
        } else if (screen == S_METHOD) drawMethod(c);
        else if (screen == S_EDIT) drawEdit(c);
        else if (screen == S_SYM) drawSym(c);
        else if (screen == S_EMOJI) drawEmoji(c);
        else if (screen == S_CLIP) drawClip(c);
        else if (screen == S_CAND) drawCandGrid(c);
        if (popupActive) drawPopup(c);
        if (flt) c.restore();
    }

    private void drawBackground(Canvas c) {
        float r = dp(10);
        RectF b = new RectF(0, 0, W, H + r);
        // 先铺一层不透明底，再叠主题渐变：主题色带 6% 透明，单靠渐变会漏出后面的界面
        int a = Math.round(255f * Prefs.bgAlpha(ctx) / 100f);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor((th.bg2 & 0x00FFFFFF) | (a << 24));
        c.drawRoundRect(b, r, r, p);
        if (bgShader == null) {
            try {
                bgShader = new LinearGradient(0, 0, 0, Math.max(H, 1f), th.bg1, th.bg2,
                        Shader.TileMode.CLAMP);
            } catch (Exception e) {
                bgShader = null;
            }
        }
        if (bgShader != null) {
            p.setShader(bgShader);
            p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(b, r, r, p);
            p.setShader(null);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(0.7f));
        p.setColor(th.stroke);
        c.drawRoundRect(new RectF(0.5f, 0.5f, W - 0.5f, H - 0.5f), r, r, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void text(Canvas c, String s, float x, float y, float size, int color, boolean bold) {
        p.setTypeface(bold ? tfBold : tf);
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        c.drawText(s, x, y, p);
    }

    /** 表情/符号用系统字体绘制，保证有 emoji 与数学符号的字体回退。 */
    private void textSys(Canvas c, String s, float x, float y, float size, int color) {
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        c.drawText(s, x, y, p);
    }

    private float textY(RectF r, float size) {
        p.setTextSize(size);
        Paint.FontMetrics fm = p.getFontMetrics();
        return r.centerY() - (fm.ascent + fm.descent) / 2f;
    }

    private void drawTop(Canvas c) {
        float h = topH;
        p.setStyle(Paint.Style.FILL);

        float hw = handleW();
        float bw = (W - hw) / 6f;
        if (flt) {
            float cx = hw / 2f, cy = h / 2f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.3f));
            p.setColor(th.accent);
            for (int i = -1; i <= 1; i++) {
                c.drawLine(hw * 0.28f, cy + i * dp(3.2f), hw * 0.72f, cy + i * dp(3.2f), p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(th.stroke);
            c.drawLine(hw, dp(4), hw, h - dp(4), p);
        }
        String lang = "zh".equals(pack.id) ? methodMark() : ("en".equals(pack.id) ? "EN"
                : (pack.name.length() > 2 ? pack.name.substring(0, 2) : pack.name));
        for (int i = 0; i < 6; i++) {
            boolean active = (i == 2 && screen == S_SYM) || (i == 3 && screen == S_EMOJI)
                    || (i == 4 && screen == S_CLIP);
            float cx = hw + i * bw + bw / 2f;
            float cy = h / 2f;
            int fg = active ? th.accent : th.sub;
            if (i == 1) {
                // 语言键做成胶囊，和 Gboard 的地球键同位置
                float pw = bw * 0.66f, ph = h * 0.60f;
                p.setColor(th.accent & 0x26FFFFFF);
                c.drawRoundRect(new RectF(cx - pw / 2, cy - ph / 2, cx + pw / 2, cy + ph / 2),
                        ph / 2, ph / 2, p);
                text(c, lang, cx, cy + dp(4), dp(10), th.accent, true);
                continue;
            }
            if (active) {
                p.setColor(th.accent & 0x26FFFFFF);
                c.drawCircle(cx, cy, Math.min(bw * 0.36f, h * 0.42f), p);
            }
            if (i == 0) {
                chevron(c, cx, cy, h * 0.26f, fg, 1);
            } else if (i == 2) {
                text(c, "#+", cx, cy + dp(3.5f), dp(11), fg, true);
            } else if (i == 3) {
                smiley(c, cx, cy, h * 0.24f, fg);
            } else if (i == 4) {
                clipIcon(c, cx, cy, h * 0.46f, fg);
            } else {
                gear(c, cx, cy, h * 0.24f, fg);
            }
        }
        p.setColor(th.stroke);
        c.drawRect(0, h - dp(0.6f), W, h, p);
    }

    /** 图标统一入口：这些符号在手表精简字体里常缺字，改用矢量路径绘制。 */
    private void glyph(Canvas c, String s, float cx, float cy, float size, int color) {
        if (s == null || s.length() == 0) return;
        if (s.length() == 1) {
            char ch = s.charAt(0);
            if (ch == '\u25be') {
                chevron(c, cx, cy, size * 0.52f, color, 1);
                return;
            }
            if (ch == '\u2039') {
                chevron(c, cx, cy, size * 0.44f, color, 2);
                return;
            }
            if (ch == '\u203a') {
                chevron(c, cx, cy, size * 0.44f, color, 3);
                return;
            }
            if (ch == '\u263a') {
                smiley(c, cx, cy, size * 0.46f, color);
                return;
            }
            if (ch == '\u2699') {
                gear(c, cx, cy, size * 0.46f, color);
                return;
            }
            if (ch == '\u232b') {
                backIcon(c, cx, cy, size * 0.52f, color);
                return;
            }
            if (ch == '\u21b5') {
                enterIcon(c, cx, cy, size * 0.52f, color);
                return;
            }
            if (ch == '\u2605') {
                pinIcon(c, cx, cy, size * 0.42f, color);
                return;
            }
        }
        text(c, s, cx, cy, size, color, false);
    }

    /** 方向箭头：1 下、2 左、3 右。 */
    private void chevron(Canvas c, float cx, float cy, float s, int color, int dir) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(dp(1.4f), s * 0.18f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(color);
        Path path = new Path();
        if (dir == 1) {
            path.moveTo(cx - s * 0.62f, cy - s * 0.26f);
            path.lineTo(cx, cy + s * 0.34f);
            path.lineTo(cx + s * 0.62f, cy - s * 0.26f);
        } else if (dir == 2) {
            path.moveTo(cx + s * 0.26f, cy - s * 0.62f);
            path.lineTo(cx - s * 0.34f, cy);
            path.lineTo(cx + s * 0.26f, cy + s * 0.62f);
        } else {
            path.moveTo(cx - s * 0.26f, cy - s * 0.62f);
            path.lineTo(cx + s * 0.34f, cy);
            path.lineTo(cx - s * 0.26f, cy + s * 0.62f);
        }
        c.drawPath(path, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
    }

    /** 表情键：圆脸 + 两眼 + 微笑弧。 */
    private void smiley(Canvas c, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(dp(1.2f), s * 0.13f));
        p.setColor(color);
        c.drawCircle(cx, cy, s, p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx - s * 0.34f, cy - s * 0.24f, s * 0.13f, p);
        c.drawCircle(cx + s * 0.34f, cy - s * 0.24f, s * 0.13f, p);
        Path mouth = new Path();
        mouth.moveTo(cx - s * 0.42f, cy + s * 0.16f);
        mouth.quadTo(cx, cy + s * 0.72f, cx + s * 0.42f, cy + s * 0.16f);
        p.setStyle(Paint.Style.STROKE);
        c.drawPath(mouth, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** 设置键：圆环 + 八个齿。 */
    private void gear(Canvas c, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(dp(1.6f), s * 0.36f));
        p.setColor(color);
        c.drawCircle(cx, cy, s * 0.50f, p);
        p.setStyle(Paint.Style.FILL);
        float tw = s * 0.34f;
        for (int i = 0; i < 8; i++) {
            c.save();
            c.rotate(i * 45f, cx, cy);
            c.drawRoundRect(new RectF(cx - tw / 2, cy - s * 0.90f, cx + tw / 2,
                    cy - s * 0.50f), tw * 0.34f, tw * 0.34f, p);
            c.restore();
        }
    }

    /** 退格键：尖角方框 + 叉（Gboard 同款）。 */
    private void backIcon(Canvas c, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(dp(1.2f), s * 0.13f));
        p.setColor(color);
        Path path = new Path();
        path.moveTo(cx - s * 1.0f, cy);
        path.lineTo(cx - s * 0.42f, cy - s * 0.60f);
        path.lineTo(cx + s * 1.0f, cy - s * 0.60f);
        path.lineTo(cx + s * 1.0f, cy + s * 0.60f);
        path.lineTo(cx - s * 0.42f, cy + s * 0.60f);
        path.close();
        c.drawPath(path, p);
        Path cross = new Path();
        cross.moveTo(cx - s * 0.12f, cy - s * 0.24f);
        cross.lineTo(cx + s * 0.58f, cy + s * 0.24f);
        cross.moveTo(cx + s * 0.58f, cy - s * 0.24f);
        cross.lineTo(cx - s * 0.12f, cy + s * 0.24f);
        c.drawPath(cross, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** 回车键：折返箭头。 */
    private void enterIcon(Canvas c, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(dp(1.3f), s * 0.18f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(color);
        Path path = new Path();
        path.moveTo(cx + s * 0.86f, cy - s * 0.52f);
        path.lineTo(cx + s * 0.86f, cy + s * 0.26f);
        path.lineTo(cx - s * 0.62f, cy + s * 0.26f);
        path.moveTo(cx - s * 0.16f, cy - s * 0.14f);
        path.lineTo(cx - s * 0.62f, cy + s * 0.26f);
        path.lineTo(cx - s * 0.16f, cy + s * 0.66f);
        c.drawPath(path, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
    }

    /** 已固定标记：小圆点 + 短杆。 */
    private void pinIcon(Canvas c, float cx, float cy, float s, int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy - s * 0.30f, s * 0.62f, p);
        p.setStrokeWidth(Math.max(dp(1.2f), s * 0.34f));
        p.setStyle(Paint.Style.STROKE);
        c.drawLine(cx, cy + s * 0.32f, cx, cy + s * 1.05f, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** 剪贴板线框图标（Gboard 工具栏同款）。 */
    private void clipIcon(Canvas c, float cx, float cy, float s, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.3f));
        p.setColor(color);
        RectF r = new RectF(cx - s * 0.40f, cy - s * 0.44f, cx + s * 0.40f, cy + s * 0.50f);
        c.drawRoundRect(r, dp(1.6f), dp(1.6f), p);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(new RectF(cx - s * 0.18f, cy - s * 0.62f, cx + s * 0.18f, cy - s * 0.34f),
                dp(1), dp(1), p);
        p.setStyle(Paint.Style.FILL);
    }

    private void drawCands(Canvas c) {
        float y0 = topH;
        p.setColor(th.stroke);
        c.drawRect(0, y0 + candH - dp(0.6f), W, y0 + candH, p);

        float x = dp(4);
        String left;
        if (emojiSearch) left = "搜:" + buf.toString();
        else if (buf.length() > 0) left = buf.toString();
        else left = assocMode && cands.size() > 0 ? "联想" : "";
        float size = dp(13);
        p.setTypeface(tf);
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(th.accent);
        float lw = 0;
        if (left.length() > 0) {
            lw = Math.min(p.measureText(left), W * 0.30f);
            c.save();
            c.clipRect(0, y0, W * 0.30f, y0 + candH);
            c.drawText(left, x, y0 + candH * 0.66f, p);
            c.restore();
            x += lw + dp(6);
        }

        candRects.clear();
        float total = W - x - dp(18);
        for (int i = 0; i < cands.size(); i++) {
            String s = cands.get(i);
            float fs = size;
            p.setTypeface(tf);
            p.setTextSize(fs);
            float avail = W - dp(20) - x;
            float tw = p.measureText(s) + dp(12);
            if (tw > avail) {
                // 首选候选（长拼音时通常是整句）缩字号也要露出来，免得看不见、点不到
                if (i != 0 || avail < dp(36)) break;
                while (fs > dp(9) && p.measureText(s) + dp(12) > avail) {
                    fs -= dp(0.5f);
                    p.setTextSize(fs);
                }
                tw = Math.min(p.measureText(s) + dp(12), avail);
            }
            RectF r = new RectF(x, y0 + dp(2), x + tw, y0 + candH - dp(2));
            candRects.add(r);
            boolean first = i == 0 && buf.length() > 0;
            if (first) {
                p.setColor(th.accent & 0x26FFFFFF);
                c.drawRoundRect(r, dp(6), dp(6), p);
            }
            text(c, s, r.centerX(), textY(r, fs), fs, first ? th.accent : th.text, false);
            x += tw + dp(2);
        }
        if (cands.size() > 0) {
            chevron(c, W - dp(10), y0 + candH * 0.52f, dp(4.2f), th.sub, 3);
        } else if ("zh".equals(pack.id) && !dict.ready && buf.length() > 0) {
            text(c, "词库加载中", W - dp(36), y0 + candH * 0.66f, dp(10), th.sub, false);
        }
        if (!dict.ready && !readyTick) {
            readyTick = true;
            ui.postDelayed(new Runnable() {
                public void run() {
                    readyTick = false;
                    if (dict.ready) {
                        refreshCands();
                        layoutPanel();
                        invalidate();
                    } else {
                        invalidate();
                    }
                }
            }, 600);
        }
    }

    private void drawKeys(Canvas c) {
        for (int i = 0; i < keys.size(); i++) {
            Key k = keys.get(i);
            drawKey(c, k, k == pressed && !popupActive);
        }
    }

    private int mix(int a, int b, float t) {
        return Color.argb(
                Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private void drawKey(Canvas c, Key k, boolean down) {
        RectF r = new RectF(k.x, k.y, k.x + k.w, k.y + k.h);
        boolean space = "space".equals(k.act);
        boolean enter = "enter".equals(k.act);
        float rad = space ? r.height() / 2f : Math.min(r.height() * 0.32f, dp(9));

        int base = enter ? th.accent : (k.special ? mix(th.key, 0xFF000000, 0.06f) : th.key);
        p.setStyle(Paint.Style.FILL);
        p.setColor(down ? mix(base, 0xFF000000, 0.16f) : base);
        c.drawRoundRect(r, rad, rad, p);

        if (enter) {
            enterIcon(c, r.centerX(), r.centerY(), Math.min(r.height() * 0.30f, dp(9)), 0xFFFFFFFF);
            return;
        }
        if (space) {
            String lang = "zh".equals(pack.id) ? "中文" : ("en".equals(pack.id) ? "EN"
                    : (pack.name.length() > 3 ? pack.name.substring(0, 3) : pack.name));
            text(c, lang, r.centerX(), textY(r, dp(10)), dp(10), th.sub, false);
            return;
        }
        if ("back".equals(k.act)) {
            backIcon(c, r.centerX(), r.centerY(), Math.min(r.height() * 0.26f, dp(8)),
                    k.special ? th.sub : th.text);
            return;
        }
        if ("t9".equals(k.act) && k.label.length() == 1
                && k.label.charAt(0) >= '2' && k.label.charAt(0) <= '9') {
            float size2 = dp(15);
            text(c, k.label, r.centerX(), r.centerY() + dp(1), size2, th.text, false);
            String letters = T9_LETTERS[k.label.charAt(0) - '0'];
            text(c, letters, r.centerX(), r.bottom - dp(4), dp(6.5f), th.sub, false);
            return;
        }
        float size = dp(14);
        if (k.label.length() >= 3) size = dp(9);
        else if (k.label.length() == 2) size = dp(11);
        glyph(c, k.label, r.centerX(), textY(r, size), size,
                k.special ? th.sub : th.text);
    }

    private String methodMark() {
        if ("t9".equals(mode)) return "九";
        if ("wubi".equals(mode)) return "五";
        if ("cangjie".equals(mode)) return "仓";
        if ("hand".equals(mode)) return "手";
        return "中";
    }

    private float methodRowH() {
        return Math.min(rowH, (bodyH - dp(4)) / 7f);
    }

    private void drawMethod(Canvas c) {
        float y = bodyTop + dp(2);
        float rh = methodRowH();
        String[] ids = new String[]{METHOD_IDS[0], METHOD_IDS[1], METHOD_IDS[2], METHOD_IDS[3], METHOD_IDS[4]};
        String[] names = METHOD_NAMES;
        for (int i = 0; i < ids.length; i++) {
            RectF r = new RectF(dp(3), y + i * rh + dp(1), W - dp(3), y + (i + 1) * rh - dp(1));
            boolean on = ids[i].equals(mode) && !"voice".equals(ids[i]);
            p.setStyle(Paint.Style.FILL);
            p.setColor(on ? (th.accent & 0x33FFFFFF) : th.key);
            c.drawRoundRect(r, dp(7), dp(7), p);
            float size = dp(11);
            text(c, names[i], r.left + dp(12), textY(r, size), size, on ? th.accent : th.text, on);
            String state;
            boolean ok;
            if ("py26".equals(ids[i]) || "t9".equals(ids[i])) {
                state = "内置";
                ok = true;
            } else if ("wubi".equals(ids[i])) {
                ok = CodeTable.installed(ctx, "wubi86");
                state = ok ? "已下载" : "未下载";
            } else if ("cangjie".equals(ids[i])) {
                ok = CodeTable.installed(ctx, "cangjie5");
                state = ok ? "已下载" : "未下载";
            } else {
                ok = Hand.installed(ctx);
                state = ok ? "已下载" : "未下载";
            }
            p.setTextSize(dp(9));
            float tw = p.measureText(state);
            text(c, state, r.right - dp(10) - tw, textY(r, dp(9)), dp(9), ok ? th.sub : th.accent, false);
        }
        // 语音
        RectF rv = new RectF(dp(3), y + 5 * rh + dp(1), W - dp(3), y + 6 * rh - dp(1));
        p.setColor(th.key);
        c.drawRoundRect(rv, dp(7), dp(7), p);
        text(c, "语音输入", rv.left + dp(12), textY(rv, dp(11)), dp(11), th.text, false);
        String vl = Prefs.voiceLang(ctx);
        p.setTextSize(dp(9));
        text(c, vl, rv.right - dp(10) - p.measureText(vl), textY(rv, dp(9)), dp(9), th.sub, false);
        // 更多
        RectF rm = new RectF(dp(3), y + 6 * rh + dp(1), W - dp(3), y + 7 * rh - dp(1));
        p.setColor(th.key);
        c.drawRoundRect(rm, dp(7), dp(7), p);
        text(c, "更多设置", rm.left + dp(12), textY(rm, dp(11)), dp(11), th.sub, false);
        chevron(c, rm.right - dp(9), rm.centerY(), dp(4), th.sub, 0);
    }

    private void drawHand(Canvas c) {
        float top = bodyTop + dp(2);
        float bottom = H - dp(26);
        RectF box = new RectF(dp(3), top, W - dp(3), bottom - dp(2));
        p.setStyle(Paint.Style.FILL);
        p.setColor(th.key);
        c.drawRoundRect(box, dp(8), dp(8), p);
        // 笔迹
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(3.2f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(th.accent);
        for (int i = 0; i < strokes.size(); i++) {
            float[] st = strokes.get(i);
            if (st.length < 4) continue;
            Path path = new Path();
            path.moveTo(st[0], st[1]);
            for (int k = 2; k + 1 < st.length; k += 2) path.lineTo(st[k], st[k + 1]);
            c.drawPath(path, p);
        }
        if (curStroke != null && curStrokeN >= 4) {
            Path path = new Path();
            path.moveTo(curStroke[0], curStroke[1]);
            for (int k = 2; k + 1 < curStrokeN; k += 2) path.lineTo(curStroke[k], curStroke[k + 1]);
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        if (strokes.isEmpty() && curStroke == null) {
            text(c, "在此写字", box.centerX(), box.centerY() + dp(4), dp(11), th.sub, false);
        } else if (handBusy) {
            text(c, "识别中", box.centerX(), box.centerY() + dp(4), dp(10), th.sub, false);
        }
        // 底栏
        float funcH = dp(26);
        float y = H - funcH;
        float fw = W / 5f;
        String[] labels = new String[]{"撤销", "清空", "", "", ""};
        for (int i = 0; i < 5; i++) {
            RectF r = new RectF(i * fw + dp(1.5f), y + dp(2), (i + 1) * fw - dp(1.5f), y + funcH - dp(2));
            p.setColor(th.key);
            c.drawRoundRect(r, dp(7), dp(7), p);
            if (i == 3) {
                backIcon(c, r.centerX(), r.centerY(), Math.min(r.height() * 0.26f, dp(8)), th.sub);
            } else if (i == 4) {
                enterIcon(c, r.centerX(), r.centerY(), Math.min(r.height() * 0.30f, dp(9)), 0xFFFFFFFF);
            } else if (i == 2) {
                text(c, "空格", r.centerX(), textY(r, dp(9)), dp(9), th.sub, false);
            } else {
                text(c, labels[i], r.centerX(), textY(r, dp(9)), dp(9), th.sub, false);
            }
        }
    }

    private void drawSym(Canvas c) {
        float tabH = dp(19);
        float tw = W / (float) SYM_CATS.length;
        for (int i = 0; i < SYM_CATS.length; i++) {
            RectF r = new RectF(i * tw, bodyTop, (i + 1) * tw, bodyTop + tabH);
            text(c, SYM_CATS[i], r.centerX(), textY(r, dp(10)), dp(10),
                    i == symCat ? th.accent : th.sub, i == symCat);
            if (i == symCat) {
                p.setColor(th.accent);
                c.drawRoundRect(new RectF(r.centerX() - tw * 0.22f, bodyTop + tabH - dp(2.4f),
                        r.centerX() + tw * 0.22f, bodyTop + tabH - dp(0.6f)), dp(1), dp(1), p);
            }
        }
        for (int i = 0; i < zones.size(); i++) {
            Zone z = zones.get(i);
            if (!"symitem".equals(z.act)) continue;
            p.setColor(th.key);
            c.drawRoundRect(z.r, dp(6), dp(6), p);
            textSys(c, z.arg, z.r.centerX(), textY(z.r, dp(14)), dp(14), th.text);
        }
        String[] fl = new String[]{"‹", "›", "⌫", "空格", "↵", "ABC"};
        float fw = W / 6f;
        for (int i = 0; i < 6; i++) {
            RectF r = new RectF(i * fw + dp(1.5f), H - dp(24) + dp(1.5f), (i + 1) * fw - dp(1.5f), H - dp(1.5f));
            p.setColor(mix(th.key, 0xFF000000, 0.10f));
            c.drawRoundRect(r, dp(7), dp(7), p);
            float sz = i == 3 ? dp(9) : dp(13);
            glyph(c, fl[i], r.centerX(), textY(r, sz), sz, th.sub);
        }
    }

    private void drawEmoji(Canvas c) {
        float tabH = dp(19);
        float tw = W / (float) EmojiStore.GROUPS.length;
        for (int i = 0; i < EmojiStore.GROUPS.length; i++) {
            RectF r = new RectF(i * tw, bodyTop, (i + 1) * tw, bodyTop + tabH);
            text(c, EmojiStore.GROUPS[i], r.centerX(), textY(r, dp(9)), dp(9),
                    i == emojiCat ? th.accent : th.sub, i == emojiCat);
            if (i == emojiCat) {
                p.setColor(th.accent);
                c.drawRoundRect(new RectF(r.centerX() - tw * 0.22f, bodyTop + tabH - dp(2.2f),
                        r.centerX() + tw * 0.22f, bodyTop + tabH - dp(0.6f)), dp(1), dp(1), p);
            }
        }
        for (int i = 0; i < zones.size(); i++) {
            Zone z = zones.get(i);
            if (!"emojiitem".equals(z.act)) continue;
            p.setColor(th.key);
            c.drawRoundRect(z.r, dp(6), dp(6), p);
            textSys(c, z.arg, z.r.centerX(), textY(z.r, dp(15)), dp(15), th.text);
        }
        float fw = W / 7f;
        String[] fl = new String[]{"‹", "搜", "⌫", "空格", "↵", "›", "ABC"};
        for (int i = 0; i < 7; i++) {
            RectF r = new RectF(i * fw + dp(1.5f), H - dp(24) + dp(1.5f), (i + 1) * fw - dp(1.5f), H - dp(1.5f));
            p.setColor(mix(th.key, 0xFF000000, 0.10f));
            c.drawRoundRect(r, dp(7), dp(7), p);
            float sz = i == 3 ? dp(9) : dp(12);
            glyph(c, fl[i], r.centerX(), textY(r, sz), sz, th.sub);
        }
    }

    private void drawClip(Canvas c) {
        if (clipItems.size() == 0) {
            text(c, "剪贴板为空", W / 2, bodyTop + bodyH / 2, dp(13), th.sub, false);
        } else {
            float listH = bodyH - dp(25);
            float rh = listH / 3f;
            int base = clipPage * 3;
            for (int i = 0; i < 3; i++) {
                int idx = base + i;
                if (idx >= clipItems.size()) break;
                ClipStore.Item it = clipItems.get(idx);
                RectF r = new RectF(dp(3), bodyTop + i * rh + dp(1.5f), W - dp(3), bodyTop + (i + 1) * rh - dp(1.5f));
                p.setColor(th.key);
                c.drawRoundRect(r, dp(8), dp(8), p);
                // 勾选框
                RectF cb = new RectF(dp(5), r.centerY() - dp(8), dp(21), r.centerY() + dp(8));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(1.2f));
                p.setColor(clipSel.contains(idx) ? th.accent : th.sub);
                c.drawRoundRect(cb, dp(2), dp(2), p);
                p.setStyle(Paint.Style.FILL);
                if (clipSel.contains(idx)) {
                    p.setColor(th.accent);
                    c.drawRoundRect(new RectF(cb.left + dp(3), cb.top + dp(3), cb.right - dp(3), cb.bottom - dp(3)), dp(1), dp(1), p);
                }
                if (it.pinned) {
                    pinIcon(c, dp(29), r.centerY(), dp(4.6f), th.accent);
                }
                p.setTypeface(tf);
                p.setTextSize(dp(11));
                p.setTextAlign(Paint.Align.LEFT);
                p.setColor(th.text);
                c.save();
                c.clipRect(dp(34), r.top, W - dp(8), r.bottom);
                String txt = it.text.replace('\n', ' ');
                c.drawText(txt, dp(34), r.centerY() + dp(4), p);
                c.restore();
            }
        }
        float fy = H - dp(25);
        float fw = W / 6f;
        String[] fl = new String[]{"‹", "›", "永久", "删除", "词库", "读取"};
        for (int i = 0; i < 6; i++) {
            RectF r = new RectF(i * fw, fy, (i + 1) * fw, H);
            p.setColor(th.key);
            c.drawRoundRect(r, dp(3), dp(3), p);
            glyph(c, fl[i], r.centerX(), textY(r, dp(9)), dp(9), th.sub);
        }
    }

    private void drawCandGrid(Canvas c) {
        for (int i = 0; i < zones.size(); i++) {
            Zone z = zones.get(i);
            if (!"canditem".equals(z.act)) continue;
            int idx;
            try {
                idx = Integer.parseInt(z.arg);
            } catch (Exception e) {
                continue;
            }
            if (idx < 0 || idx >= cands.size()) continue;
            p.setColor(th.key);
            c.drawRoundRect(z.r, dp(4), dp(4), p);
            // 候选词可能很长，按可用宽度缩字号，避免压到边或截断
            float size = dp(15);
            String w0 = cands.get(idx);
            p.setTypeface(tf);
            p.setTextSize(size);
            float maxW = z.r.width() - dp(10);
            while (size > dp(8) && p.measureText(w0) > maxW) {
                size -= dp(1);
                p.setTextSize(size);
            }
            text(c, w0, z.r.centerX(), textY(z.r, size), size, th.text, false);
        }
        float fy = H - dp(24);
        float fw = W / 4f;
        String[] fl = new String[]{"‹", "›", "ABC", "⌫"};
        for (int i = 0; i < 4; i++) {
            RectF r = new RectF(i * fw, fy, (i + 1) * fw, H);
            p.setColor(th.key);
            c.drawRoundRect(r, dp(3), dp(3), p);
            glyph(c, fl[i], r.centerX(), textY(r, dp(12)), dp(12), th.sub);
        }
    }

    private void drawPopup(Canvas c) {
        RectF shadow = new RectF(popupRect);
        shadow.offset(0, dp(1.5f));
        p.setColor(0x44000000);
        c.drawRoundRect(shadow, dp(11), dp(11), p);
        p.setColor(mix(th.bg2, 0xFFFFFFFF, 0.10f));
        c.drawRoundRect(popupRect, dp(10), dp(10), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.1f));
        p.setColor(th.accent);
        c.drawRoundRect(popupRect, dp(10), dp(10), p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < popupOpts.size(); i++) {
            RectF r = new RectF(popupRect.left + i * popupCell, popupRect.top,
                    popupRect.left + (i + 1) * popupCell, popupRect.bottom);
            if (i == popupSel) {
                p.setColor(th.accent & 0x33FFFFFF);
                c.drawRoundRect(new RectF(r.left + dp(2), r.top + dp(2), r.right - dp(2), r.bottom - dp(2)),
                        dp(8), dp(8), p);
            }
            String s = popupOpts.get(i);
            float sz = s.length() > 1 ? dp(13) : dp(19);
            text(c, s, r.centerX(), textY(r, sz), sz, th.text, false);
        }
    }

    // ---------------- 触摸 ----------------

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        float x = ev.getX(), y = ev.getY();
        if (flt) {
            int act0 = ev.getActionMasked();
            if (act0 == MotionEvent.ACTION_DOWN) {
                boolean inside = x >= boardX - dp(6) && x <= boardX + W + dp(6)
                        && y >= boardY - dp(6) && y <= boardY + H + dp(6);
                if (!inside) {
                    if (host != null) host.hide();
                    return true;
                }
                if (x <= boardX + handleW() && y <= boardY + topH) {
                    dragBoard = true;
                    dragBoardY0 = y;
                    dragShift0 = boardShift();
                    return true;
                }
            } else if (dragBoard) {
                if (act0 == MotionEvent.ACTION_MOVE) {
                    setBoardY(dragShift0 + (dragBoardY0 - y) / boardTravel);
                    invalidate();
                    return true;
                }
                if (act0 == MotionEvent.ACTION_UP || act0 == MotionEvent.ACTION_CANCEL) {
                    setBoardY(dragShift0 + (dragBoardY0 - y) / boardTravel);
                    Prefs.setFloatY(ctx, boardShift());
                    dragBoard = false;
                    invalidate();
                    return true;
                }
            }
            x -= boardX;
            y -= boardY;
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = y;
                longFired = false;
                pressed = null;
                pressedCand = -1;
                if (popupActive) {
                    updatePopupSel(x);
                    return true;
                }
                if (screen == S_KEYS && "hand".equals(mode) && "zh".equals(pack.id)
                        && y > bodyTop + dp(1) && y < H - dp(26)) {
                    strokes.clear();
                    handCands.clear();
                    cands.clear();
                    curStroke = new float[256];
                    curStrokeN = 0;
                    addHandPoint(x, y);
                    invalidate();
                    return true;
                }
                if (screen == S_KEYS) {
                    pressed = keyAt(x, y);
                    if (pressed != null && "space".equals(pressed.act)) {
                        spaceDrag = false;
                        dragX0 = x;
                        dragAccum = 0;
                    }
                    if (pressed != null) {
                        bump();
                        scheduleLong(new Runnable() {
                            public void run() {
                                onLongKey(pressed);
                            }
                        });
                        invalidate();
                        return true;
                    }
                } else if (screen == S_SYM) {
                    final Zone z = zoneAt(x, y);
                    if (z != null && "symitem".equals(z.act) && z.arg.length() == 1) {
                        final ArrayList<String> opts = variants(z.arg);
                        if (opts.size() > 1) {
                            pressedZone = z;
                            scheduleLong(new Runnable() {
                                public void run() {
                                    longFired = true;
                                    showPopupAt(z.r, opts);
                                }
                            });
                            return true;
                        }
                    }
                }
                Zone topz = zoneAt(x, y);
                if (topz != null && "top".equals(topz.act) && "lang".equals(topz.arg)) {
                    scheduleLong(new Runnable() {
                        public void run() {
                            longFired = true;
                            screen = S_METHOD;
                            layoutPanel();
                            invalidate();
                        }
                    });
                    return true;
                }
                int ci = candAt(x, y);
                if (ci >= 0) {
                    pressedCand = ci;
                    scheduleLong(new Runnable() {
                        public void run() {
                            longFired = true;
                            if (host != null) {
                                String w = cands.get(pressedCand);
                                dict.addUserWordAuto(w);
                                host.toast("已加入词库: " + w);
                            }
                            pressedCand = -1;
                        }
                    });
                    invalidate();
                    return true;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressed != null && "space".equals(pressed.act)) {
                    float dx = x - dragX0;
                    if (!spaceDrag && Math.abs(dx) > dp(9)) spaceDrag = true;
                    if (spaceDrag) {
                        dragAccum += dx;
                        dragX0 = x;
                        float step = dp(11);
                        while (dragAccum >= step) {
                            if (host != null) host.cursor(1, false);
                            dragAccum -= step;
                        }
                        while (dragAccum <= -step) {
                            if (host != null) host.cursor(-1, false);
                            dragAccum += step;
                        }
                        return true;
                    }
                }
                if (curStroke != null) {
                    addHandPoint(x, y);
                    invalidate();
                    return true;
                }
                if (popupActive) {
                    updatePopupSel(x);
                    return true;
                }
                if (pressed != null && (Math.abs(x - downX) > dp(8) || Math.abs(y - downY) > dp(8))) {
                    cancelLong();
                }
                if (pressedCand >= 0 && (Math.abs(x - downX) > dp(8) || Math.abs(y - downY) > dp(8))) {
                    cancelLong();
                    pressedCand = -1;
                }
                return true;
            case MotionEvent.ACTION_UP:
                cancelLong();
                if (curStroke != null) {
                    addHandPoint(x, y);
                    float[] st = new float[curStrokeN];
                    System.arraycopy(curStroke, 0, st, 0, curStrokeN);
                    if (curStrokeN >= 4) strokes.add(st);
                    curStroke = null;
                    curStrokeN = 0;
                    recognizeHand();
                    invalidate();
                    return true;
                }
                if (popupActive) {
                    updatePopupSel(x);
                    String s = popupOpts.get(popupSel);
                    popupActive = false;
                    invalidate();
                    commitVariant(s);
                    return true;
                }
                if (pressedZone != null) {
                    Zone z = pressedZone;
                    pressedZone = null;
                    if (!longFired) clickZone(z);
                    invalidate();
                    return true;
                }
                if (pressed != null) {
                    boolean skip = (longFired && ("back".equals(pressed.act) || "space".equals(pressed.act)))
                            || (spaceDrag && "space".equals(pressed.act));
                    spaceDrag = false;
                    if (!skip && pressed.x <= x && x <= pressed.x + pressed.w
                            && pressed.y <= y && y <= pressed.y + pressed.h) {
                        clickKey(pressed);
                    }
                    pressed = null;
                    invalidate();
                    return true;
                }
                if (pressedCand >= 0) {
                    int idx = pressedCand;
                    pressedCand = -1;
                    if (!longFired) commitCand(idx);
                    invalidate();
                    return true;
                }
                Zone z = zoneAt(x, y);
                if (z != null && !(longFired && "top".equals(z.act) && "lang".equals(z.arg))) clickZone(z);
                return true;
            case MotionEvent.ACTION_CANCEL:
                cancelLong();
                pressed = null;
                pressedZone = null;
                pressedCand = -1;
                popupActive = false;
                invalidate();
                return true;
        }
        return super.onTouchEvent(ev);
    }

    /** 手写取点，间隔太近的丢掉。 */
    private void addHandPoint(float x, float y) {
        if (curStroke == null) return;
        if (curStrokeN >= 2) {
            float dx = x - curStroke[curStrokeN - 2], dy = y - curStroke[curStrokeN - 1];
            if (dx * dx + dy * dy < dp(1.2f) * dp(1.2f)) return;
        }
        if (curStrokeN + 2 > curStroke.length) {
            float[] n = new float[curStroke.length * 2];
            System.arraycopy(curStroke, 0, n, 0, curStrokeN);
            curStroke = n;
        }
        curStroke[curStrokeN++] = x;
        curStroke[curStrokeN++] = y;
    }

    private void scheduleLong(final Runnable r) {
        cancelLong();
        longFired = false;
        pendingLong = r;
        ui.postDelayed(pendingLong, 380);
    }

    private void cancelLong() {
        if (pendingLong != null) {
            ui.removeCallbacks(pendingLong);
            pendingLong = null;
        }
        if (repeatDel != null) {
            ui.removeCallbacks(repeatDel);
            repeatDel = null;
        }
    }

    private void bump() {
        if (!Prefs.vib(ctx)) return;
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(8);
        } catch (Exception ignored) {
        }
    }

    private Key keyAt(float x, float y) {
        for (int i = 0; i < keys.size(); i++) {
            Key k = keys.get(i);
            if (x >= k.x && x <= k.x + k.w && y >= k.y && y <= k.y + k.h) return k;
        }
        return null;
    }

    private int candAt(float x, float y) {
        if (y < topH || y > topH + candH) return -1;
        for (int i = 0; i < candRects.size(); i++) {
            if (candRects.get(i).contains(x, y)) return i;
        }
        return -1;
    }

    private Zone zoneAt(float x, float y) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            if (zones.get(i).r.contains(x, y)) return zones.get(i);
        }
        return null;
    }

    // ---------------- 长按 ----------------

    private void onLongKey(final Key k) {
        if (k == null) return;
        longFired = true;
        if ("space".equals(k.act)) {
            screen = S_EDIT;
            layoutPanel();
            invalidate();
            return;
        }
        if ("char".equals(k.act)) {
            ArrayList<String> opts = variants(k.label);
            if (opts.size() > 1) {
                showPopup(k, opts);
                return;
            }
        }
        if ("back".equals(k.act)) {
            repeatDel = new Runnable() {
                public void run() {
                    if (host != null) host.del();
                    ui.postDelayed(this, 55);
                }
            };
            if (host != null) host.del();
            ui.postDelayed(repeatDel, 320);
        }
    }

    private ArrayList<String> variants(String label) {
        ArrayList<String> r = new ArrayList<String>();
        if (label.length() != 1) return r;
        char ch = label.charAt(0);
        if (ch >= '0' && ch <= '9') {
            String sup = "⁰¹²³⁴⁵⁶⁷⁸⁹";
            String sub = "₀₁₂₃₄₅₆₇₈₉";
            String cir = "⓪①②③④⑤⑥⑦⑧⑨";
            int d = ch - '0';
            r.add(String.valueOf(ch));
            r.add(String.valueOf(sup.charAt(d)));
            r.add(String.valueOf(sub.charAt(d)));
            r.add(String.valueOf(cir.charAt(d)));
            if (d == 2) {
                r.add("½");
                r.add("⅔");
            } else if (d == 3) {
                r.add("⅓");
                r.add("¾");
            } else if (d == 4) {
                r.add("¼");
                r.add("⅘");
            } else if (d == 5) {
                r.add("⅕");
                r.add("⅚");
            } else if (d == 6) {
                r.add("⅙");
                r.add("⅞");
            } else if (d == 7) {
                r.add("⅐");
            } else if (d == 8) {
                r.add("⅛");
                r.add("⅜");
            } else if (d == 9) {
                r.add("⅑");
            } else if (d == 1) {
                r.add("⅒");
            }
            if (d == 0) r.add("º");
            return r;
        }
        if (Character.isLetter(ch)) {
            String lower = String.valueOf(Character.toLowerCase(ch));
            String upper = String.valueOf(Character.toUpperCase(ch));
            r.add(lower);
            r.add(upper);
            String ac = pack.accents.get(Character.toLowerCase(ch));
            if (ac != null) {
                for (int i = 0; i < ac.length() && r.size() < 6; i++) {
                    String a = String.valueOf(ac.charAt(i));
                    if (!r.contains(a)) r.add(a);
                }
            }
            // 假名浊音
            String kana = kanaDakuten(ch);
            if (kana != null) {
                for (int i = 0; i < kana.length() && r.size() < 6; i++) {
                    String a = String.valueOf(kana.charAt(i));
                    if (!r.contains(a)) r.add(a);
                }
            }
            return r;
        }
        return r;
    }

    private String kanaDakuten(char c) {
        switch (c) {
            case 'か': return "が";
            case 'き': return "ぎ";
            case 'く': return "ぐ";
            case 'け': return "げ";
            case 'こ': return "ご";
            case 'さ': return "ざ";
            case 'し': return "じ";
            case 'す': return "ず";
            case 'せ': return "ぜ";
            case 'そ': return "ぞ";
            case 'た': return "だ";
            case 'ち': return "ぢ";
            case 'つ': return "づ";
            case 'て': return "で";
            case 'と': return "ど";
            case 'は': return "ばぱ";
            case 'ひ': return "びぴ";
            case 'ふ': return "ぶぷ";
            case 'へ': return "べぺ";
            case 'ほ': return "ぼぽ";
            case 'う': return "ゔ";
            default: return null;
        }
    }

    private void showPopup(Key k, ArrayList<String> opts) {
        showPopupAt(new RectF(k.x, k.y, k.x + k.w, k.y + k.h), opts);
    }

    private void showPopupAt(RectF anchor, ArrayList<String> opts) {
        popupOpts.clear();
        popupOpts.addAll(opts);
        popupSel = 0;
        popupCell = dp(30);
        float w = Math.min(W - dp(6), popupCell * popupOpts.size());
        popupCell = w / popupOpts.size();
        float cx = anchor.centerX();
        float left = cx - w / 2;
        if (left < dp(3)) left = dp(3);
        if (left + w > W - dp(3)) left = W - dp(3) - w;
        float h = dp(36);
        float top = anchor.top - h - dp(4);
        if (top < bodyTop) top = anchor.bottom + dp(4);
        popupRect.set(left, top, left + w, top + h);
        popupActive = true;
        invalidate();
    }

    private void updatePopupSel(float x) {
        int idx = (int) ((x - popupRect.left) / popupCell);
        if (idx < 0) idx = 0;
        if (idx >= popupOpts.size()) idx = popupOpts.size() - 1;
        if (idx != popupSel) {
            popupSel = idx;
            invalidate();
        }
    }

    private void commitVariant(String s) {
        if (host == null) return;
        if ("0".equals(s)) {
            space();
            return;
        }
        if (s.length() == 1 && s.charAt(0) >= '1' && s.charAt(0) <= '9') {
            typeChar(s);
            return;
        }
        if (s.length() == 1 && s.charAt(0) >= 'a' && s.charAt(0) <= 'z') {
            typeChar(s);
            return;
        }
        if (s.length() == 1 && Character.isLetter(s.charAt(0)) && "en".equals(pack.id)) {
            typeChar(s);
            return;
        }
        // 大写字母、带音标字母、上下角标、分数等直接上屏
        if (buf.length() > 0) commitText(dict.toTrad(buf.toString()));
        host.commit(s);
        prevWord = "";
        buf.setLength(0);
        assocMode = false;
        refreshCands();
    }

    // ---------------- 点击 ----------------

    private void clickKey(Key k) {
        bump();
        if ("char".equals(k.act)) {
            typeChar(k.arg);
        } else if ("t9".equals(k.act)) {
            typeT9(k.arg);
        } else if ("shift".equals(k.act)) {
            if (caps) {
                caps = false;
                shift = false;
            } else if (shift) {
                caps = true;
            } else {
                shift = true;
            }
            layoutPanel();
            invalidate();
        } else if ("back".equals(k.act)) {
            backspace();
        } else if ("space".equals(k.act)) {
            space();
        } else if ("enter".equals(k.act)) {
            doEnter();
        } else if ("panel".equals(k.act)) {
            screen = S_SYM;
            if ("sym".equals(k.arg)) {
                symCat = 5;
                symPage = 0;
                if (!"zh".equals(pack.id) && !"en".equals(pack.id)) symCat = 0;
            }
            layoutPanel();
            invalidate();
        }
    }

    private void clickZone(Zone z) {
        bump();
        String a = z.act;
        if ("top".equals(a)) {
            if ("hide".equals(z.arg)) {
                if (host != null) host.hide();
            } else if ("lang".equals(z.arg)) {
                toggleLang();
            } else if ("sym".equals(z.arg)) {
                screen = screen == S_SYM ? S_KEYS : S_SYM;
                layoutPanel();
                invalidate();
            } else if ("emoji".equals(z.arg)) {
                screen = screen == S_EMOJI ? S_KEYS : S_EMOJI;
                if (screen == S_EMOJI) emojiPage = 0;
                layoutPanel();
                invalidate();
            } else if ("clip".equals(z.arg)) {
                if (screen == S_CLIP) {
                    screen = S_KEYS;
                } else {
                    reloadClip();
                    screen = S_CLIP;
                }
                layoutPanel();
                invalidate();
            } else if ("settings".equals(z.arg)) {
                if (host != null) host.openSettings();
            }
            return;
        }
        if ("cand".equals(a)) {
            screen = S_CAND;
            candPage = 0;
            layoutPanel();
            invalidate();
            return;
        }
        if ("edit".equals(a)) {
            String act = z.arg;
            if ("back".equals(act)) {
                screen = S_KEYS;
                layoutPanel();
                invalidate();
                return;
            }
            if ("left".equals(act) || "right".equals(act) || "sleft".equals(act) || "sright".equals(act)) {
                int dir = ("left".equals(act) || "sleft".equals(act)) ? -1 : 1;
                boolean sel = act.startsWith("s");
                if (host != null) host.cursor(dir, sel);
                return;
            }
            if ("up".equals(act) || "down".equals(act)) {
                if (host != null) host.cursorLine("up".equals(act) ? -1 : 1, false);
                return;
            }
            if ("del".equals(act)) {
                backspace();
                return;
            }
            if (host != null) host.editor(act);
            return;
        }
        if ("method".equals(a)) {
            if ("voice".equals(z.arg)) {
                screen = S_KEYS;
                layoutPanel();
                invalidate();
                startVoice();
                return;
            }
            if ("more".equals(z.arg)) {
                screen = S_KEYS;
                layoutPanel();
                invalidate();
                if (host != null) host.openSettings();
                return;
            }
            pickMethod(z.arg);
            return;
        }
        if ("handact".equals(a)) {
            if ("undo".equals(z.arg)) {
                if (!strokes.isEmpty()) {
                    strokes.remove(strokes.size() - 1);
                    invalidate();
                }
                return;
            }
            if ("clear".equals(z.arg)) {
                strokes.clear();
                handCands.clear();
                cands.clear();
                invalidate();
                return;
            }
            return;
        }
        if ("panel".equals(a)) {
            if ("keys".equals(z.arg)) {
                screen = S_KEYS;
                emojiSearch = false;
                buf.setLength(0);
                refreshCands();
                layoutPanel();
                invalidate();
            }
            return;
        }
        if ("back".equals(a)) {
            backspace();
            return;
        }
        if ("space".equals(a)) {
            space();
            return;
        }
        if ("enter".equals(a)) {
            doEnter();
            return;
        }
        if ("symtab".equals(a)) {
            symCat = Integer.parseInt(z.arg);
            symPage = 0;
            layoutPanel();
            invalidate();
            return;
        }
        if ("symitem".equals(a)) {
            if (buf.length() > 0) {
                commitText(dict.toTrad(buf.toString()));
                buf.setLength(0);
            }
            if (host != null) host.commit(z.arg);
            prevWord = "";
            refreshCands();
            return;
        }
        if ("sympage".equals(a)) {
            symPage += Integer.parseInt(z.arg);
            if (symPage < 0) symPage = 0;
            layoutPanel();
            invalidate();
            return;
        }
        if ("emojitab".equals(a)) {
            emojiCat = Integer.parseInt(z.arg);
            emojiPage = 0;
            layoutPanel();
            invalidate();
            return;
        }
        if ("emojiitem".equals(a)) {
            if (host != null) host.commit(z.arg);
            return;
        }
        if ("emojipage".equals(a)) {
            emojiPage += Integer.parseInt(z.arg);
            if (emojiPage < 0) emojiPage = 0;
            layoutPanel();
            invalidate();
            return;
        }
        if ("emosearch".equals(a)) {
            emojiSearch = true;
            screen = S_KEYS;
            buf.setLength(0);
            assocMode = false;
            refreshCands();
            layoutPanel();
            invalidate();
            return;
        }
        if ("cliprow".equals(a)) {
            int idx = Integer.parseInt(z.arg);
            if (idx >= 0 && idx < clipItems.size() && host != null) {
                host.commit(clipItems.get(idx).text);
                ClipStore.add(ctx, clipItems.get(idx).text);
            }
            return;
        }
        if ("clipcheck".equals(a)) {
            int idx = Integer.parseInt(z.arg);
            if (clipSel.contains(idx)) clipSel.remove(Integer.valueOf(idx));
            else clipSel.add(idx);
            invalidate();
            return;
        }
        if ("clippage".equals(a)) {
            clipPage += Integer.parseInt(z.arg);
            if (clipPage < 0) clipPage = 0;
            layoutPanel();
            invalidate();
            return;
        }
        if ("clipact".equals(a)) {
            clipAction(z.arg);
            return;
        }
        if ("canditem".equals(a)) {
            commitCand(Integer.parseInt(z.arg));
            screen = S_KEYS;
            layoutPanel();
            invalidate();
            return;
        }
        if ("candpage".equals(a)) {
            candPage += Integer.parseInt(z.arg);
            if (candPage < 0) candPage = 0;
            layoutPanel();
            invalidate();
            return;
        }
    }

    private void clipAction(String act) {
        if (clipItems.size() == 0) return;
        ArrayList<Integer> targets = new ArrayList<Integer>();
        if (clipSel.size() > 0) {
            targets.addAll(clipSel);
        } else {
            targets.add(clipPage * 3);
        }
        if ("pin".equals(act)) {
            for (int i = 0; i < targets.size(); i++) {
                int k = targets.get(i);
                if (k >= 0 && k < clipItems.size()) {
                    ClipStore.Item it = clipItems.get(k);
                    it.pinned = !it.pinned;
                }
            }
            ClipStore.save(ctx, clipItems);
            if (host != null) host.toast("已切换暂存/永久");
        } else if ("del".equals(act)) {
            ClipStore.remove(ctx, clipItems, targets);
            clipSel.clear();
            if (host != null) host.toast("已删除 " + targets.size() + " 条");
        } else if ("dict".equals(act)) {
            int added = 0;
            for (int i = 0; i < targets.size(); i++) {
                int k = targets.get(i);
                if (k >= 0 && k < clipItems.size()) {
                    String t = clipItems.get(k).text;
                    if (t.length() > 0 && t.length() <= 12) {
                        dict.addUserWordAuto(t);
                        added++;
                    }
                }
            }
            if (host != null) host.toast("已加入词库 " + added + " 条");
        } else if ("read".equals(act)) {
            if (host != null) {
                String t = host.clipboard();
                if (t != null && t.length() > 0) {
                    ClipStore.add(ctx, t);
                    reloadClip();
                    if (host != null) host.toast("已读取系统剪贴板");
                } else {
                    host.toast("系统剪贴板为空");
                }
            }
        }
        reloadClip();
        layoutPanel();
        invalidate();
    }

    // ---------------- 输入逻辑 ----------------

    private void typeChar(String s) {
        if (s == null || s.length() == 0) return;
        if (emojiSearch) {
            if (s.length() == 1 && Character.isLetter(s.charAt(0))) {
                buf.append(s.toLowerCase());
            } else if ("⌫".equals(s)) {
                if (buf.length() > 0) buf.deleteCharAt(buf.length() - 1);
            }
            refreshCands();
            invalidate();
            return;
        }
        if ("zh".equals(pack.id) && ("wubi".equals(mode) || "cangjie".equals(mode))) {
            if (s.length() == 1 && Character.isLetter(s.charAt(0)) && s.charAt(0) < 128) {
                buf.append(Character.toLowerCase(s.charAt(0)));
                refreshCands();
                invalidate();
                return;
            }
            if (host != null) {
                if (buf.length() > 0) commitCand(0);
                host.commit(s);
            }
            return;
        }
        if ("zh".equals(pack.id)) {
            if (s.length() == 1 && s.charAt(0) >= 'a' && s.charAt(0) <= 'z') {
                if (assocMode) {
                    assocMode = false;
                }
                if (shift) {
                    shift = false;
                    caps = false;
                    layoutPanel();
                }
                buf.append(s.charAt(0));
                refreshCands();
                invalidate();
                return;
            }
            if (s.length() == 1 && s.charAt(0) >= 'A' && s.charAt(0) <= 'Z') {
                // 选择大写：直接上屏
                if (buf.length() > 0) commitCand(0);
                if (host != null) host.commit(s);
                if (shift && !caps) {
                    shift = false;
                    layoutPanel();
                }
                return;
            }
            if (host != null) {
                if (buf.length() > 0) commitCand(0);
                host.commit(s);
            }
            return;
        }
        if ("en".equals(pack.id)) {
            if (s.length() == 1 && Character.isLetter(s.charAt(0))) {
                String ch = shift || caps ? s.toUpperCase() : s.toLowerCase();
                buf.append(ch);
                if (shift && !caps) {
                    shift = false;
                    layoutPanel();
                }
                refreshCands();
                invalidate();
                return;
            }
            if (host != null) {
                if (buf.length() > 0) {
                    host.commit(buf.toString());
                    buf.setLength(0);
                }
                host.commit(s);
                refreshCands();
                invalidate();
            }
            return;
        }
        // 其他语言包：直接上屏
        String out = s;
        if (shift && !caps && s.length() == 1) out = s.toUpperCase();
        if (host != null) host.commit(out);
        if (shift && !caps) {
            shift = false;
            layoutPanel();
        }
        invalidate();
    }

    /** 九键：数字进缓冲区，其他标点直接上屏。 */
    private void typeT9(String s) {
        if (s == null || s.length() == 0) return;
        if (s.length() == 1 && s.charAt(0) >= '0' && s.charAt(0) <= '9') {
            assocMode = false;
            buf.append(s.charAt(0));
            refreshCands();
            invalidate();
            return;
        }
        if ("'".equals(s)) return;
        if (buf.length() > 0) commitCand(0);
        if (host != null) host.commit(s);
    }

    /** 手写识别。 */
    private void recognizeHand() {
        if (strokes.isEmpty() || handBusy) return;
        final ArrayList<float[]> copy = new ArrayList<float[]>(strokes);
        handBusy = true;
        new Thread(new Runnable() {
            public void run() {
                Hand h = Hand.get(ctx);
                final String[] r = h == null ? new String[0] : h.recognize(copy, 12);
                ui.post(new Runnable() {
                    public void run() {
                        handCands.clear();
                        for (int i = 0; i < r.length; i++) handCands.add(r[i]);
                        handBusy = false;
                        cands.clear();
                        cands.addAll(handCands);
                        invalidate();
                    }
                });
            }
        }).start();
    }

    private void backspace() {
        if (emojiSearch) {
            if (buf.length() > 0) {
                buf.deleteCharAt(buf.length() - 1);
                refreshCands();
                invalidate();
            } else {
                emojiSearch = false;
                screen = S_EMOJI;
                layoutPanel();
                invalidate();
            }
            return;
        }
        if (buf.length() > 0) {
            buf.deleteCharAt(buf.length() - 1);
            refreshCands();
            invalidate();
            return;
        }
        if (assocMode) {
            assocMode = false;
            cands.clear();
            invalidate();
            return;
        }
        if (host != null) host.del();
    }

    private void space() {
        if (emojiSearch) {
            emojiSearch = false;
            screen = S_EMOJI;
            layoutPanel();
            invalidate();
            return;
        }
        if (buf.length() > 0) {
            commitRaw();
            return;
        }
        if (assocMode && cands.size() > 0) {
            commitCand(0);
            return;
        }
        if (host != null) host.commit(" ");
        prevWord = "";
        refreshCands();
    }

    /** 空格/回车时的兜底上屏：中文取首选候选，英文保留手打原文。 */
    private void commitRaw() {
        if (buf.length() == 0) return;
        if ("en".equals(pack.id)) {
            if (host != null) host.commit(buf.toString());
            buf.setLength(0);
            if (host != null) host.commit(" ");
            prevWord = "";
            assocMode = false;
            refreshCands();
            invalidate();
            return;
        }
        if (cands.size() > 0) commitCand(0);
    }

    private void doEnter() {
        if (buf.length() > 0) commitRaw();
        if (host != null) host.enter();
        prevWord = "";
        assocMode = false;
        refreshCands();
    }

    private void commitCand(int i) {
        if (i < 0 || i >= cands.size()) return;
        String s = cands.get(i);
        if (emojiSearch) {
            if (host != null) host.commit(s);
            emojiSearch = false;
            screen = S_EMOJI;
            buf.setLength(0);
            refreshCands();
            layoutPanel();
            invalidate();
            return;
        }
        commitText(s);
        // 分词上屏：候选只覆盖拼音的一部分时，剩下的拼音留在输入里继续选
        String rest = "";
        if ("zh".equals(pack.id)) {
            String pin = dict.pinyinOf(s);
            String cur = buf.toString();
            if (pin.length() > 0 && cur.length() > pin.length() && cur.startsWith(pin)) {
                rest = cur.substring(pin.length());
            }
        }
        buf.setLength(0);
        if ("zh".equals(pack.id) && "hand".equals(mode)) {
            strokes.clear();
            handCands.clear();
        }
        if ("en".equals(pack.id)) {
            if (host != null) host.commit(" ");
            prevWord = "";
            assocMode = false;
        } else {
            dict.learnPair(prevWord, s);
            prevWord = s;
            if (rest.length() > 0) buf.append(rest);
            assocMode = buf.length() == 0 && Prefs.assoc(ctx);
        }
        refreshCands();
        layoutPanel();
        invalidate();
    }

    private void commitText(String s) {
        if (host == null) return;
        String out = s;
        if ("zh".equals(pack.id) && Prefs.trad(ctx)) out = dict.toTrad(s);
        host.commit(out);
    }

    private void refreshCands() {
        cands.clear();
        candRects.clear();
        if (emojiSearch) {
            if (buf.length() > 0) {
                ArrayList<Integer> r = emoji.search(buf.toString());
                for (int i = 0; i < r.size(); i++) cands.add(emoji.emoji(r.get(i)));
            }
        } else if ("zh".equals(pack.id) && "hand".equals(mode)) {
            cands.addAll(handCands);
        } else if ("zh".equals(pack.id) && ("wubi".equals(mode) || "cangjie".equals(mode))) {
            if (buf.length() > 0 && codes != null) cands.addAll(codes.query(buf.toString(), 30));
        } else if ("zh".equals(pack.id) && "t9".equals(mode)) {
            if (buf.length() > 0) cands.addAll(dict.queryT9(buf.toString(), Prefs.rare(ctx)));
        } else if ("zh".equals(pack.id)) {
            if (buf.length() > 0) {
                cands.addAll(dict.query(buf.toString(), Prefs.rare(ctx)));
            } else if (assocMode && Prefs.assoc(ctx)) {
                cands.addAll(dict.assoc(prevWord, Prefs.rare(ctx)));
            }
        } else if ("en".equals(pack.id)) {
            if (buf.length() > 0) {
                String q = buf.toString().toLowerCase();
                for (int i = 0; i < enWords.length && cands.size() < 5; i++) {
                    if (enWords[i].startsWith(q) && !enWords[i].equals(q)) cands.add(enWords[i]);
                }
            }
        }
    }

    /** 切换中文输入方式：码表/模板没装就先提示去下载。 */
    private void pickMethod(String id) {
        if ("wubi".equals(id) && !CodeTable.installed(ctx, "wubi86")) {
            if (host != null) host.toast("五笔码表未安装，设置 → 输入方式 里下载");
            return;
        }
        if ("cangjie".equals(id) && !CodeTable.installed(ctx, "cangjie5")) {
            if (host != null) host.toast("仓颉码表未安装，设置 → 输入方式 里下载");
            return;
        }
        if ("hand".equals(id) && !Hand.installed(ctx)) {
            if (host != null) host.toast("手写模板未安装，设置 → 输入方式 里下载");
            return;
        }
        Prefs.setMethod(ctx, id);
        mode = id;
        buf.setLength(0);
        assocMode = false;
        strokes.clear();
        handCands.clear();
        cands.clear();
        screen = S_KEYS;
        refreshCands();
        layoutPanel();
        invalidate();
    }

    /** 语音输入：先看权限和识别服务，再起一次识别。 */
    private void startVoice() {
        if (!Voice.permitted(ctx)) {
            if (host != null) host.toast("先在设置里给录音权限");
            if (host != null) host.openSettings();
            return;
        }
        if (!Voice.available(ctx)) {
            if (host != null) host.toast("系统没有语音识别服务");
            return;
        }
        if (host != null) host.toast("说话…");
        Voice.start(ctx, Prefs.voiceLang(ctx), new Voice.Cb() {
            public void onText(final String s) {
                ui.post(new Runnable() {
                    public void run() {
                        if (host != null) host.commit(s);
                        refreshCands();
                        invalidate();
                    }
                });
            }

            public void onError(final String m) {
                ui.post(new Runnable() {
                    public void run() {
                        if (host != null) host.toast(m);
                    }
                });
            }
        });
    }

    private void toggleLang() {
        if (screen == S_METHOD) {
            screen = S_KEYS;
            layoutPanel();
            invalidate();
            return;
        }
        if ("zh".equals(pack.id)) {
            Prefs.setLang(ctx, "en");
        } else {
            Prefs.setLang(ctx, "zh");
        }
        pack = LangPack.get(ctx, Prefs.lang(ctx));
        buf.setLength(0);
        assocMode = false;
        shift = false;
        caps = false;
        refreshCands();
        layoutPanel();
        invalidate();
    }

    public void refresh() {
        reload();
        refreshCands();
        layoutPanel();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        try {
            dict.saveBigram();
        } catch (Exception ignored) {
        }
    }
}
