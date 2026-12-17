package tk.therealsuji.vtopchennai.fragments;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.BackgroundImageHelper;
import tk.therealsuji.vtopchennai.helpers.GradeHistoryScraper;
import tk.therealsuji.vtopchennai.helpers.GradeHistoryStore;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;
import tk.therealsuji.vtopchennai.models.GradeHistoryCourse;
import tk.therealsuji.vtopchennai.models.GradeHistoryResult;

/**
 * Academic Journey — designed in this app's glass style (not a copy of any
 * reference layout): a compact summary strip, horizontal grade bars, and
 * grouped semester / curriculum / basket lists with hairline dividers.
 */
public class AcademicJourneyFragment extends Fragment {
    private LinearLayout content;

    private static class SemInfo { String name = ""; double gpa; int courses; double credits; }
    private static class CatInfo { String name = ""; double earned, progress, required; }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_academic_journey, container, false);
        View header = view.findViewById(R.id.linear_layout_header);
        content = view.findViewById(R.id.linear_layout_academic_journey);
        view.findViewById(R.id.image_button_back).setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());

        Bundle hide = new Bundle(); hide.putBoolean("isVisible", false);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", hide);

        getParentFragmentManager().setFragmentResultListener("customInsets2", this, (k, result) -> {
            header.setPaddingRelative(result.getInt("systemWindowInsetLeft"), result.getInt("systemWindowInsetTop"), result.getInt("systemWindowInsetRight"), 0);
            View scroll = view.findViewById(R.id.scroll_view_academic_journey);
            scroll.setPaddingRelative(result.getInt("systemWindowInsetLeft"), 0, result.getInt("systemWindowInsetRight"),
                    (int) (result.getInt("systemWindowInsetBottom") + 20 * getResources().getDisplayMetrics().density));
        });

        view.post(() -> {
            Context c = view.getContext();
            view.setBackground(BackgroundImageHelper.createBackgroundDrawable(c, LiquidGlassAppearance.getBackgroundColor(c)));
        });
        render();
        return view;
    }

    @Override public void onResume() { super.onResume(); if (content != null) render(); }

    @Override public void onDestroyView() {
        super.onDestroyView();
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

        SharedPreferences prefs = SettingsRepository.getSharedPreferences(context);
        double cgpa = prefs.getFloat("cgpa", 0f);
        double earnedCredits = prefs.getFloat("totalCredits", 0f);

        List<SemInfo> semesters = new ArrayList<>();
        java.util.Map<String, Integer> dist = new java.util.LinkedHashMap<>();
        for (String g : Arrays.asList("S", "A", "B", "C", "D", "E", "F", "P")) dist.put(g, 0);
        int totalCourses = 0, passCourses = 0;

        JSONObject store = GradeHistoryStore.read(context);
        JSONObject scans = store.optJSONObject("scans");
        if (scans != null) {
            List<String> ids = new ArrayList<>();
            JSONArray listed = store.optJSONArray("semesters");
            if (listed != null && listed.length() > 0) {
                for (int i = 0; i < listed.length(); ++i) {
                    JSONObject o = listed.optJSONObject(i);
                    if (o != null) ids.add(o.optString("id", ""));
                }
            }
            if (ids.isEmpty()) {
                java.util.Iterator<String> keys = scans.keys();
                while (keys.hasNext()) ids.add(keys.next());
            }
            for (String id : ids) {
                JSONObject scan = scans.optJSONObject(id);
                if (scan == null || scan.isNull("gpa")) continue;
                GradeHistoryResult r = GradeHistoryScraper.parseResult(scan);
                SemInfo s = new SemInfo();
                s.name = r.semesterName.isEmpty() ? id : r.semesterName;
                s.gpa = r.gpa == null ? 0 : r.gpa;
                s.courses = r.courses.size();
                for (GradeHistoryCourse c : r.courses) {
                    s.credits += c.creditC;
                    String g = c.grade == null ? "" : c.grade.trim().toUpperCase(Locale.ROOT);
                    if (dist.containsKey(g)) dist.put(g, dist.get(g) + 1);
                    totalCourses++;
                    if (Arrays.asList("S", "A", "B", "C", "D", "E", "P").contains(g)) passCourses++;
                }
                semesters.add(s);
            }
        }

        JSONObject journey = null;
        try { journey = new JSONObject(prefs.getString("academicJourneyData", "{}")); } catch (Exception ignored) {}
        List<CatInfo> curriculum = parseCats(journey == null ? null : journey.optJSONArray("curriculum"));
        List<CatInfo> basket = parseCats(journey == null ? null : journey.optJSONArray("basket"));

        // Overall totals count only graded curriculum categories: *-marked /
        // non-graded categories and basket credits are excluded (162-11=151
        // required, 102-9=93 earned for the reference regulation).
        double totalRequired = 0, countedEarned = 0;
        for (CatInfo c : curriculum) {
            if (isNotCounted(c)) continue;
            totalRequired += c.required;
            countedEarned += c.earned;
        }
        if (totalRequired > 0) {
            earnedCredits = countedEarned;
        } else if (journey != null && journey.optDouble("countedEarned", 0) > 0) {
            earnedCredits = journey.optDouble("countedEarned", 0);
            totalRequired = journey.optDouble("totalRequired", 0);
        }
        if (cgpa <= 0 && !semesters.isEmpty()) {
            double w = 0, sum = 0;
            for (SemInfo s : semesters) { if (s.credits > 0) { sum += s.gpa * s.credits; w += s.credits; } }
            if (w > 0) cgpa = sum / w;
        }
        double percent = totalRequired > 0 ? Math.min(100, earnedCredits * 100.0 / totalRequired) : 0;
        double passRate = totalCourses > 0 ? passCourses * 100.0 / totalCourses : 0;

        content.addView(summaryStrip(context, cgpa, earnedCredits, totalRequired, percent,
                totalCourses, passRate, semesters.size(), accent, textColor));

        if (totalCourses > 0) {
            content.addView(sectionTitle(context, getString(R.string.grade_distribution), textColor));
            LinearLayout distCard = groupedCard(context);
            distCard.addView(distributionView(context, dist, accent, textColor));
            content.addView(distCard);
        }

        if (!semesters.isEmpty()) {
            content.addView(sectionTitle(context, getString(R.string.semester_performance), textColor));
            LinearLayout semCard = groupedCard(context);
            for (int i = 0; i < semesters.size(); ++i) {
                if (i > 0) semCard.addView(hairline(context));
                semCard.addView(semesterRow(context, semesters.get(i), accent, textColor));
            }
            content.addView(semCard);
        }

        if (!curriculum.isEmpty()) {
            content.addView(sectionTitle(context, getString(R.string.curriculum_details), textColor));
            content.addView(categoryGroup(context, curriculum, accent, textColor));
            boolean starred = false;
            for (CatInfo c : curriculum) if (isNotCounted(c)) starred = true;
            if (starred) content.addView(label(context, getString(R.string.not_counted_in_cgpa_note), 12, textColor, false));
        }

        if (!basket.isEmpty()) {
            content.addView(sectionTitle(context, getString(R.string.basket_details), textColor));
            content.addView(categoryGroup(context, basket, accent, textColor));
        }

        if (semesters.isEmpty() && curriculum.isEmpty() && cgpa <= 0) {
            LinearLayout empty = box(context);
            empty.addView(label(context, getString(R.string.journey_sync_required), 13, textColor, false));
            content.addView(empty);
        }
    }

    // ---------- Summary strip ----------

    private View summaryStrip(Context context, double cgpa, double earned, double required, double percent,
                              int totalCourses, double passRate, int semCount, int accent, int textColor) {
        LinearLayout card = box(context);
        // A little extra breathing room inside the first (summary) box.
        card.setPadding(dp(20), dp(18), dp(20), dp(18));

        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.BOTTOM);

        LinearLayout cgpaCol = new LinearLayout(context);
        cgpaCol.setOrientation(LinearLayout.VERTICAL);
        cgpaCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout cgpaRow = new LinearLayout(context); cgpaRow.setGravity(Gravity.BOTTOM);
        cgpaRow.addView(label(context, String.format(Locale.getDefault(), "%.2f", cgpa), 34, accent, true));
        TextView out = label(context, " /10", 15, textColor, false); out.setAlpha(0.55f); cgpaRow.addView(out);
        cgpaCol.addView(cgpaRow);
        cgpaCol.addView(label(context, getString(R.string.cumulative_gpa), 11, textColor, false));
        top.addView(cgpaCol);

        LinearLayout creditsCol = new LinearLayout(context);
        creditsCol.setOrientation(LinearLayout.VERTICAL);
        creditsCol.setGravity(Gravity.END);
        creditsCol.addView(label(context, required > 0
                        ? String.format(Locale.getDefault(), "%.1f / %.1f", earned, required)
                        : String.format(Locale.getDefault(), "%.1f", earned), 20, textColor, true));
        creditsCol.addView(label(context, getString(R.string.credits_earned), 11, textColor, false));
        top.addView(creditsCol);
        card.addView(top);

        View progressBar = thinBar(context, percent);
        LinearLayout.LayoutParams barParams = (LinearLayout.LayoutParams) progressBar.getLayoutParams();
        barParams.setMargins(0, dp(10), 0, dp(10));
        progressBar.setLayoutParams(barParams);
        card.addView(progressBar);
        LinearLayout pctRow = new LinearLayout(context);
        TextView pctLabel = label(context, required > 0
                ? String.format(Locale.getDefault(), "%.0f%% of degree credits", percent)
                : getString(R.string.complete), 12, textColor, false);
        pctLabel.setAlpha(0.7f);
        pctLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pctRow.addView(pctLabel);
        pctRow.addView(label(context, String.format(Locale.getDefault(), "%.0f%%", passRate) + " · " + getString(R.string.pass_rate), 12, textColor, false));
        card.addView(pctRow);

        View divider = hairline(context);
        LinearLayout.LayoutParams dividerParams = (LinearLayout.LayoutParams) divider.getLayoutParams();
        dividerParams.setMargins(0, dp(10), 0, dp(2));
        divider.setLayoutParams(dividerParams);
        card.addView(divider);
        LinearLayout stats = new LinearLayout(context);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(10), 0, 0);
        stats.addView(statCol(context, getString(R.string.total_courses), String.valueOf(totalCourses), textColor));
        stats.addView(statCol(context, getString(R.string.semester_performance), String.valueOf(semCount), textColor));
        stats.addView(statCol(context, getString(R.string.pass_rate), String.format(Locale.getDefault(), "%.0f%%", passRate), textColor));
        card.addView(stats);
        return card;
    }

    // ---------- Grade distribution: horizontal bars ----------

    private View distributionView(Context context, java.util.Map<String, Integer> dist, int accent, int textColor) {
        LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        int max = 1; for (int v : dist.values()) max = Math.max(max, v);
        int idx = 0;
        for (java.util.Map.Entry<String, Integer> e : dist.entrySet()) {
            if (e.getKey().equals("P")) continue;
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(0, dp(4), 0, dp(4));
            row.setLayoutParams(rowParams);

            TextView grade = label(context, e.getKey(), 13, accent, true);
            grade.setGravity(Gravity.CENTER);
            grade.setLayoutParams(new LinearLayout.LayoutParams(dp(30), ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(grade);

            FrameLayout track = new FrameLayout(context);
            track.setLayoutParams(new LinearLayout.LayoutParams(0, dp(16), 1f));
            GradientDrawable trackBg = new GradientDrawable();
            trackBg.setColor(ColorUtils.setAlphaComponent(textColor, 0x14));
            trackBg.setCornerRadius(dp(8));
            track.setBackground(trackBg);
            LinearLayout fillRow = new LinearLayout(context);
            fillRow.setOrientation(LinearLayout.HORIZONTAL);
            fillRow.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(16), Gravity.START));
            View fillBar = new View(context);
            GradientDrawable fillBg = new GradientDrawable();
            fillBg.setColor(ColorUtils.setAlphaComponent(accent, Math.max(0x55, 0xFF - idx * 0x22)));
            fillBg.setCornerRadius(dp(8));
            fillBar.setBackground(fillBg);
            float fraction = max > 0 ? e.getValue() / (float) max : 0f;
            if (fraction <= 0f) fraction = 0.02f;
            fillBar.setLayoutParams(new LinearLayout.LayoutParams(0, dp(16), Math.max(0.001f, fraction)));
            View spacer = new View(context);
            spacer.setLayoutParams(new LinearLayout.LayoutParams(0, dp(16), Math.max(0.001f, 1f - fraction)));
            fillRow.addView(fillBar);
            fillRow.addView(spacer);
            track.addView(fillRow);
            row.addView(track);

            TextView count = label(context, String.valueOf(e.getValue()), 13, textColor, true);
            count.setGravity(Gravity.END);
            LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(dp(40), ViewGroup.LayoutParams.WRAP_CONTENT);
            countParams.setMarginStart(dp(10));
            count.setLayoutParams(countParams);
            row.addView(count);

            col.addView(row);
            idx++;
        }
        return col;
    }

    // ---------- Semester rows ----------

    private View semesterRow(Context context, SemInfo s, int accent, int textColor) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));

        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        left.addView(label(context, s.name, 15, textColor, true));
        left.addView(label(context, getString(R.string.courses_count, s.courses) + "   " + getString(R.string.credits_label, fmt(s.credits)), 12, textColor, false));
        row.addView(left);

        LinearLayout right = new LinearLayout(context);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        right.addView(label(context, String.format(Locale.getDefault(), "%.2f", s.gpa), 20, accent, true));
        ProgressBar gpaBar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        gpaBar.setMax(100);
        gpaBar.setProgress((int) Math.max(0, Math.min(100, s.gpa * 10)));
        gpaBar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        gpaBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(textColor, 0x1E)));
        gpaBar.setLayoutParams(new LinearLayout.LayoutParams(dp(72), dp(6)));
        right.addView(gpaBar);
        row.addView(right);
        return row;
    }

    // ---------- Curriculum / basket grouped rows ----------

    private View categoryGroup(Context context, List<CatInfo> cats, int accent, int textColor) {
        LinearLayout group = groupedCard(context);
        for (int i = 0; i < cats.size(); ++i) {
            if (i > 0) group.addView(hairline(context));
            group.addView(categoryRow(context, cats.get(i), accent, textColor));
        }
        return group;
    }

    private View categoryRow(Context context, CatInfo c, int accent, int textColor) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        double pct = c.required > 0 ? Math.min(100, c.earned * 100.0 / c.required) : 0;

        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(context, c.name, 14, textColor, true);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(name);
        if (pct >= 100) head.addView(label(context, "✓", 17, accent, true));
        row.addView(head);

        String status = pct >= 100 ? getString(R.string.completed)
                : c.earned > 0 ? getString(R.string.ongoing) : getString(R.string.not_started);
        TextView detail = label(context,
                String.format(Locale.getDefault(), "%.1f earned · %.1f in progress · %.1f required",
                        c.earned, c.progress, c.required)
                        + "   ·   " + status + " " + String.format(Locale.getDefault(), "%.0f%%", pct),
                12, textColor, false);
        detail.setAlpha(0.65f);
        row.addView(detail);

        row.addView(thinBar(context, pct));
        return row;
    }

    // ---------- Parsing / filtering ----------

    private List<CatInfo> parseCats(@Nullable JSONArray arr) {
        List<CatInfo> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); ++i) {
            JSONObject o = arr.optJSONObject(i); if (o == null) continue;
            CatInfo c = new CatInfo();
            c.name = o.optString("name", ""); c.earned = o.optDouble("earned", 0);
            c.progress = o.optDouble("inProgress", 0); c.required = o.optDouble("required", 0);
            // Drop scraped artifacts: numeric-only names (e.g. the CGPA summary
            // row "102.0" misparsed after Specialization Elective) and 0/0 rows
            // such as "Bridge Course" with no credit requirement.
            String trimmed = c.name.trim();
            if (trimmed.isEmpty() || trimmed.matches("-?[\\d.,]+")) continue;
            if (c.required <= 0 && c.earned <= 0) continue;
            String lower = trimmed.toLowerCase(Locale.ROOT);
            if (lower.contains("total")) continue;
            out.add(c);
        }
        return out;
    }

    private static boolean isNotCounted(CatInfo c) {
        String name = c.name == null ? "" : c.name.toLowerCase(Locale.ROOT);
        return name.contains("*") || name.contains("non-graded") || name.contains("non graded");
    }

    // ---------- Shared helpers ----------

    private LinearLayout statCol(Context context, String title, String value, int textColor) {
        LinearLayout col = new LinearLayout(context); col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = label(context, title, 11, textColor, false); t.setAlpha(0.6f); col.addView(t);
        col.addView(label(context, value, 16, textColor, true));
        return col;
    }

    private ProgressBar thinBar(Context context, double percent) {
        ProgressBar bar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(false);
        bar.setMax(100); bar.setProgress((int) Math.max(0, Math.min(100, percent)));
        int accent = LiquidGlassAppearance.getAccentColor(context);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(ColorUtils.setAlphaComponent(LiquidGlassAppearance.getTextColor(context), 0x28)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        p.setMargins(0, dp(6), 0, dp(6)); bar.setLayoutParams(p);
        return bar;
    }

    private LinearLayout groupedCard(Context context) {
        LinearLayout card = box(context);
        card.setPadding(dp(16), dp(4), dp(16), dp(4));
        return card;
    }

    private View hairline(Context context) {
        View line = new View(context);
        line.setBackgroundColor(LiquidGlassAppearance.getBorderColor(context));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        line.setLayoutParams(p);
        return line;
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

    private TextView sectionTitle(Context context, String t, int color) {
        TextView tv = label(context, t, 18, color, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(8)); tv.setLayoutParams(lp); return tv;
    }

    private TextView label(Context c, String t, float s, int col, boolean b) {
        TextView tv = new TextView(c); tv.setText(t); tv.setTextSize(s); tv.setTextColor(col);
        if (b) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setPadding(0, dp(2), 0, dp(2)); return tv;
    }
    private String fmt(double v) { return String.format(Locale.getDefault(), "%.1f", v); }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
}
