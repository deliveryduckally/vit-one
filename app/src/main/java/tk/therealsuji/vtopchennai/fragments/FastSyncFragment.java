package tk.therealsuji.vtopchennai.fragments;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.activities.LoginActivity;
import tk.therealsuji.vtopchennai.helpers.BackgroundImageHelper;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;
import tk.therealsuji.vtopchennai.helpers.VTOPHelper;
import tk.therealsuji.vtopchennai.services.VTOPService;

public class FastSyncFragment extends Fragment {
    private LinearLayout content;
    private VTOPHelper vtopHelper;
    // Static so a sync keeps running (and its state is remembered) when the
    // user leaves this page and browses the app, like the global sync does.
    private static volatile boolean staticSyncing;
    private static volatile String staticActiveKey;
    private static volatile long staticSyncStartedAt;
    private boolean helperBound;
    private final Handler watchdogHandler = new Handler(Looper.getMainLooper());
    private Runnable watchdogRunnable;
    private final List<TextView> syncButtons = new ArrayList<>();
    private final List<View> syncRows = new ArrayList<>();

    private static class Item {
        final String key; final int titleRes; final int descRes;
        Item(String k, int t, int d) { key = k; titleRes = t; descRes = d; }
    }

    // Marks and Performance are merged: they are different VTOP endpoints
    // (assessment-wise marks vs cumulative scores/GPA) but Performance is
    // built from Marks, so syncing one without the other leaves stale data.
    // Basic Details and More Data are merged into one combined row.
    private final Item[] items = {
            new Item(VTOPService.SYNC_ATTENDANCE, R.string.fs_attendance, R.string.fs_attendance_desc),
            new Item(VTOPService.SYNC_PERFORMANCE, R.string.fs_marks_performance, R.string.fs_marks_performance_desc),
            new Item(VTOPService.SYNC_EXAMS, R.string.fs_exams, R.string.fs_exams_desc),
            new Item(VTOPService.SYNC_GRADE_HISTORY, R.string.fs_grade_history, R.string.fs_grade_history_desc),
            new Item(VTOPService.SYNC_JOURNEY, R.string.fs_journey, R.string.fs_journey_desc),
            new Item(VTOPService.SYNC_BASIC_MORE, R.string.fs_basic_more, R.string.fs_basic_more_desc),
            new Item(VTOPService.SYNC_ACADEMIC_CALENDAR, R.string.fs_academic_calendar, R.string.fs_academic_calendar_desc),
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_fast_sync, container, false);
        View header = view.findViewById(R.id.linear_layout_header);
        content = view.findViewById(R.id.linear_layout_fast_sync);
        view.findViewById(R.id.image_button_back).setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());

        Bundle hide = new Bundle(); hide.putBoolean("isVisible", false);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", hide);

        getParentFragmentManager().setFragmentResultListener("customInsets2", this, (k, result) -> {
            header.setPaddingRelative(result.getInt("systemWindowInsetLeft"), result.getInt("systemWindowInsetTop"), result.getInt("systemWindowInsetRight"), 0);
            View scroll = view.findViewById(R.id.scroll_view_fast_sync);
            scroll.setPaddingRelative(result.getInt("systemWindowInsetLeft"), 0, result.getInt("systemWindowInsetRight"),
                    (int) (result.getInt("systemWindowInsetBottom") + 20 * getResources().getDisplayMetrics().density));
        });

        vtopHelper = new VTOPHelper(requireContext(), new VTOPHelper.Initiator() {
            @Override public void onLoading(boolean isLoading) {
                if (!isLoading) { staticSyncing = false; staticActiveKey = null; }
                setSyncing(isLoading);
            }
            @Override public void onForceSignOut() {
                if (!isAdded()) return;
                SettingsRepository.signOut(requireContext());
                startActivity(new Intent(requireContext(), LoginActivity.class));
                requireActivity().finish();
            }
            @Override public void onSemestersUpdated() {}
            @Override public void onComplete() {
                staticSyncing = false; staticActiveKey = null;
                setSyncing(false);
                if (isAdded()) {
                    Toast.makeText(requireContext(), R.string.sync_done, Toast.LENGTH_SHORT).show();
                    Bundle b = new Bundle(); getParentFragmentManager().setFragmentResult("getUnreadCount", b);
                }
            }
        });

        // Returning to this page while a background fast sync is still running:
        // re-bind so this instance receives the completion callback.
        if (staticSyncing) {
            bindHelper();
            scheduleWatchdog(staticActiveKey);
        }

        view.post(() -> applyBackground(view));
        render();
        return view;
    }

    private void applyBackground(View view) {
        Context c = view.getContext();
        view.setBackground(BackgroundImageHelper.createBackgroundDrawable(c, LiquidGlassAppearance.getBackgroundColor(c)));
    }

    private void render() {
        if (content == null) return;
        Context context = requireContext();
        content.removeAllViews();
        syncButtons.clear(); syncRows.clear();
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accent = LiquidGlassAppearance.getAccentColor(context);

        TextView subtitle = label(context, getString(R.string.fast_sync_subtitle), 13, textColor, false);
        content.addView(subtitle);

        for (Item item : items) {
            addSpacer(dp(10));
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackground(LiquidGlassAppearance.createGlassSurface(context));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            row.setLayoutParams(rowParams);
            syncRows.add(row);

            LinearLayout left = new LinearLayout(context);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            left.addView(label(context, getString(item.titleRes), 15, textColor, true));
            TextView desc = label(context, getString(item.descRes), 12, textColor, false);
            desc.setAlpha(0.65f);
            left.addView(desc);
            row.addView(left);

            TextView button = label(context, getString(R.string.sync_now), 13, textColor, true);
            button.setGravity(Gravity.CENTER);
            button.setPadding(dp(18), dp(9), dp(18), dp(9));
            LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            btnParams.setMarginStart(dp(12));
            button.setLayoutParams(btnParams);
            button.setClickable(true); button.setFocusable(true);
            LiquidGlassAppearance.applyAccentButton(context, button, button);
            button.setOnClickListener(v -> {
                if (staticSyncing && item.key.equals(staticActiveKey)) {
                    cancelSync();
                } else {
                    startFastSync(item.key);
                }
            });
            button.setEnabled(!staticSyncing);
            syncButtons.add(button);
            row.addView(button);
            content.addView(row);
        }

        addSpacer(dp(16));
        TextView note = label(context, getString(R.string.fs_note), 12, accent, false);
        content.addView(note);
        applyButtonStates();
    }

    private void startFastSync(String key) {
        if (staticSyncing || vtopHelper == null) return;
        staticSyncing = true;
        staticActiveKey = key;
        staticSyncStartedAt = System.currentTimeMillis();
        applyButtonStates();
        bindHelper();
        scheduleWatchdog(key);
        vtopHelper.startFastSync(key);
    }

    private static long timeoutFor(String key) {
        if (VTOPService.SYNC_ACADEMIC_CALENDAR.equals(key)) {
            return 240_000L; // month-by-month DOM scrape of the whole semester
        }
        if (VTOPService.SYNC_GRADE_HISTORY.equals(key) || VTOPService.SYNC_JOURNEY.equals(key)) {
            return 360_000L; // all-semester grade scrape is slow
        }
        if (VTOPService.SYNC_BASIC_MORE.equals(key)) {
            return 300_000L;
        }
        return 180_000L;
    }

    private void scheduleWatchdog(String key) {
        cancelWatchdog();
        if (key == null) return;
        long elapsed = staticSyncStartedAt > 0 ? System.currentTimeMillis() - staticSyncStartedAt : 0;
        long delay = Math.max(15_000L, timeoutFor(key) - elapsed);
        watchdogRunnable = () -> onSyncTimeout(key);
        watchdogHandler.postDelayed(watchdogRunnable, delay);
    }

    private void cancelWatchdog() {
        if (watchdogRunnable != null) {
            watchdogHandler.removeCallbacks(watchdogRunnable);
            watchdogRunnable = null;
        }
    }

    private void onSyncTimeout(String key) {
        watchdogRunnable = null;
        if (!staticSyncing || !key.equals(staticActiveKey)) return;
        stopSyncService();
        staticSyncing = false;
        staticActiveKey = null;
        helperBound = false;
        if (!isAdded()) return;
        applyButtonStates();
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.sync_timed_out_title)
                .setMessage(R.string.sync_timed_out_message)
                .setNegativeButton(R.string.cancel, (d, w) -> d.dismiss())
                .setPositiveButton(R.string.retry, (d, w) -> {
                    d.dismiss();
                    watchdogHandler.postDelayed(() -> {
                        if (isAdded() && !staticSyncing) startFastSync(key);
                    }, 700);
                })
                .create();
        dialog.show();
        LiquidGlassAppearance.applyToDialog(requireContext(), dialog);
    }

    private void cancelSync() {
        cancelWatchdog();
        staticSyncing = false;
        staticActiveKey = null;
        helperBound = false;
        stopSyncService();
        applyButtonStates();
        if (isAdded()) {
            Toast.makeText(requireContext(), R.string.sync_cancelled, Toast.LENGTH_SHORT).show();
        }
    }

    private void stopSyncService() {
        try {
            Intent intent = new Intent(requireContext(), VTOPService.class);
            intent.setAction("END_SERVICE_ACTION");
            requireContext().startService(intent);
        } catch (Exception ignored) {
        }
    }

    private void bindHelper() {
        if (vtopHelper != null && !helperBound) {
            helperBound = true;
            vtopHelper.bind();
        }
    }

    private void setSyncing(boolean loading) {
        if (!loading) {
            staticSyncing = false; staticActiveKey = null;
            cancelWatchdog();
        }
        if (!isAdded() || content == null) return;
        requireActivity().runOnUiThread(this::applyButtonStates);
    }

    /**
     * Only the row that was pressed shows "Syncing…". Every other row keeps
     * its "Sync" label but is disabled (dimmed) while a sync is running,
     * since only one fast sync can run at a time.
     */
    private void applyButtonStates() {
        if (content == null || !isAdded()) return;
        int count = Math.min(syncButtons.size(), items.length);
        for (int i = 0; i < count; ++i) {
            TextView b = syncButtons.get(i);
            boolean active = staticSyncing && items[i].key.equals(staticActiveKey);
            // Active row stays tappable so the user can cancel a stuck sync;
            // all other rows are disabled while a sync is running.
            b.setEnabled(!staticSyncing || active);
            b.setText(getString(active ? R.string.syncing : R.string.sync_now));
            b.setAlpha(!staticSyncing ? 1f : active ? 0.85f : 0.4f);
        }
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
        Bundle show = new Bundle(); show.putBoolean("isVisible", true);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", show);
        // Keep the service (and this binding) alive while a sync is running so
        // it continues in the background while the user browses the app, like
        // the global sync. On return, onCreateView re-binds to the same service.
        if (vtopHelper != null && !staticSyncing) {
            try { vtopHelper.unbind(); } catch (Exception ignored) {}
            helperBound = false;
            vtopHelper = null;
        }
        // Watchdog is rescheduled in onCreateView if the sync is still running
        // when the user returns; static state itself survives view destruction.
        cancelWatchdog();
        content = null;
    }

    private TextView label(Context c, String t, float s, int col, boolean b) {
        TextView tv = new TextView(c); tv.setText(t); tv.setTextSize(s); tv.setTextColor(col);
        if (b) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setPadding(0, dp(2), 0, dp(2)); return tv;
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private void addSpacer(int h){ View s=new View(requireContext()); s.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,h)); content.addView(s);}
}
