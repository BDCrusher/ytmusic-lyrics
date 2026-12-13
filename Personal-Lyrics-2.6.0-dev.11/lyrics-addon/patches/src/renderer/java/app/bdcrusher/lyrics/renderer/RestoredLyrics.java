package app.bdcrusher.lyrics.renderer;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebSettings;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Displays the current Morphe lyric result using the local Better Lyrics renderer. */
public final class RestoredLyrics {
    private static final String PREFIX = "app.morphe.extension.music.";
    private static final String ROOT = "https://appassets.androidplatform.net/bdcrusher-lyrics/";
    private static final Map<String, Method> METHODS = new HashMap<>();
    private static final Map<String, Field> FIELDS = new HashMap<>();
    private static final String LYRICS_MODEL = PREFIX + "patches.lyrics.model.Lyrics";

    private static WeakReference<Surface> activeSurface = new WeakReference<>(null);

    private RestoredLyrics() {}

    /** Leave background drawing in Morphe and render exactly one set of lyrics controls. */
    public static boolean drawNativeChild(ViewGroup panel, View child) {
        Surface surface = activeSurface.get();
        return surface == null || surface.panel != panel || !surface.covered
                || child == surface || child == surface.artworkBackground || child == surface.dynamicBackground;
    }

    public static void playbackChanged() {
        Surface surface = activeSurface.get();
        if (surface != null && surface.covered) surface.scheduleSample();
    }

    public static void show(ViewGroup panel, Object lyrics) {
        panel.post(() -> bind(panel, lyrics));
    }

    private static void bind(ViewGroup panel, Object lyrics) {
        try {
            if (!panel.isAttachedToWindow() || invoke(panel, "getCurrentLyrics") != lyrics) return;
            ScrollView scroll = (ScrollView) field(panel, "scrollView");
            if (!(scroll.getParent() instanceof FrameLayout)) return;
            FrameLayout parent = (FrameLayout) scroll.getParent();
            for (int i = 0; i < parent.getChildCount(); i++) {
                if (parent.getChildAt(i) instanceof Surface) {
                    ((Surface) parent.getChildAt(i)).update(lyrics);
                    return;
                }
            }
            Surface surface = new Surface(panel, scroll);
            parent.addView(surface, new FrameLayout.LayoutParams(-1, -1));
            surface.update(lyrics);
        } catch (Exception error) {
            android.util.Log.w("BDCrusherLyrics", "Using Morphe lyrics", error);
        }
    }

    private static Object invoke(Class<?> type, Object receiver, String name) throws Exception {
        String key = type.getName() + "#" + name;
        Method method = METHODS.get(key);
        if (method == null) {
            try { method = type.getMethod(name); }
            catch (NoSuchMethodException privateMethod) { method = type.getDeclaredMethod(name); }
            method.setAccessible(true);
            METHODS.put(key, method);
        }
        return method.invoke(receiver);
    }

    private static Object invoke(Object receiver, String name) throws Exception {
        return invoke(receiver.getClass(), receiver, name);
    }

    private static Object field(Object receiver, String name) throws Exception {
        String key = receiver.getClass().getName() + "#" + name;
        Field field = FIELDS.get(key);
        if (field == null) {
            field = receiver.getClass().getDeclaredField(name);
            field.setAccessible(true);
            FIELDS.put(key, field);
        }
        return field.get(receiver);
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

    private static JSONObject lyricsPayload(Object lyrics, Set<String> links) throws Exception {
        JSONObject result = new JSONObject().put("key", "device-lyrics").put("source", invoke(lyrics, "providerName"));
        links.clear();
        JSONArray contributors = new JSONArray();
        credit(contributors, links, "Lyrics from " + invoke(lyrics, "providerName"),
                (String) invoke(lyrics, "sourceUrl"));
        List<?> credits = (List<?>) invoke(lyrics, "credits");
        if (credits != null) {
            Class<?> creditLink = Class.forName(PREFIX + "patches.lyrics.model.CreditLink");
            Method decode = creditLink.getMethod("decode", String.class);
            Method strip = creditLink.getMethod("strip", String.class);
            for (Object line : credits) {
                Object decoded = decode.invoke(null, line);
                credit(contributors, links, (String) strip.invoke(null, line),
                        decoded == null ? null : (String) invoke(decoded, "url"));
            }
        }
        Object writers = invoke(lyrics, "songwriters");
        if (writers instanceof List) result.put("songwriters", new JSONArray((List<?>) writers));
        result.put("contributors", contributors);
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

    private static void credit(JSONArray contributors, Set<String> links, String label, String url)
            throws org.json.JSONException {
        if (label == null || label.isEmpty()) return;
        JSONObject credit = new JSONObject().put("label", label);
        if (url != null) {
            Uri uri = Uri.parse(url);
            if (("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null) {
                links.add(url);
                credit.put("url", url);
            }
        }
        contributors.put(credit);
    }

    private static final class Surface extends FrameLayout {
        private final ViewGroup panel;
        private final ScrollView scroll;
        private final View artworkBackground;
        private final View dynamicBackground;
        private final Map<View, Integer> nativeAccessibility = new IdentityHashMap<>();
        private final SharedPreferences prefs;
        private final Set<String> links = new HashSet<>();
        private final List<Object> sourceChoices = new ArrayList<>();
        private final List<String> sourceOrder = new ArrayList<>();
        private List<?> recentTranslations;
        private List<?> recentRomanizations;
        private String recentControls;
        private String recentMode;
        private boolean recentPerWordRomaji;
        private long nextControlSample;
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
        Surface(ViewGroup panel, ScrollView scroll) throws Exception {
            super(scroll.getContext());
            this.panel = panel;
            this.scroll = scroll;
            artworkBackground = (View) field(panel, "artworkBackgroundView");
            dynamicBackground = (View) field(panel, "dynamicBackgroundView");
            prefs = getContext().getSharedPreferences("bdcrusher_lyrics_panel", Context.MODE_PRIVATE);
            setVisibility(INVISIBLE);
            web = new WebView(getContext());
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setAllowFileAccess(false);
            web.getSettings().setAllowContentAccess(false);
            // HTTPS asset requests must reach the interceptor, which serves bundled files
            // and returns a local error for every other URL.
            web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            web.setBackgroundColor(0);
            setClickable(true);
            web.addJavascriptInterface(new Bridge(), "BDNative");
            web.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                    return true;
                }

                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest request) {
                    String url = request.getUrl().toString();
                    if (url.startsWith(ROOT)) {
                        String name = url.substring(ROOT.length());
                        String mime = request.isForMainFrame() && !"index.html".equals(name) ? null : mimeFor(name);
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

                @Override public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
                    if (request.isForMainFrame()) dispose();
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
                case "renderer.js":
                case "braccato.js": return "application/javascript";
                case "stage.css":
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
            if (!id.equals(videoId)) sourceOrder.clear();
            generation++;
            sourceChoices.clear();
            links.clear();
            recentTranslations = null;
            recentRomanizations = null;
            recentControls = null;
            recentMode = null;
            nextControlSample = 0;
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
            float textSp = ((Number) setting("LYRICS_TEXT_SIZE")).floatValue();
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            float textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSp, metrics) / metrics.density;
            JSONObject appearance = new JSONObject().put("fontSize", textSize)
                    .put("wordSync", setting("LYRICS_WORD_SYNC")).put("tapSeek", setting("LYRICS_TAP_TO_SEEK"))
                    .put("systemReducedMotion", !ValueAnimator.areAnimatorsEnabled())
                    .put("offset", number(manager, "getTemporaryOffsetMs"));
            Class<?> colors = Class.forName(PREFIX + "patches.lyrics.ui.LyricsColors");
            int textColor = ((Number) invoke(colors, null, "lineTextColor")).intValue();
            appearance.put("textColor", String.format(Locale.ROOT, "#%06x", textColor & 0xffffff));
            appearance.put("pillColor", android.graphics.Color.luminance(textColor) < 0.4f
                    ? "rgba(0,0,0,.09)" : "rgba(255,255,255,.12)");
            script("settings", appearance.toString());
            script("panelOptions", preferences().toString());
            script("source", generation + "," + lyricsPayload(lyrics, links));
            sampleControls();
            sendSources();
            script("health", generation + ",{\"pending\":0,\"waiting\":0,\"found\":true}");
            removeCallbacks(tick);
            post(tick);
        }

        private JSONObject preferences() throws org.json.JSONException {
            return new JSONObject().put("letterWave", prefs.getBoolean("letterWave", true))
                    .put("reducedMotion", prefs.getBoolean("reducedMotion", false))
                    .put("passive", prefs.getBoolean("passive", false))
                    .put("forceCenter", prefs.getBoolean("forceCenter", false))
                    .put("showInstrumental", prefs.getBoolean("showInstrumental", true))
                    .put("lineSpacing", prefs.getInt("lineSpacing", 100))
                    .put("dockCollapsed", prefs.getBoolean("dockCollapsed", false));
        }

        private void sampleControls() throws Exception {
            if (invoke(panel, "getCurrentLyrics") != lyrics) return;
            Object display = field(panel, "onlyModeState");
            String mode = invoke(display, "mode").toString();
            List<?> translated = (List<?>) field(panel, "translatedLines");
            List<?> romanized = (List<?>) field(panel, "romanizedLines");
            boolean refresh = Boolean.TRUE.equals(field(panel, "refreshInProgress"));
            boolean perWord = Boolean.TRUE.equals(field(panel, "perWordRomaji"));
            String controls = new JSONObject().put("refreshing", refresh)
                    .put("canRefresh", field(panel, "refreshView") != null)
                    .put("canTranslate", field(panel, "translateView") != null && "NONE".equals(mode))
                    .put("canRomanize", field(panel, "romanizeView") != null && "NONE".equals(mode))
                    .put("translating", invoke(display, "isTranslateInProgress"))
                    .put("romanizing", invoke(display, "isRomanizeInProgress"))
                    .put("translated", translated != null).put("romanized", romanized != null || perWord)
                    .toString();
            if (!controls.equals(recentControls)) {
                recentControls = controls;
                script("panelControls", generation + "," + controls);
            }
            if (translated == recentTranslations && romanized == recentRomanizations
                    && mode.equals(recentMode) && perWord == recentPerWordRomaji) return;
            recentPerWordRomaji = perWord;
            recentTranslations = translated;
            recentRomanizations = romanized;
            recentMode = mode;
            JSONArray rows = new JSONArray();
            List<?> lines = (List<?>) invoke(lyrics, "lines");
            Class<?> lineType = Class.forName(PREFIX + "patches.lyrics.model.LyricsLine");
            Method onlyText = panel.getClass().getDeclaredMethod("textToCopyAt", lineType, int.class);
            onlyText.setAccessible(true);
            Method reading = perWord || romanized != null
                    ? Class.forName(PREFIX + "patches.lyrics.ui.LyricsSpanBuilder").getMethod(
                            "romanizationForOnlyMode", lineType, int.class, List.class) : null;
            for (int i = 0; i < lines.size(); i++) {
                Object line = lines.get(i);
                Object trans = translated != null && i < translated.size() ? translated.get(i) : null;
                Object romaText = reading == null ? null : reading.invoke(null, line, i, romanized);
                Object replacement = "NONE".equals(mode) ? null : onlyText.invoke(panel, line, i);
                rows.put(new JSONObject().put("time", Math.max(0, number(line, "startTimeMs")))
                        .put("text", invoke(line, "text")).put("translation", trans)
                        .put("romanization", romaText).put("replacement", replacement));
            }
            script("panelConversions", generation + "," + rows);
        }

        private void sendSources() throws Exception {
            Object manager = manager();
            Object current = invoke(manager, "getCurrentLyrics");
            if (current == null || Boolean.TRUE.equals(field(panel, "refreshInProgress"))) {
                sourceChoices.clear();
                script("panelSources", generation + ",[]");
                return;
            }
            Object queue = field(manager, "candidateQueue");
            List<?> pending;
            synchronized (queue) { pending = new ArrayList<>((java.util.Collection<?>) queue); }
            List<Object> ranked = new ArrayList<>(pending);
            ranked.sort((first, second) -> {
                @SuppressWarnings("unchecked") Comparable<Object> candidate = (Comparable<Object>) first;
                return candidate.compareTo(second);
            });
            Method fingerprint = Class.forName(PREFIX + "patches.lyrics.LyricsMatch")
                    .getDeclaredMethod("fingerprint", Class.forName(LYRICS_MODEL));
            fingerprint.setAccessible(true);
            String selected = (String) fingerprint.invoke(null, current);
            Map<String, Object> available = new LinkedHashMap<>();
            available.put(selected, current);
            for (Object candidate : ranked) {
                Object option = invoke(candidate, "lyrics");
                available.putIfAbsent((String) fingerprint.invoke(null, option), option);
                if (available.size() == 48) break;
            }
            sourceOrder.retainAll(available.keySet());
            for (String key : available.keySet()) if (!sourceOrder.contains(key)) sourceOrder.add(key);
            sourceChoices.clear();
            JSONArray options = new JSONArray();
            for (String key : sourceOrder) {
                Object option = available.get(key);
                options.put(new JSONObject().put("index", sourceChoices.size()).put("selected", key.equals(selected))
                        .put("name", invoke(option, "providerName")).put("synced", invoke(option, "synced")));
                sourceChoices.add(option);
            }
            script("panelSources", generation + "," + options);
        }

        private void scheduleSample() {
            removeCallbacks(tick);
            post(tick);
        }

        private void sample() {
            try {
                if (disposed || nativeMode) return;
                if (!recording().equals(videoId) || invoke(panel, "getCurrentLyrics") != lyrics
                        || scroll.getVisibility() != VISIBLE) {
                    uncover();
                    lyrics = null;
                    return;
                }
                if (getWindowVisibility() == VISIBLE) {
                    Object manager = manager();
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now >= nextControlSample) {
                        nextControlSample = now + 375;
                        sampleControls();
                    }
                    JSONObject state = new JSONObject().put("generation", generation)
                            .put("position", number(manager, "getPositionMs"))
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
            if (!covered) return;
            covered = false;
            for (Map.Entry<View, Integer> entry : nativeAccessibility.entrySet()) {
                entry.getKey().setImportantForAccessibility(entry.getValue());
            }
            nativeAccessibility.clear();
            if (activeSurface.get() == this) activeSurface.clear();
            panel.invalidate();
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
                    Surface previous = activeSurface.get();
                    if (previous != null && previous != Surface.this) previous.uncover();
                    bringToFront();
                    for (int i = 0; i < panel.getChildCount(); i++) {
                        View child = panel.getChildAt(i);
                        if (child == Surface.this) continue;
                        nativeAccessibility.put(child, child.getImportantForAccessibility());
                        child.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                    }
                    covered = true;
                    activeSurface = new WeakReference<>(Surface.this);
                    setVisibility(VISIBLE);
                    panel.invalidate();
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

            @JavascriptInterface public void openContributor(int id, String url) {
                onCurrent(id, () -> {
                    if (!links.contains(url)) return;
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            .addCategory(Intent.CATEGORY_BROWSABLE)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { getContext().startActivity(intent); }
                    catch (android.content.ActivityNotFoundException ignored) {}
                });
            }

            @JavascriptInterface public void dock(boolean collapsed) {
                post(() -> {
                    if (!disposed && !nativeMode) prefs.edit().putBoolean("dockCollapsed", collapsed).apply();
                });
            }

            @JavascriptInterface public void appearance(String key, int value) {
                post(() -> {
                    if (disposed || nativeMode) return;
                    SharedPreferences.Editor editor = prefs.edit();
                    switch (key) {
                        case "letterWave":
                        case "reducedMotion":
                        case "passive":
                        case "forceCenter":
                        case "showInstrumental": editor.putBoolean(key, value == 1); break;
                        case "lineSpacing": editor.putInt(key, Math.max(85, Math.min(145, value))); break;
                        default: return;
                    }
                    editor.apply();
                    try { script("panelOptions", preferences().toString()); }
                    catch (Exception failure) { uncover(); }
                });
            }

            @JavascriptInterface public void sources(int id) {
                onCurrent(id, Surface.this::sendSources);
            }

            @JavascriptInterface public void selectSource(int id, int index) {
                onCurrent(id, () -> {
                    if (index < 0 || index >= sourceChoices.size()) return;
                    if (Boolean.TRUE.equals(field(panel, "refreshInProgress"))) return;
                    Object option = sourceChoices.get(index);
                    Object manager = manager();
                    if (option == invoke(manager, "getCurrentLyrics")) return;
                    sourceChoices.clear();
                    manager.getClass().getMethod("publishPreferred", Class.forName(LYRICS_MODEL))
                            .invoke(manager, option);
                });
            }

            @JavascriptInterface public void action(int id, String name) {
                onCurrent(id, () -> {
                    if (invoke(panel, "getCurrentLyrics") != lyrics) return;
                    switch (name) {
                        case "refresh": invoke(panel, "onRefreshClicked"); break;
                        case "translate": invoke(panel, "onTranslateClicked"); break;
                        case "romanize": invoke(panel, "onRomanizeClicked"); break;
                        default: return;
                    }
                    sampleControls();
                });
            }
            @JavascriptInterface public void diagnostic(int id, String source, String message) {}

            private void onCurrent(int id, Action action) {
                post(() -> {
                    try {
                        if (!disposed && !nativeMode && id == generation && recording().equals(videoId)
                                && invoke(panel, "getCurrentLyrics") == lyrics) action.run();
                    } catch (Exception failure) { uncover(); }
                });
            }
        }
    }

    private interface Action { void run() throws Exception; }
}
