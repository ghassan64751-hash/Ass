package com.leap.assistant;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class Gemini {
    private static final String[] MODELS = {"gemini-flash-lite-latest", "gemini-flash-latest"};

    private Gemini() {}

    /** يرجع {"package": "...", "query": "..."} */
    static JSONObject ask(String key, String command, String apps) throws Exception {
        String prompt = "You control an Android TV box. Installed apps (name | package):\n" + apps
                + "\nUser command (any language, usually Arabic): " + command
                + "\n\nReturn JSON only: {\"package\":\"...\",\"query\":\"...\"}\n"
                + "- package: the exact package name, from the list above, of the app the user wants.\n"
                + "- query: what to search for inside that app, exactly in the user's own language and script. "
                + "Empty string if the user only asks to open the app.";

        JSONObject part = new JSONObject().put("text", prompt);
        JSONObject content = new JSONObject().put("parts", new JSONArray().put(part));
        JSONObject body = new JSONObject()
                .put("contents", new JSONArray().put(content))
                .put("generationConfig", new JSONObject().put("responseMimeType", "application/json"));
        byte[] payload = body.toString().getBytes("UTF-8");

        Exception last = new Exception("no attempt");
        for (int attempt = 0; attempt < 3; attempt++) {
            for (String m : MODELS) {
                try {
                    return call(key, m, payload);
                } catch (Exception e) {
                    last = e;
                }
            }
            Thread.sleep(1000);
        }
        throw last;
    }

    private static JSONObject call(String key, String model, byte[] payload) throws Exception {
        URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(8000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        c.setRequestProperty("x-goog-api-key", key);
        c.setDoOutput(true);
        try (OutputStream os = c.getOutputStream()) {
            os.write(payload);
        }
        int code = c.getResponseCode();
        InputStream is = code < 400 ? c.getInputStream() : c.getErrorStream();
        String resp = readAll(is);
        if (code >= 400) {
            throw new Exception("HTTP " + code + " (" + model + ") " + resp.substring(0, Math.min(120, resp.length())));
        }
        JSONObject j = new JSONObject(resp);
        String txt = j.getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
        txt = txt.replace("```json", "").replace("```", "").trim();
        return new JSONObject(txt);
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
        is.close();
        return bo.toString("UTF-8");
    }
}
