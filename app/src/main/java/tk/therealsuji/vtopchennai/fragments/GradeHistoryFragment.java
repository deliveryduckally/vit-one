package tk.therealsuji.vtopchennai.fragments;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.BackgroundImageHelper;
import tk.therealsuji.vtopchennai.helpers.GradeHistoryScraper;
import tk.therealsuji.vtopchennai.helpers.GradeHistoryStore;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.models.GradeHistoryAssessment;
import tk.therealsuji.vtopchennai.models.GradeHistoryCourse;
import tk.therealsuji.vtopchennai.models.GradeHistoryCourseDetails;
import tk.therealsuji.vtopchennai.models.GradeHistoryResult;
import tk.therealsuji.vtopchennai.models.GradeHistorySemester;
import tk.therealsuji.vtopchennai.widgets.GradeHistoryChart;

public class GradeHistoryFragment extends Fragment {
    private enum Page { GRADE, SEMESTER }

    private static final int[] GRADE_COLOR_STOPS = {
            Color.rgb(34, 197, 94),
            Color.rgb(234, 179, 8),
            Color.rgb(249, 115, 22),
            Color.rgb(239, 68, 68)
    };

    private LinearLayout content;
    private TextView titleView;

    private final List<GradeHistorySemester> semesters = new ArrayList<>();
    private final List<GradeHistoryCourse> courses = new ArrayList<>();

    private Page page = Page.GRADE;
    private GradeHistorySemester currentSemester;
    private int expandedSubjectIndex = -1;
    private boolean rangeExpanded;
    private boolean marksExpanded;
    private String statusMessage = "";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_grade_history, container, false);

        View header = view.findViewById(R.id.linear_layout_header);
        content = view.findViewById(R.id.linear_layout_grade_history);
        titleView = view.findViewById(R.id.text_view_title);

        int titleId = 0;
        Bundle arguments = getArguments();
        if (arguments != null) titleId = arguments.getInt("title_id", 0);
        if (titleId == 0) titleId = R.string.grade_history;

        // The shared page title differs from this feature's extras label.
        titleView.setText(getString(R.string.grade));
        view.setTag(titleId);

        ImageButton backButton = view.findViewById(R.id.image_button_back);
        OnBackPressedCallback backCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                goBack();
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backCallback);
        backButton.setOnClickListener(v -> goBack());

        Bundle hideBottomNavigation = new Bundle();
        hideBottomNavigation.putBoolean("isVisible", false);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", hideBottomNavigation);

        getParentFragmentManager().setFragmentResultListener("customInsets2", this, (requestKey, result) -> {
            int systemWindowInsetLeft = result.getInt("systemWindowInsetLeft");
            int systemWindowInsetTop = result.getInt("systemWindowInsetTop");
            int systemWindowInsetRight = result.getInt("systemWindowInsetRight");
            int systemWindowInsetBottom = result.getInt("systemWindowInsetBottom");
            float pixelDensity = getResources().getDisplayMetrics().density;

            header.setPaddingRelative(systemWindowInsetLeft, systemWindowInsetTop, systemWindowInsetRight, 0);

            View scrollView = view.findViewById(R.id.scroll_view_grade_history);
            scrollView.setPaddingRelative(
                    systemWindowInsetLeft,
                    0,
                    systemWindowInsetRight,
                    (int) (systemWindowInsetBottom + 20 * pixelDensity)
            );
        });

        view.post(() -> applyPageBackground(view));
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();

        if (content != null) {
            loadCachedGradeHistory();
            render();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();

        Bundle showBottomNavigation = new Bundle();
        showBottomNavigation.putBoolean("isVisible", true);
        getParentFragmentManager().setFragmentResult("bottomNavigationVisibility", showBottomNavigation);

        content = null;
        titleView = null;
    }

    private boolean pageTransitioning;

    private void goBack() {
        if (page == Page.SEMESTER) {
            transitionToPage(Page.GRADE, false);
            return;
        }

        requireActivity().getSupportFragmentManager().popBackStack();
    }

    /**
     * Animated GRADE <-> SEMESTER page swap: the current page fades/slides out,
     * the new page is rendered at the opposite edge and fades/slides in, and the
     * scroll position resets to the top so the new page never appears mid-scroll.
     */
    private void transitionToPage(@NonNull Page target, boolean forward) {
        if (content == null || pageTransitioning || page == target) {
            page = target;
            render();
            return;
        }
        pageTransitioning = true;
        page = target;
        float outX = forward ? -dp(48) : dp(48);
        content.animate().cancel();
        content.animate()
                .alpha(0f)
                .translationX(outX)
                .setDuration(150)
                .withEndAction(() -> {
                    if (content == null) { pageTransitioning = false; return; }
                    renderInternal();
                    View scroll = getView() == null ? null : getView().findViewById(R.id.scroll_view_grade_history);
                    if (scroll != null) scroll.scrollTo(0, 0);
                    content.setTranslationX(-outX);
                    content.setAlpha(0f);
                    content.animate()
                            .alpha(1f)
                            .translationX(0f)
                            .setDuration(200)
                            .withEndAction(() -> {
                                pageTransitioning = false;
                                if (content != null) {
                                    content.setAlpha(1f);
                                    content.setTranslationX(0f);
                                }
                            })
                            .start();
                })
                .start();
    }

    private void applyPageBackground(View view) {
        Context context = view.getContext();
        int fallbackColor = LiquidGlassAppearance.getBackgroundColor(context);
        view.setBackground(BackgroundImageHelper.createBackgroundDrawable(context, fallbackColor));
    }

    // ======================= cached data only =======================

    /**
     * No scraping happens here. The Fast Sync "Grade / Marks History" row
     * populates GradeHistoryStore for every semester.
     */
    private void loadCachedGradeHistory() {
        Context context = requireContext();
        JSONObject store = GradeHistoryStore.read(context);
        String previousSelection = currentSemester == null ? null : currentSemester.id;

        semesters.clear();
        JSONArray semesterArray = store.optJSONArray("semesters");
        if (semesterArray != null) {
            for (int i = 0; i < semesterArray.length(); ++i) {
                JSONObject semesterObject = semesterArray.optJSONObject(i);
                if (semesterObject == null) continue;

                String id = semesterObject.optString("id", "");
                String name = semesterObject.optString("name", "");
                if (!id.isEmpty()) semesters.add(new GradeHistorySemester(id, name));
            }
        }

        JSONObject scans = store.optJSONObject("scans");
        if (scans != null) {
            for (String id : keysOf(scans)) {
                if (findSemester(id) == null) {
                    JSONObject scan = scans.optJSONObject(id);
                    semesters.add(new GradeHistorySemester(id, scan == null ? id : scan.optString("semesterName", id)));
                }
            }
        }

        if (currentSemester == null && previousSelection == null && !semesters.isEmpty()) {
            // Keep current selection empty until a semester is opened.
        } else if (currentSemester != null) {
            GradeHistorySemester found = findSemester(currentSemester.id);
            if (found != null) currentSemester.name = found.name;
        }

        statusMessage = readScanHistory().isEmpty()
                ? getString(R.string.grade_history_sync_required)
                : "";
    }

    private void selectCachedSemester(@NonNull String semesterId) {
        Context context = requireContext();
        JSONObject store = GradeHistoryStore.read(context);

        GradeHistorySemester semester = findSemester(semesterId);
        if (semester == null) {
            JSONObject scans = store.optJSONObject("scans");
            JSONObject scan = scans == null ? null : scans.optJSONObject(semesterId);
            semester = new GradeHistorySemester(semesterId, scan == null ? semesterId : scan.optString("semesterName", semesterId));
            semesters.add(semester);
        }

        currentSemester = semester;
        courses.clear();
        expandedSubjectIndex = -1;
        rangeExpanded = false;
        marksExpanded = false;

        JSONObject scans = store.optJSONObject("scans");
        JSONObject scanJson = scans == null ? null : scans.optJSONObject(semesterId);

        if (scanJson != null) {
            GradeHistoryResult result = GradeHistoryScraper.parseResult(scanJson);
            courses.addAll(result.courses);
            if (!result.semesterName.isEmpty()) currentSemester.name = result.semesterName;
            statusMessage = !result.error.isEmpty()
                    ? getString(R.string.grade_history_error) + " " + result.error
                    : "";
        } else {
            statusMessage = getString(R.string.grade_history_empty);
        }
    }

    @Nullable
    private GradeHistorySemester findSemester(@NonNull String semesterId) {
        for (GradeHistorySemester semester : semesters) {
            if (semester.id.equals(semesterId)) return semester;
        }
        return null;
    }

    private List<ScanEntry> readScanHistory() {
        List<ScanEntry> history = new ArrayList<>();
        JSONObject store = GradeHistoryStore.read(requireContext());
        JSONObject scans = store.optJSONObject("scans");
        if (scans == null) return history;

        for (String id : keysOf(scans)) {
            JSONObject scan = scans.optJSONObject(id);
            if (scan == null || scan.isNull("gpa")) continue;

            double value = scan.optDouble("gpa", Double.NaN);
            if (Double.isNaN(value)) continue;

            ScanEntry entry = new ScanEntry();
            entry.id = id;
            entry.name = scan.optString("semesterName", id);
            if (entry.name.isEmpty()) entry.name = id;
            entry.gpa = value;
            history.add(entry);
        }

        // VTOP lists newest semesters first; render history oldest -> newest.
        Map<String, Integer> vtopOrder = new HashMap<>();
        JSONArray listedSemesters = store.optJSONArray("semesters");
        if (listedSemesters != null) {
            for (int i = 0; i < listedSemesters.length(); ++i) {
                JSONObject listed = listedSemesters.optJSONObject(i);
                if (listed == null) continue;
                String id = listed.optString("id", "");
                if (!id.isEmpty()) vtopOrder.put(id, i);
            }
        }

        history.sort((left, right) -> {
            Integer leftRank = vtopOrder.get(left.id);
            Integer rightRank = vtopOrder.get(right.id);

            if (leftRank != null && rightRank != null) {
                return Integer.compare(rightRank, leftRank);   // VTOP newest-first -> output oldest-first
            }
            if (leftRank != null) return -1;
            if (rightRank != null) return 1;

            return left.name.compareToIgnoreCase(right.name);
        });

        return history;
    }

    private static List<String> keysOf(@Nullable JSONObject jsonObject) {
        List<String> keys = new ArrayList<>();
        if (jsonObject == null) return keys;

        Iterator<String> iterator = jsonObject.keys();
        while (iterator.hasNext()) keys.add(iterator.next());
        return keys;
    }

    // ======================= rendering =======================

    private void render() {
        renderInternal();
    }

    private void renderInternal() {
        if (content == null || !isAdded()) return;

        Context context = requireContext();
        content.removeAllViews();

        if (page == Page.GRADE) {
            renderGradePage(context);
        } else {
            renderSemesterPage(context);
        }
    }

    private void renderGradePage(Context context) {
        titleView.setText(getString(R.string.grade));
        int accentColor = LiquidGlassAppearance.getAccentColor(context);
        int textColor = LiquidGlassAppearance.getTextColor(context);

        List<ScanEntry> scans = readScanHistory();

        // Keep the chart in its own full-width card. It must not force the rest of
        // the page into a horizontal, oversized layout.
        LinearLayout chartBox = box(context);
        chartBox.addView(label(context, "Grade overview", 15, accentColor, true));

        GradeHistoryChart chart = new GradeHistoryChart(context);
        chart.setEntries(toChartEntries(scans));
        LinearLayout.LayoutParams chartParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(208));
        chartParams.setMargins(0, dp(8), 0, 0);
        chart.setLayoutParams(chartParams);
        chartBox.addView(chart);
        content.addView(chartBox);

        if (scans.isEmpty()) {
            LinearLayout emptyBox = box(context);
            emptyBox.addView(label(context, getString(R.string.grade_history_sync_required), 12, textColor, false));
            content.addView(emptyBox);
        } else {
            // The overview lists only semesters that actually have grade data.
            // These are cards, not a dropdown: tapping one opens its subjects.
            content.addView(label(context, "Attended semesters", 13, accentColor, true));
            for (ScanEntry scan : scans) {
                content.addView(semesterRow(context, scan));
            }
        }

        if (!statusMessage.isEmpty()) {
            LinearLayout statusBox = box(context);
            statusBox.addView(label(context, statusMessage, 12, textColor, false));
            content.addView(statusBox);
        }
    }

    private View semesterRow(Context context, ScanEntry scan) {
        int textColor = LiquidGlassAppearance.getTextColor(context);

        LinearLayout row = box(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams rowParams = params(0, dp(4), 0, dp(4));
        row.setLayoutParams(rowParams);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            selectCachedSemester(scan.id);
            transitionToPage(Page.SEMESTER, true);
        });

        TextView nameView = label(context, scan.name, 13, textColor, true);   // full semester name
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        nameView.setLayoutParams(nameParams);
        nameView.setMaxLines(3);
        nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);

        LinearLayout right = new LinearLayout(context);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);

        TextView gpaView = label(context, format(scan.gpa), 13, gpaColor(scan.gpa), true);
        TextView chevron = label(context, "›", 20, textColor, true);
        LinearLayout.LayoutParams gpaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        gpaParams.setMarginEnd(dp(10));
        gpaView.setLayoutParams(gpaParams);
        right.addView(gpaView);
        right.addView(chevron);

        row.addView(nameView);
        row.addView(right);
        return row;
    }

    private List<GradeHistoryChart.Entry> toChartEntries(List<ScanEntry> scans) {
        List<GradeHistoryChart.Entry> entries = new ArrayList<>();
        for (ScanEntry scan : scans) {
            entries.add(new GradeHistoryChart.Entry(scan.name, seasonOf(scan.name), scan.gpa));   // full name
        }
        return entries;
    }

    private void renderSemesterPage(Context context) {
        int textColor = LiquidGlassAppearance.getTextColor(context);

        if (currentSemester == null) {
            titleView.setText(getString(R.string.semester));
            content.addView(label(context, getString(R.string.grade_history_sync_required), 12, textColor, false));
            return;
        }

        titleView.setText(currentSemester.name);   // full semester name
        // The semester name is the page title. Do not add a second picker or a
        // repeated GPA/CGPA summary above the subject dropdown.

        if (!statusMessage.isEmpty()) {
            LinearLayout statusBox = box(context);
            statusBox.addView(label(context, statusMessage, 11, textColor, false));
            content.addView(statusBox);
        }

        renderSubjectSection(context);
    }

    private void renderSubjectSection(Context context) {
        int textColor = LiquidGlassAppearance.getTextColor(context);

        if (courses.isEmpty()) {
            LinearLayout emptyBox = box(context);
            emptyBox.addView(label(context, getString(R.string.grade_history_empty), 12, textColor, false));
            content.addView(emptyBox);
            return;
        }

        for (int i = 0; i < courses.size(); ++i) {
            boolean expanded = i == expandedSubjectIndex;
            content.addView(subjectCard(context, courses.get(i), i, expanded));
        }
    }

    private View subjectCard(Context context, GradeHistoryCourse course, int index, boolean expanded) {
        int textColor = LiquidGlassAppearance.getTextColor(context);
        boolean expandable = !isPassGrade(course.grade);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setLayoutParams(params(0, dp(5), 0, dp(5)));
        card.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        if (expandable) {
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(v -> {
                expandedSubjectIndex = expanded ? -1 : index;
                rangeExpanded = false;
                marksExpanded = false;
                render();
            });
        }

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout text = new LinearLayout(context);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        String title = course.courseTitle == null || course.courseTitle.isEmpty() ? nullToDash(course.courseCode) : course.courseTitle;
        TextView name = label(context, title, 12, textColor, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(name);

        TextView grade = label(context, nullToDash(course.grade), 13, gradeColor(course.grade, textColor), true);
        header.addView(text);
        header.addView(grade);
        if (expandable) {
            ImageView chevron = new ImageView(context);
            chevron.setImageResource(R.drawable.ic_chevron_right);
            chevron.setColorFilter(textColor);
            chevron.setRotation(expanded ? 90f : 0f);
            LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(dp(20), dp(20));
            chevronParams.setMarginStart(dp(12));
            chevron.setLayoutParams(chevronParams);
            header.addView(chevron);
        }
        card.addView(header);

        if (expanded && expandable) renderSubjectDetails(context, card, course);
        return card;
    }

    private void renderSubjectDetails(Context context, LinearLayout card, GradeHistoryCourse course) {
        int accentColor = LiquidGlassAppearance.getAccentColor(context);
        int textColor = LiquidGlassAppearance.getTextColor(context);
        String grade = course.grade == null ? "" : course.grade;

        LinearLayout detailsContainer = new LinearLayout(context);
        detailsContainer.setOrientation(LinearLayout.VERTICAL);
        detailsContainer.setLayoutParams(params(0, dp(8), 0, 0));
        LinearLayout detailsTable = new LinearLayout(context);
        detailsTable.setOrientation(LinearLayout.VERTICAL);
        detailsTable.setPadding(dp(6), dp(3), dp(6), dp(3));
        detailsTable.setBackground(createTableSurface(context));
        addTableRow(context, detailsTable, kv(context, getString(R.string.grade_type), displayGradingType(context, course.gradingType)));
        addTableRow(context, detailsTable, kv(context, getString(R.string.total), format(course.grandTotal)));
        addTableRow(context, detailsTable, kv(context, getString(R.string.grade), nullToDash(grade)));
        boolean absoluteGrading = isAbsoluteGradingType(course.gradingType);
        if (!absoluteGrading && course.details != null && course.details.mean != null) {
            addTableRow(context, detailsTable, kv(context, getString(R.string.class_avg), format(course.details.mean)));
        }
        if (!absoluteGrading && course.details != null && course.details.sd != null) {
            addTableRow(context, detailsTable, kv(context, getString(R.string.std_deviation), format(course.details.sd)));
        }
        detailsContainer.addView(detailsTable);
        if (course.notCountedInGpa) detailsContainer.addView(label(context, getString(R.string.not_counted_in_gpa), 11, accentColor, true));

        if (!isPassGrade(grade)) {
            LinearLayout rangeInner = innerDropdown(context, getString(R.string.range), rangeExpanded, () -> {
                rangeExpanded = !rangeExpanded;
                render();
            });
            if (rangeExpanded) {
                if (course.details == null || course.details.ranges.isEmpty()) {
                    rangeInner.addView(label(context, "—", 12, textColor, false));
                } else {
                    addTableRow(context, rangeInner, rangeHeaderRow(context));
                    for (GradeHistoryCourseDetails.GradeRange gradeRange : course.details.ranges) {
                        addTableRow(context, rangeInner, rangeRow(context, gradeRange.grade, gradeRange.range));
                    }
                }
            }
            detailsContainer.addView(rangeInner);

            LinearLayout marksInner = innerDropdown(context, getString(R.string.marks), marksExpanded, () -> {
                marksExpanded = !marksExpanded;
                render();
            });
            if (marksExpanded) {
                if (course.details == null || course.details.assessments.isEmpty()) {
                    marksInner.addView(label(context, "—", 12, textColor, false));
                } else {
                    renderAssessments(context, marksInner, course.details.assessments);
                }
            }
            detailsContainer.addView(marksInner);
        }

        card.addView(detailsContainer);
    }

    private void renderAssessments(Context context, LinearLayout marksInner, List<GradeHistoryAssessment> assessments) {
        int accentColor = LiquidGlassAppearance.getAccentColor(context);
        int textColor = LiquidGlassAppearance.getTextColor(context);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(ColorUtils.setAlphaComponent(accentColor, 0x18));
        header.addView(tableCell(context, getString(R.string.assessment), 10, accentColor, true, 2.2f, Gravity.START));
        header.addView(tableCell(context, getString(R.string.scored_mark), 9, accentColor, true, 0.9f, Gravity.END));
        header.addView(tableCell(context, "", 10, accentColor, true, 0.2f, Gravity.CENTER));
        header.addView(tableCell(context, getString(R.string.max_mark), 9, accentColor, true, 0.9f, Gravity.END));
        addTableRow(context, marksInner, header);

        for (int i = 0; i < assessments.size(); ++i) {
            GradeHistoryAssessment assessment = assessments.get(i);
            LinearLayout assessmentRow = new LinearLayout(context);
            assessmentRow.setOrientation(LinearLayout.HORIZONTAL);
            assessmentRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView titleView = tableCell(
                    context,
                    assessment.title.isEmpty() ? getString(R.string.assessment) : assessment.title,
                    11,
                    textColor,
                    true,
                    2.2f,
                    Gravity.START
            );
            titleView.setMaxLines(3);
            titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TextView scoredView = tableCell(context, format(assessment.scoredMark), 11, textColor, false, 0.9f, Gravity.END);
            TextView slashView = tableCell(context, "/", 11, textColor, false, 0.2f, Gravity.CENTER);
            TextView weightageView = tableCell(context, format(assessment.maxMark != null ? assessment.maxMark : assessment.weightageMark), 11, textColor, false, 0.9f, Gravity.END);
            assessmentRow.addView(titleView);
            assessmentRow.addView(scoredView);
            assessmentRow.addView(slashView);
            assessmentRow.addView(weightageView);
            addTableRow(context, marksInner, assessmentRow);
        }
    }

    private LinearLayout rangeHeaderRow(Context context) {
        int accentColor = LiquidGlassAppearance.getAccentColor(context);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(ColorUtils.setAlphaComponent(accentColor, 0x18));
        row.addView(tableCell(context, getString(R.string.grade), 10, accentColor, true, 0.4f, Gravity.START));
        row.addView(tableCell(context, getString(R.string.range), 10, accentColor, true, 0.6f, Gravity.END));
        return row;
    }

    private LinearLayout rangeRow(Context context, String grade, String range) {
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accentColor = LiquidGlassAppearance.getAccentColor(context);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(tableCell(context, nullToDash(grade), 12, accentColor, true, 0.4f, Gravity.START));
        row.addView(tableCell(context, nullToDash(range), 12, textColor, false, 0.6f, Gravity.END));
        return row;
    }

    // ======================= view helpers =======================

    private LinearLayout innerDropdown(Context context, String title, boolean expanded, Runnable toggle) {
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accentColor = LiquidGlassAppearance.getAccentColor(context);

        LinearLayout inner = new LinearLayout(context);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setLayoutParams(params(0, dp(4), 0, dp(4)));
        inner.setPadding(dp(8), dp(6), dp(8), dp(6));
        inner.setBackground(createTableSurface(context));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);
        header.setFocusable(true);

        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron_right);
        chevron.setColorFilter(accentColor);
        chevron.setRotation(expanded ? 90f : 0f);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(dp(16), dp(16));
        chevronParams.setMarginEnd(dp(6));
        header.addView(chevron, chevronParams);

        TextView titleView = label(context, title, 12, textColor, true);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(titleView);

        header.setOnClickListener(v -> toggle.run());
        inner.addView(header);
        return inner;
    }

    private LinearLayout kv(Context context, String key, String value) {
        int textColor = LiquidGlassAppearance.getTextColor(context);
        int accentColor = LiquidGlassAppearance.getAccentColor(context);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(tableCell(context, key, 11, textColor, false, 1f, Gravity.START));
        View divider = new View(context);
        divider.setBackgroundColor(LiquidGlassAppearance.getBorderColor(context));
        row.addView(divider, new LinearLayout.LayoutParams(dp(1), dp(24)));
        TextView valueView = tableCell(
                context,
                value == null || value.isEmpty() ? "—" : value,
                11,
                accentColor,
                true,
                1f,
                Gravity.END
        );
        valueView.setMaxLines(3);
        valueView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(valueView);
        return row;
    }

    private TextView tableCell(
            Context context,
            String text,
            float sizeSp,
            int color,
            boolean bold,
            float weight,
            int gravity
    ) {
        TextView cell = label(context, text, sizeSp, color, bold);
        cell.setGravity(gravity | Gravity.CENTER_VERTICAL);
        cell.setPadding(dp(6), dp(6), dp(6), dp(6));
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight));
        return cell;
    }

    private void addTableRow(Context context, LinearLayout table, View row) {
        if (table.getChildCount() > 0) {
            View divider = new View(context);
            divider.setBackgroundColor(LiquidGlassAppearance.getBorderColor(context));
            LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(1)
            );
            dividerParams.setMargins(dp(4), 0, dp(4), 0);
            table.addView(divider, dividerParams);
        }
        table.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
    }

    private LinearLayout box(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(LiquidGlassAppearance.createGlassSurface(context));
        box.setElevation(0);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setLayoutParams(params(0, 0, 0, dp(12)));
        return box;
    }

    private GradientDrawable createTableSurface(Context context) {
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(LiquidGlassAppearance.getCardColor(context));
        surface.setCornerRadius(dp(14));
        surface.setStroke(dp(1), LiquidGlassAppearance.getBorderColor(context));
        return surface;
    }

    private TextView label(Context context, String text, float sizeSp, int color, boolean bold) {
        TextView textView = new TextView(context);
        textView.setText(text == null ? "" : text);
        textView.setTextSize(sizeSp);
        textView.setTextColor(color);
        if (bold) textView.setTypeface(textView.getTypeface(), android.graphics.Typeface.BOLD);
        textView.setPadding(0, dp(2), 0, dp(2));
        return textView;
    }

    private LinearLayout.LayoutParams params(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(left, top, right, bottom);
        return params;
    }

    private int dp(int value) {
        float density = requireContext().getResources().getDisplayMetrics().density;
        return (int) (value * density + 0.5f);
    }

    private static int gpaColor(double gpa) {
        float position = (float) ((10d - Math.max(5d, Math.min(10d, gpa))) / 5d);
        return interpolateGradeColor(position);
    }

    private static int gradeColor(@Nullable String grade, int neutralColor) {
        if (grade == null) return neutralColor;
        String normalized = grade.trim().toUpperCase(Locale.ROOT);
        int gradeIndex;
        switch (normalized) {
            case "S": gradeIndex = 0; break;
            case "A": gradeIndex = 1; break;
            case "B": gradeIndex = 2; break;
            case "C": gradeIndex = 3; break;
            case "D": gradeIndex = 4; break;
            case "E": gradeIndex = 5; break;
            default: return neutralColor;
        }
        return interpolateGradeColor(gradeIndex / 5f);
    }

    private static boolean isPassGrade(@Nullable String grade) {
        return grade != null && "P".equalsIgnoreCase(grade.trim());
    }

    private static int interpolateGradeColor(float position) {
        float clampedPosition = Math.max(0f, Math.min(1f, position));
        float colorPosition = clampedPosition * (GRADE_COLOR_STOPS.length - 1);
        int startIndex = Math.min((int) colorPosition, GRADE_COLOR_STOPS.length - 2);
        float fraction = colorPosition - startIndex;
        return ColorUtils.blendARGB(
                GRADE_COLOR_STOPS[startIndex],
                GRADE_COLOR_STOPS[startIndex + 1],
                fraction
        );
    }

    private String displayGradingType(Context context, @Nullable String gradingType) {
        String type = gradingType == null ? "" : gradingType.trim();
        String lower = type.toLowerCase(Locale.ROOT);

        if (lower.equals("ag") || lower.contains("absolute")) return getString(R.string.grading_absolute);   // AG (absolute)
        if (lower.equals("rg") || lower.contains("relative")) return getString(R.string.grading_relative);   // RG (relative)
        return type.isEmpty() ? "—" : type;
    }

    private boolean isAbsoluteGradingType(@Nullable String gradingType) {
        String type = gradingType == null ? "" : gradingType.trim().toLowerCase(Locale.ROOT);
        return type.equals("ag") || type.contains("absolute");
    }

    private String seasonOf(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.contains("winter")) return "winter";
        if (lower.contains("fall")) return "fall";
        if (lower.contains("summer")) return "summer";
        if (lower.contains("tri")) return "tri";
        return "sem";
    }

    private static String format(@Nullable Double value) {
        if (value == null || Double.isNaN(value)) return "—";
        if (value == Math.floor(value) && !Double.isInfinite(value)) return String.format(Locale.getDefault(), "%.0f", value);
        return String.format(Locale.getDefault(), "%.2f", value);
    }

    private static String format(double value) { return format(Double.valueOf(value)); }

    private static String nullToDash(@Nullable String value) {
        return value == null || value.trim().isEmpty() ? "—" : value.trim();
    }

    private static class ScanEntry {
        String id = "";
        String name = "";
        double gpa;
    }
}
