package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import tk.therealsuji.vtopchennai.models.GradeHistoryAssessment;
import tk.therealsuji.vtopchennai.models.GradeHistoryCourse;
import tk.therealsuji.vtopchennai.models.GradeHistoryCourseDetails;
import tk.therealsuji.vtopchennai.models.GradeHistoryResult;
import tk.therealsuji.vtopchennai.models.GradeHistorySemester;

/**
 * Scraper for the VTOP "Examinations -&gt; Grades -&gt; Select Semester" grade view.
 *
 * <p>Scrapes, per subject: course code &amp; title, course type, credits (L/P/J/C),
 * grading type (AG absolute / RG relative), marks scored (grand total), grade,
 * whether the course is excluded from GPA/CGPA, semester GPA, and - when a
 * subject's details are opened - class strength, grading strength, class average
 * (mean), standard deviation (SD), grade-wise ranges, and assessment-wise marks.
 */
public class GradeHistoryScraper {
    public interface Callback {
        void onGradeHistoryResult(@NonNull GradeHistoryResult result);
    }

    private GradeHistoryScraper() {
    }

    /** Fetch list of available semesters. */
    public static void scrapeSemesters(@NonNull Context context, @NonNull Callback callback) {
        run(context, null, null, callback);
    }

    /** Fetch grade history (with per-subject details) for one semester. */
    public static void scrapeSemester(
            @NonNull Context context,
            @NonNull String semesterId,
            @Nullable String semesterName,
            @NonNull Callback callback
    ) {
        run(context, semesterId, semesterName, callback);
    }

    private static void run(
            @NonNull Context context,
            @Nullable String semesterId,
            @Nullable String semesterName,
            @NonNull Callback callback
    ) {
        VTOPHelper helper = new VTOPHelper(context, new VTOPHelper.Initiator() {
            @Override
            public void onLoading(boolean isLoading) {
            }

            @Override
            public void onForceSignOut() {
            }

            @Override
            public void onSemestersUpdated() {
            }

            @Override
            public void onComplete() {
            }
        });

        helper.bind();
        helper.startGradeHistory(semesterId, semesterName, resultJson -> {
            try {
                helper.unbind();
            } catch (Exception ignored) {
            }

            callback.onGradeHistoryResult(parseResult(resultJson));
        });
    }

    @NonNull
    public static GradeHistoryResult parseResult(@Nullable JSONObject json) {
        GradeHistoryResult result = new GradeHistoryResult();
        if (json == null) {
            result.error = "Unknown error";
            return result;
        }

        result.semesterSubId = json.optString("semesterSubId", "");
        result.semesterName = json.optString("semesterName", "");
        result.error = json.optString("error", "");

        Double gpa = doubleValue(json, "gpa");
        result.gpa = gpa;

        JSONArray semesters = json.optJSONArray("semesters");
        if (semesters != null) {
            for (int i = 0; i < semesters.length(); ++i) {
                JSONObject semesterObject = semesters.optJSONObject(i);
                if (semesterObject == null) {
                    continue;
                }

                result.semesters.add(new GradeHistorySemester(
                        semesterObject.optString("id", ""),
                        semesterObject.optString("name", "")
                ));
            }
        }

        JSONArray courses = json.optJSONArray("courses");
        if (courses != null) {
            for (int i = 0; i < courses.length(); ++i) {
                JSONObject courseObject = courses.optJSONObject(i);
                if (courseObject == null) {
                    continue;
                }

                result.courses.add(parseCourse(courseObject));
            }
        }

        return result;
    }

    @NonNull
    private static GradeHistoryCourse parseCourse(@NonNull JSONObject courseObject) {
        GradeHistoryCourse course = new GradeHistoryCourse();
        course.courseId = courseObject.optString("courseId", "");
        course.courseCode = courseObject.optString("courseCode", "");
        course.courseTitle = courseObject.optString("courseTitle", "");
        course.courseType = courseObject.optString("courseType", "");
        course.creditL = courseObject.optDouble("creditL", 0);
        course.creditP = courseObject.optDouble("creditP", 0);
        course.creditJ = courseObject.optDouble("creditJ", 0);
        course.creditC = courseObject.optDouble("creditC", 0);
        course.gradingType = courseObject.optString("gradingType", "");
        course.grandTotal = courseObject.optDouble("grandTotal", 0);
        course.grade = courseObject.optString("grade", "");
        course.notCountedInGpa = courseObject.optBoolean("notCountedInGpa", false);

        JSONObject detailsObject = courseObject.optJSONObject("details");
        if (detailsObject != null) {
            course.details = parseDetails(detailsObject);
        }

        return course;
    }

    @NonNull
    private static GradeHistoryCourseDetails parseDetails(@NonNull JSONObject detailsObject) {
        GradeHistoryCourseDetails details = new GradeHistoryCourseDetails();
        details.classStrength = doubleValue(detailsObject, "classStrength");
        details.gradingStrength = doubleValue(detailsObject, "gradingStrength");
        details.mean = doubleValue(detailsObject, "mean");   // class average
        details.sd = doubleValue(detailsObject, "sd");       // standard deviation
        details.sGradePolicy = detailsObject.optBoolean("sGradePolicy", false);
        details.classNumber = detailsObject.optString("classNumber", "");
        details.courseType = detailsObject.optString("courseType", "");
        details.scoredTotal = doubleValue(detailsObject, "scoredTotal");

        JSONArray ranges = detailsObject.optJSONArray("ranges");
        if (ranges != null) {
            for (int i = 0; i < ranges.length(); ++i) {
                JSONObject rangeObject = ranges.optJSONObject(i);
                if (rangeObject == null) {
                    continue;
                }

                details.ranges.add(new GradeHistoryCourseDetails.GradeRange(
                        rangeObject.optString("grade", ""),
                        rangeObject.optString("range", "")
                ));
            }
        }

        JSONArray assessments = detailsObject.optJSONArray("assessments");
        if (assessments != null) {
            for (int i = 0; i < assessments.length(); ++i) {
                JSONObject assessmentObject = assessments.optJSONObject(i);
                if (assessmentObject == null) {
                    continue;
                }

                GradeHistoryAssessment assessment = new GradeHistoryAssessment();
                assessment.title = assessmentObject.optString("title", "");
                assessment.maxMark = doubleValue(assessmentObject, "maxMark");
                assessment.weightage = doubleValue(assessmentObject, "weightage");
                assessment.status = assessmentObject.optString("status", "");
                assessment.scoredMark = doubleValue(assessmentObject, "scoredMark");
                assessment.weightageMark = doubleValue(assessmentObject, "weightageMark");
                details.assessments.add(assessment);
            }
        }

        return details;
    }

    @Nullable
    private static Double doubleValue(@NonNull JSONObject jsonObject, String key) {
        if (!jsonObject.has(key) || jsonObject.isNull(key)) {
            return null;
        }

        double value = jsonObject.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? null : value;
    }
}
