package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sync-on-open for EventHub: the events site changes daily, so the first
 * app open of a day silently refreshes its cache in the background.
 * Subsequent opens the same day use the cache with no network cost.
 * Failures are silent — the cached copy (if any) stays on screen.
 */
public final class EventHubSync {
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static volatile Runnable updatedListener;

    private EventHubSync() {
    }

    public static void setUpdatedListener(@Nullable Runnable listener) {
        updatedListener = listener;
    }

    /** Refresh only if today's cache is stale. Safe to call on every app open. */
    public static void maybeSync(@NonNull Context context) {
        Context appContext = context.getApplicationContext();
        if (!SettingsRepository.isSignedIn(appContext)) return;
        if (!EventHubStore.isStaleForToday(appContext)) return;
        start(appContext);
    }

    /** Force a refresh regardless of the daily check (e.g. pull/refresh button). */
    public static void forceSync(@NonNull Context context) {
        start(context.getApplicationContext());
    }

    public static boolean isRunning() {
        return RUNNING.get();
    }

    private static void start(@NonNull Context appContext) {
        if (!RUNNING.compareAndSet(false, true)) return;
        Thread thread = new Thread(() -> {
            try {
                if (!isConnected(appContext)) return;
                JSONArray events = EventHubClient.fetchEvents(appContext);
                JSONObject data = new JSONObject();
                data.put("events", events);
                data.put("fetchedAt", System.currentTimeMillis());
                data.put("fetchedDay", EventHubStore.todayKey());
                EventHubStore.write(appContext, data);
                Runnable listener = updatedListener;
                if (listener != null) {
                    new Handler(Looper.getMainLooper()).post(listener);
                }
            } catch (Exception ignored) {
                // Silent by design: cached content (if any) remains displayed.
            } finally {
                RUNNING.set(false);
            }
        });
        thread.setName("eventhub-sync");
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean isConnected(@NonNull Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network network = cm.getActiveNetwork();
            if (network == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception ignored) {
            return true;
        }
    }
}
