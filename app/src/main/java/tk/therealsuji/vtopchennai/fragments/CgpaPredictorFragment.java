package tk.therealsuji.vtopchennai.fragments;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;

import org.json.JSONObject;

import java.util.Locale;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.SingleObserver;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.AppDatabase;
import tk.therealsuji.vtopchennai.helpers.BackgroundImageHelper;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;
import tk.therealsuji.vtopchennai.models.Course;

public class CgpaPredictorFragment extends Fragment {
    private LinearLayout content;
    private boolean estimatorTab = true;
    private String prefillCgpa = "", prefillCompleted = "", prefillTotal = "", prefillCurrentSem = "";

    // Estimator state
    private EditText estCurrentCgpa, estCompleted, estCurrentSem, estTarget;
    private TextView estCompletedTotal, estResultBox;
    private LinearLayout estResultContainer;
    // Predictor state
    private EditText predCurrentCgpa, predCompleted, predCurrentSem, predExpected;
    private TextView predResultBox;
    private LinearLayout predResultContainer;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_cgpa_predictor, container, false);
        View header = view.findViewById(R.id.linear_layout_header);
        content = view.findViewById(R.id.linear_layout_cgpa_predictor);
        view.findViewById(R.id.image_button_back).setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());

        Bundle hide = new Bundle(); hide.putBoolean("isVisible", false);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", hide);

        getParentFragmentManager().setFragmentResultListener("customInsets2", this, (k, result) -> {
            header.setPaddingRelative(result.getInt("systemWindowInsetLeft"), result.getInt("systemWindowInsetTop"), result.getInt("systemWindowInsetRight"), 0);
            View scroll = view.findViewById(R.id.scroll_view_cgpa_predictor);
            scroll.setPaddingRelative(result.getInt("systemWindowInsetLeft"), 0, result.getInt("systemWindowInsetRight"),
                    (int) (result.getInt("systemWindowInsetBottom") + 20 * getResources().getDisplayMetrics().density));
        });

        view.post(() -> {
            Context c = view.getContext();
            view.setBackground(BackgroundImageHelper.createBackgroundDrawable(c, LiquidGlassAppearance.getBackgroundColor(c)));
        });
        loadPrefills();
        render();
        return view;
    }

    @Override public void onDestroyView() {
        super.onDestroyView();
        Bundle show = new Bundle(); show.putBoolean("isVisible", true);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", show);
        content = null;
    }

    private void loadPrefills() {
        Context context = requireContext();
        SharedPreferences prefs = SettingsRepository.getSharedPreferences(context);
        float cgpa = prefs.getFloat("cgpa", 0f);
        float completed = prefs.getFloat("totalCredits", 0f);
        if (cgpa > 0) prefillCgpa = String.format(Locale.getDefault(), "%.2f", cgpa);
        if (completed > 0) prefillCompleted = fmt(completed);
        try {
            JSONObject journey = new JSONObject(prefs.getString("academicJourneyData", "{}"));
            double total = journey.optDouble("totalRequired", 0);
            if (total > 0) prefillTotal = fmt(total);
            // Completed credits for CGPA exclude *-marked (non-graded) curriculum
            // categories and basket credits (e.g. 102 earned -> 93 counted).
            org.json.JSONArray curriculum = journey.optJSONArray("curriculum");
            if (curriculum != null && curriculum.length() > 0) {
                double countedEarned = 0, countedRequired = 0;
                boolean any = false;
                for (int i = 0; i < curriculum.length(); ++i) {
                    JSONObject cat = curriculum.optJSONObject(i);
                    if (cat == null) continue;
                    String rawName = cat.optString("name", "").trim();
                    if (rawName.isEmpty() || rawName.matches("-?[\\d.,]+")) continue;
                    if (cat.optDouble("required", 0) <= 0 && cat.optDouble("earned", 0) <= 0) continue;
                    String name = rawName.toLowerCase(Locale.ROOT);
                    if (name.contains("*") || name.contains("non-graded") || name.contains("non graded")) continue;
                    countedEarned += cat.optDouble("earned", 0);
                    countedRequired += cat.optDouble("required", 0);
                    any = true;
                }
                if (any) {
                    prefillCompleted = fmt(countedEarned);
                    if (countedRequired > 0) prefillTotal = fmt(countedRequired);
                }
            }
        } catch (Exception ignored) {}

        AppDatabase db = AppDatabase.getInstance(context.getApplicationContext());
        db.coursesDao().getAllWithAttendance()
                .subscribeOn(Schedulers.single()).observeOn(AndroidSchedulers.mainThread())
                .subscribe(new SingleObserver<java.util.List<Course.AllData>>() {
                    @Override public void onSubscribe(@NonNull Disposable d) {}
                    @Override public void onSuccess(@NonNull java.util.List<Course.AllData> courses) {
                        double sum = 0; java.util.Set<String> seen = new java.util.HashSet<>();
                        if (!isAdded()) return;
                        for (Course.AllData c : courses) {
                            if (c.courseCode != null && !seen.contains(c.courseCode)) {
                                seen.add(c.courseCode);
                                if (c.credits != null) sum += c.credits;
                            }
                        }
                        if (sum > 0) {
                            prefillCurrentSem = fmt(sum);
                            if (estCurrentSem != null && estimatorTab) estCurrentSem.setText(prefillCurrentSem);
                            if (predCurrentSem != null && !estimatorTab) predCurrentSem.setText(prefillCurrentSem);
                        }
                    }
                    @Override public void onError(@NonNull Throwable e) {}
                });
    }

    private void render() {
        if (content == null || !isAdded()) return;
        Context context = requireContext();
        content.removeAllViews();
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accent = LiquidGlassAppearance.getAccentColor(context);

        // Segmented tabs: one glass pill container, selected segment is a
        // fully-fitting accent pill (same corner radius family as the card),
        // unselected segment is transparent with muted text.
        LinearLayout tabs = new LinearLayout(context);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setPadding(dp(6), dp(6), dp(6), dp(6));
        tabs.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        LinearLayout.LayoutParams tabsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56));
        tabs.setLayoutParams(tabsParams);
        tabs.addView(tabButton(context, getString(R.string.estimator), estimatorTab, true));
        tabs.addView(tabButton(context, getString(R.string.predictor), !estimatorTab, false));
        content.addView(tabs);
        addSpacer(dp(16));

        if (estimatorTab) renderEstimator(context, textColor, accent); else renderPredictor(context, textColor, accent);
    }

    private TextView tabButton(Context context, String text, boolean selected, boolean isEstimator) {
        int accent = LiquidGlassAppearance.getAccentColor(context);
        int textColor = LiquidGlassAppearance.getTextColor(context);
        TextView tv = label(context, text, 14,
                selected ? LiquidGlassAppearance.getOnAccentColor(context)
                        : ColorUtils.setAlphaComponent(textColor, 0x99), true);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        params.setMarginStart(isEstimator ? 0 : dp(3));
        params.setMarginEnd(isEstimator ? dp(3) : 0);
        tv.setLayoutParams(params);
        tv.setClickable(true); tv.setFocusable(true);
        if (selected) {
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(accent);
            pill.setCornerRadius(dp(18));
            tv.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(
                            ColorUtils.setAlphaComponent(
                                    LiquidGlassAppearance.getOnAccentColor(context), 0x24)),
                    pill, null));
            tv.setElevation(0);
        } else {
            tv.setBackground(null);
        }
        tv.setOnClickListener(v -> { estimatorTab = isEstimator; render(); });
        return tv;
    }

    private void renderEstimator(Context context, int textColor, int accent) {
        content.addView(label(context, getString(R.string.estimator_subtitle), 13, textColor, false));
        addSpacer(dp(10));
        estCurrentCgpa = fieldCard(context, getString(R.string.current_cgpa), getString(R.string.your_cumulative_gpa), prefillCgpa, "/ 10.00", true);
        estCompleted = fieldCard(context, getString(R.string.completed_credits), getString(R.string.credits_earned_total), prefillCompleted, prefillTotal.isEmpty() ? "" : "/ " + prefillTotal, false);
        estCompletedTotal = null;
        estCurrentSem = fieldCard(context, getString(R.string.current_semester_credits), getString(R.string.credits_in_current_semester), prefillCurrentSem, "", false);
        estTarget = fieldCard(context, getString(R.string.target_cgpa), getString(R.string.enter_desired_cgpa), "9.00", "/ 10.00", true);

        TextView button = actionButton(context, getString(R.string.estimate_required_gpa));
        button.setOnClickListener(v -> calculateEstimator(context));
        content.addView(button);
        estResultContainer = new LinearLayout(context); estResultContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(estResultContainer);
    }

    private void renderPredictor(Context context, int textColor, int accent) {
        content.addView(label(context, getString(R.string.predictor_subtitle), 13, textColor, false));
        addSpacer(dp(10));
        predCurrentCgpa = fieldCard(context, getString(R.string.current_cgpa), getString(R.string.your_cumulative_gpa), prefillCgpa, "/ 10.00", true);
        predCompleted = fieldCard(context, getString(R.string.completed_credits), getString(R.string.credits_earned_so_far), prefillCompleted, "credits", false);
        predCurrentSem = fieldCard(context, getString(R.string.current_semester_credits), getString(R.string.credits_enrolled), prefillCurrentSem, "credits", false);
        predExpected = fieldCard(context, getString(R.string.expected_gpa), getString(R.string.predicted_gpa), "8.50", "/ 10.00", true);

        TextView button = actionButton(context, getString(R.string.predict_future_cgpa));
        button.setOnClickListener(v -> calculatePredictor(context));
        content.addView(button);
        predResultContainer = new LinearLayout(context); predResultContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(predResultContainer);
    }

    private EditText fieldCard(Context context, String title, String subtitle, String value, String suffix, boolean rangeNote) {
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accent = LiquidGlassAppearance.getAccentColor(context);
        LinearLayout card = box(context);
        card.addView(label(context, title, 15, textColor, true));
        TextView sub = label(context, subtitle, 12, textColor, false); sub.setAlpha(0.6f); card.addView(sub);
        LinearLayout inputRow = new LinearLayout(context);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setPadding(dp(12), dp(4), dp(12), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ColorUtils.setAlphaComponent(LiquidGlassAppearance.getCardColor(context), 0xFF));
        bg.setCornerRadius(dp(14)); bg.setStroke(dp(1), LiquidGlassAppearance.getBorderColor(context));
        inputRow.setBackground(bg);
        EditText edit = new EditText(context);
        edit.setText(value); edit.setTextColor(textColor); edit.setTextSize(18);
        edit.setHintTextColor(ColorUtils.setAlphaComponent(textColor, 0x66));
        edit.setBackground(null); edit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        edit.setSingleLine(true);
        edit.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        inputRow.addView(edit);
        if (!suffix.isEmpty()) {
            TextView suf = label(context, suffix, 14, textColor, false); suf.setAlpha(0.55f); inputRow.addView(suf);
        }
        card.addView(inputRow);
        if (rangeNote) {
            TextView r = label(context, getString(R.string.range_label), 11, textColor, false); r.setAlpha(0.55f); card.addView(r);
        }
        content.addView(card);
        // accent focus ring approximated by border color already themed
        edit.setOnFocusChangeListener((v, focused) -> {
            GradientDrawable focusedBg = new GradientDrawable();
            focusedBg.setColor(LiquidGlassAppearance.getCardColor(context));
            focusedBg.setCornerRadius(dp(14));
            focusedBg.setStroke(dp(focused ? 2 : 1), focused ? accent : LiquidGlassAppearance.getBorderColor(context));
            inputRow.setBackground(focusedBg);
        });
        return edit;
    }

    private TextView actionButton(Context context, String text) {
        TextView tv = label(context, text, 16, LiquidGlassAppearance.getOnAccentColor(context), true);
        tv.setGravity(Gravity.CENTER); tv.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, dp(14)); tv.setLayoutParams(lp);
        tv.setClickable(true); tv.setFocusable(true);
        // Large-radius accent pill to match the segmented tabs/cards.
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(LiquidGlassAppearance.getAccentColor(context));
        pill.setCornerRadius(dp(18));
        tv.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(
                        ColorUtils.setAlphaComponent(
                                LiquidGlassAppearance.getOnAccentColor(context), 0x24)),
                pill, null));
        tv.setElevation(0);
        // NOTE: caller adds this button to content; adding it here too crashed
        // with "child already has a parent".
        return tv;
    }

    private void calculateEstimator(Context context) {
        Double cgpa = parse(estCurrentCgpa), completed = parse(estCompleted), sem = parse(estCurrentSem), target = parse(estTarget);
        if (!validGpa(cgpa) || completed == null || completed < 0 || sem == null || sem <= 0 || !validGpa(target)) {
            toast(context); return;
        }
        estResultContainer.removeAllViews();
        double required = (target * (completed + sem) - cgpa * completed) / sem;
        int textColor = LiquidGlassAppearance.getTextColor(context);
        LinearLayout result = box(context);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(LiquidGlassAppearance.getCardColor(context)); bg.setCornerRadius(dp(20));
        int color;
        String difficulty, message;
        if (required > 10) { color = 0xFFE5534B; difficulty = getString(R.string.diff_impossible); message = String.format(Locale.getDefault(), "Target impossible this semester. Required GPA: %.2f (max is 10.0)", required); }
        else if (required <= 0) { color = 0xFF3FB950; difficulty = getString(R.string.diff_easy); message = getString(R.string.target_already); }
        else if (required < 7) { color = 0xFF3FB950; difficulty = getString(R.string.diff_easy); message = "A steady semester will get you there. Aim for " + fmt(required) + " GPA across your courses."; }
        else if (required < 8.5) { color = 0xFFD29922; difficulty = getString(R.string.diff_moderate); message = "You need mostly A grades. Aim for 80+ in most courses."; }
        else if (required < 9.5) { color = 0xFFDB6D28; difficulty = getString(R.string.diff_hard); message = "You need to score A/S grade in most subjects. Aim for 85+ in all courses."; }
        else { color = 0xFFE5534B; difficulty = getString(R.string.diff_very_hard); message = "You need to score S grade in most subjects. Aim for 90+ in all courses."; }
        if (required > 10) result.setBackground(bg);

        result.addView(label(context, getString(R.string.required_gpa), 16, textColor, true));
        result.addView(label(context, getString(R.string.needed_this_semester), 12, textColor, false));
        LinearLayout row = new LinearLayout(context); row.setGravity(Gravity.BOTTOM);
        row.addView(label(context, String.format(Locale.getDefault(), "%.2f", Math.min(10, Math.max(0, required))), 40, color, true));
        TextView out = label(context, " / 10.00", 18, textColor, false); out.setAlpha(0.55f); row.addView(out);
        result.addView(row);
        TextView diffView = label(context, getString(R.string.difficulty, difficulty), 14, textColor, true);
        result.addView(diffView);
        TextView msg = label(context, message, 13, textColor, false); msg.setAlpha(0.75f); result.addView(msg);
        estResultContainer.addView(result);
    }

    private void calculatePredictor(Context context) {
        Double cgpa = parse(predCurrentCgpa), completed = parse(predCompleted), sem = parse(predCurrentSem), expected = parse(predExpected);
        if (!validGpa(cgpa) || completed == null || completed < 0 || sem == null || sem <= 0 || !validGpa(expected)) {
            toast(context); return;
        }
        predResultContainer.removeAllViews();
        double projected = (cgpa * completed + expected * sem) / (completed + sem);
        double diff = projected - cgpa;
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int color = diff >= 0 ? 0xFF3FB950 : 0xFFD29922;
        LinearLayout result = box(context);
        result.addView(label(context, getString(R.string.projected_cgpa), 16, textColor, true));
        result.addView(label(context, getString(R.string.after_this_semester), 12, textColor, false));
        LinearLayout row = new LinearLayout(context); row.setGravity(Gravity.BOTTOM);
        row.addView(label(context, String.format(Locale.getDefault(), "%.2f", projected), 40, color, true));
        TextView out = label(context, " / 10.00", 18, textColor, false); out.setAlpha(0.55f); row.addView(out);
        result.addView(row);
        String sign = diff >= 0 ? "↑ +" : "↓ ";
        result.addView(label(context, sign + String.format(Locale.getDefault(), "%.3f", diff) + " points", 15, color, true));
        result.addView(label(context, getString(R.string.equivalent_percent, String.format(Locale.getDefault(), "%.2f", projected * 10)), 13, textColor, false));
        predResultContainer.addView(result);
    }

    private Double parse(EditText e) {
        if (e == null || e.getText() == null) return null;
        try { return Double.parseDouble(e.getText().toString().trim()); } catch (Exception ex) { return null; }
    }
    private boolean validGpa(Double v) { return v != null && v >= 0 && v <= 10; }
    private void toast(Context c) { Toast.makeText(c, R.string.enter_valid_values, Toast.LENGTH_SHORT).show(); }
    private String fmt(double v) { return v == Math.floor(v) ? String.format(Locale.getDefault(), "%.1f", v) : String.format(Locale.getDefault(), "%.1f", v); }

    private LinearLayout box(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(12)); box.setLayoutParams(lp);
        return box;
    }
    private void addSpacer(int h) { View s = new View(requireContext()); s.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h)); content.addView(s); }
    private TextView label(Context c, String t, float s, int col, boolean b) {
        TextView tv = new TextView(c); tv.setText(t); tv.setTextSize(s); tv.setTextColor(col);
        if (b) tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setPadding(0, dp(2), 0, dp(2)); return tv;
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
}
