package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;

import androidx.annotation.NonNull;

import org.json.JSONObject;

/** On-demand Academic Calendar fetch (all months, General class group). */
public final class AcademicCalendarScraper {
    public interface Callback {
        void onAcademicCalendarResult(@NonNull JSONObject result);
    }

    private AcademicCalendarScraper() {
    }

    public static void fetch(@NonNull Context context, @NonNull Callback callback) {
        VTOPHelper helper = new VTOPHelper(context, new VTOPHelper.Initiator() {
            @Override public void onLoading(boolean isLoading) { }
            @Override public void onForceSignOut() { }
            @Override public void onSemestersUpdated() { }
            @Override public void onComplete() { }
        });
        helper.bind();
        helper.startAcademicCalendar(result -> {
            try {
                helper.unbind();
            } catch (Exception ignored) {
            }
            callback.onAcademicCalendarResult(result == null ? new JSONObject() : result);
        });
    }
}
