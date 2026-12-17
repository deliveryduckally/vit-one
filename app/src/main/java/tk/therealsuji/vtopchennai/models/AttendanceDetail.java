package tk.therealsuji.vtopchennai.models;

import static androidx.room.ForeignKey.CASCADE;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "attendance_details",
        foreignKeys = @ForeignKey(
                entity = Attendance.class,
                parentColumns = "id",
                childColumns = "attendance_id",
                onDelete = CASCADE
        ),
        indices = @Index("attendance_id")
)
public class AttendanceDetail {
    @PrimaryKey(autoGenerate = true)
    public int id;

    @ColumnInfo(name = "attendance_id")
    public Integer attendanceId;

    @ColumnInfo(name = "class_date")
    public String classDate;

    @ColumnInfo(name = "day_time")
    public String dayTime;

    @ColumnInfo(name = "slot")
    public String slot;

    @ColumnInfo(name = "attendance_type")
    public String attendanceType;

    @ColumnInfo(name = "status")
    public String status;

    @ColumnInfo(name = "details")
    public String details;
}
