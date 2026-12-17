package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

public final class GradeHistoryStore {
    public static final String PREF_KEY = "gradeHistoryData";

    private GradeHistoryStore() {
    }

    @NonNull
    public static synchronized JSONObject read(@NonNull Context context) {
        SharedPreferences preferences = SettingsRepository.getSharedPreferences(context.getApplicationContext());
        String raw = preferences.getString(PREF_KEY, "{}");

        try {
            JSONObject data = raw == null || raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
            if (!data.has("semesters") || data.isNull("semesters")) data.put("semesters", new JSONArray());
            if (!data.has("scans") || data.isNull("scans")) data.put("scans", new JSONObject());
            return data;
        } catch (Exception ignored) {
            try {
                JSONObject data = new JSONObject();
                data.put("semesters", new JSONArray());
                data.put("scans", new JSONObject());
                return data;
            } catch (Exception e) {
                return new JSONObject();
            }
        }
    }

    /** True when at least one semester scan has been synced (Fast Sync). */
    public static synchronized boolean hasData(@NonNull Context context) {
        JSONObject scans = read(context).optJSONObject("scans");
        return scans != null && scans.length() > 0;
    }

    public static synchronized void write(@NonNull Context context, @NonNull JSONObject data) {
        SharedPreferences preferences = SettingsRepository.getSharedPreferences(context.getApplicationContext());
        preferences.edit().putString(PREF_KEY, data.toString()).apply();
    }
}
