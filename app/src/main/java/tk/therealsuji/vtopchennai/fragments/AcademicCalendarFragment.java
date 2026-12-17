package tk.therealsuji.vtopchennai.fragments;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.AcademicCalendarScraper;
import tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore;
import tk.therealsuji.vtopchennai.helpers.BackgroundImageHelper;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;

/**
 * Academic Calendar — month-at-a-glance grid:
 *  - green dot = instructional day (classes), red dot = holiday / no classes
 *  - selection is a whole week row; selecting it sets the week Home shows
 *    for this app session (viewing only — a fresh app open starts from the
 *    current week/month again)
 *  - no per-day schedule here; Home carries the actual classes
 */
public class AcademicCalendarFragment extends Fragment {
    private LinearLayout content;
    private Calendar displayedMonth; // any day in the displayed month
    private boolean fetching;

    private static Calendar startOfDay(Calendar c) {
        Calendar copy = (Calendar) c.clone();
        copy.set(Calendar.HOUR_OF_DAY, 0);
        copy.set(Calendar.MINUTE, 0);
        copy.set(Calendar.SECOND, 0);
        copy.set(Calendar.MILLISECOND, 0);
        return copy;
    }

    private static Calendar sundayOf(Calendar date) {
        Calendar sunday = startOfDay(date);
        sunday.add(Calendar.DAY_OF_YEAR, -(sunday.get(Calendar.DAY_OF_WEEK) - 1));
        return sunday;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        displayedMonth = startOfDay(AcademicCalendarStore.getViewedWeekSunday());
        View view = inflater.inflate(R.layout.fragment_academic_calendar, container, false);
        View header = view.findViewById(R.id.linear_layout_header);
        content = view.findViewById(R.id.linear_layout_academic_calendar);
        view.findViewById(R.id.image_button_back).setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());

        Bundle hide = new Bundle(); hide.putBoolean("isVisible", false);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", hide);

        getParentFragmentManager().setFragmentResultListener("customInsets2", this, (k, result) -> {
            header.setPaddingRelative(result.getInt("systemWindowInsetLeft"), result.getInt("systemWindowInsetTop"), result.getInt("systemWindowInsetRight"), 0);
            View scroll = view.findViewById(R.id.scroll_view_academic_calendar);
            scroll.setPaddingRelative(result.getInt("systemWindowInsetLeft"), 0, result.getInt("systemWindowInsetRight"),
                    (int) (result.getInt("systemWindowInsetBottom") + 20 * getResources().getDisplayMetrics().density));
        });

        view.post(() -> {
            Context c = view.getContext();
            view.setBackground(BackgroundImageHelper.createBackgroundDrawable(c, LiquidGlassAppearance.getBackgroundColor(c)));
        });
        render();
        maybeFetchDisplayedMonth();
        return view;
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
        Bundle show = new Bundle(); show.putBoolean("isVisible", true);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", show);
        // Tell Home to apply the week selected here. This fragment is added
        // as an overlay, so Home stays RESUMED underneath and its onResume
        // never fires when we pop — without this broadcast Home would keep
        // showing its previous week. Fires for both the back button and
        // system Back, since both destroy this view.
        Bundle changed = new Bundle();
        getParentFragmentManager().setFragmentResult("academicCalendarWeekChanged", changed);
        content = null;
    }

    private void maybeFetchDisplayedMonth() {
        if (fetching || !isAdded()) return;
        Context context = requireContext();
        boolean hasMonth = AcademicCalendarStore.hasMonth(context,
                displayedMonth.get(Calendar.YEAR), displayedMonth.get(Calendar.MONTH) + 1);
        if (hasMonth && !isWrongSemesterCache(context)) return;
        fetching = true;
        AcademicCalendarScraper.fetch(requireActivity(), result -> {
            fetching = false;
            if (isAdded() && content != null) render();
        });
    }

    private boolean isWrongSemesterCache(Context context) {
        try {
            JSONObject store = AcademicCalendarStore.read(context);
            String stored = store.optString("semesterName", "");
            String preferred = SettingsRepository.getSharedPreferences(context).getString("semester", "");
            if (stored.isEmpty() || preferred.isEmpty()) return false;
            java.util.function.Function<String, String> norm = s -> s.toLowerCase(Locale.ROOT)
                    .replaceAll("\\([^)]*\\)", " ").replaceAll("-\\s*chn\\b", " ")
                    .replaceAll("\\s+", " ").trim();
            boolean normDiffers = !norm.apply(stored).equals(norm.apply(preferred));
            boolean industryMismatch = norm.apply(stored).equals(norm.apply(preferred))
                    && stored.toLowerCase(Locale.ROOT).contains("(industry)")
                    && !preferred.toLowerCase(Locale.ROOT).contains("(industry)");
            return normDiffers || industryMismatch;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void render() {
        if (content == null || !isAdded()) return;
        Context context = requireContext();
        content.removeAllViews();
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accent = LiquidGlassAppearance.getAccentColor(context);

        content.addView(controlsRow(context, textColor));
        addSpacer(dp(10));

        LinearLayout card = box(context);
        card.addView(weekdayHeader(context, textColor));
        card.addView(monthGrid(context, accent, textColor));
        content.addView(card);

        if (fetching) {
            TextView status = label(context, getString(R.string.calendar_syncing), 12, accent, false);
            content.addView(status);
        } else if (!AcademicCalendarStore.hasMonth(context,
                displayedMonth.get(Calendar.YEAR), displayedMonth.get(Calendar.MONTH) + 1)) {
            TextView status = label(context, getString(R.string.calendar_no_data), 12, textColor, false);
            content.addView(status);
        }
    }

    private View controlsRow(Context context, int textColor) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView prev = navButton(context, "‹", textColor);
        prev.setOnClickListener(v -> shiftMonth(-1));
        row.addView(prev);

        TextView monthButton = label(context,
                new SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(displayedMonth.getTime()) + "  ⌄",
                17, textColor, true);
        monthButton.setGravity(Gravity.CENTER);
        monthButton.setPadding(dp(8), dp(10), dp(8), dp(10));
        monthButton.setClickable(true); monthButton.setFocusable(true);
        monthButton.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        monthButton.setOnClickListener(v -> showMonthPicker(context));
        row.addView(monthButton);

        TextView next = navButton(context, "›", textColor);
        next.setOnClickListener(v -> shiftMonth(1));
        row.addView(next);
        return row;
    }

    private TextView navButton(Context context, String text, int color) {
        TextView button = label(context, text, 26, color, true);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(14), dp(6), dp(14), dp(6));
        button.setClickable(true); button.setFocusable(true);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT));
        return button;
    }

    private void shiftMonth(int months) {
        displayedMonth.set(Calendar.DAY_OF_MONTH, 1);
        displayedMonth.add(Calendar.MONTH, months);
        AcademicCalendarStore.setViewedWeekSunday(sundayOf(displayedMonth));
        render();
        maybeFetchDisplayedMonth();
    }

    private void showMonthPicker(Context context) {
        JSONArray keys = AcademicCalendarStore.sortedMonthKeys(context);
        List<String> labels = new ArrayList<>();
        List<String> monthKeys = new ArrayList<>();
        if (keys != null) {
            for (int i = 0; i < keys.length(); ++i) {
                String key = keys.optString(i, "");
                String[] parts = key.split("-");
                if (parts.length == 2) {
                    try {
                        Calendar c = Calendar.getInstance();
                        c.set(Calendar.YEAR, Integer.parseInt(parts[0]));
                        c.set(Calendar.MONTH, Integer.parseInt(parts[1]) - 1);
                        c.set(Calendar.DAY_OF_MONTH, 1);
                        labels.add(new SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(c.getTime()));
                        monthKeys.add(key);
                    } catch (Exception ignored) { }
                }
            }
        }
        if (labels.isEmpty()) {
            labels.add(new SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(displayedMonth.getTime()));
            monthKeys.add(AcademicCalendarStore.monthKey(displayedMonth.get(Calendar.YEAR), displayedMonth.get(Calendar.MONTH) + 1));
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.calendar_select_month)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String[] parts = monthKeys.get(which).split("-");
                    try {
                        Calendar target = Calendar.getInstance();
                        target.set(Calendar.YEAR, Integer.parseInt(parts[0]));
                        target.set(Calendar.MONTH, Integer.parseInt(parts[1]) - 1);
                        target.set(Calendar.DAY_OF_MONTH, 1);
                        displayedMonth = startOfDay(target);
                        AcademicCalendarStore.setViewedWeekSunday(sundayOf(displayedMonth));
                        render();
                        maybeFetchDisplayedMonth();
                    } catch (Exception ignored) { }
                })
                .create();
        dialog.show();
        LiquidGlassAppearance.applyToDialog(context, dialog);
    }

    private View weekdayHeader(Context context, int textColor) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
        for (String name : names) {
            TextView tv = label(context, name, 12, textColor, true);
            tv.setAlpha(0.65f);
            tv.setGravity(Gravity.CENTER);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tv);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(4), 0, dp(8));
        row.setLayoutParams(params);
        return row;
    }

    private View monthGrid(Context context, int accent, int textColor) {
        LinearLayout grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);

        Calendar firstOfMonth = (Calendar) displayedMonth.clone();
        firstOfMonth.set(Calendar.DAY_OF_MONTH, 1);
        Calendar cursor = sundayOf(firstOfMonth);
        Calendar selectedSunday = AcademicCalendarStore.getViewedWeekSunday();
        Calendar today = startOfDay(Calendar.getInstance());
        int year = displayedMonth.get(Calendar.YEAR);
        int month = displayedMonth.get(Calendar.MONTH);

        int weeks = 0;
        while (weeks < 6) {
            Calendar rowSunday = (Calendar) cursor.clone();
            boolean rowInMonth = rowSunday.get(Calendar.MONTH) == month
                    || cursor.get(Calendar.MONTH) == month;
            // Stop once a row starts entirely in the next month.
            if (rowSunday.get(Calendar.MONTH) != month && weeks > 0
                    && rowSunday.after(firstOfMonth)) {
                // still render the row containing the 1st's week (weeks==0 case)
                if (weeks > 0 && rowSunday.get(Calendar.MONTH) != month) break;
            }
            if (!rowInMonth && weeks > 0) break;

            boolean selectedRow = sameDay(rowSunday, selectedSunday);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(3), 0, dp(3));
            if (selectedRow) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(accent);
                bg.setCornerRadius(dp(16));
                row.setBackground(bg);
            }

            for (int i = 0; i < 7; ++i) {
                Calendar date = (Calendar) rowSunday.clone();
                date.add(Calendar.DAY_OF_YEAR, i);
                View cell = dateCell(context, date, year, month, selectedRow, sameDay(date, today), accent, textColor);
                row.addView(cell);
            }
            grid.addView(row);
            cursor.add(Calendar.WEEK_OF_YEAR, 1);
            weeks++;
            if (cursor.get(Calendar.YEAR) != year && cursor.get(Calendar.MONTH) == month) {
                // year boundary handled by Calendar arithmetic; keep looping by month check above
            }
        }
        return grid;
    }

    private View dateCell(Context context, Calendar date, int displayYear, int displayMonth,
                          boolean rowSelected, boolean isToday, int accent, int textColor) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(0, dp(7), 0, dp(7));
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (date.get(Calendar.MONTH) != displayMonth || date.get(Calendar.YEAR) != displayYear) {
            return cell;
        }

        JSONObject entry = AcademicCalendarStore.entryForDate(context,
                date.get(Calendar.YEAR), date.get(Calendar.MONTH) + 1, date.get(Calendar.DAY_OF_MONTH));
        // Green dot = instructional day (classes), red dot = holiday /
        // no classes. Dates without calendar text (not synced yet, or a
        // blank cell) get no dot at all.
        boolean hasText = AcademicCalendarStore.hasText(entry);
        boolean instructional = AcademicCalendarStore.isInstructional(entry);

        int numberColor = rowSelected ? LiquidGlassAppearance.getOnAccentColor(context)
                : isToday ? accent : textColor;
        TextView number = label(context, String.valueOf(date.get(Calendar.DAY_OF_MONTH)), 16, numberColor, true);
        // Exempted in LiquidGlassAppearance.applyToViewTreeRecursive so the
        // today/selected colors set here survive the initial theme pass
        // (which otherwise recolors every TextView after onCreateView).
        number.setId(R.id.calendar_day_number);
        number.setGravity(Gravity.CENTER);
        if (isToday && !rowSelected) number.setTypeface(number.getTypeface(), android.graphics.Typeface.BOLD);
        cell.addView(number);

        // Dots keep their green/red meaning on every row, including the
        // selected week (whose accent background previously turned them
        // white). A soft dark shadow keeps them readable on that background.
        TextView dot = label(context, hasText ? "●" : " ", 8,
                instructional ? Color.rgb(63, 185, 80) : Color.rgb(248, 81, 73), false);
        dot.setId(R.id.calendar_day_dot);
        dot.setShadowLayer(3f, 0f, 0f, Color.argb(160, 0, 0, 0));
        dot.setGravity(Gravity.CENTER);
        cell.addView(dot);

        Calendar tappedSunday = sundayOf(date);
        cell.setClickable(true); cell.setFocusable(true);
        cell.setOnClickListener(v -> {
            // Selecting a week stretch returns straight to Home (which
            // applies it via the academicCalendarWeekChanged broadcast in
            // onDestroyView) instead of lingering on this screen.
            AcademicCalendarStore.setViewedWeekSunday(tappedSunday);
            requireActivity().getSupportFragmentManager().popBackStack();
        });
        return cell;
    }

    private boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private LinearLayout box(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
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
