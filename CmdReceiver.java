package com.leap.assistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

public class CmdReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent i) {
        String a = i.getAction();
        if ("com.leap.assistant.SET_KEY".equals(a)) {
            String k = i.getStringExtra("key");
            if (k != null && !k.trim().isEmpty()) {
                ctx.getSharedPreferences("a", Context.MODE_PRIVATE).edit().putString("gemini_key", k.trim()).apply();
                Toast.makeText(ctx, "تم حفظ المفتاح", Toast.LENGTH_SHORT).show();
            }
        } else if ("com.leap.assistant.COMMAND".equals(a)) {
            String t = i.getStringExtra("text");
            if (t == null || t.trim().isEmpty()) return;
            if (AssistService.instance != null) {
                AssistService.instance.handleText(t.trim());
            } else {
                Toast.makeText(ctx, "فعّل خدمة الوصول أولاً", Toast.LENGTH_LONG).show();
            }
        }
    }
}
