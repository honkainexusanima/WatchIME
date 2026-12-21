package com.wanyu.ime;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.SystemClock;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Toast;

/** 输入法服务。 */
public class ImeService extends InputMethodService implements ImeView.Host {

    private ImeView view;
    private ClipboardManager cm;
    private String lastClip;
    private boolean visible;

    private final ClipboardManager.OnPrimaryClipChangedListener clipListener =
            new ClipboardManager.OnPrimaryClipChangedListener() {
                public void onPrimaryClipChanged() {
                    if (!visible || !Prefs.autoClip(ImeService.this)) return;
                    try {
                        ClipData d = cm.getPrimaryClip();
                        if (d == null || d.getItemCount() == 0) return;
                        CharSequence t = d.getItemAt(0).coerceToText(ImeService.this);
                        if (t == null) return;
                        String s = t.toString();
                        if (s.length() == 0 || s.equals(lastClip)) return;
                        lastClip = s;
                        ClipStore.add(ImeService.this, s);
                    } catch (Exception ignored) {
                    }
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.addPrimaryClipChangedListener(clipListener);
        } catch (Exception ignored) {
        }
    }

    @Override
    public View onCreateInputView() {
        view = new ImeView(this);
        view.setHost(this);
        return view;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        visible = true;
        if (view != null) {
            view.onStartEditor();
            view.refresh();
        }
        if (!Prefs.hintShown(this)) {
            Prefs.setHintShown(this, true);
            Toast.makeText(this, "长按字母选大小写，长按数字滑选角标/分数", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        visible = false;
        if (view != null) view.refresh();
        super.onFinishInputView(finishingInput);
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        return true;
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public void onDestroy() {
        try {
            if (cm != null) cm.removePrimaryClipChangedListener(clipListener);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    public void commit(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || s == null) return;
        ic.commitText(s, 1);
    }

    public void del() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) {
            ic.commitText("", 1);
            return;
        }
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL));
    }

    public void enter() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        EditorInfo ei = getCurrentInputEditorInfo();
        int action = ei == null ? EditorInfo.IME_ACTION_NONE
                : (ei.imeOptions & EditorInfo.IME_MASK_ACTION);
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action);
        } else {
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        }
    }

    public void hide() {
        requestHideSelf(0);
    }

    public void openSettings() {
        try {
            Intent i = new Intent(this, SettingsActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开设置：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    public void openLangMenu() {
        try {
            Intent i = new Intent(this, SettingsActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.putExtra("focus", "lang");
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开设置：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }


    /** 光标移动：dir 负数向左、正数向右，单位是字符；select 为真时扩选。 */
    public void cursor(int dir, boolean select) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || dir == 0) return;
        try {
            ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
            if (et != null && et.text != null) {
                int len = et.text.length();
                int s = et.selectionStart, e = et.selectionEnd;
                if (s < 0 || e < 0) {
                    s = e = Math.min(Math.max(0, s), len);
                }
                int pos;
                int a, b2;
                if (select) {
                    if (s == e) {
                        a = Math.min(s, s + dir);
                        b2 = Math.max(s, s + dir);
                    } else {
                        // 已有选中区间时，继续按方向扩或缩
                        if (dir > 0) {
                            a = s;
                            b2 = Math.min(len, e + dir);
                        } else {
                            a = Math.max(0, s + dir);
                            b2 = e;
                        }
                    }
                    ic.setSelection(a, b2);
                    return;
                }
                pos = (s != e ? (dir > 0 ? e : s) : s) + dir;
                if (pos < 0) pos = 0;
                if (pos > len) pos = len;
                ic.setSelection(pos, pos);
                return;
            }
        } catch (Exception ignored) {
        }
        int key = dir > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        int n = Math.min(Math.abs(dir), 4);
        for (int i = 0; i < n; i++) {
            if (!select) {
                sendDownUpKeyEvents(key);
            } else {
                long t = SystemClock.uptimeMillis();
                ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0, KeyEvent.META_SHIFT_ON));
                ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0, KeyEvent.META_SHIFT_ON));
            }
        }
    }

    /** 上下移动/整行跳转：按方向键处理。 */
    public void cursorLine(int dir, boolean select) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        int key = dir > 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP;
        if (!select) {
            sendDownUpKeyEvents(key);
            return;
        }
        long t = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, key, 0, KeyEvent.META_SHIFT_ON));
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, key, 0, KeyEvent.META_SHIFT_ON));
    }

    /** 编辑动作：全选、复制、剪切、粘贴。 */
    public void editor(String act) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        try {
            if ("all".equals(act)) {
                if (!ic.performContextMenuAction(android.R.id.selectAll)) {
                    ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
                    if (et != null && et.text != null) ic.setSelection(0, et.text.length());
                }
                return;
            }
            if ("copy".equals(act)) {
                CharSequence sel = ic.getSelectedText(0);
                if (sel == null || sel.length() == 0) {
                    toast("先选中文字");
                    return;
                }
                if (cm == null) cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("wanyu", sel));
                toast("已复制");
                return;
            }
            if ("cut".equals(act)) {
                CharSequence sel = ic.getSelectedText(0);
                if (sel == null || sel.length() == 0) {
                    toast("先选中文字");
                    return;
                }
                if (cm == null) cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("wanyu", sel));
                ic.commitText("", 1);
                toast("已剪切");
                return;
            }
            if ("paste".equals(act)) {
                String s2 = clipboard();
                if (s2 == null || s2.length() == 0) {
                    if (!ic.performContextMenuAction(android.R.id.paste)) toast("剪贴板是空的");
                    return;
                }
                ic.commitText(s2, 1);
                return;
            }
        } catch (Exception e) {
            toast("操作失败");
        }
    }

    public void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    public String clipboard() {
        try {
            if (cm == null) cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData d = cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return null;
            CharSequence t = d.getItemAt(0).coerceToText(this);
            return t == null ? null : t.toString();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (isInputViewShown()) {
                hide();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @SuppressWarnings("deprecation")
    private void compat() {
        if (Build.VERSION.SDK_INT < 0) return;
    }
}
