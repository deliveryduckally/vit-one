package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.Html;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimal client for eventhubcc.vit.ac.in (EventHub).
 *
 * The site uses the same VIT username/password as VTOP (read from the app's
 * encrypted credentials store at runtime — never hardcoded) and has no
 * captcha, so a plain form POST login works:
 *   GET  /EventHub/login          (collects cookiesession1)
 *   POST /EventHub/mainDashboard  (username, password, validateVitian=1)
 * The dashboard server-renders event cards; event details come from
 *   POST /EventHub/eventPreview   (eid=...)
 */
public final class EventHubClient {
    private static final String BASE = "https://eventhubcc.vit.ac.in/EventHub";
    private static final int TIMEOUT_MS = 20_000;
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    private final Map<String, String> cookies = new LinkedHashMap<>();

    private EventHubClient() {
    }

    /** Fetch the event list from the dashboard. Returns a JSONArray of events. */
    public static JSONArray fetchEvents(@NonNull Context context) throws Exception {
        EventHubClient client = new EventHubClient();
        String html = client.loginAndPost(context, "/mainDashboard");
        return parseEvents(html);
    }

    /** Browser deep link to this event's preview (registration happens there). */
    public static String eventPreviewUrl(@NonNull String eventId) {
        return BASE + "/eventPreview?eid=" + eventId;
    }

    /**
     * Fetch the event poster image (session-required), downsampled to ~1080px
     * wide. Called only when an event is opened — never during the daily
     * list sync. Returns null on any failure.
     */
    public static Bitmap fetchEventPoster(@NonNull Context context, @NonNull String eventId) {
        try {
            EventHubClient client = new EventHubClient();
            client.loginOnly(context);
            HttpURLConnection conn = client.open(BASE + "/image/?id=" + enc(eventId), "GET");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                conn.disconnect();
                return null;
            }
            java.io.InputStream stream = conn.getInputStream();
            byte[] bytes = stream.readAllBytes();
            stream.close();
            client.storeCookies(conn);
            conn.disconnect();
            if (bytes.length == 0) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 1080, 1080);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static int calculateInSampleSize(int width, int height, int targetWidth, int targetHeight) {
        int inSampleSize = 1;
        if (width > targetWidth || height > targetHeight) {
            int halfWidth = width / 2;
            int halfHeight = height / 2;
            while ((halfWidth / inSampleSize) >= targetWidth && (halfHeight / inSampleSize) >= targetHeight) {
                inSampleSize *= 2;
            }
        }
        return inSampleSize;
    }

    private void loginOnly(Context context) throws Exception {
        SharedPreferences encrypted = SettingsRepository.getEncryptedSharedPreferences(context.getApplicationContext());
        if (encrypted == null) throw new IllegalStateException("No stored credentials");
        String username = encrypted.getString("username", null);
        String password = encrypted.getString("password", null);
        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            throw new IllegalStateException("Not signed in");
        }
        get(BASE + "/login");
        String form = "username=" + enc(username) + "&password=" + enc(password) + "&validateVitian=1";
        post(BASE + "/mainDashboard", form);
    }

    /** Fetch one event's preview details by event id. */
    public static JSONObject fetchPreview(@NonNull Context context, @NonNull String eventId) throws Exception {
        EventHubClient client = new EventHubClient();
        String html = client.loginAndPost(context, "/eventPreview", "eid=" + enc(eventId));
        return parsePreview(html, eventId);
    }

    private String loginAndPost(Context context, String path) throws Exception {
        return loginAndPost(context, path, null);
    }

    /**
     * Logs in (GET /login for cookies, then POST credentials to the dashboard),
     * then returns either the dashboard HTML (path=/mainDashboard) or the HTML
     * of a POST to {@code path} with {@code extra} as the form body (preview).
     */
    private String loginAndPost(Context context, String path, @Nullable String extra) throws Exception {
        SharedPreferences encrypted = SettingsRepository.getEncryptedSharedPreferences(context.getApplicationContext());
        if (encrypted == null) throw new IllegalStateException("No stored credentials");
        String username = encrypted.getString("username", null);
        String password = encrypted.getString("password", null);
        if (username == null || username.isEmpty() || password == null || password.isEmpty()) {
            throw new IllegalStateException("Not signed in");
        }

        get(BASE + "/login");
        String form = "username=" + enc(username) + "&password=" + enc(password) + "&validateVitian=1";
        String dashboard = post(BASE + "/mainDashboard", form);
        if ("/mainDashboard".equals(path)) {
            // Dashboard renders event cards; the login page does not.
            if (!dashboard.contains("card text-center") && !dashboard.contains("eventPreview")) {
                throw new IllegalStateException("EventHub login failed");
            }
            return dashboard;
        }
        return post(BASE + path, extra == null ? "" : extra);
    }

    private String get(String url) throws Exception {
        HttpURLConnection conn = open(url, "GET");
        String body = read(conn);
        storeCookies(conn);
        conn.disconnect();
        return body;
    }

    private String post(String startUrl, String formBody) throws Exception {
        // HttpURLConnection does not follow redirects for POST, but the
        // EventHub controllers answer some POSTs with a redirect to a GET
        // (e.g. eventPreview). Follow 3xx manually, preserving cookies.
        String url = startUrl;
        String method = "POST";
        byte[] payload = formBody.getBytes(StandardCharsets.UTF_8);
        for (int hop = 0; hop <= 5; ++hop) {
            HttpURLConnection conn = open(url, method);
            conn.setInstanceFollowRedirects(false);
            if ("POST".equals(method)) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(payload);
                }
            }
            int code = conn.getResponseCode();
            String body = read(conn);
            storeCookies(conn);
            String location = conn.getHeaderField("Location");
            conn.disconnect();
            boolean redirect = code == 301 || code == 302 || code == 303 || code == 307 || code == 308;
            if (!redirect || location == null) {
                return body;
            }
            url = new URL(new URL(url), location).toString();
            method = "GET";
            payload = new byte[0];
        }
        throw new IllegalStateException("Too many redirects");
    }

    private HttpURLConnection open(String url, String method) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(TIMEOUT_MS);
        conn.setReadTimeout(TIMEOUT_MS);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Accept", "text/html");
        if (!cookies.isEmpty()) {
            StringBuilder header = new StringBuilder();
            for (Map.Entry<String, String> e : cookies.entrySet()) {
                if (header.length() > 0) header.append("; ");
                header.append(e.getKey()).append("=").append(e.getValue());
            }
            conn.setRequestProperty("Cookie", header.toString());
        }
        return conn;
    }

    private void storeCookies(HttpURLConnection conn) {
        // Use the full header map: indexed header access can miss repeated
        // Set-Cookie fields (e.g. JSESSIONID on the dashboard response).
        java.util.Map<String, java.util.List<String>> headers = conn.getHeaderFields();
        if (headers == null) return;
        for (Map.Entry<String, java.util.List<String>> entry : headers.entrySet()) {
            if (entry.getKey() == null || !"Set-Cookie".equalsIgnoreCase(entry.getKey())) continue;
            for (String value : entry.getValue()) {
                String pair = value.split(";", 2)[0].trim();
                int eq = pair.indexOf('=');
                if (eq > 0) cookies.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
            }
        }
    }

    private static String read(HttpURLConnection conn) throws Exception {
        int code = conn.getResponseCode();
        java.io.InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (stream == null) throw new IllegalStateException("HTTP " + code);
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static String enc(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }

    // ---------- Parsing ----------

    static JSONArray parseEvents(String html) throws Exception {
        JSONArray events = new JSONArray();
        String[] cards = html.split("<div class=\"card text-center\">");
        Pattern namePat = Pattern.compile("<h3 class=\"card-title\">\\s*<span[^>]*>(.*?)</span>", Pattern.DOTALL);
        Pattern datePat = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})");
        Pattern venuePat = Pattern.compile("fa-map-location-dot.*?<span[^>]*>([^<]+)</span>", Pattern.DOTALL);
        Pattern feePat = Pattern.compile("fa-indian-rupee-sign.*?<span[^>]*>([^<]+)</span>", Pattern.DOTALL);
        Pattern teamPat = Pattern.compile("fa-users.*?>\\s*(\\d+)\\s*</span>\\s*-\\s*<span[^>]*>\\s*(\\d+)\\s*</span>", Pattern.DOTALL);
        Pattern audiencePat = Pattern.compile("fa-user-check.*?<span[^>]*>([^<]+)</span>", Pattern.DOTALL);
        Pattern eidPat = Pattern.compile("name=\"eid\"\\s+value=\"(\\d+)\"");

        for (int i = 1; i < cards.length; ++i) {
            String card = cards[i];
            Matcher eidM = eidPat.matcher(card);
            if (!eidM.find()) continue;
            Matcher nameM = namePat.matcher(card);
            if (!nameM.find()) continue;
            JSONObject event = new JSONObject();
            event.put("id", eidM.group(1));
            event.put("name", clean(nameM.group(1)));
            Matcher dateM = datePat.matcher(card);
            if (dateM.find()) event.put("date", dateM.group(1));
            Matcher venueM = venuePat.matcher(card);
            if (venueM.find()) event.put("venue", clean(venueM.group(1)));
            Matcher feeM = feePat.matcher(card);
            if (feeM.find()) event.put("fee", clean(feeM.group(1)));
            Matcher teamM = teamPat.matcher(card);
            if (teamM.find()) {
                event.put("teamMin", Integer.parseInt(teamM.group(1)));
                event.put("teamMax", Integer.parseInt(teamM.group(2)));
            } else {
                event.put("teamMin", 1);
                event.put("teamMax", 1);
            }
            Matcher audM = audiencePat.matcher(card);
            if (audM.find()) event.put("audience", clean(audM.group(1)));
            events.put(event);
        }
        return events;
    }

    static JSONObject parsePreview(String html, String eventId) throws Exception {
        JSONObject preview = new JSONObject();
        preview.put("id", eventId);
        // Primary: <div class="fw-bold">Label</div> followed by <span>value</span>
        putLabelSpan(preview, "name", html, "Event Name");
        putLabelSpan(preview, "description", html, "Event Description");
        putLabelSpan(preview, "participants", html, "Participants");
        putLabelSpan(preview, "date", html, "Event Date");
        putLabelSpan(preview, "venue", html, "Event Venue");
        putLabelSpan(preview, "time", html, "Event Time");
        putLabelSpan(preview, "club", html, "Conducted By");
        if (preview.has("name")) return preview;

        // Fallback: label-delimited plain text.
        String text = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString();
        text = text.replaceAll("\\s+", " ").trim();
        putBetween(preview, "name", text, "Event Name", "Event Description");
        putBetween(preview, "description", text, "Event Description", "Participants");
        putBetween(preview, "participants", text, "Participants", "Event Date");
        putBetween(preview, "date", text, "Event Date", "Event Venue");
        putBetween(preview, "venue", text, "Event Venue", "Event Time");
        putBetween(preview, "time", text, "Event Time", "Conducted By");
        putBetween(preview, "club", text, "Conducted By", null);
        return preview;
    }

    private static void putLabelSpan(JSONObject json, String key, String html, String label) throws Exception {
        Pattern pattern = Pattern.compile(
                "<div class=\"fw-bold\">\\s*" + Pattern.quote(label) + "\\s*</div>\\s*<span>(.*?)</span>",
                Pattern.DOTALL);
        Matcher matcher = pattern.matcher(html);
        if (matcher.find()) {
            String raw = matcher.group(1).replaceAll("<[^>]+>", " ");
            json.put(key, clean(raw));
        }
    }

    private static void putBetween(JSONObject json, String key, String text, String startLabel, @Nullable String endLabel) throws Exception {
        int start = text.indexOf(startLabel);
        if (start < 0) return;
        start += startLabel.length();
        int end = text.length();
        if (endLabel != null) {
            int found = text.indexOf(endLabel, start);
            if (found >= 0) end = found;
        }
        String value = text.substring(start, end).trim();
        // "Conducted By" trails into the team-registration table; cut there.
        int teamIdx = value.indexOf(" Team_ID");
        if (teamIdx >= 0) value = value.substring(0, teamIdx).trim();
        if (key.equals("club")) {
            int cut = value.indexOf(" Total Fees");
            if (cut >= 0) value = value.substring(0, cut).trim();
        }
        json.put(key, value);
    }

    private static String clean(String htmlText) {
        String text = Html.fromHtml(htmlText, Html.FROM_HTML_MODE_LEGACY).toString();
        return text.replaceAll("\\s+", " ").trim();
    }
}
