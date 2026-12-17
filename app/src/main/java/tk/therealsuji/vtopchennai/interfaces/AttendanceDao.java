package tk.therealsuji.vtopchennai.interfaces;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Single;
import tk.therealsuji.vtopchennai.models.Attendance;

@Dao
public interface AttendanceDao {
    @Insert
    Completable insert(List<Attendance> attendance);

    @Query("DELETE FROM attendance")
    Completable delete();

    @Query("SELECT * FROM attendance")
    Single<List<Attendance>> getAll();

    @Query("SELECT DISTINCT courses.code FROM attendance, courses " +
            "WHERE attendance.course_id = courses.id ORDER BY courses.code")
    Single<List<String>> getCourseCodes();
}
