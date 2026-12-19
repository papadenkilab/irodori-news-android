package io.github.papadenkilab.irodorinews;

import android.text.Html;
import android.text.TextUtils;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.BufferedInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small, dependency-free RSS 2.0 / Atom reader for user-selected feeds. */
final class RssFeedReader {
    private static final int CONNECT_TIMEOUT_MS = 12000;
    private static final int READ_TIMEOUT_MS = 16000;
    private static final int MAX_FEED_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ITEMS = 100;
    private static final int MAX_ITEM_TEXT_CHARS = 20000;

    static final class FeedData {
        final String title;
        final List<Item> items;

        FeedData(String title, List<Item> items) {
            this.title = title;
            this.items = items;
        }
    }

    static final class Item {
        final String title;
        final String link;
        final String summary;
        final String published;
        final String imageUrl;

        Item(String title, String link, String summary, String published, String imageUrl) {
            this.title = title;
            this.link = link;
            this.summary = summary;
            this.published = published;
            this.imageUrl = imageUrl;
        }
    }

    private RssFeedReader() {}

    static FeedData fetch(String address) throws Exception {
        URL url = new URL(address);
        String scheme = url.getProtocol().toLowerCase(Locale.ROOT);
        if (!"https".equals(scheme) || url.getHost().isEmpty()
                || url.getUserInfo() != null) {
            throw new IllegalArgumentException("HTTPSのRSS URLを入力してください");
        }

        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "IrodoriNews/0.2 (Android RSS reader)");
        connection.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new IllegalStateException("HTTP " + code);
            int length = connection.getContentLength();
            if (length > MAX_FEED_BYTES) throw new IllegalStateException("RSSが大きすぎます");
            URL finalUrl = connection.getURL();
            if (!"https".equalsIgnoreCase(finalUrl.getProtocol())
                    || finalUrl.getHost().isEmpty() || finalUrl.getUserInfo() != null) {
                throw new IllegalStateException("HTTPS以外の場所へ転送されました");
            }
            try (InputStream source = new BufferedInputStream(connection.getInputStream())) {
                return parse(source, finalUrl.toString(),
                        charsetOf(connection.getContentType()));
            }
        } finally {
            connection.disconnect();
        }
    }

    static FeedData parse(InputStream input) throws Exception {
        return parse(input, "", null);
    }

    /** Charset declared by the server, or null to let the XML declaration decide. */
    private static String charsetOf(String contentType) {
        if (contentType == null) return null;
        for (String part : contentType.split(";")) {
            String trimmed = part.trim();
            if (trimmed.toLowerCase(Locale.ROOT).startsWith("charset=")) {
                String charset = trimmed.substring("charset=".length())
                        .replace("\"", "").trim();
                try {
                    return java.nio.charset.Charset.forName(charset).name();
                } catch (Exception ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static FeedData parse(InputStream input, String baseAddress, String charset)
            throws Exception {
        XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
        factory.setNamespaceAware(true);
        XmlPullParser parser = factory.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
        // A null encoding makes the parser honour the XML declaration, so
        // Shift_JIS / EUC-JP feeds are not forced through UTF-8.
        parser.setInput(new LimitedInputStream(input, MAX_FEED_BYTES), charset);
        String feedTitle = "";
        String title = "";
        String link = "";
        String description = "";
        String content = "";
        String published = "";
        String imageUrl = "";
        boolean inEntry = false;
        int entryDepth = -1;
        List<Item> items = new ArrayList<>();

        for (int event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT;
                event = parser.next()) {
            if (event == XmlPullParser.START_TAG) {
                String tag = parser.getName();
                if ("item".equals(tag) || "entry".equals(tag)) {
                    inEntry = true;
                    entryDepth = parser.getDepth();
                    title = link = description = content = published = imageUrl = "";
                } else if (inEntry) {
                    if ("link".equals(tag)) {
                        String href = parser.getAttributeValue(null, "href");
                        String rel = parser.getAttributeValue(null, "rel");
                        String type = parser.getAttributeValue(null, "type");
                        if (!TextUtils.isEmpty(href)) {
                            if ("enclosure".equalsIgnoreCase(rel) && isImage(type, "", href)) {
                                imageUrl = firstValidImage(imageUrl, href, baseAddress);
                            } else if (TextUtils.isEmpty(rel) || "alternate".equalsIgnoreCase(rel)) {
                                link = href;
                            }
                        } else {
                            String value = readText(parser);
                            if (!TextUtils.isEmpty(value)) link = value.trim();
                        }
                    } else if ("enclosure".equals(tag)) {
                        String type = parser.getAttributeValue(null, "type");
                        String url = parser.getAttributeValue(null, "url");
                        if (isImage(type, "", url)) imageUrl = firstValidImage(imageUrl, url, baseAddress);
                    } else if ("thumbnail".equals(tag) && isMediaElement(parser)) {
                        imageUrl = firstValidImage(imageUrl,
                                parser.getAttributeValue(null, "url"), baseAddress);
                    } else if ("content".equals(tag) && isMediaElement(parser)) {
                        String type = parser.getAttributeValue(null, "type");
                        String medium = parser.getAttributeValue(null, "medium");
                        String url = parser.getAttributeValue(null, "url");
                        if (isImage(type, medium, url)) {
                            imageUrl = firstValidImage(imageUrl, url, baseAddress);
                        }
                    } else if ("content".equals(tag)
                            && isImage(parser.getAttributeValue(null, "type"), "",
                                    parser.getAttributeValue(null, "src"))) {
                        imageUrl = firstValidImage(imageUrl, parser.getAttributeValue(null, "src"),
                                baseAddress);
                    } else if ("title".equals(tag)) {
                        title = readText(parser);
                    } else if ("description".equals(tag) || "summary".equals(tag)) {
                        String value = readText(parser);
                        if (!TextUtils.isEmpty(value) && value.length() > description.length()) {
                            description = value;
                        }
                    } else if ("content".equals(tag) || "encoded".equals(tag)) {
                        String value = readText(parser);
                        if (!TextUtils.isEmpty(value) && value.length() > content.length()) {
                            content = value;
                        }
                    } else if ("pubDate".equals(tag) || "published".equals(tag)
                            || "updated".equals(tag) || "date".equals(tag)) {
                        published = readText(parser);
                    }
                } else if ("title".equals(tag)) {
                    feedTitle = readText(parser);
                }
            } else if (event == XmlPullParser.END_TAG && inEntry
                    && parser.getDepth() == entryDepth
                    && ("item".equals(parser.getName()) || "entry".equals(parser.getName()))) {
                String cleanTitle = clean(title);
                String cleanLink = safeLink(link, baseAddress);
                String cleanContent = clean(content);
                String cleanDescription = clean(description);
                String cleanBody = cleanContent.length() >= cleanDescription.length()
                        ? cleanContent : cleanDescription;
                if (TextUtils.isEmpty(imageUrl)) {
                    imageUrl = firstValidImage(imageUrl, extractFeedImage(content), baseAddress);
                    imageUrl = firstValidImage(imageUrl, extractFeedImage(description), baseAddress);
                }
                String cleanDate = clean(published);
                if (cleanBody.length() > MAX_ITEM_TEXT_CHARS) {
                    int end = MAX_ITEM_TEXT_CHARS;
                    if (Character.isHighSurrogate(cleanBody.charAt(end - 1))) end--;
                    cleanBody = cleanBody.substring(0, end);
                }
                if (!cleanTitle.isEmpty() && !cleanLink.isEmpty()) {
                    items.add(new Item(cleanTitle, cleanLink, cleanBody, cleanDate, imageUrl));
                    if (items.size() >= MAX_ITEMS) break;
                }
                inEntry = false;
            }
        }
        if (items.isEmpty()) throw new IllegalStateException("記事が見つかりません。RSS/AtomのURLを確認してください");
        return new FeedData(clean(feedTitle), items);
    }

    private static boolean isMediaElement(XmlPullParser parser) {
        String prefix = parser.getPrefix();
        String namespace = parser.getNamespace();
        return "media".equalsIgnoreCase(prefix)
                || (namespace != null && namespace.toLowerCase(Locale.ROOT).contains("search.yahoo.com/mrss"));
    }

    private static boolean isImage(String type, String medium, String address) {
        if (type != null && type.toLowerCase(Locale.ROOT).startsWith("image/")) return true;
        if ("image".equalsIgnoreCase(medium)) return true;
        if (TextUtils.isEmpty(address)) return false;
        String lower = address.toLowerCase(Locale.ROOT);
        int query = lower.indexOf('?');
        if (query >= 0) lower = lower.substring(0, query);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")
                || lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".avif");
    }

    private static String extractFeedImage(String markup) {
        if (TextUtils.isEmpty(markup)) return "";
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(
                "(?is)<img\\b[^>]*?\\bsrc\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)'|([^\\s>]+))")
                .matcher(markup);
        if (!matcher.find()) return "";
        String value = matcher.group(1) != null ? matcher.group(1)
                : matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
        return Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString().trim();
    }

    private static String firstValidImage(String existing, String candidate, String baseAddress) {
        if (!TextUtils.isEmpty(existing)) return existing;
        return safeImageLink(candidate, baseAddress);
    }

    private static String readText(XmlPullParser parser) throws Exception {
        int depth = parser.getDepth();
        StringBuilder value = new StringBuilder();
        while (true) {
            int event = parser.next();
            if (event == XmlPullParser.END_TAG && parser.getDepth() == depth) break;
            if (event == XmlPullParser.START_TAG && "img".equalsIgnoreCase(parser.getName())) {
                String src = parser.getAttributeValue(null, "src");
                if (!TextUtils.isEmpty(src)) {
                    value.append("<img src=\"").append(src.replace("\"", "%22")).append("\" />");
                }
            }
            if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT) {
                value.append(parser.getText());
            }
        }
        return value.toString();
    }

    private static final class LimitedInputStream extends FilterInputStream {
        private int remaining;
        LimitedInputStream(InputStream input, int limit) { super(input); remaining = limit; }
        @Override public int read() throws IOException {
            int value = super.read();
            if (value != -1 && remaining-- <= 0) throw new IOException("RSSが大きすぎます");
            return value;
        }
        @Override public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) return 0;
            int allowed = Math.min(length, Math.max(1, remaining + 1));
            int count = super.read(buffer, offset, allowed);
            if (count > remaining) throw new IOException("RSSが大きすぎます");
            if (count > 0) remaining -= count;
            return count;
        }
    }

    private static String safeLink(String value, String baseAddress) {
        if (TextUtils.isEmpty(value)) return "";
        try {
            URL url = TextUtils.isEmpty(baseAddress) ? new URL(value.trim())
                    : new URL(new URL(baseAddress), value.trim());
            String scheme = url.getProtocol().toLowerCase(Locale.ROOT);
            if (("https".equals(scheme) || "http".equals(scheme)) && !TextUtils.isEmpty(url.getHost())) {
                return url.toString();
            }
        } catch (Exception ignored) {}
        return "";
    }

    private static String safeImageLink(String value, String baseAddress) {
        if (TextUtils.isEmpty(value)) return "";
        try {
            URL url = TextUtils.isEmpty(baseAddress) ? new URL(value.trim())
                    : new URL(new URL(baseAddress), value.trim());
            if ("https".equalsIgnoreCase(url.getProtocol()) && !TextUtils.isEmpty(url.getHost())
                    && url.getUserInfo() == null) return url.toString();
        } catch (Exception ignored) {}
        return "";
    }

    private static String clean(String value) {
        if (value == null) return "";
        String noDangerousBlocks = value.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ");
        String text = Html.fromHtml(noDangerousBlocks, Html.FROM_HTML_MODE_LEGACY).toString();
        // Drop image/object placeholders (U+FFFC) and other control
        // characters; they show as boxes and break speech synthesis.
        return text.replace('\u00a0', ' ')
                .replaceAll("[\\uFFFC\\u200B-\\u200D\\uFEFF\\p{Cc}]", " ")
                .replaceAll("[\\t\\r\\n ]+", " ").trim();
    }
}
