package io.github.papadenkilab.irodorinews;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.View;
import android.view.ViewGroup;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URLConnection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Runs the bundled chibi-runtime WebAssembly models in an invisible local WebView. */
final class ChibiTtsRuntime {
    static final class Result {
        final byte[] pcm;
        final int sampleRate;
        final int samples;

        Result(byte[] pcm, int sampleRate, int samples) {
            this.pcm = pcm;
            this.sampleRate = sampleRate;
            this.samples = samples;
        }
    }

    private static final String ASSET_HOST = "appassets.androidplatform.net";
    private static final String PAGE_URL = "https://" + ASSET_HOST + "/assets/chibi/index.html";
    private static final int SAMPLE_RATE = 24000;

    private final Activity activity;
    private final ViewGroup host;
    private final File customModelFile;
    private final String requiredVoice;
    private final Object stateLock = new Object();
    private final ConcurrentHashMap<String, Pending> pending = new ConcurrentHashMap<>();
    private volatile WebView webView;
    private volatile boolean ready;
    private volatile boolean closed;
    private volatile String initError;
    private int nextRequest;

    ChibiTtsRuntime(Activity activity, ViewGroup host, File customModelFile, String requiredVoice) {
        this.activity = activity;
        this.host = host;
        this.customModelFile = customModelFile;
        this.requiredVoice = requiredVoice;
    }

    boolean usesModelFile(File candidate) {
        if (customModelFile == null) return candidate == null;
        return candidate != null && customModelFile.equals(candidate);
    }

    Result speak(String text, String voice, double speed, BooleanSupplier cancelled)
            throws Exception {
        ensureReady(cancelled);
        String id = "chibi-" + System.nanoTime() + "-" + (++nextRequest);
        Pending result = new Pending();
        pending.put(id, result);
        String script = "window.ChibiApp.speak(" + JSONObject.quote(id) + ","
                + JSONObject.quote(text) + "," + JSONObject.quote(voice) + ","
                + Double.toString(speed) + ");";
        activity.runOnUiThread(() -> {
            WebView view = webView;
            if (closed || view == null) {
                finishWithError(id, result, "chibi-tts WebViewを利用できません");
                return;
            }
            try {
                view.evaluateJavascript(script, null);
            } catch (Exception error) {
                finishWithError(id, result, error.toString());
            }
        });

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
        try {
            while (!result.done.await(200, TimeUnit.MILLISECONDS)) {
                if (cancelled.getAsBoolean() || closed) throw new InterruptedIOException();
                if (System.nanoTime() >= deadline) {
                    throw new IOException("chibi-ttsの音声生成がタイムアウトしました");
                }
            }
            if (result.error != null) throw new IOException("chibi-tts: " + result.error);
            if (result.sampleRate != SAMPLE_RATE || result.sampleCount <= 0
                    || result.pcm.size() != result.sampleCount * 2) {
                throw new IOException("chibi-ttsから不完全な音声データが返りました");
            }
            return new Result(result.pcm.toByteArray(), result.sampleRate, result.sampleCount);
        } finally {
            pending.remove(id, result);
        }
    }

    private void ensureReady(BooleanSupplier cancelled) throws Exception {
        if (!ready && initError == null && !closed) {
            activity.runOnUiThread(this::createWebView);
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180);
        synchronized (stateLock) {
            while (!ready && initError == null && !closed) {
                if (cancelled.getAsBoolean()) throw new InterruptedIOException();
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) throw new IOException("chibi-ttsの初期化がタイムアウトしました");
                TimeUnit.NANOSECONDS.timedWait(stateLock,
                        Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(200)));
            }
        }
        if (closed) throw new InterruptedIOException();
        if (!ready) throw new IOException("chibi-ttsの初期化に失敗しました: " + initError);
    }

    private void createWebView() {
        if (closed || webView != null) return;
        try {
            WebView view = new WebView(activity);
            WebSettings settings = view.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(false);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setJavaScriptCanOpenWindowsAutomatically(false);
            if (Build.VERSION.SDK_INT >= 21) {
                settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            }
            view.setBackgroundColor(Color.TRANSPARENT);
            view.setAlpha(0.01f);
            view.setFocusable(false);
            if (Build.VERSION.SDK_INT >= 16) {
                view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
            view.addJavascriptInterface(new Bridge(), "ChibiAndroid");
            view.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(
                        WebView view, WebResourceRequest request) {
                    return intercept(request.getUrl());
                }

                @SuppressWarnings("deprecation")
                @Override public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                    return intercept(Uri.parse(url));
                }

                @Override public void onReceivedError(WebView view, WebResourceRequest request,
                        android.webkit.WebResourceError error) {
                    if (request.isForMainFrame()) {
                        setInitError("アプリ内のchibi-ttsページを読み込めませんでした: "
                                + error.getDescription());
                    }
                }
            });
            webView = view;
            host.addView(view, new ViewGroup.LayoutParams(1, 1));
            String page = PAGE_URL;
            if (customModelFile != null) page += "?custom=" + Uri.encode(customModelFile.getName());
            view.loadUrl(page);
        } catch (Exception error) {
            setInitError(error.toString());
        }
    }

    private WebResourceResponse intercept(Uri uri) {
        if (!ASSET_HOST.equals(uri.getHost())) {
            return response("text/plain", 403, "Blocked", new ByteArrayInputStream(new byte[0]));
        }
        String path = uri.getPath();
        if (path != null && path.startsWith("/chibi-models/")) {
            String name = path.substring("/chibi-models/".length());
            try {
                File directory = new File(activity.getFilesDir(), "chibi-tts-models").getCanonicalFile();
                File model = new File(directory, name).getCanonicalFile();
                if (!model.getPath().startsWith(directory.getPath() + File.separator)
                        || !model.isFile()) {
                    return response("text/plain", 404, "Not Found",
                            new ByteArrayInputStream(new byte[0]));
                }
                return response("application/octet-stream", 200, "OK", new java.io.FileInputStream(model));
            } catch (IOException error) {
                return response("text/plain", 404, "Not Found",
                        new ByteArrayInputStream(new byte[0]));
            }
        }
        if (path == null || !path.startsWith("/assets/chibi/")) {
            return response("text/plain", 404, "Not Found", new ByteArrayInputStream(new byte[0]));
        }
        String asset = path.substring("/assets/".length());
        try {
            InputStream stream = activity.getAssets().open(asset);
            return response(mimeType(asset), 200, "OK", stream);
        } catch (IOException error) {
            return response("text/plain", 404, "Not Found", new ByteArrayInputStream(new byte[0]));
        }
    }

    private WebResourceResponse response(String mime, int status, String reason, InputStream body) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        headers.put("X-Content-Type-Options", "nosniff");
        headers.put("Access-Control-Allow-Origin", "https://" + ASSET_HOST);
        String encoding = mime.startsWith("text/") || mime.contains("javascript")
                ? "UTF-8" : null;
        return new WebResourceResponse(mime, encoding, status, reason, headers, body);
    }

    private String mimeType(String asset) {
        String lower = asset.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".html")) return "text/html";
        if (lower.endsWith(".mjs") || lower.endsWith(".js")) return "application/javascript";
        if (lower.endsWith(".wasm")) return "application/wasm";
        if (lower.endsWith(".tsv")) return "text/tab-separated-values";
        if (lower.endsWith(".gguf")) return "application/octet-stream";
        return URLConnection.guessContentTypeFromName(asset) != null
                ? URLConnection.guessContentTypeFromName(asset) : "application/octet-stream";
    }

    private void setReady(int sampleRate, String voicesJson) {
        boolean hasVoice = false;
        boolean hasYamato = false;
        boolean hasMio = false;
        try {
            org.json.JSONArray voices = new org.json.JSONArray(voicesJson);
            for (int i = 0; i < voices.length(); i++) {
                String voice = voices.getString(i);
                if (voice.equals(requiredVoice)) hasVoice = true;
                if (voice.equals("yamato")) hasYamato = true;
                if (voice.equals("mio")) hasMio = true;
            }
        } catch (Exception error) {
            setInitError("chibi-ttsの話者一覧を読み取れません: " + error.getMessage());
            return;
        }
        if (sampleRate != SAMPLE_RATE || !hasVoice
                || (customModelFile == null && (!hasYamato || !hasMio))) {
            setInitError("同梱モデルの構成を確認できません");
            return;
        }
        synchronized (stateLock) {
            ready = true;
            initError = null;
            stateLock.notifyAll();
        }
    }

    private void setInitError(String message) {
        synchronized (stateLock) {
            ready = false;
            initError = message;
            stateLock.notifyAll();
        }
        for (Map.Entry<String, Pending> entry : pending.entrySet()) {
            finishWithError(entry.getKey(), entry.getValue(), message);
        }
    }

    private void finishWithError(String id, Pending result, String message) {
        synchronized (result) {
            if (result.finished) return;
            result.error = message;
            result.finished = true;
            result.done.countDown();
        }
        pending.remove(id, result);
    }

    private final class Bridge {
        @JavascriptInterface public void onReady(int sampleRate, String voices) {
            setReady(sampleRate, voices);
        }

        @JavascriptInterface public void onInitError(String message) {
            setInitError(message);
        }

        @JavascriptInterface public void onSpeakError(String id, String message) {
            Pending result = pending.get(id);
            if (result != null) finishWithError(id, result, message);
        }

        @JavascriptInterface public void onAudioChunk(String id, int sequence, String base64,
                boolean last, int sampleRate, int sampleCount) {
            Pending result = pending.get(id);
            if (result == null) return;
            synchronized (result) {
                if (result.finished) return;
                try {
                    if (sequence != result.nextSequence) {
                        throw new IOException("音声チャンクの順序が不正です");
                    }
                    if (result.nextSequence == 0) {
                        result.sampleRate = sampleRate;
                        result.sampleCount = sampleCount;
                    } else if (result.sampleRate != sampleRate || result.sampleCount != sampleCount) {
                        throw new IOException("音声チャンクの情報が一致しません");
                    }
                    byte[] bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                    result.pcm.write(bytes, 0, bytes.length);
                    result.nextSequence++;
                    if (last) {
                        if (result.pcm.size() != result.sampleCount * 2) {
                            throw new IOException("音声データの長さが一致しません");
                        }
                        result.finished = true;
                        result.done.countDown();
                        pending.remove(id, result);
                    }
                } catch (Exception error) {
                    result.error = error.getMessage();
                    result.finished = true;
                    result.done.countDown();
                    pending.remove(id, result);
                }
            }
        }
    }

    private static final class Pending {
        final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        final CountDownLatch done = new CountDownLatch(1);
        int sampleRate;
        int sampleCount;
        int nextSequence;
        String error;
        boolean finished;
    }

    void close() {
        closed = true;
        setInitError("chibi-ttsの利用を終了しました");
        Runnable destroy = () -> {
            WebView view = webView;
            webView = null;
            if (view != null) {
                try { view.stopLoading(); } catch (Exception ignored) {}
                try { view.removeJavascriptInterface("ChibiAndroid"); } catch (Exception ignored) {}
                if (view.getParent() instanceof ViewGroup) {
                    ((ViewGroup) view.getParent()).removeView(view);
                }
                view.destroy();
            }
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) destroy.run();
        else activity.runOnUiThread(destroy);
    }
}
