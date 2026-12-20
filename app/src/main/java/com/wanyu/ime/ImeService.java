package com.wanyu.ime;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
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
