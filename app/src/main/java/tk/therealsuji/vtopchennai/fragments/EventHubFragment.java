package tk.therealsuji.vtopchennai.fragments;

import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.BackgroundImageHelper;
import tk.therealsuji.vtopchennai.helpers.EventHubStore;
import tk.therealsuji.vtopchennai.helpers.EventHubSync;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;

public class EventHubFragment extends Fragment {
    private LinearLayout content;
    private final Runnable updatedListener = () -> {
        if (isAdded() && content != null) render();
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_event_hub, container, false);
        View header = view.findViewById(R.id.linear_layout_header);
        content = view.findViewById(R.id.linear_layout_event_hub);
        view.findViewById(R.id.image_button_back).setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());

        Bundle hide = new Bundle(); hide.putBoolean("isVisible", false);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", hide);

        getParentFragmentManager().setFragmentResultListener("customInsets2", this, (k, result) -> {
            header.setPaddingRelative(result.getInt("systemWindowInsetLeft"), result.getInt("systemWindowInsetTop"), result.getInt("systemWindowInsetRight"), 0);
            View scroll = view.findViewById(R.id.scroll_view_event_hub);
            scroll.setPaddingRelative(result.getInt("systemWindowInsetLeft"), 0, result.getInt("systemWindowInsetRight"),
                    (int) (result.getInt("systemWindowInsetBottom") + 20 * getResources().getDisplayMetrics().density));
        });

        view.post(() -> {
            Context c = view.getContext();
            view.setBackground(BackgroundImageHelper.createBackgroundDrawable(c, LiquidGlassAppearance.getBackgroundColor(c)));
        });
        EventHubSync.setUpdatedListener(updatedListener);
        render();
        return view;
    }

    @Override public void onResume() {
        super.onResume();
        if (content != null) render();
        // Daily-on-open refresh also applies when landing on this page.
        EventHubSync.maybeSync(requireContext());
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
        EventHubSync.setUpdatedListener(null);
        Bundle show = new Bundle(); show.putBoolean("isVisible", true);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", show);
        content = null;
    }

    private void render() {
        if (content == null || !isAdded()) return;
        Context context = requireContext();
        content.removeAllViews();
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accent = LiquidGlassAppearance.getAccentColor(context);

        JSONObject store = EventHubStore.read(context);
        JSONArray events = store.optJSONArray("events");
        long fetchedAt = store.optLong("fetchedAt", 0);

        // Header row: count / updated label + manual refresh
        LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout metaCol = new LinearLayout(context);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        metaCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        int count = events == null ? 0 : events.length();
        metaCol.addView(label(context, getString(R.string.event_hub_events, count), 16, textColor, true));
        if (fetchedAt > 0) {
            metaCol.addView(label(context, getString(R.string.event_hub_updated_on,
                    EventHubStore.todayLabel(fetchedAt)), 12, textColor, false));
        }
        metaRow.addView(metaCol);

        boolean refreshing = EventHubSync.isRunning();
        TextView refresh = label(context, refreshing
                ? getString(R.string.event_hub_syncing) : getString(R.string.event_hub_refresh), 13,
                LiquidGlassAppearance.getOnAccentColor(context), true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setPadding(dp(18), dp(9), dp(18), dp(9));
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        refreshParams.setMarginStart(dp(12));
        refresh.setLayoutParams(refreshParams);
        refresh.setClickable(true); refresh.setFocusable(true);
        LiquidGlassAppearance.applyAccentButton(context, refresh, refresh);
        refresh.setEnabled(!refreshing);
        refresh.setAlpha(refreshing ? 0.55f : 1f);
        refresh.setOnClickListener(v -> {
            EventHubSync.forceSync(context);
            render();
        });
        metaRow.addView(refresh);
        content.addView(metaRow);
        addSpacer(dp(10));

        if (events == null || events.length() == 0) {
            LinearLayout empty = box(context);
            empty.addView(label(context, getString(R.string.event_hub_empty), 13, textColor, false));
            TextView retry = label(context, getString(R.string.retry), 14, accent, true);
            retry.setPadding(0, dp(8), 0, dp(4));
            retry.setClickable(true); retry.setFocusable(true);
            retry.setOnClickListener(v -> {
                EventHubSync.forceSync(context);
                render();
            });
            empty.addView(retry);
            content.addView(empty);
            return;
        }

        for (int i = 0; i < events.length(); ++i) {
            JSONObject event = events.optJSONObject(i);
            if (event == null) continue;
            content.addView(eventCard(context, event, accent, textColor));
        }
    }

    private View eventCard(Context context, JSONObject event, int accent, int textColor) {
        LinearLayout card = box(context);
        card.setClickable(true); card.setFocusable(true);
        String id = event.optString("id", "");
        String name = event.optString("name", "");
        card.setOnClickListener(v -> {
            if (!id.isEmpty()) {
                SettingsRepository.openEventHubDetailFragment(requireActivity(), id, name);
            }
        });

        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView nameView = label(context, name, 15, textColor, true);
        nameView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(nameView);
        head.addView(label(context, "›", 20, textColor, true));
        card.addView(head);

        String date = EventHubStore.formatEventDate(event.optString("date", ""));
        String venue = event.optString("venue", "");
        StringBuilder line = new StringBuilder();
        if (!date.isEmpty()) line.append(date);
        if (!venue.isEmpty()) {
            if (line.length() > 0) line.append("  ·  ");
            line.append(venue);
        }
        if (line.length() > 0) card.addView(label(context, line.toString(), 12, textColor, false));

        String fee = event.optString("fee", "");
        int teamMin = event.optInt("teamMin", 1);
        int teamMax = event.optInt("teamMax", 1);
        String audience = event.optString("audience", "");
        StringBuilder meta = new StringBuilder();
        if (!fee.isEmpty()) meta.append(fee);
        appendMeta(meta, teamMin == teamMax
                ? String.format(Locale.getDefault(), "%d member", teamMin)
                : String.format(Locale.getDefault(), "%d–%d members", teamMin, teamMax));
        if (!audience.isEmpty()) appendMeta(meta, audience);
        TextView metaView = label(context, meta.toString(), 12, accent, true);
        card.addView(metaView);
        return card;
    }

    private void appendMeta(StringBuilder meta, String part) {
        if (meta.length() > 0) meta.append("  ·  ");
        meta.append(part);
    }

    private LinearLayout box(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(12)); box.setLayoutParams(lp);
        return box;
    }

    private void addSpacer(int h) {
        View s = new View(requireContext());
        s.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        content.addView(s);
    }

    private TextView label(Context c, String t, float s, int col, boolean b) {
        TextView tv = new TextView(c); tv.setText(t); tv.setTextSize(s); tv.setTextColor(col);
        if (b) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setPadding(0, dp(2), 0, dp(2)); return tv;
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
}
