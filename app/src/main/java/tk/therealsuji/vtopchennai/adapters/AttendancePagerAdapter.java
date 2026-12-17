package tk.therealsuji.vtopchennai.adapters;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.core.SingleObserver;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import tk.therealsuji.vtopchennai.R;
import tk.therealsuji.vtopchennai.helpers.AppDatabase;
import tk.therealsuji.vtopchennai.helpers.LiquidGlassAppearance;
import tk.therealsuji.vtopchennai.models.AttendanceDetail;
import tk.therealsuji.vtopchennai.models.Course;

/**
 * ViewPager2 adapter: one page per course; only the attendance rows scroll.
 */
public class AttendancePagerAdapter extends RecyclerView.Adapter<AttendancePagerAdapter.ViewHolder> {
    private final Context applicationContext;
    private final List<String> courseCodes;

    public AttendancePagerAdapter(Context context, List<String> courseCodes) {
        this.applicationContext = context.getApplicationContext();
        this.courseCodes = courseCodes;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        float pixelDensity = context.getResources().getDisplayMetrics().density;
        int horizontalPadding = (int) (12 * pixelDensity);

        LinearLayout page = new LinearLayout(context);
        page.setLayoutParams(new ViewGroup.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
        ));
        page.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(context);
        title.setGravity(Gravity.CENTER);
        title.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(horizontalPadding, (int) (12 * pixelDensity), horizontalPadding, (int) (12 * pixelDensity));

        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        titleParams.setMargins(0, 0, 0, (int) (8 * pixelDensity));
        page.addView(title, titleParams);

        RecyclerView attendanceView = new RecyclerView(context);
        attendanceView.setLayoutManager(new LinearLayoutManager(context));
        attendanceView.setClipToPadding(false);
        attendanceView.setNestedScrollingEnabled(true);
        attendanceView.setVerticalScrollBarEnabled(false);
        attendanceView.setPadding(0, 0, 0, (int) (20 * pixelDensity));
        page.addView(attendanceView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1
        ));

        return new ViewHolder(page, title, attendanceView);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        String courseCode = courseCodes.get(position);
        RecyclerView attendanceView = holder.attendanceView;
        Context context = attendanceView.getContext();
        attendanceView.setTag(courseCode);
        attendanceView.setAdapter(null);

        AppDatabase appDatabase = AppDatabase.getInstance(applicationContext);
        Single.zip(
                        appDatabase.coursesDao().getCourse(courseCode),
                        appDatabase.attendanceDetailDao().getForCourse(courseCode),
                        (courses, attendanceDetails) -> new AttendancePage(selectCourse(courses, courseCode), attendanceDetails)
                )
                .subscribeOn(Schedulers.single())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(new SingleObserver<AttendancePage>() {
                    @Override
                    public void onSubscribe(@NonNull Disposable d) {
                    }

                    @Override
                    public void onSuccess(@NonNull AttendancePage attendancePage) {
                        if (!courseCode.equals(attendanceView.getTag())) return;

                        String courseTitle = firstNonEmpty(
                                attendancePage.course.courseTitle,
                                attendancePage.course.courseCode,
                                courseCode
                        );
                        holder.title.setText(courseTitle);
                        holder.title.setTextColor(LiquidGlassAppearance.getTextColor(context));

                        if (attendancePage.attendanceDetails.isEmpty()) {
                            attendanceView.setAdapter(new EmptyStateAdapter(
                                    EmptyStateAdapter.TYPE_NO_DATA,
                                    context.getString(R.string.no_attendance_details)
                            ));
                            return;
                        }

                        attendanceView.setAdapter(new AttendanceDetailAdapter(attendancePage.attendanceDetails));
                    }

                    @Override
                    public void onError(@NonNull Throwable e) {
                        if (!courseCode.equals(attendanceView.getTag())) return;

                        attendanceView.setAdapter(new EmptyStateAdapter(
                                EmptyStateAdapter.TYPE_ERROR,
                                "Error: " + e.getLocalizedMessage()
                        ));
                    }
                });
    }

    @Override
    public int getItemCount() {
        return courseCodes.size();
    }

    private static Course.AllData selectCourse(List<Course.AllData> courses, String courseCode) {
        Course.AllData firstCourse = null;
        for (Course.AllData course : courses) {
            if (course == null) continue;
            if (firstCourse == null) firstCourse = course;
            if (course.attendancePercentage != null || course.attendanceAttended != null || course.attendanceTotal != null) {
                return course;
            }
        }

        if (firstCourse != null) return firstCourse;

        Course.AllData course = new Course.AllData();
        course.courseCode = courseCode;
        course.courseTitle = courseCode;
        return course;
    }

    private static String firstNonEmpty(String value, String fallback, String finalFallback) {
        if (value != null && !value.trim().isEmpty()) {
            return value.trim();
        }
        if (fallback != null && !fallback.trim().isEmpty()) {
            return fallback.trim();
        }
        return finalFallback;
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        private final TextView title;
        private final RecyclerView attendanceView;

        public ViewHolder(@NonNull LinearLayout itemView, TextView title, RecyclerView attendanceView) {
            super(itemView);
            this.title = title;
            this.attendanceView = attendanceView;
        }
    }

    private static final class AttendancePage {
        final Course.AllData course;
        final List<AttendanceDetail> attendanceDetails;

        AttendancePage(Course.AllData course, List<AttendanceDetail> attendanceDetails) {
            this.course = course;
            this.attendanceDetails = attendanceDetails;
        }
    }
}
