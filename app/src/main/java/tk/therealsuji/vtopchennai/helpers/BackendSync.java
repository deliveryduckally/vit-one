package tk.therealsuji.vtopchennai.helpers;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import io.reactivex.rxjava3.schedulers.Schedulers;
import tk.therealsuji.vtopchennai.models.Attendance;
import tk.therealsuji.vtopchennai.models.AttendanceDetail;
import tk.therealsuji.vtopchennai.models.Course;
import tk.therealsuji.vtopchennai.models.CumulativeMark;
import tk.therealsuji.vtopchennai.models.Exam;
import tk.therealsuji.vtopchennai.models.Mark;
import tk.therealsuji.vtopchennai.models.Slot;
import tk.therealsuji.vtopchennai.models.Staff;
import tk.therealsuji.vtopchennai.models.Timetable;

/**
 * Persists backend {@code /sync} results into the same Room tables and
 * preferences the WebView scraper (VTOPService) writes, so the rest of the
 * app is unchanged whichever path produced the data.
 */
public final class BackendSync {
    private BackendSync() {
    }

    /** Runs on a background thread (called from BackendClient's executor). */
    public static void persist(Context context, JSONObject data, boolean globalSync) throws Exception {
        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = SettingsRepository.getSharedPreferences(appContext);
        AppDatabase db = AppDatabase.getInstance(appContext);

        saveSemesters(prefs, data);

        JSONObject profile = data.optJSONObject("profile");
        if (profile != null) {
            SharedPreferences.Editor editor = prefs.edit();
            if (profile.has("name") && !profile.isNull("name")) editor.putString("name", profile.optString("name"));
            if (profile.has("cgpa")) editor.putFloat("cgpa", (float) profile.optDouble("cgpa"));
            if (profile.has("totalCredits")) editor.putFloat("totalCredits", (float) profile.optDouble("total_credits", profile.optDouble("totalCredits")));
            editor.apply();
            JSONObject journey = profile.optJSONObject("journey");
            if (journey != null && journey.length() > 0) {
                journey.put("syncedAt", System.currentTimeMillis());
                prefs.edit().putString("academicJourneyData", journey.toString()).apply();
            }
        }

        Map<Integer, Course> coursesById = new HashMap<>();
        JSONArray coursesArray = data.optJSONArray("courses");
        if (coursesArray != null) {
            List<Course> courses = new ArrayList<>();
            List<Slot> slots = new ArrayList<>();
            for (int i = 0; i < coursesArray.length(); i++) {
                JSONObject o = coursesArray.getJSONObject(i);
                Course course = new Course();
                course.id = o.optInt("id", i + 1);
                course.code = optString(o, "code");
                course.title = optString(o, "title");
                course.type = optString(o, "type");
                course.credits = optInteger(o, "credits");
                course.venue = optString(o, "venue");
                course.faculty = optString(o, "faculty");
                courses.add(course);
                coursesById.put(course.id, course);
            }
            JSONArray slotsArray = data.optJSONArray("slots");
            if (slotsArray != null) {
                for (int i = 0; i < slotsArray.length(); i++) {
                    JSONObject o = slotsArray.getJSONObject(i);
                    Slot slot = new Slot();
                    slot.id = o.optInt("id", i + 1);
                    slot.slot = optString(o, "slot");
                    slot.courseId = optInteger(o, "courseId");
                    slots.add(slot);
                }
            }
            db.coursesDao().deleteAll().subscribeOn(Schedulers.single()).blockingAwait();
            db.coursesDao().insertCourses(courses).subscribeOn(Schedulers.single()).blockingAwait();
            if (!slots.isEmpty()) db.coursesDao().insertSlots(slots).subscribeOn(Schedulers.single()).blockingAwait();
        }

        JSONArray timetableArray = data.optJSONArray("timetable");
        if (timetableArray != null) {
            List<Timetable> rows = new ArrayList<>();
            try {
                SettingsRepository.clearNotificationPendingIntents(appContext);
            } catch (Exception ignored) {
            }
            for (int i = 0; i < timetableArray.length(); i++) {
                JSONObject o = timetableArray.getJSONObject(i);
                Timetable tt = new Timetable();
                tt.id = o.optInt("id", i + 1);
                tt.startTime = optString(o, "startTime");
                tt.endTime = optString(o, "endTime");
                tt.sunday = optInteger(o, "sunday");
                tt.monday = optInteger(o, "monday");
                tt.tuesday = optInteger(o, "tuesday");
                tt.wednesday = optInteger(o, "wednesday");
                tt.thursday = optInteger(o, "thursday");
                tt.friday = optInteger(o, "friday");
                tt.saturday = optInteger(o, "saturday");
                rows.add(tt);
                try {
                    SettingsRepository.setTimetableNotifications(appContext, tt);
                } catch (Exception ignored) {
                }
            }
            db.timetableDao().deleteAll().subscribeOn(Schedulers.single()).blockingAwait();
            if (!rows.isEmpty()) db.timetableDao().insert(rows).subscribeOn(Schedulers.single()).blockingAwait();
        }

        JSONArray attendanceArray = data.optJSONArray("attendance");
        if (attendanceArray != null && attendanceArray.length() > 0) {
            List<Attendance> attendance = new ArrayList<>();
            List<AttendanceDetail> details = new ArrayList<>();
            for (int i = 0; i < attendanceArray.length(); i++) {
                JSONObject o = attendanceArray.getJSONObject(i);
                Attendance item = new Attendance();
                item.id = o.optInt("id", i + 1);
                item.courseId = optInteger(o, "courseId");
                item.attended = optInteger(o, "attended");
                item.total = optInteger(o, "total");
                item.percentage = optInteger(o, "percentage");
                item.attendanceType = optString(o, "attendanceType");
                item.classNumber = optString(o, "classNumber");
                attendance.add(item);
                JSONArray detailArray = o.optJSONArray("details");
                if (detailArray != null) {
                    for (int j = 0; j < detailArray.length(); j++) {
                        JSONObject d = detailArray.getJSONObject(j);
                        AttendanceDetail detail = new AttendanceDetail();
                        detail.attendanceId = item.id;
                        detail.classDate = optString(d, "classDate");
                        detail.dayTime = optString(d, "dayTime");
                        detail.slot = optString(d, "slot");
                        detail.attendanceType = optString(d, "attendanceType");
                        if (detail.attendanceType == null || detail.attendanceType.isEmpty()) {
                            detail.attendanceType = item.attendanceType;
                        }
                        detail.status = optString(d, "status");
                        detail.details = optString(d, "details");
                        details.add(detail);
                    }
                }
            }
            db.attendanceDao().delete().subscribeOn(Schedulers.single()).blockingAwait();
            db.attendanceDao().insert(attendance).subscribeOn(Schedulers.single()).blockingAwait();
            if (!details.isEmpty()) {
                db.attendanceDetailDao().insert(details).subscribeOn(Schedulers.single()).blockingAwait();
            }
            prefs.edit()
                    .putInt("overallAttendance", data.optInt("overallAttendance"))
                    .putInt("overallAttendanceAttended", data.optInt("overallAttendanceAttended"))
                    .putInt("overallAttendanceTotal", data.optInt("overallAttendanceTotal"))
                    .apply();
        }

        JSONArray marksArray = data.optJSONArray("marks");
        if (marksArray != null) {
            Map<Integer, Mark> marks = new HashMap<>();
            for (int i = 0; i < marksArray.length(); i++) {
                JSONObject o = marksArray.getJSONObject(i);
                Mark mark = new Mark();
                mark.id = o.optInt("id", i + 1);
                mark.courseId = optInteger(o, "courseId");
                mark.title = optString(o, "title");
                mark.score = optDouble(o, "score");
                mark.maxScore = optDouble(o, "max_score");
                mark.weightage = optDouble(o, "weightage");
                mark.maxWeightage = optDouble(o, "max_weightage");
                mark.average = optDouble(o, "average");
                mark.status = optString(o, "status");
                Course course = mark.courseId == null ? null : coursesById.get(mark.courseId);
                String courseCode = course == null ? null : course.code;
                mark.signature = (String.valueOf(courseCode) + o.optString("course_type") + mark.title + mark.score).hashCode();
                marks.put(mark.signature, mark);
            }
            db.marksDao().insertMarks(marks).subscribeOn(Schedulers.single()).blockingAwait();
        }

        if (hasStage(data, "performance")) {
            JSONArray cumulativeArray = data.optJSONArray("cumulativeMarks");
            if (cumulativeArray != null) {
                List<CumulativeMark> cumulativeMarks = new ArrayList<>();
                for (int i = 0; i < cumulativeArray.length(); i++) {
                    JSONObject o = cumulativeArray.getJSONObject(i);
                    CumulativeMark cm = new CumulativeMark(o.optInt("id", i + 1));
                    cm.courseCode = optString(o, "courseCode");
                    cm.theoryTotal = optDouble(o, "theoryTotal");
                    cm.theoryMax = optDouble(o, "theoryMax");
                    cm.labTotal = optDouble(o, "labTotal");
                    cm.labMax = optDouble(o, "labMax");
                    cm.projectTotal = optDouble(o, "projectTotal");
                    cm.projectMax = optDouble(o, "projectMax");
                    cm.grandTotal = optDouble(o, "grandTotal");
                    cm.grandMax = optDouble(o, "grandMax");
                    cm.grade = optString(o, "grade");
                    cumulativeMarks.add(cm);
                }
                db.marksDao().deleteCumulativeMarks().subscribeOn(Schedulers.single()).blockingAwait();
                if (!cumulativeMarks.isEmpty()) {
                    db.marksDao().insertCumulativeMarks(cumulativeMarks).subscribeOn(Schedulers.single()).blockingAwait();
                }
            }
            if (data.has("gpa") && !data.isNull("gpa")) {
                prefs.edit().putString("gpa", String.valueOf(data.opt("gpa"))).apply();
            }
        }

        JSONArray examsArray = data.optJSONArray("exams");
        if (examsArray != null) {
            List<Exam> exams = new ArrayList<>();
            for (int i = 0; i < examsArray.length(); i++) {
                JSONObject o = examsArray.getJSONObject(i);
                Exam exam = new Exam();
                exam.id = o.optInt("id", i + 1);
                exam.courseId = optInteger(o, "courseId");
                exam.title = optString(o, "title");
                exam.startTime = optLong(o, "startTime");
                exam.endTime = optLong(o, "endTime");
                exam.venue = optString(o, "venue");
                exam.seatLocation = optString(o, "seatLocation");
                exam.seatNumber = optInteger(o, "seatNumber");
                exams.add(exam);
            }
            try {
                SettingsRepository.setExamNotifications(appContext, exams);
            } catch (Exception ignored) {
            }
            db.examsDao().deleteAll().subscribeOn(Schedulers.single()).blockingAwait();
            if (!exams.isEmpty()) db.examsDao().insert(exams).subscribeOn(Schedulers.single()).blockingAwait();
        }

        JSONArray staffArray = data.optJSONArray("staff");
        if (staffArray != null) {
            List<Staff> staff = new ArrayList<>();
            for (int i = 0; i < staffArray.length(); i++) {
                JSONObject o = staffArray.getJSONObject(i);
                Staff item = new Staff();
                item.id = o.optInt("id", i + 1);
                item.type = optString(o, "type");
                item.key = optString(o, "key");
                item.value = optString(o, "value");
                staff.add(item);
            }
            db.staffDao().deleteAll().subscribeOn(Schedulers.single()).blockingAwait();
            if (!staff.isEmpty()) db.staffDao().insert(staff).subscribeOn(Schedulers.single()).blockingAwait();
        }

        if (data.has("duePayments")) {
            if (data.optBoolean("duePayments")) {
                prefs.edit().putBoolean("duePayments", true).apply();
            } else {
                prefs.edit().remove("duePayments").apply();
            }
        }

        JSONObject gradeHistory = data.optJSONObject("gradeHistory");
        if (gradeHistory != null && gradeHistory.has("scans")) {
            JSONObject store = GradeHistoryStore.read(appContext);
            JSONArray listed = gradeHistory.optJSONArray("semesters");
            if (listed != null && listed.length() > 0) store.put("semesters", listed);
            JSONObject scans = store.optJSONObject("scans");
            if (scans == null) scans = new JSONObject();
            JSONObject newScans = gradeHistory.optJSONObject("scans");
            if (newScans != null) {
                Iterator<String> keys = newScans.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    scans.put(key, newScans.optJSONObject(key));
                }
            }
            store.put("scans", scans);
            store.put("syncedAt", System.currentTimeMillis());
            store.put("error", "");
            GradeHistoryStore.write(appContext, store);
        }

        if (globalSync) {
            prefs.edit()
                    .putBoolean("isVTOPSignedIn", true)
                    .putLong("lastRefreshed", System.currentTimeMillis())
                    .apply();
        }
    }

    private static void saveSemesters(SharedPreferences prefs, JSONObject data) throws Exception {
        JSONArray semesters = data.optJSONArray("semesters");
        if (semesters == null || semesters.length() == 0) return;
        JSONArray names = new JSONArray();
        String saved = prefs.getString("semester", null);
        String chosen = null;
        for (int i = 0; i < semesters.length(); i++) {
            String name = semesters.getJSONObject(i).optString("name", "");
            names.put(name);
            if (name.equals(saved)) chosen = name;
        }
        if (chosen == null) chosen = data.optString("semesterName", names.optString(0));
        prefs.edit().putString("semesterOptions", names.toString()).putString("semester", chosen).apply();
    }

    private static boolean hasStage(JSONObject data, String stage) {
        JSONArray stages = data.optJSONArray("stages");
        if (stages == null) return false;
        for (int i = 0; i < stages.length(); i++) {
            if (stage.equals(stages.optString(i))) return true;
        }
        return false;
    }

    private static String optString(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? o.optString(key, null) : null;
    }

    private static Integer optInteger(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? o.optInt(key) : null;
    }

    private static Long optLong(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? o.optLong(key) : null;
    }

    private static Double optDouble(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? o.optDouble(key) : null;
    }
}
