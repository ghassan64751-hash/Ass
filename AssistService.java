package com.leap.assistant;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AssistService extends AccessibilityService {
    static AssistService instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private SpeechRecognizer rec;

    @Override
    protected void onServiceConnected() {
        instance = this;
        toast("المساعد جاهز");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        if (rec != null) rec.destroy();
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {}

    /** زر المايك / البحث في الريموت */
    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_SEARCH || k == KeyEvent.KEYCODE_VOICE_ASSIST || k == KeyEvent.KEYCODE_ASSIST) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) startListening();
            return true;
        }
        return false;
    }

    void toast(final String s) {
        main.post(() -> Toast.makeText(getApplicationContext(), s, Toast.LENGTH_LONG).show());
    }

    // ---------- الصوت ----------
    void startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("صلاحية المايك ناقصة");
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("ما فيه خدمة تعرف صوتي في الجهاز");
            return;
        }
        main.post(() -> {
            if (rec != null) rec.destroy();
            rec = SpeechRecognizer.createSpeechRecognizer(getApplicationContext());
            rec.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle b) { toast("تكلم..."); }
                public void onBeginningOfSpeech() {}
                public void onRmsChanged(float v) {}
                public void onBufferReceived(byte[] b) {}
                public void onEndOfSpeech() {}
                public void onPartialResults(Bundle b) {}
                public void onEvent(int t, Bundle b) {}
                public void onError(int code) {
                    toast(code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            ? "ما سمعت شي" : "خطأ في الصوت: " + code);
                }
                public void onResults(Bundle b) {
                    ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r != null && !r.isEmpty()) handleText(r.get(0));
                }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-SA");
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            rec.startListening(i);
        });
    }

    // ---------- فهم الأمر عبر Gemini ----------
    void handleText(final String text) {
        final String key = getSharedPreferences("a", Context.MODE_PRIVATE).getString("gemini_key", "");
        if (key.isEmpty()) {
            toast("ضع مفتاح Gemini أولاً");
            return;
        }
        toast("سمعت: " + text);
        final String apps = listApps();
        bg.execute(() -> {
            try {
                JSONObject d = Gemini.ask(key, text, apps);
                final String pkg = d.optString("package", "");
                final String q = d.optString("query", "");
                main.post(() -> run(pkg, q));
            } catch (Exception e) {
                toast("خطأ: " + e.getMessage());
            }
        });
    }

    private String listApps() {
        PackageManager pm = getPackageManager();
        Map<String, String> m = new LinkedHashMap<>();
        String[] cats = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (String cat : cats) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                String p = r.activityInfo.packageName;
                if (!m.containsKey(p) && !p.equals(getPackageName())) m.put(p, String.valueOf(r.loadLabel(pm)));
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> x : m.entrySet()) {
            sb.append(x.getValue()).append(" | ").append(x.getKey()).append('\n');
        }
        return sb.toString();
    }

    // ---------- التنفيذ ----------
    private String searchUrl(String pkg, String q) {
        String e = Uri.encode(q);
        if (pkg.contains("soundcloud")) return "https://soundcloud.com/search?q=" + e;
        if (pkg.contains("youtube") || pkg.contains("smarttube")) {
            return "https://www.youtube.com/results?search_query=" + e;
        }
        return null;
    }

    private boolean launch(String pkg, String url) {
        PackageManager pm = getPackageManager();
        Intent in;
        if (url != null) {
            in = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            in.setPackage(pkg);
            in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(in);
                return true;
            } catch (Exception ignored) {
                // التطبيق ما يدعم الرابط، نفتحه عادي
            }
        }
        in = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (in == null) in = pm.getLaunchIntentForPackage(pkg);
        if (in == null) return false;
        in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(in);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void run(String pkg, String q) {
        if (pkg.isEmpty()) {
            toast("ما عرفت أي تطبيق تقصد");
            return;
        }
        String url = q.isEmpty() ? null : searchUrl(pkg, q);
        if (!launch(pkg, url)) {
            toast("ما قدرت أفتح: " + pkg);
            return;
        }
        if (!q.isEmpty()) fillSearch(pkg, q, 0);
    }

    /** يقرأ الشاشة، يلقى مربع البحث، يكتب الكلمة (العربي مدعوم) ويضغط Enter */
    private void fillSearch(final String pkg, final String q, final int tries) {
        main.postDelayed(() -> {
            boolean done = false;
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null && pkg.equals(String.valueOf(root.getPackageName()))) {
                AccessibilityNodeInfo edit = findEdit(root);
                if (edit != null) {
                    typeAndSubmit(edit, q);
                    done = true;
                } else {
                    AccessibilityNodeInfo s = findSearchIcon(root);
                    if (s != null) s.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
            }
            if (!done) {
                if (tries < 16) fillSearch(pkg, q, tries + 1);
                else toast("ما لقيت مربع البحث");
            }
        }, tries == 0 ? 3500 : 800);
    }

    private void typeAndSubmit(final AccessibilityNodeInfo e, String q) {
        e.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        e.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, q);
        e.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        main.postDelayed(() -> {
            e.refresh();
            boolean ok = false;
            if (Build.VERSION.SDK_INT >= 30) {
                ok = e.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
            }
            if (!ok) {
                AccessibilityNodeInfo s = findSearchIcon(getRootInActiveWindow());
                if (s != null) s.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        }, 900);
    }

    private AccessibilityNodeInfo findEdit(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isVisibleToUser()
                && (n.isEditable() || "android.widget.EditText".equals(String.valueOf(n.getClassName())))) {
            return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findEdit(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    private AccessibilityNodeInfo findSearchIcon(AccessibilityNodeInfo n) {
        if (n == null) return null;
        String d = (String.valueOf(n.getContentDescription()) + "|" + String.valueOf(n.getText())).toLowerCase();
        if (n.isVisibleToUser() && (d.contains("search") || d.contains("بحث"))) {
            AccessibilityNodeInfo c = n;
            while (c != null && !c.isClickable()) c = c.getParent();
            if (c != null) return c;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findSearchIcon(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }
}
