package org.saplingagent.simple;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single-page chat with MiniMax. The API key, endpoint and model come from
 * resources generated at build time (see build.sh); none are in source.
 * Requests run here in Java so the page never sees the key and no CORS applies.
 */
public final class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final Map<String, HttpURLConnection> running = new ConcurrentHashMap<>();
    private WebView web;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.parseColor("#153E2D"));
        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        web.addJavascriptInterface(new Bridge(), "MiniMax");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if ("file".equals(uri.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) { }
                return true;
            }
        });
        setContentView(web);
        if (state != null) web.restoreState(state);
        else web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        for (HttpURLConnection c : running.values()) c.disconnect();
        pool.shutdownNow();
        web.destroy();
        super.onDestroy();
    }

    private void call(String fn, String id, String arg) {
        final String js = "window." + fn + "(" + JSONObject.quote(id) + ","
                + JSONObject.quote(arg == null ? "" : arg) + ")";
        ui.post(() -> { if (!isDestroyed()) web.evaluateJavascript(js, null); });
    }

    private final class Bridge {
        @JavascriptInterface
        public String model() { return getString(R.string.minimax_model); }

        @JavascriptInterface
        public String version() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
            catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public void send(final String id, final String messagesJson) {
            pool.execute(() -> stream(id, messagesJson));
        }

        @JavascriptInterface
        public void stop(String id) {
            HttpURLConnection c = running.remove(id);
            if (c != null) c.disconnect();
        }
    }

    private void stream(String id, String messagesJson) {
        HttpURLConnection c = null;
        try {
            JSONObject body = new JSONObject();
            body.put("model", getString(R.string.minimax_model));
            body.put("stream", true);
            body.put("messages", new JSONArray(messagesJson));
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);

            c = (HttpURLConnection) new URL(getString(R.string.minimax_endpoint)).openConnection();
            running.put(id, c);
            c.setRequestMethod("POST");
            c.setConnectTimeout(20_000);
            c.setReadTimeout(180_000);
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + getString(R.string.minimax_api_key));
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "text/event-stream");
            c.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = c.getOutputStream()) { out.write(payload); }

            int code = c.getResponseCode();
            if (code / 100 != 2) {
                call("onMiniMaxError", id, "HTTP " + code + ": " + errorText(c.getErrorStream()));
                return;
            }
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.isEmpty()) continue;
                    if ("[DONE]".equals(data)) break;
                    JSONObject chunk = new JSONObject(data);
                    if (chunk.has("base_resp")) {
                        JSONObject base = chunk.getJSONObject("base_resp");
                        if (base.optInt("status_code", 0) != 0) {
                            call("onMiniMaxError", id, base.optString("status_msg", "MiniMax error"));
                            return;
                        }
                    }
                    JSONArray choices = chunk.optJSONArray("choices");
                    if (choices == null || choices.length() == 0) continue;
                    JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                    if (delta == null) continue;
                    String text = delta.optString("content", "");
                    if (!text.isEmpty()) call("onMiniMaxChunk", id, text);
                }
            }
            call("onMiniMaxDone", id, "");
        } catch (Exception e) {
            if (running.containsKey(id)) {
                call("onMiniMaxError", id, e.getClass().getSimpleName() + ": " + e.getMessage());
            } else {
                call("onMiniMaxDone", id, "");
            }
        } finally {
            running.remove(id);
            if (c != null) c.disconnect();
        }
    }

    private static String errorText(InputStream in) {
        if (in == null) return "";
        try (InputStream stream = in) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = stream.read(chunk)) > 0 && buffer.size() < 4096) buffer.write(chunk, 0, n);
            String text = buffer.toString("UTF-8");
            try {
                JSONObject json = new JSONObject(text);
                JSONObject error = json.optJSONObject("error");
                if (error != null) return error.optString("message", text);
                JSONObject base = json.optJSONObject("base_resp");
                if (base != null) return base.optString("status_msg", text);
            } catch (Exception ignored) { }
            return text;
        } catch (Exception e) {
            return "";
        }
    }
}
