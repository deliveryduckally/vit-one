package tk.therealsuji.vtopchennai.fragments;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import org.json.JSONObject;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.BackgroundImageHelper;
import tk.therealsuji.vtopchennai.helpers.EventHubClient;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;

public class EventHubDetailFragment extends Fragment {
    private LinearLayout content;
    private TextView titleView;
    private String eventId = "";
    private String eventName = "";
    private boolean loading;
    private boolean failed;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_event_hub_detail, container, false);
        View header = view.findViewById(R.id.linear_layout_header);
        content = view.findViewById(R.id.linear_layout_event_hub_detail);
        titleView = view.findViewById(R.id.text_view_title);
        view.findViewById(R.id.image_button_back).setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());

        Bundle args = getArguments();
        if (args != null) {
            eventId = args.getString("event_id", "");
            eventName = args.getString("event_name", "");
        }
        if (!eventName.isEmpty()) titleView.setText(eventName);

        Bundle hide = new Bundle(); hide.putBoolean("isVisible", false);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", hide);

        getParentFragmentManager().setFragmentResultListener("customInsets2", this, (k, result) -> {
            header.setPaddingRelative(result.getInt("systemWindowInsetLeft"), result.getInt("systemWindowInsetTop"), result.getInt("systemWindowInsetRight"), 0);
            View scroll = view.findViewById(R.id.scroll_view_event_hub_detail);
            scroll.setPaddingRelative(result.getInt("systemWindowInsetLeft"), 0, result.getInt("systemWindowInsetRight"),
                    (int) (result.getInt("systemWindowInsetBottom") + 20 * getResources().getDisplayMetrics().density));
        });

        view.post(() -> {
            Context c = view.getContext();
            view.setBackground(BackgroundImageHelper.createBackgroundDrawable(c, LiquidGlassAppearance.getBackgroundColor(c)));
        });
        renderLoading();
        fetchPreview();
        return view;
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
        Bundle show = new Bundle(); show.putBoolean("isVisible", true);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", show);
        content = null;
    }

    private void fetchPreview() {
        if (loading || eventId.isEmpty()) return;
        loading = true;
        failed = false;
        Context appContext = requireContext().getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            JSONObject preview = null;
            Bitmap poster = null;
            Exception error = null;
            try {
                preview = EventHubClient.fetchPreview(appContext, eventId);
                // Poster is fetched only now (event opened), never in the
                // daily list sync.
                poster = EventHubClient.fetchEventPoster(appContext, eventId);
            } catch (Exception e) {
                error = e;
            }
            JSONObject result = preview;
            Bitmap posterBitmap = poster;
            boolean isError = error != null;
            main.post(() -> {
                loading = false;
                if (!isAdded() || content == null) return;
                if (isError || result == null) {
                    failed = true;
                    renderError();
                } else {
                    renderPreview(result, posterBitmap);
                }
            });
        }).start();
    }

    private void renderLoading() {
        if (content == null) return;
        Context context = requireContext();
        content.removeAllViews();
        LinearLayout card = box(context);
        card.addView(label(context, getString(R.string.event_hub_syncing), 14,
                LiquidGlassAppearance.getTextColor(context), false));
        content.addView(card);
    }

    private void renderError() {
        if (content == null || !isAdded()) return;
        Context context = requireContext();
        content.removeAllViews();
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accent = LiquidGlassAppearance.getAccentColor(context);
        LinearLayout card = box(context);
        card.addView(label(context, getString(R.string.event_hub_load_failed), 13, textColor, false));
        TextView retry = label(context, getString(R.string.retry), 14, accent, true);
        retry.setPadding(0, dp(8), 0, dp(4));
        retry.setClickable(true); retry.setFocusable(true);
        retry.setOnClickListener(v -> {
            renderLoading();
            fetchPreview();
        });
        card.addView(retry);
        content.addView(card);
    }

    private void renderPreview(JSONObject preview, @Nullable Bitmap poster) {
        if (content == null || !isAdded()) return;
        Context context = requireContext();
        content.removeAllViews();
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accent = LiquidGlassAppearance.getAccentColor(context);

        String name = preview.optString("name", eventName);
        if (!name.isEmpty()) titleView.setText(name);

        LinearLayout main = box(context);
        if (poster != null) {
            ImageView posterView = new ImageView(context);
            posterView.setImageBitmap(poster);
            posterView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            posterView.setContentDescription(name);
            // Height follows this poster's own aspect ratio (posters vary a
            // lot between events), clamped so very tall/wide art stays sane.
            int availableWidth = getResources().getDisplayMetrics().widthPixels - dp(60);
            float aspect = poster.getWidth() > 0
                    ? poster.getHeight() / (float) poster.getWidth() : 0.6f;
            int posterHeight = (int) (availableWidth * aspect);
            posterHeight = Math.max(dp(150), Math.min(dp(480), posterHeight));
            LinearLayout.LayoutParams posterParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, posterHeight);
            posterParams.setMargins(0, 0, 0, dp(14));
            posterView.setLayoutParams(posterParams);
            posterView.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
                }
            });
            posterView.setClipToOutline(true);
            main.addView(posterView);
        }
        main.addView(label(context, name, 20, textColor, true));
        String club = preview.optString("club", "");
        if (!club.isEmpty()) {
            main.addView(label(context, getString(R.string.event_conducted_by) + " " + club, 13, accent, true));
        }
        String description = preview.optString("description", "");
        if (!description.isEmpty()) {
            addSpacer(dp(6));
            main.addView(label(context, description, 14, textColor, false));
        }
        content.addView(main);

        LinearLayout details = box(context);
        addRow(details, context, getString(R.string.event_date_label),
                tk.therealsuji.vtopchennai.helpers.EventHubStore.formatEventDate(preview.optString("date", "")), textColor, accent);
        addRow(details, context, getString(R.string.event_time_label), preview.optString("time", ""), textColor, accent);
        addRow(details, context, getString(R.string.event_venue_label), preview.optString("venue", ""), textColor, accent);
        addRow(details, context, getString(R.string.participants),
                preview.optString("participants", ""), textColor, accent);
        content.addView(details);

        // Register: do NOT register in-app. Opens this event's EventHub
        // preview page in the user's browser to complete registration there.
        TextView registerButton = label(context, getString(R.string.register_on_eventhub), 15,
                LiquidGlassAppearance.getOnAccentColor(context), true);
        registerButton.setGravity(Gravity.CENTER);
        registerButton.setPadding(dp(16), dp(15), dp(16), dp(15));
        LinearLayout.LayoutParams registerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        registerParams.setMargins(0, 0, 0, dp(10));
        registerButton.setLayoutParams(registerParams);
        registerButton.setClickable(true); registerButton.setFocusable(true);
        LiquidGlassAppearance.applyAccentButton(context, registerButton, registerButton);
        registerButton.setOnClickListener(v -> openRegistration());
        content.addView(registerButton);

        content.addView(label(context, getString(R.string.register_redirect_note), 12, textColor, false));
    }

    private void openRegistration() {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW,
                    Uri.parse(EventHubClient.eventPreviewUrl(eventId)));
            startActivity(intent);
        } catch (Exception e) {
            if (isAdded()) {
                Toast.makeText(requireContext(), R.string.event_hub_load_failed, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void addRow(LinearLayout parent, Context context, String key, String value, int textColor, int accent) {
        if (value == null || value.trim().isEmpty()) return;
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView keyView = label(context, key, 12, textColor, false);
        keyView.setAlpha(0.6f);
        keyView.setLayoutParams(new LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(keyView);
        TextView valueView = label(context, value.trim(), 14, textColor, true);
        valueView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(valueView);
        parent.addView(row);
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
