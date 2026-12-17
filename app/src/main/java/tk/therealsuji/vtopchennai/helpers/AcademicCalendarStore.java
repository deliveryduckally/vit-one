package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public final class AcademicCalendarStore {
    public static final String PREF_KEY = "academicCalendarData";

    // Session-only viewed week (deliberately NOT persisted): selecting a week
    // in the calendar page updates Home for this app session; a fresh app
    // process starts again from the current week.
    private static volatile Calendar viewedWeekSunday;

    public static synchronized Calendar getViewedWeekSunday() {
        Calendar current = Calendar.getInstance();
        current.set(Calendar.HOUR_OF_DAY, 0);
        current.set(Calendar.MINUTE, 0);
        current.set(Calendar.SECOND, 0);
        current.set(Calendar.MILLISECOND, 0);
        current.add(Calendar.DAY_OF_YEAR, -(current.get(Calendar.DAY_OF_WEEK) - 1));
        if (viewedWeekSunday == null) {
            viewedWeekSunday = current;
        }
        return (Calendar) viewedWeekSunday.clone();
    }

    public static synchronized void setViewedWeekSunday(@NonNull Calendar sunday) {
        Calendar copy = (Calendar) sunday.clone();
        copy.set(Calendar.HOUR_OF_DAY, 0);
        copy.set(Calendar.MINUTE, 0);
        copy.set(Calendar.SECOND, 0);
        copy.set(Calendar.MILLISECOND, 0);
        copy.add(Calendar.DAY_OF_YEAR, -(copy.get(Calendar.DAY_OF_WEEK) - 1));
        viewedWeekSunday = copy;
    }

    private AcademicCalendarStore() {
    }

    @NonNull
    public static synchronized JSONObject read(@NonNull Context context) {
        SharedPreferences preferences = SettingsRepository.getSharedPreferences(context.getApplicationContext());
        String raw = preferences.getString(PREF_KEY, "{}");
        try {
            JSONObject data = raw == null || raw.isEmpty() ? new JSONObject() : new JSONObject(raw);
            if (!data.has("months") || data.isNull("months")) data.put("months", new JSONObject());
            return data;
        } catch (Exception ignored) {
            JSONObject data = new JSONObject();
            try { data.put("months", new JSONObject()); } catch (Exception ignored2) { }
            return data;
        }
    }

    public static synchronized void write(@NonNull Context context, @NonNull JSONObject data) {
        SharedPreferences preferences = SettingsRepository.getSharedPreferences(context.getApplicationContext());
        preferences.edit().putString(PREF_KEY, data.toString()).apply();
    }

    /** Normalize a scraped month label like "Dec-2026" to "2026-12". */
    public static String monthKey(@Nullable String label) {
        if (label == null) return "";
        String trimmed = label.trim();
        try {
            java.text.DateFormat format = new SimpleDateFormat("MMM-yyyy", Locale.ENGLISH);
            format.setLenient(false);
            java.util.Date date = format.parse(trimmed);
            if (date != null) {
                return new SimpleDateFormat("yyyy-MM", Locale.ENGLISH).format(date);
            }
        } catch (Exception ignored) {
        }
        return trimmed;
    }

    public static String monthKey(int year, int month1Based) {
        return String.format(Locale.getDefault(), "%04d-%02d", year, month1Based);
    }

    /** Entry for a specific date (yyyy-MM-dd), or null when not scraped. */
    @Nullable
    public static JSONObject entryForDate(@NonNull Context context, int year, int month1Based, int day) {
        JSONObject months = read(context).optJSONObject("months");
        if (months == null) return null;
        JSONObject month = months.optJSONObject(monthKey(year, month1Based));
        if (month == null) return null;
        return month.optJSONObject(String.valueOf(day));
    }

    public static JSONObject entryForToday(@NonNull Context context) {
        Calendar now = Calendar.getInstance();
        return entryForDate(context, now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
    }

    public static boolean hasMonth(@NonNull Context context, int year, int month1Based) {
        JSONObject months = read(context).optJSONObject("months");
        return months != null && months.has(monthKey(year, month1Based));
    }

    public static JSONArray sortedMonthKeys(@NonNull Context context) {
        JSONObject months = read(context).optJSONObject("months");
        JSONArray keys = new JSONArray();
        if (months == null) return keys;
        java.util.Iterator<String> iterator = months.keys();
        java.util.List<String> list = new java.util.ArrayList<>();
        while (iterator.hasNext()) list.add(iterator.next());
        java.util.Collections.sort(list);
        for (String key : list) keys.put(key);
        return keys;
    }

    /** True when the entry has any calendar text (vs. a blank/unscraped cell). */
    public static boolean hasText(@Nullable JSONObject entry) {
        if (entry == null) return false;
        return !entry.optString("info", "").trim().isEmpty()
                || !entry.optString("detail", "").trim().isEmpty();
    }

    /** True for instructional (classes-held) days. */
    public static boolean isInstructional(@Nullable JSONObject entry) {
        if (entry == null) return false;
        String info = entry.optString("info", "").trim().toLowerCase(Locale.ROOT);
        String detail = entry.optString("detail", "").trim().toLowerCase(Locale.ROOT);
        return info.startsWith("instructional") || detail.startsWith("instructional");
    }

    /**
     * Weekday named in the entry ("Thursday" in "Instructional Day /
     * Thursday Day Order"), searched in detail first, then info.
     * Returns -1 when no weekday is named.
     */
    public static int namedWeekday(@Nullable JSONObject entry) {
        if (entry == null) return -1;
        String lower = (entry.optString("detail", "") + " " + entry.optString("info", ""))
                .toLowerCase(Locale.ROOT);
        if (lower.contains("monday")) return 1;
        if (lower.contains("tuesday")) return 2;
        if (lower.contains("wednesday")) return 3;
        if (lower.contains("thursday")) return 4;
        if (lower.contains("friday")) return 5;
        if (lower.contains("saturday")) return 6;
        if (lower.contains("sunday")) return 0;
        return -1;
    }

    private static final String[] WEEKDAY_NAMES = {
            "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};

    /**
     * Day-order label for an instructional entry whose named weekday differs
     * from the actual weekday, e.g. "Thursday day order" for a Saturday
     * following Thursday order. Empty when the day follows its own order.
     */
    public static String dayOrderLabel(@Nullable JSONObject entry, int actualWeekday) {
        int named = namedWeekday(entry);
        if (named < 0 || named == actualWeekday) return "";
        return WEEKDAY_NAMES[named] + " day order";
    }

    /**
     * Human-readable text for a non-instructional entry. VTOP scrapes long
     * forms like info="Holiday - General (Semester)",
     * detail="(Winter Vacation)" — shown trimmed to just
     * "Holiday - Winter Vacation": the base text before the " - …" suffix,
     * plus the bracket note when there is one. When the bracket repeats
     * the base ("No Instructional Day" / "(No Instructional Day)") or is
     * absent, only the base is shown. Empty when the entry carries no text.
     */
    public static String displayText(@Nullable JSONObject entry) {
        if (entry == null) return "";
        String info = entry.optString("info", "").trim();
        String detail = stripOuterParens(entry.optString("detail", "").trim());

        String base = info;
        int dash = base.indexOf(" - ");
        if (dash > 0) base = base.substring(0, dash).trim();
        int paren = base.indexOf(" (");
        if (paren > 0) base = base.substring(0, paren).trim();

        if (base.isEmpty()) return detail;
        if (detail.isEmpty() || detail.equalsIgnoreCase(base)) return base;
        return base + " - " + detail;
    }

    private static String stripOuterParens(String text) {
        String trimmed = text.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("(") && trimmed.endsWith(")")) {
            return trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    /**
     * Effective weekday index (0=Sunday … 6=Saturday, matching
     * {@link tk.therealsuji.vtopchennai.interfaces.TimetableDao#get(int)})
     * for a calendar entry, or -1 if the date has no classes.
     * Instructional days use the actual weekday unless the entry names a
     * different day order (e.g. a Saturday following Wednesday).
     */
    public static int effectiveWeekday(@Nullable JSONObject entry, int actualWeekday) {
        if (entry == null) return actualWeekday;
        if (!isInstructional(entry)) return -1;
        int named = namedWeekday(entry);
        return named >= 0 ? named : actualWeekday;
    }
}
