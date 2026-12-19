package io.github.papadenkilab.irodorinews;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.SeekBar;
import android.widget.ProgressBar;
import android.widget.CheckBox;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String[] MODEL_NAMES = {
            "MF（標準・速い）", "PDD-4step（最速級）", "PDD-2step（最速・長文は崩れやすい）",
            "v5-Small（品質）"};
    private static final String DEFAULT_NEWS_INSTRUCTIONS =
            "ニュース番組のアナウンサーのように、落ち着いた中立的な口調で、明瞭に自然な速さで読み上げてください。"
            + "句読点で短く間を取り、数字や固有名詞は聞き取りやすく。感情を誇張せず、長時間聴いても疲れにくい語り方にしてください。";
    private static final String[] MODEL_FILES = {
            "Irodori-TTS-1.3B-MF-v5-Q8_0.gguf",
            "Irodori-TTS-1.3B-PDD-4step-v5-Q8_0.gguf",
            "Irodori-TTS-1.3B-PDD-2step-v5-Q8_0.gguf",
            "Irodori-TTS-1.3B-v5-Q8_0.gguf"};
    private static final long[] MODEL_SIZES = {
            1647491296L, 1759757216L, 1759669920L, 1658369632L};
    private static final String[] MODEL_HASHES = {
            "4f490910588f6ca63165a397c822f7435d438830bbcbb68b36682c96b163d507",
            "33b87bec3b9bcc7d777b7ecdaebd2b987584883098e119949f9aaf40cb3ad25d",
            "de80a83609274d9808ea59ddcafdf5ec6208b5e7c73aa273493a7b4250f59976",
            "b7e32a22df96c0de6c720b8f1fefcb44e4f4f2660e8e55d1ca310e703ac6cda7"};
    private static final String[] MODEL_URLS = {
            "https://huggingface.co/sakasegawa/Irodori-TTS-v5-Small-MF-GGUF/resolve/"
                    + "6b7f6db8ff613a2c176af66abca74abef3164246/Irodori-TTS-1.3B-MF-v5-Q8_0.gguf",
            "https://huggingface.co/sakasegawa/Irodori-TTS-v5-Small-PDD-4step-GGUF/resolve/"
                    + "555e378bc9b97d75ea17888bfc2c03dcd256d479/Irodori-TTS-1.3B-PDD-4step-v5-Q8_0.gguf",
            "https://huggingface.co/sakasegawa/Irodori-TTS-v5-Small-PDD-2step-GGUF/resolve/"
                    + "e74afc94f947742e59ffbbcd85f5ce6c851b72a5/Irodori-TTS-1.3B-PDD-2step-v5-Q8_0.gguf",
            "https://huggingface.co/sakasegawa/Irodori-TTS-v5-Small-GGUF/resolve/"
                    + "2ee8d8a2446038ea34ef09d55f5c0ad51251af33/Irodori-TTS-1.3B-v5-Q8_0.gguf"};
    private int modelIndex() {
        int index = prefs.getInt("model_index", 0);
        return index >= 0 && index < MODEL_FILES.length ? index : 0;
    }
    private String modelName() { return MODEL_FILES[modelIndex()]; }
    private long modelBytes() { return MODEL_SIZES[modelIndex()]; }
    private String modelSha256() { return MODEL_HASHES[modelIndex()]; }
    private boolean modelIsPdd() { return modelIndex() == 1 || modelIndex() == 2; }
    private static boolean isChibiVoice(String id) {
        return id != null && (id.startsWith("chibi:") || id.startsWith("chibi-custom:"));
    }
    private boolean selectedVoiceIsChibi() {
        return isChibiVoice(prefs.getString("voice", "none"));
    }
    private boolean canSynthesize() {
        return selectedVoiceIsChibi() || model().length() == modelBytes();
    }
    private int manageableVoiceCount() {
        int count = 0;
        for (String id : voiceIds) if (!isChibiVoice(id)) count++;
        return count;
    }

    private String modelUrlFor(int index) {
        String saved = prefs.getString("model_url_" + index, null);
        if (saved != null) return saved;
        String legacy = prefs.getString("model_url", null);
        if (legacy != null) {
            for (String known : MODEL_URLS) {
                if (known.equals(legacy)) return MODEL_URLS[index];
            }
            if (index == 0) return legacy;
        }
        return MODEL_URLS[index];
    }
    // Only voices whose provenance is documented in assets/VOICE_ASSET_LICENSE.md
    // are bundled. The upstream preset voices (声 A/B/C) are not included
    // because their generation source and redistribution terms are unconfirmed.
    private static final String[] PRESETS = {"標準", "ナレーター（合成）", "ナレーター（演技）"};
    private static final String[] VOICES = {"none", "news-narrator", "narrator-acting"};
    private static final String[] VOICE_FILES = {
            "voice-news-narrator.voice.gguf", "voice-narrator-acting-qwen.voice.gguf"};
    private static final int INK = 0xff163332;
    private static final int TEAL = 0xff00645d;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile Process worker;
    private volatile boolean closed;
    private volatile ChibiTtsRuntime chibiRuntime;
    private BufferedReader responses;
    private BufferedWriter requests;
    private int sampleRate;
    private int requestId;
    private LinearLayout content;
    private ScrollView rootScroll;
    private EditText input;
    private Spinner voice;
    private ArrayAdapter<String> voiceAdapter;
    private TextView chibiModeNote;
    private final List<String> voiceNames = new ArrayList<>();
    private final List<String> voiceIds = new ArrayList<>();
    private EditText instructions;
    private SeekBar seedBar, stepsBar, speedBar, durationBar;
    private CheckBox seedRandom, stepsDefault, speedDefault, durationDefault;
    private TextView seedValue, stepsValue, speedValue, durationValue;
    private Spinner threads, precision, language, decoder, modelChoice, mainModelChoice;
    private TextView mainModelLabel;
    private final java.util.List<Integer> mainModelIndices = new java.util.ArrayList<>();
    private ArrayAdapter<String> mainModelAdapter;
    private Switch keepTail, showDetailLog;
    private LinearLayout mainPage, settingsPage, voiceList, chibiTtsModelList;
    private TextView modelStatus;
    private TextView settingsStatus, modelShortcut;
    private ProgressBar modelProgress;
    private EditText modelUrl;
    private Button downloadModel, deleteModel;
    private EditText cloneName;
    private Button recordButton, createVoiceButton;
    private TextView recordStatus;
    private volatile boolean recording;
    private volatile boolean discardRecording;
    private Thread recordThread;
    private File recordingFile;
    private SharedPreferences prefs;
    private volatile boolean workerDirty = true;
    private boolean busy;
    private volatile boolean playbackServiceStarted;
    private volatile boolean generating;
    private volatile boolean generationCancelled;
    private volatile int generationSeq;
    private volatile int workerPid = -1;
    private volatile boolean streamingEnabled = true;
    private volatile int bufferSeconds = 5;
    private volatile boolean generationDone;
    private volatile boolean textPlaybackActive;
    private Button speak, stop, importModel, importVoice, reflectSettings, saveAudio;
    private TextView status, timing, memoryLabel;
    private AudioTrack track;
    private volatile boolean playStopped;
    private LinearLayout followAlongPanel;
    private TextView followAlongCaption, followAlongSentence, inputCaption;
    private String activeArticleSpeech;
    private volatile java.util.List<String> activeReadSegments = java.util.Collections.emptyList();
    private volatile java.util.concurrent.CopyOnWriteArrayList<Long> segmentEndSamples =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile java.util.concurrent.CopyOnWriteArrayList<Long> segmentStartSamples =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile java.util.concurrent.CopyOnWriteArrayList<Long> segmentSpeechEndSamples =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile long currentSegmentStartSamples;
    private volatile long currentSegmentGeneratedEndSamples;
    private volatile int activeReadPositionIndex;
    private volatile double activeReadPositionFraction;
    private volatile long totalPlaybackSamples;
    private final android.os.Handler readAlongHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable readAlongTicker;
    private final android.os.Handler autoNextHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable autoNextRunnable;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(INK);
        registerReceiver(stopReceiver,
                new android.content.IntentFilter(PlaybackService.ACTION_STOP),
                android.content.Context.RECEIVER_NOT_EXPORTED);
        getWindow().setNavigationBarColor(SURFACE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        prefs = getSharedPreferences("options", MODE_PRIVATE);
        if (!prefs.contains("voice")) {
            prefs.edit().putString("voice", "chibi:mio").apply();
        }
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            java.io.StringWriter trace = new java.io.StringWriter();
            error.printStackTrace(new java.io.PrintWriter(trace));
            getSharedPreferences("options", MODE_PRIVATE).edit()
                    .putString("last_crash", trace.toString()).commit();
            if (previous != null) previous.uncaughtException(thread, error);
        });

        appShell = page();
        ScrollView scroll = new ScrollView(this);
        rootScroll = scroll;
        scroll.setFillViewport(true);
        if (Build.VERSION.SDK_INT >= 35) {
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        scroll.setBackgroundColor(PAPER);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(20), dp(24), dp(24));
        content.setFocusableInTouchMode(true);
        scroll.addView(content);
        appShell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(appShell);

        newsPage = page();
        savedPage = page();
        mainPage = page();
        settingsPage = page();
        readerPage = page();
        savedPage.setVisibility(View.GONE);
        mainPage.setVisibility(View.GONE);
        settingsPage.setVisibility(View.GONE);
        readerPage.setVisibility(View.GONE);
        content.addView(newsPage);
        content.addView(savedPage);
        content.addView(mainPage);
        content.addView(settingsPage);
        content.addView(readerPage);
        loadNewsState();
        buildNewsPage();
        buildSavedPage();
        buildReaderPage();
        buildMainPage();
        buildSettingsPage();
        buildBottomNavigation();
        refreshVoices();
        content.requestFocus();
        if (selectedVoiceIsChibi()) {
            speak.setEnabled(true);
            status.setText("chibi-ttsで読み上げできます");
        } else if (model().length() == modelBytes()) {
            warmUp();
        } else {
            speak.setEnabled(false);
            status.setText("設定ページでモデルを登録してください");
        }
        updateModelStatus();
        refreshNews(false);
        String crash = prefs.getString("last_crash", null);
        if (crash != null) {
            prefs.edit().remove("last_crash").apply();
            status.setText("前回のクラッシュ:\n" + crash);
        }
    }

    private static final int PAPER = 0xfff4f6f2;
    private static final int SURFACE = 0xffffffff;
    private static final int MINT = 0xffe8f1ed;
    private static final int MUTED = 0xff6c7b76;
    private static final long NEXT_ARTICLE_DELAY_MS = 2000L;
    private final ExecutorService rssExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService imageExecutor = Executors.newFixedThreadPool(2);
    private final android.util.LruCache<String, android.graphics.Bitmap> articleImageCache =
            new android.util.LruCache<String, android.graphics.Bitmap>(8 * 1024 * 1024) {
                @Override protected int sizeOf(String key, android.graphics.Bitmap bitmap) {
                    return bitmap.getByteCount();
                }
            };
    private final java.util.List<NewsFeed> newsFeeds = new ArrayList<>();
    private final java.util.List<NewsArticle> newsArticles = new ArrayList<>();
    private LinearLayout appShell, newsPage, savedPage, readerPage, newsList, savedList, bottomNavigation;
    private TextView newsStatus, newsCount, savedCount, modelNoticeText;
    private LinearLayout modelNotice;
    private Button newsRefreshButton, readArticleLink;
    private NewsArticle currentArticle, activeReadArticle;
    private String currentPage = "news";
    private String readerReturnPage = "news";
    private String activeFilter = "all";
    private volatile boolean refreshingNews;
    private volatile boolean refreshAfterCurrent;

    private static final class NewsFeed {
        String url;
        String title;
        NewsFeed(String url, String title) { this.url = url; this.title = title; }
    }

    private static final class NewsArticle {
        String id;
        String feedUrl;
        String title;
        String summary;
        String imageUrl;
        String link;
        String published;
        String source;
        boolean read;
        boolean saved;
    }

    private static final class ChibiCustomVoice {
        final String modelFile;
        final String voiceName;
        ChibiCustomVoice(String modelFile, String voiceName) {
            this.modelFile = modelFile;
            this.voiceName = voiceName;
        }
    }

    private final java.util.Map<String, ChibiCustomVoice> chibiCustomVoices =
            new java.util.HashMap<>();

    private void loadNewsState() {
        newsFeeds.clear();
        newsArticles.clear();
        try {
            if (prefs.contains("news_feeds_json")) {
                org.json.JSONArray array = new org.json.JSONArray(prefs.getString("news_feeds_json", "[]"));
                for (int i = 0; i < array.length(); i++) {
                    JSONObject object = array.getJSONObject(i);
                    String url = object.optString("url", "");
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        newsFeeds.add(new NewsFeed(url, object.optString("title", "ニュース")));
                    }
                }
            } else {
                // Sources are user-added because RSS redistribution terms vary by publisher.
                persistFeeds();
            }
            org.json.JSONArray cached = new org.json.JSONArray(prefs.getString("news_articles_json", "[]"));
            for (int i = 0; i < cached.length(); i++) {
                JSONObject object = cached.getJSONObject(i);
                NewsArticle article = new NewsArticle();
                article.id = object.optString("id", "");
                article.feedUrl = object.optString("feedUrl", "");
                article.title = object.optString("title", "");
                article.summary = object.optString("summary", "");
                article.imageUrl = object.optString("imageUrl", "");
                article.link = object.optString("link", "");
                article.published = object.optString("published", "");
                article.source = object.optString("source", "ニュース");
                article.read = object.optBoolean("read", false);
                article.saved = object.optBoolean("saved", false);
                if (!article.id.isEmpty() && !article.title.isEmpty()) newsArticles.add(article);
            }
        } catch (Exception ignored) {}
    }

    private void buildNewsPage() {
        newsPage.setPadding(0, dp(18), 0, dp(20));
        LinearLayout hero = page();
        hero.setPadding(dp(22), dp(22), dp(22), dp(20));
        GradientDrawable heroBackground = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xff173b35, 0xff286658});
        heroBackground.setCornerRadius(dp(26));
        hero.setBackground(heroBackground);
        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = label("IRODORI  /  AUDIO NEWS", 12);
        brand.setTextColor(0xffcde4d8);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brandRow.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView live = label("●  DAILY", 11);
        live.setTextColor(Color.WHITE);
        live.setPadding(dp(10), dp(6), dp(10), dp(6));
        live.setBackground(surface(0x3300ffff));
        brandRow.addView(live);
        hero.addView(brandRow);
        TextView headline = label("ニュースを、\n耳から。", 30);
        headline.setTextColor(Color.WHITE);
        headline.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        headline.setLineSpacing(dp(1), 1.0f);
        LinearLayout.LayoutParams headlineParams = new LinearLayout.LayoutParams(-1, -2);
        headlineParams.topMargin = dp(22);
        hero.addView(headline, headlineParams);
        TextView promise = label("気になる話題を選んで、あなたのペースで。\n音声は端末内で生成。移動中もそのまま聴けます。", 14);
        promise.setTextColor(0xffe0eee7);
        promise.setLineSpacing(dp(3), 1.0f);
        LinearLayout.LayoutParams promiseParams = new LinearLayout.LayoutParams(-1, -2);
        promiseParams.topMargin = dp(9);
        hero.addView(promise, promiseParams);
        LinearLayout heroActions = new LinearLayout(this);
        heroActions.setOrientation(LinearLayout.HORIZONTAL);
        heroActions.setGravity(Gravity.CENTER_VERTICAL);
        Button addFeed = button("＋  ソースを追加", 0xffe6f2eb, INK);
        addFeed.setMinHeight(dp(44));
        addFeed.setOnClickListener(view -> showFeedManager());
        heroActions.addView(addFeed, new LinearLayout.LayoutParams(-2, -2));
        TextView privacy = label("  ●  プライベート再生", 12);
        privacy.setTextColor(0xffd4e8dc);
        heroActions.addView(privacy, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, -2);
        actionParams.topMargin = dp(18);
        hero.addView(heroActions, actionParams);
        addTo(newsPage, hero, 0);

        modelNotice = page();
        modelNotice.setOrientation(LinearLayout.HORIZONTAL);
        modelNotice.setGravity(Gravity.CENTER_VERTICAL);
        modelNotice.setPadding(dp(14), dp(12), dp(10), dp(12));
        modelNotice.setBackground(surface(0xfffff0d9));
        LinearLayout noticeTextColumn = page();
        modelNoticeText = label("最初に音声モデル（約1.6 GB）を設定すると、ニュースを聴けます。", 13);
        modelNoticeText.setTextColor(INK);
        noticeTextColumn.addView(modelNoticeText);
        modelNotice.addView(noticeTextColumn, new LinearLayout.LayoutParams(0, -2, 1));
        TextView setup = label("設定へ  ›", 13);
        setup.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        setup.setTextColor(TEAL);
        setup.setGravity(Gravity.CENTER);
        setup.setPadding(dp(8), dp(9), dp(5), dp(9));
        setup.setOnClickListener(view -> showSettings(true));
        modelNotice.addView(setup);
        addTo(newsPage, modelNotice, 12);
        updateNewsModelNotice();

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleGroup = page();
        TextView sectionTitle = label("今日のニュース", 22);
        sectionTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        titleGroup.addView(sectionTitle);
        newsCount = label("新着を読み込み中", 13);
        newsCount.setTextColor(MUTED);
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(-1, -2);
        countParams.topMargin = dp(3);
        titleGroup.addView(newsCount, countParams);
        heading.addView(titleGroup, new LinearLayout.LayoutParams(0, -2, 1));
        newsRefreshButton = button("更新  ↻", 0xffe4eee8, TEAL);
        newsRefreshButton.setMinHeight(dp(42));
        newsRefreshButton.setOnClickListener(view -> refreshNews(true));
        heading.addView(newsRefreshButton);
        addTo(newsPage, heading, 24);

        LinearLayout filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setGravity(Gravity.CENTER_VERTICAL);
        addFilter(filters, "おすすめ", "all");
        addFilter(filters, "未読", "unread");
        addFilter(filters, "保存", "saved");
        addTo(newsPage, filters, 14);
        newsStatus = label("ニュースソースに接続しています…", 13);
        newsStatus.setTextColor(MUTED);
        addTo(newsPage, newsStatus, 11);
        newsList = page();
        addTo(newsPage, newsList, 12);

        LinearLayout footer = page();
        footer.setPadding(dp(15), dp(13), dp(15), dp(13));
        footer.setBackground(surface(MINT));
        TextView footerText = label("記事情報は登録したRSSの配信内容に基づきます。\n配信元の利用条件に従い、記事全文は元サイトでご覧ください。", 12);
        footerText.setTextColor(MUTED);
        footer.addView(footerText);
        addTo(newsPage, footer, 18);
        renderNews();
    }

    private void addFilter(LinearLayout row, String text, String key) {
        TextView chip = label(text, 13);
        chip.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(15), dp(9), dp(15), dp(9));
        chip.setBackground(surface(activeFilter.equals(key) ? TEAL : SURFACE));
        chip.setTextColor(activeFilter.equals(key) ? Color.WHITE : MUTED);
        chip.setOnClickListener(view -> {
            activeFilter = key;
            buildNewsPageFilters();
            renderNews();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.rightMargin = dp(8);
        row.addView(chip, params);
    }

    private void buildNewsPageFilters() {
        if (newsPage == null) return;
        // Filter chips are the first horizontal row after the news heading.
        int index = newsPage.indexOfChild(newsStatus) - 1;
        if (index < 0 || index >= newsPage.getChildCount()) return;
        View old = newsPage.getChildAt(index);
        LinearLayout replacement = new LinearLayout(this);
        replacement.setOrientation(LinearLayout.HORIZONTAL);
        replacement.setGravity(Gravity.CENTER_VERTICAL);
        addFilter(replacement, "おすすめ", "all");
        addFilter(replacement, "未読", "unread");
        addFilter(replacement, "保存", "saved");
        newsPage.removeViewAt(index);
        newsPage.addView(replacement, index);
    }

    private void buildSavedPage() {
        savedPage.setPadding(0, dp(22), 0, dp(20));
        TextView eyebrow = label("YOUR LIBRARY", 12);
        eyebrow.setTextColor(TEAL);
        eyebrow.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addTo(savedPage, eyebrow, 0);
        TextView title = label("あとで聴く", 28);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addTo(savedPage, title, 7);
        savedCount = label("保存した記事がここに並びます", 14);
        savedCount.setTextColor(MUTED);
        addTo(savedPage, savedCount, 4);
        savedList = page();
        addTo(savedPage, savedList, 20);
        renderSaved();
    }

    private void buildReaderPage() {
        readerPage.setPadding(0, dp(18), 0, dp(24));
        Button back = button("←  ニュースへ戻る", 0xffe4eee8, INK);
        back.setOnClickListener(view -> showPage("saved".equals(readerReturnPage) ? savedPage : newsPage));
        addTo(readerPage, back, 0);
    }

    private void buildBottomNavigation() {
        bottomNavigation = new LinearLayout(this);
        bottomNavigation.setOrientation(LinearLayout.HORIZONTAL);
        bottomNavigation.setGravity(Gravity.CENTER_VERTICAL);
        bottomNavigation.setBackgroundColor(SURFACE);
        bottomNavigation.setElevation(dp(8));
        String[] labels = {"ニュース", "保存", "テキスト", "設定"};
        String[] keys = {"news", "saved", "text", "settings"};
        String[] glyphs = {"◉", "☆", "▶", "⚙"};
        for (int i = 0; i < labels.length; i++) {
            final String key = keys[i];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(2), dp(7), dp(2), dp(5));
            TextView icon = label(glyphs[i], 18);
            icon.setGravity(Gravity.CENTER);
            TextView caption = label(labels[i], 11);
            caption.setGravity(Gravity.CENTER);
            item.addView(icon);
            item.addView(caption);
            item.setOnClickListener(view -> {
                if ("settings".equals(key)) showSettings(true);
                else if ("text".equals(key)) showPage(mainPage);
                else if ("saved".equals(key)) showPage(savedPage);
                else showPage(newsPage);
            });
            bottomNavigation.addView(item, new LinearLayout.LayoutParams(0, dp(58), 1));
        }
        bottomNavigation.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 29) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.navigationBars());
                view.setPadding(0, 0, 0, bars.bottom);
            }
            return insets;
        });
        appShell.addView(bottomNavigation, new LinearLayout.LayoutParams(-1, -2));
        updateNavigationStyle();
    }

    private void updateNavigationStyle() {
        if (bottomNavigation == null) return;
        String[] keys = {"news", "saved", "text", "settings"};
        for (int i = 0; i < bottomNavigation.getChildCount(); i++) {
            LinearLayout item = (LinearLayout) bottomNavigation.getChildAt(i);
            int color = keys[i].equals(currentPage) ? TEAL : MUTED;
            for (int j = 0; j < item.getChildCount(); j++) {
                ((TextView) item.getChildAt(j)).setTextColor(color);
            }
        }
    }

    private void showPage(View selected) {
        if (newsPage == null) return;
        newsPage.setVisibility(selected == newsPage ? View.VISIBLE : View.GONE);
        savedPage.setVisibility(selected == savedPage ? View.VISIBLE : View.GONE);
        mainPage.setVisibility(selected == mainPage ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(selected == settingsPage ? View.VISIBLE : View.GONE);
        readerPage.setVisibility(selected == readerPage ? View.VISIBLE : View.GONE);
        if (selected == newsPage) currentPage = "news";
        else if (selected == savedPage) currentPage = "saved";
        else if (selected == mainPage) currentPage = "text";
        else if (selected == settingsPage) currentPage = "settings";
        else currentPage = "reader";
        updateNavigationStyle();
        if (selected == mainPage) applyTextCardVisibility();
        if (selected == settingsPage) {
            refreshVoices();
            updateModelStatus();
        } else if (selected == savedPage) renderSaved();
        else if (selected == newsPage) renderNews();
        if (rootScroll != null) rootScroll.post(() -> rootScroll.scrollTo(0, 0));
    }

    private void renderNews() {
        if (newsList == null) return;
        newsList.removeAllViews();
        java.util.List<NewsArticle> visible = new ArrayList<>();
        for (NewsArticle article : newsArticles) {
            if ("unread".equals(activeFilter) && article.read) continue;
            if ("saved".equals(activeFilter) && !article.saved) continue;
            visible.add(article);
        }
        if (newsCount != null) {
            int unread = 0;
            for (NewsArticle article : newsArticles) if (!article.read) unread++;
            newsCount.setText(newsArticles.size() + " 件  ·  未読 " + unread + " 件");
        }
        if (visible.isEmpty()) {
            LinearLayout empty = page();
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(28), dp(20), dp(28));
            empty.setBackground(surface(SURFACE));
            TextView icon = label("◌", 34);
            icon.setGravity(Gravity.CENTER);
            icon.setTextColor(TEAL);
            empty.addView(icon);
            String title = newsFeeds.isEmpty() ? "RSSソースを追加しましょう"
                    : ("saved".equals(activeFilter) ? "保存した記事はまだありません"
                    : ("unread".equals(activeFilter) ? "未読の記事はありません" : "ニュースを準備しています"));
            TextView message = label(title, 17);
            message.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            message.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
            titleParams.topMargin = dp(8);
            empty.addView(message, titleParams);
            TextView detail = label(newsFeeds.isEmpty()
                    ? "お気に入りのニュースサイトのRSSを登録できます。"
                    : "更新ボタンを押すと、配信中の記事を読み込みます。", 13);
            detail.setGravity(Gravity.CENTER);
            detail.setTextColor(MUTED);
            LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
            detailParams.topMargin = dp(5);
            empty.addView(detail, detailParams);
            Button add = button(newsFeeds.isEmpty() ? "RSSソースを追加" : "ニュースを更新", TEAL, Color.WHITE);
            add.setOnClickListener(view -> {
                if (newsFeeds.isEmpty()) showFeedManager(); else refreshNews(true);
            });
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-2, -2);
            buttonParams.topMargin = dp(14);
            empty.addView(add, buttonParams);
            addTo(newsList, empty, 0);
            return;
        }
        for (int i = 0; i < visible.size(); i++) {
            addTo(newsList, articleCard(visible.get(i), i < 8), 11);
        }
    }

    private View articleCard(NewsArticle article, boolean includeImage) {
        LinearLayout card = page();
        card.setPadding(dp(17), dp(16), dp(17), dp(14));
        card.setBackground(surface(SURFACE));
        card.setElevation(dp(1));
        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView source = label(article.source == null ? "ニュース" : article.source, 12);
        source.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        source.setTextColor(TEAL);
        meta.addView(source, new LinearLayout.LayoutParams(0, -2, 1));
        String date = displayDate(article.published);
        TextView time = label(date.isEmpty() ? "新着" : date, 12);
        time.setTextColor(MUTED);
        meta.addView(time);
        card.addView(meta);
        if (includeImage) addArticleImage(card, article, 10, 164);
        TextView title = label(article.title, 18);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setMaxLines(3);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setOnClickListener(view -> openReader(article));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = dp(10);
        card.addView(title, titleParams);
        if (article.summary != null && !article.summary.trim().isEmpty()) {
            TextView summary = label(article.summary, 14);
            summary.setTextColor(0xff53645f);
            summary.setMaxLines(3);
            summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(-1, -2);
            summaryParams.topMargin = dp(7);
            card.addView(summary, summaryParams);
        }
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        Button listen = button("▶  聴く", TEAL, Color.WHITE);
        listen.setMinHeight(dp(42));
        listen.setOnClickListener(view -> readArticle(article));
        actions.addView(listen);
        TextView save = label(article.saved ? "★  保存済み" : "☆  保存", 13);
        save.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        save.setTextColor(article.saved ? TEAL : MUTED);
        save.setGravity(Gravity.CENTER);
        save.setPadding(dp(12), dp(10), dp(10), dp(10));
        save.setOnClickListener(view -> toggleSaved(article));
        actions.addView(save);
        TextView open = label("記事を開く ↗", 12);
        open.setGravity(Gravity.CENTER);
        open.setTextColor(MUTED);
        open.setPadding(dp(8), dp(10), dp(2), dp(10));
        open.setOnClickListener(view -> openArticle(article));
        actions.addView(open, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, -2);
        actionParams.topMargin = dp(8);
        card.addView(actions, actionParams);
        return card;
    }

    private void addArticleImage(LinearLayout parent, NewsArticle article, int top, int height) {
        if (article == null || android.text.TextUtils.isEmpty(article.imageUrl)) return;
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setContentDescription("記事画像");
        image.setBackground(surface(0xffe6ede9));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(height));
        params.topMargin = dp(top);
        parent.addView(image, params);
        loadArticleImage(image, article.imageUrl);
    }

    private void loadArticleImage(ImageView image, String address) {
        image.setTag(address);
        android.graphics.Bitmap cached = articleImageCache.get(address);
        if (cached != null) {
            image.setImageBitmap(cached);
            return;
        }
        imageExecutor.execute(() -> {
            android.graphics.Bitmap bitmap = downloadArticleImage(address);
            if (bitmap == null || closed) return;
            articleImageCache.put(address, bitmap);
            runOnUiThread(() -> {
                if (!closed && address.equals(image.getTag())) image.setImageBitmap(bitmap);
            });
        });
    }

    private android.graphics.Bitmap downloadArticleImage(String address) {
        try {
            byte[] bytes = fetchArticleImageBytes(address, 0);
            if (bytes == null || bytes.length == 0) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (bounds.outWidth / sample > 1400 || bounds.outHeight / sample > 1000) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        } catch (Exception ignored) {
            return null;
        }
    }

    private byte[] fetchArticleImageBytes(String address, int redirects) throws Exception {
        java.net.URL url = new java.net.URL(address);
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()
                || url.getUserInfo() != null || redirects > 3) return null;
        javax.net.ssl.HttpsURLConnection connection =
                (javax.net.ssl.HttpsURLConnection) url.openConnection();
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(16000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "IrodoriNews/0.2 (Android RSS reader)");
        connection.setRequestProperty("Accept", "image/*");
        try {
            int code = connection.getResponseCode();
            if (code >= 300 && code < 400) {
                String location = connection.getHeaderField("Location");
                if (android.text.TextUtils.isEmpty(location) || redirects >= 3) return null;
                java.net.URL next = new java.net.URL(url, location);
                if (!"https".equalsIgnoreCase(next.getProtocol()) || next.getUserInfo() != null) return null;
                return fetchArticleImageBytes(next.toString(), redirects + 1);
            }
            if (code < 200 || code >= 300 || connection.getContentLengthLong() > 6L * 1024 * 1024) {
                return null;
            }
            try (InputStream input = new BufferedInputStream(connection.getInputStream());
                    ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > 6 * 1024 * 1024) return null;
                    output.write(buffer, 0, count);
                }
                return output.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private void renderSaved() {
        if (savedList == null) return;
        savedList.removeAllViews();
        java.util.List<NewsArticle> saved = new ArrayList<>();
        for (NewsArticle article : newsArticles) if (article.saved) saved.add(article);
        if (savedCount != null) savedCount.setText(saved.size() + " 件をいつでも聴けます");
        if (saved.isEmpty()) {
            TextView empty = label("記事カードの☆保存をタップすると、\nここにストックされます。", 15);
            empty.setTextColor(MUTED);
            empty.setPadding(dp(18), dp(20), dp(18), dp(20));
            empty.setBackground(surface(SURFACE));
            addTo(savedList, empty, 0);
            return;
        }
        for (int i = 0; i < saved.size(); i++) {
            addTo(savedList, articleCard(saved.get(i), i < 8), 0);
        }
    }

    private void openReader(NewsArticle article) {
        currentArticle = article;
        readerReturnPage = "saved".equals(currentPage) ? "saved" : "news";
        readerPage.removeAllViews();
        buildReaderPage();
        TextView source = label(article.source + (displayDate(article.published).isEmpty()
                ? "" : "  ·  " + displayDate(article.published)), 13);
        source.setTextColor(TEAL);
        source.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addTo(readerPage, source, 22);
        TextView title = label(article.title, 28);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLineSpacing(dp(3), 1.0f);
        addTo(readerPage, title, 8);
        addArticleImage(readerPage, article, 12, 220);
        if (article.summary != null && !article.summary.trim().isEmpty()) {
            TextView body = label(article.summary, 18);
            body.setTextColor(0xff394944);
            body.setLineSpacing(dp(7), 1.16f);
            body.setPadding(dp(17), dp(17), dp(17), dp(17));
            body.setBackground(surface(SURFACE));
            addTo(readerPage, body, 20);
        }
        TextView notice = label("RSS/Atomが配信する本文・画像を表示して読み上げます。フィードに全文がない記事は配信元ページをご確認ください。", 13);
        notice.setTextColor(MUTED);
        addTo(readerPage, notice, 15);
        Button listen = button("▶  この記事を聴く", TEAL, Color.WHITE);
        listen.setOnClickListener(view -> readArticle(article));
        addTo(readerPage, listen, 20);
        Button sourceButton = button("配信元の記事を開く ↗", 0xffe4eee8, INK);
        sourceButton.setOnClickListener(view -> openArticle(article));
        addTo(readerPage, sourceButton, 8);
        Button save = button(article.saved ? "★  保存を解除" : "☆  あとで聴く", 0xffe4eee8, INK);
        save.setOnClickListener(view -> {
            toggleSaved(article);
            save.setText(article.saved ? "★  保存を解除" : "☆  あとで聴く");
        });
        addTo(readerPage, save, 8);
        showPage(readerPage);
    }

    private void prepareFollowAlong(NewsArticle article) {
        StringBuilder source = new StringBuilder(article.title == null ? "" : article.title.trim());
        if (article.summary != null && !article.summary.trim().isEmpty()) {
            if (source.length() > 0) source.append("。\n");
            source.append(article.summary.trim());
        }
        java.util.List<String> segments = new ArrayList<>();
        for (String raw : source.toString().split("(?<=[。！？!?])|\\n+")) {
            String remaining = raw.trim();
            while (remaining.length() > 80) {
                int cut = remaining.lastIndexOf('、', 80);
                if (cut < 30) cut = 79;
                String part = remaining.substring(0, cut + 1).trim();
                if (!part.isEmpty()) segments.add(part);
                remaining = remaining.substring(cut + 1).trim();
            }
            if (!remaining.isEmpty()) segments.add(remaining);
        }
        if (segments.isEmpty()) segments.add(article.title == null ? "" : article.title.trim());
        activeReadSegments = segments;
        activeReadArticle = article;
        activeReadPositionIndex = 0;
        activeReadPositionFraction = 0.0;
        StringBuilder speechText = new StringBuilder();
        for (String segment : segments) {
            if (speechText.length() > 0) speechText.append('\n');
            speechText.append(segment);
        }
        activeArticleSpeech = speechText.toString();
        if (followAlongPanel != null) followAlongPanel.setVisibility(View.VISIBLE);
        updateReadPosition(0, 0.0);
    }

    private void updateReadPosition(int index, double fraction) {
        if (activeReadSegments.isEmpty()) return;
        index = Math.max(0, Math.min(index, activeReadSegments.size() - 1));
        fraction = Math.max(0.0, Math.min(1.0, fraction));
        activeReadPositionIndex = index;
        activeReadPositionFraction = fraction;
        if (followAlongCaption != null) followAlongCaption.setText(
                "読み上げ位置  ·  " + (index + 1) + "文目 / 全" + activeReadSegments.size() + "文");
        if (followAlongSentence != null) {
            String sentence = activeReadSegments.get(index);
            int[] range = readHighlightRange(sentence, fraction);
            android.text.SpannableStringBuilder highlighted =
                    new android.text.SpannableStringBuilder(sentence);
            if (range[1] > range[0]) {
                highlighted.setSpan(new android.text.style.BackgroundColorSpan(0xffbfe7d6),
                        range[0], range[1], android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                highlighted.setSpan(new android.text.style.ForegroundColorSpan(0xff064d43),
                        range[0], range[1], android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                highlighted.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),
                        range[0], range[1], android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            followAlongSentence.setText(highlighted);
        }
    }

    private int[] readHighlightRange(String sentence, double fraction) {
        if (sentence == null || sentence.isEmpty()) return new int[] {0, 0};
        java.text.BreakIterator iterator = java.text.BreakIterator.getWordInstance(Locale.JAPAN);
        iterator.setText(sentence);
        java.util.List<int[]> words = new ArrayList<>();
        for (int start = iterator.first(), end = iterator.next();
                end != java.text.BreakIterator.DONE; start = end, end = iterator.next()) {
            boolean hasWordCharacter = false;
            for (int offset = start; offset < end;) {
                int codePoint = sentence.codePointAt(offset);
                if (Character.isLetterOrDigit(codePoint)) {
                    hasWordCharacter = true;
                    break;
                }
                offset += Character.charCount(codePoint);
            }
            if (hasWordCharacter) words.add(new int[] {start, end});
        }
        if (words.isEmpty()) return new int[] {0, 0};
        int current = Math.min(words.size() - 1, (int) Math.floor(fraction * words.size()));
        return words.get(current);
    }

    private double readProgressWithinSentence(int index, long playbackPosition) {
        java.util.List<Long> starts = segmentStartSamples;
        java.util.List<Long> speechEnds = segmentSpeechEndSamples;
        long start = index < starts.size() ? starts.get(index) : currentSegmentStartSamples;
        long end = index < speechEnds.size()
                ? speechEnds.get(index) : currentSegmentGeneratedEndSamples;
        if (end <= start) return 0.0;
        return Math.max(0.0, Math.min(1.0,
                (playbackPosition - start) / (double) (end - start)));
    }

    private void startReadAlongTicker() {
        stopReadAlongTicker();
        if (activeReadSegments.isEmpty() || followAlongPanel == null) return;
        readAlongTicker = new Runnable() {
            @Override public void run() {
                if (closed || playStopped || activeReadSegments.isEmpty()) return;
                AudioTrack playing = track;
                if (playing != null) {
                    long position = playing.getPlaybackHeadPosition() & 0xffffffffL;
                    java.util.List<Long> ends = segmentEndSamples;
                    int index = 0;
                    while (index < ends.size() && position >= ends.get(index)) index++;
                    if (index >= ends.size() && !generationDone && index < activeReadSegments.size()) {
                        index = ends.size();
                    }
                    if (totalPlaybackSamples > 0 && position >= totalPlaybackSamples) {
                        index = activeReadSegments.size() - 1;
                    }
                    index = Math.max(0, Math.min(index, activeReadSegments.size() - 1));
                    double fraction = totalPlaybackSamples > 0 && position >= totalPlaybackSamples
                            ? 1.0 : readProgressWithinSentence(index, position);
                    updateReadPosition(index, fraction);
                    if (generating || (totalPlaybackSamples <= 0 || position < totalPlaybackSamples)) {
                        readAlongHandler.postDelayed(this, 220);
                    }
                }
            }
        };
        readAlongHandler.post(readAlongTicker);
    }

    private void stopReadAlongTicker() {
        if (readAlongTicker != null) readAlongHandler.removeCallbacks(readAlongTicker);
        readAlongTicker = null;
    }

    private void readArticle(NewsArticle article) {
        if (!selectedVoiceIsChibi() && model().length() != modelBytes()) {
            Toast.makeText(this, "まず音声モデルを設定してください", Toast.LENGTH_LONG).show();
            showSettings(true);
            return;
        }
        if (busy || speak == null || !speak.isEnabled()) {
            Toast.makeText(this, "音声エンジンを準備しています。少し待ってからお試しください", Toast.LENGTH_LONG).show();
            return;
        }
        cancelScheduledNextArticle();
        if (stop != null) stop.setText("停止");
        article.read = true;
        persistNews();
        prepareFollowAlong(article);
        input.setText(activeArticleSpeech);
        textPlaybackActive = true;
        applyTextCardVisibility();
        showPage(mainPage);
        synthesize();
    }

    private void toggleSaved(NewsArticle article) {
        article.saved = !article.saved;
        persistNews();
        renderNews();
        renderSaved();
    }

    private void openArticle(NewsArticle article) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(article.link)));
        } catch (Exception error) {
            Toast.makeText(this, "記事を開けませんでした", Toast.LENGTH_SHORT).show();
        }
    }

    private void showFeedManager() {
        LinearLayout layout = page();
        layout.setPadding(dp(18), dp(8), dp(18), dp(8));
        TextView intro = label("読みたいニュースサイトのRSSを登録。記事一覧は端末に保存されます。", 14);
        intro.setTextColor(MUTED);
        addTo(layout, intro, 0);
        LinearLayout sourceList = page();
        addTo(layout, sourceList, 12);
        for (NewsFeed feed : new ArrayList<>(newsFeeds)) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout details = page();
            TextView name = label(feed.title, 15);
            name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            details.addView(name);
            TextView url = label(feed.url, 11);
            url.setTextColor(MUTED);
            url.setMaxLines(2);
            url.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams urlParams = new LinearLayout.LayoutParams(-1, -2);
            urlParams.topMargin = dp(3);
            details.addView(url, urlParams);
            row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            TextView remove = label("削除", 13);
            remove.setTextColor(0xffa5413b);
            remove.setGravity(Gravity.CENTER);
            remove.setPadding(dp(10), dp(10), dp(4), dp(10));
            remove.setOnClickListener(view -> {
                removeFeedAndArticles(feed);
                AlertDialog dialog = (AlertDialog) view.getTag();
                if (dialog != null) dialog.dismiss();
                showFeedManager();
            });
            row.addView(remove);
            addTo(sourceList, row, 0);
            View divider = new View(this);
            divider.setBackgroundColor(0xffe5eae6);
            LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, dp(1));
            dividerParams.topMargin = dp(8);
            dividerParams.bottomMargin = dp(8);
            sourceList.addView(divider, dividerParams);
        }
        if (newsFeeds.isEmpty()) addTo(layout, label("登録中のソースはありません", 14), 8);
        TextView rightsNote = label("配信元ごとにRSSの利用条件が異なります。登録前にご確認ください。", 12);
        rightsNote.setTextColor(MUTED);
        addTo(layout, rightsNote, 12);
        Button custom = button("RSSのURLを入力", TEAL, Color.WHITE);
        custom.setOnClickListener(view -> {
            AlertDialog active = (AlertDialog) view.getTag();
            if (active != null) active.dismiss();
            addFeedDialog();
        });
        addTo(layout, custom, 7);
        ScrollView managerScroll = new ScrollView(this);
        managerScroll.setFillViewport(true);
        managerScroll.addView(layout);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("ニュースソース")
                .setView(managerScroll)
                .setPositiveButton("閉じる", null)
                .create();
        tagDialogViews(layout, dialog);
        dialog.show();
    }

    private void removeFeedAndArticles(NewsFeed feed) {
        if (feed == null) return;
        String removedUrl = feed.url;
        newsFeeds.remove(feed);
        boolean removedActiveArticle = activeReadArticle != null
                && removedUrl.equals(activeReadArticle.feedUrl);
        java.util.Iterator<NewsArticle> iterator = newsArticles.iterator();
        while (iterator.hasNext()) {
            NewsArticle article = iterator.next();
            if (removedUrl.equals(article.feedUrl)) {
                if (!android.text.TextUtils.isEmpty(article.imageUrl)) {
                    articleImageCache.remove(article.imageUrl);
                }
                iterator.remove();
            }
        }
        if (currentArticle != null && removedUrl.equals(currentArticle.feedUrl)) {
            currentArticle = null;
            if (readerPage != null && readerPage.getVisibility() == View.VISIBLE) showPage(newsPage);
        }
        if (removedActiveArticle) {
            cancelScheduledNextArticle();
            if (generating) {
                generationCancelled = true;
                stopWorker();
                ChibiTtsRuntime runtime = chibiRuntime;
                chibiRuntime = null;
                if (runtime != null) runtime.close();
                releasePlayer();
                stopPlaybackService();
            } else {
                finishPlayback("RSSソースと記事を削除しました");
            }
            activeReadArticle = null;
            activeReadSegments = java.util.Collections.emptyList();
            activeArticleSpeech = null;
            if (followAlongPanel != null) followAlongPanel.setVisibility(View.GONE);
            textPlaybackActive = false;
            applyTextCardVisibility();
        }
        persistFeeds();
        persistNews();
        renderNews();
        renderSaved();
    }

    private void addFeedDialog() {
        EditText url = new EditText(this);
        url.setSingleLine(false);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        url.setMinLines(3);
        url.setMaxLines(6);
        url.setGravity(Gravity.TOP | Gravity.START);
        url.setHint("https://example.com/feed.xml\nhttps://another.example/rss.xml");
        url.setPadding(dp(14), dp(10), dp(14), dp(10));
        url.setBackground(surface(SURFACE));
        LinearLayout container = page();
        container.setPadding(dp(20), dp(4), dp(20), dp(4));
        addTo(container, label("RSS 2.0 または Atom のHTTPS URL（1行に1件、複数可）", 14), 0);
        addTo(container, url, 8);
        new AlertDialog.Builder(this).setTitle("RSSをまとめて追加")
                .setView(container)
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("追加", (dialog, which) -> {
                    addNewsFeeds(url.getText().toString());
                }).show();
    }

    private void addNewsFeeds(String rawAddresses) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (NewsFeed feed : newsFeeds) seen.add(feed.url.toLowerCase(Locale.ROOT));
        int added = 0;
        int duplicates = 0;
        int invalid = 0;
        for (String line : rawAddresses.split("[\\r\\n,;]+")) {
            String address = line.trim();
            if (address.isEmpty()) continue;
            if (!address.toLowerCase(Locale.ROOT).startsWith("https://")) {
                invalid++;
                continue;
            }
            if (!seen.add(address.toLowerCase(Locale.ROOT))) {
                duplicates++;
                continue;
            }
            newsFeeds.add(new NewsFeed(address, "新しいニュース"));
            added++;
        }
        if (added > 0) {
            persistFeeds();
            renderNews();
            refreshNews(false);
        }
        StringBuilder message = new StringBuilder();
        if (added > 0) message.append("RSSを").append(added).append("件追加");
        if (duplicates > 0) {
            if (message.length() > 0) message.append("、");
            message.append("重複").append(duplicates).append("件をスキップ");
        }
        if (invalid > 0) {
            if (message.length() > 0) message.append("、");
            message.append("HTTPS以外").append(invalid).append("件をスキップ");
        }
        if (message.length() == 0) message.append("RSS URLを入力してください");
        Toast.makeText(this, message.toString(), Toast.LENGTH_LONG).show();
    }

    private void persistFeeds() {
        org.json.JSONArray array = new org.json.JSONArray();
        for (NewsFeed feed : newsFeeds) {
            JSONObject object = new JSONObject();
            try { object.put("url", feed.url).put("title", feed.title); } catch (Exception ignored) {}
            array.put(object);
        }
        prefs.edit().putString("news_feeds_json", array.toString()).apply();
    }

    private void persistNews() {
        org.json.JSONArray array = new org.json.JSONArray();
        for (NewsArticle article : newsArticles) {
            JSONObject object = new JSONObject();
            try {
                object.put("id", article.id).put("feedUrl", article.feedUrl)
                        .put("title", article.title).put("summary", article.summary)
                        .put("imageUrl", article.imageUrl)
                        .put("link", article.link).put("published", article.published)
                        .put("source", article.source).put("read", article.read).put("saved", article.saved);
            } catch (Exception ignored) {}
            array.put(object);
        }
        prefs.edit().putString("news_articles_json", array.toString()).apply();
    }

    private void refreshNews(boolean announce) {
        if (refreshingNews) {
            refreshAfterCurrent = true;
            return;
        }
        if (newsFeeds.isEmpty()) {
            if (newsStatus != null) newsStatus.setText("RSSソースを追加してください");
            renderNews();
            return;
        }
        refreshingNews = true;
        if (newsRefreshButton != null) newsRefreshButton.setEnabled(false);
        if (newsStatus != null) newsStatus.setText("最新ニュースを取得中…");
        final java.util.List<NewsFeed> feeds = new ArrayList<>();
        for (NewsFeed feed : newsFeeds) feeds.add(new NewsFeed(feed.url, feed.title));
        rssExecutor.execute(() -> {
            java.util.Map<String, RssFeedReader.FeedData> fetched = new java.util.LinkedHashMap<>();
            java.util.Map<String, String> errors = new java.util.LinkedHashMap<>();
            for (NewsFeed feed : feeds) {
                if (Thread.currentThread().isInterrupted()) return;
                try {
                    fetched.put(feed.url, RssFeedReader.fetch(feed.url));
                } catch (Exception error) {
                    errors.put(feed.url, error.getMessage() == null ? "取得できません" : error.getMessage());
                }
            }
            runOnUiThread(() -> {
                if (closed) return;
                for (NewsFeed feed : newsFeeds) {
                    RssFeedReader.FeedData data = fetched.get(feed.url);
                    if (data != null && data.title != null && !data.title.trim().isEmpty()) feed.title = data.title.trim();
                }
                java.util.Map<String, NewsArticle> merged = new java.util.LinkedHashMap<>();
                for (NewsArticle article : newsArticles) merged.put(article.id, article);
                int added = 0;
                for (NewsFeed feed : newsFeeds) {
                    RssFeedReader.FeedData data = fetched.get(feed.url);
                    if (data == null) continue;
                    for (RssFeedReader.Item item : data.items) {
                        String id = articleId(feed.url, item.link);
                        NewsArticle article = merged.get(id);
                        if (article == null) {
                            article = new NewsArticle();
                            article.id = id;
                            article.feedUrl = feed.url;
                            article.read = false;
                            article.saved = false;
                            merged.put(id, article);
                            added++;
                        }
                        article.title = item.title;
                        article.summary = item.summary;
                        article.imageUrl = item.imageUrl;
                        article.link = item.link;
                        article.published = item.published;
                        article.source = feed.title;
                    }
                }
                newsArticles.clear();
                newsArticles.addAll(merged.values());
                java.util.Collections.sort(newsArticles, (a, b) -> Long.compare(
                        publishedMillis(b.published), publishedMillis(a.published)));
                trimNewsCache();
                persistFeeds();
                persistNews();
                refreshingNews = false;
                if (newsRefreshButton != null) newsRefreshButton.setEnabled(true);
                if (newsStatus != null) {
                    if (fetched.isEmpty()) newsStatus.setText(newsArticles.isEmpty()
                            ? "RSSを取得できませんでした。URLや通信状況を確認してください。"
                            : "更新できませんでした。保存済みの記事を表示しています。");
                    else if (errors.isEmpty()) newsStatus.setText("更新しました  ·  " + fetched.size() + " ソース");
                    else newsStatus.setText("一部のソースを更新できませんでした  ·  " + fetched.size() + "/" + feeds.size() + " 件成功");
                }
                renderNews();
                renderSaved();
                if (announce && !fetched.isEmpty()) {
                    Toast.makeText(this, added > 0 ? added + " 件の新着記事" : "ニュースを更新しました", Toast.LENGTH_SHORT).show();
                }
                if (refreshAfterCurrent) {
                    refreshAfterCurrent = false;
                    refreshNews(false);
                }
            });
        });
    }

    private String articleId(String feedUrl, String link) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((feedUrl + "\n" + link).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 8; i++) out.append(String.format(Locale.ROOT, "%02x", hash[i]));
            return out.toString();
        } catch (Exception error) { return Integer.toHexString((feedUrl + link).hashCode()); }
    }

    private long publishedMillis(String value) {
        if (value == null || value.trim().isEmpty()) return 0;
        String[] patterns = {"EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z",
                "EEE, dd MMM yyyy HH:mm:ss zzz", "dd MMM yyyy HH:mm:ss Z",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mmXXX", "yyyy-MM-dd HH:mm:ss Z", "yyyy-MM-dd"};
        String normalized = value.trim()
                .replaceAll("(\\.\\d{3})\\d+", "$1")
                .replaceAll("([+-]\\d{2})(\\d{2})$", "$1:$2");
        for (String pattern : patterns) {
            try {
                java.text.SimpleDateFormat format = new java.text.SimpleDateFormat(pattern, Locale.ENGLISH);
                format.setLenient(true);
                if (pattern.contains("'Z'")) {
                    format.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                }
                return format.parse(normalized).getTime();
            } catch (Exception ignored) {}
        }
        return 0;
    }

    private String displayDate(String value) {
        long time = publishedMillis(value);
        if (time <= 0) return "";
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("M/d HH:mm", Locale.JAPAN);
        return format.format(new java.util.Date(time));
    }

    private void trimNewsCache() {
        if (newsArticles.size() <= 160) return;
        java.util.List<NewsArticle> keep = new ArrayList<>();
        for (NewsArticle article : newsArticles) if (article.saved) keep.add(article);
        for (NewsArticle article : newsArticles) {
            if (keep.size() >= 160) break;
            if (!article.saved) keep.add(article);
        }
        newsArticles.clear();
        newsArticles.addAll(keep);
    }


    private void tagDialogViews(View view, AlertDialog dialog) {
        view.setTag(dialog);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) tagDialogViews(group.getChildAt(i), dialog);
        }
    }

    private void updateNewsModelNotice() {
        if (modelNotice == null) return;
        boolean chibi = selectedVoiceIsChibi();
        boolean ready = model() != null && model().length() == modelBytes();
        modelNotice.setVisibility(ready || chibi ? View.GONE : View.VISIBLE);
        if (modelNoticeText != null && !ready && !chibi) {
            modelNoticeText.setText("最初に音声モデル（約1.6 GB）を設定すると、ニュースを聴けます。");
        }
    }

    private LinearLayout page() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void addTo(LinearLayout page, View view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        page.addView(view, params);
    }

    private void setWorkerDirty() {
        workerDirty = true;
        runOnUiThread(() -> {
            if (reflectSettings != null) reflectSettings.setVisibility(View.VISIBLE);
        });
    }

    @Override public void onBackPressed() {
        if (settingsPage != null && settingsPage.getVisibility() == View.VISIBLE) {
            showSettings(false);
        } else if (readerPage != null && readerPage.getVisibility() == View.VISIBLE) {
            showPage("saved".equals(readerReturnPage) ? savedPage : newsPage);
        } else if (mainPage != null && mainPage.getVisibility() == View.VISIBLE) {
            showPage(newsPage);
        } else if (savedPage != null && savedPage.getVisibility() == View.VISIBLE) {
            showPage(newsPage);
        } else {
            super.onBackPressed();
        }
    }

    private void showSettings(boolean show) {
        if (!show && recording) { discardRecording = true; recording = false; }
        showPage(show ? settingsPage : newsPage);
    }

    private void applyTextCardVisibility() {
        boolean show = !textPlaybackActive
                || prefs.getBoolean("show_full_text_during_playback", false);
        if (inputCaption != null) inputCaption.setVisibility(show ? View.VISIBLE : View.GONE);
        if (input != null) input.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void buildMainPage() {
        modelShortcut = label("", 15);
        modelShortcut.setPadding(dp(14), dp(12), dp(14), dp(12));
        modelShortcut.setBackground(surface(0xfff6e3c5));
        modelShortcut.setOnClickListener(view -> showSettings(true));
        addTo(mainPage, modelShortcut, 0);
        TextView title = label("テキストを声にする", 28);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addTo(mainPage, title, 14);
        inputCaption = label("読み上げる文章", 15);
        addTo(mainPage, inputCaption, 22);
        input = new EditText(this);
        input.setTextColor(INK);
        input.setHint("読み上げたい文章を入力");
        input.setText("こんにちは。いろどりニュースです。RSSの記事や、ここに入力した文章を読み上げます。");
        input.setTextSize(18);
        input.setGravity(Gravity.TOP);
        input.setMinLines(3);
        input.setMaxLines(30);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        input.setBackground(surface(Color.WHITE));
        addTo(mainPage, input, 6);

        followAlongPanel = page();
        followAlongPanel.setPadding(dp(16), dp(14), dp(16), dp(15));
        followAlongPanel.setBackground(surface(SURFACE));
        followAlongCaption = label("読み上げ位置", 18);
        followAlongCaption.setTextColor(TEAL);
        followAlongCaption.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        followAlongPanel.addView(followAlongCaption);
        followAlongSentence = label("", 18);
        followAlongSentence.setTextColor(INK);
        followAlongSentence.setLineSpacing(dp(4), 1.12f);
        LinearLayout.LayoutParams sentenceParams = new LinearLayout.LayoutParams(-1, -2);
        sentenceParams.topMargin = dp(8);
        followAlongPanel.addView(followAlongSentence, sentenceParams);
        readArticleLink = button("読み上げ中の記事を開く ↗", 0xffe4eee8, INK);
        readArticleLink.setOnClickListener(view -> {
            NewsArticle article = activeReadArticle;
            if (article != null) openArticle(article);
        });
        addTo(followAlongPanel, readArticleLink, 8);
        followAlongPanel.setVisibility(View.GONE);
        addTo(mainPage, followAlongPanel, 12);

        addTo(mainPage, label("声質・エンジン", 15), 16);
        voice = new Spinner(this);
        voice.setContentDescription("声質");
        voiceAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, voiceNames);
        voice.setAdapter(voiceAdapter);
        voice.setMinimumHeight(dp(48));
        voice.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    View view, int position, long id) {
                if (position < voiceIds.size()) {
                    String selected = voiceIds.get(position);
                    String previous = prefs.getString("voice", "none");
                    prefs.edit().putString("voice", selected).apply();
                    if (!selected.equals(previous)) onVoiceSelected(selected);
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        addTo(mainPage, voice, 2);
        chibiModeNote = label("chibi-ttsは内蔵音声と追加モデルが使えます。速さ以外のIrodori設定（話し方・デコーダー等）は適用されません。", 12);
        chibiModeNote.setTextColor(MUTED);
        chibiModeNote.setVisibility(View.GONE);
        addTo(mainPage, chibiModeNote, 4);

        mainModelLabel = label("モデル", 15);
        addTo(mainPage, mainModelLabel, 16);
        mainModelChoice = new Spinner(this);
        mainModelChoice.setContentDescription("モデル");
        mainModelAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, new java.util.ArrayList<>());
        mainModelChoice.setAdapter(mainModelAdapter);
        mainModelChoice.setMinimumHeight(dp(48));
        mainModelChoice.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    View view, int position, long id) {
                if (position < mainModelIndices.size()
                        && mainModelIndices.get(position) != modelIndex()) {
                    selectModel(mainModelIndices.get(position));
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        addTo(mainPage, mainModelChoice, 2);

        reflectSettings = button("設定変更を反映（エンジン再起動）", 0xfff6e3c5, INK);
        reflectSettings.setVisibility(View.GONE);
        reflectSettings.setOnClickListener(view -> {
            showSettings(false);
            warmUp();
        });
        addTo(mainPage, reflectSettings, 12);
        speak = button("読み上げる", TEAL, Color.WHITE);
        speak.setOnClickListener(view -> synthesize());
        addTo(mainPage, speak, 16);
        stop = button("停止", 0xffdcece6, INK);
        stop.setEnabled(false);
        stop.setOnClickListener(view -> {
            if (autoNextRunnable != null) {
                cancelScheduledNextArticle();
                stopPlaybackService();
                stop.setText("停止");
                stop.setEnabled(false);
                status.setText("次の記事の自動読み上げを停止しました");
                return;
            }
            if (generating) {
                // Keep speak/model disabled until the generation thread
                // has cleaned up in reportError; re-enabling here races
                // with the next generation.
                generationCancelled = true;
                stopWorker();
                ChibiTtsRuntime runtime = chibiRuntime;
                chibiRuntime = null;
                if (runtime != null) runtime.close();
                releasePlayer();
                saveAudio.setEnabled(false);
                status.setText("停止しました");
            } else {
                finishPlayback("停止しました");
            }
        });
        addTo(mainPage, stop, 4);

        status = label("", 15);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        addTo(mainPage, status, 16);
        timing = label("生成時間  —\n音声の長さ  —", 17);
        timing.setPadding(dp(14), dp(12), dp(14), dp(12));
        timing.setBackground(surface(0xffe4f0eb));
        addTo(mainPage, timing, 8);
        memoryLabel = label("", 14);
        memoryLabel.setVisibility(View.GONE);
        addTo(mainPage, memoryLabel, 4);
        saveAudio = button("生成した音声を保存", 0xffdcece6, INK);
        saveAudio.setEnabled(false);
        saveAudio.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/wav")
                    .putExtra(Intent.EXTRA_TITLE, "irodori-"
                            + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.JAPAN)
                                    .format(new java.util.Date()) + ".wav");
            startActivityForResult(intent, 3);
        });
        addTo(mainPage, saveAudio, 8);

        Button settings = button("設定（声の登録・モデル・詳細）", 0xffdcece6, INK);
        settings.setOnClickListener(view -> showSettings(true));
        addTo(mainPage, settings, 12);

        addTo(mainPage, label("話し方の指示（instructions）", 15), 16);
        instructions = new EditText(this);
        instructions.setTextColor(INK);
        instructions.setHint("例: 落ち着いて明瞭に、自然な速さで読む");
        String savedInstructions = prefs.getString("instructions", null);
        if (savedInstructions == null) {
            savedInstructions = DEFAULT_NEWS_INSTRUCTIONS;
            prefs.edit().putString("instructions", savedInstructions).apply();
        }
        instructions.setText(savedInstructions);
        instructions.setTextSize(16);
        instructions.setPadding(dp(14), dp(10), dp(14), dp(10));
        instructions.setBackground(surface(Color.WHITE));
        instructions.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                prefs.edit().putString("instructions", s.toString()).apply();
            }
        });
        addTo(mainPage, instructions, 6);

        seedBar = slider(mainPage, "シード（seed）", 0, 100, 1,
                prefs.getInt("seed_value", 1), value -> Integer.toString(value));
        seedValue = sliderValue;
        seedRandom = defaultCheck(mainPage, "毎回ランダム", "seed_random", false, seedBar, -1);
        stepsBar = slider(mainPage, "ステップ数（steps）", 1, 32, 1,
                prefs.getInt("steps_value", 8), value -> Integer.toString(value));
        stepsValue = sliderValue;
        stepsDefault = defaultCheck(mainPage, "既定値を使う", "steps_default", true, stepsBar, 8);
        speedBar = slider(mainPage, "速さ（speed）", 50, 200, 5,
                prefs.getInt("speed_value", 100),
                value -> String.format(Locale.JAPAN, "%.2f", value / 100.0));
        speedValue = sliderValue;
        speedDefault = defaultCheck(mainPage, "既定値を使う", "speed_default", true, speedBar, 100);
        durationBar = slider(mainPage, "長さの倍率（duration_scale）", 50, 200, 5,
                prefs.getInt("duration_value", 100),
                value -> String.format(Locale.JAPAN, "%.2f", value / 100.0));
        durationValue = sliderValue;
        durationDefault = defaultCheck(mainPage, "既定値を使う", "duration_default", true, durationBar, 100);

    }

    private TextView sliderValue;

    private SeekBar slider(LinearLayout page, String title, int min, int max, int step,
            int initial, java.util.function.IntFunction<String> format) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(title, 15);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView valueLabel = label("", 15);
        sliderValue = valueLabel;
        row.addView(valueLabel);
        addTo(page, row, 14);
        SeekBar bar = new SeekBar(this);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(Math.max(min, Math.min(max, initial)));
        valueLabel.setText(format.apply(bar.getProgress()));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int snapped = min + Math.round((progress - min) / (float) step) * step;
                if (snapped != progress) seekBar.setProgress(snapped);
                valueLabel.setText(format.apply(snapped));
                saveSlider(title, snapped);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        addTo(page, bar, 2);
        return bar;
    }

    private void saveSlider(String title, int value) {
        String key = title.startsWith("シード") ? "seed_value"
                : title.startsWith("ステップ") ? "steps_value"
                : title.startsWith("速さ") ? "speed_value" : "duration_value";
        prefs.edit().putInt(key, value).apply();
    }

    private CheckBox defaultCheck(LinearLayout page, String text, String key, boolean fallback,
            SeekBar bar, int defaultValue) {
        CheckBox check = new CheckBox(this);
        check.setText(text);
        check.setTextSize(14);
        check.setTextColor(INK);
        check.setChecked(prefs.getBoolean(key, fallback));
        applySliderLock(bar, defaultValue, check.isChecked());
        check.setOnCheckedChangeListener((view, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            applySliderLock(bar, defaultValue, checked);
        });
        addTo(page, check, 0);
        return check;
    }

    private void applySliderLock(SeekBar bar, int defaultValue, boolean locked) {
        if (locked && defaultValue >= 0) bar.setProgress(defaultValue);
        bar.setEnabled(!locked);
        bar.setAlpha(locked ? 0.4f : 1.0f);
    }

    private void buildSettingsPage() {
        Button back = button("← 戻る", 0xffdcece6, INK);
        back.setOnClickListener(view -> showSettings(false));
        addTo(settingsPage, back, 0);
        TextView title = label("設定", 24);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addTo(settingsPage, title, 14);

        addTo(settingsPage, label("読み上げ画面", 17), 18);
        Switch showFullText = new Switch(this);
        showFullText.setText("テキスト読み上げ中に全文を表示");
        showFullText.setTextColor(INK);
        showFullText.setChecked(prefs.getBoolean("show_full_text_during_playback", false));
        showFullText.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean("show_full_text_during_playback", checked).apply();
            if (mainPage != null && mainPage.getVisibility() == View.VISIBLE) applyTextCardVisibility();
        });
        addTo(settingsPage, showFullText, 4);
        TextView fullTextNote = label("ONで手入力文・RSS記事の全文を表示します。OFFでは全文を隠し、下部の現在文・読み上げ位置・記事リンクは表示します。", 13);
        fullTextNote.setTextColor(MUTED);
        addTo(settingsPage, fullTextNote, 3);

        addTo(settingsPage, label("声ファイルの登録", 17), 18);
        voiceList = page();
        addTo(settingsPage, voiceList, 6);
        importVoice = button("声ファイル（.voice.gguf）を登録", TEAL, Color.WHITE);
        importVoice.setOnClickListener(view -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("*/*");
            picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(picker, 2);
        });
        addTo(settingsPage, importVoice, 8);
        addTo(settingsPage, label("chibi-tts追加音声モデル", 17), 20);
        TextView chibiModelNote = label("別途 add-voice で学習し、chibi-runtimeでGGUFに変換したモデルを登録します。"
                + "録音WAVやIrodoriの .voice.gguf ではなく、chibi-tts用の .gguf を選んでください。", 13);
        chibiModelNote.setTextColor(MUTED);
        addTo(settingsPage, chibiModelNote, 5);
        chibiTtsModelList = page();
        addTo(settingsPage, chibiTtsModelList, 6);
        Button importChibiModel = button("chibi音声GGUFを取り込む", TEAL, Color.WHITE);
        importChibiModel.setOnClickListener(view -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("*/*");
            picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(picker, 4);
        });
        addTo(settingsPage, importChibiModel, 8);
        Button restoreVoices = button("非表示にした標準・プリセットの声を戻す", 0xffdcece6, INK);
        restoreVoices.setOnClickListener(view -> {
            prefs.edit().remove("hidden_voices").apply();
            setWorkerDirty();
            refreshVoices();
            settingsStatus.setText("標準・プリセットの声を戻しました");
        });
        addTo(settingsPage, restoreVoices, 4);

        addTo(settingsPage, label("文章を読み上げて声クローンを作る", 17), 22);
        addTo(settingsPage, label("本人の同意なく他人の声をクローンしたり、"
                + "なりすましに使ったりしないでください。", 14), 4);
        TextView script = label("次の文章を、静かな場所でスマホから15〜20cm離れて、"
                + "普段の声量で読み上げてください。\n\n"
                + "今日は朝からよく晴れて、気持ちのよい一日になりました。"
                + "駅前の通りでは、人々が行き交い、店先には色とりどりの花が並んでいます。"
                + "昼過ぎに友人と会い、近くの喫茶店でコーヒーを飲みながら、"
                + "仕事のことや週末の予定についてゆっくり話しました。"
                + "帰り道、夕日の光が川面に反射して、とても美しく見えました。"
                + "家に着いたら、温かいお茶を入れて、今日の出来事を手帳に書き留めます。"
                + "明日も穏やかな日になりますように。おやすみなさい。", 15);
        script.setPadding(dp(14), dp(12), dp(14), dp(12));
        script.setBackground(surface(Color.WHITE));
        addTo(settingsPage, script, 6);
        recordStatus = label("未録音", 15);
        addTo(settingsPage, recordStatus, 8);
        recordButton = button("録音を開始", TEAL, Color.WHITE);
        recordButton.setOnClickListener(view -> toggleRecording());
        addTo(settingsPage, recordButton, 4);
        addTo(settingsPage, label("声の名前", 15), 12);
        cloneName = new EditText(this);
        cloneName.setTextColor(INK);
        cloneName.setHint("例: わたしの声");
        cloneName.setTextSize(16);
        cloneName.setSingleLine(true);
        cloneName.setPadding(dp(14), dp(10), dp(14), dp(10));
        cloneName.setBackground(surface(Color.WHITE));
        addTo(settingsPage, cloneName, 6);
        createVoiceButton = button("録音から声ファイルを作成して登録", TEAL, Color.WHITE);
        createVoiceButton.setEnabled(false);
        createVoiceButton.setOnClickListener(view -> createVoiceFromRecording());
        addTo(settingsPage, createVoiceButton, 8);

        settingsStatus = label("", 15);
        settingsStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        addTo(settingsPage, settingsStatus, 14);
        addTo(settingsPage, label("モデル", 17), 22);
        modelChoice = new Spinner(this);
        modelChoice.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, MODEL_NAMES));
        modelChoice.setMinimumHeight(dp(48));
        modelChoice.setSelection(modelIndex());
        modelChoice.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    View view, int position, long id) {
                if (position != modelIndex()) selectModel(position);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        addTo(settingsPage, modelChoice, 6);
        modelStatus = label("", 15);
        addTo(settingsPage, modelStatus, 6);
        modelProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        modelProgress.setMax(100);
        modelProgress.setVisibility(View.GONE);
        addTo(settingsPage, modelProgress, 8);
        addTo(settingsPage, label("モデルURL（GitHub Releases等）", 15), 14);
        modelUrl = new EditText(this);
        modelUrl.setTextColor(INK);
        modelUrl.setText(modelUrlFor(modelIndex()));
        modelUrl.setTextSize(13);
        modelUrl.setPadding(dp(14), dp(10), dp(14), dp(10));
        modelUrl.setBackground(surface(Color.WHITE));
        addTo(settingsPage, modelUrl, 6);
        downloadModel = button("URLからモデルをダウンロード", TEAL, Color.WHITE);
        downloadModel.setOnClickListener(view -> downloadModelFromUrl());
        addTo(settingsPage, downloadModel, 6);
        importModel = button("モデルファイルを選択", 0xffdcece6, INK);
        importModel.setOnClickListener(view -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            picker.addCategory(Intent.CATEGORY_OPENABLE);
            picker.setType("*/*");
            startActivityForResult(picker, 1);
        });
        addTo(settingsPage, importModel, 6);
        deleteModel = button("取り込み済みモデルを削除", 0xfff3e2e2, INK);
        deleteModel.setOnClickListener(view -> confirmDeleteModel());
        addTo(settingsPage, deleteModel, 6);

        addTo(settingsPage, label("言語（language）", 15), 18);
        language = optionSpinner(settingsPage, new String[] {"auto", "ja"}, "language", "auto");
        keepTail = new Switch(this);
        keepTail.setText("末尾の無音を切らない（keep_tail）");
        keepTail.setTextSize(15);
        keepTail.setTextColor(INK);
        keepTail.setChecked(prefs.getBoolean("keep_tail", false));
        keepTail.setOnCheckedChangeListener((view, checked) ->
                prefs.edit().putBoolean("keep_tail", checked).apply());
        addTo(settingsPage, keepTail, 12);
        addTo(settingsPage, label("スレッド数（threads、変更時は再起動）", 15), 12);
        threads = optionSpinner(settingsPage,
                new String[] {"1", "2", "3", "4", "6", "8"}, "threads", "4");
        addTo(settingsPage, label("計算精度（precision、変更時は再起動）", 15), 12);
        precision = optionSpinner(settingsPage,
                new String[] {"int8", "bf16", "f32"}, "precision", "int8");
        addTo(settingsPage, label("デコーダー（PDDモデルで選択）", 15), 12);
        decoder = new Spinner(this);
        String[] decoderNames = {"標準", "蒸留 w768（速い・音質ほぼ同じ）", "蒸留 w384（最速・音質やや低下）"};
        String[] decoderKeys = {"original", "w768-48k", "w384-48k"};
        decoder.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, decoderNames));
        decoder.setMinimumHeight(dp(48));
        String decoderPref = prefs.getString("decoder", "original");
        if ("w768".equals(decoderPref)) decoderPref = "w768-48k";
        if ("w384".equals(decoderPref)) decoderPref = "w384-48k";
        if (!Arrays.asList(decoderKeys).contains(decoderPref)) decoderPref = "original";
        prefs.edit().putString("decoder", decoderPref).apply();
        int decoderIndex = Arrays.asList(decoderKeys).indexOf(decoderPref);
        decoder.setSelection(decoderIndex >= 0 ? decoderIndex : 0);
        decoder.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    View view, int position, long id) {
                prefs.edit().putString("decoder", decoderKeys[position]).apply();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        addTo(settingsPage, decoder, 2);
        showDetailLog = new Switch(this);
        showDetailLog.setText("生成時間の詳細を表示");
        showDetailLog.setTextSize(15);
        showDetailLog.setTextColor(INK);
        showDetailLog.setChecked(prefs.getBoolean("show_detail_log", false));
        showDetailLog.setOnCheckedChangeListener((view, checked) ->
                prefs.edit().putBoolean("show_detail_log", checked).apply());
        addTo(settingsPage, showDetailLog, 12);
        Switch backgroundPlayback = new Switch(this);
        backgroundPlayback.setText("バックグラウンドでも再生する");
        backgroundPlayback.setTextSize(15);
        backgroundPlayback.setTextColor(INK);
        backgroundPlayback.setChecked(prefs.getBoolean("background_playback", true));
        if (prefs.getBoolean("background_playback", true)
                && android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != android.content.pm.PackageManager.PERMISSION_GRANTED
                && settingsStatus != null) {
            settingsStatus.setText("通知なしで再生します（停止ボタンは出ません）");
        }
        backgroundPlayback.setOnCheckedChangeListener((view, checked) -> {
            prefs.edit().putBoolean("background_playback", checked).apply();
            if (checked) requestNotificationPermission();
        });
        addTo(settingsPage, backgroundPlayback, 12);
        Switch streaming = new Switch(this);
        streaming.setText("生成しながら再生する（ストリーミング）");
        streaming.setTextSize(15);
        streaming.setTextColor(INK);
        streaming.setChecked(prefs.getBoolean("streaming", true));
        streaming.setOnCheckedChangeListener((view, checked) ->
                prefs.edit().putBoolean("streaming", checked).apply());
        addTo(settingsPage, streaming, 12);
        TextView bufferLabel = label("", 15);
        int buffer = prefs.getInt("buffer_seconds", 5);
        bufferLabel.setText("再生開始までのバッファ: " + buffer + " 秒");
        addTo(settingsPage, bufferLabel, 12);
        SeekBar bufferBar = new SeekBar(this);
        bufferBar.setMax(30);
        bufferBar.setProgress(buffer);
        bufferBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                bufferLabel.setText("再生開始までのバッファ: " + value + " 秒");
                prefs.edit().putInt("buffer_seconds", value).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        addTo(settingsPage, bufferBar, 4);
    }

    private void toggleRecording() {
        if (recordThread != null && recordThread.isAlive() && !recording) return;
        if (recording) {
            recording = false;
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 3);
            recordStatus.setText("マイクの許可が必要です。許可してからもう一度押してください");
            return;
        }
        recordingFile = new File(getCacheDir(), "clone-recording.wav");
        recording = true;
        recordButton.setText("録音を停止");
        createVoiceButton.setEnabled(false);
        recordThread = new Thread(this::recordLoop);
        recordThread.start();
    }

    private void recordLoop() {
        int rate = 48000;
        int minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord recorder = new AudioRecord(MediaRecorder.AudioSource.MIC, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(minBuffer, rate));
        long samples = 0;
        try (RandomAccessFile output = new RandomAccessFile(recordingFile, "rw")) {
            output.setLength(0);
            output.seek(44);
            recorder.startRecording();
            byte[] buffer = new byte[8192];
            long started = SystemClock.elapsedRealtime();
            while (recording && !closed) {
                int count = recorder.read(buffer, 0, buffer.length);
                if (count > 0) {
                    output.write(buffer, 0, count);
                    samples += count / 2;
                    double seconds = (SystemClock.elapsedRealtime() - started) / 1000.0;
                    runOnUiThread(() -> recordStatus.setText(
                            String.format(Locale.JAPAN, "録音中… %.0f 秒", seconds)));
                    if (seconds >= 115) break;
                }
            }
            recorder.stop();
            writeHeader(output, (int) (samples * 2), rate);
        } catch (Exception error) {
            runOnUiThread(() -> recordStatus.setText("録音に失敗しました。 " + error.getMessage()));
        } finally {
            recorder.release();
            recording = false;
            double seconds = samples / 48000.0;
            boolean discard = discardRecording;
            discardRecording = false;
            if (discard && recordingFile != null) recordingFile.delete();
            runOnUiThread(() -> {
                recordButton.setText("録音を開始");
                if (discard) {
                    recordStatus.setText("未録音");
                    createVoiceButton.setEnabled(false);
                } else if (seconds >= 5) {
                    recordStatus.setText(String.format(Locale.JAPAN,
                            "録音済み（%.0f 秒）。名前を入れて声ファイルを作成してください", seconds));
                    createVoiceButton.setEnabled(true);
                } else if (seconds > 0) {
                    if (recordingFile != null) recordingFile.delete();
                    recordStatus.setText("録音が短すぎます。もう少し長く読み上げてください");
                }
            });
        }
    }

    private void createVoiceFromRecording() {
        if (recordingFile == null || !recordingFile.exists()) {
            recordStatus.setText("先に録音してください");
            return;
        }
        if (model().length() != modelBytes()) {
            recordStatus.setText("先にモデルを取り込んでください");
            return;
        }
        String name = cloneName.getText().toString().trim()
                .replaceAll("[^\\p{L}\\p{N}._-]", "_");
        if (name.isEmpty()) name = "clone-voice";
        File temporary = new File(voicesDir(), ".clone-" + System.nanoTime() + ".part");
        String voiceName = name;
        createVoiceButton.setEnabled(false);
        recordStatus.setText("声ファイルを作成中…");
        executor.execute(() -> {
            try {
                Process process = new ProcessBuilder(
                        new File(getApplicationInfo().nativeLibraryDir, "libirodori.so").getPath(),
                        "voice", "--model", model().getPath(),
                        recordingFile.getPath(), temporary.getPath())
                        .redirectErrorStream(true).start();
                StringBuilder log = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    for (String line; (line = reader.readLine()) != null;) log.append(line).append('\n');
                }
                int code = process.waitFor();
                if (code != 0 || !isVoiceFile(temporary)) {
                    temporary.delete();
                    throw new IOException("エンジンが終了コード " + code + " で終わりました");
                }
                File destination = uniqueVoiceFile(voiceName + ".voice.gguf");
                if (!temporary.renameTo(destination)) {
                    temporary.delete();
                    throw new IOException("声ファイルを保存できません");
                }
                recordingFile.delete();
                setWorkerDirty();
                runOnUiThread(() -> {
                    if (closed) return;
                    refreshVoices();
                    recordStatus.setText("声ファイル「" + destination.getName()
                            + "」を登録しました。声質リストから選べます");
                    createVoiceButton.setEnabled(true);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (closed) return;
                    recordStatus.setText("声ファイルの作成に失敗しました。 " + error.getMessage());
                    createVoiceButton.setEnabled(true);
                });
            }
        });
    }

    private String modelSizeText() {
        return String.format(Locale.JAPAN, "約%.2f GB", modelBytes() / 1000000000.0);
    }

    private void setModelChoicesEnabled(boolean enabled) {
        if (modelChoice != null) modelChoice.setEnabled(enabled);
        if (mainModelChoice != null) mainModelChoice.setEnabled(enabled);
        if (voice != null) voice.setEnabled(enabled);
    }

    private void onVoiceSelected(String id) {
        boolean chibi = isChibiVoice(id);
        File customModel = chibi ? chibiTtsModelForVoice(id) : null;
        ChibiTtsRuntime runtime = chibiRuntime;
        if (runtime != null && (!chibi || !runtime.usesModelFile(customModel))) {
            chibiRuntime = null;
            runtime.close();
        }
        if (chibi) stopWorker();
        if (chibiModeNote != null) {
            chibiModeNote.setVisibility(chibi ? View.VISIBLE : View.GONE);
        }
        updateModelStatus();
    }

    private File chibiTtsModelForVoice(String id) {
        ChibiCustomVoice custom = chibiCustomVoices.get(id);
        return custom == null ? null : new File(chibiTtsModelsDir(), custom.modelFile);
    }

    private String chibiSpeakerForVoice(String id) {
        ChibiCustomVoice custom = chibiCustomVoices.get(id);
        return custom == null ? id.substring("chibi:".length()) : custom.voiceName;
    }

    private void selectModel(int position) {
        prefs.edit().putInt("model_index", position).apply();
        if (modelChoice != null && modelChoice.getSelectedItemPosition() != position) {
            modelChoice.setSelection(position);
        }
        if (modelUrl != null) modelUrl.setText(modelUrlFor(position));
        setWorkerDirty();
        updateModelStatus();
    }

    private void refreshMainModelChoice() {
        if (mainModelChoice == null) return;
        mainModelIndices.clear();
        java.util.List<String> names = new java.util.ArrayList<>();
        for (int i = 0; i < MODEL_FILES.length; i++) {
            if (new File(getFilesDir(), MODEL_FILES[i]).length() == MODEL_SIZES[i]) {
                mainModelIndices.add(i);
                names.add(MODEL_NAMES[i]);
            }
        }
        mainModelAdapter.clear();
        mainModelAdapter.addAll(names);
        mainModelAdapter.notifyDataSetChanged();
        int selected = mainModelIndices.indexOf(modelIndex());
        if (selected >= 0) mainModelChoice.setSelection(selected);
        int visibility = mainModelIndices.size() >= 2 ? View.VISIBLE : View.GONE;
        mainModelChoice.setVisibility(visibility);
        mainModelLabel.setVisibility(visibility);
    }

    private final android.os.Handler memoryHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean memoryUpdating;

    private void updateMemoryLabel() {
        if (memoryLabel == null) return;
        boolean show = prefs.getBoolean("show_detail_log", false);
        memoryLabel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        android.app.ActivityManager manager =
                (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo info =
                new android.app.ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        long appPss = android.os.Debug.getPss() / 1024;
        String workerText = "";
        Process process = worker;
        if (process != null && process.isAlive()) {
            try {
                int pid = workerPid;
                java.io.File[] entries = pid > 0 ? null
                        : new java.io.File("/proc").listFiles();
                if (entries != null) {
                    for (java.io.File entry : entries) {
                        if (!entry.getName().matches("[0-9]+")) continue;
                        try {
                            String cmdline = new String(java.nio.file.Files.readAllBytes(
                                    java.nio.file.Paths.get(entry.getPath(), "cmdline")),
                                    StandardCharsets.UTF_8);
                            if (cmdline.contains("libirodori.so")) {
                                pid = Integer.parseInt(entry.getName());
                                workerPid = pid;
                                break;
                            }
                        } catch (Exception ignored) {}
                    }
                }
                for (String line : java.nio.file.Files.readAllLines(
                        java.nio.file.Paths.get("/proc/" + pid + "/status"))) {
                    if (line.startsWith("VmRSS:")) {
                        long rssKb = Long.parseLong(line.replaceAll("[^0-9]", ""));
                        workerText = String.format(Locale.JAPAN,
                                "エンジン %d MB\n", rssKb / 1024);
                        break;
                    }
                }
            } catch (Exception ignored) {
                workerPid = -1; // rescan next time
            }
        }
        memoryLabel.setText(String.format(Locale.JAPAN,
                "メモリ アプリ %d MB / %s空き %d MB / 全体 %d MB%s",
                appPss, workerText, info.availMem / 1048576, info.totalMem / 1048576,
                info.lowMemory ? "（不足気味）" : ""));
    }

    private void startMemoryUpdates() {
        if (memoryUpdating) return;
        memoryUpdating = true;
        memoryHandler.post(new Runnable() {
            @Override public void run() {
                if (closed) { memoryUpdating = false; return; }
                updateMemoryLabel();
                memoryHandler.postDelayed(this, 1000);
            }
        });
    }

    private void updateModelStatus() {
        startMemoryUpdates();
        refreshMainModelChoice();
        boolean chibi = selectedVoiceIsChibi();
        boolean ready = model().length() == modelBytes();
        updateNewsModelNotice();
        if (modelStatus != null) {
            modelStatus.setText(ready
                    ? "取り込み済み: " + modelName()
                    : "未取り込み（" + MODEL_NAMES[modelIndex()] + "、"
                            + modelSizeText() + "）");
        }
        if (modelShortcut != null) {
            modelShortcut.setVisibility(ready || chibi ? View.GONE : View.VISIBLE);
            modelShortcut.setText("モデルが未登録です。タップして登録してください\n"
                    + MODEL_NAMES[modelIndex()] + "（" + modelSizeText() + "）");
        }
        if (chibi) {
            if (mainModelChoice != null) mainModelChoice.setVisibility(View.GONE);
            if (mainModelLabel != null) mainModelLabel.setVisibility(View.GONE);
        }
        if (chibiModeNote != null) chibiModeNote.setVisibility(chibi ? View.VISIBLE : View.GONE);
        if (speak != null) speak.setEnabled((ready || chibi) && !busy);
        if (deleteModel != null) deleteModel.setEnabled(ready && !busy);
        if (status != null && !busy) {
            status.setText(chibi ? "chibi-ttsで読み上げできます"
                    : ready ? "読み上げできます"
                    : "設定ページで" + MODEL_NAMES[modelIndex()] + "モデル（"
                            + modelSizeText() + "）を登録してください");
        }
        if (decoder != null) {
            decoder.setEnabled(modelIsPdd());
            decoder.setAlpha(modelIsPdd() ? 1.0f : 0.4f);
        }
        if (stepsBar != null && stepsDefault != null) {
            boolean pdd = modelIsPdd();
            stepsDefault.setEnabled(!pdd);
            stepsDefault.setAlpha(pdd ? 0.4f : 1.0f);
            if (pdd) {
                stepsBar.setEnabled(false);
                stepsBar.setAlpha(0.4f);
            } else {
                applySliderLock(stepsBar, 8, stepsDefault.isChecked());
            }
        }
    }

    private void showModelProgress(long done, long total) {
        runOnUiThread(() -> {
            if (closed) return;
            modelProgress.setVisibility(View.VISIBLE);
            int percent = total > 0 ? (int) (done * 100 / total) : 0;
            modelProgress.setProgress(percent);
            modelStatus.setText(String.format(Locale.JAPAN,
                    "モデルを取り込み中… %d%%（%.0f / %.0f MB）",
                    percent, done / 1000000.0, total / 1000000.0));
        });
    }

    private void confirmDeleteModel() {
        if (busy || model().length() != modelBytes()) return;
        new AlertDialog.Builder(this)
                .setTitle("モデルを削除しますか？")
                .setMessage(MODEL_NAMES[modelIndex()] + "（" + modelSizeText()
                        + "）を削除します。再度使うにはダウンロードし直しが必要です。")
                .setPositiveButton("削除", (dialog, which) -> {
                    stopWorker();
                    boolean deleted = model().delete();
                    new File(getFilesDir(), modelName() + ".part").delete();
                    if (!deleted) {
                        updateModelStatus();
                        modelStatus.setText("モデルを削除できませんでした");
                        return;
                    }
                    // Switch to a remaining imported model if there is one.
                    for (int i = 0; i < MODEL_FILES.length; i++) {
                        if (new File(getFilesDir(), MODEL_FILES[i]).length()
                                == MODEL_SIZES[i]) {
                            selectModel(i);
                            return;
                        }
                    }
                    updateModelStatus();
                })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    private void downloadModelFromUrl() {
        String url = modelUrl.getText().toString().trim();
        if (!url.startsWith("https://")) {
            settingsStatus.setText("https:// で始まるモデルURLを入力してください");
            return;
        }
        int index = modelIndex();
        prefs.edit().putString("model_url_" + index, url).apply();
        downloadModel.setEnabled(false);
        importModel.setEnabled(false);
        setModelChoicesEnabled(false);
        executor.execute(() -> {
            // Keep the .part file so a failed download can resume with a
            // Range request instead of starting over.
            File temporary = new File(getFilesDir(), MODEL_FILES[index] + ".part");
            Exception failure = null;
            for (int attempt = 0; attempt < 6 && failure == null; attempt++) {
                try {
                    downloadModelPart(url, temporary, index);
                    MessageDigest digest = MessageDigest.getInstance("SHA-256");
                    long size = 0;
                    try (InputStream source = new BufferedInputStream(new FileInputStream(temporary))) {
                        byte[] buffer = new byte[1024 * 1024];
                        for (int count; (count = source.read(buffer)) != -1;) {
                            size += count;
                            digest.update(buffer, 0, count);
                        }
                    }
                    verifyAndInstallModel(temporary, size, digest, index);
                    return;
                } catch (IOException error) {
                    if (closed) return;
                    if (error.getMessage() != null
                            && (error.getMessage().startsWith("指定の")
                                    || error.getMessage().matches("HTTP 4.."))) {
                        failure = error; // permanent: retrying cannot help
                    } else if (temporary.length() >= MODEL_SIZES[index]) {
                        failure = error; // complete but wrong content
                    } else if (attempt == 5) {
                        failure = error;
                    } else {
                        runOnUiThread(() -> {
                            if (!closed) settingsStatus.setText(
                                    "接続が切れました。続きから再開します…");
                        });
                        try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
                    }
                } catch (Exception error) {
                    failure = error;
                }
            }
            Exception error = failure;
            boolean resumable = temporary.length() > 0
                    && temporary.length() < MODEL_SIZES[index];
            runOnUiThread(() -> {
                if (closed) return;
                settingsStatus.setText("モデルのダウンロードに失敗しました。 "
                        + error.getMessage()
                        + (resumable
                                ? "（途中まで保存してあります。再度押すと続きから再開します）"
                                : ""));
                modelProgress.setVisibility(View.GONE);
                downloadModel.setEnabled(true);
                importModel.setEnabled(true);
                setModelChoicesEnabled(true);
                updateModelStatus();
            });
        });
    }

    private void downloadModelPart(String url, File temporary, int index) throws Exception {
        long existing = temporary.length();
        if (existing > MODEL_SIZES[index]) {
            temporary.delete();
            existing = 0;
        }
        if (existing == MODEL_SIZES[index]) return;
        java.net.HttpURLConnection connection =
                (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        connection.setInstanceFollowRedirects(true);
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(60000);
        if (existing > 0) connection.setRequestProperty("Range", "bytes=" + existing + "-");
        int code = connection.getResponseCode();
        if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
        boolean append = existing > 0 && code == 206;
        long size = append ? existing : 0;
        try (InputStream source = new BufferedInputStream(connection.getInputStream());
             OutputStream destination = new BufferedOutputStream(
                     new FileOutputStream(temporary, append))) {
            byte[] buffer = new byte[1024 * 1024];
            for (int count; (count = source.read(buffer)) != -1;) {
                if (closed) throw new InterruptedIOException();
                size += count;
                if (size > MODEL_SIZES[index]) throw new IOException("モデルのサイズが一致しません");
                destination.write(buffer, 0, count);
                showModelProgress(size, MODEL_SIZES[index]);
            }
        }
        if (size < MODEL_SIZES[index]) throw new IOException("ダウンロードが途中で終わりました");
    }

    private void verifyAndInstallModel(File temporary, long size, MessageDigest digest, int index)
            throws Exception {
        StringBuilder hash = new StringBuilder();
        for (byte b : digest.digest()) {
            hash.append(Character.forDigit((b & 0xff) >> 4, 16));
            hash.append(Character.forDigit(b & 0xf, 16));
        }
        if (size != MODEL_SIZES[index] || !MODEL_HASHES[index].contentEquals(hash)) {
            // A full-size but wrong .part would otherwise fail forever.
            temporary.delete();
            throw new IOException("指定の Irodori Q8_0 モデルではありません");
        }
        if (!temporary.renameTo(new File(getFilesDir(), MODEL_FILES[index])))
            throw new IOException("モデルを保存できません");
        runOnUiThread(() -> {
            if (closed) return;
            setWorkerDirty();
            modelProgress.setVisibility(View.GONE);
            downloadModel.setEnabled(true);
            importModel.setEnabled(true);
            setModelChoicesEnabled(true);
            settingsStatus.setText("モデルを登録しました");
            updateModelStatus();
            warmUp();
        });
    }

    private String displayNameFor(String id, String fallback) {
        return prefs.getString("voice_name_" + id, fallback);
    }

    private void renameVoice(String id, String current) {
        EditText field = new EditText(this);
        field.setText(current);
        field.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("表示名を変更")
                .setView(field)
                .setPositiveButton("保存", (dialog, which) -> {
                    String name = field.getText().toString().trim();
                    if (!name.isEmpty()) {
                        prefs.edit().putString("voice_name_" + id, name).apply();
                        refreshVoices();
                    }
                })
                .setNegativeButton("キャンセル", null)
                .show();
    }

    private void rebuildVoiceList() {
        if (voiceList == null) return;
        voiceList.removeAllViews();
        String selected = prefs.getString("voice", "none");
        for (int i = 0; i < voiceNames.size(); i++) {
            String id = voiceIds.get(i);
            if (isChibiVoice(id)) continue;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(8), dp(12), dp(8));
            row.setBackground(surface(Color.WHITE));
            TextView name = label(voiceNames.get(i)
                    + (id.equals(selected) ? "（使用中）" : ""), 16);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            Button use = button("使う", TEAL, Color.WHITE);
            use.setEnabled(!id.equals(selected));
            use.setOnClickListener(view -> {
                prefs.edit().putString("voice", id).apply();
                refreshVoices();
            });
            row.addView(use);
            Button rename = button("名前変更", 0xffdcece6, INK);
            String currentName = voiceNames.get(i);
            rename.setOnClickListener(view -> renameVoice(id, currentName));
            LinearLayout.LayoutParams renameParams = new LinearLayout.LayoutParams(-2, -2);
            renameParams.leftMargin = dp(6);
            row.addView(rename, renameParams);
            if (manageableVoiceCount() > 1) {
                Button delete = button("削除", 0xffdcece6, INK);
                delete.setOnClickListener(view -> view.post(() -> deleteVoice(id)));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
                params.leftMargin = dp(6);
                row.addView(delete, params);
            }
            addTo(voiceList, row, i == 0 ? 0 : 6);
        }
    }

    private void deleteVoice(String id) {
        try {
            deleteVoiceInner(id);
        } catch (Throwable error) {
            android.util.Log.e("Irodori", "deleteVoice failed", error);
            settingsStatus.setText("削除でエラー: " + error);
        }
    }

    private void deleteVoiceInner(String id) {
        if (manageableVoiceCount() <= 1) {
            settingsStatus.setText("声は最低1つ必要です");
            return;
        }
        boolean removed;
        if (id.startsWith("custom:")) {
            removed = new File(voicesDir(), id.substring("custom:".length())).delete();
        } else {
            java.util.Set<String> hidden = new java.util.HashSet<>(
                    prefs.getStringSet("hidden_voices", new java.util.HashSet<>()));
            hidden.add(id);
            prefs.edit().putStringSet("hidden_voices", hidden).apply();
            removed = true;
        }
        if (removed) {
            setWorkerDirty();
            refreshVoices();
            settingsStatus.setText("声を削除しました。次回読み上げ時に反映されます");
        } else {
            settingsStatus.setText("声を削除できませんでした");
        }
    }

    private File model() { return new File(getFilesDir(), modelName()); }

    private File voicesDir() {
        File dir = new File(getFilesDir(), "voices");
        dir.mkdirs();
        return dir;
    }

    private File chibiTtsModelsDir() {
        File dir = new File(getFilesDir(), "chibi-tts-models");
        dir.mkdirs();
        return dir;
    }

    private File uniqueChibiModelFile(String name) {
        File destination = new File(chibiTtsModelsDir(), name);
        if (!destination.exists()) return destination;
        String base = name.substring(0, name.length() - ".gguf".length());
        for (int i = 2; ; i++) {
            destination = new File(chibiTtsModelsDir(), base + "-" + i + ".gguf");
            if (!destination.exists()) return destination;
        }
    }

    private List<String> readChibiTtsVoiceNames(File file) throws IOException {
        if (!file.isFile() || file.length() < 32 || file.length() > 64L * 1024 * 1024) {
            throw new IOException("chibiモデルのサイズが不正です");
        }
        try (java.io.DataInputStream source = new java.io.DataInputStream(
                new BufferedInputStream(new FileInputStream(file)))) {
            byte[] magic = new byte[4];
            source.readFully(magic);
            if (magic[0] != 'G' || magic[1] != 'G' || magic[2] != 'U' || magic[3] != 'F') {
                throw new IOException("GGUFファイルではありません");
            }
            int version = readIntLE(source);
            long tensors = readLongLE(source);
            long metadata = readLongLE(source);
            if (version < 2 || version > 3 || tensors < 1 || tensors > 4096
                    || metadata < 1 || metadata > 1024) {
                throw new IOException("GGUFヘッダーが不正です");
            }
            String architecture = null;
            List<String> voices = null;
            for (long i = 0; i < metadata; i++) {
                String key = readStringLE(source);
                int type = readIntLE(source);
                if ("general.architecture".equals(key)) {
                    if (type != 8) throw new IOException("chibiモデルのarchitecture情報が不正です");
                    architecture = (String) readValueLE(source, type);
                } else if ("chibi-tts.voices".equals(key)) {
                    if (type != 9) throw new IOException("chibiモデルの話者情報が不正です");
                    int elementType = readIntLE(source);
                    long count = readLongLE(source);
                    if (elementType != 8 || count < 1 || count > 64) {
                        throw new IOException("chibiモデルの話者一覧が不正です");
                    }
                    voices = new ArrayList<>();
                    java.util.Set<String> unique = new java.util.HashSet<>();
                    for (long voice = 0; voice < count; voice++) {
                        String name = readStringLE(source);
                        if (name.trim().isEmpty() || name.length() > 128
                                || name.indexOf('\u0000') >= 0 || !unique.add(name)) {
                            throw new IOException("chibiモデルの話者名が不正です");
                        }
                        voices.add(name);
                    }
                } else {
                    readValueLE(source, type);
                }
            }
            if (!"chibi-tts".equals(architecture) || voices == null || voices.isEmpty()) {
                throw new IOException("chibi-tts用GGUFではありません");
            }
            return voices;
        } catch (IOException error) {
            throw error;
        } catch (Exception error) {
            throw new IOException("chibiモデルを読み取れません: " + error.getMessage(), error);
        }
    }

    private void importChibiModels(Intent data) {
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        settingsStatus.setText("chibi音声モデルを検証・取り込み中…");
        executor.execute(() -> {
            int imported = 0;
            String failure = null;
            for (Uri uri : uris) {
                File temporary = new File(chibiTtsModelsDir(), ".import-" + System.nanoTime() + ".part");
                try {
                    String name = displayName(uri);
                    if (name == null || name.trim().isEmpty()) name = "chibi-voice-" + System.currentTimeMillis() + ".gguf";
                    if (!name.toLowerCase(Locale.ROOT).endsWith(".gguf")) {
                        throw new IOException("chibi-tts用の .gguf ファイルを選んでください");
                    }
                    if (!name.endsWith(".gguf")) {
                        name = name.substring(0, name.length() - 5) + ".gguf";
                    }
                    name = name.replaceAll("[^\\p{L}\\p{N}._-]", "_");
                    try (InputStream source = getContentResolver().openInputStream(uri);
                         OutputStream output = new BufferedOutputStream(new FileOutputStream(temporary))) {
                        if (source == null) throw new IOException("ファイルを開けません");
                        byte[] buffer = new byte[65536];
                        long size = 0;
                        for (int count; (count = source.read(buffer)) != -1;) {
                            if (closed) throw new InterruptedIOException();
                            size += count;
                            if (size > 64L * 1024 * 1024) throw new IOException("GGUFが大きすぎます（上限64 MB）");
                            output.write(buffer, 0, count);
                        }
                        if (size == 0) throw new IOException("ファイルが空です");
                    }
                    readChibiTtsVoiceNames(temporary);
                    File destination = uniqueChibiModelFile(name);
                    if (!temporary.renameTo(destination)) throw new IOException("モデルを保存できません");
                    imported++;
                } catch (Exception error) {
                    failure = error.getMessage();
                } finally {
                    temporary.delete();
                }
            }
            final int importedCount = imported;
            final String importFailure = failure;
            runOnUiThread(() -> {
                if (closed) return;
                refreshVoices();
                if (importedCount > 0) {
                    settingsStatus.setText(importedCount + "件のchibi音声モデルを登録しました"
                            + (importFailure == null ? "" : "。一部失敗: " + importFailure));
                } else {
                    settingsStatus.setText("chibi音声モデルを登録できませんでした"
                            + (importFailure == null ? "" : ": " + importFailure));
                }
            });
        });
    }

    private void rebuildChibiTtsModelList() {
        if (chibiTtsModelList == null) return;
        chibiTtsModelList.removeAllViews();
        File[] files = chibiTtsModelsDir().listFiles((dir, name) -> name.endsWith(".gguf"));
        if (files == null || files.length == 0) {
            TextView empty = label("追加したchibiモデルはありません", 13);
            empty.setTextColor(MUTED);
            chibiTtsModelList.addView(empty);
            return;
        }
        Arrays.sort(files);
        for (File file : files) {
            List<String> voices;
            try {
                voices = readChibiTtsVoiceNames(file);
            } catch (IOException error) {
                continue;
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView description = label(file.getName() + "\n話者: " + String.join("、", voices), 13);
            description.setTextColor(INK);
            row.addView(description, new LinearLayout.LayoutParams(0, -2, 1));
            Button delete = button("削除", 0xffdcece6, INK);
            delete.setEnabled(!generating);
            delete.setOnClickListener(view -> deleteChibiTtsModel(file));
            row.addView(delete);
            chibiTtsModelList.addView(row);
        }
    }

    private void deleteChibiTtsModel(File file) {
        if (generating) {
            settingsStatus.setText("読み上げを停止してからモデルを削除してください");
            return;
        }
        ChibiCustomVoice selected = chibiCustomVoices.get(prefs.getString("voice", "none"));
        if (selected != null && selected.modelFile.equals(file.getName())) {
            prefs.edit().putString("voice", "chibi:yamato").apply();
        }
        ChibiTtsRuntime runtime = chibiRuntime;
        if (runtime != null && runtime.usesModelFile(file)) {
            chibiRuntime = null;
            runtime.close();
        }
        if (file.delete()) {
            refreshVoices();
            settingsStatus.setText("chibi音声モデルを削除しました");
        } else {
            settingsStatus.setText("chibi音声モデルを削除できませんでした");
        }
    }

    private void refreshVoices() {
        List<String> names = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        java.util.Set<String> hidden = prefs.getStringSet("hidden_voices",
                new java.util.HashSet<>());
        for (int i = 0; i < PRESETS.length; i++) {
            if (hidden.contains(VOICES[i])) continue;
            names.add(displayNameFor(VOICES[i], PRESETS[i]));
            ids.add(VOICES[i]);
        }
        names.add("chibi-tts · yamato（内蔵）");
        ids.add("chibi:yamato");
        names.add("chibi-tts · mio（内蔵）");
        ids.add("chibi:mio");
        chibiCustomVoices.clear();
        File[] chibiModels = chibiTtsModelsDir().listFiles((dir, name) -> name.endsWith(".gguf"));
        if (chibiModels != null) {
            Arrays.sort(chibiModels);
            for (File modelFile : chibiModels) {
                try {
                    List<String> modelVoices = readChibiTtsVoiceNames(modelFile);
                    for (int i = 0; i < modelVoices.size(); i++) {
                        String voiceName = modelVoices.get(i);
                        String id = "chibi-custom:" + modelFile.getName() + ":" + i;
                        chibiCustomVoices.put(id, new ChibiCustomVoice(modelFile.getName(), voiceName));
                        String modelLabel = modelFile.getName().substring(
                                0, modelFile.getName().length() - ".gguf".length());
                        names.add(displayNameFor(id,
                                "chibi-tts · " + voiceName + "（" + modelLabel + "）"));
                        ids.add(id);
                    }
                } catch (IOException ignored) {}
            }
        }
        File[] files = voicesDir().listFiles((dir, name) -> name.endsWith(".voice.gguf"));
        if (files != null) {
            Arrays.sort(files);
            for (File file : files) {
                String name = file.getName();
                if (hidden.contains("custom:" + name)) continue;
                names.add(displayNameFor("custom:" + name,
                        name.substring(0, name.length() - ".voice.gguf".length())));
                ids.add("custom:" + name);
            }
        }
        voiceNames.clear();
        voiceNames.addAll(names);
        voiceIds.clear();
        voiceIds.addAll(ids);
        int index = voiceIds.indexOf(prefs.getString("voice", "none"));
        if (index < 0 && !voiceIds.isEmpty()) {
            index = 0;
            prefs.edit().putString("voice", voiceIds.get(0)).apply();
        }
        voiceAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, new ArrayList<>(voiceNames));
        voice.setAdapter(voiceAdapter);
        if (!voiceIds.isEmpty()) voice.setSelection(Math.max(index, 0));
        rebuildVoiceList();
        rebuildChibiTtsModelList();
    }

    private Spinner optionSpinner(LinearLayout page, String[] values, String key, String fallback) {
        Spinner spinner = new Spinner(this);
        spinner.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, values));
        spinner.setMinimumHeight(dp(48));
        int index = Arrays.asList(values).indexOf(prefs.getString(key, fallback));
        spinner.setSelection(index >= 0 ? index : 0);
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    View view, int position, long id) {
                String value = values[position];
                if (!value.equals(prefs.getString(key, fallback))) {
                    prefs.edit().putString(key, value).apply();
                    if (key.equals("threads") || key.equals("precision")) setWorkerDirty();
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        addTo(page, spinner, 2);
        return spinner;
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) return cursor.getString(column);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private boolean isVoiceFile(File file) {
        if (file.length() < 16 || file.length() > 64L * 1024 * 1024) return false;
        try (java.io.DataInputStream source = new java.io.DataInputStream(
                new BufferedInputStream(new FileInputStream(file)))) {
            byte[] magic = new byte[4];
            source.readFully(magic);
            if (magic[0] != 'G' || magic[1] != 'G' || magic[2] != 'U' || magic[3] != 'F') return false;
            readIntLE(source);  // version
            long tensors = readLongLE(source);
            long entries = readLongLE(source);
            if (tensors < 1 || tensors > 64 || entries < 0 || entries > 256) return false;
            boolean architecture = false;
            for (long i = 0; i < entries; i++) {
                String key = readStringLE(source);
                int type = readIntLE(source);
                Object value = readValueLE(source, type);
                if (key.equals("general.architecture")) {
                    architecture = "irodori-tts-voice".equals(value);
                }
            }
            if (!architecture) return false;
            for (long i = 0; i < tensors; i++) {
                String name = readStringLE(source);
                int dims = readIntLE(source);
                if (dims < 0 || dims > 4) return false;
                long[] shape = new long[dims];
                for (int d = 0; d < dims; d++) shape[d] = readLongLE(source);
                int type = readIntLE(source);
                readLongLE(source);  // offset
                if (name.equals("latent")) {
                    return dims == 2 && shape[0] == 32 && shape[1] >= 1 && shape[1] <= 3000
                            && type == 0;
                }
            }
            return false;
        } catch (Exception error) {
            return false;
        }
    }

    private int readIntLE(java.io.DataInputStream source) throws IOException {
        return Integer.reverseBytes(source.readInt());
    }

    private long readLongLE(java.io.DataInputStream source) throws IOException {
        return Long.reverseBytes(source.readLong());
    }

    private String readStringLE(java.io.DataInputStream source) throws IOException {
        long length = readLongLE(source);
        if (length < 0 || length > 65536) throw new IOException("文字列が長すぎます");
        byte[] bytes = new byte[(int) length];
        source.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private Object readValueLE(java.io.DataInputStream source, int type) throws IOException {
        switch (type) {
            case 0: case 1: case 7: return source.readByte();
            case 2: case 3: return Short.reverseBytes(source.readShort());
            case 4: case 5: return readIntLE(source);
            case 6: return Float.intBitsToFloat(readIntLE(source));
            case 8: return readStringLE(source);
            case 9: {
                int elementType = readIntLE(source);
                long count = readLongLE(source);
                if (count < 0 || count > 65536) throw new IOException("配列が長すぎます");
                Object last = null;
                for (long i = 0; i < count; i++) last = readValueLE(source, elementType);
                return last;
            }
            case 10: case 11: return readLongLE(source);
            case 12: return Double.longBitsToDouble(readLongLE(source));
            default: throw new IOException("未知の型です");
        }
    }

    private File uniqueVoiceFile(String name) {
        File destination = new File(voicesDir(), name);
        if (!destination.exists()) return destination;
        String base = name.endsWith(".voice.gguf")
                ? name.substring(0, name.length() - ".voice.gguf".length()) : name;
        for (int i = 2; ; i++) {
            destination = new File(voicesDir(), base + "-" + i + ".voice.gguf");
            if (!destination.exists()) return destination;
        }
    }

    private void importVoices(Intent data) {
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        settingsStatus.setText("声ファイルを取り込み中…");
        executor.execute(() -> {
            int imported = 0;
            String failure = null;
            for (Uri uri : uris) {
                try {
                    String name = displayName(uri);
                    if (name == null || name.isEmpty()) name = "voice-" + System.currentTimeMillis();
                    if (!name.endsWith(".voice.gguf")) {
                        int dot = name.lastIndexOf('.');
                        if (dot > 0) name = name.substring(0, dot);
                        name = name + ".voice.gguf";
                    }
                    name = name.replaceAll("[^\\p{L}\\p{N}._-]", "_");
                    File temporary = new File(voicesDir(), ".import-" + System.nanoTime() + ".part");
                    try (InputStream source = getContentResolver().openInputStream(uri);
                         OutputStream output = new BufferedOutputStream(new FileOutputStream(temporary))) {
                        if (source == null) throw new IOException("ファイルを開けません");
                        byte[] buffer = new byte[65536];
                        long size = 0;
                        for (int count; (count = source.read(buffer)) != -1;) {
                            size += count;
                            if (size > 64L * 1024 * 1024) throw new IOException("声ファイルが大きすぎます");
                            output.write(buffer, 0, count);
                        }
                        if (size == 0) throw new IOException("声ファイルが空です");
                    }
                    if (!isVoiceFile(temporary)) {
                        temporary.delete();
                        throw new IOException("このモデルで使える声ファイルではありません");
                    }
                    File destination = uniqueVoiceFile(name);
                    if (!temporary.renameTo(destination)) {
                        temporary.delete();
                        throw new IOException("声ファイルを保存できません");
                    }
                    imported++;
                } catch (Exception error) {
                    failure = error.getMessage();
                }
            }
            int count = imported;
            String message = failure;
            runOnUiThread(() -> {
                if (closed) return;
                if (count > 0) {
                    setWorkerDirty();
                    refreshVoices();
                    settingsStatus.setText(count + "件の声ファイルを登録しました。次回読み上げ時に反映されます");
                } else {
                    settingsStatus.setText("声ファイルの登録に失敗しました。 " + message);
                }
            });
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) return;
        if (request == 2) {
            importVoices(data);
            return;
        }
        if (request == 4) {
            importChibiModels(data);
            return;
        }
        if (request == 3) {
            if (data.getData() == null) return;
            Uri destination = data.getData();
            executor.execute(() -> {
                try (InputStream source = new FileInputStream(new File(getCacheDir(), "speech.wav"));
                     OutputStream output = getContentResolver().openOutputStream(destination)) {
                    if (output == null) throw new IOException("保存先を開けません");
                    byte[] buffer = new byte[65536];
                    for (int count; (count = source.read(buffer)) != -1;) {
                        output.write(buffer, 0, count);
                    }
                    runOnUiThread(() -> status.setText("音声を保存しました"));
                } catch (Exception error) {
                    runOnUiThread(() -> status.setText("音声を保存できませんでした"));
                }
            });
            return;
        }
        if (request != 1 || data.getData() == null) return;
        int index = modelIndex();
        importModel.setEnabled(false);
        downloadModel.setEnabled(false);
        setModelChoicesEnabled(false);
        settingsStatus.setText("モデルを取り込み中…");
        showModelProgress(0, MODEL_SIZES[index]);
        executor.execute(() -> {
            File temporary = new File(getFilesDir(), MODEL_FILES[index] + ".part");
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long size = 0;
                try (InputStream source = getContentResolver().openInputStream(data.getData());
                     OutputStream destination = new BufferedOutputStream(new FileOutputStream(temporary))) {
                    if (source == null) throw new IOException("ファイルを開けません");
                    byte[] buffer = new byte[1024 * 1024];
                    for (int count; (count = source.read(buffer)) != -1;) {
                        if (closed) throw new InterruptedIOException();
                        size += count;
                        if (size > MODEL_SIZES[index]) throw new IOException("モデルのサイズが一致しません");
                        digest.update(buffer, 0, count);
                        destination.write(buffer, 0, count);
                        showModelProgress(size, MODEL_SIZES[index]);
                    }
                }
                verifyAndInstallModel(temporary, size, digest, index);
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (closed) return;
                    importModel.setEnabled(true);
                    downloadModel.setEnabled(true);
                    setModelChoicesEnabled(true);
                    modelProgress.setVisibility(View.GONE);
                    settingsStatus.setText("モデルの取り込みに失敗しました。 " + error.getMessage());
                    updateModelStatus();
                });
            } finally {
                temporary.delete();
            }
        });
    }

    private void warmUp() {
        busy = true;
        speak.setEnabled(false);
        setModelChoicesEnabled(false);
        status.setText("モデルを読み込み中…");
        executor.execute(() -> {
            try {
                connect();
                runOnUiThread(() -> {
                    if (closed) return;
                    busy = false;
                    speak.setEnabled(true);
                    setModelChoicesEnabled(true);
                    status.setText("読み上げできます");
                });
            } catch (Exception error) {
                reportError(error, generationSeq);
            }
        });
    }

    private void connect() throws Exception {
        try {
            connect(new java.util.HashSet<>());
            return;
        } catch (Exception error) {
            stopWorker();
            File[] custom = voicesDir().listFiles((dir, name) -> name.endsWith(".voice.gguf"));
            if (custom == null || custom.length == 0) throw error;
            Arrays.sort(custom);
            // A registered voice the engine cannot load must not take the other voices
            // down with it. Put back each voice the engine accepts, one at a time, so
            // only the unusable voices stay excluded.
            java.util.Set<String> included = new java.util.HashSet<>();
            for (File file : custom) {
                java.util.Set<String> trialIncluded = new java.util.HashSet<>(included);
                trialIncluded.add(file.getName());
                java.util.Set<String> excluded = new java.util.HashSet<>();
                for (File other : custom) {
                    if (!trialIncluded.contains(other.getName())) excluded.add(other.getName());
                }
                try {
                    stopWorker();
                    connect(excluded);
                    included = trialIncluded;
                } catch (Exception retryError) {
                    stopWorker();
                }
            }
            java.util.Set<String> excluded = new java.util.HashSet<>();
            for (File file : custom) {
                if (!included.contains(file.getName())) excluded.add(file.getName());
            }
            connect(excluded);
            if (!excluded.isEmpty()) {
                java.util.List<String> names = new ArrayList<>(excluded);
                java.util.Collections.sort(names);
                String joined = String.join("、", names);
                runOnUiThread(() -> {
                    if (!closed) status.setText(
                            "使えない声ファイル（" + joined + "）を除いて起動しました");
                });
            }
        }
    }

    private void stopWorker() {
        workerPid = -1;
        if (worker != null) {
            worker.destroy();
            worker = null;
        }
        workerDirty = true;
    }

    private void connect(java.util.Set<String> excludedVoices) throws Exception {
        if (worker != null && worker.isAlive() && !workerDirty) return;
        if (worker != null) {
            worker.destroy();
            worker = null;
            workerPid = -1;
        }
        List<String> args = new ArrayList<>(Arrays.asList(
                new File(getApplicationInfo().nativeLibraryDir, "libirodori.so").getPath(),
                "worker", model().getPath(),
                "--threads", prefs.getString("threads", "4"),
                "--precision", prefs.getString("precision", "int8")));
        for (int i = 0; i < VOICE_FILES.length; i++) {
            File file = new File(getFilesDir(), VOICE_FILES[i]);
            try (InputStream source = getAssets().open(VOICE_FILES[i]);
                 OutputStream destination = new FileOutputStream(file)) {
                byte[] buffer = new byte[8192];
                for (int count; (count = source.read(buffer)) != -1;) destination.write(buffer, 0, count);
            }
            args.add("--add-voice");
            args.add(VOICES[i + 1] + "=" + file.getPath());
        }
        File[] custom = voicesDir().listFiles((dir, name) -> name.endsWith(".voice.gguf"));
        if (custom != null) {
            Arrays.sort(custom);
            for (File file : custom) {
                if (excludedVoices.contains(file.getName())) continue;
                if (!isVoiceFile(file)) continue;
                args.add("--add-voice");
                args.add("custom:" + file.getName() + "=" + file.getPath());
            }
        }
        String[] command = args.toArray(new String[0]);
        Process process = new ProcessBuilder(command)
                .redirectError(new File(getCacheDir(), "worker.log")).start();
        worker = process;
        if (closed) {
            process.destroy();
            throw new InterruptedIOException();
        }
        responses = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        requests = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        JSONObject ready = response();
        if (!"ready".equals(ready.optString("type"))) throw workerError(ready);
        sampleRate = ready.getJSONObject("model").getInt("sample_rate");
        workerDirty = false;
        runOnUiThread(() -> {
            if (reflectSettings != null) reflectSettings.setVisibility(View.GONE);
        });
    }

    private final android.content.BroadcastReceiver stopReceiver =
            new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context context, Intent intent) {
                    stop.performClick();
                }
            };

    private void requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 1 && grantResults.length > 0
                && grantResults[0] != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
            String note = "通知なしで再生します（停止ボタンは出ません）";
            if (settingsStatus != null) settingsStatus.setText(note);
            if (status != null) status.setText(note);
        }
    }

    private void startPlaybackService() {
        if (!prefs.getBoolean("background_playback", true) || playbackServiceStarted) return;
        requestNotificationPermission();
        Intent intent = new Intent(this, PlaybackService.class);
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
        else startService(intent);
        playbackServiceStarted = true;
    }

    private void stopPlaybackService() {
        stopService(new Intent(this, PlaybackService.class));
        playbackServiceStarted = false;
    }

    /** Removes feed placeholders and control characters chibi cannot read. */
    private static String cleanForChibi(String text) {
        if (text == null) return "";
        return text.replaceAll("[\\uFFFC\\uFFFD\\u200B-\\u200D\\uFEFF\\p{Cc}]", " ")
                .replaceAll(" {2,}", " ").trim();
    }

    private static boolean hasReadableText(String text) {
        for (int i = 0; i < text.length();) {
            int codePoint = text.codePointAt(i);
            if (Character.isLetterOrDigit(codePoint)) return true;
            i += Character.charCount(codePoint);
        }
        return false;
    }

    private void synthesize() {
        cancelScheduledNextArticle();
        if (stop != null) stop.setText("停止");
        String text = input.getText().toString().trim();
        boolean articleRead = activeArticleSpeech != null && activeArticleSpeech.equals(text)
                && !activeReadSegments.isEmpty();
        final java.util.List<String> articleSegments = articleRead
                ? new ArrayList<>(activeReadSegments) : java.util.Collections.emptyList();
        if (!articleRead) {
            activeArticleSpeech = null;
            activeReadSegments = java.util.Collections.emptyList();
            activeReadArticle = null;
            if (followAlongPanel != null) followAlongPanel.setVisibility(View.GONE);
            stopReadAlongTicker();
        }
        if (text.isEmpty()) {
            input.setError("文章を入力してください");
            return;
        }
        textPlaybackActive = true;
        applyTextCardVisibility();
        String selected = voiceIds.get(voice.getSelectedItemPosition());
        final boolean chibiVoice = isChibiVoice(selected);
        final File chibiModelFile = chibiVoice ? chibiTtsModelForVoice(selected) : null;
        final String chibiSpeaker = chibiVoice ? chibiSpeakerForVoice(selected) : null;
        prefs.edit().putString("voice", selected).apply();
        String instructionText = instructions.getText().toString().trim();
        boolean useSeed = !seedRandom.isChecked();
        int seedValueInt = seedBar.getProgress();
        boolean useSteps = !stepsDefault.isChecked();
        int stepsValueInt = stepsBar.getProgress();
        boolean useSpeed = !speedDefault.isChecked();
        double speedValueDouble = speedBar.getProgress() / 100.0;
        boolean useDuration = !durationDefault.isChecked();
        double durationValueDouble = durationBar.getProgress() / 100.0;
        String languageText = (String) language.getSelectedItem();
        boolean keepTailValue = keepTail.isChecked();
        releasePlayer();
        totalPlaybackSamples = 0;
        final java.util.concurrent.CopyOnWriteArrayList<Long> segmentEndsForRun =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        final java.util.concurrent.CopyOnWriteArrayList<Long> segmentStartsForRun =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        final java.util.concurrent.CopyOnWriteArrayList<Long> segmentSpeechEndsForRun =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        segmentEndSamples = segmentEndsForRun;
        segmentStartSamples = segmentStartsForRun;
        segmentSpeechEndSamples = segmentSpeechEndsForRun;
        currentSegmentStartSamples = 0;
        currentSegmentGeneratedEndSamples = 0;
        playStopped = false;
        generationCancelled = false;
        generating = true;
        generationDone = false;
        final int genSeq = ++generationSeq;
        stop.setEnabled(true);
        saveAudio.setEnabled(false);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
        boolean pdd = modelIsPdd();
        String decoderKey = prefs.getString("decoder", "original");
        busy = true;
        streamingEnabled = prefs.getBoolean("streaming", true);
        bufferSeconds = streamingEnabled ? prefs.getInt("buffer_seconds", 5) : 0;
        startPlaybackService();
        speak.setEnabled(false);
        setModelChoicesEnabled(false);
        status.setText(chibiVoice ? "chibi-ttsで音声を生成中…" : "音声を生成中…");
        timing.setText("生成時間  —\n音声の長さ  —");
        executor.execute(() -> {
            try {
                if (chibiVoice) {
                    sampleRate = 24000;
                    ChibiTtsRuntime runtime = chibiRuntime;
                    if (runtime == null || !runtime.usesModelFile(chibiModelFile)) {
                        if (runtime != null) runtime.close();
                        runtime = new ChibiTtsRuntime(
                                this, appShell, chibiModelFile, chibiSpeaker);
                        chibiRuntime = runtime;
                    }
                } else {
                    connect();
                }
                // The engine refuses long text in the voice "none" because each
                // split part would draw its own voice. Split here and reuse one
                // seed so the standard voice keeps the same voice throughout.
                java.util.List<String[]> parts = new java.util.ArrayList<>();
                if (articleRead) {
                    for (int i = 0; i < articleSegments.size(); i++) {
                        parts.add(new String[] {articleSegments.get(i), i + 1 < articleSegments.size() ? "0.25" : "0"});
                    }
                } else if ("none".equals(selected) && text.length() > 80) {
                    for (String paragraph : text.split("\\n+")) {
                        for (String sentence : paragraph.split("(?<=[。！？!?])")) {
                            String part = sentence.trim();
                            // Split very long sentences at commas / by length
                            // so the engine does not refuse them.
                            while (part.length() > 80) {
                                int cut = part.lastIndexOf('、', 80);
                                if (cut < 30) cut = 79;
                                parts.add(new String[]{part.substring(0, cut + 1).trim(), "0.3"});
                                part = part.substring(cut + 1).trim();
                            }
                            if (!part.isEmpty()) parts.add(new String[]{part, "0.3"});
                        }
                        if (!parts.isEmpty()) parts.get(parts.size() - 1)[1] = "0.7";
                    }
                }
                if (parts.isEmpty()) parts.add(new String[]{text, "0"});
                int seed = useSeed ? seedValueInt
                        : (parts.size() > 1 ? new java.util.Random().nextInt(100000) : -1);
                long start = SystemClock.elapsedRealtime();
                File wav = new File(getCacheDir(), "speech.wav");
                int samples = 0;
                java.util.Map<String, double[]> stageTotals = new java.util.HashMap<>();
                try (RandomAccessFile output = new RandomAccessFile(wav, "rw")) {
                    output.setLength(0);
                    output.seek(44);
                    byte[] previousPcm = null;
                    String previousText = null;
                    for (int i = 0; i < parts.size(); i++) {
                      for (int attempt = 0; attempt < 2; attempt++) {
                        // Continue from the previous sentence so the standard
                        // voice does not change between sentences. The same
                        // seed alone does not fix the voice across texts.
                        boolean continuation = !chibiVoice && previousPcm != null && attempt == 0;
                        long segmentStart = samples;
                        currentSegmentStartSamples = segmentStart;
                        currentSegmentGeneratedEndSamples = segmentStart;
                        String id = Integer.toString(++requestId);
                        int partSamples = 0;
                        java.io.ByteArrayOutputStream partPcm =
                                new java.io.ByteArrayOutputStream();
                        boolean retryPlain = false;
                        if (chibiVoice) {
                            if (generationCancelled) throw new InterruptedIOException();
                            String chibiText = cleanForChibi(parts.get(i)[0]);
                            if (hasReadableText(chibiText)) {
                                ChibiTtsRuntime runtime = chibiRuntime;
                                if (runtime == null) {
                                    runtime = new ChibiTtsRuntime(
                                            this, appShell, chibiModelFile, chibiSpeaker);
                                    chibiRuntime = runtime;
                                }
                                try {
                                    ChibiTtsRuntime.Result audio = runtime.speak(chibiText,
                                            chibiSpeaker,
                                            useSpeed ? speedValueDouble : 1.0,
                                            () -> generationCancelled || closed);
                                    sampleRate = audio.sampleRate;
                                    output.write(audio.pcm);
                                    streamChunk(audio.pcm);
                                    partPcm.write(audio.pcm);
                                    partSamples = audio.samples;
                                } catch (IOException error) {
                                    // A segment of symbols only (e.g. an image
                                    // placeholder from the feed) has nothing for
                                    // chibi to read; skip it instead of failing
                                    // the whole article.
                                    if (error.getMessage() == null || !error.getMessage()
                                            .contains("reads Japanese sentences only")) {
                                        throw error;
                                    }
                                }
                            }
                            currentSegmentGeneratedEndSamples = segmentStart + partSamples;
                        } else {
                            JSONObject request = new JSONObject().put("type", "synthesize").put("id", id)
                                    .put("text", parts.get(i)[0]).put("voice", selected)
                                    .put("language", languageText).put("keep_tail", keepTailValue);
                            if (!instructionText.isEmpty()) request.put("instructions", instructionText);
                            if (seed >= 0) request.put("seed", seed);
                            if (useSteps && !pdd) request.put("steps", stepsValueInt);
                            if (pdd) request.put("codec_decoder", decoderKey);
                            if (useSpeed) request.put("speed", speedValueDouble);
                            if (useDuration) request.put("duration_scale", durationValueDouble);
                            if (continuation) {
                                request.put("sample_rate", sampleRate)
                                        .put("original_text", previousText);
                                int seq = 0;
                                for (int offset = 0; offset < previousPcm.length; offset += 96000) {
                                    int length = Math.min(96000, previousPcm.length - offset);
                                    JSONObject chunk = new JSONObject().put("type", "chunk")
                                            .put("id", id).put("seq", seq++)
                                            .put("pcm", Base64.encodeToString(
                                                    previousPcm, offset, length, Base64.NO_WRAP));
                                    requests.write(chunk.toString());
                                    requests.newLine();
                                }
                            }
                            requests.write(request.toString());
                            requests.newLine();
                            requests.flush();
                            while (true) {
                                if (generationCancelled) throw new InterruptedIOException();
                                JSONObject message = response();
                                if (!id.equals(message.optString("id"))) throw workerError(message);
                                String type = message.getString("type");
                                if ("chunk".equals(type)) {
                                    byte[] pcm = Base64.decode(message.getString("pcm"), Base64.DEFAULT);
                                    output.write(pcm);
                                    streamChunk(pcm);
                                    partPcm.write(pcm);
                                    partSamples += pcm.length / 2;
                                    currentSegmentGeneratedEndSamples = segmentStart + partSamples;
                                } else if ("end".equals(type)) {
                                    if (message.getInt("samples") != partSamples) {
                                        throw new IOException("音声データが不完全です");
                                    }
                                    addStages(stageTotals, message);
                                    break;
                                } else if (continuation && partSamples == 0
                                        && message.toString().contains("continue")) {
                                    // Engine without continuation support: retry plain.
                                    retryPlain = true;
                                    break;
                                } else {
                                    throw workerError(message);
                                }
                            }
                        }
                        if (retryPlain) continue;
                        // Anchor every later sentence to the first one;
                        // chaining sentence to sentence drifts over time.
                        if (!chibiVoice && previousPcm == null) {
                            previousPcm = partPcm.toByteArray();
                            previousText = parts.get(i)[0];
                        }
                        samples += partSamples;
                        segmentStartsForRun.add(segmentStart);
                        segmentSpeechEndsForRun.add((long) samples);
                        if (i + 1 < parts.size()) {
                            int silence = (int) (Double.parseDouble(parts.get(i)[1]) * sampleRate);
                            byte[] zeros = new byte[silence * 2];
                            output.write(zeros);
                            streamChunk(zeros);
                            samples += silence;
                            currentSegmentStartSamples = samples;
                            currentSegmentGeneratedEndSamples = samples;
                        }
                        segmentEndsForRun.add((long) samples);
                        break;
                      }
                    }
                    if (samples <= 0) throw new IOException("音声データが不完全です");
                    writeHeader(output, samples * 2, sampleRate);
                }
                double seconds = (SystemClock.elapsedRealtime() - start) / 1000.0;
                double duration = (double) samples / sampleRate;
                String log = formatStages(stageTotals);
                generating = false;
                generationDone = true;
                if (!streamingEnabled) streamChunkNow(new byte[0]);
                runOnUiThread(() -> showTiming(seconds, duration, log));
            } catch (Exception error) {
                reportError(error, genSeq);
            }
        });
    }

    private JSONObject response() throws Exception {
        String line = responses.readLine();
        if (line == null) throw new EOFException("音声合成エンジンが終了しました");
        return new JSONObject(line);
    }

    private IOException workerError(JSONObject message) {
        JSONObject error = message.optJSONObject("error");
        return new IOException(error == null ? "音声合成エンジンの応答を確認できません" : error.optString("message"));
    }

    private void reportError(Exception error, int seq) {
        if (seq != generationSeq) return;
        stopReadAlongTicker(); // stale thread from a cancelled run
        generating = false;
        if (generationCancelled) {
            stopPlaybackService();
            runOnUiThread(() -> {
                if (closed) return;
                busy = false;
                speak.setEnabled(canSynthesize());
                setModelChoicesEnabled(true);
                textPlaybackActive = false;
                applyTextCardVisibility();
                status.setText("停止しました");
            });
            return;
        }
        playStopped = true;
        stopPlaybackService();
        Process process = worker;
        worker = null;
        workerPid = -1;
        if (process != null) process.destroy();
        android.util.Log.e("Irodori", "Synthesis failed", error);
        runOnUiThread(() -> {
            if (closed) return;
            busy = false;
            speak.setEnabled(canSynthesize());
            setModelChoicesEnabled(true);
            textPlaybackActive = false;
            applyTextCardVisibility();
            status.setText("処理に失敗しました。 " + error.getMessage());
        });
    }

    private void addStages(java.util.Map<String, double[]> totals, JSONObject message) {
        try {
            JSONObject stages = message.getJSONObject("stages");
            java.util.Iterator<String> keys = stages.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                org.json.JSONArray values = stages.getJSONArray(key);
                double[] total = totals.computeIfAbsent(key, k -> new double[2]);
                total[0] += values.getDouble(0);
                total[1] += values.getDouble(1);
            }
        } catch (Exception ignored) {}
    }

    private String formatStages(java.util.Map<String, double[]> totals) {
        String[][] names = {{"text", "テキスト"}, {"duration", "長さ予測"},
                {"prepare", "準備"}, {"history", "前の音声"}, {"sampling", "サンプリング"},
                {"codec", "デコード"}};
        StringBuilder out = new StringBuilder();
        for (String[] name : names) {
            double[] values = totals.get(name[0]);
            if (values == null) continue;
            out.append(String.format(Locale.JAPAN, "%s %.2f秒 (%.1f GMAC)\n",
                    name[1], values[0], values[1] / 1e9));
        }
        return out.toString().trim();
    }


    private void writeFully(AudioTrack track, byte[] data) {
        // AudioTrack.write may accept only part of a large chunk; dropping
        // the rest makes playback skip ahead like fast-forward.
        int offset = 0;
        while (offset < data.length && !playStopped) {
            int written = track.write(data, offset, data.length - offset);
            if (written <= 0) {
                try { Thread.sleep(20); } catch (InterruptedException e) { return; }
                continue;
            }
            offset += written;
        }
    }

    private void streamChunk(byte[] pcm) {
        if (!streamingEnabled) return; // play the finished file instead
        streamChunkNow(pcm);
    }

    private void streamChunkNow(byte[] pcm) {
        if (playStopped) return;
        if (track == null) {
            int minBuffer = AudioTrack.getMinBufferSize(sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(minBuffer, sampleRate))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            track.setPlaybackRate(sampleRate);
            AudioTrack playing = track;
            final int writerSeq = generationSeq;
            Thread writer = new Thread(() -> {
                // Follow speech.wav as generation appends to it, so playback
                // never backpressures the engine (which inflated its
                // reported decode time) and PCM does not pile up in memory.
                try (RandomAccessFile source = new RandomAccessFile(
                        new File(getCacheDir(), "speech.wav"), "r")) {
                    long writtenFrames = 0;
                    java.util.List<byte[]> buffered = new java.util.ArrayList<>();
                    long bufferedFrames = 0;
                    boolean started = false;
                    long position = 44;
                    while (!playStopped && writerSeq == generationSeq) {
                        long available = source.length() - position;
                        if (available < 2) {
                            if (generationDone) break;
                            Thread.sleep(50);
                            continue;
                        }
                        int want = (int) Math.min(available & ~1L, sampleRate * 2L);
                        byte[] data = new byte[want];
                        source.seek(position);
                        source.readFully(data);
                        position += want;
                        if (!started) {
                            buffered.add(data);
                            bufferedFrames += data.length / 2;
                            if (bufferedFrames < sampleRate * (long) bufferSeconds
                                    && !generationDone) continue;
                            started = true;
                            for (byte[] part : buffered) {
                                if (playing.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                                    playing.play();
                                }
                                writeFully(playing, part);
                                writtenFrames += part.length / 2;
                            }
                            buffered.clear();
                            continue;
                        }
                        writeFully(playing, data);
                        writtenFrames += data.length / 2;
                    }
                    if (!playStopped && writerSeq == generationSeq && !started) {
                        for (byte[] part : buffered) {
                            if (playing.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                                playing.play();
                            }
                            writeFully(playing, part);
                            writtenFrames += part.length / 2;
                        }
                    }
                    if (!playStopped && writerSeq == generationSeq) {
                        while (!playStopped && writerSeq == generationSeq
                                && (playing.getPlaybackHeadPosition() & 0xffffffffL) < writtenFrames) {
                            Thread.sleep(50);
                        }
                        runOnUiThread(() -> {
                            if (!closed && !playStopped && writerSeq == generationSeq) {
                                finishPlayback("再生が完了しました");
                            }
                        });
                    }
                } catch (Exception ignored) {
                    runOnUiThread(() -> {
                        if (!closed && !playStopped && writerSeq == generationSeq) {
                            finishPlayback("再生が完了しました");
                        }
                    });
                }
            });
            writer.setDaemon(true);
            writer.start();
            runOnUiThread(() -> {
                if (closed) return;
                status.setText("再生中");
                stop.setEnabled(true);
                startReadAlongTicker();
            });
        }
    }

    private void showTiming(double seconds, double duration, String stageLog) {
        if (closed) return;
        String text = String.format(Locale.JAPAN, "生成時間  %.2f 秒\n音声の長さ  %.2f 秒", seconds, duration);
        if (prefs.getBoolean("show_detail_log", false) && !stageLog.isEmpty()) {
            text += "\n" + stageLog;
        }
        timing.setText(text);
        totalPlaybackSamples = Math.max(0L, Math.round(duration * sampleRate));
        busy = false;
        speak.setEnabled(canSynthesize());
        setModelChoicesEnabled(true);
        if (saveAudio != null) saveAudio.setEnabled(true);
    }

    private void cancelScheduledNextArticle() {
        if (autoNextRunnable != null) {
            autoNextHandler.removeCallbacks(autoNextRunnable);
            autoNextRunnable = null;
        }
    }

    private NewsArticle nextUnreadArticleAfter(NewsArticle current) {
        int currentIndex = -1;
        if (current != null) {
            for (int i = 0; i < newsArticles.size(); i++) {
                if (current.id != null && current.id.equals(newsArticles.get(i).id)) {
                    currentIndex = i;
                    break;
                }
            }
        }
        for (int i = currentIndex + 1; i < newsArticles.size(); i++) {
            NewsArticle candidate = newsArticles.get(i);
            if (!candidate.read) return candidate;
        }
        return null;
    }

    private boolean scheduleNextArticle(NewsArticle completedArticle) {
        if (closed || nextUnreadArticleAfter(completedArticle) == null) return false;
        status.setText("再生が完了しました。2秒後に次の記事を読み上げます");
        stop.setText("次の記事を中止");
        stop.setEnabled(true);
        Runnable task = new Runnable() {
            @Override public void run() {
                if (autoNextRunnable != this) return;
                autoNextRunnable = null;
                stop.setText("停止");
                stop.setEnabled(false);
                if (closed || activeReadArticle != completedArticle) {
                    stopPlaybackService();
                    return;
                }
                NewsArticle next = nextUnreadArticleAfter(completedArticle);
                if (next != null) readArticle(next);
                else stopPlaybackService();
            }
        };
        autoNextRunnable = task;
        autoNextHandler.postDelayed(task, NEXT_ARTICLE_DELAY_MS);
        return true;
    }

    private void finishPlayback(String message) {
        cancelScheduledNextArticle();
        stopReadAlongTicker();
        if (message != null && message.contains("完了") && !activeReadSegments.isEmpty()) {
            updateReadPosition(activeReadSegments.size() - 1, 1.0);
        }
        releasePlayer();
        busy = false;
        speak.setEnabled(canSynthesize());
        setModelChoicesEnabled(true);
        status.setText(message);
        boolean waitingForNext = false;
        if (message != null && message.contains("完了") && activeReadArticle != null) {
            waitingForNext = scheduleNextArticle(activeReadArticle);
        }
        if (!waitingForNext) stopPlaybackService();
        textPlaybackActive = false;
        applyTextCardVisibility();
    }

    private void releasePlayer() {
        stopReadAlongTicker();
        if (track != null) {
            playStopped = true;
            try { track.pause(); track.flush(); } catch (Exception ignored) {}
            track.release();
            track = null;
            }
        stop.setEnabled(false);
    }

    private static void writeHeader(RandomAccessFile output, int bytes, int rate) throws IOException {
        output.seek(0);
        output.writeBytes("RIFF");
        output.writeInt(Integer.reverseBytes(bytes + 36));
        output.writeBytes("WAVEfmt ");
        output.writeInt(Integer.reverseBytes(16));
        output.writeShort(Short.reverseBytes((short) 1));
        output.writeShort(Short.reverseBytes((short) 1));
        output.writeInt(Integer.reverseBytes(rate));
        output.writeInt(Integer.reverseBytes(rate * 2));
        output.writeShort(Short.reverseBytes((short) 2));
        output.writeShort(Short.reverseBytes((short) 16));
        output.writeBytes("data");
        output.writeInt(Integer.reverseBytes(bytes));
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(INK);
        return view;
    }

    private Button button(String text, int background, int foreground) {
        Button view = new Button(this);
        view.setText(text);
        view.setTextColor(foreground);
        view.setBackgroundTintList(new ColorStateList(
                new int[][] {new int[] {-android.R.attr.state_enabled}, new int[0]},
                new int[] {0xffaabdb8, background}));
        view.setAllCaps(false);
        return view;
    }

    private GradientDrawable surface(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(12));
        return background;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void add(View view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        content.addView(view, params);
    }

    @Override protected void onPause() {
        super.onPause();
        // Unless background playback is on, pause in the background;
        // generation then waits on the bounded queue until return.
        if (!prefs.getBoolean("background_playback", true)
                && track != null && track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
            try { track.pause(); } catch (Exception ignored) {}
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (track != null && !playStopped
                && track.getPlayState() == AudioTrack.PLAYSTATE_PAUSED) {
            try { track.play(); } catch (Exception ignored) {}
        }
    }

    @Override protected void onDestroy() {
        closed = true;
        try { unregisterReceiver(stopReceiver); } catch (Exception ignored) {}
        stopPlaybackService();
        recording = false;
        releasePlayer();
        ChibiTtsRuntime runtime = chibiRuntime;
        chibiRuntime = null;
        if (runtime != null) runtime.close();
        Process process = worker;
        if (process != null) process.destroy();
        executor.shutdownNow();
        rssExecutor.shutdownNow();
        imageExecutor.shutdownNow();
        readAlongHandler.removeCallbacksAndMessages(null);
        autoNextHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
