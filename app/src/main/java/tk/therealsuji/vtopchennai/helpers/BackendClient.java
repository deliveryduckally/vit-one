package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import tk.therealsuji.vtopchennai.BuildConfig;

/**
 * Thin client for the backend scraping service (see {@code backend/}).
 *
 * <p>One POST carries the saved VTOP credentials plus which service(s) to
 * scrape; the backend logs in over plain HTTP (auto-solving the image
 * captcha), scrapes, and returns JSON. When the backend is not configured
 * ({@code backendBaseUrl} empty at build time) callers keep using the
 * on-device WebView scraper untouched. The same fallback also applies when
 * VTOP serves Google reCaptcha, which a headless backend cannot solve.
 */
public final class BackendClient {
    public static final String ERROR_GRECAPTCHA = "grecaptcha";
    public static final String ERROR_INVALID_CREDENTIALS = "invalid_credentials";
    public static final String ERROR_ACCOUNT_LOCKED = "account_locked";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    public interface Callback {
        void onResult(JSONObject data);

        void onError(String code, String message);
    }

    private BackendClient() {
    }

    public static boolean isConfigured() {
        return BuildConfig.BACKEND_BASE_URL != null && !BuildConfig.BACKEND_BASE_URL.trim().isEmpty();
    }

    /**
     * @param mode    "global" | "fast" | "grade_history" | "academic_calendar"
     * @param payload extra fields merged into the request (semesterId,
     *                semesterName, singleSemester, listOnly, services...)
     */
    public static void sync(Context context, String mode, JSONObject payload, Callback callback) {
        EXECUTOR.execute(() -> {
            try {
                JSONObject request = buildRequest(context, mode, payload);
                if (request == null) {
                    callback.onError("no_credentials", "Saved VTOP credentials are missing.");
                    return;
                }
                JSONObject response = postJson(request);
                if (!response.optBoolean("ok", false)) {
                    JSONObject error = response.optJSONObject("error");
                    callback.onError(
                            error == null ? "backend_error" : error.optString("code", "backend_error"),
                            error == null ? "Backend returned an error." : error.optString("message", "Backend returned an error."));
                    return;
                }
                callback.onResult(response);
            } catch (Exception e) {
                callback.onError("backend_unreachable", String.valueOf(e.getMessage()));
            }
        });
    }

    private static JSONObject buildRequest(Context context, String mode, JSONObject payload) throws Exception {
        SharedPreferences encrypted = SettingsRepository.getEncryptedSharedPreferences(context);
        if (encrypted == null) return null;
        String username = encrypted.getString("username", null);
        String password = encrypted.getString("password", null);
        if (username == null || password == null) return null;

        JSONObject request = payload == null ? new JSONObject() : payload;
        request.put("username", username);
        request.put("password", password);
        SharedPreferences prefs = SettingsRepository.getSharedPreferences(context.getApplicationContext());
        String userAgent = prefs.getString("authorisedUserAgent", null);
        if (userAgent != null && !userAgent.isEmpty()) request.put("userAgent", userAgent);
        String semester = prefs.getString("semester", null);
        if (semester != null && !request.has("semesterName")) request.put("semesterName", semester);
        if (!request.has("service") && !request.has("services")) {
            switch (mode) {
                case "fast":
                    request.put("services", payload != null && payload.has("services") ? payload.optJSONArray("services") : new org.json.JSONArray());
                    break;
                case "grade_history":
                    request.put("service", "grade_history");
                    break;
                case "academic_calendar":
                    request.put("service", "academic_calendar");
                    break;
                default:
                    request.put("service", "all");
                    break;
            }
        }
        return request;
    }

    private static JSONObject postJson(JSONObject body) throws Exception {
        String base = BuildConfig.BACKEND_BASE_URL.trim();
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        HttpURLConnection connection = (HttpURLConnection) new URL(base + "/sync").openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(180000);
        connection.setRequestProperty("Content-Type", "application/json");
        if (BuildConfig.BACKEND_API_KEY != null && !BuildConfig.BACKEND_API_KEY.isEmpty()) {
            connection.setRequestProperty("x-api-key", BuildConfig.BACKEND_API_KEY);
        }
        try (OutputStream out = connection.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int status = connection.getResponseCode();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                status >= 400 ? connection.getErrorStream() : connection.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
        } finally {
            connection.disconnect();
        }
        return new JSONObject(sb.toString());
    }
}
