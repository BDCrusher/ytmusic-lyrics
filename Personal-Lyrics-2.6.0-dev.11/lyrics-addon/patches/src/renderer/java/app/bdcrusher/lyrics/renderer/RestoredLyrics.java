package app.bdcrusher.lyrics.renderer;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Displays the current Morphe lyric result using the local Better Lyrics renderer. */
public final class RestoredLyrics {
    private static final String PREFIX = "app.morphe.extension.music.";
    private static final String ROOT = "https://appassets.androidplatform.net/bdcrusher-lyrics/";
    private static final Map<String, Method> METHODS = new HashMap<>();

    private RestoredLyrics() {}

    public static void show(ViewGroup panel, Object lyrics) {
        try {
            java.lang.reflect.Field field = panel.getClass().getDeclaredField("scrollView");
            field.setAccessible(true);
            ScrollView scroll = (ScrollView) field.get(panel);
            if (!(scroll.getParent() instanceof FrameLayout)) return;
            FrameLayout parent = (FrameLayout) scroll.getParent();
            for (int i = 0; i < parent.getChildCount(); i++) {
                if (parent.getChildAt(i) instanceof Surface) {
                    ((Surface) parent.getChildAt(i)).update(lyrics);
                    return;
                }
            }
            Surface surface = new Surface(scroll);
            parent.addView(surface, parent.indexOfChild(scroll) + 1, new FrameLayout.LayoutParams(-1, -1));
            surface.update(lyrics);
        } catch (Exception error) {
            android.util.Log.w("BDCrusherLyrics", "Using Morphe lyrics", error);
        }
    }

    private static Object invoke(Class<?> type, Object receiver, String name) throws Exception {
        String key = type.getName() + "#" + name;
        Method method = METHODS.get(key);
        if (method == null) {
            method = type.getMethod(name);
            METHODS.put(key, method);
        }
        return method.invoke(receiver);
    }

    private static Object invoke(Object receiver, String name) throws Exception {
        return invoke(receiver.getClass(), receiver, name);
    }

    private static long number(Object receiver, String name) throws Exception {
        return ((Number) invoke(receiver, name)).longValue();
    }

    private static Object manager() throws Exception {
        return invoke(Class.forName(PREFIX + "patches.lyrics.LyricsManager"), null, "getInstance");
    }

    private static Class<?> video() throws ClassNotFoundException {
        return Class.forName(PREFIX + "shared.VideoInformation");
    }

    private static String recording() throws Exception {
        return (String) invoke(video(), null, "getVideoId");
    }

    private static long offset(Object manager) throws Exception {
        return number(manager, "getTemporaryOffsetMs") + ((Number) setting("LYRICS_OFFSET_MS")).longValue();
    }

    private static Object setting(String key) throws Exception {
        Object setting = Class.forName(PREFIX + "settings.Settings").getField(key).get(null);
        return invoke(setting, "get");
    }

    private static JSONObject lyricsPayload(Object lyrics) throws Exception {
        JSONObject result = new JSONObject().put("key", "device-lyrics").put("source", invoke(lyrics, "providerName"));
        Object credits = invoke(lyrics, "credits");
        if (credits instanceof List) result.put("providerCredits", new JSONArray((List<?>) credits));
        Object raw = invoke(lyrics, "rawFormat");
        if (raw instanceof String && !((String) raw).isEmpty() && "ttml".equals(invoke(lyrics, "formatType"))) {
            return result.put("format", "ttml").put("raw", raw);
        }
        JSONArray lines = new JSONArray();
        List<?> source = (List<?>) invoke(lyrics, "lines");
        boolean synced = Boolean.TRUE.equals(invoke(lyrics, "synced"));
        for (int i = 0; i < source.size(); i++) {
            Object line = source.get(i);
            long start = Math.max(0, number(line, "startTimeMs"));
            long end = number(line, "endTimeMs");
            if (end <= start && i + 1 < source.size()) end = number(source.get(i + 1), "startTimeMs");
            JSONObject row = new JSONObject().put("words", invoke(line, "text"))
                    .put("startTimeMs", start).put("durationMs", synced ? Math.max(0, end - start) : 0)
                    .put("isBackground", invoke(line, "isBG"));
            Object agent = invoke(line, "agentId");
            if (agent != null) row.put("agent", agent);
            List<?> words = (List<?>) invoke(line, "words");
            if (words != null && !words.isEmpty()) {
                JSONArray parts = new JSONArray();
                for (Object word : words) {
                    long from = number(word, "startMs");
                    String spaces = Boolean.TRUE.equals(invoke(word, "endsWithSpace")) ? " " : "";
                    parts.put(new JSONObject().put("startTimeMs", from)
                            .put("durationMs", Math.max(0, number(word, "endMs") - from))
                            .put("words", invoke(word, "text") + spaces));
                }
                row.put("parts", parts);
            }
            lines.put(row);
        }
        return result.put("lyrics", lines);
    }

    private static final class Surface extends FrameLayout {
        private final ScrollView scroll;
        private final WebView web;
        private final Runnable tick = this::sample;
        private Object lyrics;
        private String videoId;
        private int generation;
        private boolean ready;
        private boolean disposed;
        private boolean nativeMode;
        private boolean covered;

        @SuppressLint("SetJavaScriptEnabled")
        Surface(ScrollView scroll) {
            super(scroll.getContext());
            this.scroll = scroll;
            setVisibility(INVISIBLE);
            web = new WebView(getContext());
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setAllowFileAccess(false);
            web.getSettings().setAllowContentAccess(false);
            web.getSettings().setBlockNetworkLoads(true);
            web.setBackgroundColor(0);
            web.addJavascriptInterface(new Bridge(), "BDNative");
            web.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                    return true;
                }

                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                    String url = request.getUrl().toString();
                    if (url.startsWith(ROOT)) {
                        String name = url.substring(ROOT.length());
                        String mime = mimeFor(name);
                        if (mime != null) {
                            try {
                                return new WebResourceResponse(mime, "UTF-8",
                                        getContext().getAssets().open("bdcrusher-lyrics/" + name));
                            } catch (IOException ignored) {}
                        }
                    }
                    return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                            java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
                }

                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail details) {
                    dispose();
                    return true;
                }
            });
            addView(web, new LayoutParams(-1, -1));
            web.loadUrl(ROOT + "index.html");
        }

        private static String mimeFor(String name) {
            switch (name) {
                case "index.html": return "text/html";
                case "renderer.js": return "application/javascript";
                case "variables.css":
                case "host.css":
                case "lyrics.css":
                case "instrumental.css":
                case "image-highlights.css": return "text/css";
                case "Satoshi-Variable.woff2": return "font/woff2";
                default: return null;
            }
        }

        void update(Object value) throws Exception {
            String id = recording();
            if (disposed || (value == lyrics && id.equals(videoId))) return;
            uncover();
            generation++;
            lyrics = value;
            videoId = id;
            if (ready && !nativeMode) render();
        }

        private void render() throws Exception {
            if (lyrics == null || !recording().equals(videoId)) return;
            Object manager = manager();
            Object track = invoke(manager, "getCurrentTrack");
            if (track == null) return;
            JSONObject metadata = new JSONObject().put("generation", generation).put("deviceTrack", true)
                    .put("videoId", videoId).put("title", invoke(track, "title")).put("artist", invoke(track, "artist"))
                    .put("album", invoke(track, "album")).put("duration", invoke(track, "durationSeconds"));
            script("track", metadata.toString());
            JSONObject appearance = new JSONObject().put("fontSize", setting("LYRICS_TEXT_SIZE"))
                    .put("wordSync", setting("LYRICS_WORD_SYNC")).put("tapSeek", setting("LYRICS_TAP_TO_SEEK"))
                    .put("offset", number(manager, "getTemporaryOffsetMs"));
            script("settings", appearance.toString());
            script("source", generation + "," + lyricsPayload(lyrics));
            script("health", generation + ",{\"pending\":0,\"waiting\":0,\"found\":true}");
            removeCallbacks(tick);
            post(tick);
        }

        private void sample() {
            try {
                if (disposed || nativeMode) return;
                if (!recording().equals(videoId)) {
                    uncover();
                    lyrics = null;
                    return;
                }
                if (getWindowVisibility() == VISIBLE) {
                    Object manager = manager();
                    JSONObject state = new JSONObject().put("generation", generation)
                            .put("position", number(manager, "getVideoPositionMs") - offset(manager))
                            .put("playing", invoke(manager, "isPlaying")).put("rate", invoke(manager, "getPlaybackSpeed"))
                            .put("sampledAt", System.currentTimeMillis()).put("visible", true);
                    script("state", state.toString());
                } else {
                    script("visible", "false");
                }
                postDelayed(tick, getWindowVisibility() == VISIBLE ? 125 : 700);
            } catch (Exception failure) {
                uncover();
            }
        }

        private void script(String method, String args) {
            if (!disposed && ready) web.evaluateJavascript("window.BDC&&window.BDC." + method + "(" + args + ")", null);
        }

        private void uncover() {
            setVisibility(INVISIBLE);
            if (covered) scroll.setVisibility(VISIBLE);
            covered = false;
        }

        private void dispose() {
            if (disposed) return;
            disposed = true;
            uncover();
            removeCallbacks(tick);
            removeView(web);
            web.destroy();
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            removeCallbacks(tick);
            uncover();
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (!isAttachedToWindow()) dispose();
                else if (ready && !nativeMode) {
                    try { render(); } catch (Exception failure) { uncover(); }
                }
            });
        }

        public final class Bridge {
            @JavascriptInterface public void ready() {
                post(() -> {
                    if (disposed) return;
                    ready = true;
                    try { render(); } catch (Exception failure) { uncover(); }
                });
            }

            @JavascriptInterface public void displayed(int id, String key) {
                if (!"device-lyrics".equals(key)) return;
                onCurrent(id, () -> {
                    if (nativeMode || covered || scroll.getVisibility() != VISIBLE) return;
                    covered = true;
                    scroll.setVisibility(INVISIBLE);
                    setVisibility(VISIBLE);
                });
            }

            @JavascriptInterface public void seek(int id, long ms) {
                onCurrent(id, () -> {
                    if (!Boolean.TRUE.equals(setting("LYRICS_TAP_TO_SEEK"))) return;
                    Object manager = manager();
                    long target = (long) manager.getClass().getMethod("toVideoTimeMs", long.class)
                            .invoke(manager, ms + RestoredLyrics.offset(manager));
                    long duration = ((Number) invoke(video(), null, "getVideoLength")).longValue();
                    if (duration > 0) video().getMethod("bdcrusherSeekToLyric", long.class)
                            .invoke(null, Math.max(0, Math.min(target, duration - 1)));
                });
            }

            @JavascriptInterface public void offset(int id, int step) {
                if (step != 100 && step != -100) return;
                onCurrent(id, () -> {
                    Object manager = manager();
                    int value = (int) Math.max(-10000, Math.min(10000, number(manager, "getTemporaryOffsetMs") + step));
                    manager.getClass().getMethod("setTemporaryOffsetMs", int.class).invoke(manager, value);
                    script("settings", new JSONObject().put("offset", value).toString());
                });
            }

            @JavascriptInterface public void copy(int id, String text) {
                if (text == null || text.length() > 100000) return;
                onCurrent(id, () -> ((ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE))
                        .setPrimaryClip(ClipData.newPlainText("Lyrics", text)));
            }

            @JavascriptInterface public void useMorphe() {
                post(() -> {
                    nativeMode = true;
                    removeCallbacks(tick);
                    uncover();
                });
            }

            @JavascriptInterface public void openContributor(int id, String url) {}
            @JavascriptInterface public void dock(boolean collapsed) {}
            @JavascriptInterface public void diagnostic(int id, String source, String message) {}

            private void onCurrent(int id, Action action) {
                post(() -> {
                    try {
                        if (!disposed && id == generation && recording().equals(videoId)) action.run();
                    } catch (Exception failure) { uncover(); }
                });
            }
        }
    }

    private interface Action { void run() throws Exception; }
}
