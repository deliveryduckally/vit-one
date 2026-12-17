package tk.therealsuji.vtopchennai.interfaces;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Single;
import tk.therealsuji.vtopchennai.models.AttendanceDetail;

@Dao
public interface AttendanceDetailDao {
    @Insert
    Completable insert(List<AttendanceDetail> attendanceDetails);

    @Query("DELETE FROM attendance_details")
    Completable delete();

    @Query("SELECT * FROM attendance_details WHERE attendance_id = :attendanceId ORDER BY id")
    Single<List<AttendanceDetail>> getForAttendance(int attendanceId);

    @Query("SELECT attendance_details.* FROM attendance_details, attendance, courses " +
            "WHERE attendance_details.attendance_id = attendance.id " +
            "AND attendance.course_id = courses.id " +
            "AND courses.code = :courseCode " +
            "ORDER BY attendance_details.id")
    Single<List<AttendanceDetail>> getForCourse(String courseCode);
}
