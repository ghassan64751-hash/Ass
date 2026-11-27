package com.leap.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private TextView status;
    private EditText keyBox, cmdBox;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int p = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(p, p, p, p);

        status = new TextView(this);
        status.setTextSize(18);
        root.addView(status);

        keyBox = new EditText(this);
        keyBox.setHint("مفتاح Gemini API");
        keyBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(keyBox);
        root.addView(btn("حفظ المفتاح", v -> {
            String k = keyBox.getText().toString().trim();
            if (!k.isEmpty()) {
                getSharedPreferences("a", Context.MODE_PRIVATE).edit().putString("gemini_key", k).apply();
                keyBox.setText("");
                refresh();
            }
        }));

        cmdBox = new EditText(this);
        cmdBox.setHint("اكتب أمر، مثال: افتح ساوندكلاود وابحث عن فيروز");
        root.addView(cmdBox);
        root.addView(btn("نفّذ الأمر", v -> {
            String t = cmdBox.getText().toString().trim();
            if (t.isEmpty()) return;
            if (AssistService.instance == null) toast("فعّل خدمة الوصول أولاً");
            else AssistService.instance.handleText(t);
        }));
        root.addView(btn("اسمع (مايك)", v -> {
            if (AssistService.instance == null) toast("فعّل خدمة الوصول أولاً");
            else AssistService.instance.startListening();
        }));
        root.addView(btn("صلاحية المايك", v ->
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1)));
        root.addView(btn("فتح إعدادات الوصول", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onRequestPermissionsResult(int c, String[] p, int[] r) {
        super.onRequestPermissionsResult(c, p, r);
        refresh();
    }

    private void refresh() {
        boolean key = !getSharedPreferences("a", Context.MODE_PRIVATE).getString("gemini_key", "").isEmpty();
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        status.setText("خدمة الوصول: " + (AssistService.instance != null ? "شغالة" : "غير مفعّلة")
                + "\nالمايك: " + (mic ? "مسموح" : "غير مسموح")
                + "\nمفتاح Gemini: " + (key ? "محفوظ" : "غير موجود"));
    }

    private Button btn(String t, View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(t);
        x.setOnClickListener(l);
        return x;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
