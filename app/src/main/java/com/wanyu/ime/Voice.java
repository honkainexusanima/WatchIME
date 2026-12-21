package com.wanyu.ime;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/** 语音输入：系统识别服务 + 语言参数，识别结果直接上屏。 */
public final class Voice {

    public interface Cb {
        void onText(String s);

        void onError(String msg);
    }

    private static SpeechRecognizer sr;

    public static boolean permitted(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean available(Context c) {
        try {
            return SpeechRecognizer.isRecognitionAvailable(c);
        } catch (Exception e) {
            return false;
        }
    }

    public static void stop() {
        try {
            if (sr != null) {
                sr.cancel();
                sr.destroy();
            }
        } catch (Exception ignored) {
        }
        sr = null;
    }

    public static void start(Context c, String lang, final Cb cb) {
        stop();
        try {
            sr = SpeechRecognizer.createSpeechRecognizer(c);
        } catch (Exception e) {
            cb.onError("语音识别启动失败");
            return;
        }
        sr.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle b) {
            }

            public void onBeginningOfSpeech() {
            }

            public void onRmsChanged(float v) {
            }

            public void onBufferReceived(byte[] b) {
            }

            public void onEndOfSpeech() {
            }

            public void onError(int code) {
                stop();
                cb.onError(msg(code));
            }

            public void onResults(Bundle b) {
                stop();
                cb.onText(best(b));
            }

            public void onPartialResults(Bundle b) {
            }

            public void onEvent(int t, Bundle b) {
            }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
        i.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        try {
            sr.startListening(i);
        } catch (Exception e) {
            cb.onError("语音识别启动失败");
        }
    }

    private static String best(Bundle b) {
        ArrayList<String> r = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (r == null || r.isEmpty()) return "";
        return r.get(0);
    }

    private static String msg(int code) {
        switch (code) {
            case SpeechRecognizer.ERROR_AUDIO:
                return "录音出错";
            case SpeechRecognizer.ERROR_CLIENT:
                return "识别被取消";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "没拿到录音权限";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "网络不通";
            case SpeechRecognizer.ERROR_NO_MATCH:
                return "没听清";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "识别服务忙";
            case SpeechRecognizer.ERROR_SERVER:
                return "识别服务出错";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "没听到声音";
            default:
                return "识别失败";
        }
    }

    private Voice() {
    }
}
