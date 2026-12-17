package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public final class EventHubStore {
    public static final String PREF_KEY = "eventHubData";

    private EventHubStore() {
    }

    @NonNull
    public static synchronized JSONObject read(@NonNull Context context) {
        SharedPreferences preferences = SettingsRepository.getSharedPreferences(context.getApplicationContext());
        String raw = preferences.getString(PREF_KEY, "{}");
        try {
            JSONObject data = raw == null || raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
            if (!data.has("events") || data.isNull("events")) data.put("events", new JSONArray());
            return data;
        } catch (Exception ignored) {
            JSONObject data = new JSONObject();
            try { data.put("events", new JSONArray()); } catch (Exception ignored2) { }
            return data;
        }
    }

    public static synchronized void write(@NonNull Context context, @NonNull JSONObject data) {
        SharedPreferences preferences = SettingsRepository.getSharedPreferences(context.getApplicationContext());
        preferences.edit().putString(PREF_KEY, data.toString()).apply();
    }

    public static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
    }

    /** Stale when never fetched, or last fetched on a previous calendar day. */
    public static boolean isStaleForToday(@NonNull Context context) {
        JSONObject data = read(context);
        String fetchedDay = data.optString("fetchedDay", "");
        return !todayKey().equals(fetchedDay);
    }

    public static String fetchedDay(@NonNull Context context) {
        return read(context).optString("fetchedDay", "");
    }

    public static long fetchedAt(@NonNull Context context) {
        return read(context).optLong("fetchedAt", 0);
    }

    /** "2026-12-16" -> "16 Dec 2026" (falls back to the raw value). */
    public static String formatEventDate(String raw) {
        if (raw == null || raw.trim().isEmpty()) return raw == null ? "" : raw.trim();
        String value = raw.trim();
        try {
            java.text.DateFormat input = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            input.setLenient(false);
            java.util.Date date = input.parse(value);
            if (date != null) {
                return new SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(date);
            }
        } catch (Exception ignored) {
        }
        return value;
    }

    public static String todayLabel(long fetchedAtMillis) {
        if (fetchedAtMillis <= 0) return "";
        Calendar fetched = Calendar.getInstance();
        fetched.setTimeInMillis(fetchedAtMillis);
        Calendar today = Calendar.getInstance();
        boolean sameDay = fetched.get(Calendar.YEAR) == today.get(Calendar.YEAR)
                && fetched.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR);
        if (sameDay) return "today";
        return new SimpleDateFormat("d MMM", Locale.getDefault()).format(new Date(fetchedAtMillis));
    }
}
