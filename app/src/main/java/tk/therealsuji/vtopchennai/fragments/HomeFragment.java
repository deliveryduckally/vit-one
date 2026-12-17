package tk.therealsuji.vtopchennai.fragments;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.firebase.crashlytics.FirebaseCrashlytics;

import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.schedulers.Schedulers;
import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.adapters.TimetableAdapter;
import tk.therealsuji.vtopchennai.helpers.AppDatabase;
import tk.therealsuji.vtopchennai.helpers.ImageCropDialog;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.helpers.ProfileImageHelper;
import tk.therealsuji.vtopchennai.helpers.SettingsRepository;
import tk.therealsuji.vtopchennai.models.Attendance;
import tk.therealsuji.vtopchennai.models.Course;
import tk.therealsuji.vtopchennai.widgets.InfoCard;
import tk.therealsuji.vtopchennai.widgets.PerformanceCard;

public class HomeFragment extends Fragment {
    private ViewPager2 timetablePager;
    private Calendar homeWeekSunday = tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore.getViewedWeekSunday();
    private String[] dayNames;
    private final ActivityResultLauncher<String[]> profileImagePicker;

    public HomeFragment() {
        this.profileImagePicker = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                this::onProfileImagePicked
        );
    }

    private void onProfileImagePicked(android.net.Uri uri) {
        if (uri == null) {
            return;
        }

        Context context = requireContext();
        ImageCropDialog.show(
                context,
                uri,
                ProfileImageHelper.OUTPUT_SIZE,
                ProfileImageHelper.OUTPUT_SIZE,
                sourceRegion -> {
                    try {
                        ProfileImageHelper.setProfileImage(context, uri, sourceRegion);
                        ProfileImageHelper.setProfileImageEnabled(context, true);
                        if (isAdded()) {
                            requireActivity().recreate();
                        }
                        Toast.makeText(context, R.string.profile_photo_uploaded, Toast.LENGTH_SHORT).show();
                    } catch (ProfileImageHelper.ProfileImageException e) {
                        String message = e.getMessage();
                        Toast.makeText(
                                context,
                                message == null || message.isEmpty() ? getString(R.string.profile_photo_failed) : message,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                },
                message -> Toast.makeText(
                        context,
                        message == null || message.isEmpty() ? getString(R.string.profile_photo_failed) : message,
                        Toast.LENGTH_LONG
                ).show()
        );
    }

    @Override
    public void onResume() {
        super.onResume();
        // Refresh timetable pages so "today" picks up any Academic Calendar
        // data fetched while the calendar page was open, and apply any week
        // selected in the calendar (viewing only — resets on fresh app open).
        applyViewedWeek();

        // Firebase Analytics Logging
        Bundle bundle = new Bundle();
        bundle.putString(FirebaseAnalytics.Param.SCREEN_CLASS, "HomeFragment");
        bundle.putString(FirebaseAnalytics.Param.SCREEN_NAME, "Home");
        FirebaseAnalytics.getInstance(this.requireContext()).logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View homeFragment = inflater.inflate(R.layout.fragment_home, container, false);
        float pixelDensity = this.getResources().getDisplayMetrics().density;

        AppBarLayout appBarLayout = homeFragment.findViewById(R.id.app_bar);
        ViewPager2 timetable = homeFragment.findViewById(R.id.view_pager_timetable);

        // Calendar page broadcasts this when it pops (see applyViewedWeek).
        getParentFragmentManager().setFragmentResultListener("academicCalendarWeekChanged", this,
                (requestKey, result) -> applyViewedWeek());

        getParentFragmentManager().setFragmentResultListener("customInsets", this, (requestKey, result) -> {
            int systemWindowInsetLeft = result.getInt("systemWindowInsetLeft");
            int systemWindowInsetTop = result.getInt("systemWindowInsetTop");
            int systemWindowInsetRight = result.getInt("systemWindowInsetRight");
            int bottomNavigationHeight = result.getInt("bottomNavigationHeight");

            appBarLayout.setPadding(
                    systemWindowInsetLeft,
                    systemWindowInsetTop,
                    systemWindowInsetRight,
                    0
            );

            timetable.setPageTransformer((page, position) -> page.setPadding(
                    systemWindowInsetLeft,
                    0,
                    systemWindowInsetRight,
                    (int) (bottomNavigationHeight + 12 * pixelDensity)
            ));

            // Only one listener can be added per requestKey, so we create a duplicate
            getParentFragmentManager().setFragmentResult("customInsets2", result);
        });

        appBarLayout.addOnOffsetChangedListener((appBarLayout1, verticalOffset) -> {
            LinearLayout header = homeFragment.findViewById(R.id.linear_layout_header);

            float alpha = 1 - ((float) (-1 * verticalOffset) / header.getHeight());
            header.setAlpha(alpha);
        });

        SharedPreferences sharedPreferences = SettingsRepository.getSharedPreferences(this.requireContext());

        try {
            TextView greeting = homeFragment.findViewById(R.id.text_view_greeting);
            SimpleDateFormat hour24 = new SimpleDateFormat("HH:mm", Locale.ENGLISH);
            Calendar calendar = Calendar.getInstance();

            Date now = hour24.parse(hour24.format(calendar.getTime()));
            assert now != null;

            if (now.before(hour24.parse("05:00"))) {
                greeting.setText(R.string.evening_greeting);
            } else if (now.before(hour24.parse("12:00"))) {
                greeting.setText(R.string.morning_greeting);
            } else if (now.before(hour24.parse("17:00"))) {
                greeting.setText(R.string.afternoon_greeting);
            } else {
                greeting.setText(R.string.evening_greeting);
            }
        } catch (Exception ignored) {
        }

        String name = sharedPreferences.getString("name", getString(R.string.name));
        ((TextView) homeFragment.findViewById(R.id.text_view_name)).setText(name);
        ImageView profileIcon = homeFragment.findViewById(R.id.image_view_profile);
        ProfileImageHelper.applyToView(this.requireContext(), profileIcon);
        profileIcon.setOnClickListener(view -> showProfilePhotoDialog(requireContext()));

        InfoCard attendance = homeFragment.findViewById(R.id.info_card_attendance);
        InfoCard credits = homeFragment.findViewById(R.id.info_card_credits);
        InfoCard cgpa = homeFragment.findViewById(R.id.info_card_cgpa);

        boolean showCgpa = sharedPreferences.getBoolean("showCgpa", true);
        cgpa.setVisibility(showCgpa ? View.VISIBLE : View.GONE);

        LinearLayout infoCards = homeFragment.findViewById(R.id.linear_layout_info_cards);
        configureInfoCards(infoCards);

        View attendanceCoursesScroll = homeFragment.findViewById(R.id.horizontal_scroll_view_attendance_courses);
        LinearLayout attendanceCourses = homeFragment.findViewById(R.id.linear_layout_attendance_courses);
        attendance.setOnClickListener(view -> {
            if (attendanceCoursesScroll.getVisibility() == View.VISIBLE) {
                attendanceCoursesScroll.setVisibility(View.GONE);
                return;
            }

            attendanceCoursesScroll.setVisibility(View.VISIBLE);
            loadAttendanceCourses(this.requireContext(), attendanceCourses, pixelDensity);
        });

        float totalCredits;

        try {
            // Support old integer based credits
            totalCredits = sharedPreferences.getInt("totalCredits", 0);
        } catch (Exception ignored) {
            totalCredits = sharedPreferences.getFloat("totalCredits", 0);
        }

        if (totalCredits == (int) totalCredits) {
            credits.setValue(String.valueOf((int) totalCredits));
        } else {
            credits.setValue(String.valueOf(totalCredits));
        }

        attendance.setValue(sharedPreferences.getInt("overallAttendance", 0) + "%");
        int attendedClasses = sharedPreferences.getInt("overallAttendanceAttended", 0);
        int totalClasses = sharedPreferences.getInt("overallAttendanceTotal", 0);
        attendance.setSupportingText(getString(R.string.attendance_class_count, attendedClasses, totalClasses));
        AppDatabase.getInstance(requireContext().getApplicationContext())
                .attendanceDao()
                .getAll()
                .subscribeOn(Schedulers.single())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(attendanceRows -> {
                    if (!isAdded() || !homeFragment.isAttachedToWindow()) {
                        return;
                    }

                    int attended = 0;
                    int total = 0;
                    for (Attendance row : attendanceRows) {
                        if (row.attended != null && row.total != null && row.total > 0) {
                            attended += row.attended;
                            total += row.total;
                        }
                    }

                    attendance.setSupportingText(getString(R.string.attendance_class_count, attended, total));
                }, FirebaseCrashlytics.getInstance()::recordException);
        cgpa.setValue(new DecimalFormat("#.00").format(sharedPreferences.getFloat("cgpa", 0)));

        TextView calendarButton = homeFragment.findViewById(R.id.button_academic_calendar);
        if (calendarButton != null) {
            calendarButton.setBackground(LiquidGlassAppearance.createGlassSurface(requireContext()));
            calendarButton.setTextColor(LiquidGlassAppearance.getAccentColor(requireContext()));
            calendarButton.setOnClickListener(view -> SettingsRepository.openAcademicCalendarFragment(requireActivity()));
        }

        // The month beside the profile photo is display-only (not tappable):
        // it just names the month the viewed week starts in.

        TabLayout days = homeFragment.findViewById(R.id.tab_layout_days);
        String[] dayStrings = {
                getString(R.string.sunday),
                getString(R.string.monday),
                getString(R.string.tuesday),
                getString(R.string.wednesday),
                getString(R.string.thursday),
                getString(R.string.friday),
                getString(R.string.saturday)
        };

        dayNames = dayStrings;
        timetable.setAdapter(new TimetableAdapter(homeWeekSunday));
        timetablePager = timetable;

        // Day tabs show the weekday letter with the viewed week's date under
        // it, so users can tell which concrete dates the pages represent.
        Calendar weekSunday = (Calendar) homeWeekSunday.clone();

        new TabLayoutMediator(days, timetable, (tab, position) -> {
            Calendar date = (Calendar) weekSunday.clone();
            date.add(Calendar.DAY_OF_YEAR, position);
            tab.setCustomView(createDayTabView(position, dayStrings[position], date.get(Calendar.DAY_OF_MONTH)));
            tab.view.setContentDescription(dayStrings[position]);
            TooltipCompat.setTooltipText(tab.view, dayStrings[position]);
        }).attach();

        updateDayTabColors(days, timetable.getCurrentItem());
        days.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                updateDayTabColors(days, tab.getPosition());
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });

        ViewGroup dayTabs = (ViewGroup) days.getChildAt(0);
        for (int i = 0; i < days.getTabCount(); ++i) {
            View tabView = dayTabs.getChildAt(i);
            ViewGroup.MarginLayoutParams tabParams = (ViewGroup.MarginLayoutParams) tabView.getLayoutParams();
            int tabSpacing = (int) (3 * pixelDensity);
            tabParams.setMargins(tabSpacing, tabSpacing, tabSpacing, tabSpacing);
            tabView.setLayoutParams(tabParams);
        }

        // This is required to set the tooltip text again since it gets reset to the tab's text
        for (int i = 0; i < days.getTabCount(); ++i) {
            TabLayout.Tab tab = days.getTabAt(i);
            int position = i;

            if (tab == null) {
                continue;
            }

            tab.view.addOnLayoutChangeListener((view, i0, i1, i2, i3, i4, i5, i6, i7) -> {
                view.setContentDescription(dayStrings[position]);
                TooltipCompat.setTooltipText(tab.view, dayStrings[position]);
            });
        }

        updateCalendarMonthLabel();
        if (isCurrentWeek(homeWeekSunday)) {
            timetable.setCurrentItem(Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1);
        } else {
            timetable.setCurrentItem(0);
        }

        return homeFragment;
    }

    private void showProfilePhotoDialog(Context context) {
        View content = LayoutInflater.from(context).inflate(R.layout.layout_dialog_profile_photo, null, false);
        View uploadArea = content.findViewById(R.id.button_upload_profile_image);
        View uploadCard = content.findViewById(R.id.upload_card);
        ImageView uploadIcon = content.findViewById(R.id.image_view_upload_icon);
        TextView uploadLabel = content.findViewById(R.id.text_view_upload_label);
        com.google.android.material.materialswitch.MaterialSwitch photoToggle =
                content.findViewById(R.id.switch_profile_image);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.profile_photo)
                .setView(content)
                .create();

        View.OnClickListener pickImageListener = view -> {
            dialog.dismiss();
            profileImagePicker.launch(new String[]{"image/*"});
        };
        uploadArea.setOnClickListener(pickImageListener);
        if (uploadCard != null) {
            uploadCard.setOnClickListener(view -> uploadArea.performClick());
        }

        int accentColor = LiquidGlassAppearance.getAccentColor(context);
        if (uploadIcon != null) {
            uploadIcon.setImageTintList(ColorStateList.valueOf(accentColor));
        }
        if (uploadLabel != null) {
            uploadLabel.setTextColor(accentColor);
        }

        if (photoToggle != null) {
            photoToggle.setChecked(ProfileImageHelper.isProfileImageEnabled(context));
            photoToggle.setOnCheckedChangeListener((button, checked) -> {
                ProfileImageHelper.setProfileImageEnabled(context, checked);
                requireActivity().recreate();
            });
            LiquidGlassAppearance.applyToSwitch(context, photoToggle);
        }

        dialog.show();
        LiquidGlassAppearance.applyToDialog(context, dialog);
    }

    private static void loadAttendanceCourses(Context context, LinearLayout target, float pixelDensity) {
        target.removeAllViews();

        AppDatabase.getInstance(context.getApplicationContext())
                .coursesDao()
                .getAllWithAttendance()
                .subscribeOn(Schedulers.single())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe((List<Course.AllData> courses) -> {
                    target.removeAllViews();
                    int cardSize = (int) (150 * pixelDensity);
                    int margin = (int) (8 * pixelDensity);

                    for (Course.AllData course : courses) {
                        String courseCode = course.courseCode == null ? "" : course.courseCode.trim();
                        String courseTitle = course.courseTitle == null ? "" : course.courseTitle.trim();
                        int attended = course.attendanceAttended == null ? 0 : course.attendanceAttended;
                        int total = course.attendanceTotal == null ? 0 : course.attendanceTotal;
                        int percentage = course.attendancePercentage == null ? 0 : course.attendancePercentage;

                        PerformanceCard card = new PerformanceCard(context);
                        String title = courseCode.isEmpty() ? courseTitle : courseCode;
                        if (!courseTitle.isEmpty() && !courseTitle.equals(courseCode)) {
                            title += " - " + courseTitle;
                        }
                        card.setTitle(title + "\n" + attended + "/" + total + " attended");
                        card.setScore((double) percentage, 100.0);

                        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(cardSize, cardSize);
                        params.setMargins(margin, margin, margin, margin);
                        target.addView(card, params);
                    }

                    if (courses.isEmpty()) {
                        TextView emptyState = new TextView(context);
                        emptyState.setText(context.getString(R.string.no_data));
                        emptyState.setGravity(android.view.Gravity.CENTER);
                        emptyState.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
                        target.addView(emptyState);
                    }
                }, FirebaseCrashlytics.getInstance()::recordException);
    }

    private View createDayTabView(int position, String dayName, int dateOfMonth) {
        float density = getResources().getDisplayMetrics().density;
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setGravity(android.view.Gravity.CENTER);
        container.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView letter = new TextView(requireContext());
        letter.setText(dayName.substring(0, 1));
        letter.setTextSize(15);
        letter.setTypeface(letter.getTypeface(), android.graphics.Typeface.BOLD);
        letter.setGravity(android.view.Gravity.CENTER);
        container.addView(letter);

        TextView date = new TextView(requireContext());
        date.setText(String.valueOf(dateOfMonth));
        date.setTextSize(11);
        date.setGravity(android.view.Gravity.CENTER);
        container.addView(date);
        return container;
    }

    /**
     * Point the pager, day tabs and month label at the week currently
     * selected in {@link AcademicCalendarStore}. Called from onResume and
     * from the "academicCalendarWeekChanged" fragment result: sub-fragments
     * are added as overlays, so this fragment stays RESUMED underneath the
     * calendar page and onResume does not fire when it pops — the result
     * broadcast is what reliably delivers a newly selected week.
     */
    private void applyViewedWeek() {
        Calendar viewed = tk.therealsuji.vtopchennai.helpers.AcademicCalendarStore.getViewedWeekSunday();
        homeWeekSunday = viewed;
        if (timetablePager != null && timetablePager.getAdapter() != null) {
            int current = timetablePager.getCurrentItem();
            timetablePager.setAdapter(new TimetableAdapter(homeWeekSunday));
            timetablePager.setCurrentItem(current, false);
        }
        if (getView() != null) {
            updateCalendarMonthLabel();
            // Re-apply the viewed week's dates after the adapter swap: the
            // TabLayoutMediator may repopulate tabs using the week captured
            // in onCreateView, so stamp the current dates last (posted to
            // run after any such repopulation).
            View root = getView();
            root.post(() -> {
                if (!isAdded()) return;
                updateDayTabs();
                TabLayout days = getView() != null ? getView().findViewById(R.id.tab_layout_days) : null;
                if (days != null && timetablePager != null) {
                    updateDayTabColors(days, timetablePager.getCurrentItem());
                }
            });
        }
    }

    private boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private boolean isCurrentWeek(Calendar sunday) {
        Calendar todaySunday = Calendar.getInstance();
        todaySunday.set(Calendar.HOUR_OF_DAY, 0);
        todaySunday.set(Calendar.MINUTE, 0);
        todaySunday.set(Calendar.SECOND, 0);
        todaySunday.set(Calendar.MILLISECOND, 0);
        todaySunday.add(Calendar.DAY_OF_YEAR, -(todaySunday.get(Calendar.DAY_OF_WEEK) - 1));
        return sameDay(sunday, todaySunday);
    }

    private void updateCalendarMonthLabel() {
        if (getView() == null) return;
        TextView monthLabel = getView().findViewById(R.id.text_view_calendar_month);
        if (monthLabel == null) return;
        // Just the month the viewed week starts in (e.g. "Dec") — no year,
        // no spanning range, even when the week crosses into the next month.
        String text = new SimpleDateFormat("MMM", Locale.ENGLISH).format(homeWeekSunday.getTime());
        monthLabel.setText(text);
        // White, fixed in fragment_home.xml — intentionally not theme-based.
    }

    private void updateDayTabs() {
        if (getView() == null || dayNames == null) return;
        TabLayout days = getView().findViewById(R.id.tab_layout_days);
        if (days == null) return;
        for (int i = 0; i < days.getTabCount() && i < dayNames.length; ++i) {
            TabLayout.Tab tab = days.getTabAt(i);
            if (tab == null) continue;
            Calendar date = (Calendar) homeWeekSunday.clone();
            date.add(Calendar.DAY_OF_YEAR, i);
            tab.setCustomView(createDayTabView(i, dayNames[i], date.get(Calendar.DAY_OF_MONTH)));
            tab.view.setContentDescription(dayNames[i]);
        }
        if (timetablePager != null) updateDayTabColors(days, timetablePager.getCurrentItem());
    }

    private void updateDayTabColors(TabLayout days, int selectedPosition) {
        if (!isAdded() || days == null) return;
        Context context = requireContext();
        int accent = LiquidGlassAppearance.getAccentColor(context);
        int textColor = LiquidGlassAppearance.getTextColor(context);
        for (int i = 0; i < days.getTabCount(); ++i) {
            TabLayout.Tab tab = days.getTabAt(i);
            if (tab == null || !(tab.getCustomView() instanceof LinearLayout)) continue;
            LinearLayout custom = (LinearLayout) tab.getCustomView();
            if (custom.getChildCount() != 2) continue;
            boolean selected = i == selectedPosition;
            ((TextView) custom.getChildAt(0)).setTextColor(selected ? accent : textColor);
            ((TextView) custom.getChildAt(1)).setTextColor(selected ? accent
                    : androidx.core.graphics.ColorUtils.setAlphaComponent(textColor, 0x99));
        }
    }

    private static void configureInfoCards(LinearLayout infoCards) {
        infoCards.post(() -> {
            int visibleCards = 0;
            int totalChildMargins = 0;
            int maxVerticalMargins = 0;

            for (int i = 0; i < infoCards.getChildCount(); ++i) {
                View child = infoCards.getChildAt(i);
                if (child.getVisibility() == View.GONE) continue;
                ++visibleCards;
                LinearLayout.LayoutParams childParams = (LinearLayout.LayoutParams) child.getLayoutParams();
                totalChildMargins += childParams.leftMargin + childParams.rightMargin;
                maxVerticalMargins = Math.max(maxVerticalMargins, childParams.topMargin + childParams.bottomMargin);
            }

            if (visibleCards == 0) return;

            View scrollContainer = (View) infoCards.getParent();
            int availableWidth = scrollContainer != null && scrollContainer.getWidth() > 0
                    ? scrollContainer.getWidth()
                    : infoCards.getWidth();
            if (availableWidth <= 0) return;

            float pixelDensity = infoCards.getResources().getDisplayMetrics().density;
            int horizontalPadding = infoCards.getPaddingLeft() + infoCards.getPaddingRight();
            int perCardHorizontalMargins = totalChildMargins / visibleCards;
            int marginsForTwoCards = perCardHorizontalMargins * 2;
            int perfectTwoCardSize = (availableWidth - horizontalPadding - marginsForTwoCards) / 2;

            int cardSize;
            if (visibleCards > 2) {
                // Keep a little breathing room; overflowing cards remain horizontally scrollable.
                cardSize = perfectTwoCardSize - (int) (8 * pixelDensity);
            } else {
                cardSize = (availableWidth - horizontalPadding - totalChildMargins) / visibleCards;
            }
            if (cardSize <= 0) return;

            for (int i = 0; i < infoCards.getChildCount(); ++i) {
                View child = infoCards.getChildAt(i);
                if (child.getVisibility() == View.GONE) continue;

                LinearLayout.LayoutParams childParams = (LinearLayout.LayoutParams) child.getLayoutParams();
                childParams.width = cardSize;
                childParams.height = cardSize;
                childParams.weight = 0;
                child.setLayoutParams(childParams);
            }

            ViewGroup.LayoutParams containerParams = infoCards.getLayoutParams();
            containerParams.width = visibleCards > 2
                    ? ViewGroup.LayoutParams.WRAP_CONTENT
                    : ViewGroup.LayoutParams.MATCH_PARENT;
            containerParams.height = cardSize + maxVerticalMargins;
            infoCards.setLayoutParams(containerParams);
            infoCards.requestLayout();
            if (scrollContainer != null) scrollContainer.requestLayout();
        });
    }

}
